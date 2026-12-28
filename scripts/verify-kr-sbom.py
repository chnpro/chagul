#!/usr/bin/env python3
"""Check the actual Chagul APK/AAB against its local build record, without network access."""
import argparse
import gzip
import hashlib
import json
from pathlib import Path
import re
import zipfile

ASSET = 'assets/plektra-sbom.cdx.json'
BUILD = Path(__file__).resolve().parents[1] / 'app/build'
DECLARED = {
    'vendored:aosp-latinime:127336e9f29d69607eab55982324b210279ae8c5': 'Apache-2.0',
    'vendored:material-icons': 'Apache-2.0',
    'vendored:unicode-cldr-annotations:49.0.0': 'Unicode-3.0',
    'vendored:unicode-ucd-emoji:18.0': 'Unicode-3.0',
    'vendored:noto-emoji:v2026-09-24-unicode18_0': 'OFL-1.1',
}
FLUX_CODE = 'vendored:flux-keyboard-code:2.0.0'
CLDR = 'vendored:unicode-cldr-annotations:49.0.0'
SYMBOLS = 'vendored:symbol-shortcodes'
EMOJI_ASSET = 'assets/common/emoji_shortcodes.json'
SYMBOL_ASSET = 'assets/common/symbol_shortcodes.json'
EMOJI_SHA = '4ef47e08b13e8d862824b6b5b7b0734a1acfccb21a721f688295269538d92918'
SYMBOL_SHA = '0bb929db518c189119bc259cb5044df2edfedfeacac55232281f5489b14e94b2'
FLUX_PROJECT = 'https://github.com/Flux-Sniffer-Mods/Flux-Keyboard'
FLUX_COMPARISON = 'https://github.com/simpleedev/Flux-Keyboard/tree/9394cad7f3d660d08781d7520af7725baa17a48f'
FLUX_SECOND = 'https://github.com/simpleedev/Flux-Keyboard/tree/ed5e48dbbfefcd9aadb55563a6f4152dfff5f429'
HELIBOARD = 'https://github.com/HeliBorg/HeliBoard/tree/b903e10b126ea72bf70cc537d989ef5f2cb6cf31'
PASTIERA_MIN = 'https://github.com/pkb-rocks/plektra/commit/66864c4984d755da3f3defc62eb3b530ce144a98'
MIN_API = 'assets/common/emoji/minApi.txt'
MIN_API_SHA = '768687b46289fc23b5f36b7e1e859a94871f4edd8bdf011289a1726b2fcc7edc'
PORT = 'https://github.com/pkb-rocks/plektra/commit/57ca28bb203eb27d6f736d0abe323036b1057a03'
MATERIAL_LICENSE = 'https://raw.githubusercontent.com/google/material-design-icons/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/LICENSE'
VECTORS = 'vendored:local-vectors'
MATERIAL = 'vendored:material-icons'
# SHA-256 of sorted source checksums, each line formatted as "<sha256>  <filename>\n".
VECTOR_GROUPS = {
    MATERIAL: (30, "c91efc4597926bebfa64a97ab991fa83a5867538bb9342e0d2cec34e43574301"),
    VECTORS: (8, "d130637299f7b548308768db0225351cec59ff6b17bacea78f13d554e781852d"),
}
CAPTIONS = 'vendored:tutorial-captions'
CAPTION_HASHES = {
    'with': '6679944baf6a8cac57a263518f5ada1215aef3a8756dbd15beb476b5837eaf60',
    'without': '2324676b7c41b2dbaedba3b62e9eb720108d77479530b74a5bb682d46aa127c1',
}
CATALOG = 'vendored:dictionary-catalog'
CATALOG_SHA = 'd2a4fa9dc681cd49b7a7bb3fdfe93f645c2293236cdda0744c482ff55a217343'
CONTRIBUTION_SCOPE = {
    'vendored:emoji-min-api': 'GPL-3.0-only applies solely to new contributions to the policy tools, table structure, rules and output that chnpro owns and can license. Unicode data retain Unicode License v3. Earlier contributions retain their terms.',
    CATALOG: 'GPL-3.0-only applies solely to new display text that chnpro owns and can license. Upstream technical fields and dictionary files are outside this grant.',
}
# Mixed components never carry a license assertion for the entire file.
REVIEWED_COMPONENTS = {
    FLUX_CODE, 'vendored:chagul-d1', 'vendored:training-content', SYMBOLS,
    'vendored:emoji-min-api', 'vendored:keyboard-tables',
    'vendored:dictionary-catalog', 'vendored:parcel-parser',
}
PSL = 'vendored:okhttp-public-suffix-list'
PSL_ENTRY = 'okhttp3/internal/publicsuffix/publicsuffixes.gz'
OKHTTP = 'pkg:maven/com.squareup.okhttp3/okhttp@4.11.0'
COMMONMARK = {'pkg:maven/com.atlassian.commonmark/' + name + '@0.13.0'
              for name in ('commonmark', 'commonmark-ext-gfm-strikethrough', 'commonmark-ext-gfm-tables')}

