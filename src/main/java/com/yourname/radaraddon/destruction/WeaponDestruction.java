package com.yourname.radaraddon.destruction;

import java.util.UUID;
import java.nio.charset.StandardCharsets;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.munitions.WeaponFxGate;
import com.yourname.radaraddon.munitions.TaovNukeStrike;

/** Thin migration boundary. Explicit child events get their own UUID, never position-based dedupe. */
public final class WeaponDestruction {
    private WeaponDestruction(){}
    /** BLAST-6 status only: blasts an ExplosionEvent.Start listener cancelled (no blocks and no living damage for them). */
    static long startCancelled;
    public static boolean highExplosive(LevelAccessor world,Entity source,double x,double y,double z,double power){
        if(!Double.isFinite(power)||power<=0)return false;
        return submit(world,source,new Vec3(x,y,z),Vec3.ZERO,WarheadDestructionProfile.he(power),null);
    }
    /**
     * Many missile procedures pass the hit block's position, which on a VS ship is in shipyard space (about 2.8e7
     * away). Every entry converts here, so a ship hit blasts the hull where it is in the world. A world point
     * comes back unchanged; null means the ship has no transform and the event is abandoned.
     */
    static Vec3 worldCenter(net.minecraft.world.level.Level level,Vec3 center){
        return BlastWorldPoint.worldOrNull(level,center);
    }
    /** For entries whose old primary explosion was the only source of living damage. */
    public static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power){
        return withEntityDamage(world,source,x,y,z,power,true);
    }
    /** Child events can preserve a parent's block veto without retaining its Entity/terminal UUID. */
    public static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power,boolean blocksAllowed){
        return withEntityDamage(world,source,x,y,z,power,blocksAllowed,false);
    }
    /** The caller has already sent a dedicated impact cue. All damage and cancellation checks still apply. */
    public static boolean withCustomFeedback(ServerLevel level,Vec3 at,double power){
        return withEntityDamage(level,null,at.x,at.y,at.z,power,true,true);
    }
    public static boolean withCustomFeedback(ServerLevel level,Vec3 at,double power,long ship,UUID driver){
        if(!com.yourname.radaraddon.eventplatform.EventPlatform.active(level.getServer()))return withCustomFeedback(level,at,power);
        return withEntityDamage(level,null,at.x,at.y,at.z,power,true,true,ship,driver);
    }
    private static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power,boolean blocksAllowed,boolean customFeedback){
        return withEntityDamage(world,source,x,y,z,power,blocksAllowed,customFeedback,0,null);
    }
    private static boolean withEntityDamage(LevelAccessor world,Entity source,double x,double y,double z,double power,boolean blocksAllowed,boolean customFeedback,long ship,UUID driver){
        // TC-1: every early return below used to be silent ("event fired, nothing hurt").
        if(!Double.isFinite(power)||power<=0)return TerminalDiag.declined(source,"living:no_power",new Vec3(x,y,z));
        if(WeaponFxGate.skipForeign(source))return TerminalDiag.declined(source,"living:foreign",new Vec3(x,y,z));
        if(source!=null&&TaovNukeStrike.isNuclearWarhead(source))return TerminalDiag.declined(source,"living:nuclear_own_path",new Vec3(x,y,z));
        if(!(world instanceof ServerLevel server))return false;
        Vec3 at=worldCenter(server,new Vec3(x,y,z));
        if(at==null)return TerminalDiag.declined(source,"living:no_world_center",new Vec3(x,y,z));
        if(!allowStart(server,source,at,power))return TerminalDiag.declined(source,"living:start_cancelled",at);
        submitChecked(world,source,at,Vec3.ZERO,WarheadDestructionProfile.he(power),null,true,blocksAllowed,customFeedback,ship,driver);
        if(source!=null){
            if(source.getPersistentData().getBoolean("radaraddon_destruction_living"))return TerminalDiag.declined(source,"living:already_applied",at);
            source.getPersistentData().putBoolean("radaraddon_destruction_living",true);
        }
        WeaponEntityBlast.apply(server,source,at,(float)power,customFeedback);
        return true;
    }
    public static boolean directed(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,double power){
        return submit(world,source,center,direction,WarheadDestructionProfile.he(power).directed(),null);
    }
    public static void atStorage(net.minecraft.world.level.Level level,Entity source,double x,double y,double z,double power){
        if(level.isClientSide())return;
        Vec3 at=BlastWorldPoint.worldOrNull(level,new Vec3(x,y,z));
        if(at==null)return;
        withEntityDamage(level,source,at.x,at.y,at.z,power);
    }
    public static boolean submit(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,WarheadDestructionProfile profile,UUID childEvent){
        return submitChecked(world,source,center,direction,profile,childEvent,false);
    }
    private static boolean submitChecked(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,WarheadDestructionProfile profile,UUID childEvent,boolean startChecked){
        return submitChecked(world,source,center,direction,profile,childEvent,startChecked,true,false,0,null);
    }
    private static boolean submitChecked(LevelAccessor world,Entity source,Vec3 center,Vec3 direction,WarheadDestructionProfile profile,UUID childEvent,boolean startChecked,boolean inheritedBlocksAllowed,boolean customFeedback,long launcher,UUID operator){
        if(!(world instanceof ServerLevel level))return false;
        if(WeaponFxGate.skipForeign(source))return TerminalDiag.declined(source,"submit:foreign",center);
        if(source!=null&&TaovNukeStrike.isNuclearWarhead(source))return TerminalDiag.declined(source,"submit:nuclear_own_path",center);
        boolean blocksAllowed=inheritedBlocksAllowed&&(source==null||com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreak(source));
        if(!Double.isFinite(center.x)||!Double.isFinite(center.y)||!Double.isFinite(center.z))return TerminalDiag.declined(source,"submit:non_finite",null);
        // FX-02: a collision snapshot gives the true hit face and the pre-impact velocity; without one, the old guess.
        ImpactSnapshot snap=source==null?null:ImpactSnapshots.take(source,level.getGameTime());
        Vec3 snapped=snapshotCenter(level,snap,center);
        String snapUsed=snap==null?"none":(snapped!=null?"face":"vel")+(snap.waited()>0?"+"+snap.waited()+"t":"");
        center=snapped!=null?snapped:ImpactPoint.refine(level,source,center);
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,net.minecraft.core.BlockPos.containing(center));
        if(ship!=null){
            Vec3 dir=direction.lengthSqr()>1e-12?com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,direction,false):direction;
            Vec3 yard=center;
            center=worldCenter(level,center);
            if(center==null)return TerminalDiag.declined(source,"submit:no_world_center",yard);
            if(dir!=null)direction=dir;
        }
        Vec3 incident=null;
        if(source!=null){
            // World-space flight direction at impact: the shot line for the direct-hit core's armour thickness and,
            // for missiles, the jet traced before the blast rays (DestructionJob). Plain HE ignores it (directional 0).
            // Pre-impact snapshot first: by now AbstractArrow may have reversed (refused hurt) or replaced it.
            incident=worldVector(level,source,ImpactIncident.resolve(snap,source.getDeltaMovement(),level.getGameTime()));
            if(incident!=null){
                if(direction.lengthSqr()<1e-12)direction=incident;
                double jet=profile.penetration()>0?0:WarheadPenetration.of(source,profile.power());
                if(jet>0)profile=profile.withPenetration(jet);
            }
        }
        if(!startChecked&&!allowStart(level,source,center,profile.power()))return TerminalDiag.declined(source,"submit:start_cancelled",center);
        UUID sourceId=source==null?null:source.getUUID();
        UUID id=childEvent!=null?childEvent:sourceId==null?UUID.randomUUID():mainBlastId(sourceId);
        UUID owner=source instanceof Projectile projectile&&projectile.getOwner()!=null?projectile.getOwner().getUUID():null;
        if(com.yourname.radaraddon.eventplatform.EventPlatform.active(level.getServer())){
            if(operator!=null)owner=operator;
            else if(owner==null)owner=com.yourname.radaraddon.campaign.CampaignCombat.owner(source);
        }
        long seed=DestructionMath.mix(id.getMostSignificantBits()^id.getLeastSignificantBits());
        WeaponDestructionService.rememberLaunch(id,com.yourname.radaraddon.combat.ShipDamageEvents.launchShipOf(source));
        if(launcher>0)WeaponDestructionService.rememberLaunch(id,launcher);
        boolean submitted=WeaponDestructionService.get(level).submit(level,new DestructionRequest(id,sourceId,owner,seed,center,direction,profile,incident,snapUsed),true,blocksAllowed,source,customFeedback);
        if(submitted){
            com.yourname.radaraddon.observer.ReplayCombatHooks.blast(level,id,source);
            UUID shooter=com.yourname.radaraddon.campaign.CampaignCombat.owner(source);
            com.yourname.radaraddon.campaign.CampaignCollision.blast(level,id,center,profile.power(),shooter,sourceId);
            // STRIKE-1: company bombing contracts count world-space bomb blasts (no-op without an active one).
            // a null source here is a bomb's own child blast (cluster bomblets, heavy-bomb ring): counts as a bomb
            com.yourname.radaraddon.company.strike.StrikeHooks.blast(level,center,profile.power(),shooter,source==null||com.yourname.radaraddon.bread.BombFallAudio.isBombClass(source));
        }
        return submitted;
    }
    /**
     * Snapshot centre in the SAME frame as {@code submitted}, or null. Entries hand over either a shipyard block
     * corner or an already world point (Agm2tanshe passes its own position, with a world cone direction). The
     * snapshot lives in its block's frame, so a world point is moved into it for the distance check and the
     * result is moved back: handing a shipyard point back for a world entry would send the caller's world
     * direction through the ship branch a second time (Fable FX-02 review, must-fix 1).
     */
    private static Vec3 snapshotCenter(ServerLevel level,ImpactSnapshot snap,Vec3 submitted){
        if(snap==null||snap.hit()==null||snap.face()==null||snap.blockPos()==null)return null;
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,snap.blockPos());
        boolean worldEntry=ship!=null&&com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,net.minecraft.core.BlockPos.containing(submitted))==null;
        return ImpactIncident.centerFor(snap,submitted,worldEntry,
            p->com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(ship,p,false),
            p->com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,p,false));
    }
    /** A projectile dragged into a ship's shipyard flies in ship coordinates; its velocity goes to world here. */
    private static Vec3 worldVector(ServerLevel level,Entity source,Vec3 v){
        if(v==null)return null;
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,net.minecraft.core.BlockPos.containing(source.position()));
        if(ship==null)return v;
        Vec3 w=com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,v,false);
        return w==null||w.lengthSqr()<1e-12?null:w.normalize();
    }
    /** The event id of a weapon's main blast; a second submit with it is a duplicate and ignored. */
    public static UUID mainBlastId(UUID sourceId){
        return UUID.nameUUIDFromBytes((sourceId+":main-blast").getBytes(StandardCharsets.UTF_8));
    }
    /** Call only after safe-drop/fuse checks. Protects all effects of a terminal event, not just blocks. */
    public static boolean beginTerminal(Entity source){
        return beginTerminal(source,source==null?Vec3.ZERO:source.position(),1);
    }
    public static boolean beginTerminal(Entity source,Vec3 center,double power){
        if(source==null||source.level().isClientSide())return false;
        // Every refusal below used to be silent: a refused burst and an air burst that touched nothing looked the same in
        // the log (user 11-02, R-37M). One throttled line per reason; behaviour unchanged.
        if(WeaponFxGate.skipForeign(source))return refused(source,"foreign",center);
        // No world point (ship transform gone): end the munition rather than blast a guessed spot.
        if(center==null){source.discard();return refused(source,"no_world_point",null);}
        var tag=source.getPersistentData();
        if(tag.getBoolean("radaraddon_destruction_terminal"))return refused(source,"already_terminal",center);
        tag.putBoolean("radaraddon_destruction_terminal",true);
        if(!(source.level() instanceof ServerLevel level)){source.discard();return refused(source,"not_server_level",center);}
        Vec3 at=worldCenter(level,center);
        if(at==null){source.discard();return refused(source,"no_world_center",center);}
        if(!allowStart(level,source,at,power)){source.discard();return refused(source,"start_cancelled",at);}
        return true;
    }
    /** Logs a refused terminal event (throttled per reason) and returns false. */
    static boolean refused(Entity source,String reason,Vec3 at){
        long dropped=DiagThrottle.allow("terminal:"+reason);
        if(dropped>=0)com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
                "[weapon-destruction] terminal refused reason=%s source=%s id=%d age=%d at=%s launchShip=%d (+%d similar)",
                reason,source==null?"none":source.getType().toShortString(),source==null?-1:source.getId(),source==null?-1:source.tickCount,
                at==null?"null":String.format(java.util.Locale.ROOT,"%.1f,%.1f,%.1f",at.x,at.y,at.z),
                source==null?0L:source.getPersistentData().getLong("launch_ship"),dropped));
        return false;
    }
    private static boolean allowStart(ServerLevel level,Entity source,Vec3 center,double power){
        if(source!=null&&source.getPersistentData().contains("radaraddon_destruction_start"))return source.getPersistentData().getBoolean("radaraddon_destruction_start");
        boolean allowed=!net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.ExplosionEvent.Start(level,new DestructionExplosion(level,source,center,(float)power)));
        if(source!=null)source.getPersistentData().putBoolean("radaraddon_destruction_start",allowed);
        if(!allowed)startCancelled++;
        // Computed once per weapon: a listener cancelling it (own-ship safety, a protection mod) means no blast at all.
        if(!allowed&&DiagThrottle.allow("start_cancelled")>=0)com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
                "[weapon-destruction] blast start cancelled by an ExplosionEvent.Start listener: source=%s at %.1f %.1f %.1f launchShip=%d",
                source==null?"none":source.getClass().getSimpleName(),center.x,center.y,center.z,
                source==null?0L:source.getPersistentData().getLong("launch_ship")));
        return allowed;
    }
}
