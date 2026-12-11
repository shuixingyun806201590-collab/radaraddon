package com.yourname.radaraddon.weather.net;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Separate, explicitly versioned channel. Existing weapon and DH packet layouts stay untouched. */
public final class WeatherNetwork {
    // Version 3 shares the rarer storm field; older clients must not render different weather rules.
    public static final String VERSION="3";
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","regional_weather"),()->VERSION,VERSION::equals,VERSION::equals);
    private WeatherNetwork(){}
    public static void init(){
        CHANNEL.registerMessage(0,WeatherSnapshotPacket.class,WeatherSnapshotPacket::encode,
                WeatherSnapshotPacket::decode,WeatherSnapshotPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
