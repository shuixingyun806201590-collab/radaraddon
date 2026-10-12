package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.MissileFuelerCell;
import com.yourname.radaraddon.network.MissileFuelerSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import com.yourname.radaraddon.energy.InsertOnlyEnergy;
import com.yourname.radaraddon.energy.RadarFeBuffer;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 垂发 / 弹道注油机：柴油或汽油即可加注。邻接通电时速率加倍，没电也能加。
 * 同一时间只锁一发。查找在 {@link MissileFuelerWalk}，不调用 {@code getBlockEntity}。
 */
public class MissileFuelerBlockEntity extends BlockEntity {

    public static final int ENERGY_CAP = 32_000;
    public static final int ENERGY_PER_TICK = 256;
    /** CCA 交流发电机默认 max output 5000 FE/t；要盖过其单次 push/我们主动抽。 */
    public static final int ENERGY_MAX_IO = 8192;
    public static final int FLUID_CAP = 8_000;
    public static final int SCAN_INTERVAL = 40;
    /** 附近没有垂发时不要每 tick 全图扫。 */
    public static final int EMPTY_SCAN_INTERVAL = 80;
    public static final int MAX_CELLS = 48;
    /** 陆地/岸基扫描半径（格） */
    public static final int LAND_SCAN_RANGE = 96;
    private static final int NEIGHBOR_REPROBE_TICKS = 20;
    public static final int MILLI_PER_TICK = 167;
    public static final int MB_PER_PCT = 80;
    private static final int NEIGHBOR_PULL_MB = 250;
    private static final TagKey<Fluid>[] FUEL_TAGS = fuelTags();

    private static final Map<Integer, Set<BlockPos>> INDEX = new ConcurrentHashMap<>();

    private final RadarFeBuffer energy = new RadarFeBuffer(ENERGY_CAP, ENERGY_MAX_IO, ENERGY_CAP, this::setChanged);
    /** 对外只收不抽；加速费走 energy.extractEnergy。 */
    private final IEnergyStorage insertOnly = new InsertOnlyEnergy(energy);
    private final FluidTank tank = new MissileFuelerTank(this);
    private final ItemStackHandler items = new MissileFuelerItemHandler(this);
    private LazyOptional<IEnergyStorage> energyOpt = LazyOptional.of(() -> insertOnly);
    private LazyOptional<IFluidHandler> fluidOpt = LazyOptional.of(() -> tank);
    private LazyOptional<ItemStackHandler> itemOpt = LazyOptional.of(() -> items);

    private final Map<Long, Integer> targets = new ConcurrentHashMap<>();
    private final IEnergyStorage[] neighborEnergy = new IEnergyStorage[6];
    private final IFluidHandler[] neighborFluid = new IFluidHandler[6];
    private final MissileFuelerWalk walk = new MissileFuelerWalk();
    private long neighborCapAt = Long.MIN_VALUE;
    private long energyInAt = Long.MIN_VALUE;
    private BlockPos filling = null;
    private long cuedCell = Long.MIN_VALUE;
    private boolean linkPowered;
    private int lastAdd;
    private int rateCapMilli = MILLI_PER_TICK;
    private int etaOne = -2;
    private int etaAll = -2;

