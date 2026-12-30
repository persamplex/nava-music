# Nava 3.49 (70)

Base exact public signed 3.48 (69), SHA-256 b295af864820edfe364e2be02ff2b0235da69156f5c617cf44cebd3790611e01. This is a compatibility patch branch, not a complete contemporary Gradle source tree. Decode with apktool 2.11.1 -r. Apply compat/3.49/settings-mini.patch in decoded directory, then run compat/3.49/patch_default_cover_348.py on decoded directory. Reassemble, replace DEX and bump manifest version only; zipalign and sign with the existing release certificate.

Settings-only mini visibility guard in layoutMini, refreshPlayerUi, setMiniHiddenForPlayer and two helpers. Seven modeled lifecycle cases and static call-path checks passed; playback untouched. Cover binding now selects cached real high or small art, valid displayed same-track bitmap, or immediately generated existing Nava placeholder; async real artwork can replace default. No networking/download changes.

Combined APK build, round-trip disassembly verified: 1493 classes unchanged in count, only MainActivity altered; non-signature ZIP entries unchanged except DEX and manifest. Package ir.nava.music, code 70, name 3.49. Physical phone runtime not verified.

Public APK SHA-256 4de1825b323dfdd11a8b00ff7704dc065a3400c1b7bb60f08a26bf9186d84c5d, release certificate SHA-256 425b86796aab747734d176e60dd2aa3a28590d36c1e1baf961f2f1d44806506e. Manifest and public APK hash verified. Previous 3.48 artifact retained.
