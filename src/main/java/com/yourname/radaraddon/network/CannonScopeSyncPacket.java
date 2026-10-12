package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 同步某个炮架上的贴装炮镜（含左右侧）到客户端。 */
public class CannonScopeSyncPacket {

    public final String dimKey;
    public final long posKey;
    public final ItemStack stack;
    /** -1 左，+1 右 */
    public final byte side;

    public CannonScopeSyncPacket(String dimKey, long posKey, ItemStack stack, byte side) {
        this.dimKey = dimKey;
        this.posKey = posKey;
        this.stack = stack == null ? ItemStack.EMPTY : stack;
        this.side = side < 0 ? (byte) -1 : (byte) 1;
    }

    public static void encode(CannonScopeSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeUtf(pkt.dimKey);
        buf.writeLong(pkt.posKey);
        buf.writeItem(pkt.stack);
        buf.writeByte(pkt.side);
    }

    public static CannonScopeSyncPacket decode(FriendlyByteBuf buf) {
        return new CannonScopeSyncPacket(buf.readUtf(), buf.readLong(), buf.readItem(), buf.readByte());
    }

    public static void handle(CannonScopeSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("cannonScopeSync", CannonScopeSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
