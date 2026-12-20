package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCiws;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;

/**
 * SOLDIER-4A (PL-022 #14 #15): Minecraft side of SoldierThreats. Blasts: Forge's Detonate, plus CBC's fallback path
 * (strike.CbcExplosionHooks calls {@link #blast} only for an explosion that sent no Detonate - one registration either way);
 * the centre goes through BlastWorldPoint (a shipyard point becomes a world point, or the blast is dropped: TK-001); 3-D range;
 * the campaign's own rounds (stamped CampaignSource, or a soldier's) do not count. Aircraft: each second the squad's leader asks
 * CampaignCiws.pickAir for a player hull close and low (its own filter; pickAir already skips campaign hulls). Both write the
 * squad's SoldierDuck only; the soldiers read it in their own tick. Server thread; overworld; loaded chunks only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SoldierThreatEvents {
    private SoldierThreatEvents() {}

    @SubscribeEvent
    public static void detonate(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        Explosion x = e.getExplosion();
        if (x == null) return;
        blast(l, x.getPosition(), x.getExploder(), "detonate");
    }

    /** CBC fallback (an explosion without Detonate). */
    public static void blast(Level level, Explosion x) {
        if (level instanceof ServerLevel l && x != null) blast(l, x.getPosition(), x.getExploder(), "cbc-fallback");
    }

    static void blast(ServerLevel l, Vec3 at, Entity source, String via) {
        if (l.dimension() != Level.OVERWORLD || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
        Vec3 w = BlastWorldPoint.worldOrNull(l, at);
        if (w == null || l.getChunkSource().getChunkNow(Mth.floor(w.x) >> 4, Mth.floor(w.z) >> 4) == null) return;
        if(!(source instanceof FriendlySoldier))for(var s:FriendGroup.all(l)){
            if(s.isAlive() && SoldierThreats.blastHits(s.getX()-w.x,s.getY()+.9-w.y,s.getZ()-w.z)){
                s.motion.blast(s,l.getGameTime());
                s.motion.incident(s,l.getGameTime(),12);
            }
        }
        if(!own(source) && SiegeInfantry.anyAlive())SiegeInfantry.blast(l, w, l.getGameTime(), via);
    }

    /** The campaign's own fire: a soldier, or a round stamped CampaignSource. */
    static boolean own(Entity e) {
        // SOLDIER-4D1: SoldierSide.own for the campaign's (ENEMY) listeners - a soldier of ours, or a stamped round, as before
        return e != null && SoldierSide.own(SoldierSide.ENEMY, e instanceof SoldierBody b ? b.side() : SoldierSide.NONE, e.getPersistentData().contains("CampaignSource"));
    }

    /** Each second for a squad with members: a player hull low and close over its leader starts / extends the aircraft duck. */
    static void air(ServerLevel l, SoldierSquad q, Collection<? extends SoldierBody> members, long now) {
        q.duck.expire(now);
        SoldierBody lead = null;
        for (SoldierBody s : members) if (s.mob().isAlive() && (lead == null || s.member() < lead.member())) lead = s;
        if (lead == null || now < q.duck.airCoolUntil && q.duck.kind != SoldierThreats.AIR) return;
        double lx = lead.mob().getX(), lz = lead.mob().getZ();
        var a = CampaignCiws.pickAir(l, lead.mob().getEyePosition(), 0L, SoldierThreats.AIR_PICK, aim -> {
            Object raw = VS2ReflectionHelper.getLoadedShipById(l, aim.shipId());
            AABB box = raw == null ? null : VS2ReflectionHelper.getShipAABB(raw);
            if (box == null || !Double.isFinite(box.minY)) return false;
            double cx = (box.minX + box.maxX) / 2, cz = (box.minZ + box.maxZ) / 2;
            var c = l.getChunkSource().getChunkNow(Mth.floor(cx) >> 4, Mth.floor(cz) >> 4);
            if (c == null) return false;
            double ground = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(cx) & 15, Mth.floor(cz) & 15) + 1;
            return SoldierThreats.airQualifies(Math.hypot(aim.pos().x - lx, aim.pos().z - lz), box.minY - ground);
        });
        if (a != null && q.duck.air(now)) SiegeInfantry.call(q, members, lead, SoldierShout.DRONE, now);
    }
}
