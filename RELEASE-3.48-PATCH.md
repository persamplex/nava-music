# Nava 3.48 (69) compatibility release

Base: exact published 3.47 (68), SHA-256 `fb0b6ea9fa4a89647be92fa02531aa88d46f727e7d8be2255a76efd5936522f0`. This branch contains compatibility patches, not a complete modern Gradle source tree. Do not rebuild older main as 3.48.

Apply to apktool 2.11.1 decoded base (with -r), in order:

- `patch -p1 < compat/3.48/explore-tab.patch`
- `patch -p1 < compat/3.48/explore-tab-annotation.patch`
- `python compat/3.48/patch_cover_fallback_347.py DECODED_DIR`

The remaining synchronous artist-shelf and playlist-phase computation runs in a single background task using track/suggestion/profile/current snapshots, with validated cache and stale completion rejection. Header bind and compute have separate timing events. The cover fix restores opaque theme background and existing default artwork only for a confirmed miss, retaining real-cover transitions and stale tag guards. No API, playback transport, download sources, or layout changes.

Verified: 15 synthetic cover/cache/stale tests, APK assembly and roundtrip decode; exact combined DEX changes MainActivity and new ExploreHeaderTask, 1492 to 1493 classes; only classes.dex and AndroidManifest.xml non-signature entries changed. Android package ir.nava.music version 3.48 code 69. Device runtime/frame time not yet verified.

Published signed APK SHA-256 `b295af864820edfe364e2be02ff2b0235da69156f5c617cf44cebd3790611e01`; signer certificate SHA-256 `425b86796aab747734d176e60dd2aa3a28590d36c1e1baf961f2f1d44806506e`, matches 3.47. Public manifest and APK hash verified. Previous 3.47 artifact retained.
