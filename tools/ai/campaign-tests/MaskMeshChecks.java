package com.yourname.radaraddon.fleet.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.ctab.CreativeSubTab;
import com.yourname.radaraddon.ctab.CreativeSubTabRules;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.joml.Matrix4f;

/** Run from the source root with the mapped game classpath. Uses the production SAM renderer, no GL context. */
public final class MaskMeshChecks implements VertexConsumer {
    private static int vertices,draws;
    private static JsonArray nodes(String id)throws Exception {
        return JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/radaraddon/sam_models/"+id+".json"))).getAsJsonObject().getAsJsonArray("nodes");
    }
    public static void main(String[] args)throws Exception {
        var tab = CreativeSubTabRules.classify("gas_mask");
        if(tab!=CreativeSubTab.INFANTRY||!"gear".equals(CreativeSubTabRules.section(tab, "gas_mask")))throw new AssertionError(tab);
        MaskMeshChecks out=new MaskMeshChecks();
        var models=nodes("gas_mask");
        String[] names={"near", "middle", "far", "player"};
        SamNode[] baked=new SamNode[4];
        int[] faces=new int[4];
        for(int i=0;i<4;i++){
            var m=models.get(i).getAsJsonObject();
            if(!names[i].equals(m.get("name").getAsString()))throw new AssertionError("layer order");
            baked[i]=new SamNode(m);
            faces[i]=m.getAsJsonArray("q").size();
        }
        if(!(faces[0]>faces[1] && faces[1]>faces[2] && faces[2]>0 && faces[3]>0))throw new AssertionError("lod");
        PoseStack p=new PoseStack();
        Matrix4f initial=new Matrix4f(p.last().pose());
        for(String kind:List.of("lmg","rifle","sniper","rpg","verba"))for(String anim:List.of("_rigs_hold","_hold","_rigs_aim","_aim")){
            var root=new SamNode(nodes("soldier_"+kind+anim).get(0).getAsJsonObject());
            float[] frame = new float[root.indexSoldier(0)*9];
            int target = root.findSoldier("head");
            if(target<0)throw new AssertionError("head");
            for(float time:new float[]{0f,.25f,.5f,1.25f,2.2f,3f}){
                root.sampleSoldier(time,new float[3],frame);
                float[] before=frame.clone();
                for(int lod=0;lod<4;lod++){
                    p.pushPose();
                    p.mulPose(Axis.YP.rotationDegrees(time*86));
                    if(lod!=3){
                        if(!root.attachSoldier(target,frame,p))throw new AssertionError("hidden");
                        p.translate(0,1.5,0);
                    }
                    Matrix4f justBefore=new Matrix4f(p.last().pose());
                    int start=vertices;
                    baked[lod].draw(p,out,0,0,-1,null);
                    if(vertices-start!=faces[lod]*4 || !Arrays.equals(before,frame) || !p.last().pose().equals(justBefore))throw new AssertionError("mutation");
                    p.popPose();
                    if(!p.last().pose().equals(initial))throw new AssertionError("stack");
                    draws++;
                }
            }
        }
        System.out.println("MaskMeshChecks PASS infantry/gear and "+draws+" pose/LOD combinations, "+vertices+" vertices");
    }
    @Override public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz){
        if(!Float.isFinite(x+y+z+nx+ny+nz+u+v)||u<0||u>1||v<0||v>1||Math.abs(nx*nx+ny*ny+nz*nz-1)>0.001)throw new AssertionError("invalid mesh");
        vertices++;
    }
    @Override public VertexConsumer vertex(double x,double y,double z){throw new AssertionError();}
    @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
    @Override public VertexConsumer uv(float u,float v){return this;}
    @Override public VertexConsumer overlayCoords(int u,int v){return this;}
    @Override public VertexConsumer uv2(int u,int v){return this;}
    @Override public VertexConsumer normal(float x,float y,float z){return this;}
    @Override public void endVertex(){}
    @Override public void defaultColor(int r,int g,int b,int a){}
    @Override public void unsetDefaultColor(){}
}
