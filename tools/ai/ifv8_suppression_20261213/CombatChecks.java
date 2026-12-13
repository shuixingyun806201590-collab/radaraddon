package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.ai.ground.GroundOpticalSight;
import com.yourname.radaraddon.ai.ground.GroundRcwsGun;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import sun.misc.Unsafe;

/** Actual coreTick and lifecycle methods, with explicit native-weapon/target/optical boundaries and real MC/Forge types. */
public final class CombatChecks {
    private static int checks;
    private static Unsafe unsafe;
    private static TestLevel world;
    private static final long SHIP = 73;
    private static final String KEY = "player:00000000-0000-0000-0000-000000000001";
    private static final UUID OWNER = new UUID(0, 1);
    private static final Vec3 SEEN = new Vec3(40, 2, 0), HIDDEN = new Vec3(60, 2, 20);

    public static final class TestChunks extends ServerChunkCache {
        Set<String> missing;
        LevelChunk placeholder;
        int reads;
        TestChunks(){super(null,null,null,null,null,null,0,0,false,null,null,null);}
        @Override public LevelChunk getChunkNow(int x,int z){ reads++; return missing.contains(x+","+z)?null:placeholder; }
    }
    public static final class TestLevel extends ServerLevel {
        long time;
        TestChunks chunks;
        TestLevel(){super(null,null,null,null,Level.OVERWORLD,null,null,false,0L,List.of(),false,null);}
        @Override public long getGameTime(){return time;}
        @Override public boolean isLoaded(BlockPos pos){return true;}
        @Override public BlockEntity getBlockEntity(BlockPos pos){return null;}
        @Override public ServerChunkCache getChunkSource(){return chunks;}
    }
    private static void expect(boolean yes,String why){checks++;if(!yes)throw new AssertionError(why);}
    private static GroundIfvTarget at(Vec3 point){return new GroundIfvTarget(KEY,OWNER,0,OWNER,"","",point,new Vec3(9,0,7),.3);}
    private static void tick(long now){world.time=now;GroundIfvTargets.refreshes=0;GroundIfvCombat.coreTick(world,BlockPos.ZERO,"ifv8");}
    private static void ticks(long first,long last){for(long t=first;t<=last;t++)tick(t);}
    private static GroundIfvCombatState state(){return GroundIfvCombat.nearest(world,new Vec3(0,2,0));}
    private static void reset()throws Exception{
        GroundIfvCombat.stopped(null);
        world=(TestLevel)unsafe.allocateInstance(TestLevel.class);world.time=100;
        world.chunks=(TestChunks)unsafe.allocateInstance(TestChunks.class);world.chunks.missing=new HashSet<>();
        world.chunks.placeholder=(LevelChunk)unsafe.allocateInstance(LevelChunk.class);
        VsPhysics.TEST_SHIP=new Object();VsPhysics.TEST_SHIP_ID=SHIP;
        GroundRcwsGun.reset();GroundOpticalSight.VISIBLE=true;GroundIfvTargets.reset();GroundIfvHearing.reset();
        GroundTankSpawner.BUILDING=false;GroundIfvTargets.TARGET=at(SEEN);
    }
    private static void visibleScene()throws Exception{
        reset();ticks(100,160);
        expect(GroundRcwsGun.SHOTS>0,"visible native cannon path never fired");
        expect(state()!=null&&state().target!=null,"visible target was not acquired");
    }
    private static void hide(){GroundOpticalSight.VISIBLE=false;GroundIfvTargets.TARGET=at(HIDDEN);}

