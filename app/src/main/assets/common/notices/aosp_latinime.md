# Android Open Source Project LatinIME

Plektra's full virtual keyboard mode uses AOSP LatinIME as a reference for keyboard geometry and includes AOSP-derived keyboard visual assets.

- Project: Android Open Source Project, LatinIME (`platform/packages/inputmethods/LatinIME`)
- Source repository: https://android.googlesource.com/platform/packages/inputmethods/LatinIME
- Pinned source revision used as reference: `127336e9f29d69607eab55982324b210279ae8c5`
- License: Apache License, Version 2.0

The Apache License, Version 2.0 text is included in `assets/common/licenses/Apache-2.0.txt` and in the repository under `third_party/licenses/Apache-2.0.txt`.

Chagul includes the Plektra adaptation of the geometry in AospKeyboardView.kt and LatinIME-derived keyboard backgrounds, keys, spacebar, preview and popup nine-patches in drawable-mdpi through drawable-xxxhdpi. The reference above covers visuals and geometry. No LatinIME dictionary files are included. Suggestions, status and prediction bars, IME lifecycle, settings, physical keyboard behavior and custom dictionary handling are project code unless separately attributed.
