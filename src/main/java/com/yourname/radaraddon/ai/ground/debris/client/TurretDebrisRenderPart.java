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
    }

    private int stage,index,direct,blank;
    private static final boolean PROBE=Boolean.getBoolean("radaraddon.probeDebrisSkins");
    private final Set<BlockState> sampled=new HashSet<>();
    private FrozenBlockMesh pending;

    boolean ready(){return stage==4;}

    void advance(boolean fast,long deadline) {
        var cells=part.cells();
        if (stage<3) {
            for (int n=0;n<32 && index<cells.size() && System.nanoTime()<deadline;n++) {
                var cell=cells.get(index++);
                if (stage==0) world.stage(cell);
                else if (stage==1) restore(cell);
                else resolve(cell);
            }
            if (index==cells.size()) {
                index=0;
                if (++stage==3 && direct+blank>0) LogUtils.getLogger().debug("[debris-skin] id={} direct={} fallback={}",renderId,direct,blank);
            }
            return;
        }
        if (stage!=3) return;
        if (!fast || cells.size()<8 || cells.size()>4096) { stage=4; return; }
        try {
            if (pending==null) pending=new FrozenBlockMesh();
            if (!pending.captureSlice(this,deadline)) return;
            if (pending.complete()) mesh=pending;
        } catch(RuntimeException | LinkageError error) {
            LogUtils.getLogger().warn("[FrozenMesh] capture unavailable, retaining per-cell drawing",error);
        }
        pending=null;
        stage=4;
    }

    private void restore(TurretDebrisCell cell){
            // The replay path consumes paint slots directly, without a ticking BE or client-world material lookup.
            if(ReplayMaterialCapture.isCopycat(cell.state())&&!cell.visual().isEmpty()
                    && (cell.visual().contains("Material")||cell.visual().contains("material_data"))
                    && CopycatPreviewModelData.isAvailable())return;
            if(!(cell.state().getBlock() instanceof EntityBlock factory))return;
            try {
                BlockEntity be=factory.newBlockEntity(cell.pos(),cell.state());
                if(be==null)return;
                if(be instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart)smart.markVirtual();
                be.setLevel(world);
                if(!cell.visual().isEmpty())be.load(cell.visual().copy());
                entities.put(cell.pos(),be);
                world.stage(be);
            } catch(RuntimeException error) {
                com.mojang.logging.LogUtils.getLogger().warn("[debris] Cannot restore visual data for {}, using block model",cell.state(),error);
            }
    }

    private void resolve(TurretDebrisCell cell){
            BlockEntity be=entities.get(cell.pos());
            try {
                if(ReplayMaterialCapture.isCopycat(cell.state())){
                    var slots=DebrisSkins.read(cell.visual());
                    if(!slots.isEmpty()&&CopycatPreviewModelData.isAvailable()){
                        ModelData paint=CopycatPreviewModelData.forCopycat(cell.state(),slots);
                        models.put(cell.pos(),paint);
                        direct++;
                        if(PROBE&&sampled.size()<8&&sampled.add(cell.state()))probe(renderId,cell,paint,slots);
                        return;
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
