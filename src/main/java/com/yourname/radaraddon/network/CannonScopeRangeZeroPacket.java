package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：保存炮镜射程零位到贴装物品。 */
public class CannonScopeRangeZeroPacket {

    public final BlockPos mountPos;
    public final int rangeZero;

    public CannonScopeRangeZeroPacket(BlockPos mountPos, int rangeZero) {
        this.mountPos = mountPos;
        this.rangeZero = rangeZero;
    }

    public static void encode(CannonScopeRangeZeroPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
        buf.writeVarInt(pkt.rangeZero);
    }

    public static CannonScopeRangeZeroPacket decode(FriendlyByteBuf buf) {
        return new CannonScopeRangeZeroPacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(CannonScopeRangeZeroPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            BlockPos mount = pkt.mountPos;
            if (mount == null) return;
            // 仅占用中的用户可改
            if (!CannonScopeOccupancy.isOccupiedBy(sl, mount, sp.getUUID())) {
                com.yourname.radaraddon.cannon.ScopeAloneGuard.dropUnoccupied(sp, sl, mount, com.yourname.radaraddon.cannon.ScopeAloneRules.ZERO);
                return;
            }
            if (!com.yourname.radaraddon.cannon.ScopeAloneGuard.allow(sp, sl, mount, com.yourname.radaraddon.cannon.ScopeAloneRules.ZERO)) return;   // SCOPE-M1 3.1.2
            int rz = CannonScopeBallistics.clampRange(pkt.rangeZero);
            if (CannonScopeAttachments.updateRangeZero(sl, mount, rz)) return;
            for (net.minecraft.world.InteractionHand h : net.minecraft.world.InteractionHand.values()) {
                net.minecraft.world.item.ItemStack stack = sp.getItemInHand(h);
                if (!com.yourname.radaraddon.cannon.ModernCannonScopeBind.isScopeItem(stack)) continue;
                net.minecraft.core.BlockPos bound = com.yourname.radaraddon.cannon.ModernCannonScopeBind.mountOf(stack);
                if (bound != null && bound.equals(mount)) {
                    com.yourname.radaraddon.cannon.CannonScopeSettings.writeRangeZero(stack, rz);
                    return;
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
