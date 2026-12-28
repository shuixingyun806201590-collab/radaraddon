package com.yourname.radaraddon.limb;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.GroundTacCrew;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;

/** S50 ground-core binding. Only the matching, deployed TAOV hull may capture its five chains.
 * Never repair battle damage, reset health on chunk reload or transfer control to a recycled id. */
public final class StalkerCore {
    private static final Long2ObjectOpenHashMap<StalkerCore> LIVE=new Long2ObjectOpenHashMap<>();
    private static final Iterable<StalkerCore> CONTACTS=java.util.Collections.unmodifiableCollection(LIVE.values());
    private static final Direction[] FACE={Direction.NORTH,Direction.SOUTH,Direction.NORTH,Direction.SOUTH,Direction.EAST};
    private static final float[] YAW={-45,45,45,-45,0};
    private final GroundCoreBlockEntity core;
    final java.util.UUID session=java.util.UUID.randomUUID();
    private final BlockPos[] parts;
    private final BlockPos managerPos;
    private long id;
    private String contactKey;
    private double hullMass;
    private AIManagerBlockEntity baselineOwner;
    private int ticks;
    private boolean paused, friendly, failed, campaignHold;
    private UUID campaignOwner;
    private Vec3 dropPad;
    private int descent,settled;
    public void dropAt(Vec3 pad){
        if(campaignOwner!=null && dropPad==null && descent==0 && pad!=null && Double.isFinite(pad.lengthSqr())){
            dropPad=pad;core.setChanged();
        }
    }
    boolean urban(){return campaignOwner!=null;}
    boolean descending(){return dropPad!=null;}
    private void land(ServerLevel level,Object ship){
        if(dropPad==null || paused)return;
        var w=LimbCoreWalkers.walker(id);
        var s=LimbCoreWalker.state(ship);
        if(s==null || w==null || w.planner()==null)return;
        double gap=s.p[1]-dropPad.y-w.planner().h0;
        double max=Math.sqrt(16+13*Math.max(0,gap));
        // Some VS backends accept continuous forces only. Stop braking as soon as the leg stroke takes over.
        if(s.v[1]<-max && gap>0 && Double.isFinite(s.mass) && s.mass>0)
            VsPhysics.applyForceY(ship,s.mass*Math.min(28,9.81+(-max-s.v[1])*6));
        descent++;
        if(w.supports>=3 && w.planner().jump==com.yourname.radaraddon.limb.core.CorePlanner.JUMP_NONE
                && s.tilt()<10 && Math.abs(s.v[1])<1.5 && Math.abs(gap)<3){
            if(++settled>=3){
                S50Impact.burst(level,dropPad,5,32);
                S50Impact.shake(level,dropPad,20,.5f,10);
                StalkerSounds.play(level,dropPad,StalkerSounds.IMPACT,1.4f,.75f);
                RadarAddonMod.LOGGER.info("[S50Drop] ship={} landed={} tilt={} supports={} vy={}",id,dropPad,s.tilt(),w.supports,s.v[1]);
                dropPad=null;core.setChanged();
            }
        }else settled=0;
        if(dropPad!=null && descent>300){
            RadarAddonMod.LOGGER.warn("[S50Drop] ship={} unstable pad={} gap={} tilt={} feet={} cancel",id,dropPad,gap,s.tilt(),w.supports);
            dropPad=null;
            if(owns(level,ship))AIServer.MANAGER.discard(id);
        }
    }
    private String reason="等待船体";
    private long retry;

    public StalkerCore(GroundCoreBlockEntity core,CompoundTag tag) {
        this.core=core;
        BlockPos p=core.getBlockPos();
        parts=new BlockPos[]{p.offset(1,-2,-3),p.offset(1,-2,3),p.offset(12,-2,-4),p.offset(12,-2,4),p.offset(5,2,0)};
        managerPos=p.east(2);
        double saved=tag.getDouble("S50HullMass");
        if (saved>1 && Double.isFinite(saved)) hullMass=saved;
        paused=tag.getBoolean("S50Paused");
        if(tag.contains("S50Pad"))dropPad=Vec3.atBottomCenterOf(BlockPos.of(tag.getLong("S50Pad")));
        if (tag.hasUUID("S50Campaign")) campaignOwner=tag.getUUID("S50Campaign");
    }

