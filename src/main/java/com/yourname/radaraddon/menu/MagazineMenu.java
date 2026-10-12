package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineAmmoFilter;
import com.yourname.radaraddon.magazine.MagazineConfig;
import com.yourname.radaraddon.magazine.MagazineMountBind;
import com.yourname.radaraddon.magazine.MagazineMountSeek;
import com.yourname.radaraddon.magazine.MagazineReadyRack;
import com.yourname.radaraddon.magazine.MagazineShipSide;
import com.yourname.radaraddon.magazine.MagazineZone;
import com.yourname.radaraddon.magazine.MagazineZones;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 弹药库 GUI：6 槽 + 玩家背包。槽内整栈存取，保留完整 NBT。
 */
public class MagazineMenu extends AbstractContainerMenu {

    public static final int WIDTH = 440;
    public static final int COLS = 6;
    public static final int THEATER_Y = 32;
    public static final int THEATER_H = 96;
    public static final int PLATE_Y = 30;
    public static final int PLATE_H = 112;
    public static final int BELT_Y = PLATE_Y + PLATE_H + 4;
    public static final int BELT_H = 40;
    public static final int CELL_W = 36;
    public static final int RACK_Y = BELT_Y;
    public static final int RACK_H = BELT_H;
    public static final int LOCK_Y = BELT_Y;
    public static final int LOCK_H = BELT_H;
    public static final int STOCK_Y = BELT_Y + BELT_H + 2;
    public static final int SLOT_Y = STOCK_Y + 12;
    public static final int CARD_H = 36;
    public static final int MOUNT_LINES = 3;

    private final BlockPos blockPos;
    private final MagazineBlockEntity magazine;
    private final int magSlots;
    public final int rackSlots;
    /** 打开界面时的炮位数，通栏按这个高度把背包往下推。一门炮时和原来一样高。 */
    public final int layoutMounts;

