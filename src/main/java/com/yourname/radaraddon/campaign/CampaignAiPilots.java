package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaRoster;
import com.yourname.radaraddon.ai.tac.HeliDriver;
import com.yourname.radaraddon.ai.tac.HeliRoster;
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
 * <li>Targets ({@link #legalShip} / {@link #legalPlayer}, GaSense / HeliSense): only players who are not exempt and their VS vehicles,
 * within RANGE of the stronghold; never the campaign's own units.</li>
 * <li>Their virtual rounds pass the campaign's launch gate (CampaignEvents.joined) and spend no campaign ammunition.</li>
 * </ul>
 * Server thread. Top-level class.
 */
@Mod.EventBusSubscriber(modid=com.yourname.radaraddon.RadarAddonMod.MOD_ID,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignAiPilots {
    /** The stronghold's reach for these pilots' targets (CampaignFront.ROLE_RANGE). */
    static final double RANGE=CampaignFront.ROLE_RANGE;
    /** Ship id -> the stronghold centre it fights over. */
    private static final Map<Long,Vec3> FLOWN=new HashMap<>();

    private CampaignAiPilots(){}

    public static synchronized boolean flies(long sid){return sid>0&&FLOWN.containsKey(sid);}

    /** The AI flying this campaign hull sees a target of its own (CampaignFront.slots keeps the no-target timer off). */
    public static boolean hasTarget(long sid){return flies(sid)&&(GaDriver.hasTarget(sid)||HeliDriver.hasTarget(sid));}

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
        long sid=u.shipId;CampaignSite s=site(d,u);
        boolean nuke=s!=null&&u.id.equals(s.nukeUnit);
        // the nuke bomber is flown until GaDriver has let it go (its run done); the slot types until the campaign sends them home
        boolean want=s!=null&&u.alive()&&!u.shell&&!CampaignWreck.falling(u)&&!d.paused&&(nuke?NukeMission.active(s.nukeState)&&(s.nukeState<NukeMission.AWAY||GaDriver.pilot(sid)!=null):!u.task.equals("RETURN"));
        if(flies(sid)){if(!want)release(l,sid,ship,u.task.equals("RETURN")?"战役召回":"战役交还");return;}
        if(!want||nuke&&s.nukeState>=NukeMission.AWAY)return;
        String name=AiInfoName.of(ship);if(name==null||name.isBlank())name=bare(u.blueprint);
        Vec3 centre=new Vec3(s.pos.x,GaDriver.groundAt(l,s.pos.x,s.pos.z),s.pos.z);
        String no=u.kind==CampaignKind.HELI?HeliDriver.adopt(l,sid,HeliRoster.kind(name)):GaDriver.adopt(l,sid,GaRoster.loadout(name));
        if(no!=null){u.diagnostic="new_ai:"+no;return;}
        synchronized(CampaignAiPilots.class){FLOWN.put(sid,centre);}
        if(nuke)GaDriver.nukeAt(l,sid,centre);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign unit {} {} flown by the {} AI (ship {})",u.contact,u.blueprint,u.kind==CampaignKind.HELI?"attack-helicopter":"ground-attack",sid);
    }

    /**
     * The control zone a flown hull fights for, as a key (GF-1: only aircraft of the same zone form a flight, GaDriver.flights), or null for a
     * hull the campaign does not fly.
     */
    public static synchronized String zone(long sid){Vec3 c=FLOWN.get(sid);return c==null?null:"site:"+Math.round(c.x)+","+Math.round(c.z);}

    /** Hand the hull back to the campaign (and physics). Safe to call for a hull nobody flies. */
    public static void release(ServerLevel l,long sid,Object ship,String why){
        boolean had;synchronized(CampaignAiPilots.class){had=FLOWN.remove(sid)!=null;}
        if(!had)return;
        if(ship==null)ship=VsPhysics.shipById(l,sid);
        GaDriver.disown(l,sid,ship,why);HeliDriver.disown(l,sid,ship,why);
    }

    /** GaDriver let an adopted hull go by itself (the nuke run done): no longer flown, the campaign steers it from here. */
    public static synchronized void letGo(long sid){FLOWN.remove(sid);}

    /** A VS hull this campaign pilot may attack: a non-exempt player's vehicle within RANGE of its stronghold. */
    public static boolean legalShip(ServerLevel l,long sid,long target){
        Vec3 c;synchronized(CampaignAiPilots.class){c=FLOWN.get(sid);}if(c==null||target<=0)return false;
        CampaignSavedData d=CampaignSavedData.get(l);
        for(ServerPlayer p:l.players())if(!CampaignIntel.exempt(d,p)&&CampaignIntel.playerShip(p)==target)
            return CampaignFront.flat(p.position(),c)<=RANGE;
        return false;
    }

    /** A player on foot this campaign pilot may attack: not exempt, within RANGE of its stronghold. */
    public static boolean legalPlayer(ServerLevel l,long sid,ServerPlayer p){
        Vec3 c;synchronized(CampaignAiPilots.class){c=FLOWN.get(sid);}if(c==null||p==null)return false;
        CampaignSavedData d=CampaignSavedData.get(l);
        return !CampaignIntel.exempt(d,p)&&CampaignIntel.playerShip(p)==0&&CampaignFront.flat(p.position(),c)<=RANGE;
    }

    /** Server stop / campaign reset: nothing is flown any more (the drivers hand their own hulls back on stop). */
    public static synchronized void clear(){FLOWN.clear();}
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){clear();}

    private static String bare(String blueprint){if(blueprint==null)return "";int c=blueprint.indexOf(':');return c<0?blueprint:blueprint.substring(c+1);}
}
