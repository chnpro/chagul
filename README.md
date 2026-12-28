# Chagul 챠글

## [⬇ 챠글 1.0.0 APK 바로 다운로드 · Download APK](https://github.com/chnpro/chagul/releases/download/v1.0.0/Chagul-1.0.0-code2.apk)

Android 10 이상 · Titan 2 Elite · `Chagul-1.0.0-code2.apk` · versionCode 2

[설치 안내](#처음-설치하고-원래-키보드로-돌아가기) · [릴리스 노트](https://github.com/chnpro/chagul/releases/tag/v1.0.0) · [대응 소스 ZIP](https://github.com/chnpro/chagul/releases/download/v1.0.0/Chagul-1.0.0-code2-source.zip) · [English](#english-summary)

챠글은 [Plektra](https://github.com/pkb-rocks/plektra)를 너무 쓰고 싶었던 한국인이 결국 직접 한글 입력 기능을 넣어 만든 Android 키보드입니다.

Titan 2 Elite의 물리 키보드에서 두벌식 한글을 입력하고 영어로 전환할 수 있는 Android 키보드입니다. chnpro가 Plektra를 바탕으로 만든 독립 프로젝트입니다. 원 프로젝트나 기기 제조사의 공식 제품과는 별개입니다.

[알려진 제한](#알려진-제한) · [문의와 문제 제보](#문의와-문제-제보) · [미서명 빌드](#개발-환경과-미서명-빌드)

- 쌍 자·모음 더블탭 입력, 네비게이션(Nav) 모드, QuickLauncher와 키별 동작을 설정할 수 있습니다.
- 기본 사전 없이 한글을 입력하고 개인 사전에 단어를 등록할 수 있습니다. 기존 자료를 쓰거나 사전·배열 파일을 직접 가져올 수 있습니다. 앱에서 목록을 갱신하거나 내려받는 기능은 제공하지 않습니다.
- 전용 Clicks 접근성 서비스는 포함하지 않습니다. 기기와 키 배열에 따라 사용할 수 있는 동작이 다릅니다.

## 처음 설치하고 원래 키보드로 돌아가기

1. 쓰던 키보드는 켜 두세요. 나중에 돌아갈 수 있도록 현재 언어와 배열을 확인해 두세요.
2. [챠글 APK](https://github.com/chnpro/chagul/releases/download/v1.0.0/Chagul-1.0.0-code2.apk)를 다운로드해 파일을 열고 설치하세요. 챠글을 처음 설치하는데 기존 앱을 교체하라는 안내가 나오면 설치를 멈추세요. 기존 앱이나 데이터를 삭제할 필요는 없습니다.
3. Chagul 챠글을 열고 안내에 따라 Android 키보드 관리에서 활성화한 뒤 입력기로 선택하세요. 필요한 경우 챠글의 입력 언어에서 한국어 두벌식과 영어(미국) QWERTY를 활성화하세요.
4. 빈 메모에서 한글을 입력한 뒤 영어로 전환해 보세요. Ctrl+Space로 배열 전환을 켰다면 등록한 순서대로 전환됩니다.
5. 문제가 있으면 입력을 멈추고 Android 입력기 선택 메뉴에서 원래 키보드와 언어·배열을 먼저 선택하세요. 키보드 관리에서 이번에 켠 챠글만 끄고 원래 선택이 유지되는지 확인하세요.

## 내 정보는 어떻게 처리되나요?

첫 공개판은 인터넷 권한을 요청하지 않습니다. 일반 입력 중에는 앱 검색 목록을 미리 가져오지 않습니다. 앱별 동작을 적용할 때는 현재 앱의 식별자를 확인합니다. 직접 검색하거나 단축키에 연결할 앱을 선택하면 관련 앱 정보가 표시됩니다.

클립보드 기록과 개인화·자동 학습은 새로 설치하면 꺼져 있습니다. 기록을 켜지 않아도 붙여넣을 수 있습니다. 네비게이션(Nav) 모드 키에 연결한 앱 식별자는 매핑 파일과 함께 백업이나 기기 이전에 포함될 수 있습니다. 수동 백업 ZIP은 암호화되지 않습니다.

Android 받아쓰기를 시작하면 시스템 인식기가 음성을 처리합니다. FUTO를 선택해 시작하면 사용 설정된 FUTO 음성 입력기로 전환합니다. 시스템 인식기, 외부 입력기, 문서 제공자와 브라우저는 각자 네트워크를 사용할 수 있습니다. 이 버전의 챠글은 OpenAI·OpenRouter로 음성을 보내거나 모델·키를 조회하지 않습니다. 이전 선택은 자동으로 바꾸지 않습니다. 음성 입력 설정에서 사용할 방식을 선택하거나 이전 키와 사용 통계를 지울 수 있습니다.

설정 → 앱 정보 → 개인정보 안내에서 보관·삭제와 공유 범위를 확인하세요. [한국어 안내](app/src/main/assets/common/privacy-ko.md)와 [English guide](app/src/main/assets/common/privacy.md)를 읽는 것만으로 개별 기능에 동의하게 되지는 않습니다.

## 확인한 범위

**공개한 1.0.0(코드 2)은 출시 당시 실기기에서 시험하지 않았습니다.**

전용 문의처를 추가하기 전의 비공개 일반판 1.0.0을 Titan 2 Elite 한 대에 새로 설치해 기본 ㅊ 아이콘, 앱 정보의 개인정보 안내·고지·크레딧과 구성 명세 내보내기 선택창을 확인했습니다. 공유 대상을 선택하지 않았습니다. 이때 원래 키보드를 계속 사용했고 챠글 입력기는 켜지 않았습니다. 이 일반판의 실제 한영 입력·전환, 자동 이전이나 초기 설정값은 실기기에서 확인하지 않았습니다. 위 기본 동작 설명은 코드와 시험에 근거합니다.

## 알려진 제한

- 가상 기기에서는 QuickLauncher를 닫자마자 입력하면 첫 글자가 빠진 경우가 있습니다. Titan 2 Elite에서의 재현 여부는 확인되지 않았습니다. 입력란에 커서가 돌아온 뒤 입력하세요.
- 큰 클립보드 항목을 반복해서 읽지 못하면 뒤쪽 항목이 보이지 않을 수 있습니다. 시험에서는 저장된 원문이 유지됐습니다.
- 중복 키가 있는 구형 프랑스어 교정표는 백업 생성이나 복원이 거부될 수 있습니다. 복원 전 원본을 별도로 보관하세요.
- 프랑스어 표시·입력은 이번 배포 대상에서 제외했습니다. 공유 AZERTY와 기존 사용자 자료는 유지합니다. 기기 언어와 외부 인식기의 언어 선택은 별도입니다.
- 내장 타건음, 기본 사전 파일, 사전에서 만든 단어 연습 목록과 카오모지 모음은 포함하지 않습니다. 목록 정보 18건은 로컬 파일 및 백업 대조용입니다. 문장·채팅·토큰 연습 자료는 포함합니다. 자동 업데이트와 연습 업로드는 꺼져 있습니다.

## 문의와 문제 제보

개발자　chnpro

지원 및 개인정보 문의　chnpro.apps@gmail.com

개인정보 문의와 열람·정정·삭제 요청은 위 이메일로 간단히 보내 주세요. 개발자는 발신 주소와 메일에 적어 보내신 내용을 확인합니다. 공개 이슈에 개인 정보를 올리지 마세요.

오류를 제보할 때는 앱 버전, Android 주 버전, 배열, 기능, 가상 예시로 설명한 재현 순서와 기대·실제 결과만 적어 주세요. 기기·계정·앱 식별자, 실제 입력문, 클립보드 내용, 비밀번호와 API 키, 화면 캡처, 백업 파일과 진단 원문은 보내지 마세요. 입력이 빠지거나 다른 앱이 열리면 재현을 반복하지 말고 원래 키보드로 돌아가세요.

## English summary

Chagul is what happens when a Korean developer wants to use [Plektra](https://github.com/pkb-rocks/plektra) so badly they end up adding Korean input support themselves.

Chagul 챠글 is an independent Android keyboard maintained by chnpro. It builds on Plektra and focuses on Korean two-set typing on the Titan 2 Elite. Version 1.0.0 (version code 2) supports Android 10 and later. It excludes the dedicated Clicks accessibility service. You can configure Double-tap Korean keys, Nav Mode, QuickLauncher and individual key actions.

Keep your previous keyboard enabled and note its language and layout. [Download the Chagul APK](https://github.com/chnpro/chagul/releases/download/v1.0.0/Chagul-1.0.0-code2.apk), open the file and install it. If Android asks to replace an app on your first Chagul installation, stop. Keep your existing apps and data. Enable Chagul in Android keyboard settings and select it. Enable Korean two-set and US English QWERTY as needed. Try them in a blank note. To return, select the original keyboard, language and layout before disabling only the Chagul keyboard you enabled. Check the selection again.

**At launch, we had not tested version code 2 on a physical device.** Before adding the contact details, we installed a private copy of version 1.0.0 (version code 1) on one Titan 2 Elite and confirmed the icon, privacy guide, notices, credits and the component inventory share sheet. Chagul remained disabled as an input method. We did not test typing, language switching, automatic transfers or initial settings on that build.

Wait for the cursor to return after closing QuickLauncher. An emulator missed the first character in this situation. Repeated read errors on large clipboard items may hide later entries. Backups containing legacy French correction tables with duplicate keys may fail. Keep the originals.

You can use Korean and your personal dictionary without a base dictionary. Import dictionaries and layouts locally. This release does not request Android’s INTERNET permission. Android dictation uses the system speech recognizer. Starting voice input with FUTO selected switches to the enabled FUTO keyboard. The recognizer, other keyboards, document providers and browsers may use their own network connections. Clipboard history, personalization and automatic learning are off on a fresh install. Paste works with history off. Manual ZIP backups are unencrypted. Read the [privacy guide](app/src/main/assets/common/privacy.md) before sharing files.

See the D1 icon notice in [Notices and licenses](THIRD_PARTY_NOTICES.md). The permission takes effect on official publication of a release containing the notice and covers only the rights chnpro can license in the finished PNGs.

### Support and bug reports

Developer　chnpro

Support and privacy contact　chnpro.apps@gmail.com

For privacy questions or requests to access, correct or delete personal data, send a brief email to the address above. The developer can see your email address and the details you send. Keep personal information out of public issues.

For a bug report, include the app and Android versions, layout, feature, steps using made-up examples, and expected and actual results. Leave out device, account and app identifiers, real input, clipboard contents, passwords, API keys, screenshots, backups and raw diagnostics. If input goes missing or another app opens unexpectedly, stop testing and return to your original keyboard.

## 개발 환경과 미서명 빌드

| 항목 | 값 |
|---|---|
| 배포 구성 | `stableNoAccessibilityRelease` |
| 설치 ID | `io.github.chnpro.chagul` |
| 버전 | 1.0.0 · versionCode 2 · 첫 정식 출시 |
| SDK | minSdk 29, targetSdk 36, compileSdk 36 |
| 도구 | JDK 17, Android SDK 플랫폼 36, Build Tools 36.0.0, Gradle 8.13 래퍼 |

압축을 새 폴더에 풀고 `gradlew`와 `settings.gradle.kts`가 있는 폴더에서 실행하세요. JDK 17에 `JAVA_HOME`을, Android SDK에 `ANDROID_HOME`을 지정하세요. 실행 비트를 복원하지 않는 압축 해제 도구를 썼다면 Unix에서 `chmod +x gradlew scripts/build-stable-release-unsigned.sh`로 복원할 수 있습니다. 아래 오프라인 명령은 래퍼 배포본, 빌드 의존성과 시험용 Android 자료가 로컬에 준비된 환경을 전제로 합니다. 래퍼는 Gradle 배포본이 없으면 오프라인 옵션을 처리하기 전에 다운로드를 시도할 수 있습니다. 격리 환경에서는 미리 준비한 Gradle 8.13과 의존성 캐시를 사용하세요. Debug는 설치 ID에 `.debug`를 붙입니다. 릴리스 서명키 없이 빌드할 수 있으며 미서명 산출물은 일반 설치용으로 사용하지 마세요.

```sh
./gradlew --offline --no-daemon --console=plain -PCHAGUL_VERSION_CODE=2 :app:assembleStableNoAccessibilityRelease
```

출력은 `app/build/outputs/apk/stableNoAccessibility/release/app-stableNoAccessibility-release-unsigned.apk`입니다. **조립이 끝난 뒤** 같은 작업 폴더에서 Python 3으로 [동봉 명세 검사](scripts/verify-kr-sbom.py)와 [검사기 회귀](scripts/test_verify_kr_sbom.py)를 실행하세요.

```sh
python3 scripts/verify-kr-sbom.py app/build/outputs/apk/stableNoAccessibility/release/app-stableNoAccessibility-release-unsigned.apk stableNoAccessibilityRelease io.github.chnpro.chagul 1.0.0 2
python3 scripts/test_verify_kr_sbom.py -v
```

동봉 명세는 CycloneDX 1.6 JSON입니다. 공식 1.6.2 스키마의 Draft-07 검사와 앱에서 내보낸 파일의 일치 확인은 별도 절차입니다.

## 개발자용 시험 기록

전체 단위 시험과 Release lint는 각각 실행하세요. 첫 명령이 실패해도 두 번째 명령은 별도로 실행할 수 있습니다.

```sh
./gradlew --offline --no-daemon --console=plain -PCHAGUL_VERSION_CODE=2 :app:testStableNoAccessibilityDebugUnitTest
./gradlew --offline --no-daemon --console=plain -PCHAGUL_VERSION_CODE=2 :app:lintStableNoAccessibilityRelease
```

2026-12-28 문안 보완 전 전체 시험 3,563건 중 3,538건 통과, 단언 실패 9건, 파일 없음 예외 2건, 생략 14건으로 Gradle은 종료값 1을 반환했습니다. 당시 공개판 필수 3,538건은 모두 통과했습니다. 같은 시점의 lint는 번역 누락 오류 1,337건, 기타 오류 0건, 경고 959건, 힌트 63건입니다. 위 수치는 문의처를 추가하기 전의 기록입니다. 1.0.0 배포본에는 전용 문의처를 담은 한영 안내문이 포함됩니다.

공개판 필수 판정은 전체 XML의 별도 집계입니다. 공개 트리에는 전용 집계 명령이 없습니다. `app/build/test-results/testStableNoAccessibilityDebugUnitTest/TEST-*.xml`의 클래스와 메서드, SDK별 접미사를 시험 선언과 대조합니다. 누락이나 중복이 없는지 확인한 뒤 아래 원본 의존 사례와 기존 생략의 **정확한 이름과 원인**을 대조하세요. 새 실패나 생략은 별도로 남겨야 합니다. 결과 수만 빼서 성공으로 보거나 시험 실행에서 제외하지 마세요.

<details>
<summary>원본 의존 11건과 기존 생략 14건</summary>

사례 번호는 과거 대조용 식별자입니다. 네 원본이 빠진 구성에서 아래 11건은 SDK 33으로 실행됩니다.

| 사례 | 클래스와 메서드 | 원인 |
|---|---|---|
| 015 | `rocks.pkb.plektra.backup.BackupPreferenceContractIntegrationTest.typingSoundRestore_replacesExistingPackAsAUnit` | `typing_click_normal_1.ogg` · 타건음 원본 누락 |
| 016 | `rocks.pkb.plektra.backup.BackupPreferenceContractIntegrationTest.richExport_restoresFreshUserStateWithZeroSkippedKeys` | `typing_click_normal_1.ogg` · 타건음 원본 누락 |
| 018 | `rocks.pkb.plektra.backup.BackupPreferenceContractIntegrationTest.typingSoundPackInstallFailure_restoresPreviousPackExactly` | `typing_click_normal_1.ogg` · 타건음 원본 누락 |
| 019 | `rocks.pkb.plektra.backup.BackupPreferenceContractIntegrationTest.typingSoundRestore_rejectsCorruptSupportedExtensionBeforeTargetMutation` | `typing_click_normal_1.ogg` · 타건음 원본 누락 |
| 029 | `rocks.pkb.plektra.core.suggestions.GermanBaseDictionaryEverydayWordsTest.bundledGermanDictionaryMatchesOfflineCatalogAndPassesStreamingValidation` | `de_base.dict` · 독일어 사전 열기 예외 |
| 030 | `rocks.pkb.plektra.core.suggestions.GermanBaseDictionaryEverydayWordsTest.vprgesternSuggestsVorgesternFirstAndRecognizesVorgesternAsKnown` | `de_base.dict` · 독일어 vorgestern 수록 전제 |
| 040 | `rocks.pkb.plektra.backup.NotesAndDictionaryBackupTest.bundledDictionarySatisfiesOlderBackupHashForSameIdAndFilename` | `de_base.dict` · 독일어 내장 사전 백업 대조 |
| 043 | `rocks.pkb.plektra.backup.NotesAndDictionaryBackupTest.repositoryPackIsReferenceAndBundledPackNeedsNoDownload` | `en_base.dict` · 영어 사전 열기 예외 |
| 052 | `rocks.pkb.plektra.data.symbols.PickerExtrasTest.kaomojiComeAsACategoryAndAsSearchResultsWhenTurnedOn` | `kaomoji.txt` · 카오모지 분류·검색 |
| 092 | `rocks.pkb.plektra.data.symbols.SymbolAndKaomojiSearchTest.kaomojiAreFoundInEnglishAndGerman` | `kaomoji.txt` · 카오모지 검색 |
| 094 | `rocks.pkb.plektra.inputmethod.TextReplacementActiveLanguageServiceTest.hardwareKeysGermanAndEnglishWithRealLoadedGermanDictionary_protectsImAndAllowsEnglishContraction` | `de_base.dict` · 독일어 im 수록 전제 |

기존 생략은 선택적 화면 렌더링 12건, nightly 전용 1건과 외부 age 도구 대조 1건입니다.

- `rocks.pkb.plektra.AppAppearanceSettingsScreenTest.renderAppearanceScreenshotsWhenRequested`
- `rocks.pkb.plektra.NotesCompactRenderTest.renderAllScreens`
- `rocks.pkb.plektra.NotesCompactRenderTest.renderListWithManyNotes`
- `rocks.pkb.plektra.NotesCompactRenderTest.renderNarrowRightToLeftWindowWithCentredCutout`
- `rocks.pkb.plektra.NotesCompactRenderTest.renderNarrowRightToLeftWindowWithCornerCutout`
- `rocks.pkb.plektra.NotesCompactRenderTest.renderNarrowWindowWithCentredCutout`
- `rocks.pkb.plektra.NotesCompactRenderTest.renderNarrowWindowWithCornerCutout`
- `rocks.pkb.plektra.SettingsFullscreenRenderTest.compact`
- `rocks.pkb.plektra.SettingsFullscreenRenderTest.compactSearch`
- `rocks.pkb.plektra.SettingsFullscreenRenderTest.wide`
- `rocks.pkb.plektra.SuggestionSettingsLayoutTest.renderSettingsScreenshotsWhenRequested`
- `rocks.pkb.plektra.W19cScreenTest.nightlyWarningPrecedesTheButtonAndOnlyTheTapAppliesSettings`
- `rocks.pkb.plektra.training.AgeEncryptorTest.referenceAgeCliDecryptsEmptySingleAndMultiChunkPayloads`
- `rocks.pkb.plektra.uipoc.HybridCRenderTest.renderScreenshotsWhenRequested`

</details>

[기존 검증 스크립트](scripts/build-stable-release-unsigned.sh)는 먼저 전체 시험을 실행하고 실패 시 조립 전에 중단됩니다. Bash, Python 3, shasum, SDK 명령줄 도구가 필요하며 자체 오프라인 옵션이 없습니다.

## 대응 소스와 배포

[1.0.0 릴리스](https://github.com/chnpro/chagul/releases/tag/v1.0.0)에서 서명된 APK와 같은 버전의 [대응 소스 ZIP](https://github.com/chnpro/chagul/releases/download/v1.0.0/Chagul-1.0.0-code2-source.zip)을 제공합니다. 빌드 설정과 스크립트, 이용 조건이 들어 있습니다. 원본 리비전은 [v1.0.0](https://github.com/chnpro/chagul/tree/v1.0.0)입니다. 공개 후 기본 브랜치의 설치 안내를 수정했으므로 배포 당시 소스가 필요하면 대응 소스 ZIP을 받으세요.

<details>
<summary>파일 무결성 확인(선택) · Optional file verification</summary>

다운로드한 파일의 SHA-256을 [SHA256SUMS](https://github.com/chnpro/chagul/releases/download/v1.0.0/SHA256SUMS)에서 같은 파일명의 값과 비교할 수 있습니다. 값이 다르면 해당 파일을 사용하지 마세요.

You can compare each file’s SHA-256 with its entry in [SHA256SUMS](https://github.com/chnpro/chagul/releases/download/v1.0.0/SHA256SUMS). Do not use a file if the values differ.

</details>

### 소스 묶음에서 확인할 수 있는 것

- 앱 소스와 시험, 리소스, 래퍼, 버전 목록, 빌드 설정과 검사기를 포함합니다. 앱 빌드에 별도 개발 이력이나 개인 서명 자료는 필요하지 않습니다. 빌드 후 `assets/plektra-sbom.cdx.json` 항목을 APK 안에서 확인할 수 있습니다.
- [이모지 생성 도구와 입력표](tools/emoji-policy/README.md)로 동봉된 호환성 표를 재생성할 수 있습니다. 더 앞 단계인 관측표 추출에는 별도 원자료와 도구가 필요합니다.
- 앱 아이콘은 완성 PNG 20개와 Android 연결·색상 XML 5개로 구성됩니다. 제작 서체와 편집 원본은 포함하지 않습니다. 대표 아이콘에 관한 제3자 권리와 편집 원본 제공 범위는 아래 이용 조건과 고지를 확인하세요.

## 출처, 기여와 이용 조건

Plektra와 그 전신 Pastiera의 저작권과 기여 기록을 유지합니다. 프로젝트에는 [GNU GPL 버전 3 전문](LICENSE)을 적용합니다(GPL-3.0-only). 유용성이나 특정 목적 적합성 등을 보증하지 않습니다. 각 구성 요소는 [자료별 저작권 및 라이선스 고지](THIRD_PARTY_NOTICES.md)와 [개별 전문](third_party/licenses/)을 확인하세요. 권리 검토가 남은 도안과 자료까지 일괄 허가하는 표기가 아닙니다.

- [Plektra 원본 소스](https://github.com/pkb-rocks/plektra), [원본 변경 기록](CHANGELOG.md), [기여자와 후원처](app/src/main/assets/common/about_credits.md)
- [앱 내 고지](app/src/main/assets/common/third_party_notices.md), [LatinIME 화면 자료](app/src/main/assets/common/notices/aosp_latinime.md)
- [Plektra 후원](https://opencollective.com/plektra), [원본 운영자 표시](https://pzauner.de/Notes/.hidden/Impressum.pdf). 원본 프로젝트의 문의처와 후원처입니다.

빌드에 표기한 상위 버전 26.09는 기본값입니다. [Plektra 기준 커밋](https://github.com/pkb-rocks/plektra/commit/fc54597c5492fe6682aac9816a4b9b14851ed8a9)과 개별 파일을 대조했으며 같은 이름의 정식 릴리스 여부는 확인되지 않았습니다.

## 수정 이력

- 2026-12-23에 설치 ID와 앱 전용 동작, 이름, 아이콘과 기본 색상, 내부 설정 이동, Clicks 전용 서비스의 적용 범위와 배포 구성을 변경했습니다. Kotlin 패키지, 기존 설정과 명령 ID를 유지했습니다.
- 2026-12-25에 클립보드·학습·음성 선택을 설치별로 보호하고 백업 범위, 한글 조합, 추천 교체, 붙여넣기, 사전·배열 설치와 복원 확인을 수정했습니다.
- 2026-12-26에 Stable 아이콘 리소스를 소스에 포함하고 자료별 고지와 구성 명세서 생성 설정을 정리했습니다. 앱 정보에서 개인정보 안내 초안과 라이선스 전문을 오프라인으로 읽을 수 있습니다.
- 2026-12-27에 일반 입력 시 앱 목록 조회와 식별 로그를 줄이고 앱 선택·단축키 확인, 한영 개인정보 안내, 의존성 고지와 구성 명세 검사를 보완했습니다. Shizuku의 MIT 전문, Public Suffix List의 고정 원전·변환 설명과 MPL 2.0 전문, 연습 자료의 상위 배포 선언을 고지에 반영했습니다.
- 2026-12-27에 Titan 2 캡션 바 안내 그림 두 장을 공통 도형으로 새로 그려 교체하고 시험용 4×4 배경도 별도로 생성했습니다. 기존 튜토리얼 귀속은 유지했습니다. 그림별 해시와 벡터 대조 범위를 구성 명세 및 고지에 반영했습니다.
- 2026-12-27에 화면 아이콘 38개를 교체했습니다. 30개는 Google Material 고정판을 변환·편집했고 8개는 프로젝트에서 그렸습니다. 원전과 변경 내용은 각 XML과 고지에, 교체한 소스 XML의 해시는 구성 명세에 기록합니다. 알림의 작은 키보드와 별개인 대표 아이콘 도안은 그대로입니다.
- 2026-12-27에 Material 도안 대조 범위와 Unihertz 파서·시험의 이식 기여 기록을 보완했습니다.
- Plektra가 `92a93573`에서 도입한 수동 별칭 142개는 기호 115개를 가리킵니다. 영문 이모지 별칭 4,241개는 CLDR 주석과 Unicode 이모지 범주에서 왔습니다. 양쪽에 같은 이름이 43개 있지만 가리키는 문자는 모두 다릅니다. 수동 별칭 도입 직전과 도입 시점에 프로젝트 루트의 GPLv3 전문은 같습니다. TypeQ25 `8bb0c834`와 astroboii47의 Pastiera 기여본 `6dd657ef`에 같은 141개 이름의 목록이 있습니다. Pastiera PR 259의 재작성 과정에서 138쌍이 유지됐고 `ldquo`·`lsquo`·`rsquo` 값이 수정됐으며 `rdquo`가 별도 이름으로 추가됐습니다. 직접 반입 방향과 최초 작성자, TypeQ25의 이모지 자료용 Cal Henderson MIT 고지가 기호 목록에도 적용되는지는 미확정입니다.
- 공개 포크에서 Flux-Sniffer-Mods는 `e2665313`으로 기호 배열을 추가하고 Pastiera의 기존 선택기 일부를 수정했습니다. Plektra는 2026년 11월 9일 `ad62d4eb`에서 Flux Keyboard의 기호 페이지를 각색했습니다. 두 Flux 비교판의 7쪽은 쪽당 24자리이고 현재 7쪽은 쪽당 23자리입니다. 두 비교판의 기호 검색과 셀 표시 구간은 서로 일치합니다. Plektra는 기존 선택기에 기능을 연결한 뒤 검색과 불러오기, 최근 사용 처리를 `PickerExtras.kt`로 분리했습니다. 챠글은 편집기 전환과 붙여넣기 처리를 보완했습니다. 기호 161개의 위치를 유지하며 정확한 원판과 이용 조건은 계속 확인 중입니다.
- 이모지 호환성 규칙은 API 29 이상에서 기존 판정 동작을 유지하기 위해 Unicode Emoji Test 18.0과 DerivedAge 수치, AOSP Noto 4판의 국기 합자 관측을 사용합니다. XK에 별도 규칙이 있습니다. 2,717개 항목의 7개 등급은 기기 지원을 보장하지 않습니다. E17.0과 E18.0은 기기 검사에 맡깁니다. 생성 방법과 적용 조건은 [이모지 호환성 설명](tools/emoji-policy/README.md)에 있습니다.
- 이전 등급표의 초기 2,597개 중 OpenBoard의 선행 목록과 2,427개가 일치하고 HeliBoard에서 170개가 더 확인됩니다. API 34·35에는 추정치가 포함됩니다. Google 선행 자료의 판본과 조건, 17판 범주의 새 문자 163개가 등급표에서 빠진 경위는 미확정입니다. 후속 Unicode 갱신분과 구분해 제3자 고지에 기록했습니다.
- 2026-12-28에 기본 ㅊ을 쓰는 D1 아이콘의 [제주돌담체 출처](https://earlyfont.com/20/?idx=1)와 한영 이용 안내를 고지에 반영했습니다. 이 고지를 담은 판이 공식 공개될 때 chnpro가 허락할 권한이 있는 완성 PNG 부분에만 효력이 생깁니다. 자세한 조건은 위 자료별 고지의 ‘D1 아이콘 안내’를 확인하세요.
- 2026-12-28에 한영 개인정보 안내, 사전 목록·이모지·아이콘 고지와 크레딧을 보완했습니다. 앱 정보에서 읽는 문구와 원기여자 표시를 함께 검사합니다.
- 2026-12-28에 비공개 일반판에서 직접 확인한 범위, 문제 제보 방법과 소스 빌드 절차를 보완했습니다. [출처 고지](THIRD_PARTY_NOTICES.md)의 추가 설명은 위구르 문자 위치와 사전 표시 정보의 작성 경로를 다룹니다.

- 2026-12-28에 사전 목록의 이름 18개와 짧은 설명 17개를 새로 작성했습니다. 기술 정보 126개와 항목 순서는 유지했습니다. 이 표시 문구와 이모지 지원표의 도구·표 구성·규칙·결과 중 chnpro가 권리를 보유하고 제공할 수 있는 신규 작성분에 한해 GPL-3.0-only를 적용합니다. Unicode 자료, 기존 기여와 사전 기술 정보의 출처와 이용 조건을 유지합니다. 이 결정에는 사전 본체와 대표 아이콘이 포함되지 않습니다.
