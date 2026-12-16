package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.campaign.soldier.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/** Exercise the real SamNode / PoseStack path, including source UVs, against all five original rigs. */
public final class UniformMeshChecks implements VertexConsumer {
    private static final Path ASSETS=Path.of("src/main/resources/assets/radaraddon");
    private final List<float[]> points=new ArrayList<>();
    private static void require(boolean condition,String detail) {
        if(!condition)throw new AssertionError(detail);
    }
    private static JsonObject load(String id)throws Exception {
        var json=JsonParser.parseString(Files.readString(ASSETS.resolve("sam_models/"+id+".json")));
        var roots=json.getAsJsonObject().getAsJsonArray("nodes");
        require(roots.size()==1,id+" roots");
        return roots.get(0).getAsJsonObject();
    }
    private static void keepOriginal(JsonObject n) {
        switch(n.get("name").getAsString()) {
            case "head","nose","weapon","magazine" -> {}
            default -> n.add("q",new JsonArray());
        }
        for(var child:n.getAsJsonArray("children"))keepOriginal(child.getAsJsonObject());
    }
    private static void checkAtlas(JsonObject n) {
        switch(n.get("name").getAsString()){
            case "head","nose","weapon","magazine" -> require(n.getAsJsonArray("q").size()==0,"duplicate original part");
        }
        for(var q:n.getAsJsonArray("q")){
            var a=q.getAsJsonArray();require(a.size()==32,"quad");
            for(int i=0;i<32;i+=8)for(int j=3;j<5;j++){
                float uv=a.get(i+j).getAsFloat();require(uv>=0 && uv<=1,"texture coordinate");
            }
        }
        for(var child:n.getAsJsonArray("children"))checkAtlas(child.getAsJsonObject());
    }
    public static void main(String[] args)throws Exception {
        int cases=0;
        for(int variant=0;variant<SoldierOutfit.COUNT;variant++){
            String id="dress_"+SoldierOutfit.name(variant);
            for(String suffix:new String[]{"_blue","_red"}) {
                var img=ImageIO.read(ASSETS.resolve("textures/sam/"+id+suffix+".png").toFile());
                require(img.getWidth()==128 && img.getHeight()==128,id+" texture");
            }
            for(int lod=0;lod<3;lod++){
                JsonObject data=load(lod==0?id:lod==1?id+"_lite":"dress_far");
                checkAtlas(data);SamNode mesh=new SamNode(data);mesh.soldierLod(SoldierLod.EDGE);
                for(int k=0;k<SoldierKind.COUNT;k++){
                    String name=SoldierRigPlan.model(k,SoldierRigPlan.LOW_READY);
                    JsonObject base=load(name);
                    SamNode rig=new SamNode(base);
                    require(rig.sameSkeleton(mesh),id+" incompatible with "+name);
                    keepOriginal(base);SamNode reference=new SamNode(base);
                    int count=rig.indexSoldier(0);reference.indexSoldier(0);
                    rig.soldierLod(SoldierLod.EDGE);reference.soldierLod(SoldierLod.EDGE);
                    float[] f=new float[9*count];rig.sampleSoldier(.37f,new float[3],f);
                    int gear=rig.findSoldier("weapon");require(gear>0,name+" gear");
                    var want=new UniformMeshChecks();var actual=new UniformMeshChecks();var clothing=new UniformMeshChecks();
                    var stack=new PoseStack();reference.drawSoldierArray(stack,want,0,0,lod,f);
                    rig.drawSoldierArray(stack,clothing,0,0,lod,f,mesh,0);
                    rig.drawSoldierArray(stack,actual,0,0,lod,f,rig,gear);
                    require(clothing.points.size()>=240,"missing clothing");
                    require(actual.points.size()==want.points.size()&&want.points.size()>=48,"missing head/nose or extra faces");
                    for(int i=0;i<want.points.size();i++)require(Arrays.equals(want.points.get(i),actual.points.get(i)),name+" changed UV/vertex");
                    require(stack.clear(),"unbalanced pose stack");
                    cases++;
                }
            }
        }
        System.out.println("UniformMeshChecks PASS combinations="+cases);
    }
    @Override public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz){
        require(Float.isFinite(x+y+z+nx+ny+nz+u+v),"nonfinite vertex");
        points.add(new float[]{x,y,z,u,v,nx,ny,nz});
    }
    @Override public VertexConsumer vertex(double x,double y,double z){throw new AssertionError("unexpected vertex format");}
    @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
    @Override public VertexConsumer uv(float u,float v){return this;}
    @Override public VertexConsumer overlayCoords(int u,int v){return this;}
    @Override public VertexConsumer uv2(int u,int v){return this;}
    @Override public VertexConsumer normal(float x,float y,float z){return this;}
    @Override public void endVertex(){}
    @Override public void defaultColor(int r,int g,int b,int a){}
    @Override public void unsetDefaultColor(){}
}
