package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.body.GiantTurret;
import com.yourname.radaraddon.ai.ground.gun.GroundGunFrame;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** N90M's real CBC quick-firing cannon. Uses native loading/fire and TAOV mount servos; never spawns substitute shells. */
final class GroundGuardCannon implements GroundGuardGun {
    private static final String INITIALIZED = "GuardTurretInitialized", START = "GuardCannonReloadStart", UNTIL = "GuardCannonReloadUntil";
    private final ServerLevel level, yard;
    private final long shipId;
    private final BlockEntity core, mountBlock;
    private final GroundTurretMount port;
    private final boolean giant;
    private final GroundGunnery gun;

    private GroundGuardCannon(ServerLevel level, ServerLevel yard, long shipId, BlockEntity core, BlockEntity mount, String model) {
        this.level = level; this.yard = yard; this.shipId = shipId; this.core = core; this.mountBlock = mount;
        // CBC's fireShot exits its bore walk one cell past the barrel, moves one farther, then backs up two.
        // The bundled N90M trunnion is x=2 and the resulting spawn is the last barrel centre x=-7: nine blocks forward.
        // N1000 faces east (+X), with the mount at -5 and the final barrel at +16.
        giant = "n1000".equals(model);
        double floor=giant?-10:-5;
        GroundGunSpec spec = new GroundGunSpec(24, 6, floor, 25, new double[] {floor}, 360, giant ? -90 : 90,
                GroundGuardRules.CANNON_RELOAD, 8, -.05, .01, true, 200, giant ? 21 : 9, Integer.MAX_VALUE);
        port = new GroundTurretMount(level, shipId, mount.getBlockPos(), spec.yawSlewDps);
        if(giant)port.currentFrame();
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
        return GroundGunHold.held(shipId, level.getGameTime()) || CrewGun.crewOwnsMount(yard, mountBlock.getBlockPos());
    }

    public void aim(GroundIfvTarget target) {
        if (!available() || manual()) return;
        Vec3 p = target.position(), v = target.velocity();
        gun.loadHe(target.shipId() == 0);
        gun.aimAt(new double[] {p.x, p.y, p.z}, new double[] {v.x, v.y, v.z}, target.radius());
        gun.tick();
        if (giant) GiantTurret.follow(yard, shipId, mountBlock);
    }

    public void idle() {
        if (!available() || manual()) return;
        gun.holdCurrent();
        // Support vehicles wait for the first contact before choosing an item for an empty slot.
        gun.tick(!core.getPersistentData().hasUUID("SupportOwner"));
        if (giant) GiantTurret.follow(yard, shipId, mountBlock);
    }
    public Vec3 muzzle() { double[] p = gun.muzzle(); return p == null ? null : new Vec3(p[0], p[1], p[2]); }

    public Vec3[] path() {
        Vec3 from = muzzle();
        double ticks = gun.timeOfFlight() * 20;
        if (!available() || from == null || !gun.solved() || !Double.isFinite(ticks) || ticks <= 0 || ticks > 200) return null;
        double[] direction = GroundGunFrame.rotate(port.shipRotation(), GroundGunFrame.dir(port.gunYawLocal(), port.gunPitchLocal()));
        Vec3 own = VsPhysics.pointVelocity(VsPhysics.loadedShipById(level, shipId), from).scale(.05);
        Vec3 launch = new Vec3(direction[0], direction[1], direction[2]).scale(8).add(own);
        Vec3[] path = new Vec3[9];
        path[0] = from;
        for (int i = 1; i < path.length; i++) {
            double t = ticks * i / 8.0, sum = (1 - Math.pow(.99, t)) / .01;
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

    public boolean ready() { return available() && !manual() && cooled() && gun.ready(); }
    public boolean hasSolution() { return gun.solved() && !gun.limited(); }
    public boolean fire() {
        if (!ready() || !gun.fire()) return false;
        long now = level.getGameTime();
        core.getPersistentData().putLong(START, now);
        core.getPersistentData().putLong(UNTIL, now + GroundGuardRules.CANNON_RELOAD);
        core.setChanged();
        return true;
    }
    public void release() { if (available() && !manual()) port.idle(); }
    public String status() { return !cooled() ? "主炮装填 5.5 秒" : gun.blockReason(); }
}
