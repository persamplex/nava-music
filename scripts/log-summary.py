#!/usr/bin/env python3
"""Summarize Nava client logs. Run on serveriran:
  python3 log-summary.py [hours]   (default 24)
Reads /opt/nava-update/logs/events-*.jsonl"""
import json, sys, time
from collections import Counter
from pathlib import Path

hours = float(sys.argv[1]) if len(sys.argv) > 1 else 24
since = (time.time() - hours * 3600) * 1000
records = []
for path in sorted(Path("/opt/nava-update/logs").glob("events-*.jsonl")):
    for line in path.read_text(encoding="utf-8", errors="ignore").splitlines():
        try:
            r = json.loads(line)
        except Exception:
            continue
        if r.get("receivedAt", 0) >= since:
            records.append(r)

print(f"events: {len(records)}  installs: {len({r.get('installId') for r in records})}  "
      f"versions: {dict(Counter(r.get('appVersion') for r in records))}")
types = Counter(r["event"].get("type") for r in records)
print("types:", dict(types.most_common()))

def latest(kind):
    items = [r["event"] for r in records if r["event"].get("type") == kind]
    return items[-1] if items else None

for kind in ("library_scan", "taste_snapshot"):
    e = latest(kind)
    if e:
        print(f"\nlatest {kind}:", json.dumps(e, ensure_ascii=False))

explore = [r["event"] for r in records if r["event"].get("type") == "explore_result"]
if explore:
    fa = [e.get("persianPct", 0) for e in explore]
    artists = Counter()
    for e in explore:
        for a in e.get("artists", []):
            artists[a.get("name")] += a.get("pct", 0)
    print(f"\nexplore: {len(explore)} pages, avg persianPct {sum(fa)/len(fa):.1f}, "
          f"empty {sum(1 for e in explore if not e.get('count'))}")
    print("explore artist share (summed pct):", artists.most_common(10))

signals = Counter()
for r in records:
    e = r["event"]
    if e.get("type") in ("like", "unlike", "dismiss"):
        signals[e["type"]] += 1
    elif e.get("type") == "signal":
        signals[e.get("signal")] += 1
print("\nsignals:", dict(signals))

preview = [r["event"] for r in records if r["event"].get("type") == "preview_result"]
if preview:
    ok = sum(1 for e in preview if e.get("ok"))
    print(f"preview: {ok}/{len(preview)} ok")

errors = [r["event"] for r in records if r["event"].get("type") in ("error", "crash")]
if errors:
    print(f"\nerrors/crashes: {len(errors)}")
    for e in errors[-10:]:
        print(" ", json.dumps(e, ensure_ascii=False))

# download diagnostics (aggregate only)
dl = [r["event"] for r in records if str(r["event"].get("type", "")).startswith("download_")]
if dl:
    search = [e for e in dl if e.get("type") == "download_search" and e.get("stage") == "result"]
    select = [e for e in dl if e.get("type") == "download_select"]
    start = [e for e in dl if e.get("type") == "download_start"]
    result = [e for e in dl if e.get("type") == "download_result"]
    print(f"\ndownload: searches {len(search)}, outcomes {dict(Counter(e.get('outcome') for e in search))}")
    if search:
        print(f"  avg options {sum(e.get('options',0) for e in search)/len(search):.1f}, "
              f"avg attempts {sum(e.get('attempts',0) for e in search)/len(search):.1f}, "
              f"avg search ms {sum(e.get('durationMs',0) for e in search)/len(search):.0f}")
    print(f"  selected index {dict(Counter(e.get('index') for e in select))}, "
          f"start ok {sum(1 for e in start if e.get('ok'))}/{len(start)} "
          f"methods {dict(Counter(e.get('method') for e in start))}")
    print(f"  result ok {sum(1 for e in result if e.get('ok'))}/{len(result)}, "
          f"sizes {dict(Counter(e.get('sizeBucket') for e in result))}, "
          f"errors {dict(Counter(e.get('errorCategory') for e in dl if e.get('errorCategory')))}")

# local scan diagnostics
scans = [r["event"] for r in records if r["event"].get("type") == "local_scan"]
if scans:
    last = scans[-1]
    print(f"\nlocal_scan: {len(scans)} scans, last totalMs {last.get('totalMs')} count {last.get('count')} "
          f"stages {last.get('stages')} slowest {last.get('slowestStage')}")
    print(f"  cache hit/miss {last.get('cacheHit')}/{last.get('cacheMiss')}, "
          f"meta title/artist/albumArtist/genre % {last.get('metaTitlePct')}/{last.get('metaArtistPct')}/"
          f"{last.get('metaAlbumArtistPct')}/{last.get('metaGenrePct')}")
    print(f"  unknown artist/genre {last.get('unknownArtist')}/{last.get('unknownGenre')}, "
          f"cover present % {last.get('coverPresentPct')}, parse failures {last.get('parseFailures')}")
    print(f"  unknown patterns {last.get('unknownPatterns')}")
    if len(scans) > 1:
        print(f"  totalMs trend {[e.get('totalMs') for e in scans[-5:]]}")
covers = [r["event"] for r in records if r["event"].get("type") == "cover_load"]
if covers:
    print(f"cover_load: last {covers[-1]}")
