package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.guidance.aam.DecoySim;
import com.yourname.radaraddon.guidance.aam.IrHeatIndex;
import com.yourname.radaraddon.vs2.VsShipCache;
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

    public static List<IrHeatSource> scan(ServerLevel l,Entity missile,Vec3 pos,Vec3 axis,double halfDeg,IrSeekerSpec spec){
        List<IrHeatSource> out=new ArrayList<>();
        long launch=com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile);
        double cosHalf=Math.cos(Math.toRadians(Math.min(89,halfDeg+1.5)));
        // VS ships and aircraft
        for(VsShipCache.CachedShip ship:VsShipCache.queryAround(l,pos,spec.range,-1e9)){
            if(ship.id()==launch)continue;Vec3 to=ship.pos().subtract(pos);double d=to.length();if(d<1e-3)continue;
            double allow=Math.toDegrees(Math.atan2(.5*Math.max(ship.dx(),ship.dz()),d));
            if(IrSeekerLogic.angleDeg(axis,to)>halfDeg+allow)continue;
            double heat=IrSignature.ship(IrHeatIndex.heatOfShip(l,ship.id()),ship.vel(),to,spec.frontAspect);
            IrHeatSource h=new IrHeatSource(IrHeatSource.SHIP,"ship:"+ship.id(),ship.pos(),ship.vel(),IrSignature.apparent(heat,d));h.shipId=ship.id();out.add(h);
        }
        // Players and mobs (players aboard a VS ship are inside that ship's signature)
        double lr=Math.min(LIVING_RANGE,spec.range);Vec3 far=pos.add(axis.scale(lr));double pad=lr*Math.tan(Math.toRadians(Math.min(60,halfDeg)))+4;
        AABB box=new AABB(pos,far).inflate(pad);
        UUID owner=missile.tickCount<60?com.yourname.radaraddon.campaign.CampaignCombat.owner(missile):null;
        for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive()&&!e.isSpectator())){
            if(owner!=null&&owner.equals(e.getUUID()))continue;
            if(com.yourname.radaraddon.vs2.VsPhysics.shipAt(l,e.blockPosition())!=null)continue;
            Vec3 c=e.position().add(0,e.getBbHeight()*.5,0),to=c.subtract(pos);double d=to.length();if(d>lr||d<1e-3)continue;
            if(to.normalize().dot(axis)<cosHalf)continue;
            boolean player=e instanceof Player;boolean flying=e.isFallFlying()||(e instanceof Player p&&p.getAbilities().flying)||(!e.onGround()&&e.getDeltaMovement().lengthSqr()>.25);
            double heat=IrSignature.living(player,flying,e.isOnFire(),e.getBbWidth()*e.getBbWidth()*e.getBbHeight());
            IrHeatSource h=new IrHeatSource(IrHeatSource.LIVING,"ent:"+e.getUUID(),c,e.getDeltaMovement().scale(20),IrSignature.apparent(heat,d));h.entity=e.getUUID();out.add(h);
        }
        // Flares (entity-less decoys; BOTH-type dispensers count as flares)
        for(DecoySim f:DecoyCloudIndex.query(l,pos,spec.range,CountermeasureCloud.TYPE_FLARE)){
            Vec3 to=f.pos().subtract(pos);double d=to.length();if(d<1e-3||to.normalize().dot(axis)<cosHalf)continue;
            double heat=IrSignature.flare(f.age);if(heat<=0)continue;
            out.add(new IrHeatSource(IrHeatSource.FLARE,"flare:"+f.id(),f.pos(),f.vel().scale(20),IrSignature.apparent(heat,d)));
        }
        // Campaign virtual units (live ones are VS ships above)
        if(com.yourname.radaraddon.campaign.CampaignRuntime.enabled(l)){
            for(var u:com.yourname.radaraddon.campaign.CampaignSavedData.get(l).units.values()){
                if(!u.alive()||!u.kind.mobile()||u.live())continue;Vec3 to=u.pos.subtract(pos);double d=to.length();
                if(d>spec.range||d<1e-3||to.normalize().dot(axis)<cosHalf)continue;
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
        out.sort(Comparator.comparingDouble((IrHeatSource h)->h.apparent).reversed());
        List<IrHeatSource> seen=new ArrayList<>();
        for(IrHeatSource h:out){if(seen.size()>=OCCLUSION_CHECKS)break;if(com.yourname.radaraddon.radar.SensorScanOps.irClear(l,pos,h.pos))seen.add(h);}
        // Sun in the field of view outshines everything
        Vec3 sun=AamSeekerLogic.sunDirection(l);
        if(sun!=null&&!l.isRaining()&&IrSeekerLogic.angleDeg(axis,sun)<=halfDeg+IrSignature.SUN_DISK_DEG)
            seen.add(new IrHeatSource(IrHeatSource.SUN,"sun",pos.add(sun.scale(1000)),Vec3.ZERO,IrSignature.SUN_APPARENT));
        return seen;
    }
}
