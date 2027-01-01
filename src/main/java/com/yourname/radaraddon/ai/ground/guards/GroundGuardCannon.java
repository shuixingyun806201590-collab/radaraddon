package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.body.GiantTurret;
import com.yourname.radaraddon.ai.ground.gun.GiantArc;
import com.yourname.radaraddon.ai.ground.gun.GroundGunLaunch;
import com.yourname.radaraddon.ai.ground.gun.GroundGunFrame;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** AI tank's native CBC mount, including the coupled N1000 barrels. Uses native loading/fire and TAOV mount servos; never spawns substitute shells. */
final class GroundGuardCannon implements GroundGuardGun {
    private static final String INITIALIZED = "GuardTurretInitialized", START = "GuardCannonReloadStart", UNTIL = "GuardCannonReloadUntil";
    private final ServerLevel level, yard;
    private final long shipId;
    private final BlockEntity core, mountBlock;
    private final GroundTurretMount port;
    private final boolean giant;
    private final GroundGunnery gun;
    private final GroundTurretMount[] barrels;
    private final BlockPos[] positions;
    private static final int[] OFFSETS = {0, -1, 3, 4};
    private int lastMask;

    private GroundGuardCannon(ServerLevel level, ServerLevel yard, long shipId, BlockEntity core, BlockEntity mount, String model) {
        this.level = level; this.yard = yard; this.shipId = shipId; this.core = core; this.mountBlock = mount;
        // CBC's fireShot exits its bore walk one cell past the barrel, moves one farther, then backs up two.
        // The bundled N90M trunnion is x=2 and the resulting spawn is the last barrel centre x=-7: nine blocks forward.
        // N1000 faces east (+X), with the mount at -5 and the final barrel at +16.
        giant = "n1000".equals(model);
        double floor=giant?-10:-5;
        GroundGunSpec spec = new GroundGunSpec(GroundGuardRules.yawDps(model), 6, floor, giant?82:25, new double[] {floor}, 360, giant ? -90 : 90,
                GroundGuardRules.CANNON_RELOAD, 8, -.05, .01, true, giant?260:200, giant ? 21 : 9, Integer.MAX_VALUE);
        port = new GroundTurretMount(level, shipId, mount.getBlockPos(), spec.yawSlewDps);
        port.guardMount(giant, false);
        // All four barrels must use the same transform as CBC fireShot (partial tick 0).
        barrels = new GroundTurretMount[giant ? OFFSETS.length : 1];
        positions = new BlockPos[barrels.length];
        positions[0] = mount.getBlockPos();
        barrels[0] = port;
        for (int i = 1; i < barrels.length; i++) {
            positions[i] = positions[0].offset(0, 0, OFFSETS[i]);
            barrels[i] = new GroundTurretMount(level, shipId, positions[i], spec.yawSlewDps);
            barrels[i].guardMount(true, true);
        }
        gun = new GroundGunnery(port, spec, shipId);
    }

    static GroundGuardCannon find(ServerLevel level, long shipId, BlockEntity core, String model) {
        Object ship = VsPhysics.loadedShipById(level, shipId);
        if (ship == null || !(VsPhysics.shipLevel(level, ship) instanceof ServerLevel yard)) return null;
        BlockEntity[] found = {null};
        // N1000 has five mounts, including a central one without a breech.
        // The blueprint's primary mount is relative to the drive core, in shipyard axes.
        if ("n1000".equals(model)) {
            var pos = GiantTurret.primary(core.getBlockPos());
            if (VsPhysics.shipId(VsPhysics.shipAt(yard, pos)) != shipId) return null;
            found[0] = ExistingBlockEntities.get(yard, pos);
        } else CrewShipScan.forEach(yard, ship, be -> {
            var id = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
            if (found[0] == null && be instanceof ICannonAccess && id != null
                    && "createbigcannons:cannon_mount".equals(id.toString()))
                found[0] = be;
        });
        BlockEntity be = found[0];
        if (!(be instanceof ICannonAccess access)) return null;
        if (!access.taov$isAssembled()) {
            // Only the first successful initialization may rebase TAOV mass. A destroyed/reassembled veteran must not heal.
            if (core.getPersistentData().getBoolean(INITIALIZED)) return null;
            String failure = "n1000".equals(model) ? GiantTurret.assemble(yard, ship, be.getBlockPos(), shipId)
                    : GroundTaovTurret.bringUp(yard, ship, be.getBlockPos(), shipId);
            if (failure != null) return null;
        }
        if (!core.getPersistentData().getBoolean(INITIALIZED)) {
            core.getPersistentData().putBoolean(INITIALIZED, true);
            core.setChanged();
        }
        GroundGuardCannon gun = new GroundGuardCannon(level, yard, shipId, core, be, model);
        return gun.available() ? gun : null;
    }

