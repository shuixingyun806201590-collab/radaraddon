package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.testflight.TestFlightSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public final class CraftSessions {
    private static final Map<UUID,CraftLease> ACTIVE=new HashMap<>();
    // A seat/actuator can disappear one physics update before the mass loss reaches the server.
    private static final Map<UUID,CraftLease> GRACE=new HashMap<>();
    private static MinecraftServer server;
    private static long serial;
    private CraftSessions() {}
    private static final Map<UUID,net.minecraft.core.BlockPos> pending=new LinkedHashMap<>();
    public static void board(ServerPlayer player,net.minecraft.core.BlockPos pos){
        if(!VsPhysics.isLiveLevel(player.level()) || !player.isAlive() || player.isSpectator())return;
        if(server!=player.getServer()){shutdown();server=player.getServer();}
        pending.put(player.getUUID(),pos);
    }
    // A destruction job can report the actual broken blocks after the mount has gone.
    private static final Map<Long,CraftLease> DEPARTING=new HashMap<>();
    static void departing(ServerPlayer pilot,UUID seat){
        var s=ACTIVE.get(pilot.getUUID());
        if(s==null)s=GRACE.get(pilot.getUUID());
        if(s!=null && s.flightSeat && s.seat.equals(seat) && pilot.serverLevel()==s.origin){
            s.departedAt=s.origin.getGameTime();
            DEPARTING.put(s.shipId,s);
        }
    }
    public static boolean missileSource(String type){
        if(type==null)return false;
        String path=type.toLowerCase(Locale.ROOT);
        return path.contains("missile") || path.contains("portableantiair");
    }
    /** Landing damage requires a live flight lease and its actual pilot, not another seat on the same hull. */
    public static boolean activeFlightSeat(ServerPlayer pilot,long id,Object hull){
        var s=ACTIVE.get(pilot.getUUID());
        return s!=null && s.flightSeat && s.plane!=null && s.ship==hull && s.shipId==id
                && s.origin==pilot.serverLevel() && riding(pilot,s);
    }

    public static boolean noseDown(ServerPlayer pilot,long id,Object hull){
        if(!activeFlightSeat(pilot,id,hull))return false;
        Vec3 nose=ACTIVE.get(pilot.getUUID()).plane.forward;
        return nose!=null && com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(hull,nose,false).y<-.1;
    }
    /** The exact local nose sent to CraftFlightHud. An unpowered VS test rig has no flight lease. */
    public static net.minecraft.core.Direction cannonHeading(ServerPlayer pilot, Object hull) {
        long id = VsPhysics.shipId(hull);
        if (id <= 0 || !(pilot.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity seat)) return null;
        var flight = ACTIVE.get(pilot.getUUID());
        if (flight != null) return flight.engine.on() && activeFlightSeat(pilot, id, hull) ? flight.plane.heading : null;
        for (var other : ACTIVE.values()) if (other.shipId == id) return null;
        var level = pilot.serverLevel();
        var pos = seat.blockPosition();
        if (!Airframe.isSeat(level, pos, id) || VsPhysics.seatedShip(pilot) != hull) return null;
        var cfg = CraftProfiles.get(level).read(id);
        if (cfg.contains("main") && cfg.getLong("main") != pos.asLong()) return null;
        return cfg.contains("nose") ? net.minecraft.core.Direction.from2DDataValue(cfg.getInt("nose"))
                : level.getBlockState(pos).getValue(com.yourname.radaraddon.bread.block.SeatblockBlock.FACING);
    }

    public static void lostHull(ServerLevel level,long id,Object hull){
        if(!VsPhysics.isLiveLevel(level) || VsPhysics.loadedShipById(level,id)!=hull || !VsPhysics.isShipInDimension(level,hull))return;
        var u=com.yourname.radaraddon.campaign.CampaignRuntime.unit(level,id);
        if(u!=null){
            if(u.shipId==id && u.alive() && (u.kind==CampaignKind.FIGHTER || u.kind==CampaignKind.BOMBER || u.kind==CampaignKind.HELI))
                com.yourname.radaraddon.campaign.CampaignCombat.damage(level,u,u.hp,null);
            return;
        }
        for(var session:new ArrayList<>(ACTIVE.values())){
            if(!session.flightSeat || session.ship!=hull || session.shipId!=id || session.plane==null || session.origin!=level)continue;
            var pilot=level.getServer().getPlayerList().getPlayer(session.player);
            if(pilot==null || pilot.serverLevel()!=level || !pilot.isAlive())continue;
            // A confirmed loss (including ground impact) satisfies CrashFlight.record's damage gate.
            session.missileHit=true;
            for(var rider:level.players())if(rider.getVehicle()!=null && VsPhysics.shipId(VsPhysics.seatedShip(rider))==id)rider.stopRiding();
            damagedRelease(pilot,session);
            // stopRiding can synchronously register the same lease in DEPARTING. Keep only failed retries.
            if(CrashFlight.record(pilot,session))DEPARTING.remove(id,session);
            return;
        }
    }
    /** Same loss path. Only an accepted ledger entry may use a verified wheel, deck or hull contact. */
    public static void lostHull(ServerLevel level,long id,Object hull,Vec3 contact){
        lostHull(level,id,hull);
        if(VsPhysics.loadedShipById(level,id)==hull)CrashLedger.confirmContact(level,id,contact);
    }
    /** An authorized service completed with the same live hull and pilot. */
    public static void eventRepair(ServerLevel level,long id) {
        if(level==null || id<=0 || !VsPhysics.isLiveLevel(level))return;
        for(var lease:ACTIVE.values())if(lease.origin==level && lease.shipId==id) {
            lease.missileHit=false;
            lease.distress.clear();
            lease.distress.sample(level.getGameTime(),VsPhysics.inertiaMassOrNaN(lease.ship));
        }
        DEPARTING.remove(id);
        GRACE.values().removeIf(lease->lease.origin==level && lease.shipId==id);
        CrashFlight.repaired(level,id);
    }

    public static void missileDamage(ServerLevel level,long id){
        for(var s:ACTIVE.values())if(s.shipId==id && s.origin==level && s.flightSeat)s.missileHit=true;
        for(var s:GRACE.values())if(s.shipId==id && s.origin==level && s.flightSeat)s.missileHit=true;
        var leaving=DEPARTING.get(id);
        if(leaving!=null && leaving.origin==level)leaving.missileHit=true;
    }
    private static void checkDepartures(MinecraftServer current){
        if(DEPARTING.isEmpty())return;
        for(var s:new ArrayList<>(DEPARTING.values())){
            var p=current.getPlayerList().getPlayer(s.player);
            long age=s.origin.getGameTime()-s.departedAt;
            if(age<0 || age>40 || p==null || p.serverLevel()!=s.origin
                    || p.getVehicle()!=null && p.getVehicle().getUUID().equals(s.seat)){
                DEPARTING.remove(s.shipId,s);
                continue;
            }
            if(!s.missileHit)continue;
            try {
                if(CrashFlight.record(p,s))DEPARTING.remove(s.shipId,s);
            } catch(RuntimeException failure){
                RadarAddonMod.LOGGER.warn("[CrashRide] could not register ship {}",s.shipId,failure);
            }
        }
    }
    static void damage(com.yourname.radaraddon.combat.ShipDamageEvent event){
        if(!(event.amount>0) || event.kind==com.yourname.radaraddon.combat.ShipDamageKind.SINK)return;
        if(missileSource(event.sourceEntityType))missileDamage(event.level,event.targetShipId);
        for(var s:GRACE.values())if(s.shipId==event.targetShipId && s.origin==event.level)
            s.distress.damage(event.gameTime,event.kind==com.yourname.radaraddon.combat.ShipDamageKind.MASS_FRACTION?event.amount:0);
        for(var s:ACTIVE.values())if(s.shipId==event.targetShipId && s.origin==event.level && s.flightSeat)
            s.distress.damage(event.gameTime,event.kind==com.yourname.radaraddon.combat.ShipDamageKind.MASS_FRACTION?event.amount:0);
    }
    static void changed(net.minecraftforge.event.level.BlockEvent event){
        if(!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || ACTIVE.isEmpty()
                || (!(event.getState().getBlock() instanceof com.yourname.radaraddon.rotor.HeliRotorBlock)
                    && !event.getState().getBlock().getClass().getName().startsWith("com.verr1.controlcraft."))
                || !VsPhysics.isLiveLevel(level))return;
        long id=VsPhysics.shipId(VsPhysics.shipAt(level,event.getPos()));
        for(var s:ACTIVE.values())if(s.shipId==id && !s.plane.legacy)
            s.rebuildAt=Math.min(s.rebuildAt,level.getGameTime()+2);
    }
    private static void seat(ServerPlayer p,net.minecraft.core.BlockPos pos) throws Exception {
        // The mount event precedes completion and can be cancelled. Validate the final rider at tick end.
        if(p==null || !(p.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity seat)
                || !seat.isAlive() || seat.level()!=p.serverLevel() || seat.getFirstPassenger()!=p || !seat.blockPosition().equals(pos)
                || !CraftNetwork.canReceive(p))return;
        var l=p.serverLevel();
        long id=VsPhysics.shipId(VsPhysics.seatedShip(p));
        if(id<=0 || !Airframe.isSeat(l,pos,id))return;
        var ship=VsPhysics.loadedShipById(l,id);
        if(ship==null || VsPhysics.cruiseStepsPerSecond(ship)>=0 || VsPhysics.testFlightActive(id))return;
        if(VsPhysics.isStaticHeld(id)){pending.put(p.getUUID(),pos);return;}
        var prior=ACTIVE.get(p.getUUID());
        if(prior!=null && !riding(p,prior))stop(p);
        var cfg=CraftProfiles.get(l).read(id);
        if(cfg.contains("main")){
            var main=net.minecraft.core.BlockPos.of(cfg.getLong("main"));
            if(!main.equals(pos)){
                if(!l.hasChunkAt(main)||Airframe.isSeat(l,main,id))return;
                cfg.remove("main");
                CraftProfiles.get(l).store(id,cfg);
            }
        }
        for(var other:ACTIVE.values())if(other.shipId==id){
            // Release a stale lease in this tick before publishing a replacement on the next one.
            if(!riding(p.getServer().getPlayerList().getPlayer(other.player),other))pending.put(p.getUUID(),pos);
            return;
        }
        net.minecraft.world.level.block.entity.BlockEntity bus=null;
        var rig=RotorRig.find(l,ship);
        if(rig==null)try {bus=CraftController.find(p,ship);} catch(IllegalStateException unknown){ /* fall back to individual CC ports */ }
        var plane=new Airframe(p,ship,pos,bus!=null,rig);
        if(!plane.usable())return;
        if(!plane.refresh(l))return;
        Vec3 vel=VsPhysics.linearVelocity(ship);
        var world=VsPhysics.worldPos(ship);
        if(world==null || !Double.isFinite(vel.length()))return;
        boolean running=PropellerEngine.resumeFlight(vel.length(),clearance(l,ship));
        stop(p);
        var s=new CraftLease(p,id,ship,bus,bus==null?null:CraftController.component(bus),++serial,false,running?Math.min(speedLimit(p),vel.length()):0);
        s.automaticSeat=true;
        s.plane=plane;
        s.previousSpeed=vel.length();
        align(s);
        s.engine.start(running);
        if(rig!=null)rig.start(s);
        attach(s);
        sync(p,s);
        if(!running)return;
        p.displayClientMessage(Component.literal(rig!=null?"§b直升机 · 鼠标指向  滚轮总距  H 切换悬停  Home 管理":plane.uncertain?"§e已自动适配 · 请核对机头和舵面  [Home]":"§a飞控已连接 · 滚轮调速  W 抬头  Home 管理"),true);
    }
    // Only probe on boarding and shutdown. The water below a solid deck is not the runway.
    private static double clearance(ServerLevel level,Object ship){
        var wheels=VsPhysics.wheelControllerIfPresent(ship);
        if(wheels!=null && wheels.weightOnWheels())return 0;
        double ground=RotorRig.terrain(level,ship);
        var bounds=VsPhysics.worldBounds(ship);
        if(ground<=1.5 || bounds==null)return ground;
        var centre=bounds.getCenter();
        var base=new Vec3(centre.x,bounds.minY,centre.z);
        var deck=com.yourname.radaraddon.vs2.WorldShipRayClip.clipShips(level,base.add(0,.5,0),base.add(0,-1.5,0),VsPhysics.shipId(ship));
        return deck==null?ground:base.y-deck.location().y;
    }
    private static void align(CraftLease s){
        var f=s.plane.orientation(s.ship).transform(new org.joml.Vector3d(0,0,1));
        s.aimYaw=Math.toDegrees(Math.atan2(-f.x,f.z));
        s.aimPitch=FlightLaw.clamp(-Math.toDegrees(Math.asin(FlightLaw.clamp(f.y,-1,1))),-89,89);
        s.pitchServo.reset();s.rollServo.reset();s.yawServo.reset();
    }
    private static void attach(CraftLease s){
        if(!s.engine.on())park(s);
        GRACE.remove(s.player);
        ACTIVE.put(s.player,s);
        if(s.bus!=null){CraftHooks.BUSES.put(s.bus,s);CraftHooks.COMPUTERS.put(s.component,s);}
    }
    private static void park(CraftLease s){
        s.frame=new CraftFrame(0,true,0,0,0,0,0,1);
        s.keys=0;
        s.targetSpeed=s.throttle=s.accel=0;
        s.pitchKey=s.rollKey=s.yawKey=0;
        s.autoThrottle=!s.manual && s.plane.rig==null;
        VsPhysics.craftAeroLease(s.shipId,false);
        if(s.bus!=null)try {CraftController.neutral(s.bus);}
        catch(ReflectiveOperationException|RuntimeException e){RadarAddonMod.LOGGER.warn("[CraftFly] engine neutral failed",e);}
    }
    public static void configure(ServerPlayer p,CraftSetting req){
        if(p==null)return;
        var s=ACTIVE.get(p.getUUID());
        if(s==null || req.token()!=s.token || !riding(p,s))return;
        if(req.action()==10){
            EjectionSystem.launch(p,s,false);
            return;
        }
        long now=p.serverLevel().getGameTime();
        if(s.lastSetting==now)return;
        s.lastSetting=now;
        var a=s.plane;var cfg=a.cfg;
        switch(req.action()){
            case 0 -> {stop(p);return;}
            case 1 -> {
                if(!s.automaticSeat)return;
                if(cfg.contains("main"))cfg.remove("main");else cfg.putLong("main",a.seat.asLong());
            }
            case 2 -> {
                if(a.legacy)return;
                cfg.putInt("nose",(a.heading.get2DDataValue()+1)%4);
            }
            case 3,4 -> {
                if(a.legacy || req.index()<0 || req.index()>=a.parts.size())return;
                var part=a.parts.get(req.index());
                if(req.action()==3)cfg.putBoolean("r"+part.key(),!part.reverse);
                else if(!part.engine())cfg.putInt("m"+part.key(),(part.role+1)%4);
            }
            case 5 -> cfg.putInt("aid",((int)(a.aid*4)+1)%5);
            case 6 -> cfg.putInt("step",a.step()==5?10:a.step()==10?1:5);
            case 7,8 -> {
                String name=req.action()==7?"sense":"level";
                cfg.putInt(name,(cfg.contains(name)?cfg.getInt(name):2)%4+1);
            }
            case 9 -> {for(var key:new ArrayList<>(cfg.getAllKeys()))if(!key.equals("main"))cfg.remove(key);}
            default -> {return;}
        }
        a.configure();
        if(req.action()==2 || req.action()==9)align(s);
        CraftProfiles.get(p.serverLevel()).store(s.shipId,cfg);
        sync(p,s);
    }
    public static boolean active(ServerPlayer p) {return p!=null && ACTIVE.containsKey(p.getUUID());}
    private static double speedLimit(ServerPlayer player) {
        return com.yourname.radaraddon.eventplatform.air.EventAir.speedLimit(player.getServer(),player.getUUID());
    }

    public static String enable(ServerPlayer p,boolean manual,double speed) {
        if(p==null || !p.hasPermissions(2) || !p.isAlive() || p.isSpectator() || p.getVehicle()==null)return "请先以管理员身份坐上飞机座椅。";
        if(!Double.isFinite(speed) || speed<1 || speed>1000)return "目标速度范围为 1–1000 m/s。";
        speed=Math.min(speed,speedLimit(p));
        if(!CraftNetwork.canReceive(p))return "客户端未安装控制学飞行输入适配版本。";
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
                if(!existing.engine.on())return "请先启动发动机。";
                existing.targetSpeed=speed;existing.autoThrottle=!manual;changeMode(p,existing,manual);return null;
            }
            stop(p);TestFlightSessions.disable(p,"",false);
            CraftLease s=new CraftLease(p,id,ship,bus,component,++serial,manual,speed);
            s.plane=new Airframe(p,ship,p.getVehicle().blockPosition(),true);s.plane.refresh(p.serverLevel());
            s.engine.start(PropellerEngine.resumeFlight(VsPhysics.linearVelocity(ship).length(),clearance(p.serverLevel(),ship)));
            attach(s);
            sync(p,s);return null;
        }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] activation refused",ex);return "控制学接管失败："+ex.getMessage();}
    }
    static void ejected(ServerPlayer p,CraftLease s){
        s.departedAt=s.origin.getGameTime();
        DEPARTING.put(s.shipId,s);
        if(!stop(p,3))CraftNetwork.send(p,new CraftStatePacket(0,3,0,0));
    }
    private static void damagedRelease(ServerPlayer p,CraftLease s){
        stop(p);
        if(s.flightSeat && p.isAlive() && p.serverLevel()==s.origin && s.lastSeatPoint!=null){
            s.graceUntil=s.origin.getGameTime()+DistressWindow.TICKS;
            GRACE.put(s.player,s);
        }
    }
    public static boolean stop(ServerPlayer p) {return stop(p,0);}
    private static boolean stop(ServerPlayer p,int mode) {
        if(p==null)return false;pending.remove(p.getUUID());GRACE.remove(p.getUUID());CraftLease s=ACTIVE.remove(p.getUUID());if(s==null)return false;
        release(s);CraftNetwork.send(p,new CraftStatePacket(0,mode,0,0));return true;
    }
    private static void release(CraftLease s) {
        VsPhysics.craftAeroLease(s.shipId,false);
        // Expire first: concurrent Lua writes become neutral before native ownership resumes.
        s.frame=new CraftFrame(0,true,0,0,0,0,0,1);
        s.plane.release();
        if(s.bus==null)return;
        try {if(!s.bus.isRemoved())CraftController.neutral(s.bus);}catch(ReflectiveOperationException|RuntimeException e){RadarAddonMod.LOGGER.warn("[CraftFly] neutral handback failed",e);}
        CraftHooks.BUSES.remove(s.bus,s);CraftHooks.COMPUTERS.remove(s.component,s);
    }
    public static void shutdown(){for(CraftLease s:ACTIVE.values())release(s);ACTIVE.clear();pending.clear();GRACE.clear();DEPARTING.clear();CrashFlight.clear();server=null;}
    private static boolean riding(ServerPlayer p,CraftLease s) {
        return p!=null && p.isAlive() && !p.isSpectator() && (s.automaticSeat || p.hasPermissions(2)) && p.getVehicle()!=null
            && p.getVehicle().getUUID().equals(s.seat) && (s.bus==null || p.level()==s.bus.getLevel() && !s.bus.isRemoved())
            && (!s.automaticSeat || Airframe.isSeat(p.serverLevel(),s.plane.seat,s.shipId))
            && VsPhysics.shipId(VsPhysics.seatedShip(p))==s.shipId
            && VsPhysics.loadedShipById(p.serverLevel(),s.shipId)==s.ship && !VsPhysics.isStaticHeld(s.shipId)
            && !VsPhysics.testFlightActive(s.shipId) && VsPhysics.cruiseStepsPerSecond(s.ship)<0;
    }
    public static void inputAim(ServerPlayer p,CraftInputPacket packet){
        if(!Float.isFinite(packet.aimYaw())||!Float.isFinite(packet.aimPitch())||Math.abs(packet.aimYaw())>180.01||Math.abs(packet.aimPitch())>89.01)return;
        CraftLease s=p==null?null:ACTIVE.get(p.getUUID());
        if(s==null||s.token!=packet.token()||(packet.keys()&~(4095|RotorLaw.SIGHT_HOLD))!=0||packet.wheel() < -8||packet.wheel()>8||!riding(p,s))return;
        // Retain physical trim across target changes: a new aim does not remove engine/aero moments.
        // Absolute world target: latest packet remains valid even when the seat turns or packets arrive in a batch.
        if(s.engine.on()){s.aimYaw=packet.aimYaw();s.aimPitch=packet.aimPitch();}
        input(p,packet.token(),packet.keys(),packet.wheel());
    }
    public static void input(ServerPlayer p,long token,int keys){input(p,token,keys,0);}
    public static void input(ServerPlayer p,long token,int keys,int wheel) {
        CraftLease s=p==null?null:ACTIVE.get(p.getUUID());
        if(s==null || s.token!=token || (keys & ~(4095|RotorLaw.SIGHT_HOLD))!=0 || wheel < -8 || wheel > 8 || !riding(p,s))return;
        long tick=p.serverLevel().getGameTime();
        if(tick!=s.lastPacketTick){s.edges=0;s.steps=0;}
        // Fold bunched input into the current tick without amplifying toggle or wheel events.
        int pressed=keys & (64|128|1024|PropellerEngine.TOGGLE);
        keys&=~s.edges;
        s.edges|=pressed;
        wheel=(int)FlightLaw.clamp(wheel,s.steps-8,8-s.steps);
        s.steps+=Math.abs(wheel);
        s.lastPacketTick=tick;s.lastInput=System.nanoTime();
        if((keys&PropellerEngine.TOGGLE)!=0){
            double speed=VsPhysics.linearVelocity(s.ship).length();
            if(!s.engine.toggle(speed,s.engine.on()?clearance(s.origin,s.ship):Double.NaN)){
                p.displayClientMessage(Component.literal("请降落停稳后再关闭发动机"),true);
                return;
            }
            if(s.engine.on()){
                align(s);
                s.previousSpeed=speed;
                s.lastOutput=s.lastInput;
            }else park(s);
            sync(p,s);
            return;
        }
        if(!s.engine.on())return;
        s.keys=(keys&831)|RotorLaw.sightKey(s.plane.rig!=null,(keys&RotorLaw.SIGHT_HOLD)!=0);
        if((keys&64)!=0)changeMode(p,s,!s.manual);
        if(s.plane.rig!=null)s.plane.rig.input(s,keys,wheel);
        else {
            if((keys&1024)!=0){
                s.autoThrottle=!s.autoThrottle;
                if(s.autoThrottle)s.targetSpeed=FlightLaw.clamp(VsPhysics.linearVelocity(s.ship).length(),0,speedLimit(p));
            }
            if(s.autoThrottle)s.targetSpeed=FlightLaw.adjust(s.targetSpeed,wheel,s.plane.step(),speedLimit(p));
            else s.throttle=FlightLaw.adjust(s.throttle,wheel,.05,1);
        }
        if((keys&128)!=0 && !s.manual && s.plane.rig==null){
            var rotation=s.plane.orientation(s.ship);
            if(rotation!=null){var forward=rotation.transform(new org.joml.Vector3d(0,0,1));
                if(Math.hypot(forward.x,forward.z)>.05)s.aimYaw=Math.toDegrees(Math.atan2(-forward.x,forward.z));
                s.aimPitch=0;}
        }
    }
    private static void changeMode(ServerPlayer p,CraftLease s,boolean manual) {
        if(s.plane.rig!=null && !manual){s.aimYaw=s.plane.rig.heading();s.aimPitch=s.plane.rig.pitch();}
        s.manual=manual;s.keys=0;s.pitchServo.reset();s.rollServo.reset();s.yawServo.reset();
        var look=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
        s.aimYaw=Math.toDegrees(Math.atan2(-look.x,look.z));
        s.aimPitch=Math.toDegrees(Math.asin(-CraftMix.clamp(look.y,-1,1)));
        s.frame=new CraftFrame(System.nanoTime()+1500000000L,manual,s.throttle,0,0,look.x,look.y,look.z);
        sync(p,s);
    }
    public static String speed(ServerPlayer p,double speed) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "请先执行 /radar_fly craft mouse 或 manual。";
        if(!s.engine.on())return "请先启动发动机。";
        if(!Double.isFinite(speed)||speed<1||speed>1000)return "目标速度范围为 1–1000 m/s。";
        if(s.plane.rig!=null)return "直升机用滚轮调总距，H 切换悬停。";
        s.targetSpeed=Math.min(speed,speedLimit(p));s.autoThrottle=true;sync(p,s);return null;
    }
    private static void sync(ServerPlayer p,CraftLease s){
        var info=s.plane.dirty?s.plane.layout(s.ship):null;
        if(info==null)info=new CompoundTag();
        info.putBoolean("engineOn",s.engine.on());
        info.putInt("enginePhase",s.engine.phase());
        if(s.plane.rig!=null)info=s.plane.rig.telemetry(info,s.engine.speed());
        CraftNetwork.send(p,new CraftStatePacket(s.token,s.manual?2:1,s.targetSpeed,s.throttle,
            s.autoThrottle,s.plane.heading.get2DDataValue(),s.plane.live,(float)s.aimYaw,(float)s.aimPitch,info));
    }
    public static String status(ServerPlayer p) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "控制学飞行：未接管。";
        if(s.plane.rig!=null)return String.format(Locale.ROOT,"直升机 · 主旋翼 %d/%d · 总距 %.0f%% · %s",s.plane.live,s.plane.engines,s.throttle*100,s.autoThrottle?s.targetSpeed+" m/s":"手动总距");
        return String.format(Locale.ROOT,"控制学飞行：%s；%s；油门 %.0f%%；原生部件与飞行辅助。",s.manual?"键盘手动":"机头鼠标辅助",s.autoThrottle?String.format(Locale.ROOT,"控速 %.0f m/s",s.targetSpeed):"直接油门",s.throttle*100);
    }
    /** On-demand acceptance telemetry; no per-frame logging in normal play. */
    public static String diagnostic(ServerPlayer p){
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "inactive";
        var q=s.plane.orientation(s.ship);if(q==null)return "missing attitude";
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
        checkDepartures(current);
        CrashFlight.tick(current);
        if(!pending.isEmpty()){
            var boarding=new LinkedHashMap<>(pending);
            pending.clear();
            boarding.forEach((id,pos)->{
                var pilot=current.getPlayerList().getPlayer(id);
                try {seat(pilot,pos);}
                catch(Exception|LinkageError ex){
                    if(pilot!=null)pilot.displayClientMessage(Component.literal("飞控未接入 · 请检查控制学版本或飞机结构"),true);
                    RadarAddonMod.LOGGER.warn("[CraftFly] seat discovery failed",ex);
                }
            });
        }
        if(!GRACE.isEmpty())for(var s:new ArrayList<>(GRACE.values())){
            ServerPlayer p=current.getPlayerList().getPlayer(s.player);
            // If damage disconnected the controller but left the pilot sitting, keep their
            // exact seat association until exit. This never extends control authority.
            if(p!=null && p.serverLevel()==s.origin && p.isAlive() && s.missileHit
                    && s.origin.getGameTime()>s.graceUntil && p.getVehicle()!=null
                    && s.seat.equals(p.getVehicle().getUUID()))continue;
            if(p==null || p.serverLevel()!=s.origin || !p.isAlive() || s.origin.getGameTime()>s.graceUntil
                   || p.getVehicle()!=null && !s.seat.equals(p.getVehicle().getUUID())){
                GRACE.remove(s.player);
                continue;
            }
            if(s.distress.recent(s.origin.getGameTime())){
                try {EjectionSystem.emergency(p,s);}
                catch(RuntimeException ex){
                    GRACE.remove(s.player);
                    RadarAddonMod.LOGGER.warn("[CraftFly] late ejection failed",ex);
                }
            }
        }
        if(ACTIVE.isEmpty())return;
        for(CraftLease s:new ArrayList<>(ACTIVE.values())) {
            ServerPlayer p=current.getPlayerList().getPlayer(s.player);long now=System.nanoTime();
            try {
                if(EjectionSystem.emergency(p,s))continue;
                String failure=null;
                if(!riding(p,s))failure="已离座、切换世界或其他控制器接管。";
                else if(s.engine.on() && s.inputDeadline.expired(now,s.lastInput,2000000000L))failure="客户端输入已失联。";
                else if(s.engine.on() && s.outputDeadline.expired(now,Math.max(s.born,s.lastOutput),3000000000L))failure="原飞机飞控没有持续输出，请检查 Lua 电路运行状态。";
                else if(s.bus!=null && CraftController.component(s.bus)!=s.component)failure="飞机飞控已重编译或替换。";
                if(failure!=null){
                    RadarAddonMod.LOGGER.info("[CraftFly] release ship={} reason={} inputAgeMs={} outputAgeMs={}",
                            s.shipId,failure,(now-s.lastInput)/1e6,(now-Math.max(s.born,s.lastOutput))/1e6);
                    if(p!=null){
                        if(s.flightSeat && (!Airframe.isSeat(p.serverLevel(),s.plane.seat,s.shipId)
                                || s.distress.recent(s.origin.getGameTime())))damagedRelease(p,s);
                        else stop(p);
                        p.sendSystemMessage(Component.literal(failure+" 已解除控制学辅助。"));}else{ACTIVE.remove(s.player);release(s);}continue;}
                VsPhysics.craftAeroLease(s.shipId,s.engine.on() && s.plane.rig==null);
                boolean altered=s.rebuildAt<=p.serverLevel().getGameTime()
                    || s.plane.rig!=null && s.plane.rig.rotors.stream().anyMatch(r->r.isRemoved())
                    || s.plane.parts.stream().anyMatch(part->part.be.isRemoved())
                    || current.getTickCount()%10==0 && !s.plane.refresh(p.serverLevel());
                if(altered){
                    var previous=s.plane;
                    if(previous.legacy){
                        damagedRelease(p,s);
                        p.displayClientMessage(Component.literal("飞控部件变化 · 请检查原机电路后重新入座"),true);
                        continue;
                    }
                    previous.release();
                    var rig=RotorRig.find(p.serverLevel(),s.ship);
                    s.plane=new Airframe(p,s.ship,previous.seat,false,rig);
                    s.rebuildAt=Long.MAX_VALUE;
                    if(!s.plane.usable() || !s.plane.refresh(p.serverLevel())){
                        damagedRelease(p,s);
                        p.displayClientMessage(Component.literal(previous.rig!=null?"主旋翼已脱离 · 飞控断开":"飞控已断开 · 请检查动力和舵面后重新入座"),true);
                        continue;
                    }
                    if(s.plane.heading!=previous.heading || (rig==null)!=(previous.rig==null))align(s);
                    if(rig!=null){
                        double climb=s.targetSpeed;
                        boolean hover=s.autoThrottle;
                        double collective=s.throttle;
                        rig.start(s);
                        if(previous.rig!=null)rig.resume(previous.rig,s,climb,hover,collective);
                    }else if(previous.rig!=null){
                        s.targetSpeed=s.engine.on()?Math.min(speedLimit(p),VsPhysics.linearVelocity(s.ship).length()):0;
                        s.autoThrottle=true;s.throttle=0;
                    }
                    sync(p,s);
                }
                s.engine.tick();
                if(s.plane.rig!=null)s.plane.rig.update(s,now);
                else FlightDrive.update(s,now);
                if(s.bus==null)s.lastOutput=now;
                if(current.getTickCount()%4==0)sync(p,s);
            }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] released after control failure",ex);if(p!=null){stop(p);p.displayClientMessage(Component.literal("飞控已断开 · 请检查部件后重新入座"),true);}else{ACTIVE.remove(s.player);release(s);}}
        }
    }
}
