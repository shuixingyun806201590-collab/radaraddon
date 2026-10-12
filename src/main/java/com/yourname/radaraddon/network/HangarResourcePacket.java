package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.HangarBlockEntity;
import com.yourname.radaraddon.menu.HangarMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 机库资源补充包（客户端→服务端）
 * 点击"补充资源"按钮时发送，服务端扣除背包羊毛
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/HangarResourcePacket.java
 */
public class HangarResourcePacket {

    private final BlockPos hangarPos;

    public HangarResourcePacket(BlockPos hangarPos) {
        this.hangarPos = hangarPos;
    }

    public static void encode(HangarResourcePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.hangarPos);
    }

    public static HangarResourcePacket decode(FriendlyByteBuf buf) {
        return new HangarResourcePacket(buf.readBlockPos());
    }

    public static void handle(HangarResourcePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;

            boolean menuOk = player.containerMenu instanceof HangarMenu menu
                    && menu.getBlockPos().equals(pkt.hangarPos);
            if (!menuOk && !NetworkGuards.requireNearBlock(player, pkt.hangarPos, NetworkGuards.HANGAR_RANGE)) {
                return;
            }

            var be = player.serverLevel().getBlockEntity(pkt.hangarPos);
            if (!(be instanceof HangarBlockEntity hangar)) return;

            // 扣除背包中的羊毛并填充到机库
            int planesNeeded = HangarBlockEntity.PLANES_WOOL_COUNT - hangar.planeCount;
            int fuelNeeded = HangarBlockEntity.FUEL_WOOL_COUNT - hangar.fuelCount;
            int ammoNeeded = HangarBlockEntity.AMMO_WOOL_COUNT - hangar.ammoCount;

            // 扣白色羊毛（飞机）
            if (planesNeeded > 0) {
                int deducted = deductItem(player, Items.WHITE_WOOL, planesNeeded);
                hangar.planeCount += deducted;
            }
            // 扣黑色羊毛（燃料）
            if (fuelNeeded > 0) {
                int deducted = deductItem(player, Items.BLACK_WOOL, fuelNeeded);
                hangar.fuelCount += deducted;
            }
            // 扣黄色羊毛（弹药）
            if (ammoNeeded > 0) {
                int deducted = deductItem(player, Items.YELLOW_WOOL, ammoNeeded);
                hangar.ammoCount += deducted;
            }

            hangar.setChanged();

            // ContainerData 热刷（专用服/单人同一路径，不依赖 S2C Screen）
            if (player.containerMenu instanceof HangarMenu menu
                    && menu.getBlockPos().equals(pkt.hangarPos)) {
                menu.refreshFromEntity(hangar);
            }
        });
        ctx.get().setPacketHandled(true);
    }

    /**
     * 从玩家背包扣除指定数量的物品，返回实际扣除数量
     */
    private static int deductItem(ServerPlayer player, net.minecraft.world.item.Item item, int maxCount) {
        int deducted = 0;
        for (int i = 0; i < player.getInventory().getContainerSize() && deducted < maxCount; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                int take = Math.min(maxCount - deducted, stack.getCount());
                stack.shrink(take);
                deducted += take;
                if (stack.isEmpty()) {
                    player.getInventory().setItem(i, ItemStack.EMPTY);
                }
            }
        }
        return deducted;
    }
}
