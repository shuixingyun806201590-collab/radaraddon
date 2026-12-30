package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.CombinedRackBlock;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.fleet.FleetLauncherBlock;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/** A crew trigger calls the original world launcher. No synthetic ammo, projectile or fallback rack. */
public final class RackNativeFire {
    private static final ThreadLocal<RackNativeShot> ACTIVE=new ThreadLocal<>();
    private RackNativeFire() {}
    public static boolean supports(BlockState state) {
        if(state==null || state.isAir() || state.getBlock() instanceof FleetLauncherBlock || OrdinanceKind.of(state)!=null) return false;
        return FarRocketOps.isHead(state) || LaserPodRackScan.classify(state,BlockPos.ZERO)!=null;
    }
    public static int rounds(ServerLevel level,BlockPos pos) {
        var state=ExistingBlockEntities.blockState(level,pos);if(!supports(state)) return 0;
        var be=ExistingBlockEntities.get(level,pos);
        if(state.hasBlockEntity() && (be==null || be.isRemoved())) return 0;
        if(FarRocketOps.isHead(state)) return ExistingBlockEntities.get(level,pos) instanceof com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity head?head.total():0;
        if(state.getBlock() instanceof CombinedRackBlock rack) {
            int count=0;for(int rail=1;rail<=rack.capacity();rail++) if(rack.round(state,rail).kind!=2) count++;
            return count;
        }
        var slot=LaserPodRackScan.classify(level,state,pos,be);
        return slot==null?0:Math.max(0,slot.count());
    }
    /** Native redstone/manual paths yield to the selected vehicle weapon; the authorized invocation may enter. */
    public static boolean blocked(LevelAccessor level,BlockPos pos) {
        var active=ACTIVE.get();
        return level instanceof ServerLevel sl && pos!=null && CrewGun.crewOwnsMount(sl,pos)
            && (active==null || active.admitting || !active.matches(sl,pos));
    }
    /** Preserve the original admission result. Only the current physical source records a crew receipt/owner. */
    public static boolean add(ServerLevel level,BlockPos pos,Entity entity) {
        var active=ACTIVE.get();boolean ours=active!=null && active.matches(level,pos) && entity.level()==level;
        if(ours && active.admitting) return false;
        if(ours && entity instanceof Projectile projectile) projectile.setOwner(active.operator);
        boolean accepted;
        if(ours) active.admitting=true;
        long traceStart=com.yourname.radaraddon.debug.CombatPerfProbe.start();
        try { accepted=CrewRackGps.admit(level,pos,entity,()->com.yourname.radaraddon.crew.CrewRackRadarLaunch.admit(level,pos,entity,
            ()->com.yourname.radaraddon.crew.CrewIrService.admit(level,pos,entity,
            ()->com.yourname.radaraddon.crew.CrewArmLaunch.admit(level,pos,entity,()->level.addFreshEntity(entity))))); }
        finally { if(ours) active.admitting=false; }
        com.yourname.radaraddon.debug.CombatPerfProbe.admitted(true,traceStart,accepted);
        if(ours && accepted) active.admitted++;
        if(accepted) com.yourname.radaraddon.bread.BombReleaseAudio.play(level,entity);
        return accepted;
    }
    /** Receipt after a native cloud/line-charge index has accepted its effect. */
    public static void effect(ServerLevel level,BlockPos pos) {
        var active=ACTIVE.get();if(active!=null && active.matches(level,pos)) active.admitted++;
    }
    public static ServerPlayer operator(ServerLevel level,BlockPos pos) {
        var active=ACTIVE.get();return active!=null && active.matches(level,pos)?active.operator:null;
    }
    public static boolean ready(ServerLevel level,BlockPos pos) {
        var state=ExistingBlockEntities.blockState(level,pos);if(!supports(state) || rounds(level,pos)<=0) return false;
        if(FarRocketOps.isHead(state)) return ExistingBlockEntities.get(level,pos) instanceof com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity head
            && head.getCooldown()<=0 && FarRocketOps.hasWorldTail(level,pos,FarRocketOps.facing(state));
        return MunitionLoad.canFire(level,pos);
    }
    public static boolean fire(ServerLevel level,BlockPos pos,ServerPlayer operator) {
        if(!VsPhysics.isLiveLevel(level) || pos==null || operator==null || operator.serverLevel()!=level
            || !operator.isAlive() || operator.isSpectator() || ACTIVE.get()!=null
            || !CrewGun.crewHolds(level,pos) || CrewGun.mountOperator(level,pos)!=operator) return false;
        var state=ExistingBlockEntities.blockState(level,pos);
        int before=rounds(level,pos);
        if(!supports(state) || before<=0 || !ready(level,pos)) return false;
        var shot=new RackNativeShot(level,pos,operator);ACTIVE.set(shot);
        try {
            if(FarRocketOps.isHead(state)) FarRocketOps.fireCommanded(level,pos);
            else LaserPodRackScan.fire(level,pos);
            // A legacy void procedure returning through fire() is not evidence that a shot was emitted.
            boolean fired=shot.admitted>0 && rounds(level,pos)<before;
            if(fired) LaserPodRackScan.invalidateCacheNear(pos);
            return fired;
        } finally { ACTIVE.remove(); }
    }
}