SHIZUKU = {
    'pkg:maven/dev.rikka.shizuku/api@13.1.5':
        '4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b',
    'pkg:maven/dev.rikka.shizuku/provider@13.1.5':
        'b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3',
    'pkg:maven/dev.rikka.shizuku/aidl@13.1.5':
        '33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963',
    'pkg:maven/dev.rikka.shizuku/shared@13.1.5':
        '4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635',
}
MIT_SOURCE = 'https://raw.githubusercontent.com/RikkaApps/Shizuku-API/01e08879d58a5cb11a333535c6ddce9f7b7c88ff/LICENSE'
TRAINING_DOC = 'https://raw.githubusercontent.com/pkb-rocks/plektra/fc54597c5492fe6682aac9816a4b9b14851ed8a9/docs/typing-training.md#generated-texts'
PSL_SOURCE = 'https://raw.githubusercontent.com/publicsuffix/list/a312abe0e11421aff8fe909a5e02f36b7c5d28de/public_suffix_list.dat'
PSL_SHA = '9af43e9995ec749e7a30eec4e5a87770d7e2027847084a07cca82060eff0c791'
PSL_BODY_SHA = '5beda335cfa1a9a9f84c4d17f2267ad7304c3c23d14d41256032d78db274431f'
PSL_DAT_SHA = 'e8b273972eb5a70e888bd3e7d7c5b9b04e600a59d69def9136a74d70ae6fcdd3'
OKHTTP_SHA = 'ee8f6bd6cd1257013d748330f4ca147638a9fbcb52fb388d5ac93cf53408745d'

def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, 'duplicate key or reference')
        result[key] = value
    return result


def required(obj, owner, *fields):
    require(isinstance(obj, dict), f'{owner} must be an object')
    for field in fields:
        require(field in obj and obj[field] is not None, f'{owner} missing field {field}')


def indexed(rows, label, key, *fields):
    require(isinstance(rows, list), f'{label} must be an array')
    result = {}
    for i, row in enumerate(rows):
        where = f'{label}[{i}]'
        required(row, where, key)
        ref = row[key]
        require(isinstance(ref, str) and ref.strip(), f'{where} invalid field {key}')
        require(ref not in result, f'{label} duplicate {key} {ref!r}')
        required(row, f'{label} {ref!r}', *fields)
        result[ref] = row
    return result


def properties(component):
    ref = component['bom-ref']
    required(component, ref, 'properties')
    rows = indexed(component['properties'], f'{ref} properties', 'name', 'value')
    for key, row in rows.items():
        require(isinstance(row['value'], str), f'{ref} invalid property {key!r} value')
    return {key: row['value'] for key, row in rows.items()}


def check_vectors(component):
    ref = component['bom-ref']
    count, expected = VECTOR_GROUPS[ref]
    fields = properties(component)
    prefix = 'chagul:sourceXmlSha256:'
    files = {k[len(prefix):]: fields.pop(k) for k in list(fields) if k.startswith(prefix)}
    require(len(files) == count and all(re.fullmatch(r'[a-z0-9_]+\.xml', k)
                                        and re.fullmatch('[0-9a-f]{64}', v) for k, v in files.items()),
            'invalid vector source list')
    lines = ''.join(f'{files[k]}  {k}\n' for k in sorted(files))
    require(hashlib.sha256(lines.encode()).hexdigest() == expected, 'vector source hash mismatch')
    if ref == MATERIAL:
        require(fields == {'chagul:adaptedFrom': MATERIAL_LICENSE.split('/')[-2], 'chagul:modified': '2026-12-27'}
                and component['externalReferences'] == [{'type': 'website', 'url': 'https://github.com/google/material-design-icons'}],
                'incorrect Material revision or source')
    else:
        require(fields == {'chagul:origin': 'project-created', 'chagul:drawn': '2026-12-27'}
                and component['name'] == 'Chagul interface drawings' and component['type'] == 'data'
                and 'licenses' not in component and 'externalReferences' not in component,
                'incorrect project vector provenance')


