package com.yourname.radaraddon.ai.ground.debris.client;

import java.util.HashMap;
import com.yourname.radaraddon.ai.ground.debris.DebrisSkins;
import com.yourname.radaraddon.ai.ground.debris.TurretDebrisCell;
import com.yourname.radaraddon.client.CopycatPreviewModelData;
import com.yourname.radaraddon.observer.ReplayMaterialCapture;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import net.minecraft.core.Direction;
import com.mojang.logging.LogUtils;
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
    final int renderId;
    final long[] baseline=new long[15],cached=new long[15];
    int samples;
    boolean attempted;
    FrozenBlockMesh mesh;
    long bakeNs;
    final org.joml.Quaternionf orientation;
    final float sx,sy,sz;
    final TurretDebrisRenderWorld world;
    final Map<BlockPos,BlockEntity> entities=new HashMap<>();
    final Map<BlockPos,ModelData> models=new HashMap<>();
    final Set<BlockPos> failed=new HashSet<>();

    TurretDebrisRenderPart(Level level,TurretDebrisPart part,int entity){
        this.part=part;
        renderId=entity;
        var x=part.x().normalize();
        var y=part.y().normalize();
        var z=part.z().normalize();
        orientation=new org.joml.Quaternionf().setFromNormalized(new org.joml.Matrix3f()
                .m00((float)x.x).m01((float)x.y).m02((float)x.z)
                .m10((float)y.x).m11((float)y.y).m12((float)y.z)
                .m20((float)z.x).m21((float)z.y).m22((float)z.z));
        sx=(float)part.x().length();
        sy=(float)part.y().length();
        sz=(float)part.z().length();
        world=new TurretDebrisRenderWorld(level);
        for(var cell:part.cells())world.setBlock(cell.pos(),cell.state(),0);
        for(var cell:part.cells()){
            // The replay path consumes paint slots directly, without a ticking BE or client-world material lookup.
            if(ReplayMaterialCapture.isCopycat(cell.state())&&!cell.visual().isEmpty()
                    && (cell.visual().contains("Material")||cell.visual().contains("material_data"))
                    && CopycatPreviewModelData.isAvailable())continue;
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
        Set<BlockState> sampled=new HashSet<>();
        int direct=0,blank=0;
        for(var cell:part.cells()){
            BlockEntity be=entities.get(cell.pos());
            try {
                if(ReplayMaterialCapture.isCopycat(cell.state())){
                    var slots=DebrisSkins.read(cell.visual());
                    if(!slots.isEmpty()&&CopycatPreviewModelData.isAvailable()){
                        ModelData paint=CopycatPreviewModelData.forCopycat(cell.state(),slots);
                        models.put(cell.pos(),paint);
                        direct++;
                        if(sampled.size()<8&&sampled.add(cell.state()))probe(entity,cell,paint,slots);
                        continue;
                    }
                    blank++;
                }
                ModelData base=be==null?ModelData.EMPTY:be.getModelData();
                base=base.derive().with(ModelUtil.VIRTUAL_PROPERTY,true).build();
                var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(cell.state());
                models.put(cell.pos(),model.getModelData(world,cell.pos(),cell.state(),base));
            } catch(RuntimeException error) {
                models.put(cell.pos(),ModelData.EMPTY);
                com.mojang.logging.LogUtils.getLogger().warn("[debris] Cannot resolve model data for {}, using default",cell.state(),error);
            }
        }
        if(direct+blank>0)LogUtils.getLogger().info("[debris-skin] client id={} cells={} direct={} fallback={} adapter={}",
                entity,part.cells().size(),direct,blank,CopycatPreviewModelData.isAvailable());
    }

    // Once on cache creation, at most eight distinct states per part. Never inspect a live world.
    private static void probe(int id,TurretDebrisCell cell,ModelData data,Map<String,BlockState> slots){
        try{
            var state=cell.state();
            var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            var rng=RandomSource.create(42);
            Set<String> textures=new java.util.TreeSet<>();
            int count=0;
            for(var layer:model.getRenderTypes(state,rng,data)){
                for(int side=-1;side<6;side++){
                    rng.setSeed(42);
                    var quads=model.getQuads(state,side<0?null:Direction.from3DDataValue(side),rng,data,layer);
                    count+=quads.size();
                    for(var quad:quads)textures.add(quad.getSprite().contents().name().toString());
                }
            }
            LogUtils.getLogger().info("[debris-skin] client id={} pos={} state={} slots={} quads={} textures={}",
                    id,cell.pos(),state,slots,count,textures);
        }catch(RuntimeException ex){LogUtils.getLogger().warn("[debris-skin] sample failed for {}",cell.state(),ex);}
    }
}
