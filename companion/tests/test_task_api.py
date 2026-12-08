# SPDX-License-Identifier: GPL-3.0-only
import base64
import os
from pathlib import Path
import subprocess
import tempfile
import time
import unittest

API = Path(__file__).resolve().parents[1] / 'backend/task-api.sh'
class TaskAPI(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.root=Path(self.temp.name)
        (self.root/'scripts').mkdir()
        self.env=dict(os.environ,RESUSFS_DATA_DIR=str(self.root))
    def tearDown(self): self.temp.cleanup()
    def call(self,*args,ok=True):
        r=subprocess.run(['sh',str(API),*args],env=self.env,text=True,capture_output=True,timeout=5)
        self.assertEqual(r.returncode==0,ok,r.stderr)
        return r.stdout.strip()
    def start(self,text):
        (self.root/'scripts/test.sh').write_text(text)
        return self.call('start','test.sh')
    def poll(self,job): return dict(line.split('=',1) for line in self.call('poll',job).splitlines())
    def finish(self,job):
        deadline=time.monotonic()+4
        while time.monotonic()<deadline:
            state=self.poll(job)
            if state['state']!='running': return state
            time.sleep(.02)
        self.fail('Task did not finish')
    def test_live_output_exit_and_script_location(self):
        job=self.start('echo first; sleep .3; echo last; printf \"%s\\n\" \"$0\"; exit 7\n')
        initial=self.poll(job)
        self.assertIn(b'first',base64.b64decode(initial['output']))
        final=self.finish(job)
        self.assertEqual(final['exit'],'7')
        self.assertEqual(base64.b64decode(final['output']),('first\nlast\n'+str(self.root/'scripts/test.sh')+'\n').encode())
    def test_cancel_only_owned_group_and_no_replay(self):
        unrelated=subprocess.Popen(['sleep','10'])
        try:
            job=self.start('echo started; sleep 10; echo BAD\n')
            self.call('cancel',job)
            final=self.finish(job)
            self.assertEqual(final['state'],'cancelled')
            self.assertNotIn(b'BAD',base64.b64decode(final['output']))
            self.assertIsNone(unrelated.poll())
            self.call('cancel',job,ok=False)
        finally:
            unrelated.terminate();unrelated.wait()
    def test_identity_mismatch_prevents_signalling(self):
        job=self.start('sleep .3\n')
        directory=self.root/'.companion-tasks'/job
        original=(directory/'identity').read_text()
        (directory/'identity').write_text(f'{os.getpid()} 0\n')
        self.call('cancel',job,ok=False)
        (directory/'identity').write_text(original)
        self.finish(job)
    def test_invalid_name_and_link(self):
        self.call('start','../bad.sh',ok=False)
        (self.root/'scripts/bad.sh').symlink_to('/dev/null')
        self.call('start','bad.sh',ok=False)
        self.call('poll','task.../..',ok=False)

if __name__=='__main__': unittest.main()
