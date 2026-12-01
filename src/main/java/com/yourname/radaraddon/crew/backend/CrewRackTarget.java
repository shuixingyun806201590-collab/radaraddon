package com.yourname.radaraddon.crew.backend;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.CrewRackGps;
import com.yourname.radaraddon.contraption.ContraptionSnapshots;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import java.util.function.BooleanSupplier;

/** Coordinate programming of one real rack, either a world cell or an exact carried cell. */
public final class CrewRackTarget {
    public static final String DIMENSION="CrewRackGpsDimension";
    private final ServerLevel level;
    private final Object ship;
    private final AbstractContraptionEntity entity;
    private final BlockPos original,local;
    public CrewRackTarget(ServerLevel level,Object ship,AbstractContraptionEntity entity,BlockPos original) {
        this.level=level;this.ship=ship;this.entity=entity;this.original=original;
        this.local=entity==null || entity.getContraption()==null || original==null?original:original.subtract(entity.getContraption().anchor);
    }
    public BlockState state() {
        if(!VsPhysics.isLiveLevel(level) || ship==null || original==null) return null;
        if(entity==null) {
            var at=VsPhysics.shipAt(level,original);if(at==null || VsPhysics.shipId(at)!=VsPhysics.shipId(ship)) return null;
            return ExistingBlockEntities.blockState(level,original);
        }
        if(entity.level()!=level || entity.isRemoved() || entity.getContraption()==null) return null;
        if(!entity.getContraption().anchor.offset(local).equals(original))return null;
        var info=entity.getContraption().getBlocks().get(local);return info==null?null:info.state();
    }
    public BlockEntity block() {
        var be=entity==null?ExistingBlockEntities.get(level,original):ContraptionSnapshots.get(entity,local,BlockEntity.class);
        return be!=null && !be.isRemoved()?be:null;
    }
    public BlockPos position() { return original; }
    public BlockPos local() { return local; }
    public AbstractContraptionEntity entity() { return entity; }
    public CrewOpticalFrame opticalFrame() { return CrewOpticalGeometry.frame(level,original,entity,local,state(),1,false); }
    public LaserPodRackScan.Slot opticalSlot() {
        var state=state();if(state==null || state.hasBlockEntity()&&block()==null) return null;
        return LaserPodRackScan.classify(state,original,block());
    }
    public boolean optical() {
        var slot=opticalSlot();return slot!=null && (LaserPodRackScan.isOpticalSeekerKind(slot.kind())
            || LaserPodRackScan.isLaserSeekerKind(slot.kind()) || LaserPodRackScan.isDualModeBombKind(slot.kind()) || slot.kind()==9);
    }
    public boolean ir() { var slot=opticalSlot();return slot!=null&&slot.loaded()&&slot.count()>0&&CrewIrService.supports(slot.kind()); }
    public CrewOpticalFrame irFrame() {
        return ir()?seekerFrame():null;
    }
    public boolean arm() { var slot=opticalSlot();return slot!=null&&slot.loaded()&&slot.count()>0&&CrewArmService.supports(slot.kind()); }
    public CrewOpticalFrame seekerFrame() {
        var state=state();if(state==null)return null;
        if(state.getBlock() instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack) {
            int rail=1;while(rail<=rack.capacity()&&rack.round(state,rail).kind==2)rail++;
            if(rail>rack.capacity())return null;
            var cell=entity==null?original:local;int shift=com.yourname.radaraddon.aam.RackVisualShift.readForge(block());
            var forward=Vec3.atLowerCornerOf(com.yourname.radaraddon.bread.procedures.RackVsLaunch.facing(state).getNormal());
            var point=rack.railCenter(state,cell,rail,shift).add(forward.scale(2.6));
            return CrewOpticalGeometry.frameAt(level,original,entity,local,state,point,1,false);
        }
        return opticalFrame();
    }
    /** Flush the same BE into the exact actor/block snapshot after changing a native seeker preset. */
    public void changed() {
        var be=block();if(be==null) return;
        if(entity==null) { be.setChanged();level.sendBlockUpdated(original,be.getBlockState(),be.getBlockState(),3); }
        else {
            var c=entity.getContraption();var nbt=be.saveWithFullMetadata();var info=new StructureBlockInfo(local,state(),nbt);entity.setBlock(local,info);
            var actor=c.getActorAt(local);if(actor!=null) { actor.setLeft(info);if(actor.getRight()!=null) actor.getRight().blockEntityData=nbt.copy(); }
        }
    }
    /** Physical capabilities, not the broad historical PG task whitelist (which also includes ARM/TV). */
    public static boolean gps(BlockState state,BlockEntity be) {
        if(state==null || state.isAir()) return false;
        if(state.getBlock() instanceof FleetLauncherBlock fleet) return switch(fleet.kind.round) {
            case HARPOON,ONIKS,TERMIT,KH35U,KH32,AIR_MEDIUM_ANTISHIP -> true;
            default -> false;
        };
        if(state.getBlock() instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock heavy) return heavy.type.guided || heavy.type.glide();
        var slot=LaserPodRackScan.classify(state,BlockPos.ZERO,be);if(slot==null) return false;
        return switch(FleetRackKinds.base(slot.kind())) {
            case 4,5,6,10,11,28,30 -> true;
            default -> false;
        };
    }
    public CrewWeaponTarget target() {
        var state=state();if(state==null) return CrewWeaponTarget.NONE;
        var be=block();if(state.hasBlockEntity() && be==null || !gps(state,be)) return CrewWeaponTarget.NONE;
        String dimension=level.dimension().location().toString();var fallback=be==null?CrewGun.rackCoordinate(level,ship,original):null;
        Vec3 point=be==null?(fallback!=null&&fallback.dimension().equals(dimension)?fallback.point():null):read(be.getPersistentData(),dimension);
        return new CrewWeaponTarget(true,point,be instanceof FleetLauncherBlockEntity fleet&&fleet.busy());
    }
    public CrewWeaponTools tools() {
        var t=target();return new CrewWeaponTools((t.supported()?CrewWeaponTools.GPS:0)|(optical()?CrewWeaponTools.OPTICAL:0)|(ir()?CrewWeaponTools.IR:0)|(arm()?CrewWeaponTools.ARM:0),
            (t.point()==null?0:CrewWeaponTools.GPS)|(ir()&&CrewIrService.enabled(level,original)?CrewWeaponTools.IR:0));
    }
    public void target(Vec3 point) {
        if(point!=null && !CrewWeaponTarget.valid(point) || !target().supported()) return;
        var be=block();if(be instanceof FleetLauncherBlockEntity fleet && fleet.busy()) return;
        if(be==null) { CrewGun.rackCoordinate(level,ship,original,point);return; }
        write(be.getPersistentData(),level.dimension().location().toString(),point);
        changed();
        // If this address previously had a palette-only rack, do not revive its older program after a swap.
        CrewGun.rackCoordinate(level,ship,original,null);
    }
    public boolean fire(ServerPlayer operator,BooleanSupplier nativeFire) {
        if(com.yourname.radaraddon.eo.OpticalWeaponService.launching(level,original)) return nativeFire.getAsBoolean();
        if(!validProgram()) return false;
        if(ir())return CrewIrService.fire(level,original,operator,nativeFire);
        if(arm())return CrewArmLaunch.fire(level,original,operator,nativeFire);
        var target=target();return CrewRackRadarLaunch.fire(level,ship,original,operator,radarRole(),
            ()->CrewRackGps.fire(level,original,operator,target.point(),nativeFire));
    }
    private int radarRole() {
        var state=state();if(state==null || state.getBlock() instanceof FleetLauncherBlock) return CrewRackRadarLaunch.NONE;
        var slot=LaserPodRackScan.classify(state,original,block());if(slot==null || slot.count()<=0) return CrewRackRadarLaunch.NONE;
        // AA_IR_RADAR still belongs to IrSeekerFlight (IR-R2); broad isRadar() is not sufficient.
        return switch(FleetRackKinds.base(slot.kind())) {
            case 12 -> CrewRackRadarLaunch.SAM;
            case 14,17,20 -> CrewRackRadarLaunch.AIR;
            default -> CrewRackRadarLaunch.NONE;
        };
    }
    public boolean radarReady() { return CrewRackRadarLaunch.ready(level,ship,radarRole()); }
    public boolean irReady() { return !ir()||CrewIrService.ready(level,original); }
    public boolean armReady() { return !arm()||CrewArmService.ready(level,original); }
    /** An explicit but stale/corrupt coordinate must not silently fall back to a native old target. */
    public boolean validProgram() {
        var state=state();if(state==null) return false;
        var be=block();if(state.hasBlockEntity() && be==null) return false;
        if(!gps(state,be)) return true;
        String dimension=level.dimension().location().toString();
        if(be==null) { var value=CrewGun.rackCoordinate(level,ship,original);return value==null || value.dimension().equals(dimension); }
        var data=be.getPersistentData();
        if(data.contains(DIMENSION) && !data.getString(DIMENSION).equals(dimension)) return false;
        return !(data.getBoolean("坐标模式") || data.getBoolean("radaraddon_gps_only")) || read(data,dimension)!=null;
    }
    public static Vec3 read(CompoundTag data,String dimension) {
        if(data.contains(DIMENSION) && !data.getString(DIMENSION).equals(dimension)) return null;
        if(!data.getBoolean("坐标模式") && !data.getBoolean("radaraddon_gps_only")) return null;
        String x="target_x",y="target_y",z="target_z";
        if(!data.contains(x,99) || !data.contains(y,99) || !data.contains(z,99)) { x="x_target";y="y_target";z="z_target"; }
        if(!data.contains(x,99) || !data.contains(y,99) || !data.contains(z,99)) return null;
        var point=new Vec3(data.getDouble(x),data.getDouble(y),data.getDouble(z));return CrewWeaponTarget.valid(point)?point:null;
    }
    public static void write(CompoundTag data,String dimension,Vec3 point) {
        for(var key:new String[]{DIMENSION,"target_x","target_y","target_z","x_target","y_target","z_target","target_ship","ai_target_ship","坐标模式","锁定模式","radaraddon_gps_only"}) data.remove(key);
        if(point==null) return;
        data.putString(DIMENSION,dimension);data.putBoolean("坐标模式",true);
        data.putDouble("target_x",point.x);data.putDouble("target_y",point.y);data.putDouble("target_z",point.z);
        data.putDouble("x_target",point.x);data.putDouble("y_target",point.y);data.putDouble("z_target",point.z);
        // Choosing coordinates clears the old dual-mode preset; the physical seeker defaults to GPS.
        data.remove(com.yourname.radaraddon.eo.OpticalWeaponService.NBT_PRESET);
    }
}
