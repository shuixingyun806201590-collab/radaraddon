package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityIdentity;
import com.yourname.radaraddon.campaign.city.CityParams;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * CITY-11 (user 11-03 "怎么让玩家更有探索的感觉 并且每个地点的城市有特色"): a player who rides into a campaign town (building or built)
 * sees its name as a title and its kind and province under it, once per entering; leaving takes 16 blocks beyond the town's edge,
 * so riding along the edge does not show it again and again. Vanilla title packets only; nothing saved (after a restart the
 * title shows on the next entering).
 */
final class CampaignCityAnnounce {
    /** Beyond the town's radius a player still counts as in it (no title again when riding along the edge). */
    static final int LEAVE = 16;
    /** The place (CampaignCityData) of the town each player is in, -1 outside every town. */
    private static final Map<UUID, Integer> IN = new HashMap<>();

    private CampaignCityAnnounce() {}

    /** Every second from {@link CampaignCities#build}: who entered which town. */
    static void tick(ServerLevel l, CampaignCityData cd) {
        for (ServerPlayer pl : l.players()) {
            UUID id = pl.getUUID();
            int was = IN.getOrDefault(id, -1);
            if (was >= 0 && built(cd, was) && Math.hypot(pl.getX() - cd.x[was], pl.getZ() - cd.z[was]) <= cd.radius[was] + LEAVE) continue;   // still in it
            int at = -1;
            for (int z = 0; z < CampaignCityData.SLOTS && at < 0; z++)
                if (built(cd, z) && Math.hypot(pl.getX() - cd.x[z], pl.getZ() - cd.z[z]) <= cd.radius[z]) at = z;
            if (at < 0) { IN.remove(id); continue; }
            String[] who = CampaignCityBuild.who(cd, at);
            if (who == null) continue;                               // its name is still being worked out: next second
            IN.put(id, at);
            if (who[0].isEmpty()) continue;
            pl.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
            pl.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(CityIdentity.zh(who[1], who[2], cd.radius[at] >= CityParams.CAPITAL_SAVED)).withStyle(ChatFormatting.GRAY)));
            pl.connection.send(new ClientboundSetTitleTextPacket(Component.literal(who[0]).withStyle(ChatFormatting.GOLD)));
        }
    }

    private static boolean built(CampaignCityData cd, int zone) {
        return cd.state[zone] == CampaignCityData.BUILDING || cd.state[zone] == CampaignCityData.BUILT;
    }

    static void clear() {
        IN.clear();
    }
}
