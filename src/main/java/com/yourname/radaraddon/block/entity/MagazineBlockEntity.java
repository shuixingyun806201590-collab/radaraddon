package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.MagazineBlock;
import com.yourname.radaraddon.magazine.MagazineAmmoFilter;
import com.yourname.radaraddon.magazine.MagazineAutoFeed;
import com.yourname.radaraddon.magazine.MagazineConfig;
import com.yourname.radaraddon.magazine.MagazineCookoff;
import com.yourname.radaraddon.magazine.MagazineZone;
import com.yourname.radaraddon.magazine.MagazineZones;
import com.yourname.radaraddon.magazine.MagazineReadyRack;
import com.yourname.radaraddon.magazine.MagazineCookoffStage;
import com.yourname.radaraddon.magazine.MagazineDiagLog;
import com.yourname.radaraddon.magazine.MagazineHitIndex;
import com.yourname.radaraddon.magazine.MagazineSideMap;
import com.yourname.radaraddon.magazine.MagazineStackNbt;
import com.yourname.radaraddon.magazine.MagazineStructure;
import com.yourname.radaraddon.menu.MagazineMenu;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 弹药库方块实体。
 * <ul>
 *   <li>连通结构中坐标最小者 = 控制器，持有库存</li>
 *   <li>库存用 ItemStackHandler 整栈存取，完整保留 NBT</li>
 * </ul>
 */
public class MagazineBlockEntity extends BlockEntity implements MenuProvider {

    private java.util.UUID zoneId;
    private BlockPos controllerPos;
    private int volume = 1;
    /** 热量 0–{@link MagazineConfig#HEAT_MAX}。字段名沿用旧 NBT 的 Hp。 */
    private int heat;
    private boolean formed;
    private final List<BlockPos> members = new ArrayList<>();

    private final ItemStackHandler items = new ItemStackHandler(MagazineConfig.SLOT_COUNT) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return formed && isController() && MagazineAmmoFilter.isAllowed(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return MagazineConfig.stackLimitForVolume(Math.max(1, volume));
        }

        /** 忽略物品自身 maxStackSize，按库容堆叠；合并仍要求同物品+同 NBT */
        @Override
        protected int getStackLimit(int slot, @NotNull ItemStack stack) {
            return getSlotLimit(slot);
        }

