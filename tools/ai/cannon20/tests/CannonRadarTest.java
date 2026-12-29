package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.BombrackBlock;
import com.yourname.radaraddon.bread.block.CloseMissile1rackBlock;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** No Level, registries, client bootstrap or fake gun blocks. Exercise the production wire and grouping code. */
public final class CannonRadarTest {
    private static final long SHIP = 42;
    private static final BlockPos RADAR = new BlockPos(-28671080, 65, 12202520);
    private static final Vec3 CENTER = Vec3.atCenterOf(RADAR).add(.125, .25, .375);

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static CannonRadarEntry gun(int n, AircraftCannonProfile profile) {
        BlockPos pos = RADAR.east(n + 1);
        // The moving trunnion has fractional-pixel offsets. Sample it in the wire's local float precision.
        Vec3 muzzle = Vec3.atLowerCornerOf(pos).add(.5+1.0/32, .5-3.0/32, (float)(.5-profile.halfLength/16.0));
        check(Math.abs(muzzle.z - pos.getZ() - .5 + profile.halfLength/16.0)<1.e-7,"muzzle precision");
        return new CannonRadarEntry(pos, profile, Direction.NORTH, muzzle, 400, n == 0 ? 0 : profile.capacity,
                n == 0 ? null : profile.caliberMm >= 40 ? CannonAmmo.VT : CannonAmmo.APDS, 4, 0);
    }

    private static CannonRadarPage wire(CannonRadarPage page) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CannonRadarPage.write(page, buf);
            var received = CannonRadarPage.read(buf);
            check(!buf.isReadable() && received.equals(page), "lossless S2C page");
            return received;
        } finally {
            buf.release();
        }
    }

    private static List<StoresVisuals.Group> groups(List<Class<? extends Block>> installed) {
        var racks = new ArrayList<LaserPodRackScan.Slot>();
        for (int i = 0; i < installed.size(); i++) {
            var type = installed.get(i);
            if (LaserPodRackScan.internalCannon(type)) continue;
            check(type == CloseMissile1rackBlock.class || type == BombrackBlock.class, "unexpected pylon");
            racks.add(new LaserPodRackScan.Slot(RADAR.west(i + 1), true, 1,
                    type == CloseMissile1rackBlock.class ? (byte)13 : (byte)23));
        }
        return StoresVisuals.group(AirbornePylonSnap.fromScan(racks));
    }

    public static void main(String[] args) {
        var installed = new ArrayList<Class<? extends Block>>();
        installed.add(CloseMissile1rackBlock.class);
        installed.add(CloseMissile1rackBlock.class);
        installed.add(BombrackBlock.class);
        var before = groups(installed);
        check(before.size() == 2 && before.get(0).racks() == 2, "two real stores groups");

        var scan = new CannonRadarScan(SHIP);
        check(scan.finish(CENTER).cannons().isEmpty(), "racks alone are not internal guns");
        var profiles = AircraftCannonProfile.values();
        check(profiles.length == 10 && profiles[9] == AircraftCannonProfile.BELLY_30 && profiles[8] == AircraftCannonProfile.HMG_127 && profiles[6] == AircraftCannonProfile.SINGLE_57
                && profiles[7] == AircraftCannonProfile.SINGLE_75, "preserve existing wire ids, append both heavy models");
        for (int i = 0; i < profiles.length; i++) {
            installed.add(profiles[i]==AircraftCannonProfile.BELLY_30 ? BellyTurretCannonBlock.class : AircraftCannonBlock.class);
            scan.include(SHIP, gun(i, profiles[i]));
        }
        scan.include(SHIP + 1, gun(20, profiles[0]));
        scan.include(0, gun(21, profiles[1]));
        var assembly = new CannonRadarAssembly();
        var picture = assembly.accept(wire(CannonRadarPage.of(scan.finish(CENTER).keyed(RADAR), 0)));
        check(picture != null && picture.shipId() == SHIP && picture.center().equals(CENTER)
                && RADAR.equals(picture.radarPos()), "same ship and radar key");
        check(picture.cannons().size() == profiles.length, "all models, no neighbouring hull or ground guns");
        for (int i = 0; i < profiles.length; i++) {
            var expected = gun(i, profiles[i]);
            check(picture.cannons().contains(expected) && expected.forward().equals(new Vec3(0, 0, -1)), "local gun");
            if (profiles[i].accepts(CannonAmmo.VT)) check(expected.nextAmmo() == CannonAmmo.VT, "VT retained on radar wire");
            if (i == 8) check(expected.nextAmmo() == CannonAmmo.APDS && expected.rounds() == 400, "light belt");
            if (i == 6 || i == 7) {
                check(expected.rounds() == (i == 6 ? 60 : 36) && expected.meters() == 400
                        && Math.abs(expected.muzzle().z - RADAR.getZ() - .5 + (i == 6 ? 40 : 37) / 16d) < 1e-5,
                        "heavy cannon rounds and shifted muzzle");
            }
        }
        var after = groups(installed);
        check(after.size() == before.size(), "internal guns do not add a stores group");
        for (int i = 0; i < before.size(); i++) {
            var a = before.get(i);
            var b = after.get(i);
            check(a.kind() == b.kind() && a.selectIndex() == b.selectIndex() && a.racks() == b.racks()
                    && a.ammo() == b.ammo() && java.util.Arrays.equals(a.members(), b.members()), "stable rack selection");
        }

        for (int i = profiles.length; i < 513; i++) scan.include(SHIP, gun(i, profiles[0]));
        var large = scan.finish(CENTER);
        var first = wire(CannonRadarPage.of(large, 0));
        var mid = wire(CannonRadarPage.of(large, 256));
        var last = wire(CannonRadarPage.of(large, 512));
        check(assembly.accept(first) == null && assembly.accept(last) == null, "reject incomplete picture");
        check(assembly.accept(first) == null && assembly.accept(mid) == null
                && large.equals(assembly.accept(last)), "atomic three-page seat picture");
        var empty = new CannonRadarSnapshot(null, SHIP, CENTER, List.of());
        check(empty.equals(assembly.accept(wire(CannonRadarPage.of(empty, 0)))), "clear last gun");
        System.out.println("CANNON_RADAR PASS profiles=" + profiles.length + " groups=" + before.size()
                + "->" + after.size() + " guns=513 pages=3");
    }
}
