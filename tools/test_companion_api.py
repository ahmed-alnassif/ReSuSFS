#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
import os
import base64
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT=Path(__file__).resolve().parents[1]/'companion/backend/companion.sh'

class CompanionAPI(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.base=Path(self.tmp.name)
        self.mod=self.base/'ReSuSFS';self.mod.mkdir()
        (self.mod/'module.prop').write_text('version=test\nauthor=upstream\n')
        self.driver=self.base/'driver';self.driver.mkdir()
        self.proc=self.base/'proc';self.proc.mkdir()
        self.list=self.base/'contexts'
        self.data=self.base/'data';self.data.mkdir()
        self.binary=self.base/'susfs'
        self.env=dict(os.environ,RESUSFS_MODDIR=str(self.mod),RESUSFS_LKM_DIR=str(self.driver),RESUSFS_PROC=str(self.proc),RESUSFS_CTX_LIST=str(self.list),RESUSFS_DATA_DIR=str(self.data),RESUSFS_SUSFS_BIN=str(self.binary))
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
    def test_status_reads_capabilities_and_saved_counts_without_writing(self):
        self.binary.write_text('#!/bin/sh\ncase "$2" in version) echo v2.3.0 ;; variant) echo test ;; enabled_features) printf "FEATURE_A\\nFEATURE_B\\n" ;; esac\n');self.binary.chmod(0o700)
        (self.data/'sus_paths.txt').write_text('# comment\n/path\n/other # inline\n')
        (self.data/'scripts_postfs.txt').write_text('a.sh\n!disabled.sh\n')
        (self.data/'scripts_bootcompleted.txt').write_text('a.sh\nb.sh\n')
        (self.mod/'ReSuSFS.sh').write_text('echo status_would_write >> "$RESUSFS_MODDIR/written"\n')
        before=(self.mod/'module.prop').read_bytes()
        result=self.run_api('status');self.assertEqual(result.returncode,0,result.stderr)
        values=dict(line.split('=',1) for line in result.stdout.splitlines())
        self.assertEqual(values['susfs_version'],'v2.3.0');self.assertEqual(values['variant'],'test')
        self.assertEqual(base64.b64decode(values['features64']),b'FEATURE_A\nFEATURE_B')
        self.assertEqual(values['count_sus_paths'],'2');self.assertEqual(values['enabled_boot_entries'],'2')
        self.assertEqual((self.mod/'module.prop').read_bytes(),before);self.assertFalse((self.mod/'written').exists())
    def test_status_supports_literal_module_binary_path_without_sourcing(self):
        self.env.pop('RESUSFS_SUSFS_BIN')
        self.binary.write_text('#!/bin/sh\n[ "$2" != version ] || echo custom-version\n');self.binary.chmod(0o700)
        (self.mod/'ReSuSFS.sh').write_text(f'SUSFS_BIN="{self.binary}"\necho BAD > "{self.mod}/sourced"\n')
        result=self.run_api('status')
        self.assertEqual(result.returncode,0,result.stderr);self.assertIn('susfs_version=custom-version',result.stdout)
        self.assertFalse((self.mod/'sourced').exists())

    def test_reboot_delegates_only_when_explicitly_called(self):
        stub=self.base/'reboot';stub.write_text('#!/bin/sh\necho invoked > "$RESUSFS_MODDIR/rebooted"\n');stub.chmod(0o700)
        self.env['RESUSFS_REBOOT_CMD']=str(stub)
        self.run_api('status');self.assertFalse((self.mod/'rebooted').exists())
        self.assertEqual(self.run_api('reboot').returncode,0);self.assertTrue((self.mod/'rebooted').exists())

    def test_unknown_action_fails(self):self.assertNotEqual(self.run_api('arbitrary-command').returncode,0)

if __name__=='__main__':unittest.main()
