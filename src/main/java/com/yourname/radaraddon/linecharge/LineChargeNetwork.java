package com.yourname.radaraddon.linecharge;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Own channel for the UR-77 line charge: no main-channel slots (RadarAddonNetwork count unchanged). */
public final class LineChargeNetwork {
    public static final String VERSION="3"; // 1: snapshot + pure display blast event (UR77-1); 2: snapshot carries the fade tick, 1 m points (UR77-2); 3: snapshot carries the launch climb (UR77-3)
    public static final String CLIENT_HOOKS="com.yourname.radaraddon.linecharge.client.LineChargeClientHooks";
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","line_charge"),()->VERSION,VERSION::equals,VERSION::equals);
    private LineChargeNetwork(){}
    public static void init(){
        CHANNEL.registerMessage(0,LineChargeSyncPacket.class,LineChargeSyncPacket::encode,LineChargeSyncPacket::decode,LineChargeSyncPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1,LineChargeBlastPacket.class,LineChargeBlastPacket::encode,LineChargeBlastPacket::decode,LineChargeBlastPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
