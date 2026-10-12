package com.yourname.radaraddon.voicechat;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.radio.RadioCommsHub;
import com.yourname.radaraddon.radio.RadioSession;
import com.yourname.radaraddon.vs2.VsShipCache;
import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Simple Voice Chat：PTT 时取消普通近距麦，按收听端墙屏方块世界坐标转发 Locational 包。
 * <p>
 * 仅在 voicechat 已安装时由 SVC 注解扫描加载。
 */
@ForgeVoicechatPlugin
public class RadarVoicechatPlugin implements VoicechatPlugin {

    public static final float RELAY_DISTANCE = 24.0f;

    private VoicechatApi api;

    @Override
    public String getPluginId() {
        return RadarAddonMod.MOD_ID + "_radio";
    }

    @Override
    public void initialize(VoicechatApi api) {
        this.api = api;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection senderConn = event.getSenderConnection();
        if (senderConn == null || api == null) return;

        java.util.UUID senderId = senderConn.getPlayer().getUuid();
        if (!RadioCommsHub.isPtt(senderId)) return;

        RadioSession tx = RadioCommsHub.get(senderId);
        if (tx == null || !tx.listening() || tx.displayPos == null) return;

        Object raw = senderConn.getPlayer().getPlayer();
        if (!(raw instanceof ServerPlayer senderMc)) return;
        ServerLevel level = senderMc.serverLevel();

        event.cancel();

        VoicechatServerApi serverApi = event.getVoicechat();
        MicrophonePacket mic = event.getPacket();
        Vec3 txWorld = VsShipCache.getBlockWorldPos(level, tx.displayPos);
        double maxRangeSq = RadioCommsHub.MAX_LINK_RANGE * RadioCommsHub.MAX_LINK_RANGE;

        for (RadioSession rx : RadioCommsHub.sessions()) {
            if (!rx.listening() || rx.freq != tx.freq) continue;
            if (rx.playerId.equals(senderId)) continue;

            ServerPlayer rp = level.getServer().getPlayerList().getPlayer(rx.playerId);
            if (rp == null || !rp.isAlive() || rp.level() != level) continue;

            Vec3 rxWorld = VsShipCache.getBlockWorldPos(level, rx.displayPos);
            if (rxWorld.distanceToSqr(txWorld) > maxRangeSq) continue;

            VoicechatConnection rxConn = serverApi.getConnectionOf(rx.playerId);
            if (rxConn == null || !rxConn.isConnected()) continue;

            LocationalSoundPacket packet = mic.locationalSoundPacketBuilder()
                    .position(api.createPosition(rxWorld.x, rxWorld.y, rxWorld.z))
                    .distance(RELAY_DISTANCE)
                    .build();
            serverApi.sendLocationalSoundPacketTo(rxConn, packet);
        }
    }
}
