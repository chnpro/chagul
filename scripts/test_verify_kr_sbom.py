"""Run after assembleStableNoAccessibilityRelease. Mutations stay in memory."""
import json
from pathlib import Path
import runpy
import unittest

checker = runpy.run_path(str(Path(__file__).with_name('verify-kr-sbom.py')))
build = checker['BUILD']
variant = 'stableNoAccessibilityRelease'
table = 'vendored:emoji-min-api'


class SbomDiagnosticsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.raw = (build / 'generated/assets/generateStableNoAccessibilityReleaseSbom'
                   / 'plektra-sbom.cdx.json').read_bytes()
        cls.record = json.loads((build / 'private/build-info' / (variant + '.json')).read_text())

    def setUp(self):
        self.doc = json.loads(self.raw)
        self.entries = self.doc['components']
        self.api = next(c for c in self.entries if c['bom-ref'] == table)

    def rejected(self, *parts):
        with self.assertRaises(ValueError) as failure:
            checker['check_bom'](json.dumps(self.doc).encode(), self.record)
        for part in parts:
            self.assertIn(part, str(failure.exception))

    def test_valid_table_without_group(self):
        self.assertNotIn('group', self.api)
        checker['check_bom'](self.raw, self.record)

    def test_unknown_bundled_component(self):
        self.entries.append({'type': 'data', 'name': 'Example', 'bom-ref': 'vendored:unknown'})
        self.rejected('unexpected component', 'vendored:unknown')

    def test_missing_maven_fields(self):
        lib = next(c for c in self.entries if c['bom-ref'].startswith('pkg:maven/'))
        for key in ('group', 'name', 'version', 'purl', 'hashes'):
            with self.subTest(key=key):
                value = lib.pop(key)
                self.rejected(lib['bom-ref'], 'missing field', key)
                lib[key] = value

    def test_missing_identifier(self):
        index = self.entries.index(self.api)
        del self.api['bom-ref']
        self.rejected(f'components[{index}]', 'bom-ref')

    def test_missing_table(self):
        self.entries.remove(self.api)
        self.rejected('missing component', table)

    def test_missing_table_edge(self):
        root = self.doc['metadata']['component']['bom-ref']
        next(d for d in self.doc['dependencies'] if d['ref'] == root)['dependsOn'].remove(table)
        self.rejected(root, 'dependsOn', table)

    def test_missing_or_broadened_scope(self):
        for ref in checker['CONTRIBUTION_SCOPE']:
            entry = next(c for c in self.entries if c['bom-ref'] == ref)
            fields = entry['properties']
            scope = next(p for p in fields if p['name'] == 'chagul:contributionScope')
            with self.subTest(ref=ref):
                fields.remove(scope)
                self.rejected(ref, 'invalid contribution scope')
                fields.append(dict(scope, value='GPL-3.0-only'))
                self.rejected(ref, 'invalid contribution scope')
                fields[-1] = scope
                entry['licenses'] = [{'license': {'id': 'GPL-3.0-only'}}]
                self.rejected(ref, 'unsubstantiated licenses')
                del entry['licenses']

    def test_catalog_digest_is_bound_to_the_display_revision(self):
        entry = next(c for c in self.entries if c['bom-ref'] == checker['CATALOG'])
        entry['hashes'][0]['content'] = '0' * 64
        self.rejected(checker['CATALOG'], 'incorrect catalog provenance')

    def test_no_new_scope_for_artwork(self):
        ref = 'vendored:chagul-d1'
        entry = next(c for c in self.entries if c['bom-ref'] == ref)
        entry['properties'].append({'name': 'chagul:contributionScope', 'value': 'GPL-3.0-only'})
        self.rejected(ref, 'invalid contribution scope')

    def test_unsubstantiated_license(self):
        self.api['licenses'] = [{'license': {'id': 'MIT'}}]
        self.rejected(table, 'unsubstantiated licenses')


if __name__ == '__main__':
    unittest.main()

