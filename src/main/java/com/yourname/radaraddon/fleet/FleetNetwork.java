package com.yourname.radaraddon.fleet;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
/** Fleet compatibility plus mine depth input. No main-channel slots. */
public final class FleetNetwork {
 public static final String VERSION="16"; // 16: ART-INT-1 appended SEA_SPARROW_QUAD launcher and SEA_SPARROW (anti-missile) round. 15: appended S25O round / O25 persistent launcher
 public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon","fleet_assets"),()->VERSION,VERSION::equals,VERSION::equals);
 public static void init(){
  CHANNEL.registerMessage(0,NavalMineDepthPacket.class,NavalMineDepthPacket::encode,NavalMineDepthPacket::decode,
      NavalMineDepthPacket::handle,java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
 } private FleetNetwork(){}
}