    public void save(CompoundTag tag) {
        if (hullMass>1) tag.putDouble("S50HullMass",hullMass);
        if(dropPad!=null)tag.putLong("S50Pad",BlockPos.containing(dropPad).asLong());
        if (paused) tag.putBoolean("S50Paused",true);
        if (campaignOwner!=null) tag.putUUID("S50Campaign",campaignOwner);
    }

    /** Server thread only. At most 64 bindings, never a search of the shipyard. */
    public static Iterable<StalkerCore> contacts() { return CONTACTS; }
    public long shipId() { return id; }
    public String contactKey() { return contactKey; }

    /** The four walking legs followed by the tail. A player-added arm on the hull is not part of the S50. */
    public int limbIndex(BlockPos base) {
        for (int i=0; i<parts.length; i++) if (parts[i].equals(base)) return i;
        return -1;
    }

    public int targetSide(ServerLevel level,Object hull) {
        if (failed || campaignHold || !owns(level,hull) || health(hull)<=0) return 0;
        var net=AIServer.MANAGER.getNetworkOf(id);
        var info=net==null ? null : net.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        if (info==null || !"radaraddon".equals(info.namespace) || !"s50".equals(info.name)
                || friendly!=(info.isFriendly || info.hired)) return 0;
        return friendly ? 1 : -1;
    }

    public static StalkerCore bound(long id) { return LIVE.get(id); }
    public static boolean offer(ServerLevel level,Vec3 at,UUID sender,UUID target,long expires,boolean friendly) {
        return StalkerUnit.offer(level,at,sender,target,expires,friendly);
    }
    public static boolean locking(long id) { return StalkerUnit.locking(id); }
    public static String phase(long id) { return StalkerUnit.phase(id); }
    public static void pooled(long id) {
        StalkerCore owner=LIVE.get(id);
        if(owner!=null){
            if(owner.core.getLevel() instanceof ServerLevel level){
                for(var pos:owner.parts)if(ExistingBlockEntities.get(level,pos) instanceof LimbBaseBlockEntity base)
                    base.retireStalker(level,id);
                LimbCoreWalkers.remove(level,id);
            }
            owner.detach();
        }
    }

    public void detach() {
        if (id>0 && LIVE.remove(id,this)) {
            StalkerUnit.drop(this,id);
            var walker=LimbCoreWalkers.walker(id);
            if (walker!=null) walker.stalkerForward=null;
        }
        id=0;
        baselineOwner=null;
        ticks=0;
        retry=0;
    }

    /** Only a verified S50 from the current spawn request may go back to the pool. */
    public void abortBuild(ServerLevel level,Object ship) {
        if (owns(level,ship) && !paused && !ready()) AIServer.MANAGER.discard(id);
    }

    public static void clear() { LIVE.clear(); drillSession=null; }

    public static StalkerCore nearest(ServerLevel level,Vec3 from,double range) {
        StalkerCore best=null;
        double dist=range*range;
        for (var state:LIVE.values()) {
            if (state.core.getLevel()!=level || state.core.isRemoved()) continue;
            Object ship=VsPhysics.loadedShipById(level,state.id);
            Vec3 point=ship==null ? null : VsPhysics.worldPos(ship);
            if (point!=null && from.distanceToSqr(point)<dist) {
                dist=from.distanceToSqr(point);
                best=state;
            }
        }
        return best;
    }

    public String status() {
        return "S50 #"+id+" "+(friendly?"友方 ":"敌方 ")+(paused?"已停机":ready()?StalkerUnit.describe(id):reason);
    }

    public boolean ready() {
        var walker=LimbCoreWalkers.walker(id);
        return !failed && hullMass>1 && walker!=null && walker.planner()!=null && StalkerUnit.active(id);
    }

    public boolean failed() { return failed; }

    private static UUID drillSession;
    public void testPatrol() { if (campaignOwner==null) drillSession=session; }

    public static StalkerCore patrol(ServerLevel level) {
        if (drillSession!=null) for (var core:LIVE.values())
            if (core.core.getLevel()==level && core.session.equals(drillSession)) return core;
        return null;
    }

    public boolean recall(ServerLevel level) {
        Object ship=VsPhysics.loadedShipById(level,id);
        if (!session.equals(drillSession) || campaignOwner!=null || !owns(level,ship)
                || StalkerUnit.taken(level,ship,id)
                || com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(level,ship)) return false;
        AIServer.MANAGER.discard(id);
        drillSession=null;
        return true;
    }

