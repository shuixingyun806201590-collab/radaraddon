package com.yourname.radaraddon.ai.ground.debris.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import com.jozufozu.flywheel.core.model.ModelUtil;
import com.yourname.radaraddon.ai.ground.debris.TurretDebrisPart;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.client.model.data.ModelData;

/** Copycat material model data and frozen fittings, constructed only inside the client renderer and never ticked. */
final class TurretDebrisRenderPart {
    final TurretDebrisPart part;
    final TurretDebrisRenderWorld world;
    final Map<BlockPos,BlockEntity> entities=new HashMap<>();
    final Map<BlockPos,ModelData> models=new HashMap<>();
    final Set<BlockPos> failed=new HashSet<>();

    TurretDebrisRenderPart(Level level,TurretDebrisPart part){
        this.part=part;
        world=new TurretDebrisRenderWorld(level);
        for(var cell:part.cells())world.setBlock(cell.pos(),cell.state(),0);
        for(var cell:part.cells()){
            if(!(cell.state().getBlock() instanceof EntityBlock factory))continue;
            try {
                BlockEntity be=factory.newBlockEntity(cell.pos(),cell.state());
                if(be==null)continue;
                if(be instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart)smart.markVirtual();
                be.setLevel(world);
                if(!cell.visual().isEmpty())be.load(cell.visual().copy());
                entities.put(cell.pos(),be);
            } catch(RuntimeException error) {
                com.mojang.logging.LogUtils.getLogger().warn("[debris] Cannot restore visual data for {}, using block model",cell.state(),error);
            }
        }
        world.setBlockEntities(entities.values());
        world.runLightEngine();
        for(var cell:part.cells()){
            BlockEntity be=entities.get(cell.pos());
            try {
                ModelData base=be==null?ModelData.EMPTY:be.getModelData();
                base=base.derive().with(ModelUtil.VIRTUAL_PROPERTY,true).build();
                var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(cell.state());
                models.put(cell.pos(),model.getModelData(world,cell.pos(),cell.state(),base));
            } catch(RuntimeException error) {
                models.put(cell.pos(),ModelData.EMPTY);
                com.mojang.logging.LogUtils.getLogger().warn("[debris] Cannot resolve model data for {}, using default",cell.state(),error);
            }
        }
        // No live-world addBlockEntity, no actors, no storage, no ticker and no simulated weapon devices.
    }
}
