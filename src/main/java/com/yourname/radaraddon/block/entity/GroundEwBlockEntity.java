package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.energy.InsertOnlyEnergy;
import com.yourname.radaraddon.energy.RadarFeBuffer;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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

public class GroundEwBlockEntity extends BlockEntity {
    public static final int ENERGY_CAP = 320_000;
    public static final int ENERGY_MAX_IO = 2000;
    public static final int FE_PER_TICK = 180;
    private static final int NEIGHBOR_REPROBE_TICKS = 20;

    private final RadarFeBuffer energy = new RadarFeBuffer(ENERGY_CAP, ENERGY_MAX_IO, ENERGY_CAP, this::setChanged);
    private final IEnergyStorage insertOnly = new InsertOnlyEnergy(energy);
    private LazyOptional<IEnergyStorage> energyOpt = LazyOptional.of(() -> insertOnly);
    private final IEnergyStorage[] neighborEnergy = new IEnergyStorage[6];
    private long neighborCapAt = Long.MIN_VALUE;

    private boolean on;
    private int iffCode;
    private boolean live;

    public GroundEwBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.GROUND_EW_BE.get(), pos, state);
    }

    public boolean on() {
        return on;
    }

    public boolean radiating() {
        return live;
    }

    public int iffCode() {
        return iffCode;
    }

    public int feStored() {
        return energy.getEnergyStored();
    }

    public void setIffCode(int code) {
        this.iffCode = IffRegistry.clamp(code);
        setChanged();
        sync();
    }

    public void toggle() {
        setOn(!on);
    }

    public void setOn(boolean next) {
        if (next && energy.getEnergyStored() < FE_PER_TICK) {
            next = false;
        }
        if (this.on == next) return;
        this.on = next;
        this.live = next && energy.getEnergyStored() >= FE_PER_TICK;
        setChanged();
        sync();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, GroundEwBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        be.serverTick(sl);
    }

    private void serverTick(ServerLevel sl) {
        pullEnergyFromNeighbors(sl);
        boolean radiate = on && energy.getEnergyStored() >= FE_PER_TICK;
        if (on && !radiate) {
            on = false;
            setChanged();
            sync();
        }
        if (radiate) {
            energy.extractEnergy(FE_PER_TICK, false);
        }
        live = radiate;
        long ship = 0L;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object s = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (s != null) ship = VS2ReflectionHelper.getShipId(s);
        }
        if (radiate) {
            Vec3 world = VsShipCache.getBlockWorldPos(sl, worldPosition);
            GroundEwIndex.upsert(sl, worldPosition, world, iffCode, ship);
            RadiatingEmitterIndex.upsert(sl, worldPosition, ship, RadiatingEmitterKind.JAMMER, true);
            if (sl.getGameTime() % 20L == 0L) sync();
        } else {
            GroundEwIndex.remove(sl, worldPosition);
            RadiatingEmitterIndex.upsert(sl, worldPosition, ship, RadiatingEmitterKind.JAMMER, false);
        }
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

    private void sync() {
        if (level instanceof ServerLevel sl) {
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            GroundEwIndex.remove(sl, worldPosition);
            RadiatingEmitterIndex.remove(sl, worldPosition);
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
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) load(tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("fe", energy.getEnergyStored());
        tag.putBoolean("on", on);
        tag.putInt("iff", iffCode);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        energy.setStored(tag.getInt("fe"));
        on = tag.getBoolean("on");
        iffCode = IffRegistry.clamp(tag.getInt("iff"));
        live = on && energy.getEnergyStored() >= FE_PER_TICK;
    }
}
