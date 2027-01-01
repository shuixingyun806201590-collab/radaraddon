package com.yourname.radaraddon.dhground;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** PL-024 B: own channel for rough ground; no main-channel slots (RadarAddonNetwork count unchanged). */
public final class DhGroundNetwork {
	/** 1: a client asks for tiles by their place; the server answers with heights and biomes. 2 (DH-B2-P2): tiles of several tiers, a tier byte before each tile in both packets. 3 (FAR-MESH): each tile also carries its colour codes (DhGroundColours: a byte, 0 none or 1 + palette size; the palette's biome numbers; SIDE x SIDE codes); the ask's count byte has a "colours wanted" top bit. 4: an ask with colours carries the camera (x double, y float, z double) and its way (x, z floats, blocks a second) after the count byte (DhGroundAhead; untrusted: not a number is none told, more than the answering range from the player is ignored, the way is cut to 2000 blocks a second). 7 (corner sampling, 11-25; message 2, FM2-1b: true columns, DhGroundTruthPacket): each tile ends with its corners' heights (DhGroundTile.corners: a byte 0 none, or 1 and a byte each, the difference from the four cells' rounded mean, -128 and a short where it does not fit). Another version on the other side: Forge's handshake turns the connection away naming this channel (never read as the wrong layout). */
	/** v17: paired colour planes and one world catalogue on id 8. */
	public static final String VERSION = DhGroundChannelVersion.VERSION;
	public static final String CLIENT_HOOKS = "com.yourname.radaraddon.dhground.client.DhGroundClientHooks";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon", "dh_ground"), () -> VERSION, DhGroundChannelVersion::accepts, DhGroundChannelVersion::accepts);

	private DhGroundNetwork() {
	}

	/**
	 * v7 on: each packet starts with its layout's number (AIRC 11-25: room for a later version to connect, skip what it cannot
	 * read and say so, instead of Forge turning the connection away). Today another channel version is still turned away.
	 */
	public static final int FORMAT = 17;
	private static volatile boolean saidFormat;

	/** Is `format` this layout? Else said once in the log, and the packet is skipped. */
	static boolean sameFormat(int format, String what) {
		if (format == FORMAT) return true;
		if (!saidFormat) {
			saidFormat = true;
			com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DhGround] the other side sends far ground {} in layout {}, this side reads {}: radaraddon differs between server and client; far ground skipped (both need the same radaraddon jar)", what, format, FORMAT);
		}
		return false;
	}

	public static void init() {
		CHANNEL.registerMessage(0, DhGroundAskPacket.class, DhGroundAskPacket::encode, DhGroundAskPacket::decode, DhGroundAskPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(1, DhGroundTilesPacket.class, DhGroundTilesPacket::encode, DhGroundTilesPacket::decode, DhGroundTilesPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
		// (v7, FM2-1b: true columns)
		CHANNEL.registerMessage(2, DhGroundTruthPacket.class, DhGroundTruthPacket::encode, DhGroundTruthPacket::decode, DhGroundTruthPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, DhGroundRadiusPacket.class, DhGroundRadiusPacket::encode, DhGroundRadiusPacket::decode, DhGroundRadiusPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, DhGroundFlightPreferencePacket.class, DhGroundFlightPreferencePacket::encode, DhGroundFlightPreferencePacket::decode, DhGroundFlightPreferencePacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(5, DhGroundObjectPacket.class, DhGroundObjectPacket::encode, DhGroundObjectPacket::decode, DhGroundObjectPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, DhGroundObjectDemandPacket.class, DhGroundObjectDemandPacket::encode, DhGroundObjectDemandPacket::decode, DhGroundObjectDemandPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(8, DhGroundLandscapePacket.class, DhGroundLandscapePacket::encode, DhGroundLandscapePacket::decode, DhGroundLandscapePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(7, DhPoiDemandPacket.class, DhPoiDemandPacket::encode, DhPoiDemandPacket::decode, DhPoiDemandPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
	}
}

