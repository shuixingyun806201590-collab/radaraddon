package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * SOLDIER-2b (user 11-09 "搜索玩家"; stealth games' hearing stimulus - research note): a loud sound a real player makes (a shot, a
 * blast, a door - volume at least {@link #LOUD}; footsteps are far quieter) is heard by a besieged town's soldiers within
 * {@link #RADIUS} x volume blocks (at most {@link #MAX}), and becomes that town's last known spot when nothing fresher is known
 * (SoldierSearch.heard): squads near it go to look. Sounds at a player's entity, or within {@link #NEAR_PLAYER} blocks of one;
 * soldiers' own sounds never count. At most one sound a second is taken. Server only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SoldierHearing {
    public static final float LOUD = 0.8f;
    public static final double RADIUS = 24, MAX = 96, NEAR_PLAYER = 3;
    /**
     * SOLDIER-FIX1 (review H1): MIN_VALUE / 2, not MIN_VALUE - now - MIN_VALUE overflowed negative, so the once-a-second gate never
     * opened and the soldiers never heard anything since SOLDIER-2b. Reset on overworld unload (a new world's clock starts low).
     */
    private static long lastTick = Long.MIN_VALUE / 2;

    static void clear() {
        lastTick = Long.MIN_VALUE / 2;
    }

    private SoldierHearing() {}

    @SubscribeEvent
    public static void atEntity(PlayLevelSoundEvent.AtEntity e) {
        Entity src = e.getEntity();
        if (!(src instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel l) || !cheap(l, e.getNewVolume())) return;
        Vec3 w = SoldierPlayers.at(l, p);   // SOLDIER-FIX1: a seated player's sound is heard where the hull is
        if (w != null) take(l, p, w, e.getNewVolume());
    }

    @SubscribeEvent
    public static void atPosition(PlayLevelSoundEvent.AtPosition e) {
        if (!(e.getLevel() instanceof ServerLevel l) || !cheap(l, e.getNewVolume())) return;
        Vec3 at = e.getPosition();
        // SOLDIER-FIX1 (TK-004): a sound from a hull's block is in the shipyard: to the world, which must be in the world after
        if (at == null) return;
        if (!SoldierWhere.inWorld(at.x, at.z)) {
            at = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(l, at);
            if (at == null || !SoldierWhere.inWorld(at.x, at.z)) return;
        }
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            Vec3 w = SoldierPlayers.at(l, p);
            if (w != null && w.distanceToSqr(at) <= NEAR_PLAYER * NEAR_PLAYER) { take(l, p, at, e.getNewVolume()); return; }
        }
    }

    /** The cheap gates first (before any VS lookup): loud, overworld, siege on, not within the once-a-second throttle. */
    private static boolean cheap(ServerLevel l, float volume) {
        return volume >= LOUD && l.dimension() == Level.OVERWORLD && SiegeInfantry.enabledNow() && l.getGameTime() - lastTick >= 20;
    }

    private static void take(Level level, ServerPlayer p, Vec3 at, float volume) {
        if (!(level instanceof ServerLevel l) || volume < LOUD || level.dimension() != Level.OVERWORLD) return;
        if (!SiegeInfantry.enabledNow() || CampaignIntel.exempt(CampaignSavedData.get(l), p)) return;
        long now = l.getGameTime();
        if (now - lastTick < 20) return;
        lastTick = now;
        SiegeInfantry.heard(l, at.x, at.z, Math.min(MAX, RADIUS * Math.max(1, volume)), now);
    }
}
