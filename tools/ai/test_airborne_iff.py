"""AR-2 airborne radar IFF review (player report: IFF on the airborne radar is buggy).

Source contracts only — the fixed paths need Minecraft/VS types and there is no game here; each check names the
bug it pins. Behaviour of IffRegistry itself is covered by test_iff_registry.py.
  1. SetIffCodePacket looked the airborne radar up with a raw getBlockEntity(pkt.pos). The panel key of a VS-ship
     radar is often a world position (see AirborneRadarBlockEntity.PICTURE_KEYS), so nothing was found and the code
     silently went nowhere. It must resolve like the other airborne packets.
  2. The panel showed / re-filled the IFF box from the client block copy every frame; shipyard radars get no block
     update (broadcastBlock skips >100k coords), so after SET the box snapped back to the old code. The code now
     rides the radar picture (AirborneScanWire.ownIff, protocol 368).
  3. ownIff preferred the block's cached code over the ship code: another device changing the ship code left the
     airborne radar judging friend/foe on the old code for up to 80 ticks, while the kernel snapshot already used
     the new ship code.
  4. No server-side friend guard on radar locks (applyLock / forceLockId / tracking loop).
Run: python tools/ai/test_airborne_iff.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print('FAIL', msg)


def body(text, sig):
    i = text.index(sig)
    return text[i:text.index('\n    }\n', i)]


pkt = (J / 'network/SetIffCodePacket.java').read_text(encoding='utf-8')
be = (J / 'block/entity/AirborneRadarBlockEntity.java').read_text(encoding='utf-8')
wire = (J / 'network/AirborneScanWire.java').read_text(encoding='utf-8')
scr = (J / 'client/screen/AirborneRadarScreen.java').read_text(encoding='utf-8')
net = (J / 'network/RadarAddonNetwork.java').read_text(encoding='utf-8')

check('ExistingBlockEntities.radarAction(sender, pkt.pos)' in pkt and 'AirborneRadarBlockEntity.heldFor(sender.getUUID())' in pkt
      and 'radarActionNear(sender, pkt.pos, radar)' in pkt, '1 airborne IFF packet resolves the radar like the other airborne packets')
check('ScanContext.ownShipId(yard, radar.getBlockPos())' in pkt and 'radar.setIffCode(pkt.code, sid, sender)' in pkt,
      '1 ship id from the radar block itself, player passed for the same-ship notice')
check('IFF 未写入' in pkt, '1 a miss is reported, not silent')
check('instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity air) {\n                air.setIffCode(pkt.code, shipId);' not in pkt,
      '1 old raw-lookup airborne branch removed')
check('buf.writeShort(Math.max(0, Math.min(9999, s.ownIff)));' in wire and 'int ownIff = buf.readUnsignedShort();' in wire,
      '2 own IFF code on the picture tail (write/read symmetric)')
cur = body(scr, 'private int currentIffCode() {')
check('feed.scan.ownIff' in cur and cur.index('feed.scan.ownIff') < cur.index('getBlockEntity'),
      '2 panel prefers the picture over the stale client block copy')
import re
_pv = re.search(r'PROTOCOL_VERSION = "(\d+)"', net)
check(_pv is not None and int(_pv.group(1)) >= 368, '2 main protocol bumped for the wire change (>= 368; VW-1 went to 369)')
own = body(be, 'private int ownIff(ServerLevel sl, long myShipId) {')
check('if (myShipId != 0L) return IffRegistry.get(sl, myShipId);' in own and own.index('IffRegistry.get') < own.index('return iffCode'),
      '3 ship code is authoritative on a ship')
lock = body(be, 'private void applyLock(long shipId, ServerLevel level, Player actor, boolean radarGate) {')
check('if (isIffFriend(level, own, shipId)) {' in lock and lock.index('isIffFriend') < lock.index('lockedShipIds.add'),
      '4 radar lock refuses a friend')
check('if (isIffFriend(sl, own, shipId)) return;' in body(be, 'public void forceLockId(long shipId) {'), '4 AI force-lock refuses a friend')
check('if (ctx.isOwn(shipId) || isIffFriend(level, ctx.ownShipId, shipId)) {' in body(be, 'private void updateTracking('),
      '4 a lock that turned friendly drops')
check('isIffFriend(home, own, shipId)' in body(be, 'public int lockEo('), 'EO head-aim lock already refuses friends')

print(f"{'PASS' if FAIL == 0 else 'FAIL'} airborne_iff {PASS} passed, {FAIL} failed (source contracts)")
sys.exit(1 if FAIL else 0)
