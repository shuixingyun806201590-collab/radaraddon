package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.radar.OwnAirframe;
import com.yourname.radaraddon.sensor.AirframeGraph;
import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.guidance.aam.DecoySim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 导引头视场采样：从弹位置沿光轴收集锥内热源。只读已有缓存/已加载实体，不加载区块。
 * 来源：VS 船/飞机、玩家与生物（≤ LIVING_RANGE）、干扰弹、战役虚拟单位、太阳；排除发射平台与发射者（离轨前）。
 */
public final class IrSceneScan {
    public static final double LIVING_RANGE=160;
    /** 遮挡检测只做最热的几个。 */
    public static final int OCCLUSION_CHECKS=8;
    /** 下视且热源离地低于此高度：叠加地面热背景。 */
    public static final double CLUTTER_ALT=30;
    private IrSceneScan(){}

    /** 在飞导弹：排除发射平台，离轨 60 tick 内排除发射者。 */
    public static List<IrHeatSource> scan(ServerLevel l,Entity missile,Vec3 pos,Vec3 axis,double halfDeg,IrSeekerSpec spec){
        long launch=com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile);
        UUID owner=missile.tickCount<60?com.yourname.radaraddon.campaign.CampaignCombat.owner(missile):null;
        return scan(l,pos,axis,halfDeg,spec,launch,owner,com.yourname.radaraddon.radar.AirTargetCheck.airOnly(missile));
    }

    public static List<IrHeatSource> scan(ServerLevel l,Vec3 pos,Vec3 axis,double halfDeg,IrSeekerSpec spec,long ownShip,UUID ownEntity){
        return scan(l,pos,axis,halfDeg,spec,ownShip,ownEntity,false);
    }

    /**
     * 通用采样（在飞导弹与发射前挂架/单兵导引头共用）。
     * @param ownShip 本平台船号（不算热源）；@param ownEntity 发射者（不算热源），可为 null
     * @param airOnly AIR-GND-1：机载空空弹 / 机载红外挂架只看空中热源（船/生物/战役单位按 AirTargetCheck），热焰与太阳照旧。
     *                单兵/舰载/陆基防空传 false，行为不变。
     */
    public static List<IrHeatSource> scan(ServerLevel l,Vec3 pos,Vec3 axis,double halfDeg,IrSeekerSpec spec,long ownShip,UUID ownEntity,boolean airOnly){
        List<IrHeatSource> out=new ArrayList<>();
        double cosHalf=Math.cos(Math.toRadians(Math.min(89,halfDeg+1.5))),rangeSq=spec.range*spec.range;
        // Rounding a point on the range sphere can put its squared length one ULP above the boundary.
        boolean aircraftRack = airOnly && spec == IrSeekerSpec.AIRCRAFT_RACK;
        boolean aircraftHull = airOnly && spec.aircraftHullHeat;
        if (aircraftHull) rangeSq = Math.nextUp(rangeSq);
        long[] ownParts = aircraftHull ? OwnAirframe.members(l, ownShip) : AirframeGraph.NONE;
        // VS ships and aircraft: one shared per-tick snapshot, no per-scan query/sort
        IrSceneShipsSnap snap=IrSceneShips.get(l);
        IrProbeSample probe = IrProbeSample.current();
        if (probe != null) probe.scan(ownShip, snap.size(), spec.range, halfDeg);
        for (int i = 0; i < snap.size(); i++) {
            long id = snap.id(i);
            if (id == ownShip || id == 0 || AirframeGraph.contains(ownParts, id)) {
                if (probe != null) probe.hull(id, null, Double.NaN, Double.NaN, id == ownShip ? "本机" : "本机附属结构");
                continue;
            }
            Vec3 center = snap.position(i);
            if (center == null) {
                if (probe != null) probe.hull(id, null, Double.NaN, Double.NaN, "缺世界坐标");
                continue;
            }
            Vec3 to = center.subtract(pos);
            double dSq = to.lengthSqr();
            if (dSq > rangeSq || dSq < 1e-6) {
                if (probe != null) probe.hull(id, to, Math.sqrt(dSq), Double.NaN, dSq > rangeSq ? "超出射程" : "与挂架重合");
                continue;
            }
            if (probe != null) probe.countRange();
            double d = Math.sqrt(dSq);
            double angle = IrSeekerLogic.angleDeg(axis, to);
            if (angle > halfDeg && angle > halfDeg + Math.toDegrees(Math.atan2(snap.halfWidth(l, i), d))) {
                if (probe != null) probe.hull(id, to, d, angle, "扫描圈外");
                continue;
            }
            if (probe != null) probe.countCone();
            var classification = airOnly && probe != null
                    ? new com.yourname.radaraddon.radar.AirTargetDiagnostic() : null;
            if (airOnly && !com.yourname.radaraddon.radar.AirTargetCheck.isAir(l, id, classification)) {
                if (probe != null) {
                    probe.hull(id, to, d, angle, "空中分类未通过");
                    probe.classification(id, classification);
                }
                continue;
            }
            if (probe != null) {
                probe.countAir();
                probe.hull(id, to, d, angle, "可见性排序未轮到");
                probe.classification(id, classification);
            }
            Vec3 velocity = snap.velocity(l, i);
            double heat = IrSignature.ship(IrSceneShips.heat(l, snap, i), velocity, to, spec.frontAspect);
            // Some modded planes fly with no engine recognized by IrHeatIndex. Give their visible hull
            // one game-engine unit both on the aircraft rack and in flight. A captured stationary hull must
            // not go cold solely because the round spawned, including when trackScaled copied its spec.
            if (aircraftHull) heat = Math.max(heat, IrSignature.JET);
            IrHeatSource hull = new IrHeatSource(IrHeatSource.SHIP, "ship:" + id, center, velocity,
                    IrSignature.apparent(heat, d));
            hull.shipId = id;
            if (aircraftRack && ownShip != 0) hull.friendlyToRack = IffRegistry.isFriend(l, ownShip, id);
            if (probe != null && hull.friendlyToRack) probe.friendly(hull.shipId);
            out.add(hull);
        }
        // Players and mobs (players aboard a VS ship are inside that ship's signature); box bounded to the cone
        double lr=Math.min(LIVING_RANGE,spec.range);Vec3 far=pos.add(axis.scale(lr));double pad=lr*Math.tan(Math.toRadians(Math.min(60,halfDeg)))+4;
        AABB box=new AABB(pos,far).inflate(pad);
        UUID owner=ownEntity;
        for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive()&&!e.isSpectator())){
            if(owner!=null&&owner.equals(e.getUUID()))continue;
            Vec3 c=e.position().add(0,e.getBbHeight()*.5,0),to=c.subtract(pos);double d=to.length();if(d>lr||d<1e-3)continue;
            if(to.normalize().dot(axis)<cosHalf)continue;
            boolean player=e instanceof Player;boolean flying=e.isFallFlying()||(e instanceof Player p&&p.getAbilities().flying)||(!e.onGround()&&e.getDeltaMovement().lengthSqr()>.25);
            double heat=IrSignature.living(player,flying,e.isOnFire(),e.getBbWidth()*e.getBbWidth()*e.getBbHeight());
            long aboard=com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.entityShip(e));
            if(aboard!=0){
                // A seated player is in world space, not in the shipyard. Keep their body heat on the actual hull
                // signature, so an occupied cold vehicle remains a weak close-range source rather than an ent: lock
                // that bypasses the hull's IRCM. No nearest-ship or stale launch-cue reassignment.
                if(aboard!=ownShip)for(IrHeatSource hull:out)if(hull.kind==IrHeatSource.SHIP&&hull.shipId==aboard){
                    hull.apparent+=IrSignature.apparent(heat,hull.pos.distanceTo(pos));break;
                }
                continue;
            }
            if(airOnly&&!com.yourname.radaraddon.radar.AirTargetCheck.isAirLiving(l,e))continue;
            IrHeatSource h=new IrHeatSource(IrHeatSource.LIVING,"ent:"+e.getUUID(),c,e.getDeltaMovement().scale(20),IrSignature.apparent(heat,d));h.entity=e.getUUID();out.add(h);
        }
        // Flares (entity-less decoys; BOTH-type dispensers count as flares)
        for(DecoySim f:DecoyCloudIndex.query(l,pos,spec.range,CountermeasureCloud.TYPE_FLARE)){
            Vec3 to=f.pos().subtract(pos);double d=to.length();if(d<1e-3||to.normalize().dot(axis)<cosHalf)continue;
            double heat=IrSignature.flare(f.age);if(heat<=0)continue;
            IrHeatSource h=new IrHeatSource(IrHeatSource.FLARE,"flare:"+f.id(),f.pos(),f.vel().scale(20),IrSignature.apparent(heat,d));h.launchShip=f.launchShip;out.add(h);
        }
        // Campaign virtual units (live ones are VS ships above)
        if(com.yourname.radaraddon.campaign.CampaignRuntime.enabled(l)){
            for(var u:com.yourname.radaraddon.campaign.CampaignSavedData.get(l).units.values()){
                if(!u.alive()||!u.kind.mobile()||u.live())continue;Vec3 to=u.pos.subtract(pos);double d=to.length();
                if(d>spec.range||d<1e-3||to.normalize().dot(axis)<cosHalf)continue;
                if(airOnly&&!com.yourname.radaraddon.campaign.PlayerAirFeel.aircraft(u.kind))continue;
                double heat=IrSignature.campaign(u.kind.name(),u.vel,to,spec.frontAspect);
                IrHeatSource h=new IrHeatSource(IrHeatSource.CAMPAIGN,"cmp:"+u.contact,u.pos,u.vel,IrSignature.apparent(heat,d));h.contact=u.contact;out.add(h);
            }
        }
        // Low look-down targets sit against warm ground
        if(axis.y<-.03)for(IrHeatSource h:out){
            if(h.kind==IrHeatSource.FLARE)continue;BlockPos b=BlockPos.containing(h.pos);
            double ground=l.hasChunkAt(b)?l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,b.getX(),b.getZ()):l.getSeaLevel();
            if(h.pos.y-Math.max(ground,l.getSeaLevel())<CLUTTER_ALT)h.apparent*=IrSignature.GROUND_CLUTTER;
        }
        // Terrain occlusion for the hottest few; the rest are dropped (the seeker cannot use them anyway)
        Comparator<IrHeatSource> strongest = Comparator.comparingDouble((IrHeatSource h) -> h.apparent).reversed();
        out.sort(aircraftRack ? Comparator.comparing((IrHeatSource h) -> h.friendlyToRack).thenComparing(strongest) : strongest);
        List<IrHeatSource> seen = new ArrayList<>();
        for (IrHeatSource h : out) {
            if (seen.size() >= OCCLUSION_CHECKS) break;
            // Keep the friendly-only report when no other eligible source is visible.
            if (h.friendlyToRack && !seen.isEmpty() && !seen.get(0).friendlyToRack) break;
            boolean clear = com.yourname.radaraddon.radar.SensorScanOps.irClear(l, pos, h.pos);
            if (probe != null) probe.visibility(h, clear);
            if (clear) seen.add(h);
        }
        // Sun in the field of view outshines everything
        Vec3 sun=AamSeekerLogic.sunDirection(l);
        if(sun!=null&&!l.isRaining()&&IrSeekerLogic.angleDeg(axis,sun)<=halfDeg+IrSignature.SUN_DISK_DEG)
            seen.add(new IrHeatSource(IrHeatSource.SUN,"sun",pos.add(sun.scale(1000)),Vec3.ZERO,IrSignature.SUN_APPARENT));
        return seen;
    }
}
