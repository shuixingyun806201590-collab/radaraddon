package com.yourname.radaraddon.contraption;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Server Create loads block NBT without populating every presentBlockEntities entry. No default inventory is invented. */
public final class ContraptionSnapshots {
    private ContraptionSnapshots() {}
    public static <T extends BlockEntity> T get(AbstractContraptionEntity entity,BlockPos local,Class<T> type) {
        if(entity==null || entity.isRemoved() || !VsPhysics.isLiveLevel(entity.level()) || entity.getContraption()==null) return null;
        var c=entity.getContraption();var info=c.getBlocks().get(local);
        if(info==null) return null;
        var current=c.presentBlockEntities.get(local);
        if(type.isInstance(current)) return type.cast(current);
        if(info.nbt()==null) return null;
        var loaded=BlockEntity.loadStatic(local,info.state(),info.nbt().copy());
        if(!type.isInstance(loaded)) return null;
        loaded.setLevel(entity.level());c.presentBlockEntities.put(local,loaded);
        return type.cast(loaded);
    }
}
