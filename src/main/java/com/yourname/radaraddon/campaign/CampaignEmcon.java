package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.AntiRadiationHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 节点雷达的辐射控制（用户 10-19）：少量反辐射弹靠 PAC-3 拦截（同时只拦一发），
 * 短时间内真实探测到的来袭 ARM 超过容忍度才关机；关机至少 MIN_DARK（长于 ARM 记忆 100 tick，使其失锁），
 * 估算全部来袭弹已过点后再开机，最长 MAX_DARK；开机后 REARM 内不再关机。
 * 学习：雷达被 ARM 打中一次，全势力容忍度减 1（CampaignSavedData.armTolerance，存档）。
 */
public final class CampaignEmcon {
    public static final int TOLERANCE_START=2;
    public static final long WINDOW=200,MIN_DARK=200,MAX_DARK=1200,REARM=200,MARGIN=60;
    public static final double RANGE=3000;
    private static final Map<UUID,CampaignEmconMemory> MEMORY=new ConcurrentHashMap<>();
    private CampaignEmcon(){}

    /** 可容忍的同时来袭数：拦截能力（PAC-3 同时 1 发）+ 学到的余量 + 低技能雷达反应慢多扛 1 发。 */
    public static int tolerance(int capacity,int learned,double skill){return Math.max(0,capacity)+Math.max(0,learned)+(skill<.5?1:0);}
    public static boolean shouldShut(int incoming,int capacity,int learned,double skill){return incoming>tolerance(capacity,learned,skill);}
    /** 关机后的开机时刻：至少 MIN_DARK，等最晚到达的来袭弹过点 + MARGIN，最多 MAX_DARK。 */
    public static long restartAt(long now,long latestArrival){return Math.min(now+MAX_DARK,Math.max(now+MIN_DARK,latestArrival+MARGIN));}
    public static int learn(int tolerance){return Math.max(0,tolerance-1);}

    /** 每节点 tick（20 tick 一次）调用；替代旧的“探测到 1 发 ARM 就关机”。 */
    public static void tick(ServerLevel l,CampaignSavedData d,CampaignNode n,CampaignUnit radar){
        CampaignEmconMemory m=MEMORY.computeIfAbsent(radar.id,k->new CampaignEmconMemory());
        if(!radar.radiating){
            if(d.clock>=radar.restartAfter){radar.radiating=true;radar.restartAfter=d.clock+REARM;m.clear();d.setDirty();}
            return;
        }
        // Only ARMs this radar has actually detected, closing on it.
        for(CampaignShot s:CampaignCombat.shots(l)){
            if(s.ended||s.source!=0||s.shell==null||!AntiRadiationHelper.isArm(s.shell))continue;
            Vec3 to=radar.pos.subtract(s.pos);double dist=to.length(),speed=s.vel.length();
            if(dist>RANGE||speed<1e-3||s.vel.dot(to)<=0||!CampaignCombat.canDetectMissile(l,radar,s.shell))continue;
            m.firstSeen.putIfAbsent(s.id,d.clock);m.arrival.put(s.id,d.clock+Math.round(dist/speed));
        }
        m.firstSeen.entrySet().removeIf(e->e.getValue()<d.clock-WINDOW&&m.arrival.getOrDefault(e.getKey(),0L)<d.clock);
        m.arrival.keySet().retainAll(m.firstSeen.keySet());
        int incoming=0;long latest=d.clock;
        for(var e:m.arrival.entrySet())if(e.getValue()>=d.clock){incoming++;latest=Math.max(latest,e.getValue());}
        if(incoming==0||d.clock<radar.restartAfter)return;
        if(shouldShut(incoming,interceptCapacity(l,d,n),d.armTolerance,radar.skill)){
            radar.radiating=false;radar.restartAfter=restartAt(d.clock,latest);d.setDirty();
        }
    }
    /** PAC-3 同时只拦一发：发射架活着且有弹（或已有一发拦截弹在飞）记 1。 */
    static int interceptCapacity(ServerLevel l,CampaignSavedData d,CampaignNode n){
        CampaignUnit pac3=CampaignRuntime.component(d,n,CampaignKind.PAC3);if(pac3==null||!pac3.alive())return 0;
        if(pac3.ammo>0)return 1;
        return CampaignCombat.shots(l).stream().anyMatch(s->s.source==pac3.contact&&!s.ended&&s.intercept!=null)?1:0;
    }
    /** 雷达被反辐射弹命中：全势力学会更早关机。 */
    public static void armHit(CampaignSavedData d,CampaignUnit radar){
        if(radar==null||radar.kind!=CampaignKind.RADAR)return;
        int next=learn(d.armTolerance);if(next!=d.armTolerance){d.armTolerance=next;d.setDirty();}
    }
    public static void forget(UUID radar){if(radar!=null)MEMORY.remove(radar);}
    public static void clear(){MEMORY.clear();}
}
