package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：打开 Gal 播放器或 OP 编辑器。 */
public class GalOpenPacket {

    public final boolean editor;
    public final String payload;
    public final String startNode;

    public GalOpenPacket(boolean editor, String payload, String startNode) {
        this.editor = editor;
        this.payload = payload == null ? "" : payload;
        this.startNode = startNode == null ? "" : startNode;
    }

    public static void encode(GalOpenPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.editor);
        buf.writeUtf(pkt.payload, 30000);
        buf.writeUtf(pkt.startNode, 32);
    }

    public static GalOpenPacket decode(FriendlyByteBuf buf) {
        return new GalOpenPacket(buf.readBoolean(), buf.readUtf(30000), buf.readUtf(32));
    }

    public static void handle(GalOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("galOpen", GalOpenPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