    // A patrol may steer only its live deployment, never an unrelated occupant of a reused ship ID.
    private boolean patrolling(ServerLevel level,UUID token) {
        var data=core.getPersistentData();
        return token!=null && data.hasUUID("FrontSpawn") && token.equals(data.getUUID("FrontSpawn"))
                && campaignOwner==null && owns(level,VsPhysics.loadedShipById(level,id));
    }
    public static boolean patrolContact(ServerLevel level,long id,UUID token) {
        var active=LIVE.get(id);
        return active!=null && active.patrolling(level,token) && StalkerUnit.contact(active,id);
    }
    public static void patrolOrder(ServerLevel level,long id,UUID token,Vec3 at) {
        var active=LIVE.get(id);
        if (active!=null && active.patrolling(level,token) && active.ready() && at!=null
                && Double.isFinite(at.lengthSqr()) && level.hasChunkAt(BlockPos.containing(at)))
            StalkerUnit.waypoint(active,id,at,level.getGameTime()+45);
    }

    public void assign(UUID unit) {
        if (campaignOwner==null) { campaignOwner=unit; core.setChanged(); }
    }

    public boolean matches(UUID unit) { return unit!=null && unit.equals(campaignOwner); }

    /** Stand-down is temporary and must not toggle the manual-control latch. */
    public void campaignHold(boolean hold) {
        if (hold==campaignHold) return;
        campaignHold=hold;
        if (hold) { StalkerUnit.drop(this,id); reason="守城休战"; }
        else retry=0;
    }
    public BlockPos position() { return core.getBlockPos(); }
    boolean friendly() { return friendly; }

    public void setEnabled(boolean enabled) {
        paused=!enabled;
        if (paused) StalkerUnit.drop(this,id);
        else { retry=0; reason="等待接管"; }
        core.setChanged();
    }

    void manual() {
        paused=true;
        core.setChanged();
    }

    boolean owns(ServerLevel level,Object ship) {
        return !core.isRemoved() && core.getLevel()==level && LIVE.get(id)==this
                && identity(level,ship,id) && VsPhysics.shipId(VsPhysics.shipAt(level,position()))==id;
    }

    private static boolean identity(ServerLevel level,Object ship,long id) {
        var pool=AIServer.MANAGER;
        return id>0 && ship!=null && pool!=null && pool.isAI(id) && !pool.isInPool(id)
                && pool.getLevelOf(id).orElse(null)==level && VsPhysics.shipId(ship)==id
                && VsPhysics.isShipInDimension(level,ship);
    }

    double health(Object ship) {
        double mass=GroundTaovTurret.inertiaMass(ship);
        if (!(mass>1) || !Double.isFinite(mass) || !(hullMass>1)) return 0;
        double span=hullMass*(1-GroundTacCrew.MASS_DEADLINE);
        return Math.max(0,Math.min(1,1-(hullMass-AiCombatMass.effectiveMass(id,mass))/span));
    }

    public void tick(ServerLevel level) {
        if (failed || level.getGameTime()<retry) return;
        try {
            update(level);
        } catch (RuntimeException ex) {
            fail("装配异常");
            RadarAddonMod.LOGGER.error("[S50] initialization at {}",position(),ex);
        }
    }

    private void fail(String why) {
        failed=true;
        reason=why;
        StalkerUnit.drop(this,id);
        RadarAddonMod.LOGGER.warn("[S50] ship {} at {}: {}",id,position(),why);
    }

