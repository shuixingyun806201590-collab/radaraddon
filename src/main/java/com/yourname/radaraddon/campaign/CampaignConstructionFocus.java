package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;
/** Short-lived driving demand; never a request to load the complete route. */
record CampaignConstructionFocus(ServerLevel level, double x, double z, double goalX, double goalZ, long expires) {}
