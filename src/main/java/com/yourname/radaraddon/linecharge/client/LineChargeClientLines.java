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
    /** Square rope section half size, the culling piece length, draw distance. */
    private static final double HALF=.06,PIECE=16,FAR=400;
    /** Rocket body radius (a landed rocket lies on the ground). */
    private static final double ROCKET_R=.09;
    /** Frustum of the last rendered frame, for the blast's 16 m piece culling (render thread only). */
    private static Frustum lastFrustum;
    private LineChargeClientLines(){}
    static boolean visible(AABB box){return lastFrustum==null||lastFrustum.isVisible(box);}
    /** Still the shown record for its id (a removed or replaced line stops its sound). */
    static boolean live(LineChargeClientLine l){return LINES.get(l.id)==l;}

    static void sync(LineChargeSyncPacket m){
        if(m.remove){LINES.remove(m.id);return;}
        LineChargeClientLine l=LINES.computeIfAbsent(m.id,LineChargeClientLine::new);
        l.set(m.ox,m.oy,m.oz,m.dx,m.dz,m.a,m.y);
        l.fireTick=m.fireTick;l.detonateTick=m.detonateTick;l.fadeTick=m.fadeTick;l.state=m.state;l.probedTo=m.probedTo;l.end=m.end;l.climb=m.climb;
    }
    static void blast(LineChargeBlastPacket m){
        LineChargeClientLine l=LINES.computeIfAbsent(m.id,LineChargeClientLine::new);
        if(l.a.length==0){l.set(m.ox,m.oy,m.oz,m.dx,m.dz,m.a,m.y);l.end=m.end;l.probedTo=m.end;l.fireTick=m.detonateTick-LineChargeGeometry.DETONATE_TICKS;}
        l.detonateTick=m.detonateTick;
        if(l.state<LineChargeLine.DETONATING)l.state=LineChargeLine.DETONATING;
        LineChargeFx.start(m);
    }
    @SubscribeEvent public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e){LINES.clear();LineChargeFx.clear();LineChargeLaunchFx.clear();lastFrustum=null;}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel().isClientSide()){LINES.clear();LineChargeFx.clear();LineChargeLaunchFx.clear();}}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        LineChargeLaunchFx.tick(LINES.values());
        LineChargeFx.tick();
    }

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
            float alpha=l.alpha(now);
            if(alpha<=0)continue;
            double head=l.head(now),front=l.front(now);
            // In flight until it reaches the verified end (a rope waiting on an unloaded chunk rests at that point).
            boolean flying=l.state==LineChargeLine.DEPLOYING&&head<l.probedTo-1e-6;
            boolean air=l.state<=LineChargeLine.READY;   // paid-out rope still falling into place
            // Uncharged lead (kept after the blast) and the charged rope ahead of the detonation front.
            rope(l,pose,cam,frustum,0,Math.min(head,LineChargeGeometry.CHARGE_START),now,air,alpha);
            if(head>LineChargeGeometry.CHARGE_START)rope(l,pose,cam,frustum,Math.max(LineChargeGeometry.CHARGE_START,front),head,now,air,alpha);
            if(front>=head||alpha<1)continue;
            // The hose is tied to the rocket's tail: in flight on the display arc (from the exit, where it left the rails), landed on the rope's end.
            Vec3 tail=new Vec3(l.x(head),flying?l.rocketY(head):l.ropeY(head)+ROCKET_R,l.z(head));
            if(tail.distanceToSqr(cam)<FAR*FAR){
                double len=l.flight(),slope=flying?LineChargeGeometry.flightSlope(head,len,l.ropeY(len)-l.oy,l.climb):0;
                rocket(pose,cam,l,tail,slope,(float)((now-l.fireTick)/20f),flying,light(mc,tail));
            }
        }
        BUFFERS.endBatch();
    }
    private static int light(Minecraft mc,Vec3 p){return LevelRenderer.getLightColor(mc.level,BlockPos.containing(p));}

    /** Rope point at a: lying on the ground, or (air) where its fall has got to. */
    private static Vec3 at(LineChargeClientLine l,double a,double now,boolean air){
        double rest=l.ropeY(a)+HALF;
        return new Vec3(l.x(a),air?l.airY(a,now,rest):rest,l.z(a));
    }

    /**
     * Rope from a0 to a1 as one seamless square tube (UR77-2: each span used to be its own box, so every bend showed a
     * gap): consecutive rings share their corners, each ring square to the rope's local direction. 16 m pieces with
     * their own frustum boxes and distance steps.
     */
    private static void rope(LineChargeClientLine l,PoseStack pose,Vec3 cam,Frustum frustum,double a0,double a1,double now,boolean air,float alpha){
        if(a1<=a0)return;
        var mc=Minecraft.getInstance();
        VertexConsumer out=BUFFERS.getBuffer(alpha<1?RenderType.entityTranslucent(ROPE):RenderType.entityCutoutNoCull(ROPE));
        Vec3 side=new Vec3(-l.dz,0,l.dx).scale(HALF);
        for(double p0=a0;p0<a1;){
            double p1=Math.min(a1,(Math.floor(p0/PIECE)+1)*PIECE);
            Vec3 s=at(l,p0,now,air),t=at(l,p1,now,air),m=at(l,(p0+p1)/2,now,air);
            AABB box=new AABB(s,t).minmax(new AABB(m,m)).inflate(.5);
            double d=Math.sqrt(box.distanceToSqr(cam));
            if(d<FAR&&(frustum==null||frustum.isVisible(box))){
                double step=d<48?.5:d<128?2:4;
                int light=light(mc,m);
                Vec3 prev=at(l,Math.max(a0,p0-step),now,air),cur=s;
                Vec3[] ring=ring(prev,cur,at(l,Math.min(a1,p0+step),now,air),side);
                for(double a=p0;a<p1-1e-6;){
                    double b=Math.min(p1,a+step);
                    Vec3 next=at(l,b,now,air),after=at(l,Math.min(a1,b+step),now,air);
                    Vec3[] r2=ring(cur,next,after,side);
                    quads(out,pose.last(),cam,ring,r2,a,b,light,alpha);
                    ring=r2;cur=next;a=b;
                }
            }
            p0=p1;
        }
    }
    /** The four corners round p, square to the direction from before to after (side stays horizontal across the rope). */
    private static Vec3[] ring(Vec3 before,Vec3 p,Vec3 after,Vec3 side){
        Vec3 t=after.subtract(before);
        if(t.lengthSqr()<1e-10)t=new Vec3(-side.z,0,side.x);
        Vec3 up=t.cross(side);
        if(up.lengthSqr()<1e-12)up=new Vec3(0,1,0);
        up=up.normalize().scale(HALF);
        if(up.y<0)up=up.scale(-1);
        return new Vec3[]{p.add(up).add(side),p.add(up).subtract(side),p.subtract(up).subtract(side),p.subtract(up).add(side)};
    }
    /** Four faces between two rings; v follows arc length (rope.png repeats every 2 m). */
    private static void quads(VertexConsumer out,PoseStack.Pose last,Vec3 cam,Vec3[] r0,Vec3[] r1,double a,double b,int light,float alpha){
        float v0=(float)(a*.5),v1=(float)(b*.5);
        for(int f=0;f<4;f++){
            int g=(f+1)%4;
            Vec3 n=r0[f].add(r0[g]).add(r1[f]).add(r1[g]).scale(.25).subtract(r0[0].add(r0[2]).scale(.5));
            if(n.lengthSqr()<1e-12)n=new Vec3(0,1,0);
            n=n.normalize();
            vertex(out,last,r0[f].subtract(cam),0,v0,light,n,alpha);vertex(out,last,r0[g].subtract(cam),1,v0,light,n,alpha);
            vertex(out,last,r1[g].subtract(cam),1,v1,light,n,alpha);vertex(out,last,r1[f].subtract(cam),0,v1,light,n,alpha);
        }
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose last,Vec3 p,float u,float v,int light,Vec3 n,float alpha){
        out.vertex(last.pose(),(float)p.x,(float)p.y,(float)p.z).color(1f,1f,1f,alpha).uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
            .normal(last.normal(),(float)n.x,(float)n.y,(float)n.z).endVertex();
    }
    private static void rocket(PoseStack pose,Vec3 cam,LineChargeClientLine l,Vec3 tail,double slope,float seconds,boolean flying,int light){
        pose.pushPose();
        pose.translate(tail.x-cam.x,tail.y-cam.y,tail.z-cam.z);
        pose.mulPose(Axis.YP.rotation((float)Math.atan2(-l.dx,-l.dz)));
        // Nose along the arc: climbing, then over the top and down onto the landing point (nose -Z pitched about X).
        pose.mulPose(Axis.XP.rotation((float)Math.atan(slope)));
        pose.translate(0,0,-Ur77Model.tail());   // model origin is the rocket's middle; its tail sits on the hose's end
        Ur77Model.rocket(pose,BUFFERS,light,OverlayTexture.NO_OVERLAY,flying?seconds:-1);
        pose.popPose();
    }
}
