package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 节点近防炮（用户 10-20）：战役放下的 ai_ciws 方块走这里选目标，而不是 AI 近防炮原来的"打玩家导弹/飞机"。
 * 只打 RANGE 内的 VS 船/载具（不打战役自己的、TAOV AI 和系统船）和不在 VS 载具里的玩家；导弹、生物、掉落物一概不打。
 * 免战玩家（创造/旁观，未开 engage_creative）不打，他们在的船也不打。
 */
public final class CampaignCiws {
    private CampaignCiws(){}
    public static final double RANGE=300;
    /** 对步行玩家：每秒伤害（半秒结算一次，躲开原版受击无敌帧）；命中率随距离从 PK_NEAR 降到 PK_FAR。 */
    static final float PERSON_DPS=5f,PK_NEAR=.85f,PK_FAR=.25f;

    /** 这座 ai_ciws 是活着的战役近防炮部件（战役关掉后残留的方块恢复成普通 AI 近防炮）。 */
    public static boolean owns(ServerLevel l,BlockPos pos){
        if(!CampaignProtection.active(l))return false;
        CampaignUnit u=CampaignBases.at(l,pos);return u!=null&&u.kind==CampaignKind.CIWS&&u.alive();
    }

    /** An occupied site remains campaign-owned so that it cannot fall through to the generic AI gun. */
    public static boolean canFire(ServerLevel l, BlockPos pos) {
        CampaignUnit u = CampaignBases.at(l,pos);
        return u != null && u.kind == CampaignKind.CIWS && u.alive()
                && CampaignIff.armed(CampaignSavedData.get(l).nodes.get(u.node));
    }

    /** 射程内最近的 VS 船/载具；keep 仍有效就继续打它。 */
    @Nullable public static CiwsVsTargeting.Aim pickShip(ServerLevel l,Vec3 muzzle,long keep){return pickShip(l,muzzle,keep,RANGE);}
    /** Same rules with another reach (node Gepard / T-72, CampaignVehicleBlockEntity). */
    @Nullable public static CiwsVsTargeting.Aim pickShip(ServerLevel l,Vec3 muzzle,long keep,double range){
        CampaignSavedData d=CampaignSavedData.get(l);
        TargetIff station=TargetIff.at(l,muzzle);
        CiwsVsTargeting.Aim best=null;
        for(VsShipCache.CachedShip s:VsShipCache.queryAround(l,muzzle,range+64,Double.NEGATIVE_INFINITY)){
            CiwsVsTargeting.Aim a=aim(l,d,muzzle,s,range,station);if(a==null)continue;
            if(a.shipId()==keep)return a;
            if(best==null||a.dist()<best.dist())best=a;
        }
        return best;
    }
    /**
     * T-72: nearest ground or surface vehicle. Aircraft are skipped by TAOV's class and, for player-built ones TAOV does not
     * know, by height: hull bottom more than AIR_CLEARANCE above the ground or sea (user 10-23: tanks shot at aircraft).
     */
    @Nullable public static CiwsVsTargeting.Aim pickGround(ServerLevel l,Vec3 muzzle,long keep,double range){
        return pickGround(l,muzzle,keep,range,id->true);
    }
    @Nullable static CiwsVsTargeting.Aim pickGround(ServerLevel l,Vec3 muzzle,long keep,double range,java.util.function.LongPredicate allowed){
        CampaignSavedData d=CampaignSavedData.get(l);
        TargetIff station=TargetIff.at(l,muzzle);
        CiwsVsTargeting.Aim best=null;
        for(VsShipCache.CachedShip s:VsShipCache.queryAround(l,muzzle,range+64,Double.NEGATIVE_INFINITY)){
            CiwsVsTargeting.Aim a=aim(l,d,muzzle,s,range,station);if(a==null||!allowed.test(a.shipId())||a.aircraft()||airborne(l,a.shipId()))continue;
            if(a.shipId()==keep)return a;
            if(best==null||a.dist()<best.dist())best=a;
        }
        return best;
    }
    /**
     * PL-016 S8 shoulder SAM: nearest player aircraft (TAOV's class, or a hull flying above ground / sea) within range; same
     * exclusions as pickShip (campaign units, TAOV AI, system hulls, exempt players' vehicles).
     */
    @Nullable public static CiwsVsTargeting.Aim pickAir(ServerLevel l,Vec3 muzzle,long keep,double range){
        return pickAir(l,muzzle,keep,range,a->true);
    }
    /** As pickAir, only aircraft the caller can shoot at (ok: e.g. the town guns' 35-degree elevation and line of sight). */
    @Nullable public static CiwsVsTargeting.Aim pickAir(ServerLevel l,Vec3 muzzle,long keep,double range,java.util.function.Predicate<CiwsVsTargeting.Aim> ok){
        CampaignSavedData d=CampaignSavedData.get(l);
        TargetIff station=TargetIff.at(l,muzzle);
        CiwsVsTargeting.Aim best=null;
        for(VsShipCache.CachedShip s:VsShipCache.queryAround(l,muzzle,range+64,Double.NEGATIVE_INFINITY)){
            CiwsVsTargeting.Aim a=aim(l,d,muzzle,s,range,station);if(a==null||!a.aircraft()&&!airborne(l,a.shipId())||!ok.test(a))continue;
            if(a.shipId()==keep)return a;
            if(best==null||a.dist()<best.dist())best=a;
        }
        return best;
    }
    /** Hull bottom above ground/sea by more than CampaignIntel.AIR_CLEARANCE (unloaded ground counts as sea level). */
    public static boolean airborne(ServerLevel l,long id){
        Object raw=VS2ReflectionHelper.getLoadedShipById(l,id);AABB box=raw==null?null:VS2ReflectionHelper.getShipAABB(raw);
        return airborne(l,box);
    }
    /** Same terrain/sea comparison for an already resolved world-space hull. */
    public static boolean airborne(ServerLevel l,@Nullable AABB box){
        return airborne(l,box,null);
    }
    public static boolean airborne(ServerLevel l,@Nullable AABB box,com.yourname.radaraddon.radar.AirTargetDiagnostic diagnostic){
        if(box==null||!Double.isFinite(box.minY))return false;
        int x=net.minecraft.util.Mth.floor((box.minX+box.maxX)/2),z=net.minecraft.util.Mth.floor((box.minZ+box.maxZ)/2);
        double floor=l.getSeaLevel();var c=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(c!=null)floor=Math.max(floor,c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1);
        if(diagnostic!=null){diagnostic.bottom=box.minY;diagnostic.floor=floor;diagnostic.terrainLoaded=c!=null;}
        return CampaignIntel.airborne(box.minY,floor);
    }
    /** Ground infantry only. Preserve the general vehicle filters for every other caller. */
    public static java.util.List<CiwsVsTargeting.Aim> infantryGround(ServerLevel l,Vec3 eye,long keep,double range) {
        CampaignSavedData d = CampaignSavedData.get(l);
        TargetIff station=TargetIff.at(l,eye);
        var candidates = new java.util.ArrayList<CiwsVsTargeting.Aim>();
        for (var hull : VsShipCache.queryAround(l,eye,range+64,Double.NEGATIVE_INFINITY)) {
            boolean support = FriendlyArmor.campaignToken(l,hull.id()) != null;
            var a = support ? contact(l,d,eye,hull,range,true,station) : aim(l,d,eye,hull,range,station);
            if (a != null && !a.aircraft() && !airborne(l,a.shipId())) candidates.add(a);
        }
        candidates.sort(java.util.Comparator.comparingDouble(a -> a.shipId()==keep ? -1 : a.dist()));
        return candidates;
    }

