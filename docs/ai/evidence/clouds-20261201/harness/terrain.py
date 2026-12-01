from pathlib import Path
from functools import lru_cache
import hashlib, json, gzip, shutil, struct,zlib
here=Path(__file__).resolve().parent
source=here.parent/'transition-flight/runs/20261129-225604-candidate-7b031/game/saves/Transition742011'
reference=here/'reference'
def sha(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
@lru_cache(maxsize=80)
def region_data(x,z):
    p=reference/'region'/f'r.{x}.{z}.mca'
    return p.read_bytes() if p.exists() else b''
def is_full(x,z):
    raw=region_data(x//32,z//32)
    off=4*((x%32)+32*(z%32))
    if len(raw)<8192:return False
    pos=int.from_bytes(raw[off:off+3],'big')*4096
    if not pos:return False
    ln=int.from_bytes(raw[pos:pos+4],'big')
    if raw[pos+4]!=2:raise ValueError('unexpected region compression')
    chunk=zlib.decompress(raw[pos+5:pos+4+ln])
    return b'\x08\x00\x06Status\x00\x0eminecraft:full' in chunk
def make():
    reference.mkdir(exist_ok=True)
    files={}
    for d in ('region','entities','poi'):
        for x in (-1,0):
            for z in (-7,-8,-9,-12,-13,-14):
                rel=Path(d)/f'r.{x}.{z}.mca'
                file=source/rel
                if not file.exists() or not file.stat().st_size: continue
                dest=reference/rel;dest.parent.mkdir(exist_ok=True)
                if not dest.exists():shutil.copy2(file,dest)
                assert sha(dest)==sha(file)
                files[rel.as_posix()]=sha(dest)
    cells=[(x,z) for x in range(-2,2) for z in range(-445,-190) if is_full(x,z)]
    forced=[(-1,z) for z in list(range(-254,-216,4))+list(range(-417,-379,4))]
    assert all(is_full(x,z) for x,z in forced)
    import nbtlib
    from nbtlib.tag import Compound,Int,LongArray
    keys=[((x&0xffffffff)|((z&0xffffffff)<<32))-(1<<64) for x,z in forced]
    datafile=reference/'forced.dat'
    if not datafile.exists():
        nbtlib.File({'data':Compound({'Forced':LongArray(keys)}),'DataVersion':Int(3465)}).save(datafile,gzipped=True)
    m={'files':files,'full':cells,'forced':forced,'forcedSha':sha(datafile)}
    (reference/'manifest.json').write_text(json.dumps(m,sort_keys=True),encoding='utf8')
    print('full cells',len(cells),'test forced centers',len(forced),'terrain files',len(files))
def stage(world,regime):
    if regime=='cold':return 'new seed '+sha(world/'level.dat')
    if regime not in ('disk','resident'):raise ValueError(regime)
    m=json.loads((reference/'manifest.json').read_text())
    for rel,digest in m['files'].items():
        p=world/rel;p.parent.mkdir(exist_ok=True);shutil.copy2(reference/rel,p)
        assert sha(p)==digest
    if regime=='resident':
        p=world/'data/chunks.dat';p.parent.mkdir(exist_ok=True);shutil.copy2(reference/'forced.dat',p)
        assert sha(p)==m['forcedSha']
    return sha(reference/'manifest.json')+'/'+regime
if __name__=='__main__':make()
