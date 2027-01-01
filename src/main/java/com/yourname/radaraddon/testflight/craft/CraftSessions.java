package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipDamageKind;
import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.init.ModSounds;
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
    static {VsPhysics.onShipPooled(AirframeHealth::forget);}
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
            s.departedInAir=s.health.crashed() || airborne(s);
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
        lostHull(level,id,hull,null);
    }
    /** A verified landing contact takes precedence over speed, including a fast belly landing. */
    public static void lostHull(ServerLevel level,long id,Object hull,Vec3 contact){
        if(!VsPhysics.isLiveLevel(level) || VsPhysics.loadedShipById(level,id)!=hull || !VsPhysics.isShipInDimension(level,hull))return;
        var u=com.yourname.radaraddon.campaign.CampaignRuntime.unit(level,id);
        if(u!=null){
            if(u.shipId==id && u.alive() && (u.kind==CampaignKind.FIGHTER || u.kind==CampaignKind.BOMBER || u.kind==CampaignKind.HELI))
                com.yourname.radaraddon.campaign.CampaignCombat.damage(level,u,u.hp,null);
            return;
        }
        var s=flight(level,id);
        if(s==null){
            if(AiAirframes.driven(level,id))AiAirframes.destroy(level,id,hull,contact);
            return;
        }
        if(s.ship!=hull)return;
        var pilot=level.getServer().getPlayerList().getPlayer(s.player);
        // A collision or a separately confirmed hull loss must not inherit an earlier hit.
        s.damageOwner=null;
        s.damageSource=0;
        s.health.destroy();
        if(pilot!=null && pilot.serverLevel()==level && pilot.isAlive()
                && (ACTIVE.get(s.player)==s || GRACE.get(s.player)==s))fatal(pilot,s,contact!=null);
        if(contact!=null)CrashLedger.confirmContact(level,id,contact);
    }

    private static CraftLease flight(ServerLevel level,long id){
        if(id<=0)return null;
        for(var s:ACTIVE.values())if(s.shipId==id && s.origin==level && s.flightSeat)return s;
        for(var s:GRACE.values())if(s.shipId==id && s.origin==level)return s;
        var s=DEPARTING.get(id);
        return s!=null && s.origin==level?s:null;
    }
    static boolean crewed(ServerLevel level,long id){
        return flight(level,id)!=null;
    }
    public static boolean tracksDamage(ServerLevel level,long id){
        if(id<=0 || VsPhysics.loadedShipById(level,id)==null)return false;
        var u=com.yourname.radaraddon.campaign.CampaignRuntime.unit(level,id);
        if(u!=null)return u.shipId==id && com.yourname.radaraddon.vehicle.wheel.AircraftLanding.campaignAircraft(u);
        return crewed(level,id) || AiAirframes.driven(level,id);
    }
    public static boolean hostileDamage(ServerLevel level,long id,long source,ServerPlayer attacker){
        var s=flight(level,id);
        if(source==id)return false;
        if(s==null){
            if(!tracksDamage(level,id) || attacker!=null && HitMarkerServer.friendlyHull(level,attacker,source,id))return false;
        }else if(attacker!=null){
            var pilot=level.getServer().getPlayerList().getPlayer(s.player);
            if(s.player.equals(attacker.getUUID()) || pilot!=null && pilot.isAlliedTo(attacker))return false;
        }
        return source<=0 || !com.yourname.radaraddon.IffRegistry.isFriend(level,id,source)
                && !com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(level,id,source);
    }

    public static boolean service(ServerPlayer pilot,long id,Object hull){
        if(!activeFlightSeat(pilot,id,hull)
                || !pilot.getUUID().equals(com.yourname.radaraddon.eventveh.EventFleet.owner(pilot.server,id))
                || !com.yourname.radaraddon.eventplatform.EventPlatform.atBase(pilot))return false;
        var lease=ACTIVE.get(pilot.getUUID());
        if(lease.health.crashed() || !lease.plane.usable())return false;
        eventRepair(pilot.serverLevel(),id);
        return true;
    }

    /** Called after the registered assembly has been repaired in place. */
    public static void eventRepair(ServerLevel level,long id){
        if(level==null || id<=0 || !VsPhysics.isLiveLevel(level))return;
        for(var s:ACTIVE.values())if(s.origin==level && s.shipId==id && s.flightSeat){
            if(s.health.crashed() || !s.plane.usable())return;
            s.health.restore(VsPhysics.inertiaMassOrNaN(s.ship));
            repaired(s);
        }
        DEPARTING.remove(id);
        GRACE.values().removeIf(lease->lease.origin==level && lease.shipId==id);
        CrashFlight.repaired(level,id);
    }

    private static void repaired(CraftLease s){
        s.distress.clear();
        s.controlsLost=false;
        s.damageOwner=null;
        s.damageSource=0;
        s.lastSmoke=null;
        s.smokeAfter=0;
        s.rebuildAt=s.origin.getGameTime()+1;
    }

    static boolean repairReady(ServerPlayer p,CraftLease s){
        return ACTIVE.get(s.player)==s && !s.controlsLost && s.plane.usable()
                && (!s.health.destroyed() || s.health.disabled()) && parked(s)
                && riding(p,s) && s.plane.refresh(s.origin);
    }

    static void repairSound(ServerPlayer p,CraftLease s,int cue){
        if(cue==AirframeHealth.END){
            repaired(s);
            sync(p,s);
            p.displayClientMessage(Component.literal("§a机体维修完成"),true);
        }
        var at=VsPhysics.worldPos(s.ship);
        if(at==null || !Double.isFinite(at.lengthSqr()))return;
        var sound=switch(cue){
            case AirframeHealth.START -> ModSounds.TRACK_REPAIR_START;
            case AirframeHealth.USE -> ModSounds.TRACK_REPAIR_USE;
            default -> ModSounds.TRACK_REPAIR_END;
        };
        s.origin.playSound(null,at.x,at.y,at.z,sound.get(),net.minecraft.sounds.SoundSource.BLOCKS,2f,1f);
    }

    public static void missileDamage(ServerLevel level,long id){
        missileDamage(level,id,0,null,"air_intercept",1);
    }

    public static void missileDamage(ServerLevel level,long id,long source,
                                     @javax.annotation.Nullable UUID owner,String type,double amount){
        // Use the same physical/direct burst accounting, attribution and campaign routing.
        cannonDamage(level,id,source,owner,type,amount);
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
            if(!s.health.destroyed() || !s.departedInAir || s.health.disabled())continue;
            if(s.health.recent(s.origin.getGameTime()))creditLoss(s);
            s.health.crash();
            try {
                if(CrashFlight.record(p,s))DEPARTING.remove(s.shipId,s);
            } catch(RuntimeException failure){
                RadarAddonMod.LOGGER.warn("[CrashRide] could not register ship {}",s.shipId,failure);
            }
        }
    }
    public static void cannonDamage(ServerLevel level,long targetShipId,long attackerShipId,
                                    @javax.annotation.Nullable UUID ownerId,String weaponType,double amount){
        var s=flight(level,targetShipId);
        if(!(amount>0) || !Double.isFinite(amount)
                || s!=null && (s.health.crashed() || s.player.equals(ownerId)))return;
        var attacker=ownerId==null?null:level.getServer().getPlayerList().getPlayer(ownerId);
        if(!hostileDamage(level,targetShipId,attackerShipId,attacker))return;
        if(s==null){
            var unit=com.yourname.radaraddon.campaign.CampaignRuntime.unit(level,targetShipId);
            if(unit!=null)com.yourname.radaraddon.campaign.CampaignEvents.cannon(level,unit,amount,attackerShipId,ownerId);
            else AiAirframes.hit(level,targetShipId,level.getGameTime(),null,amount,ownerId,attackerShipId);
            return;
        }
        long now=level.getGameTime();
        if(s.health.destroyed()){
            s.health.cannonHit(now,amount);
            return;
        }
        s.distress.damage(now,0);
        s.damageOwner=ownerId;
        s.damageSource=attackerShipId;
        s.health.cannonHit(now,amount);
    }
    /** Physical loss and direct impacts share one burst estimate. */
    public static void damage(ShipDamageEvent event){
        if(!(event.airframeAmount>0) || !Double.isFinite(event.airframeAmount) || event.kind==ShipDamageKind.SINK
                || !hostileDamage(event.level,event.targetShipId,event.attackerShipId,event.attackerPlayer))return;
        var s=flight(event.level,event.targetShipId);
        if(s==null){
            // CampaignEvents already consumes the public damage ledger for campaign hulls.
            if(com.yourname.radaraddon.campaign.CampaignRuntime.unit(event.level,event.targetShipId)==null)
                AiAirframes.hit(event.level,event.targetShipId,event.gameTime,event.kind,event.airframeAmount,
                        event.attackerPlayer==null?null:event.attackerPlayer.getUUID(),event.attackerShipId);
            return;
        }
        boolean fraction=event.kind==ShipDamageKind.MASS_FRACTION;
        if(s.health.destroyed()){
            s.health.damage(event.gameTime,fraction,event.airframeAmount);
            return;
        }
        s.distress.damage(event.gameTime,fraction?event.airframeAmount:0);
        s.damageOwner=event.attackerPlayer==null?null:event.attackerPlayer.getUUID();
        s.damageSource=event.attackerShipId>0?event.attackerShipId:
                com.yourname.radaraddon.combat.ShipDamageEvents.launchAtHit(event.level,s.shipId,event.gameTime);
        s.health.damage(event.gameTime,fraction,event.airframeAmount);
    }
    static void changed(net.minecraftforge.event.level.BlockEvent event){
        if(!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || ACTIVE.isEmpty()
                || (!(event.getState().getBlock() instanceof com.yourname.radaraddon.rotor.HeliRotorBlock)
                    && !event.getState().getBlock().getClass().getName().startsWith("com.verr1.controlcraft."))
                || !VsPhysics.isLiveLevel(level))return;
        long id=VsPhysics.shipId(VsPhysics.shipAt(level,event.getPos()));
        for(var s:ACTIVE.values())if(s.shipId==id)
            s.rebuildAt=Math.min(s.rebuildAt,level.getGameTime()+2);
    }
    private static void seat(ServerPlayer p,net.minecraft.core.BlockPos pos) throws Exception {
        // The mount event precedes completion and can be cancelled. Validate the final rider at tick end.
        if(p==null || !(p.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity seat)
                || !seat.isAlive() || seat.level()!=p.serverLevel() || seat.getFirstPassenger()!=p || !seat.blockPosition().equals(pos)
                || !CraftNetwork.canReceive(p))return;
        var l=p.serverLevel();
        long id=VsPhysics.shipId(VsPhysics.seatedShip(p));
        if(id<=0 || !Airframe.isSeat(l,pos,id) || CrashLedger.tracked(l,id))return;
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
        double gap=clearance(l,ship);
        boolean running=PropellerEngine.resumeFlight(vel.length(),gap);
        stop(p);
        var s=new CraftLease(p,id,ship,bus,bus==null?null:CraftController.component(bus),++serial,false,running?Math.min(speedLimit(p),vel.length()):0);
        if(s.health.crashed())return;
        s.automaticSeat=true;
        s.airborne=gap>1.5;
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
    // Probe on transitions only. The water below a solid deck is not the runway.
    static double clearance(ServerLevel level,Object ship){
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
    static boolean airborne(CraftLease s){
        if(VsPhysics.loadedShipById(s.origin,s.shipId)==s.ship){
            double gap=clearance(s.origin,s.ship);
            if(Double.isFinite(gap))return gap>1.5 || gap>.4 && VsPhysics.linearVelocity(s.ship).lengthSqr()>=16*16;
        }
        if(s.lastSeatPoint!=null && VsPhysics.shipById(s.origin,s.shipId)==null){
            double floor=CrashFlight.surface(s.origin,s.lastSeatPoint);
            if(Double.isFinite(floor))return s.lastSeatPoint.y-floor>4 || s.airborne;
        }
        return s.airborne;
    }
    static boolean parked(CraftLease s){
        return VsPhysics.linearVelocity(s.ship).lengthSqr()<=.25 && clearance(s.origin,s.ship)<=1.5;
    }
    private static void creditLoss(CraftLease s){
        if(s.damageOwner==null && s.damageSource<=0)return;
        HitMarkerServer.vehicle(s.origin,s.damageOwner,s.damageSource,s.shipId,true);
        s.damageOwner=null;
        s.damageSource=0;
    }
    static boolean fatal(ServerPlayer pilot,CraftLease s,boolean contact){
        if(pilot.getVehicle()!=null && !s.seat.equals(pilot.getVehicle().getUUID()))return false;
        if(!contact && !s.health.crashed() && !airborne(s)){
            if(!s.health.disabled() || !s.health.destroyed()){
                s.health.disable(s.origin.getGameTime());
                s.distress.clear();
                s.engine.start(false);
                park(s);
                if(pilot.getVehicle()!=null){
                    sync(pilot,s);
                    pilot.displayClientMessage(Component.literal("§6机体瘫痪 · 请停稳等待维修"),true);
                }
            }
            return false;
        }
        if(!contact && s.health.recent(s.origin.getGameTime()))creditLoss(s);
        s.health.crash();
        boolean eject=!contact;
        // The pilot must still own the original seat when launch transfers the passenger.
        for(var rider:s.origin.players())if(rider!=pilot && rider.getVehicle()!=null
                && VsPhysics.shipId(VsPhysics.seatedShip(rider))==s.shipId)rider.stopRiding();
        if(eject){
            // A cancelled mount transfer may be retried, but never drive a destroyed airframe.
            if(!EjectionSystem.launch(pilot,s,true)){
                park(s);
                s.plane.release();
            }
            return true;
        }
        if(pilot.getVehicle()!=null)pilot.stopRiding();
        stop(pilot);
        if(CrashFlight.record(pilot,s))DEPARTING.remove(s.shipId,s);
        return true;
    }
    private static void smoke(ServerPlayer p,CraftLease s){
        boolean heavy=s.health.heavy() || s.health.disabled() && s.health.destroyed();
        if(!heavy && !s.health.light()){
            s.lastSmoke=null;
            return;
        }
        long now=s.origin.getGameTime();
        if(heavy && s.health.warnOnce()){
            s.smokeAfter=now;
            p.displayClientMessage(Component.literal("§6机体受损 · 推力下降"),true);
            if(s.health.alertDue(now))FlightEffect.critical(p);
        }
        if(now<s.smokeAfter)return;
        var pos=VsPhysics.worldPos(s.ship);
        if(pos==null || !Double.isFinite(pos.lengthSqr()))return;
        var from=s.lastSmoke;
        FlightEffect.send(s.origin,heavy?FlightEffect.SMOKE:FlightEffect.LIGHT_SMOKE,from!=null && from.distanceToSqr(pos)<128*128?from:pos,pos);
        s.lastSmoke=pos;
        s.smokeAfter=now+(heavy?FlightEffect.SMOKE_PERIOD:FlightEffect.LIGHT_SMOKE_PERIOD);
    }
    private static void align(CraftLease s){
        var f=s.plane.orientation(s.ship).transform(new org.joml.Vector3d(0,0,1));
        s.aimYaw=Math.toDegrees(Math.atan2(-f.x,f.z));
        s.aimPitch=FlightLaw.clamp(-Math.toDegrees(Math.asin(FlightLaw.clamp(f.y,-1,1))),-89,89);
        s.resetTrim();
    }
    private static void attach(CraftLease s){
        if(s.health.disabled())s.engine.start(false);
        if(!s.engine.on())park(s);
        GRACE.remove(s.player);
        if(s.flightSeat){
            GRACE.values().removeIf(old->old.shipId==s.shipId);
            DEPARTING.remove(s.shipId);
        }
        ACTIVE.put(s.player,s);
        if(s.bus!=null){CraftHooks.BUSES.put(s.bus,s);CraftHooks.COMPUTERS.put(s.component,s);}
    }
    private static void park(CraftLease s){
        s.frame=new CraftFrame(0,true,0,0,0,0,0,1);
        s.keys=0;
        s.resetLoad();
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
        return CraftSpeedLimit.effective(player.getServer(),player.getUUID());
    }

    public static void applyGlobalSpeedCap(double cap) {
        for (var s : ACTIVE.values()) {
            var p = s.origin.getServer().getPlayerList().getPlayer(s.player);
            double limit = p == null ? cap : Math.min(cap,speedLimit(p));
            CraftSpeedLimit.lowerTarget(s.targetSpeed,limit,lowered -> {
                s.targetSpeed = lowered;
                if (p != null) sync(p,s);
            });
        }
    }

    private static String speedRange(double cap) {
        return "目标速度范围为 1–" + CraftSpeedLimit.format(cap) + " m/s（"
                + (cap < CraftSpeedLimit.maxSpeed() ? "当前活动限速" : "当前全服限速") + "）。";
    }

    static String enableDefault(ServerPlayer p,boolean manual) {
        return enable(p,manual,Math.min(60,speedLimit(p)));
    }

    public static String enable(ServerPlayer p,boolean manual,double speed) {
        if(p==null || !p.hasPermissions(2) || !p.isAlive() || p.isSpectator() || p.getVehicle()==null)return "请先以管理员身份坐上飞机座椅。";
        double cap=speedLimit(p);
        if(!Double.isFinite(speed) || speed<1 || speed>cap)return speedRange(cap);
        if(!CraftNetwork.canReceive(p))return "客户端未安装控制学飞行输入适配版本。";
        if(server!=p.getServer()){shutdown();server=p.getServer();}
        Object ship=VsPhysics.seatedShip(p);long id=VsPhysics.shipId(ship);
        if(id<=0 || ship==null || !VsPhysics.isShipInDimension(p.level(),ship))return "没有找到座椅所属的 VS 飞机。";
        ship=VsPhysics.loadedShipById(p.serverLevel(),id);
        if(ship==null || VsPhysics.isStaticHeld(id))return "飞机未加载或已冻结，请先解除冻结。";
        if(CrashLedger.tracked(p.serverLevel(),id))return "机体已坠毁，无法接管。";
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
            if(s.health.crashed())return "机体已坠毁，无法接管。";
            s.plane=new Airframe(p,ship,p.getVehicle().blockPosition(),true);s.plane.refresh(p.serverLevel());
            double gap=clearance(p.serverLevel(),ship);
            s.airborne=gap>1.5;
            s.engine.start(PropellerEngine.resumeFlight(VsPhysics.linearVelocity(ship).length(),gap));
            attach(s);
            sync(p,s);return null;
        }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] activation refused",ex);return "控制学接管失败："+ex.getMessage();}
    }
    static void ejected(ServerPlayer p,CraftLease s){
        s.departedInAir=s.health.crashed() || airborne(s);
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
    public static void shutdown(){for(CraftLease s:ACTIVE.values())release(s);ACTIVE.clear();pending.clear();GRACE.clear();DEPARTING.clear();AirframeHealth.clear();AiAirframes.clear();CrashFlight.clear();server=null;}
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
            if(s.health.disabled() || s.health.destroyed()){
                p.displayClientMessage(Component.literal("机体待修 · 请保持停稳"),true);
                return;
            }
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
        s.manual=manual;s.keys=0;s.resetTrim();
        var look=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
        s.aimYaw=Math.toDegrees(Math.atan2(-look.x,look.z));
        s.aimPitch=Math.toDegrees(Math.asin(-CraftMix.clamp(look.y,-1,1)));
        var frame=s.frame;
        s.frame=new CraftFrame(System.nanoTime()+1500000000L,manual,FlightDrive.thrust(s,VsPhysics.linearVelocity(s.ship).length(),speedLimit(p)),0,0,look.x,look.y,look.z,0,
                frame.density(),frame.pitchLimit(),frame.sideLimit());
        sync(p,s);
    }
    public static String speed(ServerPlayer p,double speed) {
        CraftLease s=ACTIVE.get(p.getUUID());if(s==null)return "请先执行 /radar_fly craft mouse 或 manual。";
        if(!s.engine.on())return "请先启动发动机。";
        double cap=speedLimit(p);
        if(!Double.isFinite(speed)||speed<1||speed>cap)return speedRange(cap);
        if(s.plane.rig!=null)return "直升机用滚轮调总距，H 切换悬停。";
        s.targetSpeed=speed;s.autoThrottle=true;sync(p,s);return null;
    }
    private static void sync(ServerPlayer p,CraftLease s){
        var info=s.plane.dirty?s.plane.layout(s.ship):null;
        if(info==null)info=new CompoundTag();
        info.putBoolean("engineOn",s.engine.on());
        info.putInt("enginePhase",s.engine.phase());
        if(s.plane.rig!=null)info=s.plane.rig.telemetry(info,s.engine.speed());
        else{
            info.putFloat("gLoad",s.gLoad);
            info.putFloat("gStrain",s.gStrain);
            info.putFloat("airDensity",(float)s.frame.density());
            info.putBoolean("highSpeedLock",s.engine.on() && s.previousSpeed>175);
        }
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
        server=current;
        AiAirframes.tick(current);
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
            if(p==null || p.serverLevel()!=s.origin || !p.isAlive() || s.origin.getGameTime()>s.graceUntil
                   || p.getVehicle()!=null && !s.seat.equals(p.getVehicle().getUUID())){
                GRACE.remove(s.player);
                continue;
            }
            if(s.health.destroyed() || s.distress.recent(s.origin.getGameTime())){
                try {EjectionSystem.emergency(p,s);}
                catch(RuntimeException ex){
                    GRACE.remove(s.player);
                    RadarAddonMod.LOGGER.warn("[CraftFly] late ejection failed",ex);
                }
            }
        }
        if(ACTIVE.isEmpty())return;
        for(CraftLease s:new ArrayList<>(ACTIVE.values())) {
            if(ACTIVE.get(s.player)!=s)continue; // A reciprocal impact can end the other lease in this same pass.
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
                        if(s.flightSeat && (s.bus!=null && s.bus.isRemoved() || !Airframe.isSeat(p.serverLevel(),s.plane.seat,s.shipId)
                                || s.distress.recent(s.origin.getGameTime())))damagedRelease(p,s);
                        else stop(p);
                        p.sendSystemMessage(Component.literal(failure+" 已解除控制学辅助。"));}else{ACTIVE.remove(s.player);release(s);}continue;}
                if(s.flightSeat && s.landing.tickFlight(s.origin,s.ship,s.shipId))continue;
                VsPhysics.craftAeroLease(s.shipId,s.engine.on() && s.plane.rig==null);
                boolean altered=s.rebuildAt<=p.serverLevel().getGameTime()
                    || s.plane.rig!=null && s.plane.rig.rotors.stream().anyMatch(r->r.isRemoved())
                    || s.plane.parts.stream().anyMatch(part->part.be.isRemoved())
                    || current.getTickCount()%10==0 && !s.plane.refresh(p.serverLevel());
                if(altered){
                    var previous=s.plane;
                    previous.release();
                    var rig=previous.legacy?null:RotorRig.find(s.origin,s.ship);
                    s.plane=new Airframe(p,s.ship,previous.seat,previous.legacy,rig);
                    s.resetTrim();
                    s.rebuildAt=Long.MAX_VALUE;
                    // A missing chunk is not a destroyed actuator. Some legacy buses have no enumerable ports.
                    boolean unusable=!s.plane.usable() || previous.legacy
                            && (previous.engines>0 && s.plane.engines==0 || previous.surfaces>0 && s.plane.surfaces==0);
                    if(unusable || !s.plane.refresh(s.origin)){
                        s.controlsLost=unusable && previous.parts.stream().allMatch(part->s.origin.hasChunkAt(part.be.getBlockPos()))
                                && (previous.rig==null || previous.rig.rotors.stream().allMatch(r->s.origin.hasChunkAt(r.getBlockPos())));
                        if(s.flightSeat && s.controlsLost && s.health.recent(s.origin.getGameTime()) && airborne(s)){
                            fatal(p,s,false);
                            continue;
                        }
                        damagedRelease(p,s);
                        p.displayClientMessage(Component.literal(previous.rig!=null?"主旋翼已脱离 · 飞控断开":"飞控已断开 · 请检查动力和舵面后重新入座"),true);
                        continue;
                    }
                    if((rig==null)!=(previous.rig==null))s.resetLoad();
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
                smoke(p,s);
                s.engine.tick();
                if(s.plane.rig!=null)s.plane.rig.update(s,now);
                else FlightDrive.update(s,now);
                if(s.plane.rig==null)s.airborne=s.engine.on() && s.previousSpeed>=16;
                if(s.bus==null)s.lastOutput=now;
                if(current.getTickCount()%4==0)sync(p,s);
            }catch(Exception|LinkageError ex){RadarAddonMod.LOGGER.warn("[CraftFly] released after control failure",ex);if(p!=null){stop(p);p.displayClientMessage(Component.literal("飞控已断开 · 请检查部件后重新入座"),true);}else{ACTIVE.remove(s.player);release(s);}}
        }
    }
}