    @Nullable private static CiwsVsTargeting.Aim aim(ServerLevel l,CampaignSavedData d,Vec3 muzzle,VsShipCache.CachedShip s,double range,TargetIff station){
        long id=s.id();if(id<=0||CampaignRuntime.unit(l,id)!=null||com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(id))return null;
        return contact(l,d,muzzle,s,range,false,station);
    }
    @Nullable private static CiwsVsTargeting.Aim contact(ServerLevel l,CampaignSavedData d,Vec3 muzzle,VsShipCache.CachedShip s,double range,boolean support,TargetIff station) {
        long id = s.id();
        if (station.friendly(l,id)) return null;
        Object raw=VS2ReflectionHelper.getLoadedShipById(l,id);
        if(raw==null && !support)raw=VS2ReflectionHelper.getShipById(l,id);
        if(raw==null||!support && com.yourname.radaraddon.shipyard.ShipYardOps.isAiOrSystemShip(raw))return null;
        for(ServerPlayer p:l.players())if(CampaignIntel.playerShip(p)==id&&CampaignIntel.exempt(d,p))return null; // never engage an exempt player's vehicle
        AABB box=VS2ReflectionHelper.getShipAABB(raw);Vec3 pos=support ? s.pos() : box!=null?CiwsVsTargeting.closestOnAabb(box,muzzle):s.pos();
        double dist=muzzle.distanceTo(pos);if(dist>range)return null;
        Vec3 vel=s.vel()!=null?s.vel():Vec3.ZERO;
        return new CiwsVsTargeting.Aim(id,pos,vel.scale(1.0/20.0),com.yourname.radaraddon.compat.taov.TaovAllyIff.isAircraft(l,id),dist);
    }

    /** 射程内最近的、不在 VS 载具里的玩家（步行、鞘翅、原版船/矿车等）。 */
    @Nullable public static ServerPlayer pickPerson(ServerLevel l,Vec3 muzzle,@Nullable UUID keep){return pickPerson(l,muzzle,keep,RANGE);}
    @Nullable public static ServerPlayer pickPerson(ServerLevel l,Vec3 muzzle,@Nullable UUID keep,double range){return pickPerson(l,muzzle,keep,range,false);}
    /** groundOnly: skip players in the air (elytra, falling, ...): the T-72 (user 10-23). */
    @Nullable public static ServerPlayer pickPerson(ServerLevel l,Vec3 muzzle,@Nullable UUID keep,double range,boolean groundOnly){
        CampaignSavedData d=CampaignSavedData.get(l);ServerPlayer best=null;double bestD=range*range;
        for(ServerPlayer p:l.players()){
            if(!p.isAlive()||p.isSpectator()||CampaignIntel.exempt(d,p)||CampaignIntel.playerShip(p)!=0)continue;
            if(groundOnly&&(p.isFallFlying()||CampaignIntel.airborne(l,p)))continue;
            double d2=p.position().distanceToSqr(muzzle);if(d2>range*range)continue;
            if(p.getUUID().equals(keep))return p;
            if(d2<bestD){bestD=d2;best=p;}
        }
        return best;
    }

    /** 一发打向玩家：按距离掷命中，每半秒结算一次伤害。返回 false = 这发没打中。 */
    public static boolean hitPerson(ServerLevel l,ServerPlayer p,Vec3 muzzle){return hitPerson(l,p,muzzle,RANGE);}
    public static boolean hitPerson(ServerLevel l,ServerPlayer p,Vec3 muzzle,double range){
        double dist=p.position().distanceTo(muzzle);
        float pk=(float)Math.max(PK_FAR,PK_NEAR-(PK_NEAR-PK_FAR)*dist/range);
        if(l.random.nextFloat()>pk)return false;
        if(l.getGameTime()%10==0)p.hurt(l.damageSources().generic(),PERSON_DPS/2f);
        return true;
    }
}
