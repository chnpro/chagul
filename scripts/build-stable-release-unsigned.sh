#!/usr/bin/env bash

set -euo pipefail

fail() {
  printf 'ERROR: %s\n' "$1" >&2
  exit 1
}

[[ $# == 1 && "$1" =~ ^[1-9][0-9]*$ ]] || fail "Usage: $0 VERSION_CODE"
version_code=$1
version_name=1.0.0
flavor=stableNoAccessibility
task_flavor=StableNoAccessibility
expected_app_id=io.github.chnpro.chagul
variant=no-accessibility

root_dir=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
apk="$root_dir/app/build/outputs/apk/$flavor/release/app-$flavor-release-unsigned.apk"
sha_file="$apk.sha256"
sdk_root=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}
apksigner="$sdk_root/build-tools/36.0.0/apksigner"
apkanalyzer="$sdk_root/cmdline-tools/latest/bin/apkanalyzer"

[[ -x "$apksigner" ]] || fail "Android Build Tools 36.0.0 apksigner is unavailable"
[[ -x "$apkanalyzer" ]] || fail "Android SDK apkanalyzer is unavailable"

cd "$root_dir"
gradle_args=("-PCHAGUL_VERSION_CODE=$version_code")
./gradlew ":app:test${task_flavor}DebugUnitTest" "${gradle_args[@]}"
./gradlew ":app:assemble${task_flavor}Release" "${gradle_args[@]}"

[[ -f "$apk" ]] || fail "Gradle did not create the expected unsigned APK"

if "$apksigner" verify "$apk" >/dev/null 2>&1; then
  fail "Gradle output is already signed"
fi

actual_app_id=$("$apkanalyzer" manifest application-id "$apk")
actual_version_code=$("$apkanalyzer" manifest version-code "$apk")
actual_version_name=$("$apkanalyzer" manifest version-name "$apk")
actual_debuggable=$("$apkanalyzer" manifest debuggable "$apk")

[[ "$actual_app_id" == "$expected_app_id" ]] || fail "expected $expected_app_id, got $actual_app_id"
[[ "$actual_version_code" == "$version_code" ]] || fail "unexpected version code: $actual_version_code"
[[ "$actual_version_name" == "$version_name" ]] || fail "unexpected version name: $actual_version_name"
[[ "$actual_debuggable" == "false" ]] || fail "release APK is debuggable"

manifest=$("$apkanalyzer" manifest print "$apk")
service_present=false
if [[ "$manifest" == *'android.permission.BIND_ACCESSIBILITY_SERVICE'* ||
      "$manifest" == *'android.accessibilityservice.AccessibilityService'* ]]; then
  service_present=true
fi
if [[ "$variant" == "no-accessibility" && "$service_present" == true ]]; then
  fail "no-accessibility APK still declares an accessibility service"
fi
python3 scripts/verify-kr-sbom.py "$apk" "${flavor}Release" "$actual_app_id" "$actual_version_name" "$actual_version_code"
shasum -a 256 "$apk" >"$sha_file"

printf 'Success: unsigned Chagul stable release built and verified.\n'
printf 'application_id=%s\n' "$actual_app_id"
printf 'apk_variant=%s\n' "$variant"
printf 'version_name=%s\n' "$actual_version_name"
printf 'version_code=%s\n' "$actual_version_code"
printf 'apk=%s\n' "$apk"
printf 'sha256=%s\n' "$sha_file"
