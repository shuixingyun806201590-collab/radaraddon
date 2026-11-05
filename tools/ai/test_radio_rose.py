"""RW-1 walkie commo rose (radaraddon:firesupportcallermortar; user 11-05: "卡卡的 ... 参考战争附言 / 丝瓜的 T 键：长按右键开菜单选标点
或者快捷标点，之后能修改就行").

javac compiles the REAL client/RadioRoseModel and radionet/RadioMarkSnap (stub FriendlyByteBuf) and checks: tap vs hold, cursor gain and
clamp, sectors with the centre dead zone (release there = cancel), "my marks" newest first on this net only, which mark is replaced
when at the per-player cap, row text.  Source contracts on client/RadioWheelOverlay and client/eo/EoMouseInput: the wheel takes the
mouse first in the capture chain (view never turns), a tap places a quick enemy mark, release executes only mark / edit / ack slices
(paid support, wingman, send, delete, clear need a left click), the root ring, placement through markAt with the oldest own mark
replaced, edits through patch / unmark, no server-pick OP_MARK left.  Mutants must fail.

RW-2 (user 11-05: on-screen target markers like Squad / Post Scriptum, a "ta" when marking): the REAL client/RadioMarkHudModel
(own net within 3 km, distance text, crosshair focus, one "ta" per new own mark only) and a contract on client/RadioMarkHud.

Not a Forge/gradle compile, no game.  Usage: python tools/ai/test_radio_rose.py [--quick]
"""
from pathlib import Path
import shutil, subprocess, sys, tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
P = 'com/yourname/radaraddon/'
sys.path.insert(0, str(HERE))
from test_radio_r1 import S as RS  # noqa: E402

