package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignVenue;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** World generation belongs to the save. Only the venue and the simulation can change live. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class EventVenue {
    private EventVenue() {}

    public static String apply(MinecraftServer server, boolean enabled) {
        var level=server.overworld();
        var terrain=TerrainWorldSnapshot.capture(server,level.getSeed());
        if(enabled && !usable(terrain))
            return "当前世界没有可用的大陆地形，请使用开启大陆地形的新世界。原存档未修改。";
        CampaignVenue.configure(level,enabled,terrain);
        return "";
    }

    private static boolean usable(TerrainWorldSnapshot t) {
        return t!=null && t.guide()!=null && t.polygonX().length==12 && t.polygonZ().length==12;
    }

    @SubscribeEvent public static void resume(ServerStartingEvent event) {
        var server=event.getServer();
        var level=server.overworld();
        if(!EventPlatform.continent(level))return;
        var terrain=TerrainWorldSnapshot.capture(server,level.getSeed());
        // If the terrain pack was removed while offline, keep combat paused until explicitly released.
        CampaignVenue.configure(level,true,usable(terrain)?terrain:null);
    }
}
