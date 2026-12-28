package com.yourname.radaraddon.logistics.lift;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.farshell.FarContact;

import java.util.UUID;

/** Headless NBT regression using mapped classes. Does not initialize an MC world, Forge, or a network. */
public final class FreightStateCheck {
    private static int comparisons;

    private static void check(boolean passed, String label) {
        comparisons++;
        if (!passed) throw new AssertionError(label);
    }

    private static FreightTrack load(UUID owner, UUID leg, FreightKind kind, CompoundTag state, boolean reverse) {
        Vec3 base = new Vec3(0, 62, 0), depot = new Vec3(2300, 64, 150);
        return new FreightTrack(leg, owner, kind, state, reverse ? depot : base, reverse ? base : depot);
    }

    private static void advance(FreightTrack t, boolean returning, int tick) {
        double speed = switch (t.kind) { case PLANE -> 2.9; case TRUCK -> .45; case HELICOPTER -> 1.35; };
        boolean pause = t.kind == FreightKind.TRUCK && tick >= 100 && tick < 225;
        t.motion.step(t.kind, returning ? 0 : 2300, returning ? 62 : 64, returning ? 0 : 150,
                true, pause ? 0 : speed, 0, 0, 0);
        t.save();
    }

    private static void pose() {
        Vec3 center = new Vec3(11670.33, 83, -92501.96);
        // Truck nose east; plane and helicopter noses south. Include non-origin-centred local boxes.
        for (int nose : new int[]{0, -90}) {
            AABB local = nose == 0 ? new AABB(-4,-4,-16,5,4,16) : new AABB(-6,-3,-3,6,3,3);
            double hx = local.getXsize() * .5, hy = local.getYsize() * .5, hz = local.getZsize() * .5;
            for (int yaw = -180; yaw < 180; yaw += 9) {
                for (int bank = -30; bank <= 30; bank += 15) {
                    var q = FreightPose.rotation(nose, yaw, 11, bank);
                    Vec3 forward = FreightPose.transform(q, nose == 0 ? new Vec3(0,0,1) : new Vec3(1,0,0));
                    check(Math.abs(forward.y - Math.sin(Math.toRadians(11))) < .0001, "pitch");
                    check(Math.abs(forward.x + Math.sin(Math.toRadians(yaw)) * Math.cos(Math.toRadians(11))) < .0001, "yaw");
                    AABB cull = FreightPose.bounds(q, local, center).inflate(.0001);
                    for (double x : new double[]{-hx,hx})
                        for (double y : new double[]{-hy,hy})
                            for (double z : new double[]{-hz,hz})
                                check(cull.contains(center.add(FreightPose.transform(q, new Vec3(x,y,z)))), "rotated broad phase");
                    FarContact far = new FarContact(15, "transport", 0, center, q, Vec3.ZERO, (float)hx,(float)hy,(float)hz,0);
                    for (double offset : new double[]{.8, 1.2}) {
                        Vec3 shot = center.add(FreightPose.transform(q, new Vec3(hx * offset, 0, -hz * 2)));
                        Vec3 delta = FreightPose.transform(q, new Vec3(0,0,hz * 4));
                        boolean nearHit = FreightPose.intersects(q, local, center, shot, delta, 0);
                        boolean farHit = Double.isFinite(far.entry(shot, shot.add(delta)));
                        check(nearHit == (offset < 1) && nearHit == farHit, "near/far OBB mismatch");
                    }
                }
            }
        }
    }

    private static void circuit(UUID owner) {
        UUID leg = UUID.randomUUID();
        Vec3 start = new Vec3(240, 60, -2050), goal = new Vec3(270, 100, -1995);
        FreightTrack whole = new FreightTrack(leg, owner, FreightKind.PLANE, new CompoundTag(), start, goal);
        FreightTrack loaded = new FreightTrack(leg, owner, FreightKind.PLANE, new CompoundTag(), start, goal);
        for (int i = 0; i < 6000; i++) {
            whole.motion.step(FreightKind.PLANE, goal.x, goal.y, goal.z, true, 2.9, 0, 0, 0);
            loaded.motion.step(FreightKind.PLANE, goal.x, goal.y, goal.z, true, 2.9, 0, 0, 0);
            whole.save();
            loaded.save();
            check(whole.state.equals(loaded.state), "traffic pattern changed on reload");
            if (loaded.motion.reached) break;
            if (i % 17 == 0) loaded = new FreightTrack(leg, owner, FreightKind.PLANE, loaded.state.copy(), start, goal);
        }
        check(loaded.motion.reached && loaded.motion.circuit == 4, "missed short-field approach");
    }

    public static void main(String[] args) {
        pose();
        UUID owner = UUID.randomUUID();
        circuit(owner);
        for (UUID key : new UUID[]{owner, new UUID(0, 0), new UUID(-1L, -1L), new UUID(-1L, 0)}) {
            long source = FreightTrack.sourceId(key);
            check(source >= 1 && source <= 0x00ffffffffffffffL && source >>> 52 == 13, "source ID overlaps VTR prefix");
            check(FreightTrack.sourceId(UUID.fromString(key.toString())) == source, "unstable source ID");
        }
        for (FreightKind kind : FreightKind.values()) {
            for (boolean returning : new boolean[]{false, true}) {
                UUID leg = UUID.randomUUID();
                FreightTrack whole = load(owner, leg, kind, new CompoundTag(), returning);
                FreightTrack restored = load(owner, leg, kind, new CompoundTag(), returning);
                for (int i = 0; i < 10000; i++) {
                    if (i == 10) {
                        check(whole.damage(14) && restored.damage(14), "initial damage");
                        check(!restored.damage(Float.NaN) && !restored.damage(-1), "invalid damage");
                    }
                    advance(whole, returning, i);
                    advance(restored, returning, i);
                    check(whole.state.equals(restored.state), "resume mismatch " + kind + " " + i);
                    check(whole.motion.reached == restored.motion.reached, "lost arrival");
                    if (whole.motion.reached) break;
                    if (i % 11 == 0) restored = load(owner, leg, kind, restored.state.copy(), returning);
                }
                check(whole.motion.reached && restored.hp() == kind.health - 14, "roundtrip hp " + kind);
                check(restored.damage(kind.health) && !restored.damage(kind.health) && restored.hp() == 0, "lethal idempotency");
                for (int i = 0; i < 11; i++) {
                    check(!restored.motion.crash(kind, restored.motion.y), "loss too early");
                    restored.save();
                    restored = load(owner, leg, kind, restored.state.copy(), returning);
                    check(restored.hp() == 0 && restored.motion.crashTicks == i + 1, "crash not persistent");
                }
            }
        }
        System.out.println("Freight state passed " + comparisons + " checks");
    }
}
