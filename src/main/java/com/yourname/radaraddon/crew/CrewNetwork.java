package com.yourname.radaraddon.crew;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Crew channel {@code radaraddon:crew} (TK-018 #14: the main channel is full; crew packets live here).
 * Protocol 1 (CREW-UI1): 0 = {@link CrewOrderPacket} (C2S, a command from the crew wheel).
 * Protocol 2 (CREW-P3): 1 = {@link CrewGunPacket} (C2S, the gun sight's intent), 2 = {@link CrewGunStatusPacket} (S2C, the
 * gun's state for the seated players).
 * Protocol 3 (CREW-P3S): {@link CrewGunPacket}'s flags byte gains bit 1 = manual traverse; 3 = {@link CrewGunOpticsPacket}
 * (S2C, the T0 gun scope on the vehicle's gun); 4 = {@link CrewGunZeroPacket} (C2S, a T0 scope's zero range from the crew view
 * or the item screen; user 11-18, added inside P3S before it merged, so still protocol 3). Both sides check with
 * {@code PROTOCOL::equals}: a 2 / 3 mix is refused at the login handshake (review L3').
 * Protocol 4 (SCOPE-M1): {@link CrewGunPacket}'s flags gain bit 2 lase / bit 3 lead dump / bit 4 last return;
 * {@link CrewGunOpticsPacket} gains kind and the modern scope's eyepiece offsets; {@link CrewGunStatusPacket} flags gain
 * 16 / 32 / 64 (shot known / shot HE / lead on); 5 = {@link CrewLaseResultPacket} (S2C, the M1 rangefinder's reading).
 * Protocol 5 (user 11-19, "第三人称也支持开炮"): {@link CrewGunPacket}'s flags gain bit 5 = third-person laying (the server lays
 * for the range along the line, as P3's mouse aim, even with an M1 sight).
 * Protocol 6 (CREW-DES-1, user 11-24 GHPC-style commander designation): 6 = {@link CrewDesignatePacket} (C2S, appended last);
 * {@link CrewGunStatusPacket} gains the designated point at its end (flag + x, y, z). Both sides must run the same jar.
 * Protocol 7: 7 = CrewAmmoSelectPacket; status gains ammoSelection and flag 128 locks selection from the first ram until firing.
 * Protocol 8: vehicle radar power (C2S id 8), status control flags for rack turrets and radar. Protocol 9: weapon selection C2S id 9 / bounded list S2C id 10; explicit fire-mode flags.
 * Protocol 10: persistent named groups and revision. Protocol 11: weapon tools C2S id 11; id 10 carries tool capabilities/state and epoch.
 * Protocol 12: vehicle radar actions C2S id 12, measured contact page S2C id 13; reason 13 = radar launch permission.
 * Protocol 13: selected-weapon GPS C2S id 14/S2C id 15, tools GPS bit 16, reasons 14/15. Next free id: 16.
 * Protocol 14: full-size modular missiles, reason 16 = fuel incomplete; packet fields and ids unchanged.
 * Protocol 15: flight profile C2S id 16 / S2C id 17, tools PROFILE bit 32. Next free id: 18.
 * Protocol 16: target S2C id 15 includes a launch-preparation lock. Registrations unchanged.
 * Changing a packet's fields / ids / meaning on either side raises the protocol. Top-level.
 */
public final class CrewNetwork {
    private static final String PROTOCOL = "24"; // Vehicle console and crew management, ids 28..29
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "crew"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static boolean ready;

    private CrewNetwork() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(0, CrewOrderPacket.class, CrewOrderPacket::encode, CrewOrderPacket::decode,
                CrewOrderPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, CrewGunPacket.class, CrewGunPacket::encode, CrewGunPacket::decode,
                CrewGunPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, CrewGunStatusPacket.class, CrewGunStatusPacket::encode, CrewGunStatusPacket::decode,
                CrewGunStatusPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, CrewGunOpticsPacket.class, CrewGunOpticsPacket::encode, CrewGunOpticsPacket::decode,
                CrewGunOpticsPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, CrewGunZeroPacket.class, CrewGunZeroPacket::encode, CrewGunZeroPacket::decode,
                CrewGunZeroPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(5, CrewLaseResultPacket.class, CrewLaseResultPacket::encode, CrewLaseResultPacket::decode,
                CrewLaseResultPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, CrewDesignatePacket.class, CrewDesignatePacket::encode, CrewDesignatePacket::decode,
                CrewDesignatePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(7, CrewAmmoSelectPacket.class, CrewAmmoSelectPacket::encode, CrewAmmoSelectPacket::decode,
                CrewAmmoSelectPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(8, CrewRadarPacket.class, CrewRadarPacket::encode, CrewRadarPacket::decode,
                CrewRadarPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(9, CrewWeaponPacket.class, CrewWeaponPacket::encode, CrewWeaponPacket::decode,
                CrewWeaponPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(10, CrewWeaponListPacket.class, CrewWeaponListPacket::encode, CrewWeaponListPacket::decode,
                CrewWeaponListPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(11, CrewWeaponToolPacket.class, CrewWeaponToolPacket::encode, CrewWeaponToolPacket::decode,
                CrewWeaponToolPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(12, CrewRadarActionPacket.class, CrewRadarActionPacket::encode, CrewRadarActionPacket::decode,
                CrewRadarActionPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(13, CrewRadarFramePacket.class, CrewRadarFramePacket::encode, CrewRadarFramePacket::decode,
                CrewRadarFramePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(14, CrewWeaponTargetPacket.class, CrewWeaponTargetPacket::encode, CrewWeaponTargetPacket::decode,
                CrewWeaponTargetPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(15, CrewWeaponTargetStatePacket.class, CrewWeaponTargetStatePacket::encode, CrewWeaponTargetStatePacket::decode,
                CrewWeaponTargetStatePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(16, CrewWeaponProfilePacket.class, CrewWeaponProfilePacket::encode, CrewWeaponProfilePacket::decode,
                CrewWeaponProfilePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(17, CrewWeaponProfileStatePacket.class, CrewWeaponProfileStatePacket::encode, CrewWeaponProfileStatePacket::decode,
                CrewWeaponProfileStatePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(18, CrewOpticalEnterPacket.class, CrewOpticalEnterPacket::encode, CrewOpticalEnterPacket::decode,
                CrewOpticalEnterPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(19, CrewIrStatePacket.class, CrewIrStatePacket::encode, CrewIrStatePacket::decode,
                CrewIrStatePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(20, CrewArmActionPacket.class, CrewArmActionPacket::encode, CrewArmActionPacket::decode,
                CrewArmActionPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(21, CrewArmStatePacket.class, CrewArmStatePacket::encode, CrewArmStatePacket::decode,
                CrewArmStatePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(22, CrewWeaponMemberPacket.class, CrewWeaponMemberPacket::encode, CrewWeaponMemberPacket::decode,
                CrewWeaponMemberPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(23, CrewWeaponMemberPagePacket.class, CrewWeaponMemberPagePacket::encode, CrewWeaponMemberPagePacket::decode,
                CrewWeaponMemberPagePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(24, CrewFlightPacket.class, CrewFlightPacket::encode, CrewFlightPacket::decode,
                CrewFlightPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(25, CrewFlightPagePacket.class, CrewFlightPagePacket::encode, CrewFlightPagePacket::decode,
                CrewFlightPagePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(26, CrewFlightEnterPacket.class, CrewFlightEnterPacket::encode, CrewFlightEnterPacket::decode,
                CrewFlightEnterPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(27, CrewFlightPosePacket.class, CrewFlightPosePacket::encode, CrewFlightPosePacket::decode,
                CrewFlightPosePacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(28, CrewConsoleAction.class, CrewConsoleAction::encode, CrewConsoleAction::decode,
                CrewConsoleAction::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(29, CrewConsoleState.class, CrewConsoleState::encode, CrewConsoleState::decode,
                CrewConsoleState::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToServer(Object pkt) {
        CHANNEL.sendToServer(pkt);
    }
}