def check_bom(raw, expected):
    bom = json.loads(raw, object_pairs_hook=unique)
    required(bom, 'SBOM', 'bomFormat', 'specVersion', 'version', 'metadata', 'components', 'dependencies')
    required(bom['metadata'], 'metadata', 'component')
    required(expected, 'build record', 'android:applicationId', 'versionName', 'product')
    require(bom['bomFormat'] == 'CycloneDX' and bom['specVersion'] == '1.6'
            and type(bom['version']) is int and bom['version'] == 1, 'invalid CycloneDX header')
    app = bom['metadata']['component']
    required(app, 'metadata.component', 'type', 'name', 'version', 'purl', 'bom-ref', 'licenses')
    root = 'pkg:generic/' + expected['android:applicationId'] + '@' + expected['versionName'].replace('+', '%2B')
    require(app['type'] == 'application' and app['name'] == expected['product'] == 'Chagul 챠글'
            and app['version'] == expected['versionName'] and app['purl'] == app['bom-ref'] == root,
            'wrong application')
    require(app['licenses'] == [{'license': {'id': 'GPL-3.0-only'}}], 'unexpected project license')
    props = properties(app)
    require(props == {k: v for k, v in expected.items() if k.startswith(('android:', 'plektra:'))},
            'wrong build properties')
    components = indexed(bom['components'], 'components', 'bom-ref')
    require(root not in components and all(components), 'invalid component reference')
    libraries = set()
    bundled = set(DECLARED) | REVIEWED_COMPONENTS | {CAPTIONS, VECTORS}
    for ref, component in components.items():
        require(ref in bundled or ref == PSL or ref.startswith('pkg:maven/'),
                f'unexpected component bom-ref {ref!r}')
        required(component, ref, 'type', 'name')
        if ref == PSL or ref in DECLARED:
            required(component, ref, 'externalReferences', 'licenses')
        if ref in {FLUX_CODE, 'vendored:emoji-min-api', 'vendored:training-content', 'vendored:parcel-parser'}:
            required(component, ref, 'externalReferences')
        if ref == FLUX_CODE or ref.startswith('vendored:noto-emoji:'):
            required(component, ref, 'version')
        if ref in COMMONMARK or ref in SHIZUKU:
            required(component, ref, 'licenses', 'copyright')
        if ref in SHIZUKU:
            required(component, ref, 'externalReferences')
        if ref in {PSL, SYMBOLS, CATALOG, 'vendored:emoji-min-api'} or ref.startswith('pkg:maven/'):
            required(component, ref, 'hashes')
            require(isinstance(component['hashes'], list) and component['hashes'], f'{ref} invalid hashes')
            for index, item in enumerate(component['hashes']):
                required(item, f'{ref} hashes[{index}]', 'alg', 'content')
                require(isinstance(item['content'], str), f'{ref} invalid hashes[{index}].content')
        if ref == PSL:
            fields = properties(component)
            require(component['type'] == 'data'
                    and component['externalReferences'] == [{'type': 'website', 'url': PSL_SOURCE}]
                    and component['licenses'] == [{'license': {'id': 'MPL-2.0'}}]
                    and fields == {'chagul:archiveEntry': PSL_ENTRY, 'chagul:snapshotDate': '2023-02-15',
                                   'chagul:sourceSha256': PSL_DAT_SHA, 'chagul:uncompressedSha256': PSL_BODY_SHA}
                    and len(component['hashes']) == 1 and component['hashes'][0]['content'] == PSL_SHA
                    and component['hashes'][0]['alg'] == 'SHA-256'
                    and re.fullmatch('[0-9a-f]{64}', component['hashes'][0]['content']), 'invalid PSL record')
            continue
        if ref in VECTOR_GROUPS:
            check_vectors(component)
            if ref == VECTORS:
                continue
        if ref == CAPTIONS:
            fields = properties(component)
            require(component['type'] == 'data' and component['name'] == 'Chagul Titan 2 caption bar illustrations'
                    and 'licenses' not in component and 'externalReferences' not in component
                    and fields == {'chagul:origin': 'project-created', 'chagul:drawn': '2026-12-27',
                                   **{'chagul:' + k + 'Sha256': v for k, v in CAPTION_HASHES.items()}},
                    'incorrect caption image provenance')
            continue
        if ref in DECLARED:
            require(component['type'] == 'data' and component['externalReferences']
                    and component['licenses'] == [{'license': {'id': DECLARED[ref]}}],
                    'incorrect bundled attribution')
            if ref == CLDR:
                require(component['externalReferences'] == [{'type': 'website', 'url': 'https://github.com/unicode-org/cldr-json'}]
                        and component.get('properties') == [
                            {'name': 'chagul:derivedAsset', 'value': EMOJI_ASSET},
                            {'name': 'chagul:derivedSha256', 'value': EMOJI_SHA}]
                        and '4,241 English emoji aliases' in component.get('description', ''),
                        'incorrect CLDR index scope')
            if ref.startswith('vendored:noto-emoji:'):
                require(component['version'] == '2.057', 'unexpected font version')
            continue
        if ref in REVIEWED_COMPONENTS:
            review = properties(component)
            required(review, ref, 'chagul:licenseReview', 'chagul:evidence')
            require('licenses' not in component, f'{ref} unsubstantiated licenses')
            state = 'scoped' if ref in CONTRIBUTION_SCOPE else 'unresolved'
            require(review['chagul:licenseReview'] == state, f'{ref} invalid chagul:licenseReview')
            require(review.get('chagul:contributionScope') == CONTRIBUTION_SCOPE.get(ref),
                    f'{ref} invalid contribution scope')
            if ref == CATALOG:
                require(component['hashes'] == [{'alg': 'SHA-256', 'content': CATALOG_SHA}]
                        and all(x in review['chagul:evidence'] for x in (
                            '18 entries', '17 short descriptions', 'Scottish Gaelic retains an empty description',
                            '126 technical values', 'Plektra v2', 'No dictionary files')),
                        f'{ref} incorrect catalog provenance')
            require(component['type'] == ('library' if ref in {FLUX_CODE, 'vendored:parcel-parser'} else 'data')
                    and review['chagul:evidence'].strip(),
                    f'{ref} invalid type or chagul:evidence')
            if ref == 'vendored:training-content':
                require(component.get('externalReferences') == [{'type': 'documentation', 'url': TRAINING_DOC}],
                        'missing upstream practice declaration')
            if ref == FLUX_CODE:
                require(component['version'] == '2.0.0' and component.get('externalReferences') == [
                    {'type': 'website', 'url': FLUX_PROJECT}, {'type': 'vcs', 'url': FLUX_COMPARISON},
                    {'type': 'vcs', 'url': FLUX_SECOND}
                ], 'missing Flux source or comparison')
                require(all(item in review['chagul:evidence'] for item in (
                    'SymLayoutController.kt', 'SymbolSearch.kt', 'Pastiera', 'Exact checkout and grant unverified',
                    'ad62d4eb', 'seven pages of 23 symbols', 'PickerExtras.kt')),
                    'missing Flux scope or provenance limit')
            if ref == SYMBOLS:
                require(component['name'] == 'Manual symbol shortcodes'
                        and review['chagul:evidence'].startswith(SYMBOL_ASSET + '. 142 manual aliases')
                        and all(value in review['chagul:evidence'] for value in ('92a93573', '115 symbols', 'CLDR-derived'))
                        and component.get('hashes') == [{'alg': 'SHA-256', 'content': SYMBOL_SHA}],
                        'incorrect symbol alias scope')
            if ref == 'vendored:emoji-min-api':
                require('Device support is not guaranteed' in review['chagul:evidence'], 'missing API provenance limit')
                require(component.get('hashes') == [{'alg': 'SHA-256', 'content': MIN_API_SHA}]
                        and component.get('externalReferences') == [
                            {'type': 'website', 'url': 'https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt'},
                            {'type': 'website', 'url': 'https://www.unicode.org/Public/18.0.0/ucd/DerivedAge.txt'},
                            {'type': 'website', 'url': 'https://android.googlesource.com/platform/external/noto-fonts/'},
                            {'type': 'vcs', 'url': HELIBOARD}, {'type': 'vcs', 'url': PASTIERA_MIN}]
                        and all(item in review['chagul:evidence'] for item in (
                            MIN_API, 'Chagul compatibility policy P', 'API 29 and above', '2,717 exact sequences',
                            'seven thresholds', 'E17.0 and E18.0 use runtime glyph checks',
                            'Holding-hands and handshake variants', 'generator uses derived tables')), 'incorrect API table attribution')
            if ref == 'vendored:parcel-parser':
                require(component.get('externalReferences') == [{'type': 'vcs', 'url': PORT}],
                        'missing parser port reference')
            continue
        required(component, ref, 'group', 'version', 'purl')
        for field in ('group', 'name', 'version', 'purl'):
            require(isinstance(component[field], str) and component[field].strip(), f'{ref} invalid {field}')
        gav = f"{component['group']}/{component['name']}@{component['version']}".replace('+', '%2B')
        require(component['type'] == 'library' and ref == component['purl'] == 'pkg:maven/' + gav,
                f'{ref} inconsistent Maven identity or purl')
        require(any(h['alg'] == 'SHA-256' and re.fullmatch('[0-9a-f]{64}', h['content'])
                    for h in component['hashes']), f'{ref} missing runtime SHA-256 in hashes')
        if ref in SHIZUKU:
            require(component.get('licenses') == [{'license': {'id': 'MIT'}}]
                    and component.get('copyright') == 'Copyright (c) 2021 RikkaW'
                    and component.get('externalReferences') == [{'type': 'license', 'url': MIT_SOURCE}]
                    and component['hashes'] == [{'alg': 'SHA-256', 'content': SHIZUKU[ref]}],
                    'unexpected Shizuku archive or attribution')
        if ref == OKHTTP:
            require(component['hashes'] == [{'alg': 'SHA-256', 'content': OKHTTP_SHA}],
                    'unexpected OkHttp archive')
        if ref in COMMONMARK:
            require(component['licenses'] == [{'license': {'id': 'BSD-2-Clause'}}]
                    and component['copyright'] == 'Copyright (c) 2015-2016, Atlassian Pty Ltd',
                    'missing CommonMark attribution')
        libraries.add(ref)
    for ref in sorted(bundled | {PSL}):
        require(ref in components, f'missing component bom-ref {ref}')
    require(set(components) - libraries == bundled | {PSL}, 'unexpected bundled components')
    inventory = json.dumps(bom['components'])
    require(all(inventory.count(p) == 1 for p in ('emoji_shortcodes.json', 'symbol_shortcodes.json')),
            'duplicate or missing shortcode asset')
    require(set(SHIZUKU) <= libraries, 'missing Shizuku modules')
    require(COMMONMARK <= libraries and OKHTTP in libraries, 'attribution inputs changed')
    rows = indexed(bom['dependencies'], 'dependencies', 'ref', 'dependsOn')
    graph = {ref: row['dependsOn'] for ref, row in rows.items()}
    for ref in sorted(set(components) | {root}):
        require(ref in graph, f'missing dependencies ref {ref}')
    for ref, children in graph.items():
        require(ref == root or ref in components, f'unexpected dependencies ref {ref!r}')
        require(isinstance(children, list) and all(isinstance(c, str) for c in children)
                and len(children) == len(set(children)) and ref not in children
                and set(children) <= set(components), f'{ref} invalid dependsOn')
    for ref in sorted(bundled):
        require(ref in graph[root], f'{root} missing dependsOn edge to {ref}')
        require(not graph[ref], f'{ref} unexpected dependsOn edge')
    require(graph[PSL] == [] and {k for k, v in graph.items() if PSL in v} == {OKHTTP},
            f'{PSL} invalid dependsOn edges')
    seen, pending = set(), [root]
    while pending:
        node = pending.pop()
        if node not in seen:
            seen.add(node)
            pending.extend(graph[node])
    require(seen == set(graph) and libraries and libraries.difference(graph[root]),
            'disconnected or flattened dependency graph')
    work = {components[ref]['name']: ref for ref in libraries if components[ref]['group'] == 'androidx.work'}
    if 'work-runtime-ktx' in work:
        require(work['work-runtime-ktx'] in graph[root] and work.get('work-runtime') in graph[work['work-runtime-ktx']],
                'missing WorkManager runtime edge')
    require(not re.search(rb'(?i)(file:/|/Users/|/home/|[A-Z]:\\\\|github_pat_|ghp_|'
                          rb'BEGIN .*PRIVATE KEY|password|keystore|gitCommit|gitDirty)', raw),
            'private marker in SBOM')


