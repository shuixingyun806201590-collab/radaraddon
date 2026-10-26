package com.yourname.radaraddon.linecharge.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.linecharge.LineChargeBlastPacket;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeLine;
import com.yourname.radaraddon.linecharge.LineChargeSyncPacket;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client line charges: one continuous rope per line drawn with this class's own buffer, culled per 16 m piece
 * (the rope's own boxes, not the bay's), plus the tow rocket at the rope's head.
 */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class LineChargeClientLines {
    static final ResourceLocation ROPE=new ResourceLocation("radaraddon","textures/ur77/rope.png");
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final Map<UUID,LineChargeClientLine> LINES=new LinkedHashMap<>();
    /** Square rope section half size, and the hanging span behind the flying rocket. */
    private static final double HALF=.06,HANG=12,PIECE=16,FAR=400;
    /** Frustum of the last rendered frame, for the blast's 16 m piece culling (render thread only). */
    private static Frustum lastFrustum;
    private LineChargeClientLines(){}
    static boolean visible(AABB box){return lastFrustum==null||lastFrustum.isVisible(box);}

    static void sync(LineChargeSyncPacket m){
        if(m.remove){LINES.remove(m.id);return;}
        LineChargeClientLine l=LINES.computeIfAbsent(m.id,LineChargeClientLine::new);
        l.set(m.ox,m.oy,m.oz,m.dx,m.dz,m.a,m.y);
        l.fireTick=m.fireTick;l.detonateTick=m.detonateTick;l.state=m.state;l.probedTo=m.probedTo;l.end=m.end;
    }
    static void blast(LineChargeBlastPacket m){
        LineChargeClientLine l=LINES.computeIfAbsent(m.id,LineChargeClientLine::new);
        if(l.a.length==0){l.set(m.ox,m.oy,m.oz,m.dx,m.dz,m.a,m.y);l.end=m.end;l.probedTo=m.end;l.fireTick=m.detonateTick-LineChargeGeometry.DETONATE_TICKS;}
        l.detonateTick=m.detonateTick;
        if(l.state<LineChargeLine.DETONATING)l.state=LineChargeLine.DETONATING;
        LineChargeFx.start(m);
    }
    @SubscribeEvent public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e){LINES.clear();LineChargeFx.clear();lastFrustum=null;}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel().isClientSide()){LINES.clear();LineChargeFx.clear();}}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){if(e.phase==TickEvent.Phase.END)LineChargeFx.tick();}

    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        lastFrustum=e.getFrustum();
        if(LINES.isEmpty())return;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        double now=mc.level.getGameTime()+e.getPartialTick();
        Vec3 cam=e.getCamera().getPosition();
        PoseStack pose=e.getPoseStack();
        Frustum frustum=e.getFrustum();
        for(LineChargeClientLine l:LINES.values()){
            if(now-l.fireTick<LineChargeGeometry.RELEASE_TICKS||l.a.length==0)continue;
            double head=l.head(now),front=l.front(now);
            // In flight until it reaches the verified end (a rope waiting on an unloaded chunk rests at that point).
            boolean flying=l.state==LineChargeLine.DEPLOYING&&head<l.probedTo-1e-6;
            double hop=flying?7*Math.sin(Math.PI*Math.min(1,head/LineChargeGeometry.RANGE)):0;
            double laid=hop>.5?Math.max(0,head-HANG):head;
            // Uncharged lead (kept after the blast) and the charged rope ahead of the detonation front.
            rope(l,pose,cam,frustum,0,Math.min(laid,LineChargeGeometry.CHARGE_START));
            if(laid>LineChargeGeometry.CHARGE_START)rope(l,pose,cam,frustum,Math.max(LineChargeGeometry.CHARGE_START,front),laid);
            if(front>=head)continue;
            Vec3 tip=new Vec3(l.x(head),l.ropeY(head)+hop+.15,l.z(head));
            if(hop>.5){Vec3 tail=new Vec3(l.x(laid),l.ropeY(laid)+.08,l.z(laid));segment(pose,cam,tail,tip,0,light(mc,tip));}
            if(tip.distanceToSqr(cam)<FAR*FAR)rocket(pose,cam,l,tip,hop,head,(float)((now-l.fireTick)/20f),flying,light(mc,tip));
        }
        BUFFERS.endBatch();
    }
    private static int light(Minecraft mc,Vec3 p){return LevelRenderer.getLightColor(mc.level,BlockPos.containing(p));}

    /** Rope from a0 to a1 along the laid path, in 16 m pieces with their own frustum boxes and distance steps. */
    private static void rope(LineChargeClientLine l,PoseStack pose,Vec3 cam,Frustum frustum,double a0,double a1){
        if(a1<=a0)return;
        var mc=Minecraft.getInstance();
        for(double p0=a0;p0<a1;){
            double p1=Math.min(a1,(Math.floor(p0/PIECE)+1)*PIECE);
            Vec3 s=new Vec3(l.x(p0),l.ropeY(p0),l.z(p0)),t=new Vec3(l.x(p1),l.ropeY(p1),l.z(p1));
            AABB box=new AABB(s,t).inflate(.5);
            double d=Math.sqrt(box.distanceToSqr(cam));
            if(d<FAR&&(frustum==null||frustum.isVisible(box))){
                double step=d<48?1:d<128?2:4;
                int light=light(mc,s.add(t).scale(.5));
                for(double a=p0;a<p1-1e-6;a+=step){
                    double b=Math.min(p1,a+step);
                    segment(pose,cam,new Vec3(l.x(a),l.ropeY(a)+.08,l.z(a)),new Vec3(l.x(b),l.ropeY(b)+.08,l.z(b)),a,light);
                }
            }
            p0=p1;
        }
    }
    /** One square-section rope span; v follows arc length (rope.png repeats every 2 m). */
    private static void segment(PoseStack pose,Vec3 cam,Vec3 from,Vec3 to,double arc,int light){
        Vec3 d=to.subtract(from);double len=d.length();
        if(len<1e-4)return;
        Vec3 t=d.scale(1/len);
        Vec3 side=t.cross(new Vec3(0,1,0));
        if(side.lengthSqr()<1e-6)side=new Vec3(1,0,0);
        side=side.normalize().scale(HALF);
        Vec3 up=side.cross(t).normalize().scale(HALF);
        VertexConsumer out=BUFFERS.getBuffer(RenderType.entityCutoutNoCull(ROPE));
        var last=pose.last();
        float v0=(float)(arc*.5),v1=(float)((arc+len)*.5);
        Vec3 a=from.subtract(cam),b=to.subtract(cam);
        Vec3[] corners={up.add(side),up.subtract(side),up.scale(-1).subtract(side),up.scale(-1).add(side)};
        for(int f=0;f<4;f++){
            Vec3 c0=corners[f],c1=corners[(f+1)%4],n=c0.add(c1).normalize();
            vertex(out,last,a.add(c0),0,v0,light,n);vertex(out,last,a.add(c1),1,v0,light,n);
            vertex(out,last,b.add(c1),1,v1,light,n);vertex(out,last,b.add(c0),0,v1,light,n);
        }
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose last,Vec3 p,float u,float v,int light,Vec3 n){
        out.vertex(last.pose(),(float)p.x,(float)p.y,(float)p.z).color(1f,1f,1f,1f).uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
            .normal(last.normal(),(float)n.x,(float)n.y,(float)n.z).endVertex();
    }
    private static void rocket(PoseStack pose,Vec3 cam,LineChargeClientLine l,Vec3 tip,double hop,double head,float seconds,boolean flying,int light){
        pose.pushPose();
        pose.translate(tip.x-cam.x,tip.y-cam.y,tip.z-cam.z);
        pose.mulPose(Axis.YP.rotation((float)Math.atan2(-l.dx,-l.dz)));
        // Climb / dive along the hop arc (nose -Z pitched about X).
        double slope=flying?7*Math.PI/LineChargeGeometry.RANGE*Math.cos(Math.PI*Math.min(1,head/LineChargeGeometry.RANGE)):0;
        pose.mulPose(Axis.XP.rotation((float)Math.atan(slope)));
        Ur77Model.rocket(pose,BUFFERS,light,OverlayTexture.NO_OVERLAY,flying?seconds:-1);
        pose.popPose();
    }
}
