package com.yourname.radaraddon.tank;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretSearchContraption;
import com.yourname.radaraddon.turret.TurretWrecks;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A loaded component snapshot. Turret live cells may be outside the hull bounding box. */
public final class TankTopology {
    final List<SmokeLauncherBlockEntity> smoke=new ArrayList<>();
    final List<BlockEntity> secondaries=new ArrayList<>();
    final List<TankPanoramicSightBlockEntity> sights=new ArrayList<>();
    final List<TurretRingBlockEntity> rings=new ArrayList<>();
    final List<BlockEntity> stations=new ArrayList<>();
    BlockEntity standalone;
    final List<BlockEntity> guns=new ArrayList<>();
    final List<WheelBlockEntityBase> wheels=new ArrayList<>();
    final ServerLevel level;
    final BlockPos anchor;
    final WheelVec heading;
    final long id;
    private final java.util.Map<BlockEntity,TankMountBank> banks=new java.util.HashMap<>();
    TankMountBank bank(BlockEntity be){return banks.get(be);}
    BlockEntity primary(BlockEntity be){return banks.containsKey(be)?banks.get(be).primary():be;}
    private void register(TankMountBank bank){
        if(bank==null || !bank.mounts().stream().allMatch(this::valid))return;
        for(var mount:bank.mounts())banks.put(mount,bank);
    }
    public static boolean groupedOptic(ServerLevel level,BlockEntity be){
        if(!com.yourname.radaraddon.cannon.CannonScopeAim.isMount(be))return false;
        var gun=com.yourname.radaraddon.cannon.CannonScopeAim.contraptionOf(be);
        return gun!=null && (gun.getContraption() instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption
            || TankMountBank.find(level,be)!=null);
    }
    TankPanoramicSightBlockEntity panorama;
    TurretRingBlockEntity ring;
    BlockEntity mount;
    ITankMainGun gun;
    boolean tracks,tires;
    int left,right,working;
    double width=2;

    TankTopology(ServerLevel level,TankSeatBlockEntity seat,Object ship,boolean assemble) {
        this(level,seat.getBlockPos(),ship,assemble,null);
    }
    TankTopology(ServerLevel level,BlockPos pos,Object ship,boolean assemble,BlockEntity handheld) {
        this.level=level;
        anchor=pos;
        id=VsPhysics.shipId(ship);
        Direction dir=handheld!=null?Direction.NORTH:level.getBlockState(pos).getValue(TankStationBlock.FACING);
        heading=new WheelVec(dir.getStepX(),0,dir.getStepZ());
        if(handheld!=null){register(TankMountBank.find(level,handheld));add(primary(handheld));}
        else if(ship!=null) {
            CrewShipScan.forEach(level,ship,this::add);
        } else {
            // A fixed emplacement only controls equipment on the exact same moving structure.
            var parent=TurretFrames.ringAt(level,anchor);
            if(parent!=null) {
                add(parent);
                for(BlockPos cell:parent.liveCells()) add(ExistingBlockEntities.get(level,cell));
            }
        }
        if(handheld!=null && !(handheld instanceof TurretRingBlockEntity))standalone=handheld;
        else chooseGun(assemble);
        for(var r:rings)for(var p:r.liveCells()){
            var be=ExistingBlockEntities.get(level,p);
            if(be!=null && !secondaries.contains(be) && !guns.contains(be) &&
                (be instanceof ITankMainGun || be instanceof BreadHmgGun || be instanceof RcwsStationBlockEntity))add(be);
        }
        stations.addAll(rings);
        stations.removeIf(be->primary(be)!=be);
        stations.removeIf(be->TurretFrames.ringAt(level,be.getBlockPos())!=null && !(be instanceof TurretRingBlockEntity));
        stations.sort(Comparator.comparingInt(TankTopology::rank).thenComparing(BlockEntity::getBlockPos));
        panorama=sights.stream().min(Comparator.comparingDouble(this::distance)).orElse(null);
        secondaries.sort(Comparator.comparingInt((BlockEntity be)->
                TurretFrames.ringAt(level,be.getBlockPos())==ring?0:1).thenComparingDouble(this::distance));
        if(ship!=null && handheld==null) runningGear(ship);
    }
    static Vec3 center(ServerLevel level,BlockPos pos,Object ship) {
        Vec3 local=TurretFrames.point(level,pos,Vec3.atCenterOf(pos),1);
        if(ship!=null) return VsPhysics.pointToWorld(ship,local,false);
        return VsPhysics.isShipyardBlock(level,pos)?null:local;
    }
    boolean valid(BlockEntity be) {
        return be!=null && !be.isRemoved() && be.getLevel()==level
                && ExistingBlockEntities.get(level,be.getBlockPos())==be
                && VsPhysics.shipId(TankFeed.carrier(level,be.getBlockPos()))==id;
    }
    static int rank(BlockEntity be){
        if(be instanceof TurretRingBlockEntity)return 0;
        if(com.yourname.radaraddon.cannon.CannonScopeAim.isMount(be))return 1;
        if(be instanceof RcwsStationBlockEntity || be instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity)return 2;
        if(be instanceof com.yourname.radaraddon.rcws.DualTurretEntity)return 3;
        return 4;
    }
    void select(BlockEntity target){
        ring=target instanceof TurretRingBlockEntity r?r:null;
        standalone=ring==null?target:null;
        mount=null;gun=null;
        if(ring==null)return;
        if(!ring.active())ring.assemble();
        for(var be:guns)if(ring.isLive(be.getBlockPos()) && valid(be)){
            mount=be;gun=(ITankMainGun)be;break;
        }
    }
    private void add(BlockEntity be) {
        if(be==null || be.isRemoved()) return;
        if(be instanceof com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity c)register(TankMountBank.of(level,c));
        if(rank(be)>0 && rank(be)<4 && !stations.contains(be))stations.add(be);
        if(be instanceof TurretRingBlockEntity r) rings.add(r);
        else if(be instanceof ITankMainGun) guns.add(be);
        else if(be instanceof TankPanoramicSightBlockEntity sight) sights.add(sight);
        else if(be instanceof WheelBlockEntityBase wheel && !wheel.kind().retractable) wheels.add(wheel);
        else if(be instanceof com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity) tracks=true;
        else if(be instanceof BreadHmgGun || be instanceof RcwsStationBlockEntity) secondaries.add(be);
        else if(be instanceof SmokeLauncherBlockEntity launcher) smoke.add(launcher);
    }
    private double distance(BlockEntity be) { return be.getBlockPos().distSqr(anchor); }

