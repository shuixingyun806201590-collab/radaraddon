package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Send the same bounded snapshot to all observers, including players without an intel screen.
 * One heartbeat per second while active. No world references or per-player histories retained. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class NukeFalloutSync {
    private static boolean wasActive;
    private NukeFalloutSync() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD || level.getGameTime() % 20 != 0
                || !VsPhysics.isLiveLevel(level) || level.players().isEmpty()) return;
        CampaignSavedData data = CampaignSavedData.get(level);
        boolean active = data.enabled && !data.ruins.isEmpty();
        if (!active && !wasActive) return;
        wasActive = active;
        if(active) DispatchWire.rainfall(level,data);
        else data.dispatch.raining.clear();
        NukeFalloutPacket snapshot = active ? make(level, data) : NukeFalloutPacket.CLEAR;
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (player.serverLevel()!=level || player.connection==null
                    || player instanceof net.minecraftforge.common.util.FakePlayer) continue;
            var connection=player.connection.connection;
            if (connection!=null && connection.channel()!=null && connection.isConnected())
                CampaignNetwork.fallout(player, snapshot);
        }
    }

    static NukeFalloutPacket make(ServerLevel level, CampaignSavedData data) {
        var zones = new ArrayList<FalloutZone>();
        for (int i=0; i<data.ruins.size(); i++) {
            var d = data.ruins.get(i);
            long left = data.ruinUntil.get(i) - data.clock;
            if (left > 0 && d.y <= 4096)
                zones.add(new FalloutZone(d.x, d.z, d.y, (int)Math.min(NukeRules.DURATION, left)));
        }
        if (zones.isEmpty()) return NukeFalloutPacket.CLEAR;
        var towns = new ArrayList<FalloutZone>();
        CampaignCityData cd = CampaignCityData.get(level);
        for (int i=0; i<cd.x.length; i++) {
            if (cd.radius[i] < 1 || cd.radius[i] > 4096 || !CampaignCityBuild.operational(cd,i)) continue;
            long left = CampaignNuke.remaining(data, cd.x[i], cd.z[i]);
            if (left > 0) towns.add(new FalloutZone(cd.x[i], cd.z[i], cd.radius[i], (int)Math.min(NukeRules.DURATION, left)));
        }
        return new NukeFalloutPacket(zones, towns);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { wasActive = false; }
}