PROBE = r'''
package com.yourname.radaraddon.client;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import java.util.*;
public class RoseProbe {
 static int n; static final List<String> FAIL = new ArrayList<>();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static final UUID ME = UUID.nameUUIDFromBytes("me".getBytes()), YOU = UUID.nameUUIDFromBytes("you".getBytes());
 static RadioMarkSnap m(UUID o, int iff, int code, long t, double x, double z) { var s = new RadioMarkSnap(); s.owner = o; s.iff = iff; s.code = code; s.createdTick = t; s.x = x; s.z = z; return s; }
 public static void main(String[] a) {
  for (int u = 0; u < RadioRoseModel.TAP_TICKS; u++) ck(RadioRoseModel.isTap(u), "a " + u + "-tick press is a tap (quick mark)");
  ck(!RadioRoseModel.isTap(RadioRoseModel.TAP_TICKS) && !RadioRoseModel.isTap(40), "a hold opens the rose instead");
  ck(RadioRoseModel.TAP_TICKS <= 5, "the rose opens within a quarter second");
  double[] c = RadioRoseModel.cursor(0, 0, 10, -5, 1000);
  ck(Math.abs(c[0] - 10 * RadioRoseModel.CURSOR_PER_DEG) < 1e-9 && Math.abs(c[1] + 5 * RadioRoseModel.CURSOR_PER_DEG) < 1e-9, "cursor follows the mouse turn: right / up");
  c = RadioRoseModel.cursor(0, 0, 1000, 0, 120);
  ck(Math.abs(Math.hypot(c[0], c[1]) - 120) < 1e-9 && c[0] > 0, "cursor held on the cap circle");
  c = RadioRoseModel.cursor(100, 0, -1000, 0, 120);
  ck(c[0] < 0 && Math.abs(Math.hypot(c[0], c[1]) - 120) < 1e-9, "pulling back crosses straight to the other side, clamped");
  ck(RadioRoseModel.sector(3, 4, 9, 10) == -1 && RadioRoseModel.sector(0, 0, 9, 10) == -1, "inside the centre dead zone: no slice (release = cancel)");
  ck(RadioRoseModel.sector(0, -50, 8, 10) == 0 && RadioRoseModel.sector(50, 0, 8, 10) == 2 && RadioRoseModel.sector(0, 50, 8, 10) == 4
     && RadioRoseModel.sector(-50, 0, 8, 10) == 6, "slice 0 at the top, clockwise");
  ck(RadioRoseModel.sector(1, -50, 8, 10) == 0 && RadioRoseModel.sector(-1, -50, 8, 10) == 7, "either side of the top seam");
  ck(RadioRoseModel.sector(50, 0, 0, 10) == -1, "no slices: nothing");
  List<RadioMarkSnap> ms = List.of(m(ME, 1234, 11, 100, 0, 0), m(ME, 1234, 12, 300, 0, 0), m(YOU, 1234, 13, 50, 0, 0), m(ME, 4321, 14, 10, 0, 0), m(ME, 1234, 15, 200, 300, 400));
  List<Integer> codes = new ArrayList<>(); for (var s : RadioRoseModel.mine(ms, ME, 1234)) codes.add(s.code);
  ck(codes.equals(List.of(12, 15, 11)), "my marks on this net only, newest first: " + codes);
  ck(RadioRoseModel.mine(ms, ME, 0).isEmpty() && RadioRoseModel.mine(ms, null, 1234).isEmpty(), "no IFF / no player: none");
  ck(RadioRoseModel.replaceCode(ms, ME, 1234, 3) == 11, "at the cap of 3: replace my oldest (11), not someone else's or another net's");
  ck(RadioRoseModel.replaceCode(ms, ME, 1234, 4) == -1, "below the cap: nothing replaced");
  ck(RadioRoseModel.replaceCode(ms, YOU, 1234, 3) == -1, "another player with one mark: nothing replaced");
  ck(RadioRoseModel.label(ms.get(4), "敌", "步兵", 0, 0).equals("15 敌 步兵 · 500m"), "row text: " + RadioRoseModel.label(ms.get(4), "敌", "步兵", 0, 0));
  // ---------------- RW-2 on-screen marks and the "ta"
  var mk = m(ME, 1234, 7, 1000, 0, 0);
  ck(RadioMarkHudModel.visible(mk, 1234, 500) && !RadioMarkHudModel.visible(mk, 4321, 500) && !RadioMarkHudModel.visible(mk, 1234, 3500)
     && !RadioMarkHudModel.visible(mk, 0, 10) && !RadioMarkHudModel.visible(mk, 1234, Double.NaN), "drawn: own net, within 3 km");
  ck(RadioMarkHudModel.distanceText(20.44).equals("20.4m") && RadioMarkHudModel.distanceText(320.4).equals("320m")
     && RadioMarkHudModel.distanceText(1234).equals("1.2km"), "distance text 20.4m / 320m / 1.2km");
  ck(RadioMarkHudModel.focused(100, 100, 110, 92) && !RadioMarkHudModel.focused(100, 100, 130, 100), "near the crosshair: focused");
  mk.ownerName = "张三";
  ck(RadioMarkHudModel.focusText(mk, "敌", "步兵").equals("07 敌 步兵 · 张三"), "focus text: " + RadioMarkHudModel.focusText(mk, "敌", "步兵"));
  Set<Long> cued = new HashSet<>();
  ck(RadioMarkHudModel.cue(mk, ME, 1010, cued), "my fresh mark: ta");
  ck(!RadioMarkHudModel.cue(mk, ME, 1011, cued), "same mark again: silent (once)");
  ck(!RadioMarkHudModel.cue(m(YOU, 1234, 8, 1005, 0, 0), ME, 1010, cued), "someone else's mark: silent");
  ck(!RadioMarkHudModel.cue(m(ME, 1234, 9, 100, 0, 0), ME, 1010, cued), "an old mark seen on join / reopen: silent");
  ck(RadioMarkHudModel.cue(m(ME, 1234, 7, 2000, 0, 0), ME, 2001, cued), "code 07 reused later by a new mark: ta again");
  if (!FAIL.isEmpty()) { System.out.println("FAIL " + FAIL.size() + "/" + n); for (String f : FAIL) System.out.println("  - " + f); System.exit(1); }
  System.out.println("PASS radio_rose " + n + " assertions");
 }
}
'''


def jdk():
    if shutil.which('javac') and shutil.which('java'):
        return shutil.which('javac'), shutil.which('java')
    win = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
    return str(win / 'javac.exe'), str(win / 'java.exe')


def sources(overrides=None):
    files = {k: RS[k] for k in ('net/minecraft/network/FriendlyByteBuf.java', 'org/jetbrains/annotations/Nullable.java',
                                'net/minecraft/core/BlockPos.java', 'net/minecraft/world/phys/Vec3.java')}
    for rel in ('client/RadioRoseModel.java', 'client/RadioMarkHudModel.java', 'radionet/RadioMarkSnap.java'):
        files[P + rel] = (SRC / rel).read_text(encoding='utf-8')
    for k, v in (overrides or {}).items():
        files[P + k] = v
    files[P + 'client/RoseProbe.java'] = PROBE
    return files


