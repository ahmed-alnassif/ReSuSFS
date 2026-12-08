#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Exercise generated Android resources against the actual shared catalogs."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

BASE=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('native_locales',BASE/'tools/generate_locales.py')
locales=importlib.util.module_from_spec(spec);spec.loader.exec_module(locales)

class LocaleTests(unittest.TestCase):
    def setUp(self):
        self.temporary=tempfile.TemporaryDirectory();self.addCleanup(self.temporary.cleanup)
        self.output=Path(self.temporary.name)/'generated';self.report=locales.generate(self.output)
    def entries(self,qualifier):
        return {node.attrib['name']:node.text for node in ET.parse(self.output/'res'/qualifier/'native_strings.xml').getroot()}
    def test_catalog_and_fallback(self):
        catalog=json.loads((locales.CATALOG/'languages.json').read_text())
        config=ET.parse(self.output/'res/xml/locales_config.xml').getroot()
        self.assertEqual(list(catalog),[node.attrib['{http://schemas.android.com/apk/res/android}name'] for node in config])
        english=self.entries('values')
        for code,coverage in self.report.items():
            translated=self.entries('values-b+'+code.replace('-','+'))
            self.assertTrue(translated.keys()<=english.keys())
            self.assertEqual(len(translated),coverage['translated'])
            self.assertEqual(len(english),coverage['total'])
        # Empty upstream catalogs stay partial; never invent full coverage.
        self.assertLess(self.report['es-ES']['translated'],self.report['es-ES']['total'])
    def test_shared_translations_and_brand(self):
        for code,key,caption in [('fr-FR','footer_home','Home'),('ar','footer_more','More'),('fr-FR','control_panel_language','Language')]:
            value=locales.values(locales.CATALOG/'strings'/f'{code}.xml')[key]
            expected='"'+value.replace('\\','\\\\').replace('"','\\"').replace("'","\\'").replace('\n','\\n')+'"'
            self.assertEqual(expected,self.entries('values-b+'+code.replace('-','+'))[locales.resource_name(caption)])
        self.assertEqual('"ReSuSFS"',self.entries('values')[locales.resource_name('ReSuSFS')])
    def test_unknown_user_content_not_registered(self):
        java=(self.output/'src/io/github/nataphon_ktsystems/resusfs/companion/NativeLabels.java').read_text()
        self.assertNotIn('my_private_script.sh',java)
        self.assertNotIn('ksu_file',java)
        self.assertIn('IDS.get(source)',java)
    def test_deterministic_and_xml_escaping(self):
        before={str(path.relative_to(self.output)):path.read_bytes() for path in self.output.rglob('*') if path.is_file()}
        locales.generate(self.output)
        after={str(path.relative_to(self.output)):path.read_bytes() for path in self.output.rglob('*') if path.is_file()}
        self.assertEqual(before,after)
        path=self.output/'edge.xml';locales.resource_file(path,{'example':'\"hi\" & <tag> \'quote\' \\path\nnext'})
        value=ET.parse(path).getroot()[0].text
        self.assertEqual('"\\"hi\\" & <tag> \\\'quote\\\' \\\\path\\nnext"',value)

if __name__=='__main__':unittest.main()
