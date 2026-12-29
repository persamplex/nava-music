# Nava 3.26 compatibility patch

The published 3.25 APK (versionCode 46, SHA-256 `576e474e9ede2271c814a26d47b7847093ee9066024eb674f9ce2f8324cb8e40`) contains animation and genre fixes not present in the accessible tracked 3.24 source. To preserve those changes, this release is a narrowly scoped compatibility patch of the owner's 3.25 APK. Do not rebuild the full 3.24 source for production until the missing 3.25 source changes have been merged.

The 18 compiled classes associated with `ArtistNames` and `SongSearch` were byte-for-byte identical in disassembly between 3.24 and 3.25. After recompilation of the two source files, only those classes were replaced in the 3.25 DEX; disassembly verified 1,432 classes total, exactly six classes changed, no unexpected changes, and all other classes were unchanged. The binary manifest version increments to 47 / 3.26; original resources and other APK entries remain identical. Source fix is tracked on this branch for later integration with the full 3.25 source.

Validation: full Kotlin compile, 15 collaborative identity cases and 16 conservative lookup cases. No actual media was downloaded in tests. API and existing connected-library source workflow unchanged. Real-device playback and transfer availability are not established by these tests.
