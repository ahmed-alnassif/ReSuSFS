# SPDX-License-Identifier: GPL-3.0-only
import base64
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

API = Path(__file__).resolve().parents[1] / 'backend/userhub-api.sh'
class UserHubAPI(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        (self.root/'scripts').mkdir()
        self.script = self.root/'scripts/test.sh'
        self.script.write_text('#!/system/bin/sh\n#title=My test\n#tags=test,tools\nexit 0\n')
        (self.root/'ReSuSFS.sh').write_text('echo synced\n')
        self.env = dict(os.environ, RESUSFS_DATA_DIR=str(self.root), RESUSFS_MODDIR=str(self.root))
    def tearDown(self): self.temp.cleanup()
    def call(self,*args,ok=True):
        r=subprocess.run(['sh',str(API),*args],env=self.env,text=True,capture_output=True)
        self.assertEqual(r.returncode==0,ok,r.stderr)
        return r.stdout
    def test_list_does_not_rewrite_scripts(self):
        before=self.script.read_bytes()
        fields=self.call('list').strip('\n').split('\t')
        self.assertEqual(fields[0],'test.sh')
        self.assertEqual(base64.b64decode(fields[2]),b'My test')
        self.assertEqual(base64.b64decode(fields[5]),b'test,tools')
        self.assertEqual(before,self.script.read_bytes())
    def test_stage_preserves_unrelated_entries(self):
        stage=self.root/'scripts_bootcompleted.txt'
        stage.write_text('# kept\nother.sh\n!test.sh\n')
        self.call('stage','test.sh','bootcompleted','1')
        self.assertEqual(stage.read_text(),'# kept\nother.sh\ntest.sh\n')
        self.call('stage','test.sh','bootcompleted','0')
        self.assertEqual(stage.read_text(),'# kept\nother.sh\n!test.sh\n')
    def test_schedule_and_validation(self):
        cron=self.root/'scripts_cron.txt'
        cron.write_text('0 3 * * * other.sh\n')
        self.call('schedule','test.sh','minutes','5')
        self.assertIn('*/5 * * * * test.sh\n',cron.read_text())
        self.call('schedule','test.sh','daily','08:05')
        self.assertEqual(cron.read_text(),'0 3 * * * other.sh\n5 8 * * * test.sh\n')
        before=cron.read_bytes()
        self.call('schedule','test.sh','daily','24:00',ok=False)
        self.call('schedule','test.sh','minutes','60',ok=False)
        self.call('schedule','test.sh','minutes','1; touch bad',ok=False)
        self.assertEqual(before,cron.read_bytes())
        self.call('schedule','test.sh','off','')
        self.assertEqual(cron.read_text(),'0 3 * * * other.sh\n')
    def test_delete_requires_current_revision_and_disabled_references(self):
        revision=hashlib.sha256(self.script.read_bytes()).hexdigest()
        self.call('delete','test.sh','wrong',ok=False)
        self.call('stage','test.sh','postfs','1')
        self.call('delete','test.sh',revision,ok=False)
        self.call('stage','test.sh','postfs','0')
        self.call('delete','test.sh',revision)
        self.assertFalse(self.script.exists())
        self.assertEqual(len(list(self.root.glob('.companion-deleted-script.*'))),1)
    def test_list_reports_latest_scheduler_record_without_modifying_log(self):
        log=self.root/'cron.log'
        content='[2026-12-08 12:00:00] END test.sh exit=0\n[2026-12-08 12:01:00] END other.sh exit=9\n[2026-12-08 12:02:00] END test.sh exit=7\n'
        log.write_text(content)
        fields=self.call('list').strip('\n').split('\t')
        self.assertEqual(len(fields),10)
        self.assertEqual(base64.b64decode(fields[9]),b'[2026-12-08 12:02:00] END test.sh exit=7')
        self.assertEqual(log.read_text(),content)

    def test_logs_filter_exact_script_name_and_keep_recovery(self):
        log=self.root/'cron.log'
        content='[t] START testXsh\nother output\n[t] END testXsh exit=0\n[t] START test.sh\nmy output\n[t] END test.sh exit=7\n'
        log.write_text(content)
        selected=self.call('logs','test.sh')
        self.assertIn('my output',selected)
        self.assertNotIn('other output',selected)
        self.call('clear-logs','all')
        self.assertEqual(log.read_text(),'')
        backup=list(self.root.glob('.companion-before-log.*'))
        self.assertEqual(backup[0].read_text(),content)

    def test_explicit_schedule_sync_uses_existing_backend(self):
        (self.root/'ReSuSFS.sh').write_text('printf "%s\\n" "$@"\n')
        self.assertEqual(self.call('sync-schedules').strip(),'--sync-cron-scripts')

    def test_linked_state_file_rejected(self):
        outside=self.root/'outside';outside.write_text('unchanged')
        (self.root/'scripts_postfs.txt').symlink_to(outside)
        self.call('stage','test.sh','postfs','1',ok=False)
        self.assertEqual(outside.read_text(),'unchanged')

if __name__=='__main__': unittest.main()
