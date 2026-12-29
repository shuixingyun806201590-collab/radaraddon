package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.tank.*;
import com.yourname.radaraddon.turret.TurretFrames;
import java.util.ArrayList;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** All vertices in model pixels about the trunnion. +Y up, -Z forward. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class TankModels {
    private static final RenderType PLATE = RenderType.entityCutout(new ResourceLocation("radaraddon","textures/block/tank_plate.png"));
    private static final Tube LIGHT = new Tube(105,3.2,4.8), LONG = new Tube(120,3.8,5.8), AUTO = new Tube(125,4,6.2);
    private static final Mesh HEAD = new Mesh(), CASE = new Mesh(), WINDOW = new Mesh();
    static {
        HEAD.box(-4.5,-3,-3.5,4.5,3.5,3.5,0);
        HEAD.box(-4.5,3.5,-4,4.5,4,4,2);
        HEAD.box(-4,-2,-3.8,4,2.8,-3.5,1);
        HEAD.box(-3.5,-1.5,-4,1.25,2.2,-3.8,8);
        HEAD.box(-3.4,1.4,-4.05,.2,1.8,-4,9);
        HEAD.tube(2.6,.4,-4,-3.8,1,3);
        HEAD.tube(2.6,.4,-4.1,-4,.6,10);
        CASE.tube(0,0,0,1.4,1.45,11);
        CASE.tube(0,0,1.4,1.7,1.6,6);
        WINDOW.box(-3.5,-2,15,3.5,2,16,0);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TankContent.SEAT_ENTITY.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(TankContent.GUN_BE.get(), ctx -> new Cannon());
        event.registerBlockEntityRenderer(TankContent.PANORAMA_BE.get(), ctx -> TankModels::head);
    }
    private static void begin(BlockEntity be, Direction facing, float pt, PoseStack pose) {
        pose.pushPose();
        double[] turn = TurretFrames.renderTurn(be.getLevel(),be.getBlockPos(),pt);
        if (turn!=null) {
            pose.translate(turn[0],turn[1],turn[2]);
            pose.mulPose(Axis.YP.rotationDegrees((float)-turn[3]));
            pose.translate(-turn[0],-turn[1],-turn[2]);
        }
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotationDegrees(180-facing.toYRot()));
        pose.scale(.0625f,.0625f,.0625f);
    }
    private static void head(TankPanoramicSightBlockEntity be,float pt,PoseStack pose,MultiBufferSource buf,int light,int overlay) {
        begin(be,be.getBlockState().getValue(TankStationBlock.FACING),pt,pose);
        pose.mulPose(Axis.YP.rotationDegrees(-be.yaw(pt)));
        HEAD.draw(pose,buf.getBuffer(PLATE),light,overlay);
        pose.popPose();
    }

    private static final class Cannon implements BlockEntityRenderer<TankCannonBlockEntity> {
        @Override public int getViewDistance() { return 256; }
        @Override public void render(TankCannonBlockEntity be,float pt,PoseStack pose,MultiBufferSource buf,int light,int overlay) {
            int c=be.caliber();
            Tube tube=c==105 ? LIGHT : c==120 ? LONG : AUTO;
            begin(be,be.facing(),pt,pose);
            var out=buf.getBuffer(PLATE);
            tube.shield.draw(pose,out,light,overlay);
            pose.mulPose(Axis.XP.rotationDegrees(be.pitch(pt)));
            float age=be.shotAge(pt);
            pose.translate(0,0,16*be.recoil(pt));
            pose.scale(1,1,(float)((.5+be.visibleBarrelLength())/TankGunSpec.of(c).muzzleOffset()));
            tube.slide.draw(pose,out,light,overlay);
            float open=age<1 || age>15 ? 0 : Math.min(1,Math.min(age-1,15-age)*.4f);
            pose.pushPose();
            pose.translate(c==125?open*5:0,c==125?0:-open*4,0);
            tube.wedge.draw(pose,out,light,overlay);
            pose.popPose();
            if (c==125) {
                pose.pushPose();
                pose.translate(0,2,15);
                pose.mulPose(Axis.XP.rotationDegrees(-85*open));
                pose.translate(0,-2,-15);
                WINDOW.draw(pose,out,light,overlay);
                pose.popPose();
            }
            if (age>4 && age<15) {
                float t=age-4;
                pose.translate(0,c==120?Math.max(-6,-t*t*.14):t*(.28-.13*t),c==125?16+t*2:12+t*.35);
                pose.mulPose(Axis.XP.rotationDegrees((c==120?2:13)*t));
                if(c==105) pose.scale(1,1,4);
                CASE.draw(pose,out,light,overlay);
            }
            pose.popPose();
        }
    }

    private static final class Tube {
        final Mesh shield=new Mesh(), slide=new Mesh(), wedge=new Mesh();
        Tube(int c,double diameter,double sleeve) {
            double tip=-TankGunSpec.of(c).muzzleOffset()*16, r=diameter/2, w=c==105?6:7.5;
            shield.box(-w,-5,-6,w,5,5,0);
            shield.box(-w+.75,-6,-7,w-.75,6,-6,2);
            for(int i:new int[]{-1,1}) {
                double x=i*(w-.8);
                shield.box(x-.85,-4,-7,x+.85,4,4,1);
                for(int y:new int[]{-3,0,3}) shield.tube(x,y,-7.5,-7,.48,4);
                slide.box(3*i-.62,2.2,-16,3*i+.62,3.5,5,5);
            }
            slide.tube(0,0,-10,0,c==105?4.5:5.6,1);
            slide.tube(0,0,-15,-10,r+1.45,13);
            slide.tube(0,0,tip,-15,r,0);
            double can=tip*(c==120?.6:.55), y=c==125?0:.55;
            slide.tube(0,y,can-6,can+5,sleeve/2,13);
            for(double z:new double[]{can-6,can+4}) slide.tube(0,y,z,z+1,sleeve/2+.22,5);
            for(int z=-18;z>tip+4;z-=c==125?7:13) {
                if(Math.abs(z-can)<7) continue;
                slide.tube(0,0,z,z+1,r+.19,5);
                slide.tube(0,0,z+1,z+1.42,r+.15,2);
            }
            slide.tube(0,0,tip,tip+2,r+.14,4);
            slide.tube(0,0,tip-.04,tip,r*.77,7);
            if(c==120) {
                slide.box(.2,1.5,tip+2,2.6,3.8,tip+5,5);
                slide.box(.45,2,tip+5,2.25,3.45,tip+5.1,8);
                slide.box(-4,-8,7,4,-7,16,5);
                for(int x:new int[]{-4,3}) for(int z=7;z<16;z+=3) slide.box(x,-7,z,x+1,-3,z+.65,4);
            }
            double end=c==105?11:14;
            slide.box(-4,-3.5,4,4,3.5,end,5);
            slide.box(-3.4,-2.9,end,3.4,2.9,end+.2,7);
            wedge.box(-3,-2.6,end+.2,3,2.6,end+.9,4);
            wedge.box(-2,-.55,end+.9,2,.55,end+1,1);
            if(c==125) {
                slide.box(-5,-4,6,5,-3.5,15,1);
                slide.box(-4,3.5,7,4,4,15,0);
            }
        }
    }

    /** Baked once. A 16 by 16 swatch per metal finish avoids allocating a model per shot. */
    private record Vertex(float x,float y,float z,float u,float v,float nx,float ny,float nz) {}
    private static final class Mesh {
        final ArrayList<Vertex> vertices=new ArrayList<>();
        void face(int mat,Vec3 a,Vec3 b,Vec3 c,Vec3 d) {
            Vec3 n=b.subtract(a).cross(d.subtract(a)).normalize();
            float u=(mat%4)*.25f+.001f,v=(mat/4)*.25f+.001f;
            float du=(float)Math.min(.248,a.distanceTo(b)/64),dv=(float)Math.min(.248,a.distanceTo(d)/64);
            vertex(a,n,u,v);
            vertex(b,n,u+du,v);
            vertex(c,n,u+du,v+dv);
            vertex(d,n,u,v+dv);
        }
        void vertex(Vec3 p,Vec3 n,float u,float v) {
            vertices.add(new Vertex((float)p.x,(float)p.y,(float)p.z,u,v,(float)n.x,(float)n.y,(float)n.z));
        }
        void box(double x,double y,double z,double r,double t,double b,int m) {
            Vec3 a=new Vec3(x,y,z),h=new Vec3(r,y,z),j=new Vec3(r,t,z),k=new Vec3(x,t,z);
            Vec3 p=new Vec3(x,y,b),q=new Vec3(r,y,b),s=new Vec3(r,t,b),u=new Vec3(x,t,b);
            face(m,a,k,j,h); face(m,p,q,s,u);
            face(m,a,p,u,k); face(m,h,j,s,q);
            face(m,k,u,s,j); face(m,a,h,q,p);
        }
        void tube(double x,double y,double z,double b,double r,int m) {
            Vec3 center=new Vec3(x,y,z),back=new Vec3(x,y,b);
            for(int i=0;i<12;i++) {
                double aa=(i+.5)*Math.PI/6, bb=aa+Math.PI/6;
                Vec3 a=center.add(r*Math.cos(aa),r*Math.sin(aa),0);
                Vec3 d=center.add(r*Math.cos(bb),r*Math.sin(bb),0);
                Vec3 p=a.add(0,0,b-z),q=d.add(0,0,b-z);
                face(m,a,d,q,p);
                face(m,center,d,d,a);
                face(m,back,p,p,q);
            }
        }
        void draw(PoseStack pose,VertexConsumer out,int light,int overlay) {
            var transform=pose.last();
            for(int i=0;i<vertices.size();i++) {
                Vertex v=vertices.get(i);
                out.vertex(transform.pose(),v.x,v.y,v.z).color(255,255,255,255).uv(v.u,v.v)
                        .overlayCoords(overlay).uv2(light).normal(transform.normal(),v.nx,v.ny,v.nz).endVertex();
            }
        }
    }
}
