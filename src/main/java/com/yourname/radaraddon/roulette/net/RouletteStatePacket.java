package com.yourname.radaraddon.roulette.net;

import com.yourname.radaraddon.roulette.RouletteView;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：玩家能看到的对局状态。 */
public final class RouletteStatePacket {
    public final RouletteView view;

    public RouletteStatePacket(RouletteView view) {
        this.view = view;
    }

    public static void encode(RouletteStatePacket p, FriendlyByteBuf b) {
        p.view.write(b);
    }

    public static RouletteStatePacket decode(FriendlyByteBuf b) {
        return new RouletteStatePacket(RouletteView.read(b));
    }

    public static void handle(RouletteStatePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.RouletteClient.accept(p.view)));
        ctx.get().setPacketHandled(true);
    }
}
