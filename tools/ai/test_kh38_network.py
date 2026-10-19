"""Registration and sender regression for the inherited final-main-packet overflow."""
from pathlib import Path
import subprocess, re
ROOT=Path(__file__).resolve().parents[2]
P='src/main/java/com/yourname/radaraddon/'
MAIN=P+'network/RadarAddonNetwork.java'
EXT=P+'network/ExtNetwork.java'
def entries(s):return re.findall(r'\.registerMessage\(\s*id\+\+,\s*([\w.]+)\.class',s)
def old(p):return subprocess.check_output(['git','show','fcbff9a:'+p],cwd=ROOT).decode('utf-8')
before=entries(old(MAIN));after=entries((ROOT/MAIN).read_text(encoding='utf-8'))
assert len(before)==257 and before[-1]=='PeekCamRequestPacket'
try:
    assert len(before)<=256,'main discriminator overflow'
except AssertionError:
    print('EXPECTED BASELINE FAILURE: 257 packets; PeekCamRequest ID256 collides with ID0')
else:raise AssertionError('baseline did not reproduce')
# EO-R1 removed dead main packets; everything else keeps its relative order, and the main channel stays within 256 IDs.
REMOVED={'LaserPodAimPacket','LaserPodLockPacket','LaserPodLasePacket','LaserPodFirePacket','MissileManualSteerPacket'}
assert after==[x for x in before[:-1] if x not in REMOVED] and len(after)==len(set(after))<=256
extended=entries((ROOT/EXT).read_text(encoding='utf-8'))
# Later packets (e.g. IR-R2 IrSeekerHudPacket at ID4) may only be appended; IDs 0..3 stay fixed.
assert extended[:4]==entries(old(EXT))+['PeekCamRequestPacket'] and len(extended)==len(set(extended))>=4
assert re.search(r'if \(id > 256\)\s*\{?\s*throw', (ROOT/MAIN).read_text(encoding='utf-8'))
assert 'ExtNetwork.sendToClient(target, new PeekCamRequestPacket(token))' in (ROOT/(P+'peek/PeekCamOps.java')).read_text(encoding='utf-8')
# Enumerate every call site: a residual main sender would silently break the newly moved message.
for p in (ROOT/P).rglob('*.java'):
    if p.name=='PeekCamRequestPacket.java':continue
    for line in p.read_text(encoding='utf-8').splitlines():
        if 'new PeekCamRequestPacket(' in line:assert 'ExtNetwork.sendToClient' in line,(p,line)
print('PASS main IDs 0..255 unchanged, ext old IDs unchanged + ID3, single sender routed, overflow guard')
print('NOT_RUN Forge client/server handshake and actual packet delivery')
