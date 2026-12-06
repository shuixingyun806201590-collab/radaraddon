package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.testflight.TestFlightSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class CraftSessions {
    private static final Map<UUID,CraftLease> ACTIVE=new HashMap<>();
    private static MinecraftServer server;
    private static long serial;
    private CraftSessions() {}
    public static boolean active(ServerPlayer p) {return p!=null && ACTIVE.containsKey(p.getUUID());}
    public static String enable(ServerPlayer p,boolean manual,double speed) {
        if(p==null || !p.hasPermissions(2) || !p.isAlive() || p.isSpectator() || p.getVehicle()==null)return "请先以管理员身份坐上飞机座椅。";
        if(!Double.isFinite(speed) || speed<1 || speed>1000)return "目标速度范围为 1–1000 m/s。";
        if(!CraftNetwork.CHANNEL.isRemotePresent(p.connection.connection))return "客户端未安装控制学飞行输入适配版本。";
        if(server!=p.getServer()){shutdown();server=p.getServer();}
        Object ship=VsPhysics.seatedShip(p);long id=VsPhysics.shipId(ship);
        if(id<=0 || ship==null || !VsPhysics.isShipInDimension(p.level(),ship))return "没有找到座椅所属的 VS 飞机。";
        ship=VsPhysics.loadedShipById(p.serverLevel(),id);
        if(ship==null || VsPhysics.isStaticHeld(id))return "飞机未加载或已冻结，请先解除冻结。";
        if(VsPhysics.cruiseStepsPerSecond(ship)>=0)return "请先解除 /radar_cruise 巡航测试。";
        for(CraftLease s:ACTIVE.values())if(s.shipId==id && !s.player.equals(p.getUUID()))return "这架飞机已被另一名玩家操纵。";
        try {
            var bus=CraftController.find(p,ship);Object component=CraftController.component(bus);
            CraftLease existing=ACTIVE.get(p.getUUID());
            if(existing!=null && existing.bus==bus && existing.component==component && riding(p,existing)){
                existing.targetSpeed=speed;changeMode(p,existing,manual);return null;
            }
            stop(p);TestFlightSessions.disable(p,"",false);
            CraftLease s=new CraftLease(p,id,ship,bus,component,++serial,manual,speed);
            ACTIVE.put(s.player,s);CraftHooks.BUSES.put(bus,s);CraftHooks.COMPUTERS.put(component,s);
            sync(p,s);return null;
        }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] activation refused",ex);return "控制学接管失败："+ex.getMessage();}
    }
    public static boolean stop(ServerPlayer p) {
        if(p==null)return false;CraftLease s=ACTIVE.remove(p.getUUID());if(s==null)return false;
        release(s);CraftNetwork.send(p,new CraftStatePacket(0,0,0,0));return true;
    }
    private static void release(CraftLease s) {
        // Expire first: concurrent Lua writes become neutral before native ownership resumes.
        s.frame=new CraftFrame(0,true,0,0,0,0,0,1);
        try {if(!s.bus.isRemoved())CraftController.neutral(s.bus);}catch(ReflectiveOperationException|RuntimeException e){RadarAddonMod.LOGGER.warn("[CraftFly] neutral handback failed",e);}
        CraftHooks.BUSES.remove(s.bus,s);CraftHooks.COMPUTERS.remove(s.component,s);
    }
    public static void shutdown(){for(CraftLease s:ACTIVE.values())release(s);ACTIVE.clear();server=null;}
    private static boolean riding(ServerPlayer p,CraftLease s) {
        return p!=null && p.isAlive() && !p.isSpectator() && p.hasPermissions(2) && p.getVehicle()!=null
            && p.getVehicle().getUUID().equals(s.seat) && p.level()==s.bus.getLevel() && !s.bus.isRemoved()
            && VsPhysics.shipId(VsPhysics.seatedShip(p))==s.shipId
            && VsPhysics.loadedShipById(p.serverLevel(),s.shipId)==s.ship && !VsPhysics.isStaticHeld(s.shipId)
            && !VsPhysics.testFlightActive(s.shipId) && VsPhysics.cruiseStepsPerSecond(s.ship)<0;
    }
    public static void input(ServerPlayer p,long token,int keys) {
        CraftLease s=p==null?null:ACTIVE.get(p.getUUID());
        if(s==null || s.token!=token || (keys & ~127)!=0 || !riding(p,s))return;
        long tick=p.serverLevel().getGameTime();if(tick==s.lastPacketTick)return;
        s.lastPacketTick=tick;s.lastInput=System.nanoTime();s.keys=keys&63;
        if((keys&64)!=0)changeMode(p,s,!s.manual);
    }
    private static void changeMode(ServerPlayer p,CraftLease s,boolean manual) {
        s.manual=manual;s.keys=0;s.rawYaw=p.getYRot();s.rawPitch=p.getXRot();
        var look=p.getLookAngle();
        s.aimYaw=Math.toDegrees(Math.atan2(-look.x,look.z));
        s.aimPitch=Math.toDegrees(Math.asin(-CraftMix.clamp(look.y,-1,1)));
        s.frame=new CraftFrame(System.nanoTime()+1500000000L,manual,s.throttle,0,0,look.x,look.y,look.z);
        sync(p,s);
    }
    public static String speed(ServerPlayer p,double speed) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "请先执行 /radar_fly craft mouse 或 manual。";
        if(!Double.isFinite(speed)||speed<1||speed>1000)return "目标速度范围为 1–1000 m/s。";
        s.targetSpeed=speed;sync(p,s);return null;
    }
    private static void sync(ServerPlayer p,CraftLease s){CraftNetwork.send(p,new CraftStatePacket(s.token,s.manual?2:1,s.targetSpeed,s.throttle));}
    public static String status(ServerPlayer p) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "控制学飞行：未接管。";
        return String.format(Locale.ROOT,"控制学飞行：%s；目标 %.0f m/s；油门 %.0f%%；真实发动机/舵面驱动。",s.manual?"键盘手动":"鼠标辅助",s.targetSpeed,s.throttle*100);
    }
    public static void tick(MinecraftServer current) {
        if(server!=null && server!=current){shutdown();return;}
        if(ACTIVE.isEmpty())return;
        for(CraftLease s:new ArrayList<>(ACTIVE.values())) {
            ServerPlayer p=current.getPlayerList().getPlayer(s.player);long now=System.nanoTime();
            try {
                String failure=null;
                if(!riding(p,s))failure="已离座、切换世界或其他控制器接管。";
                else if(now-s.lastInput>2000000000L)failure="客户端输入已失联。";
                else if(now-Math.max(s.born,s.lastOutput)>3000000000L)failure="原飞机飞控没有持续输出，请检查 Lua 电路运行状态。";
                else if(CraftController.component(s.bus)!=s.component)failure="飞机飞控已重编译或替换。";
                if(failure!=null){if(p!=null){stop(p);p.sendSystemMessage(Component.literal(failure+" 已解除控制学辅助。"));}else{ACTIVE.remove(s.player);release(s);}continue;}
                s.aimYaw+=Mth.wrapDegrees(p.getYRot()-s.rawYaw);
                s.aimPitch=CraftMix.clamp(s.aimPitch+p.getXRot()-s.rawPitch,-89,89);
                s.rawYaw=p.getYRot();s.rawPitch=p.getXRot();
                Vec3 look=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
                int k=now-s.lastInput>400000000L?0:s.keys;
                if(s.manual)s.throttle=CraftMix.clamp(s.throttle+(((k&1)!=0?1:0)-((k&2)!=0?1:0))*.01,0,1);
                else {
                    s.targetSpeed=CraftMix.clamp(s.targetSpeed+(((k&1)!=0?1:0)-((k&2)!=0?1:0)),1,1000);
                    var q=VsPhysics.testFlightRotation(s.ship);if(q==null)throw new IllegalStateException("Missing attitude");
                    var forward=q.transform(new org.joml.Vector3d(0,0,1));Vec3 v=VsPhysics.linearVelocity(s.ship);
                    double actual=v.x*forward.x+v.y*forward.y+v.z*forward.z;
                    double demand=CraftMix.clamp((s.targetSpeed-actual)*.02,0,1);
                    s.throttle=CraftMix.clamp(s.throttle+CraftMix.clamp(demand-s.throttle,-.10,.02),0,1);
                }
                // F15 physical mount: negative author pitch raises the nose (native flight verified).
                double pitch=((k&8)!=0?1:0)-((k&4)!=0?1:0),roll=((k&16)!=0?1:0)-((k&32)!=0?1:0);
                pitch=s.frame.pitch()+CraftMix.clamp(pitch-s.frame.pitch(),-.15,.15);
                roll=s.frame.roll()+CraftMix.clamp(roll-s.frame.roll(),-.15,.15);
                s.frame=new CraftFrame(now+1500000000L,s.manual,s.throttle,pitch,roll,look.x,look.y,look.z);
                if(current.getTickCount()%10==0)sync(p,s);
            }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] released after control failure",ex);if(p!=null)stop(p);else{ACTIVE.remove(s.player);release(s);}}
        }
    }
}
