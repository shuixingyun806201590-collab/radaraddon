package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.vertex.*;
import org.joml.Quaternionf;
import java.util.*;

/** Real Minecraft matrix/default consumer methods; capture is only the output sink. */
public final class MeshVerticesCheck {
    static final class Capture implements VertexConsumer {
        final List<String> attributes = new ArrayList<>();
        final List<Integer> normalBits = new ArrayList<>();
        int complete;
        public VertexConsumer vertex(double x,double y,double z) { attributes.add("p"+x+","+y+","+z);return this; }
        public VertexConsumer color(int r,int g,int b,int a) { attributes.add("c"+r+","+g+","+b+","+a);return this; }
        public VertexConsumer uv(float u,float v) { attributes.add("u"+u+","+v);return this; }
        public VertexConsumer overlayCoords(int u,int v) { attributes.add("o"+u+","+v);return this; }
        public VertexConsumer uv2(int u,int v) { attributes.add("l"+u+","+v);return this; }
        public VertexConsumer normal(float x,float y,float z) { attributes.add("n"+x+","+y+","+z);normalBits.add(Float.floatToRawIntBits(x));normalBits.add(Float.floatToRawIntBits(y));normalBits.add(Float.floatToRawIntBits(z));return this; }
        public void endVertex() { attributes.add("end"); }
        public void defaultColor(int r,int g,int b,int a) { throw new AssertionError(); }
        public void unsetDefaultColor() { throw new AssertionError(); }
        public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz) {
            complete++;VertexConsumer.super.vertex(x,y,z,r,g,b,a,u,v,overlay,light,nx,ny,nz);
        }
    }
    public static void main(String[] args) {
        Random random = new Random(1211); int checks=0;
        for(int sample=0;sample<250;sample++) {
            PoseStack stack=new PoseStack();
            stack.translate(random.nextDouble()*60000-30000,random.nextDouble()*300,random.nextDouble()*60000-30000);
            stack.mulPose(new Quaternionf().rotationXYZ(random.nextFloat()*6,random.nextFloat()*6,random.nextFloat()*6));
            stack.scale(sample%2==0?-1:1, .2f+random.nextFloat()*3, .2f+random.nextFloat()*3);
            List<float[]> quads=new ArrayList<>();
            for(int q=0;q<sample%11;q++){float[] values=new float[32];for(int j=0;j<32;j++)values[j]=random.nextFloat()*2-1;quads.add(values);}
            Capture before=new Capture(),after=new Capture();int light=random.nextInt(),overlay=random.nextInt();
            var pose=stack.last();
            for(float[] q:quads)for(int i=0;i<32;i+=8)before.vertex(pose.pose(),q[i],q[i+1],q[i+2]).color(1f,1f,1f,1f).uv(q[i+3],q[i+4]).overlayCoords(overlay).uv2(light).normal(pose.normal(),q[i+5],q[i+6],q[i+7]).endVertex();
            SamMeshVertices.draw(quads,pose,after,light,overlay);
            if(!before.attributes.equals(after.attributes))throw new AssertionError("Vertex output differs at "+sample);
            if(after.complete!=quads.size()*4)throw new AssertionError("Complete consumer path not used");
            checks+=2;
        }
        int originalChecks=checks;
        for(int variant=0;variant<8;variant++)for(int transform=0;transform<3;transform++) {
            float[] quad=new float[32];
            for(int i=0;i<32;i+=8){quad[i]=i/8f;quad[i+1]=-i/16f;quad[i+2]=.25f;quad[i+3]=i/32f;quad[i+4]=.75f;quad[i+5]=variant==1?-0.0f:0.0f;quad[i+6]=1;quad[i+7]=.25f;}
            // Two flat normals, three individually changed vertices, three raw +0/-0 differences.
            if(variant>=2&&variant<=4)quad[(variant-1)*8+6]=.5f;
            if(variant>=5)quad[(variant-4)*8+5]=-0.0f;
            float[] original=quad.clone();PoseStack stack=new PoseStack();
            if(transform>0){stack.translate(12345.25,-8.5,-5432.125);stack.mulPose(new Quaternionf().rotationXYZ(.23f,-.71f,1.17f));}
            if(transform==2)stack.scale(-1.5f,.25f,2.75f);
            Capture before=new Capture(),after=new Capture();var pose=stack.last();int overlay=0x78563412,light=0x00f00070;
            for(int i=0;i<32;i+=8)before.vertex(pose.pose(),quad[i],quad[i+1],quad[i+2]).color(1f,1f,1f,1f).uv(quad[i+3],quad[i+4]).overlayCoords(overlay).uv2(light).normal(pose.normal(),quad[i+5],quad[i+6],quad[i+7]).endVertex();
            SamMeshVertices.draw(List.of(quad),pose,after,light,overlay);
            if(!before.attributes.equals(after.attributes))throw new AssertionError("Flat/smooth attribute difference "+variant+"/"+transform);
            if(!before.normalBits.equals(after.normalBits))throw new AssertionError("Raw normal bits differ "+variant+"/"+transform);
            if(after.complete!=4||!Arrays.equals(original,quad))throw new AssertionError("Consumer path/input changed");
            checks+=3;
        }
        System.out.println("PASS "+checks+" real Minecraft vertex/normal/UV/color/light/overlay/order checks (original "+originalChecks+", added "+(checks-originalChecks)+" flat/smooth/signed-zero checks)");
    }
}