    public boolean available() {
        return !mountBlock.isRemoved() && ExistingBlockEntities.get(yard, mountBlock.getBlockPos()) == mountBlock
                && VsPhysics.shipId(VsPhysics.shipAt(yard, mountBlock.getBlockPos())) == shipId && port.alive();
    }

    public boolean manual() {
        if (GroundGunHold.held(shipId, level.getGameTime())) return true;
        for (var pos : positions) if (CrewGun.crewOwnsMount(yard, pos)) return true;
        return false;
    }

    private boolean indirect;
    void indirect(boolean mode){indirect=giant && mode;gun.indirect(indirect);}
    public void aim(GroundIfvTarget target) {
        if (!available() || manual()) return;
        Vec3 p = target.position(), v = target.velocity();
        if (giant) port.checkBarrel();
        gun.loadHe(target.shipId() == 0);
        gun.aimAt(new double[] {p.x, p.y, p.z}, new double[] {v.x, v.y, v.z}, target.radius());
        gun.tick();
        if (giant) {
            GiantTurret.follow(yard, shipId, mountBlock);
            for (int i = 1; i < barrels.length; i++) {
                var other = barrels[i];
                if (!present(i)) continue;
                other.checkBarrel();
                int bore = other.bore();
                if (bore == GroundTurretPort.BORE_EMPTY || bore == GroundTurretPort.BORE_SHOT)
                    other.insert(bore == GroundTurretPort.BORE_SHOT, target.shipId() == 0);
            }
        }
    }

    public void idle() {
        if (!available() || manual()) return;
        gun.holdCurrent();
        // Support vehicles wait for the first contact before choosing an item for an empty slot.
        gun.tick(!core.getPersistentData().hasUUID("SupportOwner"));
        port.idle(); // cancel the last drive immediately, including hull compensation
        if (giant) GiantTurret.follow(yard, shipId, mountBlock);
    }
    public Vec3 muzzle() { double[] p = gun.muzzle(); return p == null ? null : new Vec3(p[0], p[1], p[2]); }

    public Vec3[] path() { return path(0); }

    private boolean present(int index) {
        return barrels[index].alive() && VsPhysics.shipId(VsPhysics.shipAt(yard, positions[index])) == shipId;
    }

    private final Vec3[] launches=new Vec3[OFFSETS.length];

