package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import sun.misc.Unsafe;

/** Actual combat/spawner methods; core NBT/tick shape excludes only two unavailable Forge super hooks. */
public final class BuildFailureChecks {
    static int checks;
    static Unsafe unsafe;
    static void expect(boolean pass,String why) { checks++; if (!pass) throw new AssertionError(why); }

    public static final class TestLevel extends ServerLevel {
        TrackedCore core;
        boolean loaded;
        long time;
        TestLevel() { super(null,null,null,null,Level.OVERWORLD,null,null,false,0L,java.util.List.of(),false,null); }
        @Override public boolean isLoaded(BlockPos pos) { return loaded; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return core; }
        @Override public long getGameTime() { return time; }
    }

    public static final class TrackedCore extends GroundCoreBlockEntity {
        int dirty;
        TrackedCore() { super(BlockPos.ZERO, Blocks.AIR.defaultBlockState()); }
        @Override public void setChanged() { dirty++; }
        CompoundTag write() { CompoundTag n=new CompoundTag(); super.saveAdditional(n); return n; }
        void writeInto(CompoundTag tag) { super.saveAdditional(tag); }
    }

    static TestLevel world() throws Exception {
        TestLevel level=(TestLevel)unsafe.allocateInstance(TestLevel.class);
        level.loaded=true;level.time=100;
        level.core=new TrackedCore();level.core.setLevel(level);
        CompoundTag initial=new CompoundTag();initial.putString("DriveModel","ifv8");
        level.core.load(initial);
        return level;
    }

    @SuppressWarnings("unchecked")
    static <T> T field(Class<?> cls,String name) throws Exception {
        Field f=cls.getDeclaredField(name);f.setAccessible(true);return (T)f.get(null);
    }

    static boolean rejected(TestLevel level,long id) throws Exception {
        Map<ServerLevel,Set<Long>> values=field(GroundIfvCombat.class,"REJECTED_BUILDS");
        return values.containsKey(level)&&values.get(level).contains(id);
    }

    static boolean active(TestLevel level,long id) throws Exception {
        Map<ServerLevel,Map<Long,GroundIfvCombatState>> values=field(GroundIfvCombat.class,"WORLDS");
        return values.containsKey(level)&&values.get(level).containsKey(id);
    }

    static void coreTick(TestLevel level) throws Exception {
        Method tick=GroundCoreBlockEntity.class.getDeclaredMethod("serverTick");tick.setAccessible(true);tick.invoke(level.core);
    }

