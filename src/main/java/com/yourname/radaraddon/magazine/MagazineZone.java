package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 一座弹药区的共享数据。没有主方块，任意一格打开的都是这一份。
 */
public final class MagazineZone {

    public final UUID id;
    public final List<BlockPos> members = new ArrayList<>();
    public final ItemStackHandler items = new ItemStackHandler(12) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot < activeSlots() && MagazineAmmoFilter.isAllowed(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            if (slot >= activeSlots()) return 0;
            return MagazineAmmoSize.stackLimit(volume(), getStackInSlot(slot));
        }

        @Override
        protected int getStackLimit(int slot, @NotNull ItemStack stack) {
            return MagazineAmmoSize.stackLimit(volume(), stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            dirty = true;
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

    public int hp = MagazineConfig.HP_PER_BLOCK;
    public int maxHp = MagazineConfig.HP_PER_BLOCK;
    public boolean burning;
    public int fuseTicks;
    public boolean detonated;
    public String note = "";
    public final List<MagazineMountBind> mounts = new ArrayList<>();
    public int repairTicks;
    /** 装填效率 0–100。越高越快，殉爆越高。 */
    public int efficiency = 40;
    public final MagazineReadyRack rack = new MagazineReadyRack();
    /** 玩家在舰侧图上点中的炮。-1 表示沿用自动焦点。 */
    public int focusMount = -1;
    /** 打开界面时拍的一张船侧投影。可空。 */
    public MagazineShipSide shipSide;
    public boolean dirty;
    public long lastTick = -1L;
    public List<ItemStack> pendingDrop = new ArrayList<>();

    public MagazineZone(UUID id) {
        this.id = id;
        rack.onChange = () -> dirty = true;
    }

    public int volume() {
        return Math.max(1, members.size());
    }

    public int activeSlots() {
        return Math.min(12, volume());
    }

    public boolean hasExplosiveStock() {
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty() && MagazineAmmoFilter.isAllowed(s)) return true;
        }
        for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
            ItemStack s = rack.shells.getStackInSlot(i);
            if (!s.isEmpty() && MagazineAmmoFilter.isAllowed(s)) return true;
        }
        return false;
    }

    public int energy() {
        int n = 0;
        for (int i = 0; i < items.getSlots(); i++) {
            n += MagazineAmmoSize.energy(items.getStackInSlot(i));
        }
        for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
            n += MagazineAmmoSize.energy(rack.shells.getStackInSlot(i));
        }
        return n;
    }

    public void rescale(int newVolume) {
        int oldMax = Math.max(1, maxHp);
        maxHp = Math.max(MagazineConfig.HP_PER_BLOCK, newVolume * MagazineConfig.HP_PER_BLOCK);
        hp = Math.max(0, Math.min(maxHp, (int) Math.round(hp * (maxHp / (double) oldMax))));
        spillExtraSlots();
    }

    public void spillExtraSlots() {
        for (int i = activeSlots(); i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty()) {
                pendingDrop.add(s.copy());
                items.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    public void tick(ServerLevel level, BlockPos anyMember) {
        long now = level.getGameTime();
        if (lastTick == now || detonated) return;
        lastTick = now;
        if (burning && isWet(level, anyMember)) {
            burning = false;
        }
        tickMounts(level);
        if (rack.locked && (now % 10L) == 0L && rack.replenish(items)) dirty = true;
        if (dirty) {
            MagazineZones.saveMembers(level, this);
            dirty = false;
        }
    }

    public void startRepair() {
        if (detonated || burning || fuseTicks > 0 || hp >= maxHp) return;
        repairTicks = MagazineConfig.REPAIR_STEP_TICKS;
        dirty = true;
    }

    public void onBlast() {
    }

    public void onApBrokeBlock() {
    }

    /** 从装填列表拿掉一门。侧面高亮跟着改下标。 */
    public void dropMount(int index) {
        if (index < 0 || index >= mounts.size()) return;
        mounts.remove(index);
        if (focusMount == index) {
            focusMount = mounts.isEmpty() ? -1 : Math.min(index, mounts.size() - 1);
        } else if (focusMount > index) {
            focusMount--;
        }
        if (shipSide != null && shipSide.mountBind != null) {
            int n = Math.min(shipSide.mountCount, shipSide.mountBind.length);
            for (int i = 0; i < n; i++) {
                int bound = shipSide.mountBind[i];
                if (bound == index) {
                    shipSide.mountBind[i] = -1;
                    if (shipSide.mountBound != null && i < shipSide.mountBound.length) shipSide.mountBound[i] = 0;
                } else if (bound > index) {
                    shipSide.mountBind[i] = bound - 1;
                }
            }
        }
        dirty = true;
    }

    /** 专用服客户端只刷新炮座列表，不动库存。 */
    public void readBinds(CompoundTag tag) {
        if (tag == null || !tag.contains("Binds", Tag.TAG_LIST)) return;
        mounts.clear();
        ListTag binds = tag.getList("Binds", Tag.TAG_COMPOUND);
        for (int i = 0; i < binds.size(); i++) mounts.add(MagazineMountBind.load(binds.getCompound(i)));
        if (tag.contains("FocusMount")) focusMount = tag.getInt("FocusMount");
    }

    public void ignite() {
        if (detonated) return;
        burning = true;
        repairTicks = 0;
        dirty = true;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.put("Items", items.serializeNBT());
        tag.putInt("Hp", hp);
        tag.putInt("MaxHp", maxHp);
        tag.putBoolean("Burning", burning);
        tag.putInt("Fuse", fuseTicks);
        tag.putBoolean("Detonated", detonated);
        tag.putString("Note", note == null ? "" : note);
        tag.putInt("Repair", repairTicks);
        tag.putInt("Efficiency", MagazineFeedTime.clampEfficiency(efficiency));
        ListTag mem = new ListTag();
        for (BlockPos p : members) mem.add(NbtUtils.writeBlockPos(p));
        tag.put("Members", mem);
        ListTag binds = new ListTag();
        for (MagazineMountBind b : mounts) binds.add(b.save());
        tag.put("Binds", binds);
        rack.write(tag);
        tag.putInt("FocusMount", focusMount);
        if (shipSide != null) shipSide.write(tag);
        return tag;
    }

    /** 只更新舰侧图和当前炮，不动库存。客户端增量同步用。 */
    public void readPresentation(CompoundTag tag) {
        if (tag.contains("FocusMount")) focusMount = tag.getInt("FocusMount");
        if (tag.contains("ShipAbsent") || tag.contains("ShipBits")) {
            shipSide = MagazineShipSide.read(tag);
        }
        if (shipSide != null && focusMount == mounts.size()) {
            for (int i = 0; i < shipSide.mountCount; i++) {
                if (shipSide.mountBind == null || i >= shipSide.mountBind.length || shipSide.mountBind[i] != focusMount) continue;
                if (i >= shipSide.mountX.length || i >= shipSide.mountY.length || i >= shipSide.mountZ.length) break;
                mounts.add(new MagazineMountBind(
                        new BlockPos(shipSide.mountX[i], shipSide.mountY[i], shipSide.mountZ[i]), shipSide.shipId));
                break;
            }
        }
    }

    public void loadBody(CompoundTag tag) {
        if (tag.contains("Items")) items.deserializeNBT(tag.getCompound("Items"));
        maxHp = Math.max(MagazineConfig.HP_PER_BLOCK, tag.getInt("MaxHp"));
        hp = tag.contains("Hp") ? tag.getInt("Hp") : maxHp;
        burning = tag.getBoolean("Burning");
        fuseTicks = tag.getInt("Fuse");
        detonated = tag.getBoolean("Detonated");
        note = tag.getString("Note");
        repairTicks = tag.getInt("Repair");
        efficiency = tag.contains("Efficiency")
                ? MagazineFeedTime.clampEfficiency(tag.getInt("Efficiency")) : 40;
        members.clear();
        if (tag.contains("Members", Tag.TAG_LIST)) {
            ListTag mem = tag.getList("Members", Tag.TAG_COMPOUND);
            for (int i = 0; i < mem.size(); i++) members.add(NbtUtils.readBlockPos(mem.getCompound(i)));
        }
        mounts.clear();
        if (tag.contains("Binds", Tag.TAG_LIST)) {
            ListTag binds = tag.getList("Binds", Tag.TAG_COMPOUND);
            for (int i = 0; i < binds.size(); i++) mounts.add(MagazineMountBind.load(binds.getCompound(i)));
        }
        rack.read(tag);
        focusMount = tag.contains("FocusMount") ? tag.getInt("FocusMount") : -1;
        if (tag.contains("ShipAbsent") || tag.contains("ShipBits")) {
            shipSide = MagazineShipSide.read(tag);
        }
    }

    private void tickMounts(ServerLevel level) {
        for (MagazineMountBind b : mounts) {
            int size = selectedSize(b);
            int cap = size <= 1 ? 8 : 1;
            if (b.phase == MagazineMountBind.HOIST) {
                b.phaseTicks++;
                if ((b.phaseTicks % 10) == 0) dirty = true;
                if (b.phaseTicks >= b.phaseNeed) {
                    b.ready = Math.min(cap, Math.max(1, b.ready + 1));
                    seatShell(level, b);
                    if (b.quickfire) b.powder = 1;
                    if (b.quickfire && b.fail != 1 && b.fail != 2 && b.fail != 3
                            && b.shellInBore && !b.boreFull && b.seatKind != 2) {
                        seatOneCartridge(level, b);
                    }
                    boolean needPowder = !b.quickfire && b.powder > 0 && b.shellInBore && !b.boreFull && b.seatKind != 2;
                    if (b.fail == 1 || b.fail == 2 || b.fail == 3) {
                        b.phase = MagazineMountBind.IDLE;
                    } else if (needPowder && hasPropellant()) {
                        b.phase = MagazineMountBind.RAM;
                        b.phaseNeed = MagazineFeedTime.ramTicks(cycleTicks(b, size));
                        b.fail = 0;
                    } else if (needPowder) {
                        b.fail = 4;
                        b.phase = MagazineMountBind.IDLE;
                    } else {
                        b.phase = MagazineMountBind.IDLE;
                        if (b.boreFull) {
                            b.fail = 5;
                            b.ready = 0;
                        }
                    }
                    b.phaseTicks = 0;
                    dirty = true;
                }
                continue;
            }
            if (b.phase == MagazineMountBind.RAM) {
                b.phaseTicks++;
                if ((b.phaseTicks % 10) == 0) dirty = true;
                if (b.phaseTicks >= b.phaseNeed) {
                    deliver(level, b);
                    b.phase = MagazineMountBind.IDLE;
                    b.phaseTicks = 0;
                    dirty = true;
                }
                continue;
            }
            if ((level.getGameTime() % 5L) != 0L) continue;
            var be = MagazineBreechLoad.findMount(level, b);
            if (be == null) {
                if (b.fail != 1) {
                    b.fail = 1;
                    dirty = true;
                }
                continue;
            }
            MagazineBoreView view = MagazineBreechLoad.inspect(be);
            if (!view.sameAs(b)) {
                view.copyOnto(b);
                dirty = true;
            }
            if (view.quickfire && b.powder != 1) {
                b.powder = 1;
                dirty = true;
            }
            if (!view.cannon) {
                if (b.fail != 1) {
                    b.fail = 1;
                    dirty = true;
                }
                continue;
            }
            if (view.full) {
                if (!b.hoisted.isEmpty()) stashHoisted(b);
                if (b.fail != 5 || b.ready != 0) {
                    b.fail = 5;
                    b.ready = 0;
                    dirty = true;
                }
                continue;
            }
            if (!view.hasShell && b.hoisted.isEmpty() && b.loadedName != null && !b.loadedName.isEmpty()) {
                b.loadedName = "";
                dirty = true;
            }
            if (!view.hasShell && hasRound(b)) {
                if (b.hoisted.isEmpty()) {
                    ItemStack one = rack.takeFront(items);
                    if (one.isEmpty()) {
                        b.fail = 3;
                        dirty = true;
                        continue;
                    }
                    b.hoisted = one;
                }
                b.fail = 0;
                b.phase = MagazineMountBind.HOIST;
                b.phaseTicks = 0;
                b.phaseNeed = MagazineFeedTime.hoistTicks(cycleTicks(b, size));
                dirty = true;
            } else if (view.hasShell && !view.seatPropellant && b.powder > 0 && hasPropellant() && !view.quickfire) {
                b.fail = 0;
                b.ready = Math.max(1, b.ready);
                b.phase = MagazineMountBind.RAM;
                b.phaseTicks = 0;
                b.phaseNeed = MagazineFeedTime.ramTicks(cycleTicks(b, size));
                dirty = true;
            } else if (view.quickfire && view.hasShell && !view.seatPropellant && hasPropellant()) {
                seatOneCartridge(level, b);
                dirty = true;
            } else if (!view.hasShell) {
                if (b.fail != 3) {
                    b.fail = 3;
                    dirty = true;
                }
            } else if (b.powder > 0 && !view.seatPropellant) {
                if (b.fail != 4) {
                    b.fail = 4;
                    dirty = true;
                }
            } else if (b.fail != 0) {
                b.fail = 0;
                dirty = true;
            }
        }
    }

    private void deliver(ServerLevel level, MagazineMountBind b) {
        if (b.ready <= 0) return;
        var be = MagazineBreechLoad.findMount(level, b);
        if (be == null) {
            b.fail = 1;
            dirty = true;
            return;
        }
        MagazineBoreView view = MagazineBreechLoad.inspect(be);
        view.copyOnto(b);
        if (!view.cannon) {
            b.fail = 1;
            dirty = true;
            return;
        }
        if (view.full) {
            b.fail = 5;
            b.ready = 0;
            dirty = true;
            return;
        }
        if (!view.hasShell) {
            if (!ensureShell(be, b)) {
                dirty = true;
                return;
            }
            view = MagazineBreechLoad.inspect(be);
            view.copyOnto(b);
        }
        if (b.powder > 0 && view.hasShell && !view.seatPropellant) {
            int want = b.quickfire ? 1 : b.powder;
            int placed = MagazineBreechLoad.loadPowder(be, items, want);
            view = MagazineBreechLoad.inspect(be);
            view.copyOnto(b);
            if (placed <= 0) {
                b.fail = 4;
                dirty = true;
                return;
            }
        }
        b.fail = view.full ? 5 : 0;
        if (view.full) b.ready = 0;
        else b.ready = Math.max(0, b.ready - 1);
        dirty = true;
    }

    private void seatShell(ServerLevel level, MagazineMountBind b) {
        var be = MagazineBreechLoad.findMount(level, b);
        if (be == null) {
            b.fail = 1;
            return;
        }
        MagazineBoreView view = MagazineBreechLoad.inspect(be);
        view.copyOnto(b);
        if (!view.cannon) {
            b.fail = 1;
            return;
        }
        if (view.full || view.hasShell) {
            if (view.hasShell) stashHoisted(b);
            b.fail = view.full ? 5 : 0;
            return;
        }
        if (!ensureShell(be, b)) return;
        view = MagazineBreechLoad.inspect(be);
        view.copyOnto(b);
        b.fail = view.hasShell ? 0 : 2;
    }

    private void seatOneCartridge(ServerLevel level, MagazineMountBind b) {
        var be = MagazineBreechLoad.findMount(level, b);
        if (be == null) {
            b.fail = 1;
            return;
        }
        if (!hasPropellant()) {
            b.fail = 4;
            return;
        }
        int placed = MagazineBreechLoad.loadPowder(be, items, 1);
        MagazineBoreView view = MagazineBreechLoad.inspect(be);
        view.copyOnto(b);
        b.powder = 1;
        if (placed <= 0 && !view.seatPropellant) b.fail = 4;
        else {
            b.fail = view.full ? 5 : 0;
            if (view.full) b.ready = 0;
        }
    }

    private boolean ensureShell(net.minecraft.world.level.block.entity.BlockEntity be, MagazineMountBind b) {
        if (b.hoisted.isEmpty()) {
            ItemStack one = rack.takeFront(items);
            if (one.isEmpty()) {
                b.fail = 3;
                return false;
            }
            b.hoisted = one;
        }
        if (!loadShellStack(be, b.hoisted)) {
            b.fail = 2;
            return false;
        }
        String name = b.hoisted.getHoverName().getString();
        b.loadedName = name.length() > 64 ? name.substring(0, 64) : name;
        b.hoisted = ItemStack.EMPTY;
        return true;
    }

    private void stashHoisted(MagazineMountBind b) {
        if (b.hoisted == null || b.hoisted.isEmpty()) return;
        ItemStack left = b.hoisted.copy();
        b.hoisted = ItemStack.EMPTY;
        for (int i = 0; i < activeSlots() && !left.isEmpty(); i++) {
            left = items.insertItem(i, left, false);
        }
        if (!left.isEmpty()) pendingDrop.add(left);
    }

    private boolean loadShellStack(net.minecraft.world.level.block.entity.BlockEntity be, ItemStack stack) {
        if (stack == null || stack.isEmpty() || MagazineAmmoSize.isPowder(stack)) return false;
        ItemStack one = stack.copy();
        one.setCount(1);
        int before = MagazineBreechLoad.boreFingerprint(be);
        int beforeCount = one.getCount();
        ItemStack via = MagazineTaovBridge.tryReload(be, one, false);
        boolean shorter = via != null && via != ItemStack.EMPTY && via.getCount() < beforeCount;
        boolean moved = MagazineBreechLoad.boreFingerprint(be) != before;
        if (shorter || moved) return true;
        return MagazineBreechLoad.loadIntoBore(be, one);
    }

    private boolean hasPropellant() {
        for (int i = 0; i < activeSlots(); i++) {
            if (MagazineAmmoSize.isPowder(items.getStackInSlot(i))) return true;
        }
        return false;
    }

    private boolean hasRound(MagazineMountBind b) {
        return b != null && ((b.hoisted != null && !b.hoisted.isEmpty()) || !rack.front().isEmpty());
    }

    private int selectedSize(MagazineMountBind b) {
        ItemStack stack = b != null && b.hoisted != null && !b.hoisted.isEmpty() ? b.hoisted : rack.front();
        if (stack.isEmpty()) return 4;
        return MagazineAmmoSize.of(stack);
    }

    private int cycleTicks(MagazineMountBind b, int size) {
        return MagazineFeedTime.cycleTicks(size, MagazineFeedTime.distance(members, b.pos),
                volume(), b.powder, efficiency);
    }

    public void setEfficiency(int value) {
        int next = MagazineFeedTime.clampEfficiency(value);
        if (next == efficiency) return;
        efficiency = next;
        dirty = true;
    }

    private static boolean isWet(Level level, BlockPos pos) {
        if (level.isRainingAt(pos.above())) return true;
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) return true;
        for (var d : net.minecraft.core.Direction.values()) {
            if (level.getBlockState(pos.relative(d)).is(Blocks.WATER)) return true;
        }
        return false;
    }

    public static boolean neighborOnFire(Level level, BlockPos pos) {
        if (level.getBlockState(pos).is(Blocks.FIRE)) return true;
        for (var d : net.minecraft.core.Direction.values()) {
            BlockPos n = pos.relative(d);
            if (level.getBlockState(n).is(Blocks.FIRE) || level.getBlockState(n.above()).is(Blocks.FIRE)) {
                return true;
            }
        }
        return false;
    }

    public void refreshFire(Level level) {
        boolean fire = false;
        for (BlockPos p : members) {
            if (neighborOnFire(level, p)) {
                fire = true;
                break;
            }
        }
        if (fire) ignite();
    }
}