def run(files):
    javac, java = jdk()
    with tempfile.TemporaryDirectory(prefix='rose-') as d:
        paths = []
        for name, src in files.items():
            p = Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding='utf-8')
            paths.append(str(p))
        c = subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', d, *paths], capture_output=True, text=True)
        if c.returncode:
            return 2, c.stderr
        r = subprocess.run([java, '-ea', '-cp', d, 'com.yourname.radaraddon.client.RoseProbe'], capture_output=True, text=True)
        return r.returncode, r.stdout + '\n'.join(l for l in r.stderr.splitlines() if not l.startswith('Picked up'))


def mutate(rel, old, new):
    s = (SRC / rel).read_text(encoding='utf-8')
    assert old in s, (rel, old)
    return {rel: s.replace(old, new)}


def expect_fail(label, overrides, needle):
    code, out = run(sources(overrides))
    assert code == 1 and needle in out, (label, code, out[-2000:])
    print('EXPECTED FAILURE [' + label + ']: ' + needle)


def contracts():
    w = (SRC / 'client/RadioWheelOverlay.java').read_text(encoding='utf-8')
    eo = (SRC / 'client/eo/EoMouseInput.java').read_text(encoding='utf-8')
    i_rose = eo.index('RadioWheelOverlay.captureMouse(yaw * 0.15, pitch * 0.15)) return true;')
    assert i_rose < eo.index('ConsoleStickCapture.captureMouse'), 'the open rose takes the mouse first'
    must = [
        'private static final int HOLD_TICKS = RadioRoseModel.TAP_TICKS;',
        'private static final int ENTER_MS = RadioRoseModel.ENTER_MS;',
        'double[] c = RadioRoseModel.cursor(stickX, stickY, dYawDeg, dPitchDeg, cap);',
        'return RadioRoseModel.sector(stickX, stickY, labels.size(), wheelInner(w, h));',
        'if (hover >= 0 && hover < kinds.size() && releaseExecutes(kinds.get(hover))) activate(mc);',
        '} else if (!consumeHold && RadioRoseModel.isTap(USE_MAX - event.getDuration())) {',
        'placeAt(mc, RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.FN_UNKNOWN);',
        'int old = RadioRoseModel.replaceCode(RadioNetClient.marks, player.getUUID(), RadioNetClient.iff(), RadioNetSavedData.MAX_MARKS_PER_PLAYER);',
        'if (old > 0) RadarAddonNetwork.sendToServer(RadioNetActionPacket.unmark(radio, old));',
        'RadarAddonNetwork.sendToServer(RadioNetActionPacket.markAt(radio, at.x, at.y, at.z, RadioMarkSnap.packMeta(aff, fn, RadioMarkSnap.SRC_WALKIE)));',
        'RadioMarkSnap.packMeta(natoByteAt(hover), m.function, m.source)));',
        'RadioMarkSnap.packMeta(m.affiliation, RadioNatoPick.fn, m.source)));',
        'RadarAddonNetwork.sendToServer(RadioNetActionPacket.unmark(radio, editCode));',
        'RadioMarkSnap.packMeta(m.affiliation, m.function, RadioMarkSnap.SRC_WALKIE)));',
        '|| k == KIND_QUICK || k == KIND_MINE_PICK || k == KIND_EDIT_AFF) n++;',
        'else if (layer == 5) resumeLayer = patching ? LAYER_EDIT : 4;',
        'aimHold = aimFar(mc);',
    ]
    for s in must:
        assert s in w, 'wheel: ' + s
    assert 'RadioNetActionPacket.mark(' not in w, 'no server-pick OP_MARK (160-block reach) from the wheel any more'
    rel = w[w.index('private static boolean releaseExecutes(int kind) {'):]
    rel = rel[:rel.index('}')]
    for k in ('KIND_QUICK', 'KIND_NATO_FN', 'KIND_NATO_NOW', 'KIND_ACK', 'KIND_EDIT_AFF', 'KIND_EDIT_MOVE'):
        assert k in rel, 'release executes ' + k
    for k in ('KIND_MILU', 'KIND_WING', 'KIND_SEND', 'KIND_EDIT_DEL', 'KIND_CLEAR', 'KIND_CALL', 'KIND_MINE', 'KIND_STATION'):
        assert k not in rel, 'release must not execute ' + k + ' (paid / destructive / submenu)'
    root = w[w.index('        if (layer == 0) {'):w.index('        } else if (layer == LAYER_MINE) {')]
    order = ['"标敌（快速）", KIND_QUICK, RadioMarkSnap.FN_UNKNOWN', '"敌步兵", KIND_QUICK, RadioMarkSnap.FN_INF', '"敌装甲", KIND_QUICK, RadioMarkSnap.FN_ARMOR',
             '"敌防空", KIND_QUICK, RadioMarkSnap.FN_AD', '"敌空中", KIND_QUICK, RadioMarkSnap.FN_AIR', '"更多兵牌…", KIND_MARK', '"我的标记…", KIND_MINE',
             '"呼叫支援…", KIND_CALL', '"回复已收到", KIND_ACK']
    idx = [root.index(s) for s in order]
    assert idx == sorted(idx) and 'KIND_CLOSE' not in root, 'root ring order; no close slice (release in the centre cancels)'
    edit = w[w.index('        } else if (layer == LAYER_EDIT) {'):w.index('        } else if (layer == 1) {')]
    for s in ('改为敌军', '改为友军', '改为中立', '改为未知', '"改类型…", KIND_EDIT_TYPE', '"移到准星处", KIND_EDIT_MOVE', '"删除", KIND_EDIT_DEL'):
        assert s in edit, 'edit layer: ' + s
    hud = (SRC / 'client/RadioMarkHud.java').read_text(encoding='utf-8')
    for s in ('if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) return;', 'mc.screen != null) return;',
              'List<RadioMarkSnap> marks = RadioNetClient.liveMarks();', 'if (!RadioMarkHudModel.visible(m, iff, d)) continue;',
              'int[] p = HudWorldProjector.projectOnScreen(mc, at, sw, sh);', 'if (p == null) continue;',
              'RadioNatoSymbology.drawSymbol(g, font, p[0], p[1], m.affiliation, m.function, "", null, r);',
              'RadioMarkHudModel.distanceText(d)', 'ta |= RadioMarkHudModel.cue(m, me, now, CUED);',
              'SimpleSoundInstance.forUI(SoundEvents.STONE_BUTTON_CLICK_ON,', 'CUED.clear();'):
        assert s in hud, 'mark HUD: ' + s
    assert 'sendToServer' not in hud, 'the mark HUD only reads, never sends'
    print('CONTRACT OK: on-screen marks (own net, on screen only, symbol + distance, focus text) and one ta per new own mark')
    print('CONTRACT OK: rose takes the mouse, tap = quick mark, release executes only mark/edit/ack, root ring, markAt + replace oldest, edits via patch/unmark')