    public MissileFuelerBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.MISSILE_FUELER_BE.get(), pos, state);
    }

    @SuppressWarnings("unchecked")
    private static TagKey<Fluid>[] fuelTags() {
        String[] names = {
                "diesel", "gasoline", "petrol", "biodiesel", "ethanol", "kerosene", "fuel"
        };
        TagKey<Fluid>[] tags = new TagKey[names.length * 2];
        int i = 0;
        for (String n : names) {
            tags[i++] = TagKey.create(Registries.FLUID, new ResourceLocation("forge", n));
            tags[i++] = TagKey.create(Registries.FLUID, new ResourceLocation("c", n));
        }
        return tags;
    }

    public static boolean isFuelFluid(FluidStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Fluid fluid = stack.getFluid();
        for (TagKey<Fluid> tag : FUEL_TAGS) {
            if (fluid.is(tag)) return true;
        }
        ResourceLocation id = ForgeRegistries.FLUIDS.getKey(fluid);
        if (id == null) return false;
        String path = id.getPath();
        return path.contains("diesel") || path.contains("gasoline") || path.contains("petrol")
                || path.contains("biodiesel") || path.contains("kerosene") || path.contains("ethanol")
                || path.contains("naphtha") || path.contains("plant_oil") || path.contains("plantoil")
                || path.contains("crude_oil") || path.contains("crudeoil");
    }

    public FluidTank tank() {
        return tank;
    }

    public boolean tryFluidItem(Player player, net.minecraft.world.InteractionHand hand) {
        if (player == null || hand == null) return false;
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) return false;
        var moved = FluidUtil.interactWithFluidHandler(player, hand, tank);
        if (moved) setChanged();
        return moved;
    }

    static boolean fluidFromItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return FluidUtil.getFluidContained(stack).filter(MissileFuelerBlockEntity::isFuelFluid).isPresent();
    }

    /**
     * 船上：同船注油机优先。陆地 / 火控被附近大船 AABB 误认时：96 格内的世界格注油机也算。
     */
    @Nullable
    public static BlockPos findOnShip(ServerLevel sl, BlockPos near) {
        if (sl == null || near == null) return null;
        Set<BlockPos> set = INDEX.get(System.identityHashCode(sl));
        if (set == null || set.isEmpty()) return null;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, near);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        double landMax = (double) LAND_SCAN_RANGE * (double) LAND_SCAN_RANGE;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : set) {
            if (!sl.isLoaded(p)) continue;
            Object at = VS2ReflectionHelper.getShipManagingPos(sl, p);
            long atId = at != null ? VS2ReflectionHelper.getShipId(at) : 0L;
            double d = p.distSqr(near);
            boolean sameShip = shipId != 0L && atId == shipId;
            // 火控或注油机被附近大船 AABB 误认时，atId/shipId 可能非 0；96 格内仍算岸基。
            boolean landNear = d <= landMax && (atId == 0L || shipId == 0L);
            if (!sameShip && !landNear) continue;
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    public static void clearLevel(Level level) {
        if (level != null) INDEX.remove(System.identityHashCode(level));
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        long t = sl.getGameTime();
        walk.tick(sl, worldPosition, targets);
        pullEnergyFromNeighbors(sl);
        if ((t % 5L) == 0L) {
            drainBucketSlot();
            pullFluidFromNeighbors(sl);
        }
        boolean recent = energyInAt != Long.MIN_VALUE && t - energyInAt <= 20L;
        linkPowered = recent || neighborHasEnergy();
        rateCapMilli = linkPowered ? MILLI_PER_TICK * 2 : MILLI_PER_TICK;
        filling = null;
        lastAdd = pour(sl);
        if (filling != null && filling.asLong() != cuedCell) {
            cuedCell = filling.asLong();
            cueOnce(sl, filling);
        }
        int pace = lastAdd > 0 ? lastAdd : (tank.getFluidAmount() > 0 ? rateCapMilli : 0);
        int remain = walk.lockRemain();
        if (!walk.hasLock()) {
            etaOne = -2;
        } else if (pace <= 0) {
            etaOne = -1;
        } else {
            etaOne = (remain + pace - 1) / pace;
        }
        int def = walk.deficitMilli();
        if (def <= 0) {
            etaAll = 0;
        } else if (pace <= 0) {
            etaAll = -1;
        } else {
            etaAll = (def + pace - 1) / pace;
        }
        if ((t & 63L) == 0L) {
            walk.retainTargets(targets);
        }
    }

    private int pour(ServerLevel sl) {
        if (!walk.hasLock()) return 0;
        BlockPos pos = walk.lockPos();
        if (pos == null) return 0;
        int remain = walk.lockRemain();
        if (remain <= 0 || tank.getFluidAmount() <= 0) return 0;
        int add = Math.min(rateCapMilli, remain);
        int mb = Math.max(1, (add * MB_PER_PCT + 999) / 1000);
        if (tank.getFluidAmount() < mb) {
            add = Math.max(1, tank.getFluidAmount() * 1000 / MB_PER_PCT);
            mb = tank.getFluidAmount();
        }
        if (add <= 0 || mb <= 0) return 0;
        int tgt = targetOf(pos);
        BlockEntity be = ExistingBlockEntities.get(sl, pos);
        boolean ok = MunitionLoad.pourInto(be, add, tgt);
        if (!ok) {
            int cur = 0;
            if (be instanceof OrdinanceTankBlockEntity ord) {
                cur = ord.milli();
            } else if (be != null) {
                CompoundTag data = be.getPersistentData();
                if (data.contains(MunitionLoad.VLS_MILLI) || data.contains(MunitionLoad.VLS_HAS)) {
                    cur = Mth.clamp(data.getInt(MunitionLoad.VLS_MILLI), 0, MunitionLoad.FUEL_MILLI_MAX);
                }
            }
            walk.noteMilli(pos.asLong(), cur);
            return 0;
        }
        if (linkPowered && energy.getEnergyStored() >= ENERGY_PER_TICK) {
            energy.extractEnergy(ENERGY_PER_TICK, false);
        }
        tank.drain(mb, IFluidHandler.FluidAction.EXECUTE);
        filling = pos.immutable();
        int now;
        if (be instanceof OrdinanceTankBlockEntity ord) {
            now = ord.milli();
        } else {
            CompoundTag data = be.getPersistentData();
            now = Mth.clamp(data.getInt(MunitionLoad.VLS_MILLI), 0, MunitionLoad.FUEL_MILLI_MAX);
        }
        walk.noteMilli(pos.asLong(), now);
        setChanged();
        return add;
    }

    private void cueOnce(ServerLevel sl, BlockPos cell) {
        Vec3 at = dripAt(sl, cell);
        sl.sendParticles(ParticleTypes.FALLING_HONEY, at.x, at.y + 0.9, at.z, 5, 0.1, 0.25, 0.1, 0.0);
        sl.sendParticles(ParticleTypes.GLOW, at.x, at.y + 0.4, at.z, 3, 0.12, 0.2, 0.12, 0.01);
        if (linkPowered) {
            Vec3 home = dripAt(sl, worldPosition);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, home.x, home.y + 0.5, home.z, 3, 0.18, 0.12, 0.18, 0.01);
        }
        sl.playSound(null, BlockPos.containing(at), SoundEvents.HONEY_BLOCK_SLIDE,
                SoundSource.BLOCKS, 0.4F, 1.2F);
    }

    private static Vec3 dripAt(ServerLevel sl, BlockPos cell) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, cell);
        if (ship != null) {
            Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship,
                    cell.getX() + 0.5, cell.getY() + 0.85, cell.getZ() + 0.5);
            if (world != null) return world;
        }
        return new Vec3(cell.getX() + 0.5, cell.getY() + 0.85, cell.getZ() + 0.5);
    }

    private boolean neighborHasEnergy() {
        for (IEnergyStorage src : neighborEnergy) {
            if (src != null && src.getEnergyStored() > 0) return true;
        }
        return false;
    }

    private void drainBucketSlot() {
        ItemStack in = items.getStackInSlot(0);
        if (in.isEmpty()) return;
        var result = FluidUtil.tryEmptyContainer(in, tank, tank.getSpace(), null, true);
        if (result.isSuccess()) {
            items.setStackInSlot(0, result.getResult());
            setChanged();
        }
    }

    /**
     * CCA 交流发电机只在自己 firstTick 缓存邻居 FE；后放的注油机永远吃不到它的 push。
     * 隔一段时间缓存邻接能力，只读已有 BE，不 {@code getBlockEntity}。
     */
    private void recacheNeighbors(ServerLevel sl) {
        for (Direction d : Direction.values()) {
            int i = d.ordinal();
            neighborEnergy[i] = null;
            neighborFluid[i] = null;
            BlockEntity n = ExistingBlockEntities.get(sl, worldPosition.relative(d));
            if (n == null || n instanceof MissileFuelerBlockEntity) continue;
            IEnergyStorage es = n.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).orElse(null);
            if (es == null) {
                es = n.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
            }
            if (es != null && es.canExtract()) {
                neighborEnergy[i] = es;
            }
            IFluidHandler fh = n.getCapability(ForgeCapabilities.FLUID_HANDLER, d.getOpposite()).orElse(null);
            if (fh != null) {
                neighborFluid[i] = fh;
            }
        }
        neighborCapAt = sl.getGameTime();
    }

    private void pullEnergyFromNeighbors(ServerLevel sl) {
        if (neighborCapAt == Long.MIN_VALUE || sl.getGameTime() - neighborCapAt >= NEIGHBOR_REPROBE_TICKS) {
            recacheNeighbors(sl);
        }
        int room = energy.getMaxEnergyStored() - energy.getEnergyStored();
        if (room <= 0) return;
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
            if (got > 0) {
                energy.receiveEnergy(got, false);
                energyInAt = sl.getGameTime();
            }
        }
    }

    private void pullFluidFromNeighbors(ServerLevel sl) {
        int space = tank.getSpace();
        if (space <= 0) return;
        if (neighborCapAt == Long.MIN_VALUE || sl.getGameTime() - neighborCapAt >= NEIGHBOR_REPROBE_TICKS) {
            recacheNeighbors(sl);
        }
        for (IFluidHandler h : neighborFluid) {
            if (h == null || tank.getSpace() <= 0) continue;
            FluidStack sim = h.drain(Math.min(NEIGHBOR_PULL_MB, tank.getSpace()), IFluidHandler.FluidAction.SIMULATE);
            if (!isFuelFluid(sim)) continue;
            FluidStack got = h.drain(Math.min(NEIGHBOR_PULL_MB, tank.getSpace()), IFluidHandler.FluidAction.EXECUTE);
            if (got.isEmpty()) continue;
            tank.fill(got, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    public void syncTo(ServerPlayer sp) {
        if (sp == null) return;
        List<MissileFuelerCell> out = new ArrayList<>();
        walk.copyWindow(out);
        String fluidName = "";
        if (!tank.getFluid().isEmpty()) {
            ResourceLocation id = ForgeRegistries.FLUIDS.getKey(tank.getFluid().getFluid());
            fluidName = id != null ? id.toString() : "";
        }
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> sp),
                new MissileFuelerSyncPacket(worldPosition, energy.getEnergyStored(), ENERGY_CAP,
                        tank.getFluidAmount(), FLUID_CAP, fluidName, out,
                        linkPowered, lastAdd, rateCapMilli, etaOne, etaAll, walk.lapped(), walk.ballistic()));
    }

    public void setTarget(BlockPos pos, int pct) {
        if (pos == null) return;
        targets.put(pos.asLong(), Mth.clamp(pct, 0, 100));
        setChanged();
    }

    public void setAllTargets(int pct) {
        walk.retargetAll(targets, pct);
        setChanged();
    }

    public int targetOf(BlockPos pos) {
        if (pos == null) return 100;
        return Mth.clamp(targets.getOrDefault(pos.asLong(), 100), 0, 100);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            INDEX.computeIfAbsent(System.identityHashCode(level), k -> ConcurrentHashMap.newKeySet())
                    .add(worldPosition.immutable());
        }
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            Set<BlockPos> set = INDEX.get(System.identityHashCode(level));
            if (set != null) set.remove(worldPosition);
        }
        super.setRemoved();
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyOpt.invalidate();
        fluidOpt.invalidate();
        itemOpt.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        energyOpt = LazyOptional.of(() -> insertOnly);
        fluidOpt = LazyOptional.of(() -> tank);
        itemOpt = LazyOptional.of(() -> items);
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) {
            if (!energyOpt.isPresent()) energyOpt = LazyOptional.of(() -> insertOnly);
            return energyOpt.cast();
        }
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            if (!fluidOpt.isPresent()) fluidOpt = LazyOptional.of(() -> tank);
            return fluidOpt.cast();
        }
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            if (!itemOpt.isPresent()) itemOpt = LazyOptional.of(() -> items);
            return itemOpt.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("fe", energy.getEnergyStored());
        tag.put("fluid", tank.writeToNBT(new CompoundTag()));
        tag.put("inv", items.serializeNBT());
        ListTag list = new ListTag();
        for (Map.Entry<Long, Integer> e : targets.entrySet()) {
            CompoundTag row = new CompoundTag();
            row.putLong("p", e.getKey());
            row.putInt("t", e.getValue());
            list.add(row);
        }
        tag.put("tgts", list);
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        energy.setStored(tag.getInt("fe"));
        if (tag.contains("fluid")) tank.readFromNBT(tag.getCompound("fluid"));
        if (tag.contains("inv")) items.deserializeNBT(tag.getCompound("inv"));
        targets.clear();
        ListTag list = tag.getList("tgts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag row = list.getCompound(i);
            targets.put(row.getLong("p"), Mth.clamp(row.getInt("t"), 0, 100));
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }
}
