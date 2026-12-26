package field92probe;

import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GiantTurret;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Locale;

/** Private field exercise. Two TAOV hulls, CBC mounts and their ordinary wheel controllers. */
final class Tanks {
    private static final Tanks GIANT = new Tanks("n1000", -57, -10, 1, 8);
    private static final Tanks GUARD = new Tanks("n90m", -47, 46, -1, 10);
    private final String model;
    private final int dx, dz, sign, distance;
    private final boolean giant;
    private GroundTankBuild build;
    private GroundTurretMount gun;
    private BlockEntity mount;
    private long id;
    private boolean disabled, parked;
    private int readyAt;
    private double startZ = Double.NaN;

    private Tanks(String model, int dx, int dz, int sign, int distance) {
        this.model = model;
        this.dx = dx;
        this.dz = dz;
        this.sign = sign;
        this.distance = distance;
        this.giant = sign > 0;
    }

    static boolean ready() { return GIANT.readyAt > 0 && GUARD.readyAt > 0; }

    static void tick(MinecraftServer server, int t, int rec) {
        if (!Board.enabled || t < 110) return;
        var world = server.overworld();
        GIANT.run(world, t, rec);
        // Stagger both pool allocations and large assembly steps.
        if (t >= 134) GUARD.run(world, t, rec);
    }

    private void run(ServerLevel world, int t, int rec) {
        if (build == null) {
            int x = Stage.X + dx, z = Stage.Z + dz;
            if (!world.hasChunkAt(new BlockPos(x, Stage.Y, z))) {
                if (t > 440) throw new IllegalStateException(model + " approach not loaded");
                return;
            }
            int y = prepare(world, x, z);
            // Both use the same native drill team as the S50. Traversal only, no live rounds.
            build = GroundTankSpawner.request(world, model, new Vec3(x+.5, y, z+.5), giant ? 0 : 180);
            if (build == null) throw new IllegalStateException("TAOV request rejected for " + model);
            Board.note(model + " requested " + x + "," + y + "," + z);
            return;
        }
        if (!GroundTankSpawner.done(build)) {
            if (t > 850) throw new IllegalStateException(model + " assembly timeout");
            return;
        }
        if (!GroundTankSpawner.ok(build))
            throw new IllegalStateException(model + " " + GroundTankSpawner.result(build));
        if (gun == null) {
            id = GroundTankSpawner.shipId(build);
            gun = new GroundTurretMount(world, id, GroundTankSpawner.telYard(build), giant ? 12 : 24).crewOwned();
            gun.guardMount(giant, false);
            Board.note(model + " " + GroundTankSpawner.result(build));
        }
        long now = world.getGameTime();
        // The general pooled() cache may still list this slot for a second after spawn.
        if (readyAt > 0 && t % 40 == 0 && TaovAiBridge.availableNow().contains(id))
            throw new IllegalStateException(model + " returned to TAOV pool");
        var ship = VsPhysics.loadedShipById(world, id);
        if (ship == null || !(VsPhysics.shipLevel(world, ship) instanceof ServerLevel yard)) {
            if (readyAt > 0 || t > 850) throw new IllegalStateException(model + " unloaded");
            return;
        }
        var current = ExistingBlockEntities.get(yard, gun.telYard());
        if (mount != null && mount != current) throw new IllegalStateException(model + " turret identity changed");
        GroundGunHold.hold(id, now);
        if (!disabled) disabled = GroundGuardCombat.setAttackEnabled(world, id, false);
        var pos = VsPhysics.worldPos(ship);
        if (!disabled || current == null || pos == null || !gun.alive()) {
            if (readyAt > 0 || t > 850) throw new IllegalStateException(model + " incomplete " + GroundGuardCombat.status(world,id));
            return;
        }
        if (readyAt == 0) {
            mount = current;
            readyAt = t;
            Board.note(model + " ready ship=" + id + " mount=" + gun.telYard() + " parts=" + gun.turretParts().size());
        }
        // The drive controller uses radians from north. Request MC yaw above uses degrees from south.
        if (rec >= 360 && Double.isNaN(startZ)) startZ = pos.z;
        double run = Double.isNaN(startZ) ? 0 : sign * (pos.z - startZ);
        if (run >= distance - .45 || rec >= 580 || Math.abs(pos.x - (Stage.X + dx + .5)) > 4) parked = true;
        boolean move = rec >= 368 && !parked;
        GroundPilots.post(id, move ? GroundDriveIntent.heading(giant ? Math.PI : 0,
                Math.min(giant ? 1.18 : 1.5, Math.max(.6, distance - run))) : GroundDriveIntent.STOP, now);
        // Both hulls start with two different native gun axes. Keep the articulated housings
        // alive after recording so that the export also sees the barrel and accessory motion.
        double phase = (rec < 0 ? 0 : rec - 520) * Math.PI / 154;
        gun.command((giant ? -90 : 90) - 12 + 8 * Math.sin(phase),
                (giant ? 1 : 4) + 2.2 * Math.cos(phase), giant ? 12 : 24, false);
        if (giant) GiantTurret.follow(yard, id, mount);
        if (rec >= 0 && (rec <= 930 ? rec % 75 == 0 : rec % 1000 == 0))
            Board.note(String.format(Locale.ROOT, "%s #%d r=%d pos=%.2f,%.2f,%.2f advance=%.2f yaw=%.2f pitch=%.2f parked=%s",
                    model,id,rec,pos.x,pos.y,pos.z,run,gun.gunYawLocal(),gun.gunPitchLocal(),parked));
    }

    // A narrow track bed cut into the hillside. Keep the existing soil where it already
    // supports the tracks, with a feathered transition into the surrounding meadow.
    private int prepare(ServerLevel w, int cx, int cz) {
        int rx = giant ? 11 : 5, rz = giant ? 21 : 12, mid = cz + sign * distance / 2;
        int[] samples = new int[25];
        int n = 0;
        for (int a=-2; a<=2; ++a) for (int b=-2; b<=2; ++b)
            samples[n++] = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx + a*rx/2, mid + b*rz/2);
        Arrays.sort(samples);
        int y = Math.max(Stage.Y-4, Math.min(Stage.Y+6, samples[12]));
        for (int x=cx-rx-4; x<=cx+rx+4; x++) for (int z=mid-rz-4; z<=mid+rz+4; z++) {
            double edge = Math.hypot(Math.max(0, Math.abs(x-cx)-rx), Math.max(0, Math.abs(z-mid)-rz));
            if (edge >= 4) continue;
            int top = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int h = y + (int)Math.round((top-y) * edge / 4);
            var p = new BlockPos.MutableBlockPos();
            for (int j=top; j>=h; --j) {
                p.set(x,j,z);
                if (!w.isEmptyBlock(p)) w.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
            p.set(x,h-1,z);
            if (top != h || !w.getBlockState(p).isSolid() || !w.getFluidState(p).isEmpty()) {
                for (int j=Math.min(top,h)-1; j<h-1; j++)
                    w.setBlock(p.set(x,j,z), Blocks.DIRT.defaultBlockState(), 2);
                w.setBlock(p.set(x,h-1,z), Stage.loam(x-Stage.X,z-Stage.Z).defaultBlockState(), 2);
            }
        }
        return y;
    }
}