if __name__ == '__main__':
    code, out = run(sources())
    print(out.strip())
    assert code == 0, out
    contracts()
    if '--quick' in sys.argv:
        sys.exit(0)
    expect_fail('tap boundary', mutate('client/RadioRoseModel.java', 'return usedTicks >= 0 && usedTicks < TAP_TICKS;', 'return usedTicks >= 0 && usedTicks <= TAP_TICKS;'), 'a hold opens the rose')
    expect_fail('no dead zone', mutate('client/RadioRoseModel.java', 'if (n <= 0 || x * x + y * y < dead * dead) return -1;', 'if (n <= 0) return -1;'), 'release = cancel')
    expect_fail('cursor unclamped', mutate('client/RadioRoseModel.java', 'if (cap > 0 && d > cap) {', 'if (false) {'), 'cap circle')
    expect_fail('replace newest', mutate('client/RadioRoseModel.java', 'return own.get(own.size() - 1).code;', 'return own.get(0).code;'), 'replace my oldest')
    expect_fail('others count as mine', mutate('client/RadioRoseModel.java', 'm.iff == iff && me.equals(m.owner) && m.code > 0', 'm.iff == iff && m.code > 0'), 'this net only')
    expect_fail('ta for everyone', mutate('client/RadioMarkHudModel.java', 'if (m == null || me == null || !me.equals(m.owner) || cued == null) return false;',
                                           'if (m == null || me == null || cued == null) return false;'), "someone else's mark: silent")
    expect_fail('ta every tick', mutate('client/RadioMarkHudModel.java', 'if (!cued.add(key(m))) return false;', 'cued.add(key(m));'), 'silent (once)')
    expect_fail('ta for old marks', mutate('client/RadioMarkHudModel.java', 'return Math.abs(now - m.createdTick) <= CUE_WINDOW;', 'return true;'), 'seen on join')
    print('ALL radio_rose checks done')
