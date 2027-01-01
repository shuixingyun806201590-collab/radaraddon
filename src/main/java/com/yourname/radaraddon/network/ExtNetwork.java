package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 主通道只能有 256 个包。视奸图、馈源调频、诊断分块放这里，避免覆盖锁定包。
 */
public final class ExtNetwork {

    // 20 requires the synchronized throwable surface and the new flash envelope.
    private static final String PROTOCOL = "21"; // 17: pilot ARM memory, silent marks and active flight telemetry; append siege effects. 16: ARM poll auto-selects nearest boresight with 10-tick switch cooldown. 15: UUID-based rack drop visual. 14: moving rack flight audio.  13: TelGunnerAction HOIST_UP/DOWN/HOLD + HOOK_TOGGLE (BOOM-3 crane hook); 12: TelGunnerAction LUFF_UP/DOWN/HOLD (PL-011 boom luff hinge); 11: TelGunnerAction BOOM_OUT/IN/HOLD (PL-011 telescopic boom); 10: RackReleasePacket + slide (RLV-6); 9: RackReleasePacket (RLV-5 rack AAM drawn in its aircraft's frame); 8: ShipCoreCommand field 9 = draft (SH-4); 3: IrSeekerHudPacket (IR-R2); 4: ArmSeekerAction/Hud (pilot ARM seeker lock); 5: TelGunnerAction; 6: NavalGunFx (NG-D2); 7: ShipCoreCommand (SH-3 ship AI core screen)
    public static String protocol() { return PROTOCOL; }
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "ext"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals);
    private static int id = 0;
    private static boolean ready;

    private ExtNetwork() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(id++, PeekCamImagePacket.class,
                PeekCamImagePacket::encode, PeekCamImagePacket::decode, PeekCamImagePacket::handle);
        CHANNEL.registerMessage(id++, RadarFeedTunePacket.class,
                RadarFeedTunePacket::encode, RadarFeedTunePacket::decode, RadarFeedTunePacket::handle);
        CHANNEL.registerMessage(id++, RadarDiagChunkPacket.class,
                RadarDiagChunkPacket::encode, RadarDiagChunkPacket::decode, RadarDiagChunkPacket::handle);
        CHANNEL.registerMessage(id++, PeekCamRequestPacket.class,
                PeekCamRequestPacket::encode, PeekCamRequestPacket::decode, PeekCamRequestPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, IrSeekerHudPacket.class,
                IrSeekerHudPacket::encode, IrSeekerHudPacket::decode, IrSeekerHudPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, ArmSeekerActionPacket.class,
                ArmSeekerActionPacket::encode, ArmSeekerActionPacket::decode, ArmSeekerActionPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, ArmSeekerHudPacket.class,
                ArmSeekerHudPacket::encode, ArmSeekerHudPacket::decode, ArmSeekerHudPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, TelGunnerActionPacket.class,
                TelGunnerActionPacket::encode, TelGunnerActionPacket::decode, TelGunnerActionPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, NavalGunFxPacket.class,
                NavalGunFxPacket::encode, NavalGunFxPacket::decode, NavalGunFxPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, ShipCoreCommandPacket.class,
                ShipCoreCommandPacket::encode, ShipCoreCommandPacket::decode, ShipCoreCommandPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, RackReleasePacket.class,
                RackReleasePacket::encode, RackReleasePacket::decode, RackReleasePacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, RackFlightSoundPacket.class,
                RackFlightSoundPacket::encode, RackFlightSoundPacket::decode, RackFlightSoundPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, RackDropVisualPacket.class,
                RackDropVisualPacket::encode, RackDropVisualPacket::decode, RackDropVisualPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, SiegeFxPacket.class,
                SiegeFxPacket::encode, SiegeFxPacket::decode, SiegeFxPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, SoldierFlashPacket.class,
                SoldierFlashPacket::encode, SoldierFlashPacket::decode, SoldierFlashPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, MissionContactPacket.class,
                MissionContactPacket::encode, MissionContactPacket::decode, MissionContactPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
    }

    public static <T> void sendToClient(ServerPlayer player, T packet) {
        if (player == null || packet == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static <T> void sendToServer(T packet) {
        if (packet == null) return;
        if (FMLEnvironment.dist == Dist.CLIENT) {
            CHANNEL.sendToServer(packet);
        }
    }
}
