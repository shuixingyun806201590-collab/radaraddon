package com.yourname.radaraddon.eventveh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * PL-010 S2C 状态（radaraddon:event 协议 1，编号 1）。客户端处理在 client.eventveh，专用服不加载。
 * 顶层类。
 */
public final class EventVehStatePacket {

    public final EventVehStateView view;

    public EventVehStatePacket(EventVehStateView view) {
        this.view = view == null ? new EventVehStateView() : view;
    }

    public static void encode(EventVehStatePacket p, FriendlyByteBuf buf) {
        p.view.write(buf);
    }

    public static EventVehStatePacket decode(FriendlyByteBuf buf) {
        return new EventVehStatePacket(EventVehStateView.read(buf));
    }

    public static void handle(EventVehStatePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.eventveh.EventVehClient.onState(p.view)));
        ctx.get().setPacketHandled(true);
    }
}
