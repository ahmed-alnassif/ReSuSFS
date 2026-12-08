# SPDX-License-Identifier: GPL-3.0-only
import base64
import hashlib
import os
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest

API=Path(__file__).resolve().parents[1]/'backend/archive-api.sh'
class ArchiveAPI(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=Path(self.temp.name)
        self.base=self.root/'data';self.base.mkdir()
        self.transfers=self.root/'transfers';self.transfers.mkdir()
        self.transfer=self.transfers/'transfer.abcdefghijkl';self.transfer.mkdir()
        (self.transfer/'data').mkdir()
        self.env=dict(os.environ,RESUSFS_DATA_DIR=str(self.base),RESUSFS_TRANSFER_DIR=str(self.transfers))
    def tearDown(self):self.temp.cleanup()
    def call(self,operation,*args,ok=True):
        result=subprocess.run(['sh',str(API),operation,self.transfer.name,*args],env=self.env,text=True,capture_output=True,timeout=10)
        self.assertEqual(result.returncode==0,ok,result.stderr)
        return dict(line.split('=',1) for line in result.stdout.splitlines()) if ok else result
    def manifest(self,name,content):
        destination=self.transfer/'data'/name;destination.parent.mkdir(parents=True,exist_ok=True);destination.write_bytes(content)
        encoded=base64.b64encode(name.encode()).decode();digest=hashlib.sha256(content).hexdigest()
        (self.transfer/'manifest').write_text(f'{digest} {len(content)} {encoded}\n')
    def test_export_matches_webui_format_without_runtime_journals(self):
        (self.base/'config.txt').write_text('saved config')
        (self.base/'.companion-runtime').mkdir();(self.base/'.companion-runtime/private').write_text('exclude')
        archive=self.transfer/'archive.tar.gz';archive.touch()
        result=self.call('export')
        self.assertEqual(result['sha256'],hashlib.sha256(archive.read_bytes()).hexdigest())
        with tarfile.open(archive) as tar:
            self.assertEqual(tar.extractfile('./config.txt').read(),b'saved config')
            self.assertFalse(any('.companion-' in name for name in tar.getnames()))
    def test_preview_describes_changes_without_applying(self):
        (self.base/'config.txt').write_text('old')
        self.manifest('config.txt',b'new')
        result=self.call('preview')
        self.assertEqual(result['existing'],'1');self.assertEqual(result['new'],'0')
        self.assertEqual((self.base/'config.txt').read_text(),'old')
        self.assertEqual(result['plan'],hashlib.sha256((self.transfer/'plan').read_bytes()).hexdigest())
    def test_preview_rejects_stage_changes(self):
        self.manifest('config.txt',b'new');(self.transfer/'data/config.txt').write_text('tampered')
        self.call('preview',ok=False)
        self.assertFalse((self.transfer/'plan').exists())
    def test_preview_rejects_target_ancestor_link(self):
        self.manifest('scripts/test.sh',b'new')
        outside=self.root/'outside';outside.mkdir();(self.base/'scripts').symlink_to(outside)
        self.call('preview',ok=False);self.assertFalse((outside/'test.sh').exists())
    def test_manifest_traversal_and_duplicate_rejected(self):
        self.manifest('config.txt',b'new')
        good=(self.transfer/'manifest').read_text()
        (self.transfer/'manifest').write_text(good+good);self.call('preview',ok=False)
        fields=good.split();fields[2]=base64.b64encode(b'../outside').decode()
        (self.transfer/'manifest').write_text(' '.join(fields)+'\n');self.call('preview',ok=False)
    def test_commit_and_manual_rollback_preserve_unrelated_files(self):
        target=self.base/'config.txt';target.write_text('old');target.chmod(0o640)
        unrelated=self.base/'keep';unrelated.write_text('untouched')
        self.manifest('config.txt',b'new')
        preview=self.call('preview');result=self.call('commit',preview['plan'])
        self.assertEqual(result['state'],'restored');self.assertEqual(target.read_text(),'new')
        self.assertEqual(target.stat().st_mode & 0o777,0o640)
        recovery=self.base/result['recovery']
        with tarfile.open(recovery/'before.tar.gz') as tar:self.assertEqual(tar.extractfile('./config.txt').read(),b'old')
        self.call('rollback');self.assertEqual(target.read_text(),'old')
        self.assertEqual(unrelated.read_text(),'untouched');self.assertFalse((self.base/'.companion-write-lock').exists())
    def test_commit_detects_configuration_change_after_preview(self):
        target=self.base/'config.txt';target.write_text('old');self.manifest('config.txt',b'new')
        preview=self.call('preview');target.write_text('external edit')
        self.call('commit',preview['plan'],ok=False)
        self.assertEqual(target.read_text(),'external edit');self.assertFalse(list(self.base.glob('.companion-restore.*')))
    def test_injected_failure_rolls_back_new_and_existing_files(self):
        target=self.base/'config.txt';target.write_text('old');self.manifest('config.txt',b'new')
        original=(self.transfer/'manifest').read_text()
        self.manifest('scripts/new.sh',b'echo safe')
        (self.transfer/'manifest').write_text(original+(self.transfer/'manifest').read_text())
        preview=self.call('preview');self.env['RESUSFS_TEST_FAIL_AFTER']='2'
        self.call('commit',preview['plan'],ok=False)
        self.assertEqual(target.read_text(),'old');self.assertFalse((self.base/'scripts/new.sh').exists())
        self.assertFalse((self.base/'scripts').exists());self.assertFalse((self.base/'.companion-write-lock').exists())
    def test_rollback_does_not_clobber_external_edits(self):
        target=self.base/'config.txt';target.write_text('old');self.manifest('config.txt',b'new')
        self.call('commit',self.call('preview')['plan']);target.write_text('keep external edit')
        self.call('rollback',ok=False);self.assertEqual(target.read_text(),'keep external edit')
    def test_commit_never_executes_script_or_changes_runtime(self):
        marker=self.root/'executed'
        self.manifest('scripts/run.sh',f'touch {marker}\n'.encode())
        result=self.call('commit',self.call('preview')['plan'])
        self.assertEqual(result['written'],'1');self.assertFalse(marker.exists())
        self.call('rollback');self.assertFalse((self.base/'scripts/run.sh').exists())

    def test_export_requires_existing_nonlinked_destination(self):
        outside=self.root/'outside';outside.write_text('unchanged')
        (self.transfer/'archive.tar.gz').symlink_to(outside)
        self.call('export',ok=False);self.assertEqual(outside.read_text(),'unchanged')

if __name__=='__main__':unittest.main()