    private void chooseGun(boolean assemble) {
        guns.sort(Comparator.comparingDouble(this::distance).thenComparing(BlockEntity::getBlockPos));
        rings.sort(Comparator.comparingInt((TurretRingBlockEntity r)->r.isLive(anchor)?0:1)
                .thenComparingDouble(this::distance).thenComparing(BlockEntity::getBlockPos));
        for(var candidate:rings) {
            if(!valid(candidate) || candidate.stowing() || TurretWrecks.marker(candidate.part())!=null) continue;
            List<BlockPos> cells=candidate.liveCells();
            boolean hasCbcOrModWeapon=false;
            if(!candidate.active()) {
                if(!assemble || candidate.crewAutomatic()) continue;
                // A stowed rotor and its companion cells are anchors, not a weapon payload.
                if (candidate.prefabReady(level)) {
                    ring=candidate;
                    candidate.assemble();
                    return;
                }
                var search=new TurretSearchContraption(candidate.getBlockPos(), candidate.footprint());
                try {
                    if(!search.search(level)) continue;
                    cells=search.worldPositions();
                    hasCbcOrModWeapon=!search.cannonCells().isEmpty()
                            || com.yourname.radaraddon.turret.TurretRingWeaponCheck.hasAnyWeapon(level, cells);
                } catch(AssemblyException | IllegalArgumentException rejected) {
                    continue;
                }
            }
            for(var be:guns) {
                if(!cells.contains(be.getBlockPos()) || !valid(be)) continue;
                ring=candidate;
                if(!candidate.active()) { candidate.assemble();return; }
                mount=be;
                gun=(ITankMainGun)be;
                return;
            }
            if(!candidate.active() && hasCbcOrModWeapon) {
                ring=candidate;
                candidate.assemble();
                return;
            }
            if(candidate.active() && ring==null) {
                ring=candidate;
            }
        }
    }
    boolean operational() {
        return valid(mount) && valid(ring) && ring.active() && !ring.stowing()
                && ring.isLive(mount.getBlockPos()) && ring.part()!=null && TurretWrecks.marker(ring.part())==null;
    }
    void runningGear(Object ship) {
        var ind=VsPhysics.wheelControllerIfPresent(ship);
        var state=ind==null?null:ind.lastState();
        Vec3 center=state==null?VsPhysics.centerOfMassInShip(ship):new Vec3(state.comShip().x,state.comShip().y,state.comShip().z);
        if(center==null) center=Vec3.atCenterOf(anchor);
        int nl=0,nr=0,wl=0,wr=0;
        double ls=0,rs=0;
        for(var wheel:wheels) {
            tracks|=wheel.kind().isTrack();
            tires|=!wheel.kind().isTrack();
            Vec3 rel=Vec3.atCenterOf(wheel.getBlockPos()).subtract(center);
            double lateral=-rel.x*heading.z+rel.z*heading.x;
            boolean ok=!wheel.isRemoved() && !wheel.damaged();
            if(lateral<0) {nl++;ls-=lateral;if(ok) wl++;}
            else {nr++;rs+=lateral;if(ok) wr++;}
        }
        if(nl>0 && nr>0) width=Math.max(1,ls/nl+rs/nr);
        left=nl==0?0:Math.round(wl*100f/nl);
        right=nr==0?0:Math.round(wr*100f/nr);
        working=wl+wr;
    }
}
