#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT=Path(__file__).resolve().parents[1]/'module/companion.sh'

class CompanionAPI(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.base=Path(self.tmp.name)
        self.mod=self.base/'ReSuSFS';self.mod.mkdir()
        (self.mod/'module.prop').write_text('version=test\nauthor=upstream\n')
        self.driver=self.base/'driver';self.driver.mkdir()
        self.proc=self.base/'proc';self.proc.mkdir()
        self.list=self.base/'contexts'
        self.env=dict(os.environ,RESUSFS_MODDIR=str(self.mod),RESUSFS_LKM_DIR=str(self.driver),RESUSFS_PROC=str(self.proc),RESUSFS_CTX_LIST=str(self.list))
    def tearDown(self):self.tmp.cleanup()
    def run_api(self,*args):
        return subprocess.run(['sh',str(SCRIPT),*args],env=self.env,capture_output=True,text=True,timeout=10)
    def test_status_without_driver_is_explicit(self):
        r=self.run_api('status');self.assertEqual(r.returncode,0)
        self.assertIn('name=ReSuSFS',r.stdout);self.assertIn('loaded=0',r.stdout)
        self.assertFalse(self.list.exists())
    def test_context_list_is_read_only(self):
        self.assertEqual(self.run_api('contexts','list').returncode,0)
        self.assertFalse(self.list.exists())
    def test_context_mutation_requires_provider(self):
        self.assertNotEqual(self.run_api('contexts','add','ksu').returncode,0)
    def test_invalid_type_never_reaches_driver(self):
        (self.proc/'susfs_selinux_ctx').touch()
        (self.driver/'selinux_ctx.sh').write_text('echo invoked > "$RESUSFS_LKM_DIR/called"\n')
        self.assertNotEqual(self.run_api('contexts','add','x;id').returncode,0)
        self.assertFalse((self.driver/'called').exists())
    def test_valid_type_delegates_without_duplicating_state(self):
        (self.proc/'susfs_selinux_ctx').touch()
        (self.driver/'selinux_ctx.sh').write_text('printf "%s %s" "$1" "$2" > "$RESUSFS_LKM_DIR/called"\n')
        self.assertEqual(self.run_api('contexts','add','ksu').returncode,0)
        self.assertEqual((self.driver/'called').read_text(),'add ksu')
        self.assertFalse(self.list.exists())
    def test_unknown_action_fails(self):self.assertNotEqual(self.run_api('arbitrary-command').returncode,0)

if __name__=='__main__':unittest.main()