    public static void main(String[] args)throws Exception{
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        Field field=Unsafe.class.getDeclaredField("theUnsafe");field.setAccessible(true);unsafe=(Unsafe)field.get(null);
        visibleScene();hide();int before=GroundRcwsGun.SHOTS;
        ticks(161,190);
        expect(GroundRcwsGun.SHOTS>before,"wall occlusion still prevents every suppression shot");
        expect(GroundRcwsGun.AIM.equals(SEEN),"hidden target movement leaked into gun aim");
        expect(GroundRcwsGun.VELOCITY.equals(Vec3.ZERO),"hidden target velocity leaked into native solution");
        expect(SEEN.equals(state().contact.point(190,KEY)),"hidden target position overwrote observation");
        expect(world.chunks.reads>0,"suppression bypassed loaded-chunk checks");
        expect(GroundRcwsGun.HULL_CHECKS>0&&GroundIfvTargets.LANE_CHECKS>0,"suppression bypassed curved friendly-fire checks");
        ticks(191,240);before=GroundRcwsGun.SHOTS;ticks(241,280);
        expect(GroundRcwsGun.SHOTS==before&&state().target==null,"expired hidden target retained firing or occupancy");
        expect(state().contact.point(280,KEY)==null,"polling prolonged visual memory");

        reset();GroundOpticalSight.VISIBLE=false;ticks(100,180);
        expect(GroundRcwsGun.SHOTS==0&&state().target==null,"never-seen quiet player acquired through wall");
        // An explicit real-sound boundary supplies an event-time point, distinct from current hidden target position.
        GroundIfvHearing.NOISE=new GroundIfvNoise(0,new Vec3(19,2.5,1),24,180);
        GroundIfvTargets.TARGET=at(HIDDEN);ticks(181,215);
        expect(GroundRcwsGun.SHOTS>0,"valid nearby hearing contact cannot start wall suppression");
        expect(GroundRcwsGun.AIM.equals(new Vec3(19,2.5,1)),"hearing acquisition aimed at current hidden player instead of sound snapshot");
        expect(GroundRcwsGun.VELOCITY.equals(Vec3.ZERO),"sound-target lead used hidden velocity");
        ticks(216,225);before=GroundRcwsGun.SHOTS;ticks(226,260);
        expect(GroundRcwsGun.SHOTS==before,"same cached sound repeatedly extended firing");

        visibleScene();hide();before=GroundRcwsGun.SHOTS;GroundIfvTargets.VALID=false;ticks(161,185);
        expect(GroundRcwsGun.SHOTS==before&&state().target==null,"invalid mode/life/ownership boundary retained hidden fire");
        expect(state().contact.point(185,KEY)==null,"invalid target retained memory");
        visibleScene();hide();before=GroundRcwsGun.SHOTS;GroundIfvTargets.REVOKE_AFTER=1;ticks(161,171);
        expect(GroundRcwsGun.SHOTS==before,"target revoked only at per-shot refresh still fired");

        visibleScene();hide();before=GroundRcwsGun.SHOTS;GroundIfvTargets.FRIENDLY=true;ticks(161,200);
        expect(GroundRcwsGun.SHOTS==before&&GroundIfvTargets.LANE_CHECKS>0,"protected body on curve failed to veto suppression");
        visibleScene();hide();before=GroundRcwsGun.SHOTS;GroundRcwsGun.FRIENDLY_HULL=true;ticks(161,200);
        expect(GroundRcwsGun.SHOTS==before&&GroundRcwsGun.HULL_CHECKS>0,"friendly VS hull on curve failed to veto suppression");
        visibleScene();hide();before=GroundRcwsGun.SHOTS;GroundRcwsGun.READY=false;ticks(161,200);
        expect(GroundRcwsGun.SHOTS==before,"weapon-not-ready suppression fired");

        visibleScene();hide();before=GroundRcwsGun.SHOTS;
        GroundRcwsGun.MUZZLE=new Vec3(15,2,15);GroundRcwsGun.RAY=new Vec3(17,2,17);
        GroundRcwsGun.PATH=new Vec3[]{GroundRcwsGun.MUZZLE,SEEN};world.chunks.missing.add("0,1");ticks(161,200);
        expect(GroundRcwsGun.SHOTS==before,"unloaded corner touched only by native barrel preflight allowed fire");
        visibleScene();hide();before=GroundRcwsGun.SHOTS;
        GroundRcwsGun.RAY=SEEN;GroundRcwsGun.PATH=new Vec3[]{GroundRcwsGun.MUZZLE,new Vec3(17,2,17),SEEN};
        world.chunks.missing.add("0,1");ticks(161,200);
        expect(GroundRcwsGun.SHOTS==before,"unloaded corner touched by curved projectile path allowed fire");
        visibleScene();hide();before=GroundRcwsGun.SHOTS;GroundRcwsGun.PATH=new Vec3[]{GroundRcwsGun.MUZZLE};ticks(161,180);
        expect(GroundRcwsGun.SHOTS==before,"invalid native path length allowed fire");

        visibleScene();GroundIfvCombatState saved=state();saved.enabled=false;before=GroundRcwsGun.SHOTS;tick(161);
        expect(GroundRcwsGun.SHOTS==before&&saved.contact.point(161,KEY)==null,"debug stop retained contact or fire");
        visibleScene();saved=state();GroundRcwsGun.MANUAL=true;before=GroundRcwsGun.SHOTS;tick(161);
        expect(GroundRcwsGun.SHOTS==before&&saved.contact.point(161,KEY)==null,"manual gunner did not clear autonomous contact");
        visibleScene();saved=state();GroundIfvCombat.forget(SHIP);
        expect(state()==null&&saved.contact.point(161,KEY)==null,"pool return retained contact");
        visibleScene();saved=state();GroundIfvCombat.coreRemoved(world,BlockPos.ZERO);
        expect(state()==null&&saved.contact.point(161,KEY)==null,"core removal retained contact");
        visibleScene();saved=state();GroundIfvCombat.unloaded(new LevelEvent.Unload(world));
        expect(state()==null&&saved.contact.point(161,KEY)==null&&GroundIfvHearing.CLEARED==world,"world unload retained contact/hearing scope");
        visibleScene();saved=state();GroundIfvCombat.stopped(null);
        expect(state()==null&&saved.contact.point(161,KEY)==null&&GroundIfvHearing.CLEARED_ALL>0,"server stop retained contact/hearing");
        visibleScene();saved=state();hide();GroundIfvHearing.NOISE=new GroundIfvNoise(0,SEEN,24,160);tick(159);
        expect(state()!=saved&&saved.contact.point(161,KEY)==null&&state().target==null,"clock rollback reused old future contact");
        expect(GroundIfvHearing.CLEARED==world&&GroundIfvHearing.NOISE==null,"small clock rollback retained pre-rollback hearing evidence");
        GroundIfvHearing.reset();GroundIfvHearing.NOISE=new GroundIfvNoise(0,SEEN,24,159);world.time=158;
        GroundIfvCombat.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,()->true,null));
        expect(state()==null&&GroundIfvHearing.CLEARED==world&&GroundIfvHearing.NOISE==null,"END heartbeat first observed rollback but retained hearing evidence");
        visibleScene();saved=state();world.time=164;GroundIfvCombat.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,()->true,null));
        expect(state()==null&&saved.contact.point(164,KEY)==null,"missed core heartbeat retained target contact");
        System.out.println("{\"suite\":\"production-combat-suppression\",\"checks\":"+checks+",\"status\":\"PASS\"}");
    }
}
