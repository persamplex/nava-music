#!/usr/bin/env python3
"""Exercise the emitted VipCoins DEX instruction flow with fake JSONObject/SystemClock.
No device, no real account, no audio/payment. Also verify exact changed classes and UI/ledger call paths."""
import re,sys,zipfile
from pathlib import Path
decoded=Path(sys.argv[1]); baseline=Path(sys.argv[2])
pkg=Path('smali/ir/nava/music')
c=decoded/pkg/'VipCoins.smali'
def extract(name,s):
 m=re.search(r'^\.method [^\n]+ '+re.escape(name)+r'[^\n]*\n(.*?)^\.end method$',s,re.M|re.S)
 assert m,name
 return m.group(1)
src=c.read_text()
fields={'deadline':0,'lastServerTime':0}
def run(name,data=None,now=0):
 body=extract(name,src)
 lines=[l.strip() for l in body.splitlines() if l.strip() and not l.strip().startswith(('.', '#'))]
 labels={l:i for i,l in enumerate(lines) if l.startswith(':')}
 r={'p0':data};i=0;result=None
 while i<len(lines):
  l=lines[i];i+=1
  if l.startswith(':'):continue
  opcode,_,args=l.partition(' ')
  tokens=[x.strip() for x in args.split(',')]
  if opcode in ('const-class','monitor-enter','monitor-exit'):continue
  if opcode.startswith('const-string'):
   r[tokens[0]]=tokens[1][1:-1];continue
  if opcode.startswith(('const/','const-wide/')):
   r[tokens[0]]=int(tokens[1],0);continue
  if opcode.startswith('move-result'):
   r[args]=result;continue
  if opcode.startswith('invoke-'):
   registers,_,target=args[1:].partition('}')
   vals=[r[x.strip()] for x in registers.split(',') if x.strip()]
   if '->has(' in target:result=vals[1] in vals[0]
   elif '->optLong(' in target:
    try:result=int(vals[0].get(vals[1],0))
    except (ValueError,TypeError):result=0
   elif '->optBoolean(' in target:result=vals[0].get(vals[1],False)==True
   elif '->elapsedRealtime()' in target:result=now
   else:raise AssertionError(l)
   continue
  if opcode=='cmp-long':
   x,y=r[tokens[1]],r[tokens[2]];r[tokens[0]]=(x>y)-(x<y);continue
  if opcode in ('sget-wide','sput-wide'):
   field=re.search(r'->(\w+):J',args).group(1)
   if opcode=='sget-wide':r[tokens[0]]=fields[field]
   else:fields[field]=r[tokens[0]]
   continue
  if opcode in ('sub-long/2addr','add-long/2addr'):
   x,y=r[tokens[0]],r[tokens[1]]
   z=x-y if opcode.startswith('sub') else x+y
   r[tokens[0]]=(z+2**63)%(2**64)-2**63;continue
  if opcode.startswith('if-'):
   val=r[tokens[0]]
   branch={'if-eqz':not val,'if-nez':bool(val),'if-ltz':isinstance(val,(int,bool)) and val<0,'if-lez':isinstance(val,(int,bool)) and val<=0}[opcode]
   if branch:i=labels[tokens[-1]]
   continue
  if opcode.startswith('goto'):i=labels[args];continue
  if opcode=='return-void':return
  if opcode=='return':return r[args]
  raise AssertionError(l)
 raise AssertionError('no return')
def update(server,flag,expiry=None,key='premiumExpiresAt',now=0):
 d={'serverTime':server,'unlimitedCoins':flag}
 if expiry is not None:d[key]=expiry
 run('accept(',d,now)
def active(now):return bool(run('active(',now=now))
def reset():fields.update(deadline=0,lastServerTime=0)
assert not active(0)
run('accept(',{'premium':True,'expiresAt':9999,'serverTime':100});assert not active(0)
update(100,True,1100,now=100);assert active(1099) and not active(1100)
update(90,False,0,now=101);assert active(101)  # older snapshot cannot revoke
update(101,False,0,now=102);assert not active(102)
update(101,True,2000,now=103);assert not active(103) # equal timestamp inactive wins
update(102,True,1000,key='expiresAt',now=104);assert active(104)
update(103,True,103,now=105);assert not active(105) # equal-to-expiry denied
update(104,True,None,now=106);assert not active(106) # missing expiry
update(0,True,999999,now=107);assert not active(107)
reset();update(1,True,2**63-1,now=1000);assert not active(1000) # overflow denied
reset();update(100,True,1100,now=1000);run('accept(',None,1001);assert active(1001);assert not active(2000)
# Compare disassembly and exact expected changed/new classes.
basefiles={str(f.relative_to(baseline)):f for f in baseline.rglob('*.smali')}
newfiles={str(f.relative_to(decoded)):f for f in decoded.rglob('*.smali')}
changed={k for k,v in basefiles.items() if k in newfiles and newfiles[k].read_bytes()!=v.read_bytes()}
assert changed=={str(pkg/f) for f in ('MainActivity.smali','Points.smali','Subscription.smali','MainActivity$tick$1.smali')},changed
assert newfiles.keys()-basefiles.keys()=={str(pkg/'VipCoins.smali')}
assert not basefiles.keys()-newfiles.keys()
m=(decoded/pkg/'MainActivity.smali').read_text()
p=(decoded/pkg/'Points.smali').read_text()
s=(decoded/pkg/'Subscription.smali').read_text()
t=(decoded/pkg/'MainActivity$tick$1.smali').read_text()
# Same reserve/commit/release logic, unchanged finite balance storage and getters.
for name in ('transfer(', 'transfer$lambda$2(', 'reserveTransfer(', 'commitTransfer(', 'releaseTransfer(', 'cached('):
 assert extract(name,p)==extract(name,(baseline/pkg/'Points.smali').read_text()),name
assert 'VipCoins;->accept' in extract('parse(',p)
assert 'VipCoins;->accept' in extract('parse(',s)
assert 'VipCoins;->active' in extract('showDownload(',m)
assert 'SongSearch;->show' in extract('showDownload(',m)
assert '\\u221e' in extract('refreshPoints(',m)
assert extract('refreshPoints(',m).count('vipCoinLabel')==2
assert '\\u221e' in extract('buildSubscriptionPage(',m)
assert 'refreshPoints' in extract('refreshSubscription(',m)
assert 'refreshVipBadgeIfChanged' in extract('run(',t)
assert 'Points;->fetch' in extract('onResume(',m)
print('PASS: emitted instruction VM tests (12 entitlement sequences, expiry, revoke, stale snapshots, malformed, overflow, offline) + exact disassembly/unchanged ledger checks')
