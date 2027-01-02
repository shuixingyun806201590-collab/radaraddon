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
    private static final RenderType GUN = RenderType.entityCutout(new ResourceLocation("radaraddon","textures/block/tank_gun_finish.png"));
    private static final Tube LIGHT = new Tube(105), LONG = new Tube(120), AUTO = new Tube(125);
    private static final Mesh HEAD = new Mesh(), CASE = new Mesh();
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
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TankContent.SEAT_ENTITY.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(TankContent.GUN_BE.get(), ctx -> new Cannon());
        event.registerBlockEntityRenderer(TankContent.PANORAMA_BE.get(), ctx -> TankModels::head);
    }
    public static void blueprint(int caliber, java.util.function.Consumer<float[]> sink) {
        Tube t = caliber == 105 ? LIGHT : caliber == 120 ? LONG : AUTO;
        float[] quad = new float[12];
        for (Mesh m : new Mesh[]{t.barrel,t.shield,t.cradle,t.slide,t.wedge}) {
            int i=0;
            for (Vertex v : m.vertices) {
                quad[i++] = v.x+8;
                quad[i++] = v.y+8;
                quad[i++] = v.z+8;
                if (i==12) { sink.accept(quad); i=0; }
            }
        }
    }

    private static void begin(BlockEntity be, Direction facing, float pt, PoseStack pose) {
        pose.pushPose();
        double[] turn = TurretFrames.renderTurn(be.getLevel(),be.getBlockPos(),pt);
        if (turn!=null) {
            com.yourname.radaraddon.tank.client.GroupPose.apply(pose, turn);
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
            var out=buf.getBuffer(GUN);
            tube.shield.draw(pose,out,light,overlay);
            pose.mulPose(Axis.XP.rotationDegrees(be.pitch(pt)));
            float age=be.shotAge(pt);
            // The cradle follows elevation only. Each piston slides inside its own fixed cylinder.
            tube.cradle.draw(pose,out,light,overlay);
            float travel=16*be.recoil(pt);
            pose.translate(0,0,travel);
            // A close obstruction shortens the exposed tube only. Never squash the breech or ram rods.
            pose.pushPose();
            pose.scale(1,1,(float)((.5+be.visibleBarrelLength())/TankGunSpec.of(c).muzzleOffset()));
            tube.barrel.draw(pose,out,light,overlay);
            pose.popPose();
            tube.slide.draw(pose,out,light,overlay);
            float open=age<1 || age>15 ? 0 : Math.min(1,Math.min(age-1,15-age)*.4f);
            pose.pushPose();
            pose.translate(c==125?open*5:0,c==125?0:-open*4,0);
            tube.wedge.draw(pose,out,light,overlay);
            pose.popPose();
            if (c==125) {
                pose.pushPose();
                pose.translate(0,2,15.15);
                pose.mulPose(Axis.XP.rotationDegrees(-85*open));
                pose.translate(0,-2,-15.15);
                tube.window.draw(pose,out,light,overlay);
                pose.popPose();
            }
            if (age>4 && age<15) {
                float t=age-4;
                pose.translate(0,c==120?Math.max(-5.65,-t*t*.14):t*(.28-.13*t),c==125?16+t*2:c==120?14.6+t*.1:12+t*.35);
                pose.mulPose(Axis.XP.rotationDegrees((c==120?2:13)*t));
                if(c==105) pose.scale(1,1,4);
                CASE.draw(pose,out,light,overlay);
            }
            pose.popPose();
        }
    }

    /** Fixed mantlet, elevating cradle, recoiling barrel and moving lock are four independent frames. */
    static final class Tube {
        private static final int OLIVE=0, FIELD=13, SOOT=14, EDGE=2, RUBBER=1, SEAM=3,
                GUNMETAL=5, STEEL=4, CHROME=6, BORE=7, GLASS=8, GLINT=9;
        final Mesh shield=new Mesh(), cradle=new Mesh(), barrel=new Mesh(), slide=new Mesh(), wedge=new Mesh();

        final Mesh extractor=new Mesh(), fasteners=new Mesh(), sight=new Mesh(), window=new Mesh(), catcher=new Mesh();

        Tube(int c) {
            double tip = -TankGunSpec.of(c).muzzleOffset()*16;
            double r = c==105 ? 1.44 : c==120 ? 1.71 : 1.8;
            double canRadius = c==105 ? 2.4 : c==120 ? 2.9 : 3.1;
            double end = c==105 ? 10.75 : c==120 ? 13.6 : 12.65;
            mount(c);
            receiver(c,end);
            jacket(c,tip,r,canRadius);
            strengthen(c,r);
            muzzle(c,tip,r);
            barrel.vertices.addAll(extractor.vertices);
            barrel.vertices.addAll(fasteners.vertices);
            barrel.vertices.addAll(sight.vertices);
            slide.vertices.addAll(catcher.vertices);
        }

        private void mount(int c) {
            double w=c==105 ? 6.25 : c==120 ? 7.65 : 7.25;
            double h=c==105 ? 5.25 : c==120 ? 6.4 : 6;
            // Low saddle on the mounting block. Cut corners leave daylight above each trunnion.
            shield.chamfer(0,-6.9,-4.7,4.3,w-.65,1.07,.58,GUNMETAL,RUBBER);
            shield.chamfer(0,-5.56,-4.1,3.5,w-1.26,.74,.4,OLIVE,EDGE);
            shield.chamfer(0,0,-5.5,-2.65,w,h,c==120?2.45:1.85,FIELD,EDGE);
            shield.chamfer(0,0,-6.2,-5.5,w-.5,h-.44,1.7,RUBBER,GUNMETAL);
            for(int s:new int[]{-1,1}) {
                // Stop the cheeks at the hub, below the exposed recoil cylinders.
                double x=s*(w-.94);
                shield.chamfer(x,-1.7,-3.35,2.48,.98,4.08,.6,OLIVE,EDGE);
                shield.chamfer(x,-.42,-6.65,-5.5,.97,3.5,.55,GUNMETAL,STEEL);
                shield.chamfer(x,-.42,-6.85,-6.65,.61,2.78,.4,FIELD,EDGE);
                for (double y:new double[]{-2.28,1.45})
                    shield.tube(x,y,-7.14,-6.85,.36,STEEL);
                double side=s*w;
                shield.sideHub(side,0,0,s,2.25,.47,GUNMETAL);
                shield.sideHub(side+.47*s,0,0,s,1.47,.24,STEEL);
                shield.sideHub(side+.71*s,0,0,s,.96,.15,RUBBER);
            }
        }

        private void receiver(int c,double end) {
            boolean auto=c==125, small=c==105;
            double w=small ? 3.34 : auto ? 4.03 : 3.85;
            double h=small ? 2.94 : 3.34;
            // Exposed guide rails frame an inset dark breech, with heavy diagonal machined corners.
            slide.chamfer(0,0,-4.5,end-.55,w,h,.95,GUNMETAL,STEEL);
            slide.chamfer(0,0,end-.55,end,w+.2,h+.17,.85,GUNMETAL,STEEL);
            slide.chamfer(0,0,end,end+.22,w-.42,h-.32,.85,BORE,GUNMETAL);
            // Only a short guard remains above the trunnions. The rear of the slide is bare steel.
            slide.chamfer(0,h+.14,-1,4.35,w-1.74,.32,.22,FIELD,EDGE);
            slide.chamfer(0,h+.14,4.35,end-1.5,1.14,.32,.19,GUNMETAL,STEEL);
            slide.box(-.62,h+.46,2,.62,h+.59,end-2.75,SEAM);
            slide.box(-.25,h+.59,3,.25,h+.67,end-3.2,STEEL);
            for(int s:new int[]{-1,1}) {
                double x=(w+.25)*s;
                slide.chamfer(x,-.62,.6,5.25,.41,.77,.26,OLIVE,EDGE);
                slide.chamfer(x,-.62,5.25,end-.85,.38,.58,.19,SEAM,GUNMETAL);
                slide.box(x-.32,.15,1.2,x+.32,.41,end-1.56,STEEL);
                // The barrels sit outboard and above the cheeks. A narrow yoke supports each
                // piston end, leaving a strip of daylight between the chrome and the receiver.
                double rx=s*(small ? 4.75 : auto ? 5.88 : 5.95);
                double y=small ? 3.84 : 4.38;
                double radius=small ? 1.35 : 1.5;
                double stop=end-.35;
                cradle.tube(rx,y,-4.6,5.03,radius,GUNMETAL);
                cradle.band(rx,y,-2.65,-1.95,radius,radius+.19,STEEL);
                cradle.band(rx,y,3.2,3.75,radius,radius+.14,SEAM);
                cradle.band(rx,y,4.45,5,radius,radius+.15,STEEL);
                cradle.tube(rx,y,5.03,5.32,radius-.13,SEAM);
                slide.tube(rx,y,-1.2,stop,radius*.71,CHROME);
                slide.band(rx,y,stop-.87,stop-.45,radius*.71,radius*.84,STEEL);
                double anchor=(rx+s*(w-.84))*.5;
                slide.chamfer(anchor,y-1.06,stop-.49,stop+.32,Math.abs(rx-anchor)+.31,1.08,.43,GUNMETAL,STEEL);
                slide.tube(rx,y,stop-.45,stop+.4,radius*.87,GUNMETAL);
                slide.band(rx,y,stop+.07,stop+.35,radius*.87,radius*.96,STEEL);
                slide.tube(rx,y,stop+.4,stop+.64,radius*.49,SEAM);
                slide.tube(rx,y,stop+.64,stop+.76,radius*.3,CHROME);
                // The travel slot is vertical on the smaller two guns and transverse on the automatic.
                if (auto) {
                    double rail=s*(h-.27);
                    slide.chamfer(0,rail,end+.1,end+.94,w+.58,.48,.25,STEEL,GUNMETAL);
                } else {
                    double rail=s*(w-.36);
                    slide.chamfer(rail,0,end+.1,end+.94,.48,h+.26,.3,STEEL,GUNMETAL);
                }
            }
            wedge.chamfer(0,0,end+.23,end+.86,w-.94,h-.72,.56,SEAM,STEEL);
            wedge.chamfer(0,0,end+.86,end+1.03,w-1.2,h-.98,.41,GUNMETAL,STEEL);
            wedge.chamfer(0,0,end+1.03,end+1.31,auto?.56:1.56,auto?1.44:.46,.19,STEEL,CHROME);
            for (int s:new int[]{-1,1})
                wedge.tube(auto?1.76*s:0,auto?0:1.22*s,end+1.03,end+1.23,.32,STEEL);

            if(c==120) basket();
            if(auto) {
                // Open frame over the transverse wedge in place of a solid top cover.
                slide.chamfer(0,-3.71,5.5,15.15,4.22,.37,.19,GUNMETAL,STEEL);
                slide.chamfer(0,3.71,13.84,15.15,4.17,.37,.19,GUNMETAL,STEEL);
                for (int s:new int[]{-1,1}) {
                    double x=3.68*s;
                    slide.chamfer(x*.86,3.48,6.35,13.84,.44,.38,.15,GUNMETAL,STEEL);
                    slide.chamfer(x,0,13.58,15.15,.4,3.36,.3,GUNMETAL,STEEL);
                    slide.chamfer(x*.72,2.6,14.18,15.77,.53,.69,.27,STEEL,GUNMETAL);
                }
                // Captive ejection hatch above the transverse wedge.
                window.chamfer(0,0,15.15,15.78,3.35,2,.48,RUBBER,GUNMETAL);
                window.chamfer(0,0,15.78,15.98,2.85,1.55,.32,GUNMETAL,STEEL);
                window.box(-1.6,-.72,15.98,1.6,-.26,16.15,SEAM);
                window.box(-1.15,-.6,16.15,1.15,-.36,16.24,STEEL);
            }
        }

        private void basket() {
            // The openwork catcher leaves the breech and its ejected base visible from the side.
            catcher.chamfer(0,-6.95,7.8,19.5,4,.45,.32,GUNMETAL,STEEL);
            for(int s:new int[]{-1,1}) {
                double x=s*3.76;
                catcher.box(x-.24,-4.65,7.9,x+.24,-4.2,19.45,STEEL);
                catcher.box(x-.24,-2.6,14.4,x+.24,-2.1,19.45,STEEL);
                for(double z:new double[]{8,10.84,13.68,14.4,16.74,19})
                    catcher.box(x-.21,-6.5,z,x+.21,z>=14.4?-2.35:-2.6,z+.43,GUNMETAL);
            }
            catcher.box(-4,-2.6,19,4,-2.1,19.5,STEEL);
            catcher.box(-4,-4.7,19,4,-4.18,19.52,STEEL);
            for (double x:new double[]{-1.34,1.34})
                catcher.box(x-.21,-6.5,19.04,x+.21,-2.6,19.47,GUNMETAL);
        }

        private void strengthen(int c,double r) {
            // The split lands and the tapered bolster occupy the first 19.2 pixels ahead of the axis.
            double collar=c==105 ? 4.46 : c==120 ? 5.56 : 5.24;
            double root=c==105 ? 3.63 : c==120 ? 4.42 : 4.21;
            double middle=c==105 ? 2.89 : c==120 ? 3.46 : 3.38;
            double neck=r+.48;
            cradle.tube(0,0,-8.2,-4.45,collar,RUBBER);
            cradle.band(0,0,-8.16,-6.55,collar,collar+.23,OLIVE);
            cradle.tube(0,0,-8.6,-8.2,collar-.31,STEEL);
            // The chromed part of the sleeve is still held in the collar at full recoil.
            barrel.section(0,0,-19.2,neck,-17.35,middle,FIELD);
            barrel.section(0,0,-17.35,middle,-14.15,middle,OLIVE);
            barrel.section(0,0,-14.15,middle,-13.4,root,EDGE);
            barrel.section(0,0,-13.4,root,-9.82,root,FIELD);
            barrel.section(0,0,-9.82,root,-9.25,root+.27,GUNMETAL);
            barrel.section(0,0,-9.25,root+.27,-4,root+.27,SEAM);
            barrel.band(0,0,-16.39,-15.58,middle,middle+.17,SEAM);
            barrel.band(0,0,-11.47,-10.42,root,root+.19,GUNMETAL);
            barrel.section(0,0,-20.22,r,-19.2,neck,GUNMETAL);
            for (int s:new int[]{-1,1}) {
                double x=s*root*.68;
                barrel.chamfer(x,root*.69,-13.2,-10.02,.55,.49,.19,OLIVE,EDGE);
            }
        }

        private void jacket(int c,double tip,double r,double canRadius) {
            double center=-8+(tip+8)*.45;
            double length=c==105 ? 13 : c==120 ? 16 : 12.6;
            double front=center-length*.5, rear=center+length*.5;
            barrel.sleeve(tip+2.3,front,r,OLIVE);
            barrel.sleeve(rear,-20.22,r,FIELD);
            // Space the bands along the two exposed spans, clear of the muzzle sight.
            int count=c==125 ? 2 : 1;
            double[] bands=new double[2*count];
            for (int i=0;i<count;i++) {
                double t=(i+1.)/(count+1);
                bands[i]=tip+4.1+t*(front-tip-4.1);
                bands[count+i]=rear+t*(-20.22-rear);
            }
            if (c==105) {
                // Long, slender off-centre extractor with a split locking ring on its forward lip.
                double rise=.52;
                extractor.transition(0,0,front,r,rise,front+.38,canRadius,EDGE);
                extractor.section(0,rise,front+.38,canRadius,rear-.62,canRadius,FIELD);
                extractor.transition(0,rise,rear-.62,canRadius,0,rear,r,OLIVE);
                fasteners.band(0,rise,front+.38,front+1.68,canRadius,canRadius+.22,GUNMETAL);
                for (int s:new int[]{-1,1}) {
                    double x=s*canRadius;
                    fasteners.box(x-.27,rise-.62,front+.59,x+.27,rise+.62,front+1.56,STEEL);
                    fasteners.box(x-.31,rise-.21,front-.27,x+.31,rise+.21,front+2.14,EDGE);
                }
                for (double z:bands)
                    barrel.band(0,0,z-.42,z+.42,r,r+.16,SEAM);
            } else if (c==120) {
                // Both cones return to the bore. The underside is nearly straight, the top is raised.
                double rise=.84;
                double start=front+2.45, stop=rear-2.45;
                extractor.transition(0,0,front,r,rise,start,canRadius,EDGE);
                extractor.section(0,rise,start,canRadius,stop,canRadius,FIELD);
                extractor.transition(0,rise,stop,canRadius,0,rear,r,OLIVE);
                fasteners.band(0,rise,start,start+.96,canRadius,canRadius+.15,STEEL);
                fasteners.band(0,rise,stop-.96,stop,canRadius,canRadius+.15,STEEL);
                for(double z:bands)
                    barrel.band(0,0,z-.35,z+.35,r,r+.12,GUNMETAL);
            } else {
                // Flat-ended, concentric extractor. Exactly two dark collars on each side.
                extractor.section(0,0,front,r,front,canRadius,GUNMETAL);
                extractor.section(0,0,front,canRadius,rear,canRadius,FIELD);
                extractor.section(0,0,rear,canRadius,rear,r,GUNMETAL);
                for(double z:bands) {
                    fasteners.band(0,0,z-.68,z+.68,r,r+.34,SEAM);
                    fasteners.box(-.48,r+.19,z-.5,.48,r+.59,z+.5,GUNMETAL);
                    fasteners.box(-.22,r+.59,z-.34,.22,r+.7,z+.34,STEEL);
                }
            }
        }

        private void muzzle(int c,double tip,double r) {
            // Recessed bore with an actual inside wall, carbon land and a worn annular edge.
            double bore = r*.68;
            barrel.section(0,0,tip+2.58,0,tip+2.58,bore,BORE);
            barrel.section(0,0,tip+2.58,bore,tip,bore,BORE);
            barrel.section(0,0,tip,bore,tip,r-.14,SEAM);
            barrel.section(0,0,tip,r-.14,tip+.22,r+.1,STEEL);
            barrel.section(0,0,tip+.22,r+.1,tip+1.9,r+.1,SOOT);
            barrel.section(0,0,tip+1.9,r+.1,tip+2.3,r,SEAM);
            if(c!=120) return;
            // Split metal band and a low 1.5 px optical shoe. Prism faces the sight, not the target.
            barrel.band(0,0,tip+2.84,tip+3.82,r,r+.14,STEEL);
            sight.box(-.75,r-.1,tip+2.71,.75,r+.21,tip+4,STEEL);
            sight.box(-.65,r+.21,tip+2.94,.65,r+.65,tip+3.94,GUNMETAL);
            sight.box(-.54,r+.25,tip+3.94,.54,r+.62,tip+4.06,GLASS);
            sight.box(-.41,r+.5,tip+4.06,.21,r+.6,tip+4.1,GLINT);
            sight.box(-.72,r+.65,tip+2.81,.72,r+.8,tip+4.06,CHROME);
        }
    }

    /** Baked once. A 16 by 16 swatch per metal finish avoids allocating a model per shot. */
    record Vertex(float x,float y,float z,float u,float v,float nx,float ny,float nz) {}
    static final class Mesh {
        final ArrayList<Vertex> vertices=new ArrayList<>();
        void face(int mat,Vec3 a,Vec3 b,Vec3 c,Vec3 d) {
            // Project each face in its own plane. Tapers and triangle fans retain their shape in UV.
            Vec3 axis=b.subtract(a).normalize();
            Vec3 n=axis.cross(d.subtract(a)).normalize(), across=n.cross(axis);
            Vec3[] corners={a,b,c,d};
            double minU=0,maxU=0,minV=0,maxV=0;
            for (Vec3 point:corners) {
                Vec3 delta=point.subtract(a);
                double u=axis.dot(delta), v=across.dot(delta);
                minU=Math.min(minU,u); maxU=Math.max(maxU,u);
                minV=Math.min(minV,v); maxV=Math.max(maxV,v);
            }
            // Narrow axial facets sample consecutive brush strokes around the sleeve.
            double column=8;
            if (maxU-minU<=2.8 && maxV-minV>1 && Math.abs(across.z)>.98)
                column=2+Math.floorMod((int)Math.round(Math.atan2(n.y,n.x)*6/Math.PI),12)+.5;
            double u0=(mat%4)*16+column-(maxU+minU)*.5;
            double v0=(mat/4)*16+8-(maxV+minV)*.5;
            for (Vec3 point:corners) {
                Vec3 delta=point.subtract(a);
                vertex(point,n,(float)((u0+axis.dot(delta))/64),(float)((v0+across.dot(delta))/64));
            }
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
        /** Extrude a bevelled plate. w/h are half-widths; the bevels have distinct metal wear. */
        void chamfer(double x,double y,double z,double b,double w,double h,double cut,int mat,int edge) {
            Vec3 front=new Vec3(x,y,z), back=new Vec3(x,y,b);
            double[] xs={cut-w,w-cut,w,w,w-cut,cut-w,-w,-w};
            double[] ys={-h,-h,cut-h,h-cut,h,h,h-cut,cut-h};
            for(int i=0;i<8;i++) {
                int j=(i+1)&7;
                Vec3 a=front.add(xs[i],ys[i],0),d=front.add(xs[j],ys[j],0);
                Vec3 p=a.add(0,0,b-z),q=d.add(0,0,b-z);
                int finish=(i&1)==0 ? mat : edge;
                if (b-z>=16) {
                    // Split the UV island without changing the plate silhouette.
                    Vec3 midA=a.lerp(p,.5), midD=d.lerp(q,.5);
                    face(finish,a,d,midD,midA);
                    face(finish,midA,midD,q,p);
                } else face(finish,a,d,q,p);
                face(mat,front,d,d,a);
                face(mat,back,p,p,q);
            }
        }
        void sideHub(double x,double y,double z,int sign,double r,double depth,int m) {
            Vec3 center=new Vec3(x,y,z),back=center.add(sign*depth,0,0);
            for(int i=0;i<12;i++) {
                double aa=sign*(i+.5)*Math.PI/6,bb=aa+sign*Math.PI/6;
                Vec3 a=center.add(0,r*Math.cos(aa),r*Math.sin(aa));
                Vec3 d=center.add(0,r*Math.cos(bb),r*Math.sin(bb));
                Vec3 p=a.add(sign*depth,0,0),q=d.add(sign*depth,0,0);
                face(m,a,d,q,p);
                face(m,back,p,p,q);
            }
        }
        void tube(double x,double y,double z,double b,double r,int m) {
            section(x,y,z,0,z,r,m);
            section(x,y,z,r,b,r,m);
            section(x,y,b,r,b,0,m);
        }
        void sleeve(double z,double b,double r,int m) {
            for(double start=z;start<b;start+=15.875)
                section(0,0,start,r,Math.min(start+15.875,b),r,m);
        }
        void band(double x,double y,double z,double b,double inner,double outer,int m) {
            section(x,y,z,inner,z,outer,m);
            section(x,y,z,outer,b,outer,m);
            section(x,y,b,outer,b,inner,m);
        }
        void section(double x,double y,double z,double r,double b,double s,int m) {
            transition(x,y,z,r,y,b,s,m);
        }
        /** Matching 12-sided sections allow a raised extractor to slope back to the bore line. */
        void transition(double x,double y,double z,double r,double rearY,double b,double s,int m) {
            Vec3 front=new Vec3(x,y,z),back=new Vec3(x,rearY,b);
            for(int i=0;i<12;i++) {
                double aa=(i+.5)*Math.PI/6, bb=aa+Math.PI/6;
                Vec3 a=front.add(r*Math.cos(aa),r*Math.sin(aa),0);
                Vec3 d=front.add(r*Math.cos(bb),r*Math.sin(bb),0);
                Vec3 p=back.add(s*Math.cos(aa),s*Math.sin(aa),0);
                Vec3 q=back.add(s*Math.cos(bb),s*Math.sin(bb),0);
                if (r==0) face(m,front,q,q,p);
                else if (s==0) face(m,back,a,a,d);
                else face(m,a,d,q,p);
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
