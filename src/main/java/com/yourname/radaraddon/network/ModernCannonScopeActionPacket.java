package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.cannon.ModernCannonScopeOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：现代炮镜进镜 / 镜头偏移 / 激光测距。 */
public class ModernCannonScopeActionPacket {

    public static final byte OP_ENTER = 1;
    public static final byte OP_OFFSET = 2;
    public static final byte OP_LASE = 3;

    public final byte op;
    public final InteractionHand hand;
    public final byte camFwd;
    public final byte camSide;

    public ModernCannonScopeActionPacket(byte op, InteractionHand hand, byte camFwd, byte camSide) {
        this.op = op;
        this.hand = hand == null ? InteractionHand.MAIN_HAND : hand;
        this.camFwd = camFwd;
        this.camSide = camSide;
    }

    public static ModernCannonScopeActionPacket enter(InteractionHand hand) {
        return new ModernCannonScopeActionPacket(OP_ENTER, hand, (byte) 0, (byte) 0);
    }

    public static ModernCannonScopeActionPacket offset(InteractionHand hand, int fwd, int side) {
        return new ModernCannonScopeActionPacket(OP_OFFSET, hand, (byte) fwd, (byte) side);
    }

    public static ModernCannonScopeActionPacket lase(InteractionHand hand, int fwd, int side) {
        return new ModernCannonScopeActionPacket(OP_LASE, hand, (byte) fwd, (byte) side);
    }

    public static void encode(ModernCannonScopeActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeByte(pkt.op);
        buf.writeEnum(pkt.hand);
        buf.writeByte(pkt.camFwd);
        buf.writeByte(pkt.camSide);
    }

    public static ModernCannonScopeActionPacket decode(FriendlyByteBuf buf) {
        return new ModernCannonScopeActionPacket(buf.readByte(), buf.readEnum(InteractionHand.class),
                buf.readByte(), buf.readByte());
    }

    public static void handle(ModernCannonScopeActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            ItemStack stack = sp.getItemInHand(pkt.hand);
            if (!ModernCannonScopeBind.isScopeItem(stack)) {
                stack = sp.getMainHandItem();
                if (!ModernCannonScopeBind.isScopeItem(stack)) stack = sp.getOffhandItem();
            }
            if (pkt.op == OP_OFFSET) {
                if (!ModernCannonScopeBind.isScopeItem(stack)) return;
                ModernCannonScopeBind.writeOffset(stack, pkt.camSide, pkt.camFwd);
                return;
            }
            if (pkt.op == OP_ENTER) {
                if (!ModernCannonScopeBind.isScopeItem(stack)) return;
                ModernCannonScopeOps.tryEnter(sp, sl, stack);
                return;
            }
            if (pkt.op == OP_LASE) {
                net.minecraft.core.BlockPos held = com.yourname.radaraddon.cannon.CannonScopeOccupancy.mountHeldBy(sl, sp.getUUID());
                if (held == null) {
                    com.yourname.radaraddon.cannon.ScopeAloneGuard.dropUnoccupied(sp, sl, null, com.yourname.radaraddon.cannon.ScopeAloneRules.LASE);
                    return;
                }
                if (!com.yourname.radaraddon.cannon.ScopeAloneGuard.allow(sp, sl, held, com.yourname.radaraddon.cannon.ScopeAloneRules.LASE)) return;   // SCOPE-M1 3.1.2
                ModernCannonScopeOps.laseOccupied(sp, sl, pkt.camFwd, pkt.camSide);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