        @Override
        @NotNull
        public ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            // 父类 insertItem 会 copy 栈并保留 tag（引信 / Power 等）
            return super.insertItem(slot, stack, simulate);
        }

        @Override
        public CompoundTag serializeNBT() {
            return MagazineStackNbt.writeCounts(this, super.serializeNBT());
        }

        @Override
        public void deserializeNBT(CompoundTag nbt) {
            super.deserializeNBT(nbt);
            MagazineStackNbt.readCounts(this, nbt);
        }
    };

    /** 对外能力始终指向 getItems()：成区后是弹药区共享库存，未成区才是本格旧库存。 */
    private final MagazineItemView itemView = new MagazineItemView(this);
    private LazyOptional<IItemHandler> itemCap = LazyOptional.of(() -> itemView);

    /** 本库负责的炮架冷却（造船坐标 → 剩余 tick） */
    private final Map<BlockPos, Integer> mountCooldown = new HashMap<>();

    private boolean cooking;
    private int cookingTicks;
    private boolean detonated;

    /** 客户端 SIDE 缓存 */
    private MagazineSideMap.MapData cachedSide = MagazineSideMap.MapData.empty();

    public MagazineBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AMMO_MAGAZINE_BE.get(), pos, state);
        this.controllerPos = pos.immutable();
    }

    public java.util.UUID zoneId() {
        return zoneId;
    }

    public MagazineZone zone() {
        return MagazineZones.get(zoneId);
    }

    public void attachZone(java.util.UUID id) {
        if (id != null && !id.equals(this.zoneId)) {
            itemCap.invalidate();
            itemCap = LazyOptional.of(() -> itemView);
        }
        this.zoneId = id;
        this.controllerPos = worldPosition.immutable();
        this.formed = true;
    }

    public void applyZoneSnap(java.util.UUID id, CompoundTag snap) {
        attachZone(id);
        setChanged();
        syncToClient();
    }

    public boolean isController() {
        return true;
    }

    public BlockPos getControllerPos() {
        return controllerPos == null ? worldPosition : controllerPos;
    }

    @Nullable
    public MagazineBlockEntity getController() {
        if (level == null) return null;
        if (isController()) return this;
        BlockEntity be = ExistingBlockEntities.get(level, getControllerPos());
        return be instanceof MagazineBlockEntity m ? m : null;
    }

    public int getVolume() {
        MagazineZone z = zone();
        return z == null ? Math.max(1, volume) : z.volume();
    }

    public int getHeat() {
        MagazineZone z = zone();
        if (z == null || z.maxHp <= 0) return heat;
        return (int) Math.round(100.0 * (1.0 - (double) z.hp / (double) z.maxHp));
    }

    public void setHeat(int value) {
        if (!isController()) {
            MagazineBlockEntity c = getController();
            if (c != null) c.setHeat(value);
            return;
        }
        heat = Math.max(0, Math.min(MagazineConfig.HEAT_MAX, value));
        setChanged();
        syncToClient();
    }

    public void addHeat(int amount, String reason) {
        applyDamage(amount, reason);
    }

    /** 兼容界面和诊断：返回剩余“完好度”。 */
    public int getHp() {
        MagazineZone z = zone();
        return z == null ? hpSafe() : z.hp;
    }

    public int getMaxHp() {
        MagazineZone z = zone();
        return z == null ? MagazineConfig.HP_PER_BLOCK : z.maxHp;
    }

    private int hpSafe() {
        return MagazineConfig.HP_PER_BLOCK;
    }

    public boolean isFormed() {
        return zone() != null || formed;
    }

    public ItemStackHandler getItems() {
        MagazineZone z = zone();
        return z == null ? items : z.items;
    }

    public int getMountCooldown(BlockPos mountPos) {
        return mountCooldown.getOrDefault(mountPos, 0);
    }

    public void setMountCooldown(BlockPos mountPos, int ticks) {
        if (ticks <= 0) mountCooldown.remove(mountPos);
        else mountCooldown.put(mountPos.immutable(), ticks);
    }

    public List<BlockPos> copyMembers() {
        MagazineZone z = zone();
        if (z == null || z.members.isEmpty()) return List.of(worldPosition.immutable());
        return List.copyOf(z.members);
    }

    public boolean isCooking() {
        MagazineBlockEntity c = getController();
        return c != null && c.cooking;
    }

    public int getCookingTicks() {
        MagazineBlockEntity c = getController();
        return c == null ? 0 : c.cookingTicks;
    }

    public boolean isDetonated() {
        MagazineBlockEntity c = getController();
        MagazineZone z = zone();
        return z != null && z.detonated;
    }

    public MagazineCookoffStage getCookoffStage() {
        MagazineBlockEntity c = getController();
        if (c == null) return MagazineCookoffStage.INTACT;
        return MagazineCookoffStage.fromHeat(c.heat, c.cooking, c.detonated);
    }

    public MagazineSideMap.MapData getSideMap() {
        MagazineBlockEntity c = getController();
        if (c == null) return MagazineSideMap.MapData.empty();
        return c.cachedSide != null ? c.cachedSide : MagazineSideMap.MapData.empty();
    }

    public void beginCooking() {
        if (!isController() || detonated) return;
        cooking = true;
        cookingTicks = 0;
        syncToClient();
    }

    public void tickCooking() {
        if (!isController()) return;
        cookingTicks++;
    }

    public void cancelCooking() {
        cooking = false;
        cookingTicks = 0;
        syncToClient();
    }

    public void markDetonated() {
        detonated = true;
        cooking = false;
        syncToClient();
    }

    /**
     * 叠加热量。炮弹直击在引信中立刻殉爆。空库只积热到浇灭线，不炸。
     * @return 结构是否还在
     */
    public boolean applyDamage(int amount, String reason) {
        MagazineZone z = zone();
        if (z == null || z.detonated || amount <= 0) return z == null || !z.detonated;
        String r = reason == null ? "" : reason.toLowerCase();
        if (r.contains("explosion") || r.contains("he_") || r.contains("shrapnel") || r.contains("fluid_shell")) {
            z.onBlast();
        } else {
            z.onApBrokeBlock();
        }
        setChanged();
        return !z.detonated;
    }

    private int countStored() {
        int n = 0;
        for (int i = 0; i < items.getSlots(); i++) {
            n += items.getStackInSlot(i).getCount();
        }
        return n;
    }

    public void rebuildSideMap() {
        float cool = 1f - (float) heat / (float) MagazineConfig.HEAT_MAX;
        cachedSide = MagazineSideMap.build(members.isEmpty() ? List.of(worldPosition) : members, cool);
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, 3);
        }
    }

    public void serverTick() {
        if (!isController()) return;
        if (level instanceof ServerLevel sl) {
            MagazineHitIndex.touch(sl, this);
        }
        // 清理过期冷却键
        if (!mountCooldown.isEmpty() && level != null && (level.getGameTime() & 31L) == 0L) {
            Iterator<Map.Entry<BlockPos, Integer>> it = mountCooldown.entrySet().iterator();
            while (it.hasNext()) {
                if (it.next().getValue() <= 0) it.remove();
            }
        }
        if (level != null && (level.getGameTime() & 31L) == 0L) {
            for (BlockPos p : members) {
                MagazineBlock.syncLargeProperty(level, p, volume);
            }
        }
        if (level instanceof ServerLevel sl) {
            if (zone() == null) MagazineZones.onPlaced(sl, worldPosition);
            MagazineZone z = zone();
            if (z != null) {
                migrateLegacyItems(z);
                z.refreshFire(sl);
                z.tick(sl, worldPosition);
                if (!z.pendingDrop.isEmpty() && z.lastTick == sl.getGameTime()) {
                    for (ItemStack s : new java.util.ArrayList<>(z.pendingDrop)) {
                        if (!s.isEmpty()) {
                            Containers.dropItemStack(sl, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), s);
                        }
                    }
                    z.pendingDrop.clear();
                }
            }
        }
    }

    /** 成区后本格旧库存不再显示/供弹；把残留（旧版本漏斗塞进来的）并入弹药区，放不下的走掉落。 */
    private void migrateLegacyItems(MagazineZone z) {
        boolean moved = false;
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (s.isEmpty()) continue;
            ItemStack left = s.copy();
            for (int j = 0; j < z.activeSlots() && !left.isEmpty(); j++) {
                left = z.items.insertItem(j, left, false);
            }
            if (!left.isEmpty()) z.pendingDrop.add(left);
            items.setStackInSlot(i, ItemStack.EMPTY);
            moved = true;
        }
        if (moved) {
            z.dirty = true;
            setChanged();
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl && isController()) {
            MagazineHitIndex.remove(sl, worldPosition);
        }
        super.setRemoved();
    }

    public void reform(Level level) {
        if (level instanceof ServerLevel sl) {
            MagazineZones.onPlaced(sl, worldPosition);
        }
    }

    private void dissolveLocal() {
        formed = false;
        members.clear();
        volume = 1;
    }

    private void applyForm(MagazineStructure.FormResult r) {
        if (level == null) return;
        BlockPos master = r.controller();
        // 合并：若旧控制器库存需迁到新控制器
        MagazineBlockEntity newMasterBe = null;
        if (level.getBlockEntity(master) instanceof MagazineBlockEntity m) {
            newMasterBe = m;
        }
        if (newMasterBe == null) return;

        int newVolume = r.volume();
        int keptHeat = newMasterBe.heat;
        Set<BlockPos> seenControllers = new HashSet<>();
        for (BlockPos p : r.members()) {
            if (!(level.getBlockEntity(p) instanceof MagazineBlockEntity be)) continue;
            if (!seenControllers.add(be.getControllerPos().immutable())) continue;
            MagazineBlockEntity c = be.getController();
            if (c != null) keptHeat = Math.max(keptHeat, c.heat);
        }

        int prevVol = newMasterBe.volume;
        BlockPos prevController = newMasterBe.controllerPos;
        boolean structureChanged = prevVol != newVolume
                || prevController == null
                || !prevController.equals(master)
                || !newMasterBe.formed;

        newMasterBe.formed = true;
        // 所有成员库存并入新主库（整栈 copy，保留 NBT）
        for (BlockPos p : r.members()) {
            if (p.equals(master)) continue;
            if (!(level.getBlockEntity(p) instanceof MagazineBlockEntity be)) continue;
            mergeInventory(be.items, newMasterBe.items);
            for (int i = 0; i < be.items.getSlots(); i++) {
                be.items.setStackInSlot(i, ItemStack.EMPTY);
            }
        }

        for (BlockPos p : r.members()) {
            if (!(level.getBlockEntity(p) instanceof MagazineBlockEntity be)) continue;
            be.controllerPos = master.immutable();
            be.formed = true;
            be.members.clear();
            be.members.addAll(r.members());
            be.volume = newVolume;
            be.heat = keptHeat;
            if (be.isController()) {
                if (be.cooking && be.heat < MagazineConfig.HEAT_VENT_CANCEL) {
                    be.cancelCooking();
                }
                be.rebuildSideMap();
                if (structureChanged && be.level instanceof ServerLevel sl) {
                    MagazineDiagLog.event(sl, "FORM",
                            "controller=" + master + " vol=" + newVolume
                                    + " size=" + r.sizeX() + "x" + r.sizeY() + "x" + r.sizeZ()
                                    + " heat=" + be.heat);
                }
            }
            be.setChanged();
            be.level.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), 3);
            MagazineBlock.syncLargeProperty(be.level, p, newVolume);
        }
    }

    /** 将 from 中栈并入 to，整栈 copy，保留 NBT */
    private static void mergeInventory(ItemStackHandler from, ItemStackHandler to) {
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack stack = from.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            ItemStack remain = stack.copy();
            for (int j = 0; j < to.getSlots() && !remain.isEmpty(); j++) {
                remain = to.insertItem(j, remain, false);
            }
            from.setStackInSlot(i, remain);
        }
    }

    public void dropAllAndClear() {
        if (level == null || level.isClientSide) return;
        MagazineBlockEntity c = getController();
        if (c == null || !c.isController()) return;
        for (int i = 0; i < c.items.getSlots(); i++) {
            ItemStack s = c.items.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), s.copy());
                c.items.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        MagazineZone zone = c.zone();
        if (zone != null) {
            for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
                ItemStack s = zone.rack.shells.getStackInSlot(i);
                if (!s.isEmpty()) {
                    Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), s.copy());
                }
            }
            zone.rack.clear();
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.radaraddon.ammo_magazine");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        MagazineBlockEntity c = getController();
        if (c == null) return null;
        return new MagazineMenu(id, inv, c.worldPosition);
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            MagazineBlockEntity c = getController();
            if (c != null) {
                return c.itemCap.cast();
            }
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        itemCap.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        itemCap = LazyOptional.of(() -> itemView);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (zoneId != null) tag.putUUID("ZoneId", zoneId);
        MagazineZone z = zone();
        if (z != null) tag.put("Zone", z.save());
        tag.put("Items", items.serializeNBT());
        tag.putBoolean("Formed", formed);
        tag.putInt("Volume", volume);
        tag.putInt("Heat", heat);
        tag.putInt("Hp", MagazineConfig.HEAT_MAX - heat);
        tag.putBoolean("Cooking", cooking);
        tag.putInt("CookingTicks", cookingTicks);
        tag.putBoolean("Detonated", detonated);
        if (controllerPos != null) {
            tag.put("Controller", NbtUtils.writeBlockPos(controllerPos));
        }
        ListTag mem = new ListTag();
        for (BlockPos p : members) {
            mem.add(NbtUtils.writeBlockPos(p));
        }
        tag.put("Members", mem);
        if (cachedSide != null && cachedSide.bits() != null) {
            tag.putByteArray("SideBits", cachedSide.bits());
            tag.putByteArray("SideHeat", cachedSide.heat());
            tag.putInt("SideW", cachedSide.w());
            tag.putInt("SideH", cachedSide.h());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.hasUUID("ZoneId")) {
            java.util.UUID tagged = tag.getUUID("ZoneId");
            MagazineZone resolved = MagazineZones.resolveLoad(tagged, worldPosition);
            if (resolved != null) {
                this.zoneId = resolved.id;
            } else {
                zoneId = tagged;
                if (tag.contains("Zone") && MagazineZones.get(zoneId) == null) {
                    MagazineZone z = new MagazineZone(zoneId);
                    z.loadBody(tag.getCompound("Zone"));
                    MagazineZones.adopt(z);
                }
            }
            if (level != null && level.isClientSide && tag.contains("Zone")
                    && zoneId != null && zoneId.equals(tagged)) {
                MagazineZone live = MagazineZones.get(zoneId);
                if (live != null) {
                    CompoundTag zoneTag = tag.getCompound("Zone");
                    live.readPresentation(zoneTag);
                    if (net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() == null) {
                        live.readBinds(zoneTag);
                    }
                }
            }
            // 成区后的旧库存残留先读回本格，首个服务端 tick 再并入弹药区（加载时弹药区可能还没就绪）。
            if (tag.contains("Items")) items.deserializeNBT(tag.getCompound("Items"));
        } else if (tag.contains("Items")) {
            items.deserializeNBT(tag.getCompound("Items"));
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack s = items.getStackInSlot(i);
                if (!s.isEmpty()) {
                    MagazineZone hold = zone();
                    if (hold == null) {
                        hold = MagazineZones.createFresh();
                        attachZone(hold.id);
                    }
                    hold.pendingDrop.add(s.copy());
                    items.setStackInSlot(i, ItemStack.EMPTY);
                }
            }
        }
        formed = tag.getBoolean("Formed");
        volume = Math.max(1, tag.getInt("Volume"));
        if (tag.contains("Heat")) {
            heat = tag.getInt("Heat");
        } else if (tag.contains("Hp") && tag.contains("MaxHp") && tag.getInt("MaxHp") > 1) {
            int oldHp = tag.getInt("Hp");
            int oldMax = Math.max(1, tag.getInt("MaxHp"));
            heat = (int) Math.round(MagazineConfig.HEAT_MAX * (1.0 - (double) oldHp / (double) oldMax));
        } else {
            heat = 0;
        }
        heat = Math.max(0, Math.min(MagazineConfig.HEAT_MAX, heat));
        cooking = tag.getBoolean("Cooking");
        cookingTicks = tag.getInt("CookingTicks");
        detonated = tag.getBoolean("Detonated");
        if (tag.contains("Controller")) {
            controllerPos = NbtUtils.readBlockPos(tag.getCompound("Controller"));
        } else {
            controllerPos = worldPosition.immutable();
        }
        members.clear();
        if (tag.contains("Members", Tag.TAG_LIST)) {
            ListTag mem = tag.getList("Members", Tag.TAG_COMPOUND);
            for (int i = 0; i < mem.size(); i++) {
                members.add(NbtUtils.readBlockPos(mem.getCompound(i)));
            }
        }
        if (tag.contains("SideBits") && tag.contains("SideHeat")) {
            cachedSide = new MagazineSideMap.MapData(
                    tag.getByteArray("SideBits"),
                    tag.getByteArray("SideHeat"),
                    tag.contains("SideW") ? tag.getInt("SideW") : MagazineConfig.SIDE_W,
                    tag.contains("SideH") ? tag.getInt("SideH") : MagazineConfig.SIDE_H,
                    volume);
        } else {
            rebuildSideMap();
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