    private void update(ServerLevel level) {
        Object ship=VsPhysics.shipAt(level,position());
        long shipId=VsPhysics.shipId(ship);
        if (!identity(level,ship,shipId) || id!=0 && id!=shipId) {
            detach();
            retry=level.getGameTime()+5;
            return;
        }
        // The AI manager and hull core have fixed relative cells on the original WEST-facing hull.
        if (!(ExistingBlockEntities.get(level,managerPos) instanceof AIManagerBlockEntity manager)
                || VsPhysics.shipId(VsPhysics.shipAt(level,managerPos))!=shipId) {
            detach();
            return;
        }
        if (id==0) {
            var info=manager.aiNetwork().map(net -> net.getAttachedData().get(TaovAISpawningUtils.AI_INFO)).orElse(null);
            if (info==null || !"radaraddon".equals(info.namespace) || !"s50".equals(info.name)) return;
            if (LIVE.size()>=64 || LIVE.containsKey(shipId)) return;
            // The blank BE may have ticked before TAOV restored DriveModel. Retire its wheel pilot once.
            com.yourname.radaraddon.ai.ground.GroundPilots.forget(shipId);
            id=shipId;
            friendly=info.isFriendly || info.hired;
            contactKey="s50:"+UUID.randomUUID()+":"+id; // even the same BE can be rebound after pooling
            LIVE.put(id,this);
            reason="等待方块和强力胶";
        }
        if (ticks<4 || hullMass==0) ticks++;
        if (ticks<4) return;
        if (hullMass==0) {
            if (paused || !initialize(level,ship)) return;
        } else if (baselineOwner!=manager) {
            // TAOV does not persist initialMass. Restoring the saved healthy hull mass must
            // never replace it with today's damaged hull or clear outstanding damage.
            if (GroundTaovTurret.rebaseline(level,ship,hullMass).startsWith("not ")) {
                retry=level.getGameTime()+10;
                return;
            }
        }
        if (baselineOwner!=manager) {
            // Includes saved hulls whose existing part tables are restored without assembling again.
            for (BlockPos pos:parts) {
                if (ExistingBlockEntities.get(level,pos) instanceof LimbBaseBlockEntity base && base.assembled()
                        && VsPhysics.shipId(VsPhysics.shipAt(level,pos))==id) base.stalkerHull(id);
            }
        }
        baselineOwner=manager;
        land(level,ship);
        if (locking(id)) BionicSounds.warning(level,ship,Vec3.atCenterOf(position()));
        if (!AiCombatMass.spanKnown(id)) AiCombatMass.noteHpSpan(id,hullMass*(1-GroundTacCrew.MASS_DEADLINE));
        if (paused || campaignHold || StalkerUnit.active(id)) return;
        if (health(ship)<=0) { reason="船体失能"; retry=level.getGameTime()+20; return; }
        if (StalkerUnit.taken(level,ship,id)) { manual(); return; }
        BlockPos anchor=null;
        for (int i=0;i<4;i++) {
            if (!level.hasChunkAt(parts[i])) return;
            if (ExistingBlockEntities.get(level,parts[i]) instanceof LimbBaseBlockEntity leg && leg.assembled()
                    && leg.legUsable() && leg.leg()!=null && VsPhysics.shipId(VsPhysics.shipAt(level,parts[i]))==id) {
                anchor=parts[i];
                break;
            }
        }
        if (anchor==null) { reason="没有可用的腿"; retry=level.getGameTime()+20; return; }
        var walker=LimbCoreWalkers.forStalker(level,id,anchor);
        if (walker==null) { reason="步态不可用"; retry=level.getGameTime()+20; return; }
        Direction facing=core.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        walker.stalkerForward=LimbKinematics.forward(facing.get2DDataValue());
        walker.cmd.dir=walker.stalkerForward.clone();
        if (!StalkerUnit.bind(level,id,parts,this)) { retry=level.getGameTime()+20; reason="控制器已满"; return; }
        reason="等待站立";
    }

    private boolean initialize(ServerLevel level,Object ship) {
        // TAOV may restore tags and glue after the blocks. Never take a partial chain.
        if (ticks>31) { fail("基座、关节或胶合范围不完整"); return false; }
        if (ticks%3!=1) return false;
        var bases=new LimbBaseBlockEntity[5];
        for (int i=0;i<5;i++) {
            if (!(ExistingBlockEntities.get(level,parts[i]) instanceof LimbBaseBlockEntity b)
                    || b.facing()!=FACE[i] || b.operator!=null || b.anyOut()
                    || VsPhysics.shipId(VsPhysics.shipAt(level,parts[i]))!=id) return false;
            if (!b.assembled() && !LimbAssembler.readyForS50(level,parts[i],FACE[i],i==4?180:76)) return false;
            bases[i]=b;
        }
        for (int i=0;i<5;i++) {
            var b=bases[i];
            b.stalkerHull(id);
            b.setMountYawDeg(YAW[i]);
            if (!b.assembleForS50() || b.hinges().length!=(i==4?15:3)
                    || (i==4 ? !b.tentacle() || b.lance() : b.leg()==null)) {
                fail("无法装配第 "+(i+1)+" 个基座");
                return false;
            }
        }
        double mass=GroundTaovTurret.inertiaMass(ship);
        String result=GroundTaovTurret.rebaseline(level,ship,mass);
        if (result.startsWith("not ")) { fail("质量基线不可用 "+result); return false; }
        hullMass=mass;
        AiCombatMass.clear(id);
        core.setChanged();
        RadarAddonMod.LOGGER.info("[S50] ship {} assembled, 4 legs, 1 claw, TAOV mass {}",id,result);
        return true;
    }
}
