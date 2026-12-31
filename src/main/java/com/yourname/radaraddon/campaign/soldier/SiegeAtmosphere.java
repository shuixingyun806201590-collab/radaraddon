package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.SiegeFxPacket;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.vs2.ShipyardBand;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;

/** Nearby combat cues and per-front scheduling. The radio pipeline owns mortar flight and impact. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SiegeAtmosphere {
    private static final Map<ServerLevel, SiegeAtmosphere> LEVELS = new IdentityHashMap<>();
    private final Map<Integer, BattleRhythm> fronts = new HashMap<>();
    private final Map<UUID, BattleBudget> viewers = new HashMap<>();
    private final long[] sent = new long[7];
    private long machine, walls;
    private int serial;

    private static SiegeAtmosphere state(ServerLevel l) {
        return LEVELS.computeIfAbsent(l, ignored -> new SiegeAtmosphere());
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l) LEVELS.remove(l);
    }

    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p)
            for (SiegeAtmosphere s : LEVELS.values()) s.viewers.remove(p.getUUID());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent e) { LEVELS.clear(); }

    public static void observe(ServerLevel l, int slot, SiegeCity city, SiegeSectors sec, SiegeTally tally, int contact) {
        int phase = city.director.phase;
        int best = 0;
        Vec3 center = null;
        if (city.away == 0 && !city.won() && (phase == SiegeDirector.PEAK || phase == SiegeDirector.BUILD)) {
            for (int i = 0; i < city.sectors; i++) {
                if (tally.players[i] == 0) continue;
                SiegeZone a = sec.zones.get(i);
                for (int j = 0; j < city.sectors; j++) {
                    if (i != j && (!sec.touch[i][j] || tally.enemies[j] == 0)) continue;
                    int score = tally.enemies[j] * (i == j ? 3 : 1);
                    if (score == 0 && contact == 0 && phase != SiegeDirector.PEAK) continue;
                    score += tally.players[i];
                    if (score <= best) continue;
                    SiegeZone b = sec.zones.get(j);
                    Vec3 at = new Vec3((a.x + b.x) * .5, a.level + 1, (a.z + b.z) * .5);
                    if (!SoldierPlayers.nearXZ(l, at, 150)) continue;
                    best = score;
                    center = at;
                }
            }
        }
        front(l, slot, center == null ? -1 : phase, center);
    }

    public static void front(ServerLevel l, int slot, int phase, Vec3 center) {
        if (center == null || (phase != SiegeDirector.BUILD && phase != SiegeDirector.PEAK)
                || !SoldierPlayers.nearXZ(l, center, 150)) {
            SiegeAtmosphere s = LEVELS.get(l);
            if (s != null) {
                var front = s.fronts.get(slot);
                if (front != null && front.cooling(l.getGameTime())) front.step(l.getGameTime(), -1, 0);
                else s.fronts.remove(slot);
            }
            return;
        }
        SiegeAtmosphere s = state(l);
        long now = l.getGameTime();
        BattleRhythm r = s.fronts.computeIfAbsent(slot, n -> new BattleRhythm(((long)n << 32) ^ now));
        r.x = center.x;
        r.z = center.z;
        var cfg = CampaignSavedData.get(l).config;
        int mask = r.step(now, phase, cfg.ticks("siege_mortar_cooldown"));
        if ((mask & BattleRhythm.SIGNAL) != 0) s.send(l, WHISTLE, 0, center, center, 120);
        if ((mask & BattleRhythm.BED) != 0) {
            double angle = r.random.nextDouble(2 * Math.PI);
            Vec3 ray = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            s.send(l, BED, phase, center.add(ray.scale(12)), center.subtract(ray.scale(49)), 125);
        }
        int rounds = (int)cfg.get("siege_mortar_rounds");
        if (rounds == 0 || (mask & (BattleRhythm.NEAR | BattleRhythm.FAR)) == 0) return;
        boolean far = (mask & BattleRhythm.FAR) != 0;
        for (int k = 0; k < 5; k++) {
            double a = r.random.nextDouble(2 * Math.PI), distance = far ? r.random.nextDouble(43, 79) : r.random.nextDouble(9, 28);
            double dx = Math.cos(a), dz = Math.sin(a);
            int x = (int)Math.floor(center.x + dx * distance), z = (int)Math.floor(center.z + dz * distance);
            var chunk = l.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) continue;
            int y = 1 + chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
            if (y <= l.getMinBuildHeight() || y >= l.getMaxBuildHeight()) continue;
            Vec3 end = new Vec3(x + .5, y + .1, z + .5);
            double reach = far ? 116 : 69;
            s.sent[far ? DISTANT : MORTAR] += MiluStrikeOps.siegeVolley(l, end.add(-dz * reach, 4, dx * reach),
                    end, rounds, cfg.get("siege_mortar_power"));
            break;
        }
    }

    /** Delegated rounds call onHit directly, without posting a projectile impact event. */
    public static void contact(Projectile bullet, HitResult hit) {
        if (!(bullet.level() instanceof ServerLevel l) || !(bullet.getOwner() instanceof SoldierBody soldier)
                || hit == null || hit.getType() == HitResult.Type.MISS || !VsPhysics.isLiveLevel(l)) return;
        int flags = hit instanceof EntityHitResult e && e.getEntity() instanceof net.minecraft.world.entity.LivingEntity ? HIT : WALL;
        if (soldier.kind() == SoldierKind.LMG) flags |= MG;
        Vec3 at = hit.getLocation();
        if (ShipyardBand.maybeShipyardBlock((int)Math.floor(at.x), (int)Math.floor(at.z))) {
            at = BlastWorldPoint.worldOrNull(l, at);
            if (at == null) return;
        }
        state(l).send(l, DUST, flags, at.subtract(bullet.getDeltaMovement().normalize()), at, 72);
    }

    static void call(ServerLevel l, Vec3 at, int delivery) {
        if (delivery > 0) state(l).send(l, VOICE, delivery, at, at, 30);
    }

    public static void charge(ServerLevel l, Vec3 pos) {
        state(l).send(l, WHISTLE, 0, pos, pos, 120);
    }

    /** One shared seed per wave. The second point is behind the firing line. */
    public static void trenchCharge(ServerLevel l, Vec3 front, Vec3 rear) {
        state(l).send(l, WHISTLE, 0, front, rear, 336 + 28);
    }

    static void shot(ServerLevel l, Vec3 a, Vec3 b, int detail) {
        if (l.players().isEmpty()) return;
        SiegeAtmosphere s = state(l);
        long now = l.getGameTime();
        for (BattleRhythm r : s.fronts.values()) {
            double dx = r.x - a.x, dz = r.z - a.z;
            if (dx*dx + dz*dz < 145*145) r.record(now);
        }
        s.send(l, SHOT, detail, a, b, 512);
    }

    private void send(ServerLevel l, int type, int detail, Vec3 a, Vec3 b, int range) {
        double len = a.distanceToSqr(b);
        if (!Double.isFinite(len) || len >= 255.99 * 255.99 || Math.abs(a.x) > 30_000_000
                || Math.abs(a.z) > 30_000_000 || Math.abs(a.y) > 1_000_000) return;
        SiegeFxPacket packet = null;
        long now = l.getGameTime();
        for (ServerPlayer p : l.players()) {
            if (FarCoordEntityGuard.isForgeFakePlayer(p)) continue;
            Vec3 at = SoldierPlayers.at(l, p);
            if (at == null) continue;
            double dist = a.distanceToSqr(at);
            if (type == SHOT && len > 0 && dist > 96 * 96) {
                Vec3 ab = b.subtract(a);
                double fraction = Math.min(1, Math.max(0, at.subtract(a).dot(ab) / len));
                dist = at.distanceToSqr(a.add(ab.scale(fraction)));
            }
            if (dist > range * range) continue;
            var budget = viewers.computeIfAbsent(p.getUUID(), ignored -> new BattleBudget());
            if (type == WHISTLE && len > 0 ? !budget.trench(now)
                    : !budget.allow(now, type, detail, type == SHOT && dist > 96 * 96)) continue;
            if (packet == null) packet = new SiegeFxPacket(type, detail, a, b, ++serial * 0x9e3779b9);
            ExtNetwork.sendToClient(p, packet);
            sent[type]++;
            if (type == SHOT && (detail & MG) != 0) machine++;
            if ((type == SHOT || type == DUST) && (detail & WALL) != 0) walls++;
        }
    }

    public static String sample(ServerLevel l) {
        SiegeAtmosphere s = state(l);
        return "shot=" + s.sent[SHOT] + " mg=" + s.machine + " wall=" + s.walls + " mortar=" + s.sent[MORTAR]
                + " distant=" + s.sent[DISTANT] + " whistle=" + s.sent[WHISTLE] + " bed=" + s.sent[BED] + " voice=" + s.sent[VOICE];
    }
}
