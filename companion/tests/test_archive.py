# SPDX-License-Identifier: GPL-3.0-only
import gzip
import hashlib
import io
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest

CLASSES=Path(__file__).resolve().parents[1]/'.build/host-tests'
class ArchiveValidation(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=Path(self.temp.name)
    def tearDown(self):self.temp.cleanup()
    def archive(self,members,format=tarfile.USTAR_FORMAT):
        data=io.BytesIO()
        with tarfile.open(fileobj=data,mode='w',format=format) as tar:
            for name,kind,content in members:
                entry=tarfile.TarInfo(name);entry.type=kind
                if kind==tarfile.REGTYPE:entry.size=len(content)
                if kind in (tarfile.SYMTYPE,tarfile.LNKTYPE):entry.linkname='../outside'
                tar.addfile(entry,io.BytesIO(content) if kind==tarfile.REGTYPE else None)
        return gzip.compress(data.getvalue())
    def run_archive(self,payload,ok=True):
        archive=self.root/'input.tar.gz';archive.write_bytes(payload)
        output=self.root/'stage'
        result=subprocess.run(['java','-cp',str(CLASSES),'io.github.nataphon_ktsystems.resusfs.companion.ArchiveFixtureRunner',str(archive),str(output)],text=True,capture_output=True,timeout=10)
        self.assertEqual(result.returncode==0,ok,result.stderr)
        if not ok:self.assertFalse(output.exists(),'Rejected archive left staging data')
        return result,output
    def test_webui_ustar_round_trip(self):
        members=[('.',tarfile.DIRTYPE,b''),('./config.txt',tarfile.REGTYPE,b'ENABLE_LOG=0\n'),('./scripts',tarfile.DIRTYPE,b''),('./scripts/test.sh',tarfile.REGTYPE,b'echo hi\n'),('./.webui_config/custom.css',tarfile.REGTYPE,b'body{}')]
        result,output=self.run_archive(self.archive(members))
        self.assertEqual((output/'config.txt').read_bytes(),b'ENABLE_LOG=0\n')
        self.assertIn(hashlib.sha256(b'echo hi\n').hexdigest(),result.stdout)
        self.assertIn('files=3',result.stdout)
    def test_pax_unicode_and_long_path(self):
        name='scripts/'+('very-long-'*15)+'ไทย.sh'
        _,output=self.run_archive(self.archive([(name,tarfile.REGTYPE,b'test')],tarfile.PAX_FORMAT))
        self.assertEqual((output/name).read_bytes(),b'test')
    def test_gnu_long_name(self):
        name='scripts/'+('long-name-'*15)+'.sh'
        _,output=self.run_archive(self.archive([(name,tarfile.REGTYPE,b'test')],tarfile.GNU_FORMAT))
        self.assertEqual((output/name).read_bytes(),b'test')
    def test_traversal_absolute_control_and_windows_paths(self):
        for index,name in enumerate(['../outside','/outside','scripts/../../outside','scripts/./bad.sh','scripts//bad.sh','scripts/bad\nname.sh','C:\\outside','.companion-write-lock/owner']):
            with self.subTest(name=name):self.run_archive(self.archive([(name,tarfile.REGTYPE,b'bad')]),ok=False)
        self.assertFalse((self.root/'outside').exists())
    def test_gnu_long_name_with_control_character_is_rejected(self):
        name='scripts/'+('long-name-'*15)+'bad\n.sh'
        self.run_archive(self.archive([(name,tarfile.REGTYPE,b'bad')],tarfile.GNU_FORMAT),ok=False)

    def test_links_and_special_members(self):
        for kind in [tarfile.SYMTYPE,tarfile.LNKTYPE,tarfile.FIFOTYPE,tarfile.CHRTYPE,tarfile.BLKTYPE]:
            with self.subTest(kind=kind):self.run_archive(self.archive([('bad',kind,b'')]),ok=False)
    def test_duplicate_and_ancestor_collisions(self):
        for members in [[('same',tarfile.REGTYPE,b'a'),('same',tarfile.REGTYPE,b'b')],[('scripts',tarfile.REGTYPE,b'x'),('scripts/a.sh',tarfile.REGTYPE,b'y')],[('scripts/a.sh',tarfile.REGTYPE,b'y'),('scripts',tarfile.REGTYPE,b'x')]]:
            with self.subTest(members=members):self.run_archive(self.archive(members),ok=False)
    def test_header_checksum_and_truncation(self):
        raw=bytearray(gzip.decompress(self.archive([('config.txt',tarfile.REGTYPE,b'a')])));raw[0]^=1
        self.run_archive(gzip.compress(raw),ok=False)
        self.run_archive(gzip.compress(bytes(raw[:100])),ok=False)
    def test_gzip_crc_is_checked(self):
        payload=bytearray(self.archive([('config.txt',tarfile.REGTYPE,b'a')]));payload[-8]^=1
        self.run_archive(bytes(payload),ok=False)
    def test_oversized_member_before_allocation(self):
        entry=tarfile.TarInfo('huge');entry.size=8*1024*1024+1
        self.run_archive(gzip.compress(entry.tobuf()+b'\0'*1024),ok=False)
    def test_partial_files_removed_after_late_failure(self):
        self.run_archive(self.archive([('good',tarfile.REGTYPE,b'kept only if complete'),('../bad',tarfile.REGTYPE,b'bad')]),ok=False)
    def test_existing_staging_directory_not_overwritten(self):
        output=self.root/'stage';output.mkdir();(output/'canary').write_text('keep')
        archive=self.root/'input.tar.gz';archive.write_bytes(self.archive([]))
        result=subprocess.run(['java','-cp',str(CLASSES),'io.github.nataphon_ktsystems.resusfs.companion.ArchiveFixtureRunner',str(archive),str(output)],capture_output=True)
        self.assertNotEqual(result.returncode,0);self.assertEqual((output/'canary').read_text(),'keep')

if __name__=='__main__':unittest.main()
