# Chagul third-party notices

Chagul is an independent Korean-focused modification of Plektra, descended from Pastiera. The upstream version field in the build defaults to 26.09. A matching release tag has not been verified. Changes by chnpro on 23–27 December 2026 include branding, input behavior, local privacy controls, restore safeguards, notices and build configuration. On 27 December, chnpro limited app lookups and logging, refined app selection and shortcut checks, and updated backup guidance, attributions and the component inventory. On 28 December 2026, chnpro clarified the privacy guide, asset notices and credits. The project uses GNU GPL version 3 only, without warranty. See LICENSE and the copy in app/src/main/assets/common/licenses/GPL-3.0.txt. Component-specific terms and unresolved rights are separate. Contributor and sponsor credits remain in app/src/main/assets/common/about_credits.md.

## Included code and artwork

Original Pastiera creator Andrea Palumbo (PalSoftware). Plektra maintainer Patrick Zauner. Further adaptations include Mircea Horea IONICĂ (mionica) for keyboard behavior and Direct Boot, and Daniel JB Clark for the Unihertz parcel parser, ported from PhysiBoard/Pastiera (brobata, freecost). See the individual source comments.

The Unihertz parser and the single-line cases in UnihertzVendorParcelTest.kt trace through Daniel JB Clark's Plektra proposal #124 to PhysiBoard. The parser and tests appear in brobata's PhysiBoard change 8ddc87f0. Patrick Zauner applied the port separately in Plektra 57ca28bb and added multiline handling, with contributions credited to Daniel JB Clark, brobata and freecost. The product file matches Plektra 21c7202e. The tests are source-only.

https://github.com/brobata/physiboard/commit/8ddc87f046f7a86c76c2353b192cae43888480c7
https://github.com/pkb-rocks/plektra/pull/124
https://github.com/pkb-rocks/plektra/commit/57ca28bb203eb27d6f736d0abe323036b1057a03

## Android Open Source Project LatinIME

Plektra's full virtual keyboard mode uses AOSP LatinIME as a reference for keyboard geometry and includes AOSP-derived keyboard visual assets.

- Project: Android Open Source Project, LatinIME (`platform/packages/inputmethods/LatinIME`)
- Source repository: https://android.googlesource.com/platform/packages/inputmethods/LatinIME
- Pinned source revision used as reference: `127336e9f29d69607eab55982324b210279ae8c5`
- License: Apache License, Version 2.0

The Apache License, Version 2.0 text is included in `third_party/licenses/Apache-2.0.txt`.

Chagul includes the Plektra adaptation of the geometry in AospKeyboardView.kt and LatinIME-derived keyboard backgrounds, keys, spacebar, preview and popup nine-patches in app/src/main/res/drawable-mdpi through drawable-xxxhdpi. Chagul also modified accessibility descriptions for Ctrl previews in AospKeyboardView.kt. The reference above covers visuals and geometry. No LatinIME dictionary files are included. Suggestions, status and prediction bars, IME lifecycle, settings, physical keyboard behavior and custom dictionary handling are project code unless separately attributed.

## Google Material Symbols / Material Icons

Plektra uses icon artwork from Google Material Symbols / Material Icons for parts of the app UI and keyboard chrome.

- Project: Material Symbols / Material Icons
- Project page: https://fonts.google.com/icons
- Source repository: https://github.com/google/material-design-icons
- License: Apache License, Version 2.0

The Apache License, Version 2.0 text is included in `third_party/licenses/Apache-2.0.txt`.

The comparison of inherited icons used Google revision 10ecc147. The normalized paths of 30 Plektra vectors match reference shapes, including sports_tennis in ic_sports_soccer_24 and fastfood in ic_restaurant_24. The functions outline in ic_unicode_symbols_24 and the three rectangles in ic_menu_24 also match fixed Google references. Both Icons and Symbols match the menu. The four single modifier shapes also account for the 26 combinations in Plektra after placement, scaling and lock indicators. These comparisons do not establish every original export revision.

On 2026-12-27 Chagul replaced 38 interface vectors. Thirty use Google Material Icons or Material Symbols at revision 10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7 under the Apache License, Version 2.0. Chagul converted coordinates, retained the app's sizing, colors and direction, and edited selected shapes. The small notification and keyboard icon ic_keyboard_24 uses a longer space bar. The checklist combines checklist and check_box_outline_blank. The microphone has an open center. Each changed source XML identifies its inputs and edits.

Material adaptations by resource name

backspace_24, content_cut_24, content_paste_24, expansion_panels_24, ic_baseline_mic_24, ic_emoji_emotions_24, ic_globe_24, ic_ime_switcher, ic_keyboard_24, ic_lightbulb_24, ic_notes_add, ic_notes_back, ic_notes_bold, ic_notes_checklist, ic_notes_code, ic_notes_code_block, ic_notes_document, ic_notes_edit, ic_notes_italic, ic_notes_link, ic_notes_list, ic_notes_more, ic_notes_numbered, ic_notes_preview, ic_notes_quote, ic_notes_strike, ic_redo_24, ic_search_24, ic_undo_24, translate_24.

