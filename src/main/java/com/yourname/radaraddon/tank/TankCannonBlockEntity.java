package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.magazine.MagazineZone;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

public final class TankCannonBlockEntity extends BlockEntity implements ITankMainGun {
    private final TankBreech breech;
    private final TankRoundStore store;
    private LazyOptional<IItemHandler> handler;
    private float previousPitch, sentPitch;
    private boolean obstructed;
    private float visible;
    private int spares;
    private Vec3 sight;
    private boolean stabilized;
    private long sightTick = -100, shotTick = -100, started = -100;
    private TankAmmoKind clientRound;

    public TankCannonBlockEntity(BlockPos pos, BlockState state) {
        super(TankContent.GUN_BE.get(), pos, state);
        breech = new TankBreech(TankGunSpec.of(((TankCannonBlock) state.getBlock()).caliber()));
        visible = (float) breech.spec.barrelLength();
        store = new TankRoundStore(this);
        handler = LazyOptional.of(() -> store);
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
        if (level != null && level.isClientSide) return clientRound;
        return TankAmmoKind.of(store.getStackInSlot(0));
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
        TankAmmoKind kind = round();
        double flightRange = Math.max(0, breech.measuredRange - breech.spec.muzzleOffset());
        Vec3 aim = TankFlight.compensate(kind == null ? breech.selected : kind, sight, flightRange);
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
        if (!(level instanceof ServerLevel sl) || !selectAmmoType(kind)) return false;
        if (round() == kind) return true;
        return startTransfer(sl, TankFeed.racks(sl, worldPosition));
    }

    /** Accept one physical round into a free pocket. The caller accounts for the source stack. */
    public boolean offer(ItemStack stack) {
        if (!(level instanceof ServerLevel sl) || !store.isItemValid(1, stack)) return false;
        int open = store.find(null);
        if (open < 0) return false;
        ItemStack one = stack.copy();
        one.setCount(1);
        store.setStackInSlot(open, one);
        if (round() == null) {
            breech.select(TankAmmoKind.of(one));
            return startTransfer(sl, TankFeed.racks(sl, worldPosition));
        }
        breech.select(TankAmmoKind.of(one));
        spares++;
        sync();
        return true;
    }

    private boolean startTransfer(ServerLevel sl, List<MagazineZone> racks) {
        int pocket = store.find(breech.selected);
        if (pocket < 0) {
            int available = store.find(null);
            ItemStack next = available < 0 && round() != null
                    ? TankFeed.exchange(racks, breech.selected, store.getStackInSlot(0))
                    : TankFeed.take(racks, breech.selected);
            if (next.isEmpty()) return false;
            if (available >= 0) store.setStackInSlot(available, store.getStackInSlot(0));
            store.setStackInSlot(0, next);
        } else {
            store.swap(pocket);
        }
        started = sl.getGameTime();
        breech.load();
        spares = store.spares() + TankFeed.count(racks, caliber());
        effect(sl, "load", round());
        sync();
        return true;
    }

    @Override public TankReloadSnapshot getReloadSnapshot() {
        return breech.snapshot(round(), spares, obstructed);
    }

    private void checkClearance(ServerLevel sl, Vec3 pivot, Vec3 dir, Vec3 muzzle) {
        visible = TankBallisticsManager.clearance(sl, pivot, dir, muzzle, breech.spec.barrelLength());
        obstructed = visible < breech.spec.barrelLength() - .001;
    }

    @Override public boolean requestFire(UUID gunnerId) {
        if (!(level instanceof ServerLevel sl) || gunnerId == null || isRemoved() || !VsPhysics.isLiveLevel(sl)
                || ExistingBlockEntities.get(sl, worldPosition) != this) return false;
        TankAmmoKind ammo = round();
        if (ammo == null || !ammo.allowed(caliber()) || breech.ticks != 0 || breech.limited) return false;
        UUID occupant = CannonScopeOccupancy.occupant(sl, worldPosition);
        if (occupant != null && !occupant.equals(gunnerId)) return false;
        if (occupant != null && !mayOperate(sl.getServer().getPlayerList().getPlayer(occupant))) return false;
        Vec3 pivot = pivotWorld(), dir = directionWorld(), muzzle = muzzleWorld();
        if (VsPhysics.inShipyard(sl, muzzle) || pivot.distanceToSqr(muzzle) > 256) return false;
        checkClearance(sl, pivot, dir, muzzle);
        if (obstructed) { sync(); return false; }
        TankBallisticsManager.fire(sl, this, gunnerId, ammo, breech.spec, pivot, dir, muzzle, breech.measuredRange);
        store.setStackInSlot(0, ItemStack.EMPTY);
        shotTick = sl.getGameTime();
        if (!startTransfer(sl, TankFeed.racks(sl, worldPosition))) {
            breech.ticks = 0;
            sync();
        }
        return true;
    }

