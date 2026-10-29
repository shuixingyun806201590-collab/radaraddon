"""PL-008 D5: console seats + close-up view (TK-007 §5, §9 test_console_seat).

Compiles the REAL `ConsoleSeatRules` / `ConsoleSeatPacket` / `ConsolePanelKind` next to the console_fixtures boundary
stubs and checks: Seats table (<= 4, no duplicates, relative offsets), seat -> panel candidates and facing rule,
TK-004 shipyard -> world conversion before the sit distance check (a fake VS ship: rotate + translate from 2.87e7),
seat-local view clamp (yaw +-45, pitch -30..+35, no 360 jump, no drift while the ship turns), FOV zoom, occupancy,
packet 6 codec (34 B, bad values rejected). Plus source contracts on the Minecraft glue (labelled as such).
  --old     : run against origin/feat/pl008-int (no D5) -> EXPECTED-FAIL
  --mutate  : every mutation must be KILLED
Stub harness only: "harness passes", never "game verified".
"""
import re
import sys

import console_fixtures as fx

BASE_REV = "origin/feat/pl008-int"
REAL = ["console/ConsolePanelKind.java", "console/ConsoleSeatRules.java", "console/ConsoleSeatPacket.java"]

HARNESS = r'''
import com.yourname.radaraddon.console.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import java.util.function.UnaryOperator;

public class SeatChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c){pass++;} else {fail++; System.out.println("FAIL " + m);} }
  static boolean near(double a, double b){ return Math.abs(a-b) < 1e-3; }

  // fake VS ship: shipyard block (28_700_000, 64, 28_700_000) sits at world (100, 70, -40), ship yawed 90 deg
  static final double YX = 28_700_000, YY = 64, YZ = 28_700_000, WX = 100, WY = 70, WZ = -40;
  static double shipYawDeg = 90;
  static double[] toWorld(double[] p){
    double a = Math.toRadians(shipYawDeg), dx = p[0]-YX, dy = p[1]-YY, dz = p[2]-YZ;
    return new double[]{WX + dx*Math.cos(a) - dz*Math.sin(a), WY + dy, WZ + dx*Math.sin(a) + dz*Math.cos(a)};
  }

  public static void main(String[] a){
    // ---- Seats table
    ListTag t = new ListTag();
    ok(ConsoleSeatRules.MAX_SEATS == 4, "4 seats per console");
    for (int i = 0; i < 4; i++) ok(ConsoleSeatRules.add(t, i, 0, -2) == ConsoleSeatRules.OK, "seat " + i + " registered");
    ok(ConsoleSeatRules.add(t, 9, 0, -2) == ConsoleSeatRules.FULL && t.size() == 4, "5th seat rejected (FULL)");
    ok(ConsoleSeatRules.add(t, 1, 0, -2) == ConsoleSeatRules.DUP && t.size() == 4, "same seat twice = DUP, not a new entry");
    ok(ConsoleSeatRules.indexOf(t, 2, 0, -2) == 2, "indexOf");
    ok(ConsoleSeatRules.remove(t, 2, 0, -2) && t.size() == 3 && ConsoleSeatRules.indexOf(t, 2, 0, -2) < 0, "remove");
    ok(!ConsoleSeatRules.remove(t, 2, 0, -2), "remove missing = false");
    ok(ConsoleSeatRules.add(t, 9, 0, -2) == ConsoleSeatRules.OK, "freed slot reusable");
    BlockPos core = new BlockPos(10, 64, 10);
    ok(ConsoleSeatRules.seatAt(core, t.getCompound(0)).equals(new BlockPos(10, 64, 8)), "entries are offsets relative to the core");
    BlockPos moved = new BlockPos(28_700_000 + 3, 64, 28_700_000);
    ok(ConsoleSeatRules.seatAt(moved, t.getCompound(0)).equals(new BlockPos(28_700_000 + 3, 64, 28_699_998)),
       "relative offsets survive VS assembly (core moved into the shipyard)");

    // ---- panel candidates + facing (seat FACING = look direction; north = (0,-1))
    int[][] c = ConsoleSeatRules.panelCandidates(0, -1);
    ok(c.length == 4 && c[0][0]==0 && c[0][1]==0 && c[0][2]==-1 && c[1][1]==1 && c[2][2]==-2 && c[3][1]==1 && c[3][2]==-2,
       "candidates: 1 ahead, 1 ahead +1, 2 ahead, 2 ahead +1 (in order)");
    ok(ConsoleSeatRules.faces(ConsolePanelKind.WALL, 0, 0, 1, 0, -1, 0), "wall facing the seat accepted");
    ok(!ConsoleSeatRules.faces(ConsolePanelKind.WALL, 0, 0, -1, 0, -1, 0), "wall facing away rejected");
    ok(!ConsoleSeatRules.faces(ConsolePanelKind.WALL, 1, 0, 0, 0, -1, 0), "wall sideways rejected");
    ok(ConsoleSeatRules.faces(ConsolePanelKind.SLANT, 0, 0, 1, 0, -1, 1), "slant facing the seat, one up, accepted");
    ok(ConsoleSeatRules.faces(ConsolePanelKind.DESK, 0, 1, 0, 0, -1, 0), "desk at seat height accepted");
    ok(!ConsoleSeatRules.faces(ConsolePanelKind.DESK, 0, 1, 0, 0, -1, 1), "desk one block up (face at eye level) rejected");

    // ---- TK-004: convert shipyard points before measuring
    UnaryOperator<double[]> ship = SeatChecks::toWorld;
    BlockPos yardSeat = new BlockPos(28_700_002, 64, 28_700_000);
    double[] seatW = ConsoleSeatRules.seatCenterWorld(yardSeat, ship);
    ok(seatW != null && ConsoleSeatRules.inWorld(seatW), "shipyard seat converted into world space");
    double[] eyeOnDeck = {seatW[0] + 1.5, seatW[1] + 1.1, seatW[2] - 1.0};
    ok(ConsoleSeatRules.sitCode(true, false, eyeOnDeck, seatW, ConsoleSeatRules.SIT_RANGE) == ConsoleSeatRules.SIT_OK,
       "player standing on the ship deck next to the seat may sit");
    ok(ConsoleSeatRules.seatCenterWorld(yardSeat, null) == null, "unconverted shipyard seat is not a world point");
    double[] rawYard = {yardSeat.getX() + 0.5, 64.5, yardSeat.getZ() + 0.5};
    ok(ConsoleSeatRules.sitCode(true, false, eyeOnDeck, rawYard, 6) == ConsoleSeatRules.SIT_BAD_COORD,
       "shipyard seat point refused (no distance against 2.87e7 coordinates)");
    double[] eyeRawYard = {rawYard[0] + 1, rawYard[1] + 1, rawYard[2]};
    ok(ConsoleSeatRules.sitCode(true, false, eyeRawYard, rawYard, 6) == ConsoleSeatRules.SIT_BAD_COORD,
       "both points still in the shipyard (close to each other) refused, not accepted");
    ok(ConsoleSeatRules.sitCode(true, false, eyeRawYard, seatW, 6) == ConsoleSeatRules.SIT_BAD_COORD,
       "unconverted seated/shipyard eye refused");
    ok(ConsoleSeatRules.seatCenterWorld(yardSeat, p -> null) == null, "failed conversion -> null (no guessing)");
    ok(ConsoleSeatRules.seatCenterWorld(yardSeat, p -> p) == null, "identity 'conversion' of a shipyard point still refused");
    double[] far = {seatW[0] + 7, seatW[1], seatW[2]};
    ok(ConsoleSeatRules.sitCode(true, false, far, seatW, 6) == ConsoleSeatRules.SIT_RANGE_FAR, "7 blocks away refused");
    ok(ConsoleSeatRules.sitCode(false, false, eyeOnDeck, seatW, 6) == ConsoleSeatRules.SIT_DEAD, "dead player refused");
    ok(ConsoleSeatRules.sitCode(true, true, eyeOnDeck, seatW, 6) == ConsoleSeatRules.SIT_DEAD, "spectator refused");
    BlockPos landSeat = new BlockPos(5, 64, 5);
    double[] land = ConsoleSeatRules.seatCenterWorld(landSeat, null);
    ok(land != null && near(land[0], 5.5) && near(land[1], 64.5) && near(land[2], 5.5), "world seat: identity, centre on the cushion");
    shipYawDeg = 0;
    double[] s0 = ConsoleSeatRules.seatCenterWorld(yardSeat, ship);
    shipYawDeg = 90;
    ok(s0 != null && !near(s0[0], seatW[0]), "conversion follows the ship transform (rotation matters)");

    // ---- view (seat-local)
    ok(ConsoleSeatRules.baseYaw(0) == 0f && ConsoleSeatRules.baseYaw(1) == 90f && ConsoleSeatRules.baseYaw(2) == 180f
       && ConsoleSeatRules.baseYaw(3) == 270f, "base yaw = Direction.toYRot (S/W/N/E)");
    float down = ConsoleSeatRules.pitchTo(new double[]{0.5, 65.37, 0.5}, new double[]{0.5, 64.5, -0.5});
    ok(down > 30f && down < 50f, "panel below the eyes -> looks down (positive pitch) " + down);
    float up = ConsoleSeatRules.pitchTo(new double[]{0.5, 65.37, 0.5}, new double[]{0.5, 66.0, -0.5});
    ok(up < 0f, "panel above the eyes -> looks up");
    ok(ConsoleSeatRules.clampYaw(180f, 250f, 45f) == 225f, "yaw clamped to +45");
    ok(ConsoleSeatRules.clampYaw(180f, 100f, 45f) == 135f, "yaw clamped to -45");
    ok(ConsoleSeatRules.clampYaw(180f, 200f, 45f) == 200f, "inside the limit untouched");
    ok(ConsoleSeatRules.clampYaw(180f, -170f, 45f) == -170f, "-170 == 190: inside, no 360 jump");
    ok(ConsoleSeatRules.clampYaw(180f, 180f + 720f + 60f, 45f) == 180f + 720f + 45f, "keeps the player's turn count");
    ok(ConsoleSeatRules.clampYaw(0f, -60f, 45f) == -45f, "wraps around 0");
    ok(ConsoleSeatRules.clampPitch(20f, 70f, -30f, 35f) == 55f, "pitch down limit base+35");
    ok(ConsoleSeatRules.clampPitch(20f, -40f, -30f, 35f) == -10f, "pitch up limit base-30");
    ok(ConsoleSeatRules.clampPitch(80f, 90f, -30f, 35f) == 90f, "pitch never past 90");
    // ship turning: a passenger's look is ship-local; as long as the mouse does not move, the clamp output stays put
    float local = 200f, prev = Float.NaN; boolean stable = true;
    for (int f = 0; f < 600; f++) {
      shipYawDeg = f * 0.7;                 // ship turns 420 deg in 600 frames
      float out = ConsoleSeatRules.clampYaw(180f, local, 45f);
      if (f > 0 && out != prev) stable = false;
      prev = out;
    }
    ok(stable && prev == 200f, "no drift / jitter while the ship turns (clamp in seat frame)");
    boolean noSnap = true;
    for (int f = 0; f < 200; f++) { float in = 180f + (float) Math.sin(f * 0.3) * 40f; if (ConsoleSeatRules.clampYaw(180f, in, 45f) != in) noSnap = false; }
    ok(noSnap, "mouse moves inside the limit never snap");
    ok(near(ConsoleSeatRules.fov(70f, true), 43.75f) && ConsoleSeatRules.fov(70f, false) == 70f, "Z: FOV / 1.6, off = unchanged");

    // ---- occupancy
    ok(ConsoleSeatRules.counts(true, false, false, true), "alive seated player counts");
    ok(!ConsoleSeatRules.counts(false, false, false, true), "dead does not count");
    ok(!ConsoleSeatRules.counts(true, true, false, true), "spectator does not count");
    ok(!ConsoleSeatRules.counts(true, false, true, true), "removed/disconnected does not count");
    ok(!ConsoleSeatRules.counts(true, false, false, false), "riding something else does not count");

    // ---- packet 6
    ConsoleSeatPacket p = ConsoleSeatPacket.enter(core, new BlockPos(10, 64, 8), 2, 32.5f);
    FriendlyByteBuf b = new FriendlyByteBuf(); ConsoleSeatPacket.encode(p, b);
    byte[] bytes = b.bytes();
    ok(bytes.length == 34, "packet 6 = 34 bytes (" + bytes.length + ")");
    ConsoleSeatPacket q = ConsoleSeatPacket.decode(new FriendlyByteBuf(bytes));
    ok(q.core.equals(core) && q.seat.equals(new BlockPos(10, 64, 8)) && q.enter && q.facing == 2 && q.basePitch == 32.5f
       && q.yawLim == 45f && q.pitchUp == -30f && q.pitchDown == 35f, "packet 6 round trip");
    ConsoleSeatPacket x = ConsoleSeatPacket.decode(roundTrip(ConsoleSeatPacket.exit(core, new BlockPos(10, 64, 8))));
    ok(!x.enter && x.seat.equals(new BlockPos(10, 64, 8)), "exit packet round trip");
    ok(rejects(new ConsoleSeatPacket(core, core, true, 7, 0f, 45f, -30f, 35f)), "facing 7 rejected");
    ok(rejects(new ConsoleSeatPacket(core, core, true, 1, Float.NaN, 45f, -30f, 35f)), "NaN pitch rejected");
    ok(rejects(new ConsoleSeatPacket(core, core, true, 1, 0f, 180f, -30f, 35f)), "yaw limit > 90 rejected");
    ok(rejects(new ConsoleSeatPacket(core, core, true, 1, 0f, 45f, 10f, 35f)), "pitchUp must be <= 0");

    System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + " passed, " + fail + " failed");
    if (fail != 0) System.exit(1);
  }
  static FriendlyByteBuf roundTrip(ConsoleSeatPacket p){ FriendlyByteBuf b = new FriendlyByteBuf(); ConsoleSeatPacket.encode(p, b); return new FriendlyByteBuf(b.bytes()); }
  static boolean rejects(ConsoleSeatPacket p){ try { ConsoleSeatPacket.decode(roundTrip(p)); return false; } catch (RuntimeException e) { return true; } }
}
'''

