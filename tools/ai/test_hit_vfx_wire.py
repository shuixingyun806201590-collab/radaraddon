"""VFX-HIT-1 review 8.1-3 / VFX-HIT-2 4a: hitsfx wire round trip with the REAL HitSfxBatchPacket on a real FriendlyByteBuf.

Needs Minecraft 1.20.1 (official names) + Forge + Netty on a classpath: --cp=<file with a ':'-joined classpath> (the TK-017
container kit writes one: game/mcdev/cp.txt) or env RADAR_MC_CP. Without one it prints SKIPPED and exits 2 (not a pass).
Covers: an event off a ship and one on a ship (the 3 extra shipyard doubles), face / exit, a bad world point dropped without
misreading the next event, a truncated buffer (decode throws, as for any short packet), more than 24 events (refused).
  --src=DIR : another checkout's src/main/java (regression demo)
"""
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

CHECKS = r'''
import com.yourname.radaraddon.sfx.hit.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;

public class HitWireChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static boolean near(double a, double b, double e){ return Math.abs(a - b) <= e; }

  static FriendlyByteBuf encode(List<HitSfxEvent> l) {
    FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
    HitSfxBatchPacket.encode(new HitSfxBatchPacket(l), b);
    return b;
  }

  public static void main(String[] a) {
    HitSfxEvent world = new HitSfxEvent(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.LARGE, HitSfxEvent.ORIGIN_GENERIC, 3,
        40.0, -59.0, 0.5, 7.69f, 0L, 0, 0, 0, 0.99f, -0.1f, 0.05f, -1f, 0f, 0f, 4, 2.5f);
    HitSfxEvent ship = new HitSfxEvent(HitSfxKind.RICOCHET, HitSfxMaterial.STEEL, HitSfxCaliber.MEDIUM, HitSfxEvent.ORIGIN_TURRET, 1,
        1203.25, 71.5, -880.75, 6.1f, 123456789012L, 28000123.5, 64.25, 12000456.75, -0.6f, -0.2f, 0.77f, 0f, 1f, 0f, 1, -1f);
    FriendlyByteBuf b = encode(Arrays.asList(world, ship));
    int bytes = b.readableBytes();
    HitSfxBatchPacket p = HitSfxBatchPacket.decode(b);
    ok(b.readableBytes() == 0, "every byte read (" + bytes + " written)");
    ok(p.events.size() == 2, "two events back");
    HitSfxEvent w = p.events.get(0), s = p.events.get(1);
    ok(w.kind == world.kind && w.material == world.material && w.caliber == world.caliber && w.origin == 0 && w.count() == 3, "world: enums / origin / count");
    ok(w.x == 40.0 && w.y == -59.0 && w.z == 0.5 && w.speed == 7.69f, "world: point / speed exact");
    ok(w.shipId == 0L && w.lx == 0 && w.ly == 0 && w.lz == 0, "world: no ship anchor");
    ok(near(w.dx, 0.99, 1.0 / 127) && near(w.dy, -0.1, 1.0 / 127) && near(w.dz, 0.05, 1.0 / 127) && near(w.nx, -1, 1.0 / 127), "world: direction / normal quantised");
    ok(w.face == 4 && near(w.exit, 2.5, 1.0 / 32), "world: face / exit");
    ok(s.kind == HitSfxKind.RICOCHET && s.caliber == HitSfxCaliber.MEDIUM && s.origin == HitSfxEvent.ORIGIN_TURRET, "ship: enums / origin");
    ok(s.shipId == 123456789012L && s.lx == 28000123.5 && s.ly == 64.25 && s.lz == 12000456.75, "ship: anchor id and shipyard point exact");
    ok(s.x == 1203.25 && s.y == 71.5 && s.z == -880.75, "ship: world fallback exact");
    ok(near(s.ny, 1, 1.0 / 127) && s.face == 1 && s.exit == -1f, "ship: normal / face / no exit");
    // the ship branch costs exactly 3 doubles more than the world one
    int one = encode(Collections.singletonList(world)).readableBytes(), two = encode(Collections.singletonList(ship)).readableBytes();
    ok(two - one == 24 + (varlongSize(123456789012L) - 1), "ship branch adds the shipyard doubles (" + one + " vs " + two + ")");
    // a bad world point is dropped after its fields are read: the next event still decodes
    HitSfxEvent bad = new HitSfxEvent(HitSfxKind.NONPEN, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL, 0, 1, 5.0e7, 64, 0, 3f);
    HitSfxBatchPacket q = HitSfxBatchPacket.decode(encode(Arrays.asList(bad, ship)));
    ok(q.events.size() == 1 && q.events.get(0).shipId == ship.shipId && q.events.get(0).face == 1, "insane event dropped, next one intact");
    // truncated packet: decode throws (Forge drops the connection, as for protocol 1), it does not return garbage
    FriendlyByteBuf full = encode(Arrays.asList(world, ship));
    FriendlyByteBuf cut = new FriendlyByteBuf(Unpooled.wrappedBuffer(Arrays.copyOf(full.array(), full.readableBytes() - 3)));
    boolean threw = false;
    try { HitSfxBatchPacket.decode(cut); } catch (RuntimeException ex) { threw = true; }
    ok(threw, "truncated packet throws");
    // more than 24 events refused
    FriendlyByteBuf many = new FriendlyByteBuf(Unpooled.buffer());
    many.writeVarInt(25);
    threw = false;
    try { HitSfxBatchPacket.decode(many); } catch (IllegalArgumentException ex) { threw = true; }
    ok(threw, "25 events refused");
    // the constructor keeps at most 24
    List<HitSfxEvent> lots = new ArrayList<>();
    for (int i = 0; i < 30; i++) lots.add(world);
    ok(HitSfxBatchPacket.decode(encode(lots)).events.size() == 24, "batch capped at 24 on encode");
    System.out.println("WIRE pass=" + pass + " fail=" + fail);
    System.exit(fail == 0 ? 0 : 1);
  }

  static int varlongSize(long v) { int n = 1; while ((v & ~0x7FL) != 0) { v >>>= 7; n++; } return n; }
}
'''


def classpath(args):
    f = next((x.split("=", 1)[1] for x in args if x.startswith("--cp=")), None)
    if f:
        return open(f).read().strip()
    return os.environ.get("RADAR_MC_CP", "").strip()


def main():
    args = sys.argv[1:]
    cp = classpath(args)
    if not cp:
        print("SKIPPED: no Minecraft classpath (--cp=<file> or RADAR_MC_CP); this is not a pass")
        sys.exit(2)
    src = next((x.split("=", 1)[1] for x in args if x.startswith("--src=")), os.path.join(ROOT, "src", "main", "java"))
    tmp = tempfile.mkdtemp(prefix="hitwire_")
    try:
        with open(os.path.join(tmp, "HitWireChecks.java"), "w") as f:
            f.write(CHECKS)
        env = dict(os.environ, JAVA_TOOL_OPTIONS="")
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-sourcepath", src, "-d", tmp,
                            os.path.join(tmp, "HitWireChecks.java")], capture_output=True, text=True, env=env)
        if r.returncode != 0:
            print("compile failed\n" + r.stderr[-3000:])
            sys.exit(1)
        r = subprocess.run(["java", "-cp", tmp + ":" + cp, "HitWireChecks"], capture_output=True, text=True, env=env, timeout=120)
        print((r.stdout + r.stderr).strip())
        sys.exit(r.returncode)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    main()
