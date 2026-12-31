# Synthetic fixture and a direct model of the emitted update registers.
def choose(times, lines, pos):
    past=-1; past_ms=-1; future=-1; future_ms=2**31-1
    for i,(ms,line) in enumerate(zip(times,lines)):
        if ms<0: continue
        if ms<=pos:
            if ms>=past_ms: past=i; past_ms=ms
        elif ms<future_ms: future=i; future_ms=ms
    if past>=0:
        line=lines[past]
        return ('visible',line) if line and line.strip() else ('invisible',None)
    if future<0: return 'gone',None
    return 'invisible',None
cache={'A':([8000,1000,4000,7000],['چهار','یک','دو','سه']),
       'B':([0,2500],['آغاز','پایان']),
       'plain':([-1,-1],['متن ساده','خط دوم'])}
def tick(key,actual,pending=-1):
    if key not in cache:return 'gone',None
    return choose(*cache[key],max(0,pending if pending>=0 else actual))
cases=[
(('A',0),('invisible',None)),(('A',999),('invisible',None)),(('A',1000),('visible','یک')),
(('A',3999),('visible','یک')), (('A',4000),('visible','دو')),
(('A',1500,8100),('visible','چهار')), (('A',1800,8100),('visible','چهار')),
(('A',8100),('visible','چهار')), (('A',8500,1200),('visible','یک')),
(('A',8400,1200),('visible','یک')), (('A',1200),('visible','یک')),
(('A',4000),('visible','دو')), (('A',4000),('visible','دو')), # pause
(('A',4100),('visible','دو')), (('A',7100),('visible','سه')), # resume
(('B',0),('visible','آغاز')), (('missing',8100),('gone',None)),
((None,0),('gone',None)), (('plain',0),('gone',None)),
(('plain',50000),('gone',None))]
for args,want in cases: assert tick(*args)==want,(args,tick(*args),want)
assert choose([0,3000],['','   '],5000)==('invisible',None)
for pos, expected in [(0,('visible','یک')),(1999,('visible','یک')),(2000,('invisible',None)),(2999,('invisible',None)),(3000,('visible','دو')),(7000,('invisible',None))]:
    assert choose([0,2000,3000,7000],['یک','', 'دو',None],pos)==expected
assert choose([-1,4000],['بدون زمان','زمان‌دار'],0)==('invisible',None)
assert choose([-1,4000],['بدون زمان','زمان‌دار'],4000)==('visible','زمان‌دار')
print(f'PASS {len(cases)+9} synthetic policy cases: timing boundaries, stale actual while pending forward/back, pause/resume, track switches, missing/blank, untimed hidden, explicit silence gaps')
