"""Check compiled flak mixin linkage against the installed CBC class files.
Not a complete Mixin transformer or game launch test. No Minecraft stubs.
Usage: python test_flak_mixin_linkage.py radar.jar cbc.jar
"""
import struct,sys,zipfile,re
from pathlib import Path

class Reader:
 def __init__(self,b): self.b=b;self.i=0
 def take(self,n): v=self.b[self.i:self.i+n];self.i+=n;return v
 def u1(self): return self.take(1)[0]
 def u2(self): return struct.unpack('>H',self.take(2))[0]
 def u4(self): return struct.unpack('>I',self.take(4))[0]

def parse(b):
 r=Reader(b);assert r.u4()==0xCAFEBABE;r.take(4);cp=[None]*r.u2();i=1
 while i<len(cp):
  tag=r.u1()
  if tag==1:cp[i]=r.take(r.u2()).decode('utf-8',errors='replace')
  elif tag in (7,8,16,19,20):cp[i]=(tag,r.u2())
  elif tag in (9,10,11,12,17,18):cp[i]=(tag,r.u2(),r.u2())
  elif tag in (3,4):r.take(4)
  elif tag in (5,6):r.take(8);i+=1
  elif tag==15:r.take(3)
  else:raise AssertionError(tag)
  i+=1
 def cls(n):return cp[cp[n][1]] if n else None
 r.u2();name=cls(r.u2());parent=cls(r.u2());r.take(2*r.u2())
 def members():
  result=[]
  for _ in range(r.u2()):
   flags,n,d=r.u2(),r.u2(),r.u2();attrs={}
   for _ in range(r.u2()):
    key=cp[r.u2()];attrs[key]=r.take(r.u4())
   result.append((cp[n],cp[d],flags,attrs))
  return result
 fields=members();methods=members()
 return {'name':name,'super':parent,'fields':fields,'methods':methods,'cp':cp}

def shadows(node,attrs):
 cp=node['cp'];types=[]
 def value(r):
  tag=chr(r.u1())
  if tag=='e':r.take(4)
  elif tag=='@':annotation(r)
  elif tag=='[':
   for _ in range(r.u2()):value(r)
  else:r.take(2)
 def annotation(r):
  types.append(cp[r.u2()])
  for _ in range(r.u2()):r.u2();value(r)
 for key in ('RuntimeVisibleAnnotations','RuntimeInvisibleAnnotations'):
  if key in attrs:
   r=Reader(attrs[key])
   for _ in range(r.u2()):annotation(r)
 return 'Lorg/spongepowered/asm/mixin/Shadow;' in types

mname='com/yourname/radaraddon/mixin/cbc/MixinFlakImpactVisual'
tname='rbasamoyai/createbigcannons/munitions/autocannon/flak/FlakExplosion'
pname='rbasamoyai/createbigcannons/remix/CustomExplosion$Impl'
root=Path(__file__).resolve().parents[2]
version=re.search(r"(?m)^version = '([^']+)'",(root/'build.gradle').read_text(encoding='utf-8')).group(1)
mod_path=sys.argv[1] if len(sys.argv)>1 else root/'build/libs'/('early-warning-'+version+'.jar')
cbc_path=sys.argv[2] if len(sys.argv)>2 else root/'libs/createbigcannons-5.8.3edited.jar'
with zipfile.ZipFile(mod_path) as mod,zipfile.ZipFile(cbc_path) as cbc:
 mixin=parse(mod.read(mname+'.class'));target=parse(cbc.read(tname+'.class'));base=parse(cbc.read(pname+'.class'))
 assert target['super']==pname
 assert not any(f[0]=='level' for f in target['fields'])
 assert any(f[0]=='level' and f[1]=='Lnet/minecraft/world/level/Level;' and f[2]&4 for f in base['fields'])
 declared={(f[0],f[1]) for f in target['fields']}
 for n,d,_,a in mixin['fields']:
  if shadows(mixin,a) and (n,d) not in declared:
   raise AssertionError('target shadow lookup fails: '+target['name']+'.'+n+' is absent (field is on its superclass)')
 assert mixin['super']==target['super'], 'mixin must use actual target superclass'
 for name,desc,flags,_ in mixin['methods']:
  if name=='<init>':assert any(n=='<init>' and d==desc for n,d,_,_ in base['methods'])
 spawn=[m for m in target['methods'] if m[0]=='spawnParticles' and m[1]=='()V'];assert len(spawn)==1 and not spawn[0][2]&8
 cp=mixin['cp'];reads=[]
 for ref in cp:
  if isinstance(ref,tuple) and ref[0]==9:
   owner=cp[cp[ref[1]][1]];nt=cp[ref[2]];name=cp[nt[1]];desc=cp[nt[2]]
   if name=='level':
    reads.append(owner)
    assert owner in (mname,pname)
    assert any(n==name and d==desc and f&4 for n,d,f,_ in base['fields'])
 assert reads,'compiled bridge must read inherited level'
 print('PASS real CBC target/superclass, constructor, injection method and inherited field linkage; no leaf shadow')