    public MagazineMenu(int id, Inventory playerInv, BlockPos pos) {
        super(RadarAddonMod.AMMO_MAGAZINE_MENU.get(), id);
        this.blockPos = pos;
        MagazineBlockEntity be = null;
        if (playerInv.player.level().getBlockEntity(pos) instanceof MagazineBlockEntity m) {
            be = m.getController() != null ? m.getController() : m;
        }
        this.magazine = be;

        IItemHandler handler = be != null ? be.getItems() : null;
        MagazineZone zone = be != null ? be.zone() : null;
        this.magSlots = zone != null ? zone.activeSlots() : 1;
        this.rackSlots = zone != null ? MagazineReadyRack.COUNT : 0;
        int found = zone != null ? zone.mounts.size() : 1;
        this.layoutMounts = Math.max(1, Math.min(MOUNT_LINES, found));
        if (zone != null && be != null && playerInv.player.level() instanceof ServerLevel sl) {
            zone.shipSide = MagazineShipSide.capture(sl, zone, be.getBlockPos());
            zone.dirty = true;
        }
        for (int i = 0; i < magSlots; i++) {
            int sx = slotX(i);
            int sy = slotY(i);
            if (handler != null && zone != null) {
                addSlot(new FilterItemSlot(handler, i, sx, sy,
                        stack -> magazine != null && magazine.isFormed() && MagazineAmmoFilter.isAllowed(stack)));
            } else {
                addSlot(new DeniedMenuSlot(playerInv, i, sx, sy));
            }
        }
        if (zone != null) {
            for (int i = 0; i < MagazineReadyRack.COUNT; i++) {
                addSlot(new MagazineRackSlot(zone.rack, i, rackSlotX(i), rackSlotY()));
            }
        }

        int invY = inventoryY(magSlots, this.layoutMounts);
        int invX = inventoryX();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, invX + col * 18, invY + 58));
        }
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public MagazineBlockEntity getMagazine() {
        return magazine;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        if (magazine == null) return false;
        if (!magazine.getBlockState().is(RadarAddonMod.AMMO_MAGAZINE.get())) return false;
        return player.distanceToSqr(
                magazine.getBlockPos().getX() + 0.5,
                magazine.getBlockPos().getY() + 0.5,
                magazine.getBlockPos().getZ() + 0.5) < 64.0;
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return result;

        ItemStack stack = slot.getItem();
        result = stack.copy(); // 保留 NBT
        int storageEnd = magSlots;
        int rackEnd = magSlots + rackSlots;
        if (index < storageEnd) {
            if (!moveItemStackTo(stack, rackEnd, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (index < rackEnd) {
            if (!moveItemStackTo(stack, 0, storageEnd, false)
                    && !moveItemStackTo(stack, rackEnd, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (magazine == null || !magazine.isFormed() || !MagazineAmmoFilter.isAllowed(stack)) {
                return ItemStack.EMPTY;
            }
            if (!moveItemStackTo(stack, 0, storageEnd, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return result;
    }

    public int magSlotCount() {
        return magSlots;
    }

    public int rackSlotCount() {
        return rackSlots;
    }

    public static int slotX(int index) {
        return 16 + index * 20;
    }

    public static int slotY(int index) {
        return SLOT_Y;
    }

    public static int rackCellX(int index) {
        return 14 + index * CELL_W;
    }

    public static int rackSlotX(int index) {
        return rackCellX(index) + (CELL_W - 16) / 2;
    }

    public static int rackSlotY() {
        return BELT_Y + 12;
    }

    public static int lockTrackX() {
        return 14 + CELL_W * MagazineReadyRack.COUNT + 4;
    }

    public static int wellW() {
        return 108;
    }

    public static int leftWell() {
        return 14;
    }

    public static int rightWell() {
        return 14 + (WIDTH - 28) - wellW();
    }

    public static int slotRows(int slots) {
        return 1;
    }

    public static int cardY(int slots) {
        return SLOT_Y + 20;
    }

    public static int valveY(int slots) {
        return valveY(slots, 1);
    }

    public static int valveY(int slots, int mounts) {
        return cardY(slots) + bandsHeight(mounts) + 6;
    }

    public static int bandsHeight(int mounts) {
        int n = Math.max(1, Math.min(MOUNT_LINES, mounts));
        return n * CARD_H + (n - 1) * 4;
    }

    public static int inventoryX() {
        return (WIDTH - 162) / 2;
    }

    public static int inventoryY(int slots) {
        return inventoryY(slots, 1);
    }

    public static int inventoryY(int slots, int mounts) {
        return valveY(slots, mounts) + 40;
    }

    public static int windowHeight(int slots) {
        return windowHeight(slots, 1);
    }

    public static int windowHeight(int slots, int mounts) {
        return inventoryY(slots, mounts) + 80;
    }

    public static int controlY(int slots) {
        return valveY(slots);
    }

    public static int mountY(int slots) {
        return cardY(slots);
    }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (magazine == null || magazine.zone() == null) return false;
        if (id == 0) {
            magazine.zone().startRepair();
            return true;
        }
        if (id == 400 && player.level() instanceof ServerLevel sl) {
            MagazineMountBind found = MagazineMountSeek.nearest(sl, magazine.getBlockPos());
            if (found == null) {
                player.displayClientMessage(Component.literal("附近没有炮架"), true);
                return true;
            }
            MagazineZones.claimMount(magazine.zone(), found);
            magazine.zone().dirty = true;
            player.displayClientMessage(Component.literal("已绑定最近的炮架"), true);
            return true;
        }
        if (id == 460) {
            magazine.zone().rack.tryLock(magazine.zone().items);
            magazine.zone().dirty = true;
            return true;
        }
        if (id == 461) {
            magazine.zone().rack.unlock();
            magazine.zone().dirty = true;
            return true;
        }
        var mounts = magazine.zone().mounts;
        if (id >= 200 && id <= 300) {
            magazine.zone().setEfficiency(id - 200);
            magazine.zone().dirty = true;
            return true;
        }
        if (id >= 350 && id < 350 + MagazineShipSide.MAX_MOUNTS) {
            int i = id - 350;
            if (i >= 0 && i < mounts.size()) {
                magazine.zone().focusMount = i;
                magazine.zone().dirty = true;
            }
            return true;
        }
        if (id >= 570 && id < 570 + MagazineShipSide.MAX_MOUNTS) {
            MagazineZone z = magazine.zone();
            if (z != null) {
                z.dropMount(id - 570);
                if (player.level() instanceof ServerLevel sl) {
                    MagazineZones.saveMembers(sl, z);
                    z.dirty = false;
                }
            }
            return true;
        }
        if (adjustPowder(mounts, id, 410, 420, -1)) return true;
        if (adjustPowder(mounts, id, 420, 430, 1)) return true;
        if (adjustPowder(mounts, id, 510, 510 + MagazineShipSide.MAX_MOUNTS, -1)) return true;
        if (adjustPowder(mounts, id, 540, 540 + MagazineShipSide.MAX_MOUNTS, 1)) return true;
        if (id >= 430 && id < 450) {
            int slot = id - 430;
            if (slot >= 0 && slot < magazine.zone().activeSlots()) {
                ItemStack stack = magazine.zone().items.getStackInSlot(slot);
                if (!stack.isEmpty() && !com.yourname.radaraddon.magazine.MagazineAmmoSize.isPowder(stack)) {
                    for (var b : mounts) b.slot = slot;
                    magazine.zone().dirty = true;
                }
            }
            return true;
        }
        if (id >= 1 && id <= mounts.size()) {
            var b = mounts.get(id - 1);
            b.slot = b.slot + 1;
            if (b.slot >= magazine.zone().activeSlots()) b.slot = -1;
            magazine.zone().dirty = true;
            return true;
        }
        if (id >= 480 && id < 480 + MagazineShipSide.MAX_MOUNTS) {
            MagazineZone z = magazine.zone();
            MagazineShipSide side = z == null ? null : z.shipSide;
            int i = id - 480;
            if (z == null || side == null || i < 0 || i >= side.mountCount) return true;
            int bind = side.mountBind != null && i < side.mountBind.length ? side.mountBind[i] : -1;
            if (bind >= 0 && bind < z.mounts.size()) {
                z.focusMount = bind;
            } else {
                BlockPos at = new BlockPos(side.mountX[i], side.mountY[i], side.mountZ[i]);
                if (player.level() instanceof ServerLevel sl) {
                    var mountBe = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, at);
                    if (mountBe != null && !com.yourname.radaraddon.magazine.MagazineCannonFilter.bindable(mountBe)) {
                        player.displayClientMessage(Component.literal("只能装填大口径火炮"), true);
                        return true;
                    }
                }
                MagazineZones.claimMount(z, new MagazineMountBind(at, side.shipId));
                z.focusMount = z.mounts.size() - 1;
                if (side.mountBound != null && i < side.mountBound.length) side.mountBound[i] = 1;
                if (side.mountBind != null && i < side.mountBind.length) side.mountBind[i] = z.focusMount;
            }
            z.dirty = true;
            return true;
        }
        return false;
    }

    private boolean adjustPowder(java.util.List<MagazineMountBind> mounts, int id, int from, int to, int dir) {
        if (magazine == null || magazine.zone() == null) return false;
        if (id < from || id >= to) return false;
        int i = id - from;
        if (i >= 0 && i < mounts.size()) {
            var b = mounts.get(i);
            if (dir < 0) b.powder = b.quickfire ? 1 : Math.max(0, b.powder - 1);
            else b.powder = b.quickfire ? 1 : Math.min(4, b.powder + 1);
            magazine.zone().dirty = true;
        }
        return true;
    }
}
