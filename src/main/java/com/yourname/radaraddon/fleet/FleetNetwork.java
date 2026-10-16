package com.yourname.radaraddon.fleet;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
/** Compatibility handshake only. State uses vanilla entity/BE synchronization; no main-channel slots. */
public final class FleetNetwork {
 public static final String VERSION="10";
 public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","fleet_assets"),()->VERSION,VERSION::equals,VERSION::equals);
 public static void init(){} private FleetNetwork(){}
}