MUTATIONS = {
    "5 seats": ("console/ConsoleSeatRules.java", "MAX_SEATS = 4;", "MAX_SEATS = 5;"),
    "no dedupe": ("console/ConsoleSeatRules.java", "if (indexOf(seats, dx, dy, dz) >= 0) return DUP;", ""),
    "seat point not converted (TK-004)": ("console/ConsoleSeatRules.java",
                                          "double[] w = toWorld == null ? local : toWorld.apply(local);", "double[] w = local;"),
    "shipyard coords not refused": ("console/ConsoleSeatRules.java",
                                    "if (!inWorld(eyeWorld) || !inWorld(seatWorld)) return SIT_BAD_COORD;", ""),
    "yaw limit ignored": ("console/ConsoleSeatRules.java", "float c = Math.max(-lim, Math.min(lim, d));", "float c = d;"),
    "yaw not wrapped": ("console/ConsoleSeatRules.java", "float d = wrap(yaw - base);", "float d = yaw - base;"),
    "pitch limit ignored": ("console/ConsoleSeatRules.java", "return Math.max(lo, Math.min(hi, pitch));", "return pitch;"),
    "pitch sign": ("console/ConsoleSeatRules.java", "float p = (float) -Math.toDegrees(", "float p = (float) Math.toDegrees("),
    "desk height": ("console/ConsoleSeatRules.java", "return ny == 1 && dy == 0;", "return ny == 1;"),
    "panel normal sign": ("console/ConsoleSeatRules.java", "nx == -sx && nz == -sz", "nx == sx && nz == sz"),
    "spectator counts": ("console/ConsoleSeatRules.java", "return alive && !spectator && !removed && ridingThisSeat;",
                         "return alive && !removed && ridingThisSeat;"),
    "zoom off": ("console/ConsoleSeatRules.java", "return zoom ? fov / ZOOM : fov;", "return fov;"),
    "packet facing unchecked": ("console/ConsoleSeatPacket.java",
                                'if (facing < 0 || facing > 3) throw new IllegalArgumentException("console seat facing " + facing);', ""),
}