    public Vec3[] path(int index) {
        GroundTurretMount barrel = barrels[index];
        double[] direction = GroundGunFrame.rotate(barrel.shipRotation(),
                GroundGunFrame.dir(barrel.gunYawLocal(), barrel.gunPitchLocal()));
        Vec3 from = muzzle();
        if (giant) {
            double[] pivot = barrel.trunnionWorld();
            if (pivot == null || !GroundGunFrame.plausibleWorld(pivot, barrel.shipWorld())) return null;
            from = new Vec3(pivot[0],pivot[1],pivot[2]).add(direction[0]*21,direction[1]*21,direction[2]*21);
        }
        double ticks = gun.timeOfFlight() * 20;
        if (!available() || from == null || !gun.solved() || !Double.isFinite(ticks) || ticks <= 0 || ticks > (indirect?GiantArc.MAX_TICKS:200)) return null;
        Vec3 own = VsPhysics.pointVelocity(VsPhysics.loadedShipById(level, shipId), from).scale(.05);
        Vec3 launch = new Vec3(direction[0], direction[1], direction[2]).scale(indirect ? gun.arcSpeed() : 8).add(own);
        if(indirect) launches[index]=launch;
        Vec3[] path = new Vec3[indirect?49:9];
        path[0] = from;
        for (int i = 1; i < path.length; i++) {
            double t = ticks * i / (path.length-1.0), sum = (1 - Math.pow(.99, t)) / .01;
            Vec3 sumVel = launch.scale(sum).add(0, -.05 * (t - sum) / .01, 0);
            path[i] = from.add(sumVel.scale(.995)).add(0, -.025 * t, 0);
        }
        return path;
    }

    private boolean cooled() {
        var data = core.getPersistentData();
        long now = level.getGameTime(), started = data.getLong(START), until = data.getLong(UNTIL);
        boolean present = data.contains(START) && data.contains(UNTIL);
        if (present && (now < started || until < started)) {
            data.putLong(START, now); data.putLong(UNTIL, now + GroundGuardRules.CANNON_RELOAD); core.setChanged();
            return false;
        }
        return GroundGuardRules.ready(now, started, until, present);
    }

    int ammunition() { return gun.ammo(); }
    public double aimError() { return gun.aimError(); }
    public boolean loading() { return !cooled() || readyBores() == 0; }
    private int readyBores() {
        int mask = gun.loaded() ? 1 : 0;
        for (int i = 1; i < barrels.length; i++) {
            if (present(i) && barrels[i].bore() == GroundTurretPort.BORE_READY) mask |= 1 << i;
        }
        return mask;
    }
    public int readyBarrels() {
        if (!available() || manual() || !cooled()) return 0;
        if (!giant) return gun.ready() ? 1 : 0;
        if (!gun.aimReady()) return 0;
        int mask = readyBores();
        double[] wanted = gun.wanted();
        for (int i = 1; i < barrels.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            var other = barrels[i];
            double[] direction = GroundGunFrame.rotate(other.shipRotation(),
                    GroundGunFrame.dir(other.gunYawLocal(), other.gunPitchLocal()));
            if (!(GroundGunFrame.angleDeg(direction, wanted) <= gun.errLimit())) mask &= ~(1 << i);
        }
        return mask;
    }
    public boolean ready() { return readyBarrels() != 0; }
    public boolean hasSolution() { return gun.solved() && !gun.limited(); }
    boolean belowDepression() { return "below depression limit".equals(gun.aimBlockReason()); }
    public boolean fire() { return fireBarrels(1) != 0; }
    public int fireBarrels(int clear) {
        int mask = clear & readyBarrels();
        lastMask = 0;
        for (int i = 0; i < barrels.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            boolean fired = indirect
                    ? GroundGunLaunch.fireArc(launches[i], i == 0 ? gun::fire : barrels[i]::fire)
                    : (i == 0 ? gun.fire() : barrels[i].fire());
            if (fired) lastMask |= 1 << i;
        }
        if (lastMask == 0) return 0;
        long now = level.getGameTime();
        core.getPersistentData().putLong(START, now);
        core.getPersistentData().putLong(UNTIL, now + GroundGuardRules.CANNON_RELOAD);
        core.setChanged();
        return lastMask;
    }
    String diagnostic() {
        return "bores=" + Integer.toBinaryString(readyBores()) + " fired=" + Integer.toBinaryString(lastMask);
    }
    public void release() { if (available() && !manual()) port.idle(); }
    public String status() {
        if (!cooled()) return "主炮装填 5.5 秒";
        if (!giant || readyBores() == 0) return gun.blockReason();
        String reason = gun.aimBlockReason();
        return reason == null ? "主炮就绪" : reason;
    }
}
