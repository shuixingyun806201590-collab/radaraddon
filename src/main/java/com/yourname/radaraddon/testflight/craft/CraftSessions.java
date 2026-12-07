package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.testflight.TestFlightSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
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
                existing.targetSpeed=speed;existing.autoThrottle=!manual;changeMode(p,existing,manual);return null;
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
        VsPhysics.craftAeroLease(s.shipId,false);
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
    public static void inputAim(ServerPlayer p,CraftInputPacket packet){
        if(!Float.isFinite(packet.aimYaw())||!Float.isFinite(packet.aimPitch())||Math.abs(packet.aimYaw())>180.01||Math.abs(packet.aimPitch())>89.01)return;
        CraftLease s=p==null?null:ACTIVE.get(p.getUUID());
        if(s==null||s.token!=packet.token()||(packet.keys()&~255)!=0||packet.wheel() < -8||packet.wheel()>8||!riding(p,s))return;
        // Retain physical trim across target changes: a new aim does not remove engine/aero moments.
        // Absolute world target: latest packet remains valid even when the seat turns or packets arrive in a batch.
        s.aimYaw=packet.aimYaw();s.aimPitch=packet.aimPitch();
        input(p,packet.token(),packet.keys(),packet.wheel());
    }
    public static void input(ServerPlayer p,long token,int keys){input(p,token,keys,0);}
    public static void input(ServerPlayer p,long token,int keys,int wheel) {
        CraftLease s=p==null?null:ACTIVE.get(p.getUUID());
        if(s==null || s.token!=token || (keys & ~255)!=0 || wheel < -8 || wheel > 8 || !riding(p,s))return;
        long tick=p.serverLevel().getGameTime();if(tick==s.lastPacketTick)return;
        s.lastPacketTick=tick;s.lastInput=System.nanoTime();s.keys=keys&63;
        if((keys&64)!=0)changeMode(p,s,!s.manual);
        if(wheel!=0){s.autoThrottle=false;s.throttle=CraftMix.clamp(s.throttle+wheel*.05,0,1);}
        if((keys&128)!=0 && !s.manual){
            var rotation=VsPhysics.testFlightRotation(s.ship);
            if(rotation!=null){var forward=rotation.transform(new org.joml.Vector3d(0,0,1));
                if(Math.hypot(forward.x,forward.z)>.05)s.aimYaw=Math.toDegrees(Math.atan2(-forward.x,forward.z));
                s.aimPitch=0;}
        }
    }
    private static void changeMode(ServerPlayer p,CraftLease s,boolean manual) {
        s.manual=manual;if(manual)s.autoThrottle=false;s.keys=0;s.pitchServo.reset();s.rollServo.reset();s.yawServo.reset();
        var look=p.getLookAngle();
        s.aimYaw=Math.toDegrees(Math.atan2(-look.x,look.z));
        s.aimPitch=Math.toDegrees(Math.asin(-CraftMix.clamp(look.y,-1,1)));
        s.frame=new CraftFrame(System.nanoTime()+1500000000L,manual,s.throttle,0,0,look.x,look.y,look.z);
        sync(p,s);
    }
    public static String speed(ServerPlayer p,double speed) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "请先执行 /radar_fly craft mouse 或 manual。";
        if(!Double.isFinite(speed)||speed<1||speed>1000)return "目标速度范围为 1–1000 m/s。";
        s.targetSpeed=speed;s.autoThrottle=true;sync(p,s);return null;
    }
    private static void sync(ServerPlayer p,CraftLease s){CraftNetwork.send(p,new CraftStatePacket(s.token,s.manual?2:1,s.autoThrottle?s.targetSpeed:0,s.throttle));}
    public static String status(ServerPlayer p) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "控制学飞行：未接管。";
        return String.format(Locale.ROOT,"控制学飞行：%s；%s；油门 %.0f%%；真实发动机/舵面驱动。",s.manual?"键盘手动":"机头鼠标辅助",s.autoThrottle?String.format(Locale.ROOT,"控速 %.0f m/s",s.targetSpeed):"直接油门",s.throttle*100);
    }
    /** On-demand acceptance telemetry; no per-frame logging in normal play. */
    public static String diagnostic(ServerPlayer p){
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "inactive";
        var q=VsPhysics.testFlightRotation(s.ship);if(q==null)return "missing attitude";
        var f=q.transform(new org.joml.Vector3d(0,0,1));
        var up=new org.joml.Quaterniond(q).conjugate().transform(new org.joml.Vector3d(0,1,0));
        var target=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
        var w=VsPhysics.angularVelocity(s.ship);
        return String.format(Locale.ROOT,"aim=%.2f,%.2f error=%.3f bank=%.3f omega=%.4f outputs=%.4f,%.4f,%.4f throttle=%.4f scale=%.6f trim=%.5f,%.5f,%.5f outputAgeMs=%.2f y=%.2f nosePitch=%.2f",
            s.aimYaw,s.aimPitch,Math.toDegrees(Math.acos(CraftMix.clamp(f.x*target.x+f.y*target.y+f.z*target.z,-1,1))),
            Math.toDegrees(Math.atan2(up.x,up.y)),w.length(),s.frame.pitch(),s.frame.roll(),s.frame.yaw(),s.throttle,
            CraftRateServo.feedbackScale(VsPhysics.linearVelocity(s.ship).length()),s.pitchServo.trim(),s.rollServo.trim(),s.yawServo.trim(),
            (System.nanoTime()-s.lastOutput)/1e6,VsPhysics.worldPos(s.ship).y,Math.toDegrees(Math.asin(CraftMix.clamp(f.y,-1,1))));
    }
    public static void tick(MinecraftServer current) {
        if(server!=null && server!=current){shutdown();return;}
        if(ACTIVE.isEmpty())return;
        for(CraftLease s:new ArrayList<>(ACTIVE.values())) {
            ServerPlayer p=current.getPlayerList().getPlayer(s.player);long now=System.nanoTime();
            try {
                String failure=null;
                if(!riding(p,s))failure="已离座、切换世界或其他控制器接管。";
                else if(s.inputDeadline.expired(now,s.lastInput,2000000000L))failure="客户端输入已失联。";
                else if(s.outputDeadline.expired(now,Math.max(s.born,s.lastOutput),3000000000L))failure="原飞机飞控没有持续输出，请检查 Lua 电路运行状态。";
                else if(CraftController.component(s.bus)!=s.component)failure="飞机飞控已重编译或替换。";
                if(failure!=null){
                    RadarAddonMod.LOGGER.info("[CraftFly] release ship={} reason={} inputAgeMs={} outputAgeMs={}",
                            s.shipId,failure,(now-s.lastInput)/1e6,(now-Math.max(s.born,s.lastOutput))/1e6);
                    if(p!=null){stop(p);p.sendSystemMessage(Component.literal(failure+" 已解除控制学辅助。"));}else{ACTIVE.remove(s.player);release(s);}continue;}
                VsPhysics.craftAeroLease(s.shipId,true);
                Vec3 look=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
                int k=now-s.lastInput>400000000L?0:s.keys;
                if((k&3)!=0)s.autoThrottle=false;
                if(!s.autoThrottle)s.throttle=CraftMix.clamp(s.throttle+(((k&1)!=0?1:0)-((k&2)!=0?1:0))*.01,0,1);
                else {
                    // Explicit speed command retains auto-throttle until wheel/PageUp/PageDown input.
                    var q=VsPhysics.testFlightRotation(s.ship);if(q==null)throw new IllegalStateException("Missing attitude");
                    var forward=q.transform(new org.joml.Vector3d(0,0,1));Vec3 v=VsPhysics.linearVelocity(s.ship);
                    double actual=v.x*forward.x+v.y*forward.y+v.z*forward.z;
                    double demand=CraftMix.clamp((s.targetSpeed-actual)*.02,0,1);
                    s.throttle=CraftMix.clamp(s.throttle+CraftMix.clamp(demand-s.throttle,-.10,.02),0,1);
                }
                // F15 physical mount: negative author pitch raises the nose (native flight verified).
                double pitch=((k&8)!=0?1:0)-((k&4)!=0?1:0),roll=((k&16)!=0?1:0)-((k&32)!=0?1:0);
                double yaw=0;
                if(!s.manual){
                    var rotation=VsPhysics.testFlightRotation(s.ship);if(rotation==null)throw new IllegalStateException("Missing attitude");
                    var inverse=new org.joml.Quaterniond(rotation).conjugate();
                    var aim=inverse.transform(new org.joml.Vector3d(look.x,look.y,look.z));
                    var up=inverse.transform(new org.joml.Vector3d(0,1,0));
                    var omega=VsPhysics.angularVelocity(s.ship);var bodyOmega=inverse.transform(new org.joml.Vector3d(omega.x,omega.y,omega.z));
                    var rates=CraftAttitude.rates(aim.x,aim.y,aim.z,up.x,up.y,up.z);
                    // CC wing authority grows with speed. This is speed scheduling, not a claim of measured IAS.
                    double speed=VsPhysics.linearVelocity(s.ship).length();
                    double authority=CraftRateServo.feedbackScale(speed);
                    if((k&12)==0)pitch=s.pitchServo.maneuver(rates.pitch(),bodyOmega.x,.12,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,0)),.9,speed,VsPhysics.craftAeroArm(s.shipId,0),12);else s.pitchServo.reset();
                    if((k&48)==0)roll=s.rollServo.maneuver(rates.roll(),bodyOmega.z,.14,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,2)),.9,speed,VsPhysics.craftAeroArm(s.shipId,2),12);else s.rollServo.reset();
                    // Author yaw actuator has the opposite sign to positive body-Y rotation.
                    yaw=-s.yawServo.maneuver(rates.yaw(),bodyOmega.y,.65,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,1)),.5,speed,VsPhysics.craftAeroArm(s.shipId,1),15);
                }
                // Manual smoothing remains. Mouse damping must be able to brake immediately, without a slew delay.
                if(s.manual){pitch=s.frame.pitch()+CraftMix.clamp(pitch-s.frame.pitch(),-.15,.15);
                    roll=s.frame.roll()+CraftMix.clamp(roll-s.frame.roll(),-.15,.15);}
                s.frame=new CraftFrame(now+1500000000L,s.manual,s.throttle,pitch,roll,look.x,look.y,look.z,yaw);
                if(current.getTickCount()%10==0)sync(p,s);
            }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] released after control failure",ex);if(p!=null)stop(p);else{ACTIVE.remove(s.player);release(s);}}
        }
    }
}