    private void effect(ServerLevel sl, String name, TankAmmoKind kind) {
        Vec3 pivot = pivotWorld();
        if (!VsPhysics.inShipyard(sl, pivot)) TankEffects.emit(sl, name, caliber(), kind, pivot, directionWorld());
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
        TankAmmoKind held = round();
        if (held != null && breech.ticks > 0 && started != now) {
            if (breech.step()) {
                effect(sl, "lock", held);
                update = true;
            } else if (breech.ticks == 30) effect(sl, "ram", held);
            setChanged();
        }
        breech.pitch = breech.elevation();
        if (now % 10 == Math.floorMod(worldPosition.asLong(), 10)) {
            List<MagazineZone> racks = TankFeed.racks(sl, worldPosition);
            if (held == null && startTransfer(sl, racks)) held = round();
            if (caliber() == 125) {
                int empty = store.find(null);
                if (empty >= 0) {
                    ItemStack round = TankFeed.take(racks, breech.selected);
                    if (!round.isEmpty()) store.setStackInSlot(empty, round);
                }
            }
            int available = store.spares() + TankFeed.count(racks, caliber());
            if (available != spares) {
                spares = available;
                update = true;
            }
        }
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

    public void cookOff() {
        store.consumeAll();
        breech.ticks = 0;
        spares = 0;
        sync();
    }

    void spill() {
        if (!(level instanceof ServerLevel sl)) return;
        Vec3 p = pivotWorld();
        for (int i = 0; i < store.getSlots(); i++) {
            ItemStack stack = store.getStackInSlot(i);
            if (!stack.isEmpty()) Containers.dropItemStack(sl, p.x, p.y, p.z, stack.copy());
        }
        store.consumeAll();
    }

    private void sync() {
        setChanged();
        sentPitch = breech.demand;
        if (level instanceof ServerLevel sl) sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) return handler.cast();
        return super.getCapability(cap, side);
    }
    @Override public void invalidateCaps() { super.invalidateCaps(); handler.invalidate(); }
    @Override public void reviveCaps() { super.reviveCaps(); handler = LazyOptional.of(() -> store); }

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
        tag.put("Rounds", store.save());
    }
    @Override public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        writeStatus(tag);
        tag.putInt("Round", round() == null ? -1 : round().ordinal());
        tag.putInt("Spares", spares);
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
        int next = tag.getInt("Next"), loaded = tag.getInt("Round");
        if (next >= 0 && next < kinds.length) breech.select(kinds[next]);
        breech.ticks = Mth.clamp(tag.getInt("Loading"), 0, breech.spec.reloadTicks());
        breech.demand = (float) Mth.clamp(tag.getFloat("Demand"), breech.spec.minPitch(), breech.spec.maxPitch());
        if (!Float.isFinite(breech.demand)) breech.demand = 0;
        breech.limited = tag.getBoolean("Limit");
        shotTick = tag.contains("Shot") ? tag.getLong("Shot") : -100;
        if (tag.contains("Rounds")) {
            store.restore(tag.getCompound("Rounds"));
            if (store.getStackInSlot(0).isEmpty()) breech.ticks = 0;
        } else if (tag.contains("Round")) {
            clientRound = loaded >= 0 && loaded < kinds.length ? kinds[loaded] : null;
            spares = tag.getInt("Spares");
            obstructed = tag.getBoolean("Blocked");
            visible = tag.getFloat("Clear");
        }
        previousPitch = breech.pitch;
        breech.pitch = breech.elevation();
    }
}
