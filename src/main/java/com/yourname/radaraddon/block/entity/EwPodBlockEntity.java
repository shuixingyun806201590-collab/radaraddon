package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.energy.InsertOnlyEnergy;
import com.yourname.radaraddon.energy.RadarFeBuffer;
import com.yourname.radaraddon.ew.EwMode;
import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.EwRwrSampler;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class EwPodBlockEntity extends BlockEntity {
    public static final int ENERGY_CAP = 160_000;
    public static final int ENERGY_MAX_IO = 2000;
    private static final int NEIGHBOR_REPROBE_TICKS = 20;

    private final RadarFeBuffer energy = new RadarFeBuffer(ENERGY_CAP, ENERGY_MAX_IO, ENERGY_CAP, this::setChanged);
    private final IEnergyStorage insertOnly = new InsertOnlyEnergy(energy);
    private LazyOptional<IEnergyStorage> energyOpt = LazyOptional.of(() -> insertOnly);
    private final IEnergyStorage[] neighborEnergy = new IEnergyStorage[6];
    private long neighborCapAt = Long.MIN_VALUE;

    private EwMode mode = EwMode.OFF;
    private boolean hasDesignate;
    private double desX, desY, desZ;
    private long designateShip;
    private long boundShip;
    private boolean hasCue;
    private float cueDeg;

    public EwPodBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.EW_POD_BE.get(), pos, state);
    }

    public EwMode mode() {
        return mode;
    }

    public int feStored() {
        return energy.getEnergyStored();
    }

    public void cycleMode() {
        setMode(mode.next());
    }

    public void setMode(EwMode next) {
        if (next == null) next = EwMode.OFF;
        if (next != EwMode.OFF && energy.getEnergyStored() < next.fePerTick()) {
            next = EwMode.OFF;
        }
        if (this.mode == next) return;
        this.mode = next;
        setChanged();
    }

    public void setDesignate(Vec3 pos, long shipId) {
        if (pos == null) {
            clearDesignate();
            return;
        }
        this.hasDesignate = true;
        this.desX = pos.x;
        this.desY = pos.y;
        this.desZ = pos.z;
        this.designateShip = shipId;
        setChanged();
    }

    public void setCue(double deg) {
        this.hasCue = true;
        this.cueDeg = (float) EwRwrSampler.wrapDeg(deg);
        setChanged();
    }

    public void clearDesignate() {
        this.hasDesignate = false;
        this.designateShip = 0;
        this.hasCue = false;
        setChanged();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, EwPodBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        be.serverTick(sl);
    }

    private void serverTick(ServerLevel sl) {
        pullEnergyFromNeighbors(sl);
        int need = mode.fePerTick();
        if (need > 0) {
            if (energy.getEnergyStored() < need) {
                mode = EwMode.OFF;
            } else {
                energy.extractEnergy(need, false);
            }
        }
        long ship = EwPodIndex.shipIdAt(sl, worldPosition);
        if (boundShip != 0 && boundShip != ship) {
            EwPodIndex.removePod(sl, boundShip, worldPosition);
        }
        boundShip = ship;
        if (ship == 0) return;
        Vec3 des = hasDesignate ? new Vec3(desX, desY, desZ) : Vec3.ZERO;
        EwPodIndex.upsert(sl, ship, worldPosition, mode, energy.getEnergyStored(), ENERGY_CAP,
                hasDesignate, des, designateShip, hasCue, cueDeg);
    }

    private void pullEnergyFromNeighbors(ServerLevel sl) {
        int room = energy.getMaxEnergyStored() - energy.getEnergyStored();
        if (room <= 0) return;
        if (neighborCapAt == Long.MIN_VALUE || sl.getGameTime() - neighborCapAt >= NEIGHBOR_REPROBE_TICKS) {
            recacheNeighbors(sl);
        }
        for (IEnergyStorage src : neighborEnergy) {
            room = energy.getMaxEnergyStored() - energy.getEnergyStored();
            if (room <= 0) return;
            if (src == null || !src.canExtract()) continue;
            int want = Math.min(ENERGY_MAX_IO, room);
            int sim = src.extractEnergy(want, true);
            if (sim <= 0) continue;
            int take = energy.receiveEnergy(sim, true);
            if (take <= 0) continue;
            int got = src.extractEnergy(take, false);
            if (got > 0) energy.receiveEnergy(got, false);
        }
    }

    private void recacheNeighbors(ServerLevel sl) {
        neighborCapAt = sl.getGameTime();
        for (Direction d : Direction.values()) {
            neighborEnergy[d.ordinal()] = null;
            BlockEntity be = ExistingBlockEntities.get(sl, worldPosition.relative(d));
            if (be == null) continue;
            be.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).ifPresent(cap -> neighborEnergy[d.ordinal()] = cap);
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl && boundShip != 0) {
            EwPodIndex.removePod(sl, boundShip, worldPosition);
        }
        super.setRemoved();
        energyOpt.invalidate();
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyOpt.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        energyOpt = LazyOptional.of(() -> insertOnly);
    }

    @NotNull
    @Override
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) return energyOpt.cast();
        return super.getCapability(cap, side);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("fe", energy.getEnergyStored());
        tag.putByte("mode", (byte) mode.ordinal());
        tag.putBoolean("des", hasDesignate);
        tag.putDouble("dx", desX);
        tag.putDouble("dy", desY);
        tag.putDouble("dz", desZ);
        tag.putLong("ds", designateShip);
        tag.putBoolean("cue", hasCue);
        tag.putFloat("cueDeg", cueDeg);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        energy.setStored(tag.getInt("fe"));
        mode = EwMode.byOrd(tag.getByte("mode"));
        hasDesignate = tag.getBoolean("des");
        desX = tag.getDouble("dx");
        desY = tag.getDouble("dy");
        desZ = tag.getDouble("dz");
        designateShip = tag.getLong("ds");
        hasCue = tag.getBoolean("cue");
        cueDeg = tag.getFloat("cueDeg");
    }
}
