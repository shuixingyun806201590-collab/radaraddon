package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import java.nio.file.*;
import java.util.*;

/** Real renderer math: compare attachment coordinates with vertices submitted by actual SamMeshVertices. */
public final class GrenadeAttachmentChecks {
    private static int checks, frames;
    private static float maxError;
    private static final float[][] POINTS={{0,0,0},{.375f,.78f,-.22f},{1,-.4f,.2f},{-.3f,.6f,1.2f}};
    private static final float[][] NORMALS={{1,0,0},{0,1,0},{0,0,1},{.3f,.4f,.5f}};
    private static void require(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    private static void close(float a,float b,String why){float e=java.lang.Math.abs(a-b);maxError=java.lang.Math.max(maxError,e);require(Float.isFinite(a)&&Float.isFinite(b)&&e<.000008f,why+" "+a+" != "+b);}
    private static void names(JsonObject n,List<String> out){out.add(n.get("name").getAsString());for(JsonElement c:n.getAsJsonArray("children"))names(c.getAsJsonObject(),out);}
    private static void mark(JsonObject n,String wanted){
        JsonArray q=new JsonArray();
        if(n.get("name").getAsString().equals(wanted)){
            JsonArray quad=new JsonArray();
            for(int v=0;v<4;v++) {for(float a:POINTS[v])quad.add(a);quad.add(0);quad.add(0);for(float a:NORMALS[v])quad.add(a);}
            q.add(quad);
        }
        n.add("q",q);for(JsonElement c:n.getAsJsonArray("children"))mark(c.getAsJsonObject(),wanted);
    }
    private static PoseStack pose(int variation){
        PoseStack p=new PoseStack();
        if(variation>0){p.translate(3.4,-1.2,5.1);p.mulPose(Axis.YP.rotationDegrees(137));p.mulPose(Axis.XP.rotationDegrees(-13));p.scale(.8f,1.3f,.6f);}
        return p;
    }
    private static void scenario(SamNode node,int target,float[] values,int variation,String description){
        float[] before=values.clone();
        PoseStack draw=pose(variation);Matrix4f initial=new Matrix4f(draw.last().pose());
        Capture out=new Capture();node.drawSoldierArray(draw,out,0,0,0,values);
        require(draw.last().pose().equals(initial),"draw restores caller transform");
        PoseStack attached=pose(variation);attached.pushPose();
        boolean visible=node.attachSoldier(target,values,attached);
        require(visible,"visible attachment "+description);
        require(out.vertices.size()==4,"exact marker geometry "+description);
        for(int i=0;i<4;i++){
            Vector4f point=new Vector4f(POINTS[i][0],POINTS[i][1],POINTS[i][2],1).mul(attached.last().pose());
            Vector3f normal=new Vector3f(NORMALS[i]).mul(attached.last().normal());
            float[] expected=out.vertices.get(i);
            for(int a=0;a<3;a++){close(point.get(a),expected[a],"position "+description);close(normal.get(a),expected[a+3],"normal "+description);}
        }
        attached.popPose();require(attached.last().pose().equals(initial),"caller push/pop restores attachment transform");
        require(Arrays.equals(before,values),"attachment leaves shared frame immutable");frames++;
    }
    public static void main(String[] args)throws Exception {
        for(String file:args){
            JsonArray roots=JsonParser.parseString(Files.readString(Path.of(file))).getAsJsonObject().getAsJsonArray("nodes");
            for(JsonElement element:roots){
                JsonObject root=element.getAsJsonObject();List<String> names=new ArrayList<>();names(root,names);
                for(String name:names){
                    JsonObject marked=root.deepCopy();mark(marked,name);SamNode n=new SamNode(marked);int count=n.indexSoldier(0),target=n.findSoldier(name);
                    require(target>=0,"known bone exists");
                    for(float tick:new float[]{0,.25f,3,5.75f,6,6.25f,11,17,17.75f,18,18.25f,25,31.75f,32}){
                        float[] values=new float[count*9];n.sampleSoldier(tick/20,new float[3],values);
                        for(int variation=0;variation<2;variation++)scenario(n,target,values,variation,file+":"+name+":"+tick);
                    }
                    // Adversarial values exercise arbitrary blended rotations, pivots, translation and non-uniform scale.
                    float[] blend=new float[count*9];Random r=new Random(37492+target);
                    for(int i=0;i<count;i++){for(int j=0;j<3;j++)blend[i*9+j]=r.nextFloat()*.3f-.15f;for(int j=3;j<6;j++)blend[i*9+j]=r.nextFloat()*500-250;for(int j=6;j<9;j++)blend[i*9+j]=.3f+r.nextFloat()*1.4f;}
                    scenario(n,target,blend,1,"adversarial:"+name);
                    float[] hidden=blend.clone();hidden[6]=0;
                    require(!n.attachSoldier(target,hidden,new PoseStack()),"hidden ancestor suppresses attachment");
                    require(!n.attachSoldier(-1,blend,new PoseStack())&&!n.attachSoldier(count,blend,new PoseStack()),"invalid attachment indices rejected");
                    require(!n.attachSoldier(target,new float[0],new PoseStack()),"truncated frame rejected");
                }
            }
        }
        System.out.println("GrenadeAttachmentChecks PASS frames="+frames+" assertions="+checks+" maxAbsoluteError="+maxError);
    }
    private static final class Capture implements VertexConsumer {
        final List<float[]> vertices=new ArrayList<>();
        @Override public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz){vertices.add(new float[]{x,y,z,nx,ny,nz});}
        @Override public VertexConsumer vertex(double x,double y,double z){throw new AssertionError("unexpected split vertex");}
        @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer uv(float u,float v){return this;}
        @Override public VertexConsumer overlayCoords(int u,int v){return this;}
        @Override public VertexConsumer uv2(int u,int v){return this;}
        @Override public VertexConsumer normal(float x,float y,float z){return this;}
        @Override public void endVertex(){}
        @Override public void defaultColor(int r,int g,int b,int a){}
        @Override public void unsetDefaultColor(){}
    }
}
