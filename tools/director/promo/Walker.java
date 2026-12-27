package field92probe;

import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.bread.block.BreadHmgAccess;
import com.yourname.radaraddon.bread.block.BreadHmgAim;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgFire;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.limb.BionicSounds;
import com.yourname.radaraddon.limb.LimbCoreWalkers;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.limb.core.CoreTargets;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.Locale;

/** One isolated exercise. The foot controller, stance solver and CBC own all physical motion. */
@Mod.EventBusSubscriber(modid="field92probe")
public final class Walker {
    private static final int X=22, Z=-62;
    private static GroundTankBuild request;
    private static long id;
    private static int firstAttempt=-1, stoodAt=-1;
    private static volatile BlockPos core;
    private static final Vec3 WEST=new Vec3(-1,0,0);
    private static final int[] phases={-1,-1,-1,-1}, stamps={0,0,0,0};
    private static volatile int shots, hits, steps;
    private static final GunRound[] rounds=new GunRound[32];
    private static ServerLevel firing;
    private static Entity joined;
    private static volatile boolean finished;

    static long id(){ return id; }
    static boolean ready(){ return core!=null; }

    static void tick(MinecraftServer server,int t,int rec) {
        if(!Board.enabled || t<167)return;
        ServerLevel world=server.overworld();
        if(request==null){
            if(firstAttempt<0)firstAttempt=t;
            Vec3 site=new Vec3(Stage.X+X+.5,Stage.Y,Stage.Z+Z+.5);
            if(GroundS50Site.clear(world,site,0,true))
                request=GroundTankSpawner.request(world,"s50",site.add(0,-1,0),0);
            if(request!=null)Board.note("s50 requested "+site);
            else if(t-firstAttempt>320)throw new IllegalStateException("S50 corridor obstructed "+site);
            return;
        }
        if(!GroundTankSpawner.done(request)){
            if(t-firstAttempt>800)throw new IllegalStateException("S50 assembly timeout");
            return;
        }
        if(!GroundTankSpawner.ok(request))throw new IllegalStateException(GroundTankSpawner.result(request));
        id=GroundTankSpawner.shipId(request);
        var owner=StalkerCore.bound(id);
        var walker=LimbCoreWalkers.walker(id);
        if(core==null){
            if(owner==null || !owner.ready() || walker==null || walker.planner()==null || walker.planner().lying()){
                if(t-firstAttempt>880)throw new IllegalStateException("S50 could not rise");
                return;
            }
            if(stoodAt<0)stoodAt=t;
            if(t-stoodAt<24)return;
            // Temporarily release the patrol navigator, preserving all existing contact anchors.
            owner.campaignHold(true);
            walker.cmd.dir=new double[]{-1,0,0};
            core=owner.position().immutable();
            Board.note("s50 ready ship="+id+" core="+core+" native walker active");
        }
        if(owner==null || walker==null || walker.planner()==null || !owner.position().equals(core))
            throw new IllegalStateException("S50 controller changed");
        Object ship=VsPhysics.loadedShipById(world,id);
        Vec3 at=VsPhysics.worldPos(ship);
        Vec3 forward=ship==null?null:VsPhysics.directionToWorld(ship,WEST,false);
        if(at==null || forward==null || !Double.isFinite(forward.lengthSqr()))throw new IllegalStateException("S50 lost");
        // Walk the graded lane, with a slight heading correction. Never teleport the walker or its feet.
        double dx=Stage.X+X+.5-at.x;
        double angle=Math.toDegrees(Math.atan2(forward.x-forward.z*dx*.095,forward.z+forward.x*dx*.095));
        double remaining=Stage.Z-19-at.z;
        boolean go=rec>=0 && remaining>.35 && !finished;
        walker.cmdTick=world.getGameTime();
        // Patrol has relinquished control, so this is a pilot command. Manual
        // speeds below 1.55 m/s select waveFoot(), which can keep choosing
        // only the same two feet until the others hit their stroke limit.
        // The native pilot gait alternates diagonal pairs at the same pace.
        walker.cmd.manual=false;
        walker.cmd.dash=walker.cmd.low=walker.cmd.jump=walker.cmd.lie=false;
        walker.cmd.side=0;
        walker.cmd.turn=go ? Math.max(-18,Math.min(18,angle*2)) : 0;
        walker.cmd.brake=!go;
        double pace=rec<170 ? 1.0 : rec<350 ? 1.29 : rec<635 ? .72 : 1.27;
        walker.cmd.speed=go ? Math.min(pace,Math.max(.46,remaining*.77)) : 0;
        if(rec<0 || finished)return;
        if(walker.last!=null && walker.last.foot.length==4){
            for(int i=0;i<4;i++){
                int mode=walker.last.foot[i];
                if(mode==CoreTargets.FOOT_PLANTED && (phases[i]==CoreTargets.FOOT_SWING || phases[i]==CoreTargets.FOOT_READY)){
                    stamps[i]++;
                    steps++;
                    // LimbCoreWalker emits its contact cues only for a seated driver.
                    double[] pad=walker.last.anchor[i];
                    if(go && pad!=null && walker.last.mode==CoreTargets.NORMAL){
                        Vec3 contact=new Vec3(pad[0],pad[1]-walker.planner().legs[i].footR,pad[2]);
                        Stage.event(rec,"FOOT_CONTACT","foot",id,"pad_"+i+"_"+rec,contact,Vec3.ZERO,"CoreTargets.FOOT_PLANTED");
                        BionicSounds.play(world,contact,"servo_step");
                        BlockPos floor=BlockPos.containing(contact.add(0,-.05,0));
                        if(world.hasChunkAt(floor) && !world.isEmptyBlock(floor))
                            world.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                                    net.minecraft.core.particles.ParticleTypes.BLOCK,world.getBlockState(floor)),
                                    contact.x,contact.y+.1,contact.z,6,.4,.08,.4,.055);
                    }
                }
                phases[i]=mode;
            }
        }
        for(int i=0;i<rounds.length;i++)if(rounds[i]!=null && rounds[i].tick(rec)){
            if(rounds[i].hit())hits++;
            rounds[i]=null;
        }
        if(rec>=45 && rec<=1030 && rec%48<27 && rec%6==0)fire(world,ship,rec);
        if(rec%50==0)Board.note(String.format(Locale.ROOT,
                "s50 #%d r=%d xyz=%.2f,%.2f,%.2f forward=%.3f,%.3f steps=%s beltShots=%d hits=%d feet=%s vCmd=%.3f vTargetZ=%.3f",
                id,rec,at.x,at.y,at.z,forward.x,forward.z,Arrays.toString(stamps),shots,hits,Arrays.toString(phases),
                walker.planner().vCmd,walker.last==null?0:walker.last.vT[2]));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void joined(EntityJoinLevelEvent event) {
        if(!Board.enabled || firing==null || event.getLevel()!=firing || event.isCanceled())return;
        Entity e=event.getEntity();
        if(e.getPersistentData().getLong(LaunchIdentity.NBT_HOST_SHIP)==id)joined=e;
    }

    private static void fire(ServerLevel level,Object ship,int rec){
        BlockPos mount=core.offset(-3,0,0);
        BlockEntity be=ExistingBlockEntities.get(level,mount);
        if(!(be instanceof HeavymachinegunBlockEntity gun) || gun.operator()!=null
                || VsPhysics.shipId(VsPhysics.shipAt(level,mount))!=id)return;
        if(gun.belt()==0 && gun.lastShotTick()==0){
            gun.setBelt(BreadHmgRules.BELT);
            BreadHmgAccess.changed(be);
        }
        Direction face=be.getBlockState().getValue(BreadHmgBlock.FACING);
        Vec3 pivot=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(mount),false);
        if(pivot==null)return;
        // Sweep the upper face of the enemy's flank berm, above the infantry lane.
        // The native CBC round retains gravity, spread, inherited speed and hull checks.
        Vec3 target=new Vec3(Stage.X-2+Math.sin(rec*.058)*3,Stage.Y+6.25,Stage.Z+39.5);
        Vec3 built=BreadHmgAim.toBuilt(level,mount,target.subtract(pivot).normalize());
        double[] aim=BreadHmgRules.relAim(built.x,built.y,built.z,face.toYRot());
        if(!Double.isFinite(aim[0]+aim[1]) || Math.abs(aim[0])>BreadHmgRules.YAW_MAX
                || aim[1]<-BreadHmgRules.PITCH_DOWN || aim[1]>BreadHmgRules.PITCH_UP)return;
        gun.setAim(aim[0],aim[1]);
        int before=gun.belt();
        joined=null;
        firing=level;
        boolean ok;
        try{ok=BreadHmgFire.fire(level,mount,be.getBlockState(),be);}
        finally{firing=null;}
        if(!ok)return;
        if(gun.belt()!=before-1 || joined==null || level.getEntity(joined.getUUID())!=joined)
            throw new IllegalStateException("S50 accepted round missing belt or entity identity");
        shots++;
        for(int i=0;i<rounds.length;i++)if(rounds[i]==null){
            rounds[i]=GunRound.begin(level,joined,"s50",id,rec);
            joined=null;
            return;
        }
        throw new IllegalStateException("S50 round tracking limit");
    }

    static void capture(int tick){ if(Board.enabled && core!=null && !finished && tick>=0)WalkerPose.capture(core,tick); }
    static void finish(){
        if(finished)return;
        finished=true;
        Stage.metric("s50Steps",steps);
        for(int i=0;i<stamps.length;i++)Stage.metric("s50Foot"+i+"Contacts",stamps[i]);
        Stage.metric("s50BeltShots",shots);
        Stage.metric("s50HitCount",hits);
        WalkerPose.finish();
    }
    static void apply(double tick){ if(Board.enabled && finished && core!=null && tick>=0)WalkerPose.apply(core,tick); }
    static void restore(){ WalkerPose.restore(); }
}
