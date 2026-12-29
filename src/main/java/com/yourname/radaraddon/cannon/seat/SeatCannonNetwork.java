package com.yourname.radaraddon.cannon.seat;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class SeatCannonNetwork {
    private static final String VERSION = "1";
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "seat_cannon"), () -> VERSION,
            VERSION::equals, VERSION::equals);

    private SeatCannonNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(0, SeatTriggerPacket.class, SeatTriggerPacket::encode, SeatTriggerPacket::decode,
                SeatTriggerPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
}
