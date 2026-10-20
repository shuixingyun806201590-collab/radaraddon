package com.yourname.radaraddon.campaign;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Map;

/**
 * 闯入者（用户 10-20）：不在 VS 载具里的玩家（步行，或坐原版木船等普通载具）进入节点 intruder_range 内，节点起飞一架直升机猎杀他。
 * 同一节点 intruder_cooldown 秒内只出一架；这名玩家已有直升机在追就不再出；同场名额（直升机占战斗机名额）满了就不出。
 * 直升机照常可被击落；这名玩家上了 VS 载具或升空后，直升机按原规则处理（只打船、不打空中）。
 */
public final class CampaignIntruders {
    private CampaignIntruders(){}
    /** 节点下一次可以出直升机的时刻（不存档：重启后最多早一次反应）。 */
    private static final Map<Integer,Long> NEXT=new HashMap<>();
    public static void clear(){NEXT.clear();}

    /** CampaignRuntime 每 20 tick 调一次。 */
    public static void tick(ServerLevel l,CampaignSavedData d){
        double range=d.config.get("intruder_range");if(range<=0)return;
        for(ServerPlayer p:l.players()){
            if(!CampaignIntel.person(l,d,p))continue;
            Vec3 at=CampaignIntel.playerPos(p);
            CampaignNode node=null;double best=range;
            for(CampaignNode n:d.nodes.values()){if(n.disabled||n.strike())continue;double dist=Math.hypot(n.pos.x-at.x,n.pos.z-at.z);if(dist<=best){best=dist;node=n;}}
            if(node==null)continue;
            boolean hunted=d.units.values().stream().anyMatch(u->u.alive()&&u.kind==CampaignKind.HELI&&p.getUUID().equals(u.hostile)&&!u.task.equals("RETURN"));
            if(hunted||d.clock<NEXT.getOrDefault(node.id,0L)||CampaignRuntime.room(d,CampaignKind.HELI)<=0)continue;
            launch(l,d,node,p,at);
        }
    }
    static CampaignUnit launch(ServerLevel l,CampaignSavedData d,CampaignNode n,ServerPlayer p,Vec3 at){
        CampaignUnit u=CampaignRuntime.newUnit(d,n,CampaignKind.HELI,n.pos.add(0,CampaignRuntime.HELI_ALT,0));
        u.group=(int)d.nextId;u.battleNode=n.id;u.reinforcement=true;u.task="ENGAGE";u.hostile=p.getUUID();u.lastKnown=at;u.lastSeen=d.clock;u.trackSeen=d.clock;
        Vec3 dir=new Vec3(at.x-n.pos.x,0,at.z-n.pos.z);u.vel=(dir.lengthSqr()<1?new Vec3(0,0,1):dir.normalize()).scale(u.kind.speed);
        NEXT.put(n.id,d.clock+d.config.ticks("intruder_cooldown"));d.setDirty();
        // The player is told: a gunship coming for someone on foot must not arrive unannounced.
        p.displayClientMessage(Component.literal("§c敌方节点发现了你，武装直升机正起飞拦截！"),true);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign node {} launched helicopter {} at intruder {}",n.id,u.contact,p.getGameProfile().getName());
        return u;
    }
}
