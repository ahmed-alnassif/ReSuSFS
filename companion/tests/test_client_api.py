# SPDX-License-Identifier: GPL-3.0-only
import base64
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

API = Path(__file__).resolve().parents[1] / 'backend/client-api.sh'

class ConfigAPI(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.transfers=self.root/'transfers';self.transfers.mkdir()
        self.transfer=self.transfers/'transfer.abcdefghijkl';self.transfer.mkdir();self.staged=self.transfer/'file.txt';self.staged.touch()
        self.env = dict(os.environ, RESUSFS_DATA_DIR=str(self.root), RESUSFS_MODDIR=str(self.root), RESUSFS_TRANSFER_DIR=str(self.transfers))
    def tearDown(self):
        self.temp.cleanup()
    def call(self, *args, ok=True):
        r = subprocess.run(['sh', str(API), *args], env=self.env, capture_output=True, text=True)
        self.assertEqual(r.returncode == 0, ok, r.stderr)
        return r.stdout
    def test_round_trip_conflict_and_backup(self):
        self.assertEqual(self.call('read', 'uname').strip(), 'missing')
        content = '# preserved\nFAKE_KERNEL_VERSION="test"\n'
        encoded = base64.b64encode(content.encode()).decode()
        revision = self.call('write', 'uname', 'missing', encoded).strip()
        self.call('write', 'uname', 'missing', encoded, ok=False)
        self.call('write', 'uname', revision, base64.b64encode(b'new\n').decode())
        backups = list(self.root.glob('.companion-before-save.*'))
        self.assertEqual(len(backups), 1)
        self.assertEqual(backups[0].read_text(), content)
        out = self.call('read', 'uname').splitlines()
        self.assertEqual(base64.b64decode(''.join(out[1:])), b'new\n')
        self.assertFalse((self.root / '.companion-write-lock').exists())
    def test_bad_inputs_do_not_modify(self):
        self.call('write', '../../escape', 'missing', '', ok=False)
        self.call('write', 'uname', 'missing', '!!!', ok=False)
        self.call('write', 'uname', 'missing', 'YQ==' * 11000, ok=False)
        self.assertFalse((self.root / 'uname.txt').exists())
        self.assertFalse(list(self.root.glob('.companion-save.*')))
    def test_symlink_rejected(self):
        outside = self.root / 'outside'
        outside.write_text('untouched')
        (self.root / 'uname.txt').symlink_to(outside)
        self.call('read', 'uname', ok=False)
        self.call('write', 'uname', 'missing', '', ok=False)
        self.assertEqual(outside.read_text(), 'untouched')
    def test_summary_counts_ignore_comments_and_blank_lines(self):
        (self.root/'sus_paths.txt').write_text('# comment\n\n  \n/path # inline\n/second\n')
        (self.root/'cmdline_or_bootconfig.txt').write_text('test\n')
        summary=dict(line.split('=',1) for line in self.call('summary','all').splitlines())
        self.assertEqual(summary['sus_paths'],'2')
        self.assertEqual(summary['cmdline_bootconfig'],'1')
        self.assertEqual(summary['uname'],'0')

    def test_script_paths_share_conflict_protection(self):
        (self.root / 'scripts').mkdir()
        script = base64.b64encode(b'#!/system/bin/sh\necho safe\n').decode()
        self.call('write', 'script:test.sh', 'missing', script)
        self.call('write', 'script:test.sh', 'missing', script, ok=False)
        self.call('write', 'script:../test.sh', 'missing', script, ok=False)
        self.call('apply', 'script:test.sh', ok=False)

    def test_staged_transfer_round_trip_beyond_shell_argument_limit(self):
        content=("# metadata\n"+"echo 'ไทย'\n"*20000).encode()
        self.staged.write_bytes(content)
        revision=self.call('write-transfer','uname','missing',self.transfer.name).strip()
        self.assertEqual((self.root/'uname.txt').read_bytes(),content)
        (self.root/'uname.txt').chmod(0o750)
        self.staged.write_bytes(b'new\r\n')
        self.call('write-transfer','uname',revision,self.transfer.name)
        self.assertEqual((self.root/'uname.txt').stat().st_mode & 0o777,0o750)
        self.staged.write_bytes(b'')
        read_revision=self.call('read-transfer','uname',self.transfer.name).splitlines()[0]
        self.assertNotEqual(read_revision,revision);self.assertEqual(self.staged.read_bytes(),b'new\r\n')
        self.call('write-transfer','uname',revision,self.transfer.name,ok=False)
        backups=list(self.root.glob('.companion-before-save.*'))
        self.assertEqual(backups[0].read_bytes(),content)
    def test_staged_transfer_rejects_links_and_oversized_files(self):
        self.staged.unlink();self.staged.symlink_to(self.root/'outside')
        self.call('read-transfer','uname',self.transfer.name,ok=False)
        self.call('write-transfer','uname','missing',self.transfer.name,ok=False)
        self.staged.unlink();self.staged.touch()
        with self.staged.open('wb') as output:output.truncate(8*1024*1024+1)
        self.call('write-transfer','uname','missing',self.transfer.name,ok=False)
        self.assertFalse((self.root/'uname.txt').exists())
        self.call('read-transfer','uname','../escape',ok=False)

    def test_apply_all_delegates_to_existing_core_action(self):
        (self.root/'ReSuSFS.sh').write_text('printf "%s\\n" "$@"\n')
        self.assertEqual(self.call('apply-all','all').strip(),'--action')
        self.call('apply-all','unexpected',ok=False)

    def test_apply_dispatch_preserves_exit_code(self):
        (self.root / 'ReSuSFS.sh').write_text('printf "%s\\n" "$@"; exit 7\n')
        r = subprocess.run(['sh', str(API), 'apply', 'kstat_paths'], env=self.env, capture_output=True, text=True)
        self.assertEqual(r.returncode, 7)
        self.assertEqual(r.stdout.splitlines(), ['--apply-kstat-add', str(self.root / 'kstat_paths.txt')])

if __name__ == '__main__':
    unittest.main()
