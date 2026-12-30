#!/usr/bin/env python3
"""Deterministic model assertions for exact current-tag fallback policy.
The APK is separately round-tripped to verify implemented smali anchors.
This is not an Android renderer/device test and performs no network/media I/O.
"""
def decide(tag, current_key, event, small_keys, cache, missing, in_flight, drawable, destroyed=False):
    if destroyed or not tag or tag != current_key or event not in (tag,*small_keys):
        return drawable
    for key in (tag,*small_keys):
        if key in cache:
            return "real:"+cache[key]
    if tag not in missing or any(key in in_flight for key in small_keys) or drawable is not None:
        return drawable
    return "default"

def run():
    high='A|hash@1080';small=['A|hash@168','A|hash@144']
    def apply(event=high,cache=None,missing=(),flight=(),drawable=None,tag=high,current=high,destroyed=False):
        return decide(tag,current,event,small,cache or {},set(missing),set(flight),drawable,destroyed)
    tests=[
      (apply(),None,'unknown cover stays neutral while resolving'),
      (apply(cache={high:'high'}),'real:high','cached high image always wins'),
      (apply(cache={small[1]:'low'}),'real:low','cached real low image prevents default'),
      (apply(missing=[high],flight=[small[1]]),None,'high failure waits pending low'),
      (apply(event=small[1],missing=[high,small[1]]),'default','both relevant failures settle default'),
      (apply(event=small[1],missing=[small[1]]),None,'low failure waits unresolved high'),
      (apply(event=small[1],cache={small[1]:'low'},missing=[high]),'real:low','real low completion after high failure'),
      (apply(event=high,cache={high:'high'},missing=[small[1]]),'real:high','real high after low failure'),
      (apply(event='B|hash@1080',missing=[high]),None,'late other-track failure ignored'),
      (apply(current='B|hash@1080',missing=[high]),None,'old tag/current mismatch ignored'),
      (apply(event='A|newhash@1080',missing=[high]),None,'different artwork identity ignored'),
      (apply(missing=[high],drawable='real:shown'),'real:shown','no overwrite displayed real on miss'),
      (apply(cache={high:'high'},drawable='default'),'real:high','real success replaces confirmed default'),
      (apply(missing=[high],destroyed=True),None,'destroyed activity ignored'),
      (apply(missing=[high]),'default','known miss first render resolved immediately'),
    ]
    for got,want,label in tests:assert got==want,(label,got,want)
    print(f'PASS: {len(tests)} fallback/cache/stale callback model assertions')
if __name__=='__main__':run()
