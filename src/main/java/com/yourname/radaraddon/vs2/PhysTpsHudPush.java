package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.network.PhysTpsHudPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

/** Push server PhysTPS to clients that opted into the overlay (dedicated-safe). */
public final class PhysTpsHudPush {

    public static final String NBT = "radaraddon_phys_hud";

    private PhysTpsHudPush() {}

    public static boolean enabled(ServerPlayer player) {
        return player != null && player.getPersistentData().getBoolean(NBT);
    }

    public static void set(ServerPlayer player, boolean on) {
        if (player == null) return;
        CompoundTag t = player.getPersistentData();
        t.putBoolean(NBT, on);
        sendOne(player, VS2ReflectionHelper.lastPipeline(), on);
        com.yourname.radaraddon.debug.AgentDebugLog.info(
                com.yourname.radaraddon.debug.AgentDebugLog.CAT_VSPHYS,
                "PhysTpsHudPush.set",
                on ? "phys hud on" : "phys hud off",
                "{\"name\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(player.getGameProfile().getName())
                        + "\"}");
    }

    public static boolean toggle(ServerPlayer player) {
        boolean on = !enabled(player);
        set(player, on);
        return on;
    }

    public static void tick(MinecraftServer server, VsPipelineMetrics m) {
        if (server == null) return;
        VsPipelineMetrics metrics = m == null
                ? VsPipelineMetrics.NONE : m;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!enabled(p)) continue;
            sendOne(p, metrics, true);
        }
    }

    public static void sendOne(ServerPlayer player, VsPipelineMetrics m, boolean show) {
        if (player == null) return;
        VsPipelineMetrics metrics = m == null
                ? VsPipelineMetrics.NONE : m;
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new PhysTpsHudPacket(metrics.tps(), metrics.running(), metrics.voxels(),
                        metrics.hooked(), show));
    }
}
