package com.yourname.radaraddon.quad;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/** One address space for a complete lane. A scan never crosses into another moving structure or the world. */
public record QuadMount(ServerLevel level, AbstractContraptionEntity entity, BlockPos pos) {
    public QuadMount { pos=pos.immutable(); }
    public QuadMount at(BlockPos position) { return new QuadMount(level,entity,position); }
    public BlockPos original() { return entity==null?pos:entity.getContraption().anchor.offset(pos); }
    public QuadFrameEntity frame() {
        if(!VsPhysics.isLiveLevel(level)) return null;
        if(entity==null) return ExistingBlockEntities.get(level,pos) instanceof QuadFrameEntity f && !f.isRemoved()?f:null;
        var c=entity.getContraption();
        if(entity.isRemoved() || entity.level()!=level || c==null || c.anchor==null) return null;
        var info=c.getBlocks().get(pos);
        if(info==null || !(info.state().getBlock() instanceof QuadFrameBlock)) return null;
        var f=com.yourname.radaraddon.contraption.ContraptionSnapshots.get(entity,pos,QuadFrameEntity.class);
        if(f==null) return null;
        f.setBlockState(info.state());return f;
    }
    public Vec3 worldPoint(Vec3 local) {
        if(entity!=null) return CannonScopeAttachments.ensureWorldCoords(level,original(),entity.toGlobalVector(local,1));
        Object ship=VsPhysics.shipAt(level,pos);
        return ship==null?local:VsPhysics.pointToWorld(ship,local,false);
    }
    public Vec3 localPoint(Vec3 world) {
        Vec3 o=worldPoint(Vec3.ZERO),x=worldPoint(new Vec3(1,0,0)),y=worldPoint(new Vec3(0,1,0)),z=worldPoint(new Vec3(0,0,1));
        if(o==null || x==null || y==null || z==null) return null;
        Vec3 d=world.subtract(o);
        return new Vec3(d.dot(x.subtract(o)),d.dot(y.subtract(o)),d.dot(z.subtract(o)));
    }
    public void part(int slot,QuadPart part) {
        var f=frame();if(f==null) return;
        if(entity==null) f.setPart(slot,part);
        else { f.storePart(slot,part);changed(f); }
    }
    public void target(int slot,Vec3 point) {
        var f=frame();if(f==null || f.part(slot)!=QuadPart.GPS) return;
        if(entity==null) f.setTarget(slot,point);
        else { f.storeTarget(slot,point);changed(f); }
    }
    /** Native block/actor snapshots feed both late tracking and disassembly. The extra packet updates existing client BEs. */
    private void changed(QuadFrameEntity frame) {
        var c=entity.getContraption();var nbt=frame.saveWithFullMetadata();
        var info=new StructureBlockInfo(pos,frame.getBlockState(),nbt);
        entity.setBlock(pos,info);
        var actor=c.getActorAt(pos);
        if(actor!=null) { actor.setLeft(info);if(actor.getRight()!=null) actor.getRight().blockEntityData=nbt.copy(); }
        QuadNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(()->entity),
            new QuadSyncPacket(entity.getId(),entity.getUUID(),pos,nbt));
    }
}
