package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;

public class AirborneRadarMenu extends AbstractContainerMenu {
    private final BlockPos blockPos;
    private final SimpleContainer picture = new SimpleContainer(1);
    private long lastPictureGameTime = Long.MIN_VALUE;

    public AirborneRadarMenu(int id, BlockPos pos) {
        super(RadarAddonMod.AIRBORNE_RADAR_MENU.get(), id);
        this.blockPos = pos;
        addSlot(new AirbornePictureSlot(picture));
    }
    public BlockPos getBlockPos() { return blockPos; }

    /** 把画面放进隐藏槽。原版容器同步会把它带到客户端。 */
    public void offerPicture(com.yourname.radaraddon.network.AirborneRadarDataPacket pkt) {
        if (pkt == null) return;
        byte[] raw = com.yourname.radaraddon.network.AirborneRadarDataPacket.toBytes(pkt);
        if (raw.length == 0 || raw.length > 30_000) return;
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.getOrCreateTag().putByteArray("r", raw);
        stack.getOrCreateTag().putInt("n", (int) (System.nanoTime() & 0x7fffffff));
        picture.setItem(0, stack);
    }

    @Override
    public void setItem(int slotId, int stateId, ItemStack stack) {
        super.setItem(slotId, stateId, stack);
        if (slotId == 0) AirbornePictureSlot.read(stack);
    }

    @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player p) {
        if (p == null) return false;
        if (p.level() != null && p.level().isClientSide()) return true;
        boolean near = ShipBlockAccess.isPlayerNear(p, p.level(), blockPos, NetworkGuards.DEFAULT_BLOCK_RANGE);
        if (!(p instanceof ServerPlayer sp)) return near;
        if (!near && !openedBy(sp)) {
            com.yourname.radaraddon.AirborneRadarTrace.line("close:" + sp.getUUID(),
                    "menu close pos=" + blockPos.toShortString() + " near=0");
            return false;
        }
        pushPicture(sp);
        return true;
    }

    /** 点开过这块雷达。船坞距离在专服上经常算失败，菜单不能因此被关掉。 */
    private boolean openedBy(ServerPlayer sp) {
        BlockPos watched = AirborneRadarBlockEntity.PICTURE_VIEWERS.get(sp.getUUID());
        if (watched == null) return false;
        if (watched.equals(blockPos)) return true;
        BlockPos asked = AirborneRadarBlockEntity.PICTURE_KEYS.get(sp.getUUID());
        return blockPos.equals(asked);
    }

    /** 方块所在区块不 tick 时，打开的菜单自己把画面送出去。 */
    private void pushPicture(ServerPlayer sp) {
        long now = sp.serverLevel().getGameTime();
        if (now - lastPictureGameTime < 10L) return;
        lastPictureGameTime = now;
        BlockEntity be = ExistingBlockEntities.sensorFor(sp, blockPos);
        if (!(be instanceof AirborneRadarBlockEntity)) {
            BlockPos watched = AirborneRadarBlockEntity.PICTURE_VIEWERS.get(sp.getUUID());
            if (watched != null && !watched.equals(blockPos)) {
                be = ExistingBlockEntities.sensorFor(sp, watched);
            }
        }
        if (!(be instanceof AirborneRadarBlockEntity radar)) {
            BlockPos watched = AirborneRadarBlockEntity.PICTURE_VIEWERS.get(sp.getUUID());
            com.yourname.radaraddon.AirborneRadarTrace.line("miss:" + sp.getUUID(),
                    "no block menu=" + blockPos.toShortString()
                            + " watched=" + (watched == null ? "-" : watched.toShortString()));
            return;
        }
        BlockPos asked = AirborneRadarBlockEntity.PICTURE_KEYS.get(sp.getUUID());
        radar.notePictureViewer(sp, asked != null ? asked : blockPos);
        radar.syncToPlayer(sp, asked != null ? asked : blockPos);
    }
}