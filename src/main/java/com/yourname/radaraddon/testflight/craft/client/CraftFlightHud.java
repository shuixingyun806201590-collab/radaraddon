package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Third-person mouse target ring and actual nose marker, projected from this frame's rendered VS pose. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CraftFlightHud {
    private static final Matrix4f view=new Matrix4f();
    private static final Vector4f projected=new Vector4f();
    private static double nx,ny;
    private static boolean behind,valid;
    private static long sampled;
    private static final int[] BIG=ring(10),SMALL=ring(4);
    private static boolean active(){var mc=Minecraft.getInstance();return CraftClient.ownsView()&&(FlightPhotoView.selected()||com.yourname.radaraddon.client.eo.RackSeekerTile.flightFollowing()||!mc.options.getCameraType().isFirstPerson())&&!mc.options.hideGui;}
    @SubscribeEvent public static void sample(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
            ||com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass())return;
        valid=false;if(!active())return;
        var mc=Minecraft.getInstance();var ship=VsPhysics.seatedShip(mc.player);
        Vec3 nose=VsPhysics.directionToWorld(ship,new Vec3(0,0,1),true);if(nose==null)return;
        // Forge AFTER_LEVEL has a projection-building PoseStack. Use the actual world view at particles instead.
        view.set(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(e.getPoseStack().last().pose());
        projected.set((float)nose.x,(float)nose.y,(float)nose.z,0);view.transform(projected);e.getProjectionMatrix().transform(projected);
        behind=projected.w<=0;
        double depth=Math.max(.001,Math.abs(projected.w));nx=projected.x/depth;ny=-projected.y/depth;
        if(behind&&Math.hypot(nx,ny)<.001)ny=2;
        valid=Double.isFinite(nx)&&Double.isFinite(ny);sampled=System.nanoTime();
    }
    @SubscribeEvent public static void crosshair(RenderGuiOverlayEvent.Pre e){
        if(active()&&e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id()))e.setCanceled(true);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST) public static void draw(RenderGuiEvent.Post e){
        if(!active())return;
        GuiGraphics g=e.getGuiGraphics();int cx=g.guiWidth()/2,cy=g.guiHeight()/2;
        g.drawManaged(() -> drawReticles(g,cx,cy));
    }
    private static void drawReticles(GuiGraphics g,int cx,int cy){
        paint(g,cx,cy,BIG,0xDDE9EEE9);
        if(!valid||System.nanoTime()-sampled>250000000L)return;
        double dx=nx*cx,dy=ny*cy;
        double edge=Math.max(Math.abs(dx)/Math.max(1,cx-14),Math.abs(dy)/Math.max(1,cy-14));
        boolean clipped=behind||edge>1;
        if(clipped){double scale=Math.max(.001,edge);dx/=scale;dy/=scale;}
        int x=cx+(int)Math.round(dx),y=cy+(int)Math.round(dy);
        int colour=!clipped&&Math.hypot(dx,dy)<6?0xFFAAE8B0:0xEEDDE8EE;
        if(!clipped)paint(g,x,y,SMALL,colour);
        else for(int i=-4;i<=4;i++){int h=4-Math.abs(i);g.fill(x+i,y-h,x+i+1,y-h+1,colour);g.fill(x+i,y+h,x+i+1,y+h+1,colour);}
    }
    private static void paint(GuiGraphics g,int x,int y,int[] points,int colour){for(int i=0;i<points.length;i+=2)g.fill(x+points[i],y+points[i+1],x+points[i]+1,y+points[i+1]+1,colour);}
    private static int[] ring(int radius){
        java.util.LinkedHashSet<Long> points=new java.util.LinkedHashSet<>();
        for(int i=0;i<radius*12;i++){double a=i*Math.PI*2/(radius*12);int x=(int)Math.round(radius*Math.cos(a)),y=(int)Math.round(radius*Math.sin(a));points.add(((long)x<<32)|(y&0xffffffffL));}
        int[] result=new int[points.size()*2];int i=0;for(long p:points){result[i++]=(int)(p>>32);result[i++]=(int)p;}return result;
    }
}
