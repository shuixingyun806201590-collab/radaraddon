package com.yourname.radaraddon.limb;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): the walker driver's own channel {@code radaraddon:limb_drive} (the main
 * channel is full; new features take their own channel - 工作经验/lessons/network-capacity.md). Protocol 1: id 0
 * {@link LimbDrivePacket} (C2S: byte key bits W 1 / S 2 / A 4 / D 8 / jump 16 / sprint 32, var-int sequence). Protocol 2
 * (LIMB-7b): id 1 {@link LimbJointsPacket} (S2C: a walker on the new core's joint angles each tick). Protocol 3 (LIMB-10):
 * each limb's row in id 1 ends with its claw (float, 0 closed .. 1 open, NaN none) and what it holds (byte); id 2
 * {@link LimbTentaclePacket} (C2S: the driver's tentacle order); LIMB-11 protocol 4: {@link LimbStationPacket} (C2S: a
 * station's screen), {@link LimbStationStatePacket} (S2C: the control helmet's HUD). LIMB-12 protocol 5: the order MOVE
 * (11) in id 2; id 4 ends with the crawl (grips, metres left, why it waits). LIMB-13 protocol 6: id 5
 * {@link LimbStationViewPacket} (S2C: a station screen's tactical page). LIMB-14 protocol 7: each limb's row in id 1
 * ends with its joint speed (float deg/s, NaN: the walker's default) and flags (byte: 1 a strike / press, no clearance). Changing a
 * packet's fields, ids or meaning bumps the protocol. Registered from RadarAddonMod's common setup. Top-level class.
 */
public final class LimbDriveNetwork {
	// 19: normal claws also consume the server-verified FINAL_POSE without a second follower.
	private static final String PROTOCOL = "20";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "limb_drive"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private LimbDriveNetwork() {}

	public static String protocol() {
		return PROTOCOL;
	}

	public static void register() {
		if (ready) {
			return;
		}
		ready = true;
        BionicSounds.network();
        CHANNEL.registerMessage(6, LimbStudioPacket.class, LimbStudioPacket::encode,
                LimbStudioPacket::decode, LimbStudioPacket::handle, Optional.empty());
		CHANNEL.registerMessage(0, LimbDrivePacket.class, LimbDrivePacket::encode, LimbDrivePacket::decode, LimbDrivePacket::handle,
				Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(1, LimbJointsPacket.class, LimbJointsPacket::encode, LimbJointsPacket::decode, LimbJointsPacket::handle,
				Optional.of(NetworkDirection.PLAY_TO_CLIENT));
		// LIMB-10 (protocol 3): the driver's tentacle order from the wheel
		CHANNEL.registerMessage(2, LimbTentaclePacket.class, LimbTentaclePacket::encode, LimbTentaclePacket::decode, LimbTentaclePacket::handle,
				Optional.of(NetworkDirection.PLAY_TO_SERVER));
		// LIMB-11 (protocol 4): an order at a limb control station's screen; the control helmet's HUD state
		CHANNEL.registerMessage(3, LimbStationPacket.class, LimbStationPacket::encode, LimbStationPacket::decode, LimbStationPacket::handle,
				Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(4, LimbStationStatePacket.class, LimbStationStatePacket::encode, LimbStationStatePacket::decode, LimbStationStatePacket::handle,
				Optional.of(NetworkDirection.PLAY_TO_CLIENT));
		// LIMB-13 (protocol 6): the station screen's tactical page
		CHANNEL.registerMessage(5, LimbStationViewPacket.class, LimbStationViewPacket::encode, LimbStationViewPacket::decode, LimbStationViewPacket::handle,
				Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	/** Client: the driver's keys now (the server checks everything again). */
	public static void send(int keys, int seq) {
		CHANNEL.sendToServer(new LimbDrivePacket(keys, seq));
	}
}
