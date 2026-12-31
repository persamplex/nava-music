"""Run actual disassembled branch/register paths with mock Android objects, no device/audio."""
from pathlib import Path
import re,zipfile
root=Path('verify/smali/ir/nava/music')
def method(cls,name):
 return re.search(r'^\.method [^\n]*? '+re.escape(name)+r'\(.*?^\.end method', (root/(cls+'.smali')).read_text(),re.M|re.S).group()
def instr(cls,name):
 lines=[x.split('#',1)[0].strip() for x in method(cls,name).splitlines()]
 return [x for x in lines if x and not x.startswith('.')]
def run(cls,name,p=[],fields=None,static=None,calls=None):
 fields={} if fields is None else fields;static={} if static is None else static;calls={} if calls is None else calls
 r={f'p{i}':v for i,v in enumerate(p)}; code=instr(cls,name)
 labels={x:i for i,x in enumerate(code) if x.startswith(':')};i=0;ret=None;trace=[]
 while i<len(code):
  line=code[i];i+=1
  if line.startswith(':'):continue
  op,_,arg=line.partition(' ');t=[x.strip() for x in arg.split(',')]
  if op.startswith('const-string'):r[t[0]]=t[1][1:-1]
  elif op=='const-class':r[t[0]]=t[1]
  elif op.startswith('const'):r[t[0]]=int(t[1],0)
  elif op=='new-instance':r[t[0]]={}
  elif op.startswith(('iget','sget')):
   key=t[-1].split('->')[1].split(':')[0]
   r[t[0]]=fields[key] if op.startswith('iget') else static[key]
  elif op.startswith('move-result'):r[t[0]]=ret
  elif op in ('int-to-long','monitor-enter','monitor-exit'): 
   if op=='int-to-long':r[t[0]]=r[t[1]]
  elif op.startswith('if-'):
   a=r[t[0]]
   branch={'if-eqz':lambda:not a,'if-nez':lambda:bool(a),'if-gez':lambda:a>=0,'if-ne':lambda:a!=r[t[1]],'if-eq':lambda:a==r[t[1]]}[op]()
   if branch:i=labels[t[-1]]
  elif op.startswith('goto'):i=labels[arg]
  elif op.startswith('invoke-'):
   regs,target=arg.split('}, ');regs=regs[1:]
   if ' .. ' in regs:
    a,b=regs.split(' .. ');regs=[f'v{n}' for n in range(int(a[1:]),int(b[1:])+1)]
   else:regs=[x.strip() for x in regs.split(',') if x.strip()]
   # Wide register second words are not used by mock.
   vals=[r.get(x) for x in regs];n=target.split('->')[1].split('(')[0];trace.append((n,vals))
   if n in calls:ret=calls[n](*vals)
   elif n=='<init>':ret=None
   elif n=='equals':ret=vals[0]==vals[1]
   elif n=='getAction':ret=vals[0]['action']
   elif n=='setAction':vals[0]['action']=vals[1] or None
   elif n=='addFlags':vals[0]['flags']=vals[1]
   elif n=='setState':vals[0]['state']=(vals[1],vals[2],vals[4],vals[5])
   elif n=='setActions':vals[0]['actions']=vals[1]
   elif n=='build':ret=vals[0]
   elif n=='setPlaybackState':vals[0].append(vals[1])
   elif n in ('bringPlayerFront','open','clearInternal','syncAfterSeek','begin','publishPlaybackState'):pass
   elif n=='getActivity':ret=(vals[1],vals[2],vals[3])
   elif n=='hashCode':return trace,None # ordinary intent path still present
   else:raise AssertionError(line)
  elif op=='return-void':return trace,None
  elif op=='return-object':return trace,r[arg]
  else:raise AssertionError(line)
 raise AssertionError('no return')
N=0
def check(b):
 global N
 assert b;N+=1
for playing,expected,speed in [(True,3,0x3f800000),(False,2,0)]:
 for pos in (35000,0,170000):
  states=[]
  # object-wrapper for empty-list truthiness
  class Sessions(list):
   def __bool__(self):return True
  states=Sessions()
  run('PlayerService','publishPlaybackState',[object()],{'session':states},{'playing':playing,'Companion':object()},{'positionMs':lambda x:pos,'elapsedRealtime':lambda:123456})
  check(states==[{'state':(expected,pos,speed,123456),'actions':0x136}])
a,b=object(),object()
for owner,active,latest,expect in [(a,35000,35000,['clearInternal','syncAfterSeek']),(a,35000,12000,['begin']),(b,35000,35000,[]),(a,-1,-1,[])]:
 trace,_=run('NavaSeekGuard','onSeekComplete',[object(),a],{'owner':owner,'active':active,'latest':latest})
 check([k for k,v in trace]==expect)
for service,player,prepared,expected in [(object(),a,True,True),(object(),b,True,False),(object(),a,False,False),(None,a,True,False)]:
 trace,_=run('PlayerService','syncAfterSeek',[a],{'player':player,'prepared':prepared},{'instance':service})
 check(('publishPlaybackState' in [k for k,v in trace])==expected)
action='ir.nava.music.OPEN_CURRENT_PLAYER'
for current in [object(),None]:
 intent={'action':action}
 trace,_=run('MainActivity','handleAudioIntent',[object(),intent],static={'Companion':object()},calls={'getCurrent':lambda x:current})
 check(intent['action'] is None and ('open' in [k for k,v in trace])==(current is not None))
trace,pi=run('PlayerService','playerOpenIntent',[object()])
check(pi==(0x52,{'action':action,'flags':0x24000000},0xc000000))
for name in ('onCreate','onNewIntent'):check('->handleAudioIntent(' in method('MainActivity',name))
check('->setSessionActivity(' in method('PlayerService','onCreate'))
check('->playerOpenIntent(' in method('PlayerService','buildNotification') and '->setContentIntent(' in method('PlayerService','buildNotification'))
check('->publishPlaybackState(' in method('PlayerService','update'))
check('->syncAfterSeek(' in method('NavaSeekGuard','begin'))
check('->seekTo(I)V' in method('PlayerService$onCreate$3$1','onSeekTo'))
old={f.relative_to('orig/smali'):f.read_bytes() for f in Path('orig/smali').rglob('*.smali')}
new={f.relative_to('verify/smali'):f.read_bytes() for f in Path('verify/smali').rglob('*.smali')}
check(old.keys()==new.keys() and {str(k) for k in old if old[k]!=new[k]}=={'ir/nava/music/'+x+'.smali' for x in ('PlayerService','NavaSeekGuard','MainActivity')})
with zipfile.ZipFile('original.apk') as a,zipfile.ZipFile('aligned.apk') as b:
 check({k for k in a.namelist() if k in b.namelist() and a.read(k)!=b.read(k)}=={'classes.dex','AndroidManifest.xml'})
print(f'PASS {N} controlled emitted-instruction / integration / archive checks; physical Android SystemUI not tested.')
