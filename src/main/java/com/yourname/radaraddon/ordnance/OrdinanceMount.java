package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/** A physical full-size missile, addressed by its engine in exactly one world/contraption. */
public record OrdinanceMount(ServerLevel level, AbstractContraptionEntity entity, BlockPos engine) {
    public static final String NBT_CREW_PROFILE="CrewFlightProfile";
    public OrdinanceMount { engine=engine.immutable(); }
    public boolean live() {
        return VsPhysics.isLiveLevel(level) && (entity==null || !entity.isRemoved() && entity.level()==level
            && entity.getContraption()!=null && entity.getContraption().anchor!=null);
    }
    public BlockPos original() { return entity==null?engine:entity.getContraption().anchor.offset(engine); }
    public BlockState state(BlockPos pos) {
        if(!live()) return Blocks.AIR.defaultBlockState();
        if(entity==null) return level.hasChunkAt(pos)?level.getBlockState(pos):Blocks.AIR.defaultBlockState();
        var info=entity.getContraption().getBlocks().get(pos);
        return info==null?Blocks.AIR.defaultBlockState():info.state();
    }
    public BlockEntity block(BlockPos pos) {
        if(!live()) return null;
        if(entity==null) return ExistingBlockEntities.get(level,pos);
        var kind=OrdinanceKind.of(state(pos));
        if(kind==OrdinanceKind.MOTOR) return com.yourname.radaraddon.contraption.ContraptionSnapshots.get(entity,pos,OrdinanceEngineBlockEntity.class);
        if(kind==OrdinanceKind.CHARGE) return com.yourname.radaraddon.contraption.ContraptionSnapshots.get(entity,pos,OrdinanceTankBlockEntity.class);
        if(kind!=null && kind.isSeeker()) return com.yourname.radaraddon.contraption.ContraptionSnapshots.get(entity,pos,OrdinanceCoreBlockEntity.class);
        return null;
    }
    public boolean present() { return live() && OrdinanceKind.of(state(engine))==OrdinanceKind.MOTOR; }
    public OrdinanceLayout layout() {
        if(!present()) return null;
        var layout=entity==null?OrdinanceScan.scanLoadedFrom(level,engine):OrdinanceScan.scanContraptionExact(entity.getContraption(),engine);
        return layout!=null && !layout.fromTail.isEmpty() && engine.equals(layout.fromTail.get(0))?layout:null;
    }
    public OrdinanceBuild build(OrdinanceLayout layout) {
        if(entity!=null && layout!=null) for(var pos:layout.fromTail) block(pos);
        return entity==null?OrdinanceBuild.from(level,layout):OrdinanceBuild.fromContraption(entity.getContraption(),layout);
    }
    public boolean completeData(OrdinanceLayout layout) {
        if(layout==null) return false;
        for(var pos:layout.fromTail) {
            var kind=OrdinanceKind.of(state(pos));
            if(kind==OrdinanceKind.MOTOR && !(block(pos) instanceof OrdinanceEngineBlockEntity)
                || kind==OrdinanceKind.CHARGE && !(block(pos) instanceof OrdinanceTankBlockEntity)
                || kind!=null && kind.isSeeker() && !(block(pos) instanceof OrdinanceCoreBlockEntity)) return false;
        }
        return true;
    }
    public Vec3 worldPoint(Vec3 pos) {
        if(!live()) return null;
        if(entity!=null) return CannonScopeAttachments.ensureWorldCoords(level,original(),entity.toGlobalVector(pos,1));
        var ship=VsPhysics.shipAt(level,engine);
        return ship==null?pos:VsPhysics.pointToWorld(ship,pos,false);
    }
    public Vec3 axis(OrdinanceLayout layout) {
        if(layout==null || layout.fromTail.size()<2) return null;
        var tail=worldPoint(Vec3.atCenterOf(engine));
        var nose=worldPoint(Vec3.atCenterOf(layout.fromTail.get(layout.fromTail.size()-1)));
        return tail==null || nose==null || tail.distanceToSqr(nose)<1.0e-8?null:nose.subtract(tail).normalize();
    }
    public CompoundTag guidance(OrdinanceLayout layout) {
        var be=layout==null?null:block(layout.corePos());
        return be==null?new CompoundTag():be.getPersistentData().copy();
    }
    public Vec3 target() {
        var data=guidance(layout());
        boolean current=data.contains("target_x") && data.contains("target_y") && data.contains("target_z");
        if(!current && !(data.contains("x_target") && data.contains("y_target") && data.contains("z_target"))) return null;
        var point=current?new Vec3(data.getDouble("target_x"),data.getDouble("target_y"),data.getDouble("target_z"))
            :new Vec3(data.getDouble("x_target"),data.getDouble("y_target"),data.getDouble("z_target"));
        if(point.x*point.x+point.z*point.z<1 && !data.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT)) return null;
        return finite(point)?point:null;
    }
    public boolean programmable() { var layout=layout();return layout!=null && block(layout.corePos()) instanceof OrdinanceCoreBlockEntity; }
    public int profiles() { var layout=layout();return layout!=null && block(layout.corePos()) instanceof OrdinanceCoreBlockEntity?OrdinanceFirePlan.profiles(layout.guideKind()):0; }
    public byte profile() {
        int value=guidance(layout()).getInt(NBT_CREW_PROFILE);
        return (byte)(OrdinanceFirePlan.validProfile(value) && (profiles()&(1<<value))!=0?value:OrdinanceFirePlan.PROF_AUTO);
    }
    public void profile(int value) {
        if(!OrdinanceFirePlan.validProfile(value) || (profiles()&(1<<value))==0) return;
        var layout=layout();if(layout==null || !(block(layout.corePos()) instanceof OrdinanceCoreBlockEntity be)) return;
        if(value==OrdinanceFirePlan.PROF_AUTO) be.getPersistentData().remove(NBT_CREW_PROFILE);
        else be.getPersistentData().putInt(NBT_CREW_PROFILE,value);
        saveCore(layout,be);
    }
    public void target(Vec3 point) {
        if(point!=null && !finite(point)) return;
        var layout=layout();if(layout==null || !(block(layout.corePos()) instanceof OrdinanceCoreBlockEntity be)) return;
        var data=be.getPersistentData();
        for(var key:new String[]{"target_ship","target_x","target_y","target_z","x_target","y_target","z_target","坐标模式","锁定模式",OrdinanceBallisticFlight.NBT_FIXED_POINT}) data.remove(key);
        if(point!=null) {
            data.putDouble("target_x",point.x);data.putDouble("target_y",point.y);data.putDouble("target_z",point.z);
            data.putBoolean("坐标模式",true);data.putBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT,true);
        }
        saveCore(layout,be);
    }
    private void saveCore(OrdinanceLayout layout,OrdinanceCoreBlockEntity be) {
        if(entity==null) {
            be.setChanged();level.sendBlockUpdated(layout.corePos(),be.getBlockState(),be.getBlockState(),3);
        } else {
            // Never call a world mutation with a contraption-local BE position.
            var c=entity.getContraption();var pos=layout.corePos();var nbt=be.saveWithFullMetadata();
            var info=new StructureBlockInfo(pos,state(pos),nbt);entity.setBlock(pos,info);
            var actor=c.getActorAt(pos);
            if(actor!=null) { actor.setLeft(info);if(actor.getRight()!=null) actor.getRight().blockEntityData=nbt.copy(); }
        }
    }
    public static boolean finite(Vec3 point) {
        return point!=null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z)
            && Math.abs(point.x)<=30_000_000 && Math.abs(point.y)<=30_000_000 && Math.abs(point.z)<=30_000_000;
    }
    /** Only after native projectile admission. Local ZERO is a normal part when the engine is the anchor. */
    void consume(OrdinanceLayout layout) {
        for(var pos:layout.fromTail) {
            if(entity==null) level.setBlock(pos,Blocks.AIR.defaultBlockState(),2|16|32);
            else {
                var c=entity.getContraption();entity.setBlock(pos,new StructureBlockInfo(pos,Blocks.AIR.defaultBlockState(),null));
                c.getBlocks().remove(pos);c.presentBlockEntities.remove(pos);
                c.getActors().removeIf(actor->actor.getLeft().pos().equals(pos));
            }
        }
    }
}
