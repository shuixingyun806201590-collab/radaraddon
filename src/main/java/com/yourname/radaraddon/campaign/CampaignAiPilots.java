package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.ship.ShipDriver;
import com.yourname.radaraddon.ai.ship.ShipLoadout;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaRoster;
import com.yourname.radaraddon.ai.tac.HeliDriver;
import com.yourname.radaraddon.ai.tac.HeliRoster;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Campaign hulls flown by the new AIs (CZ-1, user 10-25 "把这些都接进战区争夺"): the stronghold slot types CampaignSiege.newAi (the attack
 * helicopters and the ground-attack jets) and the nuke mission's bomber (NukeMission). The unit stays a campaign unit in every other way
 * (hp, damage, kill credit, rewards, materialize / virtualize, the slot timer); only the stick and the weapons are the AI's:
 * <ul>
 * <li>{@link #tick} (CampaignBodies.update, every tick of a live hull) adopts the hull into GaDriver / HeliDriver while the campaign wants
 * it flown, and hands it back (release first: a helicopter leaves its static pose) when the campaign sends it home (RETURN), when it is
 * falling, or when it goes shell; CampaignBodies does not steer a hull while {@link #flies}.</li>
 * <li>{@link #release} also before a teardown (virtualize) and before the wreck (CampaignCombat).</li>
 * <li>SH-1 (user 10-27 "只做只接管战役里面的船"): every live campaign SHIP is sailed by ShipDriver (the new ship AI) for as long as it is
 * alive, not a shell, not falling and the campaign not paused; its stronghold is its home, its reach SHIP_RANGE, and the campaign's RETURN
 * only tells the AI to sail home (the hull stays flown: TAOV's navigator would wander off again).</li>
 * <li>Targets ({@link #legalShip} / {@link #legalPlayer}, GaSense / HeliSense): only players who are not exempt and their VS vehicles,
 * within RANGE of the stronghold; never the campaign's own units.</li>
 * <li>Their virtual rounds pass the campaign's launch gate (CampaignEvents.joined) and spend no campaign ammunition.</li>
 * </ul>
 * Server thread. Top-level class.
 */
@Mod.EventBusSubscriber(modid=com.yourname.radaraddon.RadarAddonMod.MOD_ID,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignAiPilots {
    private static final java.util.Set<Long> CITY_ATTACK=new java.util.HashSet<>();
    public static synchronized boolean cityAttack(long id){return CITY_ATTACK.contains(id);}
    /** The stronghold's reach for these pilots' targets (CampaignFront.ROLE_RANGE). */
    static final double RANGE=CampaignFront.ROLE_RANGE;
    /** SH-1: a warship's reach round its home (its anti-ship missiles fly 7 km). */
    static final double SHIP_RANGE=6000;
    /** Ship id -> the stronghold centre it fights over. */
    private static final Map<Long,Vec3> FLOWN=new HashMap<>();
    private static final Map<Long,Long> ESCORTS=new HashMap<>();

    static synchronized void direct(CampaignUnit u,Vec3 point,long target){
        if(u.shipId<=0 || !FLOWN.containsKey(u.shipId))return;
        FLOWN.put(u.shipId,point);
        if(target>0)ESCORTS.put(u.shipId,target);
        else ESCORTS.remove(u.shipId);
    }
    /** Ship id -> its reach when not RANGE (warships). */
    private static final Map<Long,Double> REACH=new HashMap<>();
    /** Ship id -> its fleet key when not its centre (warships: their node and side, spawned apart round it). */
    private static final Map<Long,String> ZONES=new HashMap<>();

    private CampaignAiPilots(){}

    public static synchronized boolean flies(long sid){return sid>0&&FLOWN.containsKey(sid);}

    /** The AI flying this campaign hull sees a target of its own (CampaignFront.slots keeps the no-target timer off). */
    public static boolean hasTarget(long sid){return flies(sid)&&(GaDriver.hasTarget(sid)||HeliDriver.hasTarget(sid)||ShipDriver.hasTarget(sid));}

    /** The stronghold a unit flies for when the campaign wants the new AI on it: a new-AI slot type, or the nuke mission's bomber. */
    static CampaignSite site(CampaignSavedData d,CampaignUnit u){
        for(CampaignSite s:d.sites){
            if(s.state!=CampaignSite.CONTESTED)continue;
            if(u.id.equals(s.nukeUnit))return s;
            for(SiegeSlot slot:s.slots)if(u.id.equals(slot.unit)&&CampaignSiege.newAi(slot.type))return s;
        }
        return null;
    }

    static void tick(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        if(u.kind==CampaignKind.SHIP){ship(l,d,u,ship);return;}
        long sid=u.shipId;CampaignSite s=site(d,u);
        boolean nuke=s!=null&&u.id.equals(s.nukeUnit);
        int town=CampaignCitySiege.siegeSlot(u);
        boolean city=s==null && town>=0 && AirCorps.flies(u.blueprint) && (CampaignCitySiege.airborne(l,town) || CampaignCitySiege.battle(town)!=null)
                && CampaignCitySiege.besieged(town);
        // the nuke bomber is flown until GaDriver has let it go (its run done); the slot types until the campaign sends them home
        boolean patrol=u.supportTown>=0 && u.task.equals("ENGAGE");
        boolean front=FrontHelicopters.managed(u) && FrontHelicopters.available(u);
        boolean want=(s!=null||city||patrol||front)&&u.alive()&&!u.shell&&!CampaignWreck.falling(u)&&!d.paused&&(nuke?NukeMission.active(s.nukeState)&&(s.nukeState<NukeMission.AWAY||GaDriver.pilot(sid)!=null):!u.task.equals("RETURN"));
        if(flies(sid)){
            if(!want)release(l,sid,ship,u.task.equals("RETURN")?"战役召回":"战役交还");
            else if(front && d.clock%10==0)FrontHelicopters.direct(l,u);
            return;
        }
        if(!want||nuke&&s.nukeState>=NukeMission.AWAY)return;
        String name=AiInfoName.of(ship);if(name==null||name.isBlank())name=bare(u.blueprint);
        Vec3 centre;
        if(patrol||front){
            centre=u.lastKnown;
            name=bare(u.blueprint);
        }else if(city){
            CampaignCityData cd=CampaignCityData.get(l);
            centre=CampaignCitySiege.directedFlight(u)?u.lastKnown:new Vec3(cd.x[town]+.5,cd.ey[town],cd.z[town]+.5);
            name=bare(u.blueprint);
        }else centre=new Vec3(s.pos.x,GaDriver.groundAt(l,s.pos.x,s.pos.z),s.pos.z);
        String no=u.kind==CampaignKind.HELI?HeliDriver.adopt(l,sid,HeliRoster.kind(name)):GaDriver.adopt(l,sid,GaRoster.loadout(name));
        if(no!=null){u.diagnostic="new_ai:"+no;return;}
        synchronized(CampaignAiPilots.class){if(city && !AirCorps.AA.equals(u.blueprint))CITY_ATTACK.add(sid);FLOWN.put(sid,centre);}
        if(front)FrontHelicopters.direct(l,u);
        if(nuke)GaDriver.nukeAt(l,sid,centre);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} {} flown by the {} AI (ship {})",u.contact,u.blueprint,u.kind==CampaignKind.HELI?"attack-helicopter":"ground-attack",sid);
    }

    /** SH-1: a live campaign warship is sailed by the ship AI; RETURN sends it home (recall), it is handed back only when the campaign is done with it. */
    static void ship(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        long sid=u.shipId;
        boolean want=u.alive()&&!u.shell&&!CampaignWreck.falling(u)&&!d.paused;
        if(flies(sid)){if(!want)release(l,sid,ship,"战役交还");else ShipDriver.campaign(sid,u.kind.hp>0?u.hp/u.kind.hp:1,u.task.equals("RETURN"));return;}
        if(!want)return;
        String name=AiInfoName.of(ship);if(name==null||name.isBlank())name=bare(u.blueprint);
        String no=ShipDriver.adopt(l,sid,ShipLoadout.of(name),u.home,u.contact);
        if(no!=null){u.diagnostic="ship_ai:"+no;return;}
        synchronized(CampaignAiPilots.class){FLOWN.put(sid,u.home);REACH.put(sid,SHIP_RANGE);ZONES.put(sid,"fleet:"+u.faction+":"+u.node);}
        ShipDriver.campaign(sid,u.kind.hp>0?u.hp/u.kind.hp:1,u.task.equals("RETURN"));
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} {} sailed by the ship AI (ship {})",u.contact,u.blueprint,sid);
    }

    /**
     * The control zone a flown hull fights for, as a key (GF-1: only aircraft of the same zone form a flight, GaDriver.flights), or null for a
     * hull the campaign does not fly.
     */
    public static synchronized String zone(long sid){Vec3 c=FLOWN.get(sid);if(c==null)return null;String z=ZONES.get(sid);return z!=null?z:"site:"+Math.round(c.x)+","+Math.round(c.z);}

    /** Hand the hull back to the campaign (and physics). Safe to call for a hull nobody flies. */
    public static void release(ServerLevel l,long sid,Object ship,String why){
        boolean had;synchronized(CampaignAiPilots.class){had=FLOWN.remove(sid)!=null;REACH.remove(sid);ZONES.remove(sid);ESCORTS.remove(sid);CITY_ATTACK.remove(sid);}
        if(!had)return;
        if(ship==null)ship=VsPhysics.shipById(l,sid);
        GaDriver.disown(l,sid,ship,why);HeliDriver.disown(l,sid,ship,why);ShipDriver.disown(l,sid,ship,why);
    }

    /** GaDriver let an adopted hull go by itself (the nuke run done): no longer flown, the campaign steers it from here. */
    public static synchronized void letGo(long sid){FLOWN.remove(sid);REACH.remove(sid);ZONES.remove(sid);ESCORTS.remove(sid);CITY_ATTACK.remove(sid);}

    private static boolean opponent(ServerLevel l,CampaignSavedData d,long sid,ServerPlayer p){
        if(p==null||p.serverLevel()!=l||!p.isAlive()||p instanceof net.minecraftforge.common.util.FakePlayer
                ||CampaignIntel.exempt(d,p)||TaovAllyIff.isFriendlyPlayer(l,sid,p))return false;
        long id=CampaignIntel.playerShip(p);
        return id<=0||!CampaignIff.protectedHull(l,d,new TargetIff(sid,0),id);
    }

    /** A pilot may also engage the opposing ground formation nominated at its current objective. */
    public static boolean legalShip(ServerLevel l,long sid,long target){
        Vec3 c;double reach;boolean ship;
        synchronized(CampaignAiPilots.class){c=FLOWN.get(sid);reach=REACH.getOrDefault(sid,RANGE);ship=ZONES.containsKey(sid);}
        if(c==null||target<=0)return false;
        CampaignSavedData d=CampaignSavedData.get(l);
        boolean nominated;
        synchronized(CampaignAiPilots.class){nominated=ESCORTS.getOrDefault(sid,0L)==target;}
        if(nominated && !ship && target!=sid && !CampaignIff.protectedHull(l,d,new TargetIff(sid,0),target)){
            Object hull=VsPhysics.loadedShipById(l,target);
            if(hull!=null && CampaignFront.flat(VsPhysics.worldPos(hull),c)<=96)return true;
        }
        for(ServerPlayer p:l.players())if(CampaignIntel.playerShip(p)==target
                &&(ship?!CampaignIntel.exempt(d,p):opponent(l,d,sid,p)&&CampaignIntel.airTargetShip(l,p)==target)
                &&CampaignFront.flat(CampaignIntel.playerPos(p),c)<=reach)return true;
        return false;
    }

    /** A player on foot this campaign pilot may attack: not exempt, within RANGE of its stronghold. */
    public static boolean legalPlayer(ServerLevel l,long sid,ServerPlayer p){
        Vec3 c;double reach;boolean ship;
        synchronized(CampaignAiPilots.class){c=FLOWN.get(sid);reach=REACH.getOrDefault(sid,RANGE);ship=ZONES.containsKey(sid);}
        if(c==null||p==null)return false;
        CampaignSavedData d=CampaignSavedData.get(l);
        if(CampaignFront.flat(CampaignIntel.playerPos(p),c)>reach)return false;
        if(ship)return !CampaignIntel.exempt(d,p)&&CampaignIntel.playerShip(p)==0;
        return !p.isPassenger()&&opponent(l,d,sid,p)&&(CampaignIntel.playerShip(p)==0||CampaignIntel.deckPlayer(l,p));
    }

    /** HA-2: helicopter-only player policy; world coordinates also for seated crew. */
    public static boolean legalHeliPlayer(ServerLevel l,long sid,ServerPlayer p){
        if(!VsPhysics.isLiveLevel(l))return false;
        Vec3 c;double reach;synchronized(CampaignAiPilots.class){c=FLOWN.get(sid);reach=REACH.getOrDefault(sid,RANGE);}if(c==null)return false;
        var d=CampaignSavedData.get(l);
        var u=d.byShip(sid);
        boolean front=FrontHelicopters.managed(u);
        if(front){
            if(p instanceof net.minecraftforge.common.util.FakePlayer || !FrontHelicopters.hostile(l,d,u,p))return false;
        }else if(!opponent(l,d,sid,p))return false;
        if(CampaignFront.flat(CampaignIntel.playerPos(p),c)>reach)return false;
        long vehicle=CampaignIntel.heliTargetShip(l,p);
        long hull=CampaignIntel.playerShip(p);
        if(vehicle<=0 && hull>0 && !CampaignIntel.deckPlayer(l,p))return false;
        return front?FrontHelicopters.alert(l,d,u,p,vehicle):!CampaignIntel.airborne(l,p);
    }

    /** Server stop / campaign reset: nothing is flown any more (the drivers hand their own hulls back on stop). */
    public static synchronized void clear(){FLOWN.clear();CITY_ATTACK.clear();REACH.clear();ZONES.clear();ESCORTS.clear();}
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){clear();CampaignBodies.PURGE.clear();} // PERF-PHYS: purge queue holds ship ids of this save

    private static String bare(String blueprint){if(blueprint==null)return "";int c=blueprint.indexOf(':');return c<0?blueprint:blueprint.substring(c+1);}
}
