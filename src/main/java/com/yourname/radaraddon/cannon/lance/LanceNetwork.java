package com.yourname.radaraddon.cannon.lance;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 光矛独立通道 radaraddon:light_lance（不占主通道 RadarAddonNetwork 的编号）。
 * 版本 1：0 = LanceBeamPacket（服务端→客户端，光束起终点/阶段/热量/模块数）。
 */
public final class LanceNetwork {
    public static final String VERSION = "1";
    public static final String CLIENT_HOOKS = "com.yourname.radaraddon.cannon.lance.client.LanceClientHooks";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "light_lance"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static boolean done;

    private LanceNetwork() {}

    public static synchronized void init() {
        if (done) return;
        done = true;
        CHANNEL.registerMessage(0, LanceBeamPacket.class, LanceBeamPacket::encode, LanceBeamPacket::decode,
                LanceBeamPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
