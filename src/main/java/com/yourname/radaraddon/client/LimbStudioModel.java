package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbKinematics;
import com.yourname.radaraddon.limb.core.GaitStage;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Quaternionf;
import java.util.*;

/** One read-only snapshot per screen. Never holds a Level, a BE or a moving entity. */
final class LimbStudioModel {
    private final Map<BlockPos,BlockState> hull=new LinkedHashMap<>();
    private final Map<BlockPos,ModelData> data=new HashMap<>();
    private final List<List<Map<BlockPos,BlockState>>> parts=new ArrayList<>();
    private final MultiBufferSource.BufferSource buffers=MultiBufferSource.immediate(new BufferBuilder(262144));
    private final int[][][] hinges;
    private final int[] facing;
    private final long[] layout;
    private final double[] center;
    private boolean partial,failed;
    private final Set<BlockState> bad=new HashSet<>();
    LimbStudioModel(long ship,long[] layout,int[][][] hinges,int[] facing,double[] center){
        this.hinges=hinges; this.facing=facing; this.layout=layout; this.center=center;
        var level=Minecraft.getInstance().level;
        if(level==null || !VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
        int budget=1024;
        for(int i=0;i<layout.length;i++){
            var list=new ArrayList<Map<BlockPos,BlockState>>();
            parts.add(list);
            BlockPos p=BlockPos.of(layout[i]);
            var chunk=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if(chunk==null || !(chunk.getBlockEntity(p,LevelChunk.EntityCreationType.CHECK) instanceof LimbBaseBlockEntity base))continue;
            for(var part:base.boundParts()){
                Map<BlockPos,BlockState> blocks=new HashMap<>();
                list.add(blocks);
                if(part==null || part.getContraption()==null)continue;
                var source=part.getContraption().getBlocks();
                if(source.size()>budget){partial=true;continue;}
                for(var e:source.entrySet())if(e.getValue().state().getRenderShape()==RenderShape.MODEL)
                    blocks.put(e.getKey(),e.getValue().state());
                budget-=blocks.size();
            }
        }
        Object vs=VS2ReflectionHelper.getShipById(level,ship);
        if(vs==null) return;
        var box=VS2ReflectionHelper.getShipyardAABB(vs);
        if(box==null)return;
        // Clip only the preview, never the ship. Subtract shipyard coordinates before narrowing to float.
        int x=(int)Math.floor(center[0]),y=(int)Math.floor(center[1]),z=(int)Math.floor(center[2]);
        int x0=Math.max(x-24,(int)Math.floor(box.minX)),x1=Math.min(x+24,(int)Math.ceil(box.maxX));
        int y0=Math.max(y-12,(int)Math.floor(box.minY)),y1=Math.min(y+12,(int)Math.ceil(box.maxY));
        int z0=Math.max(z-24,(int)Math.floor(box.minZ)),z1=Math.min(z+24,(int)Math.ceil(box.maxZ));
        partial|=x0>box.minX || x1<box.maxX || y0>box.minY || y1<box.maxY || z0>box.minZ || z1<box.maxZ;
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++){
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null){partial=true;continue;}
            var probe=new BlockPos(cx*16+8,y,cz*16+8);
            var owner=VS2ReflectionHelper.getShipManagingPos(level,probe);
            if(owner==null || VS2ReflectionHelper.getShipId(owner)!=ship){partial=true;continue;}
            var cursor=new BlockPos.MutableBlockPos();
            for(int a=Math.max(x0,cx*16);a<=Math.min(x1,cx*16+15);a++)
                for(int b=Math.max(z0,cz*16);b<=Math.min(z1,cz*16+15);b++)
                    for(int h=y0;h<=y1;h++){
                        var state=chunk.getBlockState(cursor.set(a,h,b));
                        if(state.isAir() || state.getRenderShape()!=RenderShape.MODEL)continue;
                        if(hull.size()>=1536){partial=true;return;}
                        var pos=cursor.immutable();
                        hull.put(pos,state);
                        if(state.hasBlockEntity()){
                            var be=chunk.getBlockEntity(pos,LevelChunk.EntityCreationType.CHECK);
                            if(be!=null)data.put(pos,be.getModelData());
                        }
                    }
        }
    }
    boolean segment(int i,int j){
        return !failed && i<parts.size() && j<parts.get(i).size() && !parts.get(i).get(j).isEmpty();
    }
    boolean empty(){return failed || hull.isEmpty();}
    String status(){
        if(failed || hull.isEmpty())return "机身未载入";
        return partial || !bad.isEmpty()?"局部模型":"机身 "+hull.size()+" 格";
    }
    private void blocks(PoseStack ps,Map<BlockPos,BlockState> map,double x,double y,double z){
        var renderer=Minecraft.getInstance().getBlockRenderer();
        for(var entry:map.entrySet()){
            var p=entry.getKey();
            var state=entry.getValue();
            if(bad.contains(state))continue;
            ps.pushPose();
            try{
                ps.translate(p.getX()-x,p.getY()-y,p.getZ()-z);
                renderer.renderSingleBlock(state,ps,buffers,0xf000f0,OverlayTexture.NO_OVERLAY,
                        map==hull?data.getOrDefault(p,ModelData.EMPTY):ModelData.EMPTY,null);
            }catch(RuntimeException e){
                if(bad.add(state))com.mojang.logging.LogUtils.getLogger().warn("Limb preview skipped {}",state,e);
            }finally{ps.popPose();}
        }
    }
    void draw(GuiGraphics g,GaitStage stage,int solo,int cx,int cy,double scale,double az,double pitch,double[] focus){
        if(failed)return;
        g.flush();
        ShaderPipelineCompat.pushPipeline();
        PoseStack ps=g.pose();
        ps.pushPose();
        try{
            RenderSystem.enableDepthTest();
            ps.translate(cx,cy,210);
            ps.scale((float)scale,(float)-scale,(float)Math.min(scale,4));
            ps.mulPose(Axis.XP.rotation((float)pitch));
            ps.mulPose(Axis.YP.rotation((float)-az));
            var s=stage.body;
            ps.translate(s.p[0]-focus[0],s.p[1]-focus[1],s.p[2]-focus[2]);
            ps.mulPose(quat(s.q,0));
            if(solo<0)blocks(ps,hull,center[0],center[1],center[2]);
            for(int i=0;i<parts.size();i++){
                if(solo>=0 && i!=solo)continue;
                var pose=stage.plan.poses[i];
                if(pose==null)continue;
                double[] angles=new double[pose.pitch.length*2];
                angles[1]=pose.yaw;
                for(int j=0;j<pose.pitch.length;j++)angles[j*2]=pose.pitch[j];
                var transforms=LimbKinematics.solve(facing[i],hinges[i],angles);
                var base=BlockPos.of(layout[i]);
                for(int j=0;j<transforms.length;j++)if(segment(i,j)){
                    var t=transforms[j];
                    ps.pushPose();
                    try{
                        ps.translate(base.getX()-center[0]+t[0]+.5,base.getY()-center[1]+t[1]+.5,base.getZ()-center[2]+t[2]+.5);
                        ps.mulPose(quat(t,3));
                        blocks(ps,parts.get(i).get(j),.5,.5,.5);
                    }finally{ps.popPose();}
                }
            }
            buffers.endBatch();
        }catch(RuntimeException e){
            failed=true;
            com.mojang.logging.LogUtils.getLogger().warn("Limb preview using skeleton",e);
        }finally{
            ps.popPose();
            ShaderPipelineCompat.popPipeline();
            RenderSystem.enableDepthTest();
        }
    }
    private static Quaternionf quat(double[] q,int j){
        return new Quaternionf((float)q[j+1],(float)q[j+2],(float)q[j+3],(float)q[j]);
    }
}
