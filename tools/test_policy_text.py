#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Host-side validation, ownership and literal file-transformation tests."""
import os
import shlex
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / 'examples/userhub/policy-text-views.sh'
FILES = ('/vendor/etc/selinux/vendor_sepolicy.cil',
         '/system_ext/etc/selinux/system_ext_sepolicy.cil',
         '/vendor/etc/selinux/vendor_file_contexts')


class PolicyTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.base = Path(self.tmp.name)
        self.state = self.base/'state'
        self.cache = self.base/'views'
        self.node = self.base/'node'
        self.node.write_text('(empty)\n')
        self.sources = self.base/'sources'
        for name in FILES:
            source = self.sources/name.lstrip('/')
            source.parent.mkdir(parents=True, exist_ok=True)
            source.write_text('(type hal_lineage)\nlineage lineage end\n')
            source.chmod(0o644)
        tools = self.base/'bin'
        tools.mkdir()
        for name, body in {'ls': 'echo u:object_r:vendor_configs_file:s0', 'chcon': 'exit 0'}.items():
            path = tools/name
            path.write_text('#!/bin/sh\n'+body+'\n')
            path.chmod(0o755)
        self.env = dict(os.environ, POLICY_STATE=str(self.state), POLICY_NODE=str(self.node),
                        POLICY_SOURCE_ROOT=str(self.sources), POLICY_CACHE=str(self.cache), POLICY_LOCK=str(self.base/"lock"), POLICY_LABEL_LS=str(tools/"ls"), POLICY_CHCON=str(tools/"chcon"), PATH=str(tools)+':'+os.environ['PATH'])

    def tearDown(self):
        self.tmp.cleanup()

    def run_script(self, *args):
        return subprocess.run(shlex.split(os.environ.get('TEST_SHELL', 'sh')) + [str(SCRIPT), *args], env=self.env,
                              capture_output=True, text=True, timeout=10)

    def add_rule(self):
        self.assertEqual(self.run_script('add', 'lineage', 'stockos').returncode, 0)

    def test_userhub_no_argument_run_applies_and_reports(self):
        self.add_rule()
        self.assertEqual(self.run_script('enable').returncode, 0)
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('enabled=1', result.stdout)
        self.assertIn('rules_match=1', result.stdout)

    def test_status_does_not_create_configuration(self):
        result = self.run_script('status')
        self.assertEqual(result.returncode, 0)
        self.assertIn('enabled=0', result.stdout)
        self.assertFalse(self.state.exists())

    def test_invalid_or_injectable_rule_does_not_touch_kernel_or_rules(self):
        for source, replacement in [('lineage', 'short'), ('a;id', 'xxxx'), ('a.*', 'bbb'), ('same', 'same')]:
            self.assertNotEqual(self.run_script('add', source, replacement).returncode, 0)
        self.assertFalse((self.state/'rules').exists())
        self.assertEqual(self.node.read_text(), '(empty)\n')

    def test_disabled_add_only_saves(self):
        self.add_rule()
        self.assertEqual((self.state/'rules').read_text(), 'lineage|stockos\n')
        self.assertEqual(self.node.read_text(), '(empty)\n')

    def test_enable_requires_configuration(self):
        self.assertNotEqual(self.run_script('enable').returncode, 0)
        self.assertFalse((self.state/'enabled').exists())

    def test_literal_transform_and_original_preservation(self):
        self.add_rule()
        result = self.run_script('enable')
        self.assertEqual(result.returncode, 0, result.stderr)
        for name in FILES:
            self.assertIn('lineage', (self.sources/name.lstrip('/')).read_text())
            copy = self.cache/Path(name).name
            self.assertEqual(copy.read_text(), '(type hal_stockos)\nstockos stockos end\n')
        self.assertTrue(self.node.read_text().startswith('add_open_redirect '))
        # Fake proc writes aren't kernel acceptance. Status must not report them active.
        self.assertIn('active_files=0', self.run_script('status').stdout)

    def test_another_modules_redirect_is_not_overwritten(self):
        self.add_rule()
        before = FILES[0]+' -> /another/module/copy uid=3 (ino=1)\n'
        self.node.write_text(before)
        self.assertNotEqual(self.run_script('enable').returncode, 0)
        self.assertEqual(self.node.read_text(), before)

    def test_disable_preserves_unrelated_rules(self):
        self.add_rule()
        before = '/system/etc/hosts -> /another/hosts uid=3 (ino=2)\n'
        self.node.write_text(before)
        self.assertEqual(self.run_script('disable').returncode, 0)
        self.assertEqual(self.node.read_text(), before)

    def test_disable_removes_only_current_owned_destination(self):
        self.add_rule()
        self.node.write_text(FILES[0]+' -> '+str(self.cache/Path(FILES[0]).name)+' uid=3 (ino=2)\n')
        self.assertEqual(self.run_script('disable').returncode, 0)
        self.assertEqual(self.node.read_text(), 'del '+FILES[0]+'\n')

    def test_invalid_saved_rule_fails_before_kernel_write(self):
        self.add_rule()
        (self.state/'rules').write_text('lineage|short\n')
        self.assertNotEqual(self.run_script('enable').returncode, 0)
        self.assertEqual(self.node.read_text(), '(empty)\n')

    def test_failed_update_reports_saved_rules_differ_from_applied(self):
        self.add_rule()
        self.assertEqual(self.run_script('enable').returncode, 0)
        self.assertIn('rules_match=1', self.run_script('status').stdout)
        (self.sources/FILES[-1].lstrip('/')).unlink()
        self.assertNotEqual(self.run_script('add', 'custom', 'stock_').returncode, 0)
        self.assertIn('custom|stock_', (self.state/'rules').read_text())
        self.assertIn('rules_match=0', self.run_script('status').stdout)

    def test_symlink_view_directory_is_rejected(self):
        self.add_rule()
        elsewhere = self.base/'elsewhere'
        elsewhere.mkdir()
        self.cache.symlink_to(elsewhere, target_is_directory=True)
        self.assertNotEqual(self.run_script('enable').returncode, 0)
        self.assertEqual(self.node.read_text(), '(empty)\n')
        self.assertEqual(list(elsewhere.iterdir()), [])

    def test_missing_source_does_not_register_partial_views(self):
        self.add_rule()
        (self.sources/FILES[-1].lstrip('/')).unlink()
        self.assertNotEqual(self.run_script('enable').returncode, 0)
        self.assertEqual(self.node.read_text(), '(empty)\n')

    def test_last_enabled_rule_cannot_be_removed(self):
        self.add_rule()
        self.assertEqual(self.run_script('enable').returncode, 0)
        self.assertNotEqual(self.run_script('remove', 'lineage').returncode, 0)
        self.assertEqual((self.state/'rules').read_text(), 'lineage|stockos\n')


if __name__ == '__main__':
    unittest.main()