Chagul drew eight more vectors for this update

ic_kaomoji_24, ic_minimal_ui_24, ic_nav_mode_status, ic_notes_heading, ic_notes_split, ic_notes_table, ic_status_modifier_sym, modifier_keys_24.

The project drawings include a square table with nine cells and a number sign with a small asterisk for symbol status. The modifier settings icon keeps a plain number sign. These drawings are separate from the Chagul launcher artwork. Plektra's earlier work, resource connections and credits remain acknowledged.

https://raw.githubusercontent.com/google/material-design-icons/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/LICENSE

## Unicode CLDR Emoji Annotations

- Project: Unicode Common Locale Data Repository (CLDR)
- Source repository: https://github.com/unicode-org/cldr-json
- Source path used by generator: `cldr-json/cldr-annotations-full/annotations`
- License: Unicode License v3 (SPDX `Unicode-3.0`), copyright © 2015-2024 Unicode, Inc.; full copyright and permission notice in `third_party/licenses/Unicode-3.0-CLDR.txt` (copy of `LICENSE` from cldr-json 49.0.0)

Plektra's local emoji search assets under `app/src/main/assets/common/emoji_search/*.tsv`
are generated from Unicode CLDR annotation data (CLDR 49.0.0) by the upstream generator `scripts/update_emoji_assets.py` (not part of this source tree).
The generated TSV files are filtered to the emoji set bundled with Plektra and normalized
for compact local lookup.

The 4,241 English aliases in app/src/main/assets/common/emoji_shortcodes.json use CLDR 49.0.0 English annotations. Plektra normalizes the names and keywords and filters them using the nine Unicode Emoji 18.0 categories described below. Candidate order follows the annotations before the search table is sorted. Both Unicode notices apply to the respective inputs.

The 142 manual aliases in app/src/main/assets/common/symbol_shortcodes.json are separate from the CLDR search tables. They match the file introduced in Plektra 92a93573. They map 142 names to 115 symbols. The same change reorganized the emoji index without changing its 4,199 entries at that time. The 43 names also found in the current English emoji index point to different targets. Plektra included the same GPLv3 text at the project root before and at the introduction of the manual list.

An earlier 141-name list is identical in TypeQ25 (8bb0c834) and the Pastiera contribution by astroboii47 (6dd657ef). Pastiera PR 259 credits the earlier data and describes the rewrite. All 141 names retain their relative order. The rewrite kept 138 pairs, corrected ldquo, lsquo and rsquo, and added rdquo as a separate name. The matching files do not establish the direction of transfer or the original author. TypeQ25 added a Cal Henderson MIT notice for emoji data in 4ea71942. Its scope for the manual symbol list remains unconfirmed.

- TypeQ25 comparison at https://github.com/sriharshaKanukuntla/TypeQ25/blob/8bb0c8349a2766fb44035d0a58696389e7144243/app/src/main/assets/symbol_shortcodes.json
- Pastiera contribution and rewrite at https://github.com/palsoftware/pastiera/pull/259

## Unicode Emoji and Unicode Character Database

