package com.yourname.radaraddon.dhground;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** PL-024 B: own channel for rough ground; no main-channel slots (RadarAddonNetwork count unchanged). */
public final class DhGroundNetwork {
	/** 1: a client asks for tiles by their place; the server answers with heights and biomes. 2 (DH-B2-P2): tiles of several tiers, a tier byte before each tile in both packets. 3 (FAR-MESH): each tile also carries its colour codes (DhGroundColours: a byte, 0 none or 1 + palette size; the palette's biome numbers; SIDE x SIDE codes); the ask's count byte has a "colours wanted" top bit. 4: an ask with colours carries the camera (x double, y float, z double) and its way (x, z floats, blocks a second) after the count byte (DhGroundAhead; untrusted: not a number is none told, more than the answering range from the player is ignored, the way is cut to 2000 blocks a second). 7 (corner sampling, 11-25): each tile ends with its corners' heights (DhGroundTile.corners: a byte 0 none, or 1 and a byte each, the difference from the four cells' rounded mean, -128 and a short where it does not fit). Another version on the other side: Forge's handshake turns the connection away naming this channel (never read as the wrong layout). */
	public static final String VERSION = "7";
	public static final String CLIENT_HOOKS = "com.yourname.radaraddon.dhground.client.DhGroundClientHooks";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon", "dh_ground"), () -> VERSION, DhGroundChannelVersion::accepts, DhGroundChannelVersion::accepts);

	private DhGroundNetwork() {
	}

	public static void init() {
		CHANNEL.registerMessage(0, DhGroundAskPacket.class, DhGroundAskPacket::encode, DhGroundAskPacket::decode, DhGroundAskPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(1, DhGroundTilesPacket.class, DhGroundTilesPacket::encode, DhGroundTilesPacket::decode, DhGroundTilesPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}
}
