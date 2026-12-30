# Nava 3.45 compatibility patch

Actual release baseline: published signed 3.44, code 65, SHA-256 `e1687b0818fe8b0f020d2e2b3919e88fdcf2349d4fd08f6432f386450ea20734`. A concurrent agent published 3.44 after the initial 3.43 candidate was built, so the patch was rebased onto the exact 3.44 artifact instead of overwriting it. Only `ArtistNames.accepts$exactPair` gets an earlier primary-artist membership check, after exact title/version check. All 1,489 DEX classes remain, with exactly ArtistNames changed; the only changed ZIP content entries are the manifest and DEX. The 3.44 UI changes are retained.

The exact title with primary artist among the credited names is accepted even with additional guest credits; unrelated primary artists and different versions remain rejected. Source in this branch is a compatibility patch, not the full separately developed 3.44 tree. API schema, source and coin logic are unchanged.

29 Kotlin metadata identity tests passed; signed package code 66/version 3.45 and original certificate verified. Public APK SHA-256 `35c876ffc8b95133b4b84acae540581a3d8538acd08e8bd8c702a339d769bc87`. No audio was fetched by testing.