def verify(artifact, variant, package, name, code, fdroid=False, debug_sbom=False, build=BUILD):
    require(re.fullmatch('[a-zA-Z]+(Debug|Release)', variant), 'invalid variant')
    release = variant.endswith('Release')
    enabled = release or debug_sbom
    record = json.loads((build / 'private/build-info' / (variant + '.json')).read_text(), object_pairs_hook=unique)
    required(record, 'build record', 'android:variant', 'android:applicationId', 'android:versionCode',
             'versionName', 'android:buildType', 'plektra:fdroid', 'sbomEnabled')
    require(record['android:variant'] == variant and record['android:applicationId'] == package
            and record['android:versionCode'] == str(code) and record['versionName'] == name
            and record['android:buildType'] == ('release' if release else 'debug')
            and record['plektra:fdroid'] == str(fdroid).lower()
            and record['sbomEnabled'] == str(enabled).lower(), 'stale build record')
    with zipfile.ZipFile(artifact) as archive:
        paths = archive.namelist()
        target = ('base/' if artifact.suffix == '.aab' else '') + ASSET
        matches = [p for p in paths if p == ASSET or p.endswith('/' + ASSET)]
        require(matches == ([target] if enabled else []), 'unexpected SBOM count or path')
        if release:
            required(record, 'build record', 'gitCommit')
            commit = record['gitCommit']
            markers = ['-----BEGIN PRIVATE KEY-----', 'github_pat_', 'ghp_']
            if Path.home().parent != Path.home():
                markers.append(Path.home().as_posix() + '/')
            if commit:
                require(re.fullmatch('[0-9a-f]{40}([0-9a-f]{24})?', commit), 'invalid Git record')
                markers.append(commit)
            for path in paths:
                require(not path.endswith('version-control-info.textproto'), 'VCS metadata in release')
                content = archive.read(path)
                for marker in markers:
                    require(marker not in path and marker.encode() not in content
                            and marker.encode('utf-16le') not in content, 'private build information in release')
        if enabled:
            prefix = target[:-len('plektra-sbom.cdx.json')]
            assets = {p[len(prefix):] for p in paths if p.startswith(prefix) and not p.endswith('/')}
            excluded = {'common/autocorrect/auto_corrections_it.json',
                        'common/autocorrect/auto_corrections_fr.json',
                        'common/layouts/armenian_phonetic.json',
                        'common/emoji_search/fr.tsv', 'common/symbol_search/fr.tsv',
                        'typing-training/content/chats-fr.json', 'typing-training/content/phrases-fr.json'}
            require(assets.isdisjoint(excluded), 'excluded default language material')
            require(not any(p.endswith('.dict') or p.startswith('common/kaomoji/')
                            or re.fullmatch(r'typing-training/[^/]+-(1|10)k[.]txt', p)
                            for p in assets), 'unexpected dictionary, collection or word list')
            require(not any(re.search(r'(^|/)res/raw/typing_[^/]+[.]ogg$', p) for p in paths),
                    'unexpected typing samples')
            catalog = json.loads(archive.read(prefix + 'common/dictionary_catalog.json'))['items']
            mapping = json.loads(archive.read(prefix + 'common/locale_layout_mapping.json'))
            def french(tag):
                return tag.lower().replace('_', '-').split('-')[0] == 'fr'
            require(len(catalog) == 18 and not any(french(item['languageTag']) or item['id'] == 'fr_base'
                                                   for item in catalog), 'dictionary catalog changed')
            require(len(mapping) == 29 and not any(map(french, mapping)), 'locale mapping changed')
            require(len([p for p in assets if p.startswith('typing-training/content/')]) == 37,
                    'practice material changed, review attribution')
            for asset in ('common/about_credits.md', 'common/third_party_notices.md',
                          'common/notices/aosp_latinime.md', 'common/privacy.md', 'common/privacy-ko.md',
                          'common/dictionary_catalog.json', 'common/locale_layout_mapping.json', 'common/emoji/minApi.txt', 'common/emoji_shortcodes.json',
                          'common/symbol_shortcodes.json', 'fonts/NotoColorEmoji-emojicompat.ttf',
                          'common/licenses/GPL-3.0.txt', 'common/licenses/Apache-2.0.txt',
                          'common/licenses/OFL-1.1.txt', 'common/licenses/Unicode-3.0.txt',
                          'common/licenses/Unicode-3.0-CLDR.txt'):
                source = BUILD.parent / 'src/main/assets' / asset
                require(asset in assets and archive.read(prefix + asset) == source.read_bytes(),
                        'missing or changed packaged asset: ' + asset)
            for entry, expected_hash in ((EMOJI_ASSET, EMOJI_SHA), (SYMBOL_ASSET, SYMBOL_SHA),
                                         (MIN_API, MIN_API_SHA), ('assets/common/dictionary_catalog.json', CATALOG_SHA)):
                path = target[:-len(ASSET)] + entry
                require(paths.count(path) == 1 and hashlib.sha256(archive.read(path)).hexdigest() == expected_hash,
                        'shortcode index, API table or dictionary catalog changed, review provenance')
            res = 'base/res/' if artifact.suffix == '.aab' else 'res/'
            jpeg_hashes = [hashlib.sha256(archive.read(path)).hexdigest() for path in paths
                           if path.startswith(res) and path.lower().endswith(('.jpeg', '.jpg'))]
            for key, expected_hash in CAPTION_HASHES.items():
                image = BUILD.parent / 'src/main/res/drawable-nodpi' / ('tutorial_titan2_ime_caption_bar_' + key + '.jpeg')
                require(hashlib.sha256(image.read_bytes()).hexdigest() == expected_hash
                        and jpeg_hashes.count(expected_hash) == 1, 'caption artwork changed, review provenance')
            raw = archive.read(target)
            digest = (build / 'private/sbom' / (variant + '.sha256')).read_text().strip()
            require(hashlib.sha256(raw).hexdigest() == digest, 'packaged SBOM differs from generated SBOM')
            check_bom(raw, record)
            components = {c['bom-ref']: c for c in json.loads(raw)['components']}
            check_packaged_evidence(components)
            resource = 'base/root/' if artifact.suffix == '.aab' else ''
            suffix = resource + PSL_ENTRY
            notice = resource + 'okhttp3/internal/publicsuffix/NOTICE'
            require(paths.count(suffix) == paths.count(notice) == 1
                    and hashlib.sha256(archive.read(suffix)).hexdigest() == components[PSL]['hashes'][0]['content']
                    and hashlib.sha256(archive.read(notice)).hexdigest() ==
                    '8a9c58fbded5ea3474315e4a9824ca8b1486098a1a03e897e0b19419d5e1876a',
                    'PSL entry or original notice changed')
            require(hashlib.sha256(gzip.decompress(archive.read(suffix))).hexdigest() == PSL_BODY_SHA,
                    'PSL decompressed data changed')
            # Exact shared BSD notice in the source documentation and the in-app reader.
            for text in ((BUILD.parent.parent / 'THIRD_PARTY_NOTICES.md').read_bytes(),
                         archive.read(prefix + 'common/third_party_notices.md')):
                start = b'Copyright (c) 2015-2016, Atlassian Pty Ltd'
                require(text.count(start) == 1, 'missing or duplicate CommonMark text')
                body = text[text.index(start):].split(b'\n## ', 1)[0]
                require(hashlib.sha256(body).hexdigest() ==
                        '4c1ea7a8104cd00a7e62b794cc317aedca2e68c647048b5f546fc7388dddd306',
                        'CommonMark license text changed')
                check_notices(text, archive.read(notice))


