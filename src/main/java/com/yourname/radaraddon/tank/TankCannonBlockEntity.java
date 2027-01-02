package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class TankCannonBlockEntity extends BlockEntity implements ITankMainGun {
    private final TankBreech breech;
    private float previousPitch, sentPitch;
    private boolean obstructed;
    private float visible;
    private Vec3 sight;
    private boolean stabilized;
    private long sightTick = -100, shotTick = -100;

    public TankCannonBlockEntity(BlockPos pos, BlockState state) {
        super(TankContent.GUN_BE.get(), pos, state);
        breech = new TankBreech(TankGunSpec.of(((TankCannonBlock) state.getBlock()).caliber()));
        visible = (float) breech.spec.barrelLength();
    }

    @Override public int caliber() { return breech.spec.caliber(); }
    @Override public Direction facing() { return getBlockState().getValue(TankCannonBlock.FACING); }
    public float pitch(float partialTicks) { return Mth.lerp(partialTicks, previousPitch, breech.pitch); }
    public float shotAge(float partialTicks) { return level == null ? 100 : level.getGameTime() - shotTick + partialTicks; }
    public float recoil(float partialTicks) { return breech.spec.recoil(shotAge(partialTicks)); }
    public float visibleBarrelLength() { return visible; }
    @Override public Vec3 pivotWorld() { return pivotWorld(1); }
    @Override public Vec3 directionWorld() { return directionWorld(1); }
    @Override public Vec3 muzzleWorld() { return pointWorld(1, breech.spec.muzzleOffset()); }

    public Vec3 pivotWorld(float partialTicks) { return pointWorld(partialTicks, 0); }

    private Vec3 pointWorld(float pt, double offset) {
        Vec3 built = Vec3.atCenterOf(worldPosition).add(localLook(pt).scale(offset));
        Vec3 local = TurretFrames.point(level, worldPosition, built, pt);
        Object ship = TankFeed.carrier(level, worldPosition);
        if (ship == null) return local;
        Vec3 result = VsPhysics.pointToWorld(ship, local, level.isClientSide);
        return result == null ? local : result;
    }

    private Vec3 localLook(float pt) {
        double radians = Math.toRadians(pitch(pt));
        return Vec3.atLowerCornerOf(facing().getNormal()).scale(Math.cos(radians)).add(0, Math.sin(radians), 0);
    }

    public Vec3 directionWorld(float pt) {
        return worldAxis(TurretFrames.direction(level, worldPosition, localLook(pt), pt));
    }

    public Vec3 worldAxis(Vec3 local) {
        Object ship = TankFeed.carrier(level, worldPosition);
        Vec3 rotated = ship == null ? local : VsPhysics.directionToWorld(ship, local, level.isClientSide);
        return rotated == null ? local.normalize() : rotated.normalize();
    }

    public TankAmmoKind round() {
        return breech.selected;
    }

    public boolean mayOperate(net.minecraft.server.level.ServerPlayer player) {
        if (player == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()) return false;
        Object carrier = TankFeed.carrier(level, worldPosition);
        return (carrier != null || !VsPhysics.isShipyardBlock(level, worldPosition))
                && TankSeatSessions.allowed(player, VsPhysics.shipId(carrier));
    }

    @Override public void setAimCommand(Vec3 desiredWorldDir, double range, boolean stabilized) {
        if (desiredWorldDir == null || !Double.isFinite(desiredWorldDir.lengthSqr()) || desiredWorldDir.lengthSqr() < 1e-10) return;
        sight = desiredWorldDir.normalize();
        this.stabilized = stabilized;
        sightTick = level == null ? 0 : level.getGameTime();
        breech.measuredRange = Double.isFinite(range) ? Math.max(0, Math.min(range, 2400)) : 0;
        solveSight();
    }

    private void solveSight() {
        TankAmmoKind kind = breech.selected;
        double flightRange = Math.max(0, breech.measuredRange - breech.spec.muzzleOffset());
        Vec3 aim = TankFlight.compensate(kind, sight, flightRange);
        Object ship = TankFeed.carrier(level, worldPosition);
        if (ship != null) {
            Vec3 local = VsPhysics.directionToLocal(ship, aim, level.isClientSide);
            if (local == null) return;
            aim = local;
        }
        breech.aim(aim);
    }

    @Override public Vec3 getGuidanceBeamSource() {
        if (level == null || sight == null || level.getGameTime() - sightTick > 5) return null;
        double range = breech.measuredRange >= 8 ? breech.measuredRange : 1200;
        return pivotWorld().add(sight.scale(range));
    }

    @Override public boolean selectAmmoType(TankAmmoKind kind) {
        if (kind == breech.selected) return true;
        if (!breech.select(kind)) return false;
        if (level instanceof ServerLevel) sync();
        return true;
    }

    @Override public boolean forceAmmoType(TankAmmoKind kind) {
        return selectAmmoType(kind);
    }

    @Override public TankReloadSnapshot getReloadSnapshot() {
        return breech.snapshot(obstructed);
    }

    private void checkClearance(ServerLevel sl, Vec3 pivot, Vec3 dir, Vec3 muzzle) {
        visible = TankBallisticsManager.clearance(sl, pivot, dir, muzzle, breech.spec.barrelLength());
        obstructed = visible < breech.spec.barrelLength() - .001;
    }

    @Override public boolean requestFire(UUID gunnerId) {
        if (!(level instanceof ServerLevel sl) || gunnerId == null || isRemoved() || !VsPhysics.isLiveLevel(sl)
                || ExistingBlockEntities.get(sl, worldPosition) != this) return false;
        TankAmmoKind ammo = breech.selected;
        if (ammo == null || !ammo.allowed(caliber()) || breech.ticks != 0 || breech.limited) return false;
        UUID occupant = CannonScopeOccupancy.occupant(sl, worldPosition);
        if (occupant != null && !occupant.equals(gunnerId)) return false;
        if (occupant != null && !mayOperate(sl.getServer().getPlayerList().getPlayer(occupant))) return false;
        Vec3 pivot = pivotWorld(), dir = directionWorld(), muzzle = muzzleWorld();
        if (VsPhysics.inShipyard(sl, muzzle) || pivot.distanceToSqr(muzzle) > 256) return false;
        checkClearance(sl, pivot, dir, muzzle);
        if (obstructed) { sync(); return false; }
        TankBallisticsManager.fire(sl, this, gunnerId, ammo, breech.spec, pivot, dir, muzzle, breech.measuredRange);
        shotTick = sl.getGameTime();
        breech.load();
        sync();
        return true;
    }

    void tickGun() {
        if (level == null || !VsPhysics.isLiveLevel(level)) return;
        previousPitch = breech.pitch;
        if (level.isClientSide) {
            if (breech.ticks > 0) breech.step();
            breech.pitch = breech.elevation();
            return;
        }
        if (!(level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        if (stabilized && sight != null && now > sightTick && now - sightTick <= 5) solveSight();
        boolean update = false;
        if (breech.ticks > 0) {
            if (breech.step()) update = true;
            setChanged();
        }
        breech.pitch = breech.elevation();
        int interval = now - sightTick < 10 || obstructed ? 4 : 20;
        if (now % interval == Math.floorMod(worldPosition.asLong(), interval)) {
            float before = visible;
            boolean blocked = obstructed;
            Vec3 muzzle = muzzleWorld();
            if (!VsPhysics.inShipyard(sl, muzzle)) checkClearance(sl, pivotWorld(), directionWorld(), muzzle);
            update |= Math.abs(before - visible) > .01f || blocked != obstructed;
        }
        if (update || Math.abs(sentPitch - breech.demand) > .02f || (breech.ticks > 0 && now % 20 == 0)) sync();
    }

    private void sync() {
        setChanged();
        sentPitch = breech.demand;
        if (level instanceof ServerLevel sl) sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override public AABB getRenderBoundingBox() {
        var ring = TurretFrames.ringAt(level, worldPosition);
        double radius = ring == null ? 0 : ring.pivotCentre().distanceTo(Vec3.atCenterOf(worldPosition));
        return new AABB(worldPosition).inflate(7 + radius * 2);
    }

    private void writeStatus(CompoundTag tag) {
        tag.putInt("Next", breech.selected.ordinal());
        tag.putFloat("Demand", breech.demand);
        tag.putBoolean("Limit", breech.limited);
        tag.putInt("Loading", breech.ticks);
        tag.putLong("Shot", shotTick);
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeStatus(tag);
    }
    @Override public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        writeStatus(tag);
        tag.putBoolean("Blocked", obstructed);
        tag.putFloat("Clear", visible);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        TankAmmoKind[] kinds = TankAmmoKind.values();
        int next = tag.getInt("Next");
        if (next >= 0 && next < kinds.length) breech.select(kinds[next]);
        breech.ticks = Mth.clamp(tag.getInt("Loading"), 0, breech.spec.reloadTicks());
        breech.demand = (float) Mth.clamp(tag.getFloat("Demand"), breech.spec.minPitch(), breech.spec.maxPitch());
        if (!Float.isFinite(breech.demand)) breech.demand = 0;
        breech.limited = tag.getBoolean("Limit");
        shotTick = tag.contains("Shot") ? tag.getLong("Shot") : -100;
        if (tag.contains("Blocked")) {
            obstructed = tag.getBoolean("Blocked");
            visible = tag.getFloat("Clear");
        }
        previousPitch = breech.pitch;
        breech.pitch = breech.elevation();
    }
}
