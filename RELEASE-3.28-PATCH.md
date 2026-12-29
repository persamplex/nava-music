# Nava 3.28 compatibility patch

Based on the published signed Nava 3.27 APK, code 48, SHA-256 `d43e9cf60f006b3e140c38069d7752f492c6e1cc6197a860597f4451c199e99e`. Preserve the existing animation and genre improvements whose original 3.25 source is not tracked. Only ArtistNames and manifest version information change. The Android package remains `ir.nava.music`.

Exact title and primary artist can match when a provider omits one or more guest credits; conflicting additional artists and differing song/version titles are rejected. The API schema, network timing, coin accounting, and sources are unchanged.

Verified: 24 metadata-only identity tests, including the recorded missing-guest case, full Kotlin compilation, all 1,433 DEX classes preserved with exactly ArtistNames changed, versionCode 49, signer unchanged, published APK SHA-256 `cf127398b57b926642d445a5262acbbd39c509d23091c9a4af7a791b26d8d7ad`. No audio fetched in testing.