- Project: Unicode Emoji 18.0 (`emoji-test.txt`) and Unicode Character Database 18.0 (`UnicodeData.txt`, `emoji-data.txt`)
- Source: https://www.unicode.org/Public/18.0.0/
- License: Unicode License v3 (SPDX `Unicode-3.0`), copyright © 1991-2026 Unicode, Inc.; full copyright and permission notice in `third_party/licenses/Unicode-3.0.txt` (copy of https://www.unicode.org/license.txt)

The emoji categories under `app/src/main/assets/common/emoji/*.txt`, the symbol list `app/src/main/assets/common/symbols/symbols.tsv`
and the localized symbol names under `app/src/main/assets/common/symbol_search/*.tsv` (CLDR annotations) are generated
by the upstream generator `scripts/update_emoji_assets.py` (not part of this source tree).

### Chagul emoji compatibility rules

The separate common/emoji/minApi.txt is generated for Chagul on API 29 and above. It groups 2,717 exact sequences into seven thresholds using Unicode Emoji Test 18.0, DerivedAge and measurements of regional indicator ligatures in four AOSP Noto revisions. See the Unicode notice above. XK has an explicit compatibility rule. The thresholds reflect earlier app behavior and do not guarantee device support. Missing entries, including E17.0 and E18.0, use the runtime glyph check.

On 28 December 2026 chnpro specified the license for new work on this policy. GPL-3.0-only applies solely to new contributions to the policy tools, table structure, rules and output that chnpro owns and can license. Unicode data retain Unicode License v3. Earlier contributions retain their terms. The project received the extraction and generation tools together with the derived data. Earlier behavior informed the design. The final generator reads the derived tables and checks the Unicode notice without using the previous assignments as input.

The policy assigns API 29 to the 1,703 sequences previously assigned a positive level below 29. It leaves 19 former zero-level entries out of the table and keeps them in their categories. The XK flag, holding-hands variants and handshake skin tones reflect compatibility choices based on earlier behavior. Comparisons with the earlier table informed the rules. The generator does not read that table.

The source tree includes numeric observations, scripts and regeneration instructions in tools/emoji-policy. Extraction measured direct ligatures in AOSP Noto fonts from Android 5.1.1, 8, 9 and 10 with fontTools. These observations do not predict how a particular device renders the flags. Those four font files and the fontTools package are not distributed here. The separately bundled Noto Color Emoji 2.057 has its own notice below.

### Earlier table and contributors

The following history concerns the earlier table that informed the compatibility comparison. Its Unicode 18 update added 19 entries for runtime glyph checks to the preceding 2,717 entries. The Unicode 17 update added 120 entries. Its script assigns E17.0 emoji to level zero, but the committed table has no zero row. The reason remains unknown.

The first 2,597 entries reproduce the entire minApi.txt file introduced by Andrea Palumbo in Pastiera (66864c49, 13 December 2025). An identical file appears earlier in HeliBoard (b903e10, 31 May 2025), following work by Helium314 and Eran Leshem. The levels agree with HeliBoard's android-emoji-support.txt. Its generator, MakeEmojiKeys.kt, carries GPL-3.0-only. The transfer history and terms for the generated API assignments remain unresolved. The category attribution does not cover the API assignments.

OpenBoard PR 504 by MajeurAndroid introduced an earlier support list with 2,427 matching assignments. HeliBoard changes account for another 170, including estimates for API 34 and 35. The OpenBoard header cites Google and Emojipedia. The original Google version and terms remain unverified. The later Unicode updates are separate. The 163 new E17.0 sequences appear in the categories but have no row in the saved table.

- HeliBoard comparison and tools at https://github.com/HeliBorg/HeliBoard/tree/b903e10b126ea72bf70cc537d989ef5f2cb6cf31
- Pastiera introduction at https://github.com/pkb-rocks/plektra/commit/66864c4984d755da3f3defc62eb3b530ce144a98

## Noto Color Emoji

- Project: Noto Emoji, release `v2026-09-24-unicode18_0` (font version 2.057)
- Source: https://github.com/googlefonts/noto-emoji
- File: `app/src/main/assets/fonts/NotoColorEmoji-emojicompat.ttf`
- Copyright 2022 Google Inc. The font identifies version 2.057, revision fc4ca365e7c20e78278ae702aa20434bfe704c8f.
- License: SIL Open Font License, Version 1.1 (`third_party/licenses/OFL-1.1.txt`)

Plektra draws emoji in its own views with this font (offline, through AndroidX EmojiCompat).

## Flux Keyboard

- Project: Flux Keyboard 2.0.0
- Source: https://github.com/Flux-Sniffer-Mods/Flux-Keyboard
- Historical attribution refers to GNU General Public License version 3. The exact grant is unresolved.

Plektra credits Flux for adaptations to emoji, symbol and kaomoji pages and default skin tone support. Kaomoji.kt (parser and search), SymbolPages.kt and EmojiSkinTone.kt cite GPL-3.0. The collection formerly at app/src/main/assets/common/kaomoji/kaomoji.txt with added German search words is absent. The older GPL-3.0-or-later inventory entry referred to that collection. The exact upstream commit and later-version permission for code remain unconfirmed.

The public fork below records a GPL v3 statement for Flux 2.0.0. It is a comparison copy. Chagul changed Kaomoji.kt on 25 December 2026 to synchronize loading and cache empty results. The Flux attribution remains in the file.

https://github.com/simpleedev/Flux-Keyboard/tree/9394cad7f3d660d08781d7520af7725baa17a48f

Short passages in SymLayoutController.kt (key state and handling) and SymbolSearch.kt (symbol parsing) also match both Flux comparison revisions. SymLayoutController.kt retains its earlier Pastiera credit to Mircea Horea IONICĂ (mionica, 38be1cfb53). These matches cover only the identified passages. The second comparison revision is https://github.com/simpleedev/Flux-Keyboard/tree/ed5e48dbbfefcd9aadb55563a6f4152dfff5f429

In the public fork, Flux-Sniffer-Mods added SymbolPages.kt in e2665313. The file is identical in both comparison revisions. The same change modified an existing Pastiera picker recorded by palsoftware in 9f60823c. Parts of the symbol search and cell display can be traced to that modification. The fork retains the GPLv3 text across these revisions.

Plektra adapted Flux Keyboard in change ad62d4eb (9 November 2026). Its SymbolPages.kt arranges seven pages of 23 positions. The two Flux comparisons use seven pages of 24. Of 153 shared symbols, 151 keep their relative order on the same page, including 120 in the same position. Two boxes moved from page seven to page six. Eight symbols occur only in Plektra and fifteen only in the Flux comparisons.

The symbol search and cell sections match across the two Flux comparison revisions. Plektra integrated picker features into its existing EmojiPickerView.kt and later separated loading, search and recent choices into PickerExtras.kt. Chagul retains those connections and protects editor sessions and paste handling. These comparisons cover parts of the picker. The precise upstream revision and terms remain under review.

## D1 icon notice · D1 아이콘 안내

Chagul 챠글의 D1 아이콘에는 얼리폰트 제주돌담체로 표현한 글자가 들어 있습니다. 이 앱에는 제주돌담체 폰트 파일이 포함되지 않습니다.

이 안내를 포함한 판이 공식 공개되면, 완성 아이콘 PNG 20개 중 chnpro가 권리를 보유하고 허락할 수 있는 부분에 한해 누구나 원본과 수정본을 영리 목적을 포함해 복제·수정·재배포할 수 있습니다. 기존 출처와 기여 표시를 합리적인 방식으로 유지하고, 수정했다면 원본과 구별되도록 변경 사실을 표시해 주세요. 다른 배포본을 chnpro의 공식판으로 표시하거나 chnpro가 보증·지원한다고 허위로 표시할 수 없습니다.

이 안내는 별도의 상표 사용권이나 폰트 파일 등 제3자 자료에 대한 권리를 부여하지 않습니다. Android 연결·색상 XML은 이 이미지 허락의 범위에 포함되지 않습니다. 적용되는 자유 소프트웨어 라이선스가 보장하는 권리를 제한하지 않습니다.

The Chagul D1 icons include lettering set in EarlyFont’s Jeju Doldam typeface. The app does not include the Jeju Doldam font file.

When a release containing this notice is officially published, anyone may copy, modify and redistribute the original and modified versions of the 20 finished PNG icons, including commercially, to the extent that chnpro owns and can license the relevant rights. Keep the existing source credits and attribution in a reasonable form and identify changes so that modified versions are distinguishable from the originals. Do not falsely represent another distribution as an official chnpro release or claim endorsement or support by chnpro.

This notice grants no separate trademark licence or rights to third-party materials such as font files. The Android icon and colour XML files are outside the scope of this image permission. This notice does not limit rights under applicable free software licences.

The launcher icon combines Cha, gul, 챠 and 글 with a keyboard shape. The ㅊ in 챠 uses its default form. The editable artwork is not included. EarlyFont lists logos and app interfaces as examples of use. Third-party rights in modified and redistributed images and the scope of corresponding source remain under review. The separate ic_keyboard_24 vector appears in notifications and the keyboard interface.

- Typeface information: https://earlyfont.com/20/?idx=1

## Other included material under review

On 2026-12-27 Chagul replaced both Titan 2 caption bar illustrations with new geometric drawings for this project. The two JPEGs share one schematic keyboard. They contain no screenshot, typeface or suggested word. This update applies only to these illustrations. The original Plektra tutorial credits remain in place.

Plektra practice prompts in app/src/main/assets/typing-training/content comprise 18 phrase, 18 chat and one token file. The items credit claude-haiku, claude-opus or gpt-6.1-terra. The 37 files match the copies identified at Plektra revision fc54597c5492fe6682aac9816a4b9b14851ed8a9. Plektra states that it distributes these generated texts under its project licence. Rights in inputs and third-party material remain under review. This statement excludes dictionary-derived word lists.

Upstream practice documentation
https://raw.githubusercontent.com/pkb-rocks/plektra/fc54597c5492fe6682aac9816a4b9b14851ed8a9/docs/typing-training.md#generated-texts

No user practice history is bundled. The upstream layouts, device profiles, correction rules, key mappings and shortcode tables retain their source attributions. This build omits French language support, the Italian and French default correction tables and the bundled Armenian phonetic layout. Shared layouts including AZERTY remain available. Verify individual mapping sources and the manual symbol aliases before redistribution.

## Optional external data and excluded material

Chagul contains an offline dictionary catalog, three user defaults and no base dictionary files. After removal of the French entry, the 18 catalog entries retain upstream pkb-rocks/plektra-dict GitHub references for identification and backup checks. This edition does not refresh online manifests or download dictionaries or layouts. Users may import files from a document provider they choose. External data may have its own terms.

On 28 December 2026 Chagul replaced 18 names and 17 short descriptions. Names use English language names and tags. The new short descriptions show filenames. Scottish Gaelic retains an empty description. All 126 technical values and the entry order remain unchanged. GPL-3.0-only applies solely to new display text that chnpro owns and can license. Upstream technical fields and dictionary files are outside this grant.

No base dictionaries, derived word lists, kaomoji collection, previous launcher artwork, sponsor badges or recorded typing sounds are included. Historical references to LatinIME v54 dictionary conversions, Lexiteria attribution and German FrequencyWords 2018 additions require file-specific verification. The Apache notice for keyboard visuals does not resolve dictionary rights.

## Source provenance notes added on 28 December 2026

These notes distinguish upstream documentation from the files in this revision. The existing component notices and their review status still apply.

- **Uyghur keyboard layout.** The 26 ordinary letter positions in `common/layouts/uyghur.json` match [Plektra's layout documentation](https://github.com/pkb-rocks/plektra/blob/main/docs/development.md#uyghur-layout), which identifies the [Microsoft Uyghur keyboard layout](https://learn.microsoft.com/en-us/globalization/keyboards/kbdughr1.html) as the reference. The project also describes its compact keyboard shortcuts on Shift+M and Alt+N, V and J. The JSON was compared with Plektra revision `fc54597c`. This comparison covers key positions. It does not assign a licence to other mappings or include Microsoft software or diagrams.
- **Dictionary display metadata.** [Pastiera's dictionary project](https://github.com/palsoftware/pastiera-dict/#folder-layout) and [Plektra's dictionary project](https://github.com/pkb-rocks/plektra-dict#folder-layout) describe maintaining display fields in `docs/dicts-metadata.json`. [Plektra's first dictionary release](https://github.com/pkb-rocks/plektra-dict#initial-plektra-release) carried over Pastiera's display metadata. Chagul retains the technical fields of 18 entries from the v2 catalog in Plektra `fc54597c` after omitting French. In the upstream subset, 17 entries shared one short description and Scottish Gaelic had none. The historical display text was replaced as described above. The referenced dictionaries are external.

## OpenGameArt Typing Sounds

Historical Plektra credits for short CC0 typing samples. Chagul includes none of these recordings. Older example names below do not establish a conversion history.

- Project: Keyboard Soundpack #1 [Typing and Single Keystrokes]
- Author: unicaegames
- Source: https://opengameart.org/content/keyboard-soundpack-1-typing-and-single-keystrokes
- License: Creative Commons Zero 1.0 Universal (CC0 1.0)
- Historical example files:
  - `app/src/main/res/raw/typing_click_1.ogg`
  - `app/src/main/res/raw/typing_click_2.ogg`
  - `app/src/main/res/raw/typing_click_3.ogg`
  - `app/src/main/res/raw/typing_click_4.ogg`

- Project: Typewriter sounds
- Author: Cassie-OrbitGames
- Source: https://opengameart.org/content/typewriter-sounds
- License: Creative Commons Zero 1.0 Universal (CC0 1.0)

- Project: Mechanical Sounds
- Author: BMacZero
- Source: https://opengameart.org/content/mechanical-sounds
- License: Creative Commons Zero 1.0 Universal (CC0 1.0)

No typing OGG samples are packaged. Users can import their own sound packs.

## Leipzig Corpora Collection / Wortschatz Leipzig

- Project: Leipzig Corpora Collection / Wortschatz Leipzig
- Project pages: https://corpora.uni-leipzig.de/ and https://wortschatz.uni-leipzig.de/
- Companion asset repository: https://github.com/pkb-rocks/plektra-dict
- License: Creative Commons attribution terms for the downloaded corpus/frequency-list data;
  the Leipzig frequency dictionary word lists are documented as CC-BY 3.0, while current
  downloadable corpus data may carry corpus-specific terms.

Historical credit for word-frequency data and project filtering, truncation, normalization and additions. Some older corpus IDs are unknown. This history does not identify every external package or grant rights to all dictionaries.

## eellak GSOC 2019 Greek Morphological Dictionary

- Project: GSOC 2019 - Development of a Greek open source Morphological dictionary and application of it to Greek spelling tools
- Source repository: https://github.com/eellak/gsoc2019-greek-morpho
- Source data used for `el_base.dict`: `data/spell_dict_with_freq.dic`
- License: GPLv3 for source code; CC BY-SA 3.0 for the produced morphological database

The upstream notice describes the separate Greek download as derived from the top frequency-ranked, letter-only entries in the eellak
Greek spelling dictionary with Plektra-specific filtering, truncation, and normalization.

## Development and runtime dependencies

The Gradle wrapper, build and verification tools and test sources are development materials. Test dictionaries and recorded speech fixtures from upstream are excluded. Production libraries are declared in app/build.gradle.kts and gradle/libs.versions.toml. The generated inventory hashes the resolved runtime AARs and JARs before shrinking. The data hash for the Public Suffix List identifies the compressed file. Component terms and attribution must be reviewed separately.

## CommonMark Java 0.13.0

Markwon 4.6.2 uses com.atlassian.commonmark modules commonmark, commonmark-ext-gfm-strikethrough and commonmark-ext-gfm-tables. All three 0.13.0 JARs carry the same BSD 2-Clause text in META-INF/LICENSE.txt. The following notice applies to all three.

Copyright (c) 2015-2016, Atlassian Pty Ltd
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice, this
  list of conditions and the following disclaimer.

* Redistributions in binary form must reproduce the above copyright notice,
  this list of conditions and the following disclaimer in the documentation
  and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

## Shizuku API 13.1.5

The dev.rikka.shizuku api, provider, aidl and shared modules declare the MIT License. The project is https://github.com/RikkaApps/Shizuku-API and the POMs list Rikka as developer. The following text covers all four modules. The reference revision declares version 13.1.5.

https://raw.githubusercontent.com/RikkaApps/Shizuku-API/01e08879d58a5cb11a333535c6ddce9f7b7c88ff/LICENSE

MIT License

Copyright (c) 2021 RikkaW

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## OkHttp 4.11.0 and Public Suffix List

OkHttp 4.11.0 (Square, https://github.com/square/okhttp) declares Apache License 2.0. The Public Suffix List data in okhttp3/internal/publicsuffix/publicsuffixes.gz is covered separately by Mozilla Public License 2.0. Its original NOTICE is preserved beside the data.

To obtain the source for this copy, open either fixed address below in a browser and save public_suffix_list.dat. Both identify the same 246,016-byte input.

Public Suffix List snapshot, 2023-02-15
https://raw.githubusercontent.com/publicsuffix/list/a312abe0e11421aff8fe909a5e02f36b7c5d28de/public_suffix_list.dat

OkHttp 4.11.0 archived input
https://raw.githubusercontent.com/square/okhttp/68a106d3269b0ad02136a1bfa81c07a6c006fffe/okhttp/src/test/resources/okhttp3/internal/publicsuffix/public_suffix_list.dat

Source SHA-256
e8b273972eb5a70e888bd3e7d7c5b9b04e600a59d69def9136a74d70ae6fcdd3

OkHttp conversion
https://raw.githubusercontent.com/square/okhttp/68a106d3269b0ad02136a1bfa81c07a6c006fffe/okhttp/src/test/java/okhttp3/internal/publicsuffix/PublicSuffixListGenerator.java

Blank lines and lines beginning with // are omitted. Exception rules lose their leading ! and form a separate block. Each block is sorted by UTF-8 bytes with a line feed after each rule. The ordinary block (9,499 rules) precedes the exception block (8 rules). Each has a four-byte big-endian byte count before its text. The combined data is gzip-compressed. Chagul includes the compressed file unchanged.

The unversioned link in OkHttp's original NOTICE below identifies the project. Use the dated source above for this build.

Note that publicsuffixes.gz is compiled from The Public Suffix List:
https://publicsuffix.org/list/public_suffix_list.dat

It is subject to the terms of the Mozilla Public License, v. 2.0:
https://mozilla.org/MPL/2.0/

## Mozilla Public License 2.0 for the Public Suffix List

Mozilla Public License Version 2.0
==================================

1. Definitions
--------------

1.1. "Contributor"
    means each individual or legal entity that creates, contributes to
    the creation of, or owns Covered Software.

1.2. "Contributor Version"
    means the combination of the Contributions of others (if any) used
    by a Contributor and that particular Contributor's Contribution.

1.3. "Contribution"
    means Covered Software of a particular Contributor.

1.4. "Covered Software"
    means Source Code Form to which the initial Contributor has attached
    the notice in Exhibit A, the Executable Form of such Source Code
    Form, and Modifications of such Source Code Form, in each case
    including portions thereof.

1.5. "Incompatible With Secondary Licenses"
    means

    (a) that the initial Contributor has attached the notice described
        in Exhibit B to the Covered Software; or

    (b) that the Covered Software was made available under the terms of
        version 1.1 or earlier of the License, but not also under the
        terms of a Secondary License.

1.6. "Executable Form"
    means any form of the work other than Source Code Form.

1.7. "Larger Work"
    means a work that combines Covered Software with other material, in
    a separate file or files, that is not Covered Software.

1.8. "License"
    means this document.

1.9. "Licensable"
    means having the right to grant, to the maximum extent possible,
    whether at the time of the initial grant or subsequently, any and
    all of the rights conveyed by this License.

1.10. "Modifications"
    means any of the following:

    (a) any file in Source Code Form that results from an addition to,
        deletion from, or modification of the contents of Covered
        Software; or

    (b) any new file in Source Code Form that contains any Covered
        Software.

1.11. "Patent Claims" of a Contributor
    means any patent claim(s), including without limitation, method,
    process, and apparatus claims, in any patent Licensable by such
    Contributor that would be infringed, but for the grant of the
    License, by the making, using, selling, offering for sale, having
    made, import, or transfer of either its Contributions or its
    Contributor Version.

1.12. "Secondary License"
    means either the GNU General Public License, Version 2.0, the GNU
    Lesser General Public License, Version 2.1, the GNU Affero General
    Public License, Version 3.0, or any later versions of those
    licenses.

1.13. "Source Code Form"
    means the form of the work preferred for making modifications.

1.14. "You" (or "Your")
    means an individual or a legal entity exercising rights under this
    License. For legal entities, "You" includes any entity that
    controls, is controlled by, or is under common control with You. For
    purposes of this definition, "control" means (a) the power, direct
    or indirect, to cause the direction or management of such entity,
    whether by contract or otherwise, or (b) ownership of more than
    fifty percent (50%) of the outstanding shares or beneficial
    ownership of such entity.

2. License Grants and Conditions
--------------------------------

2.1. Grants

Each Contributor hereby grants You a world-wide, royalty-free,
non-exclusive license:

(a) under intellectual property rights (other than patent or trademark)
    Licensable by such Contributor to use, reproduce, make available,
    modify, display, perform, distribute, and otherwise exploit its
    Contributions, either on an unmodified basis, with Modifications, or
    as part of a Larger Work; and

(b) under Patent Claims of such Contributor to make, use, sell, offer
    for sale, have made, import, and otherwise transfer either its
    Contributions or its Contributor Version.

2.2. Effective Date

The licenses granted in Section 2.1 with respect to any Contribution
become effective for each Contribution on the date the Contributor first
distributes such Contribution.

2.3. Limitations on Grant Scope

The licenses granted in this Section 2 are the only rights granted under
this License. No additional rights or licenses will be implied from the
distribution or licensing of Covered Software under this License.
Notwithstanding Section 2.1(b) above, no patent license is granted by a
Contributor:

(a) for any code that a Contributor has removed from Covered Software;
    or

(b) for infringements caused by: (i) Your and any other third party's
    modifications of Covered Software, or (ii) the combination of its
    Contributions with other software (except as part of its Contributor
    Version); or

(c) under Patent Claims infringed by Covered Software in the absence of
    its Contributions.

This License does not grant any rights in the trademarks, service marks,
or logos of any Contributor (except as may be necessary to comply with
the notice requirements in Section 3.4).

2.4. Subsequent Licenses

No Contributor makes additional grants as a result of Your choice to
distribute the Covered Software under a subsequent version of this
License (see Section 10.2) or under the terms of a Secondary License (if
permitted under the terms of Section 3.3).

2.5. Representation

Each Contributor represents that the Contributor believes its
Contributions are its original creation(s) or it has sufficient rights
to grant the rights to its Contributions conveyed by this License.

2.6. Fair Use

This License is not intended to limit any rights You have under
applicable copyright doctrines of fair use, fair dealing, or other
equivalents.

2.7. Conditions

Sections 3.1, 3.2, 3.3, and 3.4 are conditions of the licenses granted
in Section 2.1.

3. Responsibilities
-------------------

3.1. Distribution of Source Form

All distribution of Covered Software in Source Code Form, including any
Modifications that You create or to which You contribute, must be under
the terms of this License. You must inform recipients that the Source
Code Form of the Covered Software is governed by the terms of this
License, and how they can obtain a copy of this License. You may not
attempt to alter or restrict the recipients' rights in the Source Code
Form.

3.2. Distribution of Executable Form

If You distribute Covered Software in Executable Form then:

(a) such Covered Software must also be made available in Source Code
    Form, as described in Section 3.1, and You must inform recipients of
    the Executable Form how they can obtain a copy of such Source Code
    Form by reasonable means in a timely manner, at a charge no more
    than the cost of distribution to the recipient; and

(b) You may distribute such Executable Form under the terms of this
    License, or sublicense it under different terms, provided that the
    license for the Executable Form does not attempt to limit or alter
    the recipients' rights in the Source Code Form under this License.

3.3. Distribution of a Larger Work

You may create and distribute a Larger Work under terms of Your choice,
provided that You also comply with the requirements of this License for
the Covered Software. If the Larger Work is a combination of Covered
Software with a work governed by one or more Secondary Licenses, and the
Covered Software is not Incompatible With Secondary Licenses, this
License permits You to additionally distribute such Covered Software
under the terms of such Secondary License(s), so that the recipient of
the Larger Work may, at their option, further distribute the Covered
Software under the terms of either this License or such Secondary
License(s).

3.4. Notices

You may not remove or alter the substance of any license notices
(including copyright notices, patent notices, disclaimers of warranty,
or limitations of liability) contained within the Source Code Form of
the Covered Software, except that You may alter any license notices to
the extent required to remedy known factual inaccuracies.

3.5. Application of Additional Terms

You may choose to offer, and to charge a fee for, warranty, support,
indemnity or liability obligations to one or more recipients of Covered
Software. However, You may do so only on Your own behalf, and not on
behalf of any Contributor. You must make it absolutely clear that any
such warranty, support, indemnity, or liability obligation is offered by
You alone, and You hereby agree to indemnify every Contributor for any
liability incurred by such Contributor as a result of warranty, support,
indemnity or liability terms You offer. You may include additional
disclaimers of warranty and limitations of liability specific to any
jurisdiction.

4. Inability to Comply Due to Statute or Regulation
---------------------------------------------------

If it is impossible for You to comply with any of the terms of this
License with respect to some or all of the Covered Software due to
statute, judicial order, or regulation then You must: (a) comply with
the terms of this License to the maximum extent possible; and (b)
describe the limitations and the code they affect. Such description must
be placed in a text file included with all distributions of the Covered
Software under this License. Except to the extent prohibited by statute
or regulation, such description must be sufficiently detailed for a
recipient of ordinary skill to be able to understand it.

5. Termination
--------------

5.1. The rights granted under this License will terminate automatically
if You fail to comply with any of its terms. However, if You become
compliant, then the rights granted under this License from a particular
Contributor are reinstated (a) provisionally, unless and until such
Contributor explicitly and finally terminates Your grants, and (b) on an
ongoing basis, if such Contributor fails to notify You of the
non-compliance by some reasonable means prior to 60 days after You have
come back into compliance. Moreover, Your grants from a particular
Contributor are reinstated on an ongoing basis if such Contributor
notifies You of the non-compliance by some reasonable means, this is the
first time You have received notice of non-compliance with this License
from such Contributor, and You become compliant prior to 30 days after
Your receipt of the notice.

5.2. If You initiate litigation against any entity by asserting a patent
infringement claim (excluding declaratory judgment actions,
counter-claims, and cross-claims) alleging that a Contributor Version
directly or indirectly infringes any patent, then the rights granted to
You by any and all Contributors for the Covered Software under Section
2.1 of this License shall terminate.

5.3. In the event of termination under Sections 5.1 or 5.2 above, all
end user license agreements (excluding distributors and resellers) which
have been validly granted by You or Your distributors under this License
prior to termination shall survive termination.

************************************************************************
*                                                                      *
*  6. Disclaimer of Warranty                                           *
*  -------------------------                                           *
*                                                                      *
*  Covered Software is provided under this License on an "as is"       *
*  basis, without warranty of any kind, either expressed, implied, or  *
*  statutory, including, without limitation, warranties that the       *
*  Covered Software is free of defects, merchantable, fit for a        *
*  particular purpose or non-infringing. The entire risk as to the     *
*  quality and performance of the Covered Software is with You.        *
*  Should any Covered Software prove defective in any respect, You     *
*  (not any Contributor) assume the cost of any necessary servicing,   *
*  repair, or correction. This disclaimer of warranty constitutes an   *
*  essential part of this License. No use of any Covered Software is   *
*  authorized under this License except under this disclaimer.         *
*                                                                      *
************************************************************************

************************************************************************
*                                                                      *
*  7. Limitation of Liability                                          *
*  --------------------------                                          *
*                                                                      *
*  Under no circumstances and under no legal theory, whether tort      *
*  (including negligence), contract, or otherwise, shall any           *
*  Contributor, or anyone who distributes Covered Software as          *
*  permitted above, be liable to You for any direct, indirect,         *
*  special, incidental, or consequential damages of any character      *
*  including, without limitation, damages for lost profits, loss of    *
*  goodwill, work stoppage, computer failure or malfunction, or any    *
*  and all other commercial damages or losses, even if such party      *
*  shall have been informed of the possibility of such damages. This   *
*  limitation of liability shall not apply to liability for death or   *
*  personal injury resulting from such party's negligence to the       *
*  extent applicable law prohibits such limitation. Some               *
*  jurisdictions do not allow the exclusion or limitation of           *
*  incidental or consequential damages, so this exclusion and          *
*  limitation may not apply to You.                                    *
*                                                                      *
************************************************************************

8. Litigation
-------------

Any litigation relating to this License may be brought only in the
courts of a jurisdiction where the defendant maintains its principal
place of business and such litigation shall be governed by laws of that
jurisdiction, without reference to its conflict-of-law provisions.
Nothing in this Section shall prevent a party's ability to bring
cross-claims or counter-claims.

9. Miscellaneous
----------------

This License represents the complete agreement concerning the subject
matter hereof. If any provision of this License is held to be
unenforceable, such provision shall be reformed only to the extent
necessary to make it enforceable. Any law or regulation which provides
that the language of a contract shall be construed against the drafter
shall not be used to construe this License against a Contributor.

10. Versions of the License
---------------------------

10.1. New Versions

Mozilla Foundation is the license steward. Except as provided in Section
10.3, no one other than the license steward has the right to modify or
publish new versions of this License. Each version will be given a
distinguishing version number.

10.2. Effect of New Versions

You may distribute the Covered Software under the terms of the version
of the License under which You originally received the Covered Software,
or under the terms of any subsequent version published by the license
steward.

10.3. Modified Versions

If you create software not governed by this License, and you want to
create a new license for such software, you may create and use a
modified version of this License if you rename the license and remove
any references to the name of the license steward (except to note that
such modified license differs from this License).

10.4. Distributing Source Code Form that is Incompatible With Secondary
Licenses

If You choose to distribute Source Code Form that is Incompatible With
Secondary Licenses under the terms of this version of the License, the
notice described in Exhibit B of this License must be attached.

Exhibit A - Source Code Form License Notice
-------------------------------------------

  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at https://mozilla.org/MPL/2.0/.

If it is not possible or desirable to put the notice in a particular
file, then You may include the notice in a location (such as a LICENSE
file in a relevant directory) where a recipient would be likely to look
for such a notice.

You may add additional accurate notices of copyright ownership.

Exhibit B - "Incompatible With Secondary Licenses" Notice
---------------------------------------------------------

  This Source Code Form is "Incompatible With Secondary Licenses", as
  defined by the Mozilla Public License, v. 2.0.
