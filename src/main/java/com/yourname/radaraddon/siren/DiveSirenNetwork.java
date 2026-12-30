package com.yourname.radaraddon.siren;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class DiveSirenNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "dive_siren"), () -> "1", "1"::equals, "1"::equals);

    public static void init() {
        CHANNEL.registerMessage(0, DiveSirenSetting.class, DiveSirenSetting::encode, DiveSirenSetting::decode,
                DiveSirenSetting::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, DiveSirenState.class, DiveSirenState::encode, DiveSirenState::decode,
                DiveSirenState::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static void send(ServerPlayer player, DiveSirenState packet) {
        if (player instanceof FakePlayer || player.connection == null) return;
        var connection = player.connection.connection;
        if (connection != null && connection.channel() != null && connection.isConnected() && CHANNEL.isRemotePresent(connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void configure(DiveSirenSetting packet) {
        CHANNEL.sendToServer(packet);
    }
    private DiveSirenNetwork() {}
}
