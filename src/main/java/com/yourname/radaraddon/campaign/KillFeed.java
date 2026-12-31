package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.combat.ShipDamageKind;
import com.yourname.radaraddon.combat.HitMarkerServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kill notices for every enemy AI, not only campaign units (user 10-22: "击杀提示还是没有" after shooting TAOV AI).
 * TAOV reports a destroyed AI through TaovBattleUtils.updateDestruction (MixinTaovBattleDestruction); NO_MASS is the
 * definitive kill, as for company sweep contracts. The kill goes to the largest contributor in TAOV's own contribution
 * map (player UUID keys), else to the largest player damage our weapons reported for that hull in the last minute;
 * everyone else who contributed gets an assist. Campaign units notify from CampaignRewards; claim() keeps one notice per hull.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class KillFeed {
    private static final long HIT_MEMORY = 1200, SENT_MEMORY = 1200;
    private static final Map<Long, Long> SENT = new ConcurrentHashMap<>();
    private static final Map<Long, Map<UUID, Double>> HITS = new ConcurrentHashMap<>();
    private static final Map<Long, Long> HIT_AT = new ConcurrentHashMap<>();

    private KillFeed() {}

    /** TAOV reissues hull IDs after AIPool.discard returns. Never credit the next vehicle's kill to the old crew. */
    public static void pooled(long id) {
        HitMarkerServer.pooled(id);
        HITS.remove(id);
        HIT_AT.remove(id);
        SENT.remove(id);
    }

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        HITS.clear();
        HIT_AT.clear();
        SENT.clear();
    }

    /** First notice for this hull in the last minute: true. Campaign and TAOV paths both go through here. */
    static boolean claim(ServerLevel l, long shipId) {
        if (shipId <= 0) return true;
        long now = l.getGameTime();
        if (SENT.size() > 256) SENT.values().removeIf(t -> now - t > SENT_MEMORY);
        Long prev = SENT.putIfAbsent(shipId, now);
        if (prev == null) return true;
        if (now - prev > SENT_MEMORY) { SENT.put(shipId, now); return true; }
        return false;
    }

    /** Player damage our weapons did to a hull (fallback when TAOV has no contribution for it). */
    @SubscribeEvent
    public static void damage(ShipDamageEvent e) {
        // Only an attributed sinking is final. A generic loss may be storage or cleanup.
        if (e.kind==ShipDamageKind.SINK && e.targetShipId>0
                && CampaignRuntime.unit(e.level,e.targetShipId)==null
                && !com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(e.targetShipId)) {
            long source=e.attackerShipId>0?e.attackerShipId:ShipDamageEvents.launchAtHit(e.level,e.targetShipId,e.gameTime);
            if (e.attackerPlayer!=null || source>0)
                HitMarkerServer.vehicle(e.level,e.attackerPlayer==null?null:e.attackerPlayer.getUUID(),source,e.targetShipId,true);
        }
        UUID who = e.attackerPlayer != null ? e.attackerPlayer.getUUID() : CampaignCombat.crew(e.level, e.attackerShipId, e.targetShipId, e.gameTime);   // rack rounds: the launching crew
        if (who == null || e.targetShipId <= 0 || !(e.amount > 0)) return;
        long now = e.gameTime;
        if (HIT_AT.size() > 512) {
            for (var it = HIT_AT.entrySet().iterator(); it.hasNext(); ) {
                var row = it.next();
                if (now - row.getValue() > HIT_MEMORY) { HITS.remove(row.getKey()); it.remove(); }
            }
        }
        HITS.computeIfAbsent(e.targetShipId, k -> new ConcurrentHashMap<>()).merge(who, e.amount, Double::sum);
        HIT_AT.put(e.targetShipId, now);
    }

    /** Called reflectively from MixinTaovBattleDestruction (TAOV must not reference this mod's classes). */
    public static void onAiDestroyed(ServerLevel sl, Object blackboard, Object destroyType, BlockPos pos, long shipId) {
        if (sl == null || blackboard == null || shipId <= 0) return;
        try {
            com.yourname.radaraddon.observer.ReplayCombatHooks.taov(sl,shipId,pos,destroyType);
            if (!String.valueOf(destroyType).contains("NO_MASS")) return;
            boolean support = Boolean.TRUE.equals(field(blackboard, "isFriendly"));
            if (support) DispatchCombat.supportLost(sl,shipId);
            if (CampaignRuntime.enabled(sl) && CampaignRuntime.unit(sl, shipId) != null) return; // campaign settles its own kill
            Map<UUID, Double> share = new HashMap<>();
            Object raw = field(blackboard, "contribution");
            if (raw instanceof Map<?, ?> m) {
                for (var row : m.entrySet()) {
                    UUID id = uuid(row.getKey());
                    if (id != null && row.getValue() instanceof Number n && n.doubleValue() > 0) share.merge(id, n.doubleValue(), Double::sum);
                }
            }
            Long at = HIT_AT.get(shipId);
            if (share.isEmpty() && at != null && sl.getGameTime() - at <= HIT_MEMORY && HITS.containsKey(shipId)) share.putAll(HITS.get(shipId));
            HITS.remove(shipId);
            HIT_AT.remove(shipId);
            List<ServerPlayer> online = new ArrayList<>();
            UUID top = null;
            for (var row : share.entrySet()) {
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(row.getKey());
                if (p == null) continue;
                online.add(p);
                if (top == null || row.getValue() > share.get(top)) top = row.getKey();
            }
            if (!online.isEmpty() && !claim(sl, shipId)) return;
            String name = field(blackboard, "name") instanceof String label ? label : "";
            // On removal the live hull may already have lost its AI attachment. Keep the callback's own IFF.
            boolean friendly = support || Boolean.TRUE.equals(field(blackboard, "hired"));
            if (top!=null) {
                friendly |= HitMarkerServer.friendlyHull(sl,sl.getServer().getPlayerList().getPlayer(top),0,shipId);
                HitMarkerServer.confirmed(sl,top,shipId,friendly,name);
            }
            if (friendly) return;
            byte visual = visual(String.valueOf(field(blackboard, "type")), name);
            DispatchLoss.nativeKill(sl, shipId, visual, name, top, pos);
            for (ServerPlayer p : online) {
                if (!p.getUUID().equals(top) && HitMarkerServer.friendlyHull(sl,p,0,shipId)) continue;
                CampaignNetwork.sendKill(p, new CampaignKillPacket((byte) -1, visual, !p.getUUID().equals(top), 0, 0));
            }
        } catch (Throwable ignored) {
            // a notice must never break TAOV's destruction handling
        }
    }

    /** Destruction animation for a TAOV vehicle type ("taov:ship", "...plane", "...helicopter", ...). */
    static byte visual(String type, String name) {
        String t = (type == null ? "" : type).toLowerCase(Locale.ROOT), n = (name == null ? "" : name).toLowerCase(Locale.ROOT);
        if (t.contains("heli")) return 2;
        if (t.contains("ship") || t.contains("boat") || t.contains("naval")) return CampaignKillPacket.battleship(n) ? (byte) 5 : 3;
        if (t.contains("tank") || n.contains("tank") || n.contains("t-72") || n.contains("t72") || n.contains("坦克")) return 6;
        if (t.contains("bomb") || n.contains("bomb")) return 1;
        if (t.contains("plane") || t.contains("aircraft") || t.contains("fighter") || t.contains("jet")) return 0;
        return 4;
    }

    private static Object field(Object o, String name) {
        try { return o.getClass().getField(name).get(o); } catch (Throwable t) { return null; }
    }

    private static UUID uuid(Object key) {
        try { return key == null ? null : UUID.fromString(String.valueOf(key)); } catch (IllegalArgumentException e) { return null; }
    }
}
