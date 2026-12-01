package com.yourname.radaraddon.quad;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

/** Isolated S2C inventory updates for moving quad frames; main/crew channel ids are unaffected. */
public final class QuadNetwork {
    private static final String VERSION="1";
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","quad"),()->VERSION,VERSION::equals,VERSION::equals);
    private QuadNetwork() {}
    public static void register() {
        CHANNEL.registerMessage(0,QuadSyncPacket.class,QuadSyncPacket::encode,QuadSyncPacket::decode,QuadSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