    static GroundTankBuild queue(TestLevel level,long id,String name,boolean done,boolean ok) throws Exception {
        GroundBlueprint bp=new GroundBlueprint();bp.name=name;
        GroundTankBuild build=new GroundTankBuild(level,bp,Vec3.ZERO,0);
        build.shipId=id;build.telYard=BlockPos.ZERO;build.done=done;build.ok=ok;
        List<GroundTankBuild> queue=field(GroundTankSpawner.class,"ACTIVE");queue.add(build);return build;
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        Field u=Unsafe.class.getDeclaredField("theUnsafe");u.setAccessible(true);unsafe=(Unsafe)u.get(null);
        GroundIfvCombat.stopped(null);GroundTankSpawner.clear();
        TestLevel first=world(),second=world();
        VsPhysics.TEST_SHIP=new Object();VsPhysics.TEST_SHIP_ID=73;
        expect(!first.core.write().contains("IfvCombatBlocked"),"old core missing key must default to enabled");
        GroundTankBuild failed=queue(first,73,"ifv8",true,false);
        GroundTankSpawner.tick();
        expect(!GroundTankSpawner.building(first,73),"finished failed build remains active");
        expect(GroundTankSpawner.drainFinished().contains(failed),"failed build was not retired normally");
        expect(rejected(first,73),"failure vanished when the spawn queue removed the build");
        expect(first.core.write().getBoolean("IfvCombatBlocked"),"failure did not persist core latch");
        expect(first.core.dirty>0,"core latch change was not marked dirty");
        expect(!rejected(second,73),"same ship id in another world was rejected");
        int driveTicks=GroundPilots.TEST_TICKS;
        coreTick(first);
        expect(GroundPilots.TEST_TICKS==driveTicks+1,"failed build removed existing driving");
        expect(!active(first,73),"failed build armed after queue completion");

        // A not-yet-persisted core must also be stopped by the world/ship rejection map.
        first.core.setIfvCombatBlocked(false);
        GroundIfvCombat.coreTick(first,BlockPos.ZERO,"ifv8");
        expect(first.core.write().getBoolean("IfvCombatBlocked"),"late core did not recover rejection latch");
        expect(!active(first,73),"memory rejection failed to withhold combat");
        TrackedCore loaded=new TrackedCore();loaded.load(first.core.write());
        expect(loaded.write().getBoolean("IfvCombatBlocked"),"failed core NBT load/save lost latch");
        expect("ifv8".equals(loaded.write().getString("DriveModel")),"NBT latch changed existing drive model");

        queue(first,73,"ifv8",true,true);GroundTankSpawner.tick();
        expect(!rejected(first,73),"new successful build did not remove previous rejection");
        expect(!first.core.write().contains("IfvCombatBlocked"),"success did not clear persisted block");
        CompoundTag stale=new CompoundTag();stale.putBoolean("IfvCombatBlocked",true);first.core.writeInto(stale);
        expect(!stale.contains("IfvCombatBlocked"),"saving unblocked core retained stale true key");
        coreTick(first);
        expect(active(first,73),"successful core was still forbidden from joining combat runtime");

        // A later failed result invalidates an already-created runtime too.
        GroundIfvCombat.buildFinished(first,73,BlockPos.ZERO,false);coreTick(first);
        expect(!active(first,73),"late failure left active combat runtime alive");
        GroundIfvCombat.buildFinished(second,73,BlockPos.ZERO,false);
        expect(rejected(first,73)&&rejected(second,73),"separate world failures were not recorded");
        GroundIfvCombat.forget(73);
        expect(!rejected(first,73)&&!rejected(second,73),"pool return retained ship-id rejection");
        expect(!active(first,73)&&!active(second,73),"pool return retained combat runtime");
        expect(second.core.write().getBoolean("IfvCombatBlocked"),"pool reset should not arm the same failed physical remnant");
        GroundIfvCombat.buildFinished(second,73,BlockPos.ZERO,true);
        expect(!second.core.write().contains("IfvCombatBlocked"),"new successful pool occupant could not clear core latch");

        GroundIfvCombat.buildFinished(first,73,BlockPos.ZERO,false);
        GroundIfvCombat.buildFinished(second,73,BlockPos.ZERO,false);
        GroundIfvCombat.unloaded(new LevelEvent.Unload(first));
        expect(!rejected(first,73)&&rejected(second,73),"unloading one world cleared the wrong rejection scope");
        GroundIfvCombat.stopped(null);
        expect(((Map<?,?>)field(GroundIfvCombat.class,"REJECTED_BUILDS")).isEmpty(),"server stop retained failed build index");
        expect(((Map<?,?>)field(GroundIfvCombat.class,"WORLDS")).isEmpty(),"server stop retained combat worlds");

        GroundIfvCombat.buildFinished(null,73,BlockPos.ZERO,false);
        GroundIfvCombat.buildFinished(first,0,BlockPos.ZERO,false);
        expect(((Map<?,?>)field(GroundIfvCombat.class,"REJECTED_BUILDS")).isEmpty(),"invalid build result entered index");
        first.core.setIfvCombatBlocked(false);
        queue(first,73,"truck",true,false);GroundTankSpawner.tick();
        expect(!rejected(first,73)&&!first.core.write().contains("IfvCombatBlocked"),"truck failure changed IFV combat state");
        GroundTankBuild pending=queue(first,73,"ifv8",false,false);GroundTankSpawner.tick();
        expect(GroundTankSpawner.building(first,73)&&!rejected(first,73),"unfinished build got a terminal failure callback");
        pending.done=true;GroundTankSpawner.tick();
        expect(rejected(first,73),"delayed failed completion was not blocked");
        GroundIfvCombat.stopped(null);GroundTankSpawner.clear();
        System.out.println("{\"suite\":\"production-build-failure-lifecycle\",\"checks\":"+checks+",\"status\":\"PASS\"}");
    }
}
