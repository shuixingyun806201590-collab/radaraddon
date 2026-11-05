package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * CITY-4 economy review M1 and its follow-up: whether a position is a Create / CBC fixture of a standing city (CampaignProtection
 * locks it: not mined, used, pushed or blown up). Top-level, it sits on the event and tick paths. A city's own builder is not
 * stopped by its own fixtures: a fixture cell still holding stone or earth when the city writes it would otherwise be "protected"
 * and never get its block.
 */
final class CampaignCityLock {
    private CampaignCityLock() {}

    /** /campaign cities undo in progress, per city place (CampaignCityBuild sets these). */
    static final boolean[] UNDO = new boolean[CampaignCityData.SLOTS];
    /** The city place whose builder is writing right now (its own fixtures do not lock against it), or -1. Server thread only. */
    static int writing = -1;

    static boolean fixture(ServerLevel l, BlockPos pos) {
        return CampaignCityData.get(l).fixture(pos.asLong(), UNDO, writing) && !railway(l, pos);
    }

    /** RAIL-2: the railway (track, station, buffer stop) stays free for the players' trains, a town saved before RAIL-2 too. */
    static boolean railway(ServerLevel l, BlockPos pos) {
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(l.getBlockState(pos).getBlock());
        return key != null && com.yourname.radaraddon.campaign.city.CityStation.railway(key.toString());
    }
}
