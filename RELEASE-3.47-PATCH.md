# Nava 3.47 stability compatibility patch

Actual signed baseline 3.46, versionCode 67, SHA-256 `749511777abec94db310cedc7ec33b2c4f5e2c54598f5907094ebfa872a758f1`. This branch records the exact original-APK compatibility changes; the separately developed full source for later versions is not tracked. Apply to an apktool-decoded copy of that baseline, in this order:

1. `python compat/3.47/patch_heading_chart_346.py DECODED` (fixed content slot, Latin `1m` labels; same chart values).
2. From decoded root, apply `patch -p1 --fuzz=0` to `nava-346-perf.patch`, `nava-346-perf-followup.patch`, `nava-346-perf-hardening.patch`, then `nava-346-perf-preload.patch` in order. Profile calculation moves off UI thread with single-flight, snapshot/revision guards, facet caching, neutral pending covers, generation-guarded background and matching preloads. No search deadline, data filtering, or recommendation logic changes.
3. `python compat/3.47/patch_seek_346.py DECODED` (helper must be adjacent). Keep latest user seek target visible until actual MediaPlayer seek completion; serialize rapid seeks, clear on track changes, leave position reads used by transport/stats intact. Java helper source included.

APK rebuilt/re-disassembled successfully. 21 deterministic seek helper cases passed, each patch rebuilt independently, combined APK 1,490→1,492 classes with exactly 11 expected changed/added classes; only manifest and DEX ZIP data changed. Real Android device UI performance/visual outcome not yet measured; no protected audio fetched by tests. API unchanged. Cardi metadata inspection found only Cardi 3, correctly rejected as a different title.

Published 3.47, code 68, SHA-256 `fb0b6ea9fa4a89647be92fa02531aa88d46f727e7d8be2255a76efd5936522f0`; release cert SHA-256 `425b86796aab747734d176e60dd2aa3a28590d36c1e1baf961f2f1d44806506e` matches 3.46. Public version manifest and APK hash verified.