def tree(rev=None, mutations=None):
    t = fx.base_tree()
    for k in [k for k in t.files if k.endswith(("ConsoleActServer.java", "ConsolePanelBlockEntity.java"))]:
        del t.files[k]  # base_tree glue stubs reference D2a classes this harness does not compile
    mutations = mutations or {}
    for rel in REAL:
        t.real(rel, rev, mutations.get(rel))
    t.add("com.yourname.radaraddon.client.console.ConsoleSeatView",
          "public final class ConsoleSeatView { public static void apply(com.yourname.radaraddon.console.ConsoleSeatPacket p){} }")
    t.files["SeatChecks.java"] = HARNESS
    return t


def contracts():
    """Source contracts on the Minecraft glue the harness cannot run (not a substitute for the harness above)."""
    src = lambda rel: fx.source(rel) or ""
    seats, view = src("console/ConsoleSeats.java"), src("client/console/ConsoleSeatView.java")
    ev, ent = src("console/ConsoleSeatEvents.java"), src("console/ConsoleSeatContent.java")
    sit = seats.split("public static int sit(")[1].split("\n    }\n")[0]
    assert "ConsoleActServer.playerEyeWorld(player)" in sit, "sit: eye via TK-004 chain"
    assert "ConsoleActServer.blockPointWorld(sl, seat" in sit and "seatCenterWorld" in sit, "sit: seat point via pointToWorld"
    assert sit.index("sitCode(") < sit.index("startRiding"), "distance check before mounting"
    assert "ConsoleAccess.mayOperate(player, core)" in sit, "ConsoleAccess hook asked before sitting"
    assert "getEyePosition" not in seats and "position()" not in seats, "no raw player coordinates in ConsoleSeats"
    assert not re.search(r"VsPhysics|pointToWorld|shipAt", view), "view lock must stay seat-local (no world conversion)"
    assert "PlayerLoggedOutEvent" in ev and "stopRiding" in ev, "logout dismounts before PlayerList.save"
    assert ".noSave()" in ent, "seat entity never saved (chunks or player RootVehicle)"
    core = src("console/ConsoleCoreBlockEntity.java")
    assert "ConsoleSeats.isSeatedAt(player, core.worldPosition)" in core, "antenna page: seated player may operate"
    assert "ConsoleSeats.validate(sl, this)" in core, "core drops seats whose chair is gone"
    net = src("console/ConsoleNetwork.java")
    assert 'PROTOCOL = "3"' in net and "registerMessage(ID_SEAT, ConsoleSeatPacket.class" in net, "packet 6 registered, protocol 3 (D3b bump)"
    print("PASS contracts: sit converts eye+seat before measuring, view lock seat-local, logout/noSave, antenna hook, packet 6")


def main():
    if "--old" in sys.argv:
        ok, out = fx.compile_run(tree(rev=BASE_REV), "SeatChecks") if fx.source(REAL[1], BASE_REV) else (False, "ConsoleSeatRules absent")
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + f" D5 seats on {BASE_REV}: " + out.strip().splitlines()[-1][:160])
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = fx.compile_run(tree(mutations={rel: (old, new)}), "SeatChecks")
            killed += 0 if ok else 1
            tail = [x for x in out.strip().splitlines() if x.strip() and "Picked up" not in x][-1:]
            print(f"  mutation {label}: {'SURVIVED' if ok else 'KILLED'} {' '.join(tail)[:150]}")
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    contracts()
    ok, out = fx.compile_run(tree(), "SeatChecks")
    print("\n".join(x for x in out.splitlines() if "Picked up" not in x)[-3000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
