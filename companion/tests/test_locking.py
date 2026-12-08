# SPDX-License-Identifier: GPL-3.0-only
import base64
import fcntl
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import time
import unittest

BACKEND=Path(__file__).resolve().parents[1]/'backend'
class WriterLocking(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=Path(self.temp.name)
        self.base=self.root/'config';self.base.mkdir();(self.base/'scripts').mkdir()
        (self.base/'scripts/test.sh').write_text('exit 0\n')
        (self.base/'config.txt').write_text('old')
        self.transfers=self.root/'transfers';self.transfers.mkdir()
        self.transfer=self.transfers/'transfer.abcdefghijkl';self.transfer.mkdir();(self.transfer/'data').mkdir()
        self.env=dict(os.environ,RESUSFS_DATA_DIR=str(self.base),RESUSFS_TRANSFER_DIR=str(self.transfers))
    def tearDown(self):self.temp.cleanup()
    def call(self,api,*args,ok=True):
        result=subprocess.run(['sh',str(BACKEND/api),*args],env=self.env,text=True,capture_output=True,timeout=10)
        self.assertEqual(result.returncode==0,ok,result.stderr);return result.stdout
    def fixture(self):
        lines=[]
        for name,content in [('config.txt',b'new'),('new/fresh.txt',b'new file')]:
            path=self.transfer/'data'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(content)
            lines.append(f'{hashlib.sha256(content).hexdigest()} {len(content)} {base64.b64encode(name.encode()).decode()}\n')
        (self.transfer/'manifest').write_text(''.join(lines))
        result=self.call('archive-api.sh','preview',self.transfer.name)
        return dict(line.split('=',1) for line in result.splitlines())['plan']
    def test_all_mutation_apis_share_the_kernel_lock(self):
        digest=self.fixture()
        revision=hashlib.sha256(b'old').hexdigest()
        with (self.base/'.companion-write.lock').open('a') as owner:
            fcntl.flock(owner,fcntl.LOCK_EX|fcntl.LOCK_NB)
            self.call('client-api.sh','write','config',revision,'bmV3',ok=False)
            self.call('userhub-api.sh','stage','test.sh','postfs','1',ok=False)
            self.call('archive-api.sh','commit',self.transfer.name,digest,ok=False)
        self.assertEqual((self.base/'config.txt').read_text(),'old')
        self.call('client-api.sh','write','config',revision,'bmV3')
        self.call('userhub-api.sh','stage','test.sh','postfs','1')
        self.assertEqual((self.base/'config.txt').read_text(),'new')
    def test_sigkill_releases_lock_and_partial_restore_is_recoverable(self):
        digest=self.fixture()
        env=dict(self.env,RESUSFS_TEST_PAUSE_AFTER='1')
        process=subprocess.Popen(['sh',str(BACKEND/'archive-api.sh'),'commit',self.transfer.name,digest],env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        try:
            deadline=time.monotonic()+5
            while time.monotonic()<deadline:
                if process.poll() is not None:self.fail('Writer exited before test pause')
                state=Path(f'/proc/{process.pid}/stat').read_text().rsplit(') ',1)[1].split()[0]
                if state=='T':break
                time.sleep(.02)
            else:self.fail('Writer did not reach interruption point')
            self.assertEqual((self.base/'config.txt').read_text(),'new')
            self.call('client-api.sh','write','config',hashlib.sha256(b'new').hexdigest(),'eA==',ok=False)
            process.kill();process.wait(timeout=2)
            self.call('archive-api.sh','rollback',self.transfer.name)
            self.assertEqual((self.base/'config.txt').read_text(),'old')
            self.assertFalse((self.base/'new/fresh.txt').exists())
            self.assertFalse((self.base/'new').exists())
            self.assertFalse(list(self.base.rglob('.companion-restore-file.*')))
            self.call('client-api.sh','write','config',hashlib.sha256(b'old').hexdigest(),'b2s=')
        finally:
            if process.poll() is None:process.kill();process.wait(timeout=2)
    def test_preview_lock_contention_has_no_stale_directory(self):
        self.fixture()
        with (self.transfer/'.preview.lock').open('a') as owner:
            fcntl.flock(owner,fcntl.LOCK_EX|fcntl.LOCK_NB)
            self.call('archive-api.sh','preview',self.transfer.name,ok=False)
        self.call('archive-api.sh','preview',self.transfer.name)
        self.assertFalse((self.transfer/'.preview-lock').exists())

if __name__=='__main__':unittest.main()