def check_packaged_evidence(components):
    for ref, markers in (
        (SYMBOLS, ('root GPLv3 text', 'parent revision', 'TypeQ25 8bb0c834', 'astroboii47', '6dd657ef',
                   '141-name list', 'Pastiera PR 259', '138 pairs', 'corrected ldquo, lsquo and rsquo',
                   'added rdquo', 'scope of the TypeQ25 emoji MIT notice for symbols remain unverified')),
        ('vendored:emoji-min-api', ('Unicode Emoji Test 18.0', 'DerivedAge', 'four AOSP Noto', 'Explicit XK rule',
                                    'earlier behavior influenced', 'earlier comparison table')),
        (FLUX_CODE, ('Flux-Sniffer-Mods added SymbolPages.kt', 'e2665313', 'existing Pastiera picker', '9f60823c')),
    ):
        properties = unique((p['name'], p['value']) for p in components[ref]['properties'])
        require(all(marker in properties['chagul:evidence'] for marker in markers),
                f'{ref} missing provenance in chagul:evidence')


def check_notices(text, original_notice):
    for scope in CONTRIBUTION_SCOPE.values():
        require(text.count(scope.encode()) == 1, 'missing or duplicate contribution notice')
    require(b'The separate common/emoji/minApi.txt file maps emoji to Android API levels.' not in text,
            'obsolete API table notice in policy P')
    for marker, length, expected in (
            (b'MIT License\n\nCopyright (c) 2021 RikkaW', 1062,
             '64870037f294b6f2b75c8ebe77cc0702acb3b64f86b4b0e58bf8558525303686'),
            (b'Mozilla Public License Version 2.0\n=', 16726,
             '3f3d9e0024b1921b067d6f7f88deb4a60cbe7a78e76c64e3f1d7fc3b779b9d04')):
        require(text.count(marker) == 1, 'missing or duplicate license')
        start = text.index(marker)
        require(hashlib.sha256(text[start:start + length]).hexdigest() == expected, 'license text changed')
    require(text.count(original_notice) == 1 and all(url.encode() in text for url in
            (PSL_SOURCE, PSL_DAT_SHA, MIT_SOURCE, TRAINING_DOC, FLUX_PROJECT, FLUX_COMPARISON, FLUX_SECOND, PORT,
             HELIBOARD, PASTIERA_MIN, 'Helium314', 'Eran Leshem', 'android-emoji-support.txt',
             'MakeEmojiKeys.kt', 'terms for the generated API assignments remain unresolved',
             'SymLayoutController.kt', 'SymbolSearch.kt', '38be1cfb53',
             '92a93573', '142 names to 115 symbols',
             'TypeQ25 (8bb0c834)', 'astroboii47 (6dd657ef)', 'Pastiera PR 259', '138 pairs',
             'corrected ldquo, lsquo and rsquo', 'added rdquo', 'Cal Henderson MIT notice for emoji data',
             'scope for the manual symbol list remains unconfirmed', 'ad62d4eb', 'seven pages of 23 positions',
             'root before and at the introduction',
             'Chagul emoji compatibility rules', '2,717 exact sequences',
             '1,703 sequences previously assigned a positive level below 29', '19 former zero-level entries',
             'holding-hands variants and handshake skin tones', 'fontTools package',
             'Noto Color Emoji 2.057', 'EarlyFont', 'scope of corresponding source',
             '18 catalog entries', '18 names and 17 short descriptions', '126 technical values', 'seven thresholds', 'DerivedAge',
             'AOSP Noto', 'XK has an explicit', 'Earlier table and contributors', 'E17.0 and E18.0', 'OpenBoard PR 504', '2,427 matching assignments',
             'estimates for API 34 and 35', 'Google and Emojipedia', '163 new E17.0 sequences',
             'Flux-Sniffer-Mods added SymbolPages.kt', 'e2665313', 'palsoftware in 9f60823c',
             '153 shared symbols', 'PickerExtras.kt', 'editor sessions and paste handling',
             MATERIAL_LICENSE, EMOJI_ASSET, SYMBOL_ASSET, '4,241 English aliases', '142 manual aliases',
             '19 entries for runtime glyph checks', 'UnihertzVendorParcelTest.kt', 'cache empty results',
             'Chagul replaced both Titan 2 caption bar illustrations', 'ic_unicode_symbols_24', 'ic_menu_24',
             'Chagul replaced 38 interface vectors', 'check_box_outline_blank', 'ic_keyboard_24',
             'ic_status_modifier_sym', 'ic_notes_table', 'modifier_keys_24')), 'incomplete packaged notices')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('artifact', type=Path)
    parser.add_argument('variant')
    parser.add_argument('package')
    parser.add_argument('version_name')
    parser.add_argument('version_code')
    parser.add_argument('--fdroid', choices=['true', 'false'], default='false')
    parser.add_argument('--debug-sbom', action='store_true')
    args = parser.parse_args()
    try:
        verify(args.artifact, args.variant, args.package, args.version_name, args.version_code,
               args.fdroid == 'true', args.debug_sbom)
    except ValueError as error:
        parser.exit(1, f'SBOM check failed: {error}\n')
    except FileNotFoundError as error:
        parser.exit(1, f'SBOM check failed: missing file {Path(error.filename).name!r}\n')
