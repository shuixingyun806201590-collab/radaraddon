package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dh.DhPoiServer;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundObjectServer;
import net.minecraft.server.level.ServerLevel;

/** Campaign demand and refresh boundary. Native DH owns its own queue; legacy FarMesh remains optional. */
public final class CampaignFarPreparation {
    private CampaignFarPreparation() {}

    static boolean nativeObserved(ServerLevel level, double x, double z, double extent) {
        return DhPoiServer.available(level) && DhPoiServer.observes(level, x, z, extent);
    }

    static boolean legacyObserved(ServerLevel level, double x, double z, double extent) {
        return DhGroundConfig.meshObjectsCities() && DhGroundConfig.meshObjectsGenerate()
                && DhGroundObjectServer.observes(level, x, z, extent);
    }

    static boolean observes(ServerLevel level, double x, double z, double extent) {
        return nativeObserved(level, x, z, extent) || legacyObserved(level, x, z, extent);
    }

    public static boolean hasBudget(ServerLevel level, boolean nativeDh) {
        if (!nativeDh) return level.getServer().getAverageTickTime() <= DhGroundConfig.meshObjectsGenerationMaxMspt();
        if (!DhPoiServer.hasBudget(level)) return false; // validates the live server/world before SavedData access
        CampaignSavedData campaign = CampaignSavedData.get(level);
        return campaign.enabled && !campaign.paused;
    }

    static boolean setBlock(ServerLevel level, net.minecraft.core.BlockPos pos,
                            net.minecraft.world.level.block.state.BlockState state, int flags) {
        boolean changed = level.setBlock(pos, state, flags);
        if (changed) changed(level, pos.getX() >> 4, pos.getZ() >> 4);
        return changed;
    }

    static void changed(ServerLevel level, int cx, int cz) {
        DhPoiServer.changed(level, cx, cz);
        DhGroundObjectServer.changed(level, cx, cz);
    }

    static boolean roadBlock(ServerLevel level, net.minecraft.core.BlockPos pos,
                             net.minecraft.world.level.block.state.BlockState state, int flags) {
        if (!setBlock(level,pos,state,flags)) return false;
        CampaignLoadedRoads.changed(level,pos.getX()>>4,pos.getZ()>>4);
        return true;
    }
}
