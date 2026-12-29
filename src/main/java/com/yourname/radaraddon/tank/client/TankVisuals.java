package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.tank.TankAmmoKind;
import com.yourname.radaraddon.tank.TankEffects;
import com.yourname.radaraddon.tank.TankGunSpec;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** Camera-relative transient geometry. No dummy projectile entities, no chunk tickets. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class TankVisuals {
    private static final int LIMIT=192;
    private static final ArrayList<TankEffects> events=new ArrayList<>();
    private static final ArrayList<Pulse> pulses=new ArrayList<>();
    private static final ImmediateMeshGuard MESH=ImmediateMeshGuard.worldGlow("tank.flash",131072);
    private static final TankVisuals DRAW=new TankVisuals();
    private static ClientLevel world;
    private boolean lit;
    private Matrix4f matrix;
    private VertexConsumer out;
    private Vec3 eye,right,up;

    private static final class Pulse {
        final long born;
        final int life;
        final Vec3 soil;
        final int tint;
        double first=-1;
        Pulse(TankEffects e,boolean nearby) {
            born=world.getGameTime();
            life=switch(e.event()) {
                case "fire" -> 70;
                case "vent" -> 80;
                case "trace" -> 2;
                default -> 9;
            };
            Vec3 hit=null;
            int color=0x947453;
            if (nearby && e.event().equals("fire")) {
                var p=e.position();
                var ray=world.clip(new ClipContext(p,p.add(0,-6,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,Minecraft.getInstance().player));
                if(ray.getType()==HitResult.Type.BLOCK) {
                    hit=ray.getLocation().add(0,.06,0);
                    var state=world.getBlockState(ray.getBlockPos());
                    if(state.is(Blocks.SAND)) color=0xdec698;
                    if(state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK)) color=0xe7eef7;
                    if(!state.getFluidState().isEmpty()) color=0xbcd5de;
                }
            }
            soil=hit;
            tint=color;
        }
    }

    private static void clear() { world=null; events.clear(); pulses.clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) { if(world==e.getLevel()) { clear(); TankFlashLight.release(); } }

    public static void receive(TankEffects e) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null) return;
        if(world!=mc.level) { clear(); world=mc.level; }
        Vec3 at=e.position();
        double d=mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        if(!Double.isFinite(d) || !Double.isFinite(e.dir().lengthSqr())) return;
        if(!e.event().equals("trace")) TankAudio.receive(e,d);
        switch(e.event()) {
            case "fire" -> {
                if (d>400) return;
                int c=e.caliber();
                double near=c==105?12:c==120?16:18, far=c==105?42:c==120?56:60;
                if(d<far) ClientRecoilHandler.triggerScreenShake((float)((c==105?.85:c==120?1.15:1.25)
                        *Math.min(1,(far-d)/(far-near))),c==105?5:c==120?7:8);
                ConventionalShockwave.spawn(at.x,at.y,at.z,c==105?2:3);
            }
            case "trace","impact","bounce","vent" -> { if(d>520) return; }
            default -> { return; }
        }
        if(events.size()>=LIMIT) {
            int index=0;
            while(index<LIMIT-1 && !events.get(index).event().equals("trace")) index++;
            if(index==LIMIT-1 && e.event().equals("trace")) return;
            events.remove(index);
            pulses.remove(index);
        }
        events.add(e);
        pulses.add(new Pulse(e,d<170));
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || world==null) return;
        var mc=Minecraft.getInstance();
        if(world!=mc.level) { clear(); return; }
        if(mc.isPaused()) return;
        long now=world.getGameTime();
        int smoke=32;
        for(int i=pulses.size()-1;i>=0;i--) {
            Pulse p=pulses.get(i);
            var e=events.get(i);
            long age=now-p.born;
            if(age>p.life && (p.first>=0 || age>p.life+10)) {
                events.remove(i); pulses.remove(i); continue;
            }
            if(smoke<=0 || !world.hasChunkAt(BlockPos.containing(e.position()))) continue;
            Vec3 at=e.position();
            if(e.event().equals("fire") && age>=16 && (age&1)==0) {
                world.addParticle(ParticleTypes.LARGE_SMOKE,at.x,at.y,at.z,.034,.042,.011);
                smoke--;
            } else if(e.event().equals("vent")) {
                world.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,at.x,at.y,at.z,.01,.25,.012);
                smoke--;
            } else if(e.event().equals("trace") && e.kind()==TankAmmoKind.ATGM && age==1) {
                world.addParticle(ParticleTypes.SMOKE,at.x,at.y,at.z,0,.01,0);
                smoke--;
            }
        }
    }

    @SubscribeEvent public static void frame(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || events.isEmpty()
                || world!=Minecraft.getInstance().level || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        if(!MESH.tryEnter()) return;
        try(WorldRenderState ignored=new WorldRenderState(false)) {
            DRAW.matrix=e.getPoseStack().last().pose();
            DRAW.eye=e.getCamera().getPosition();
            DRAW.right=new Vec3(e.getCamera().getLeftVector()).scale(-1);
            DRAW.up=new Vec3(e.getCamera().getUpVector());
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            double time=world.getGameTime()+e.getPartialTick();
            DRAW.lit=false;
            boolean attempted=false;
            for(int i=0;i<events.size();i++) {
                Pulse pulse=pulses.get(i);
                if(pulse.first<0) pulse.first=time;
                double age=time-pulse.first;
                TankEffects fx=events.get(i);
                if(!fx.event().equals("fire") || age>=3 || fx.position().distanceToSqr(DRAW.eye)>128*128) continue;
                if(!attempted) {
                    DRAW.lit=TankFlashLight.capture(e);
                    attempted=true;
                }
                if(!DRAW.lit) break;
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE);
                TankFlashLight.illuminate(fx.position().subtract(DRAW.eye),(float)(1-age/3));
            }
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            for(int pass=0;pass<2;pass++) {
                if(pass==0) RenderSystem.defaultBlendFunc();
                else RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE);
                DRAW.out=MESH.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
                for(int i=0;i<events.size();i++) {
                    Pulse p=pulses.get(i);
                    if(p.first<0) p.first=time;
                    DRAW.draw(events.get(i),p,Math.max(0,time-p.first),pass==1);
                }
                MESH.drawIfBuilding();
            }
        } finally { MESH.discardQuiet(); MESH.exit(); }
    }

    private void draw(TankEffects e,Pulse p,double age,boolean glow) {
        var spec=TankGunSpec.of(e.caliber());
        Vec3 axis=e.dir(),at=e.position().subtract(eye);
        if(e.event().equals("trace")) {
            if(!glow || age>2) return;
            Vec3 end=at.add(axis.scale(Math.min(1,.4+age*.6)));
            Vec3 begin=end.subtract(axis.normalize().scale(Math.min(at.distanceTo(end),spec.tracerLength())));
            beam(begin,end,spec.tracerWidth(),0xff9c44,.52*(1-age*.48));
            beam(begin,end,spec.tracerWidth()*.38,0xfff3dc,1-age*.48);
            return;
        }
        if(e.event().equals("vent")) {
            if(!glow) return;
            for(int i=0;i<6;i++) {
                double f=((age+i*1.4)%8)/8;
                disc(at.add(axis.scale(6*f)),1.7-f,0xff6114,.94-f*.55);
            }
            return;
        }
        if(!e.event().equals("fire")) {
            if(!glow || age>9) return;
            boolean jet=e.kind()==TankAmmoKind.HEATFS;
            boolean blast=e.event().equals("impact") && e.kind()!=TankAmmoKind.APFSDS;
            if(blast) disc(at,2.1+age*.22,0xff620f,Math.max(0,1-age*.23));
            if(jet) beam(at,at.add(axis.scale(5)),.34,0xffe890,1-age*.17);
            for(int i=0;i<36;i++) {
                double r=.18+.68*((i*11)%17)/17;
                Vec3 v=new Vec3(Math.sin(i*13.2),Math.cos(i*7.14)+.4,Math.sin(i*9.9))
                        .add(axis.scale(i%3==0?1.3:-.8)).scale(r);
                Vec3 end=at.add(v.scale(.6+age)).add(0,-age*age*.038,0);
                beam(end.subtract(v.scale(.9)),end,.043,i%3==0?0xfffadc:0xff932c,1-age/9);
            }
            return;
        }
        if(!glow) {
            if(age>=16 && age<70) {
                // Retain a short streamer even when vanilla particle budgets cull individual puffs.
                for(int i=0;i<10;i++) {
                    double t=(age+i*1.6)%16;
                    if(t>age-16) continue;
                    double wind=t*(.022+.012*Math.sin(e.position().z+age*.23));
                    Vec3 puf=at.add(axis.scale(.1+t*.053)).add(wind,t*(.07+.004*t),.018*t);
                    disc(puf,.21+.046*t,0x363638,.42*(1-t/17)*Math.min(1,(70-age)/12));
                }
            }
            if(p.soil!=null && age<18) {
                Vec3 ground=p.soil.subtract(eye);
                double radius=spec.dustWaveRadius()*(1-Math.exp(-(.75+age)*.24));
                for(int i=0;i<44;i++) {
                    double a=i*2.4,r=radius*(.88+.12*Math.sin(i*4.11));
                    disc(ground.add(r*Math.cos(a),.32+age*(.05+.028*Math.sin(i*31)),r*Math.sin(a)),
                            .89+.065*age+.25*Math.sin(i*55),p.tint,.62*(1-age/18));
                }
            }
            if(age<10 && e.kind()==TankAmmoKind.APFSDS) {
                Vec3 u=axis.cross(new Vec3(0,1,0)).normalize(), v=axis.cross(u);
                for(int i=0;i<3;i++) {
                    double a=i*Math.PI*2/3;
                    Vec3 radial=u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
                    Vec3 center=at.add(axis.scale(5+age*1.17)).add(radial.scale(.91+age*.50)).add(0,-age*age*.033,0);
                    Vec3 tilt=axis.scale(Math.cos(age)).add(radial.scale(Math.sin(age)));
                    beam(center.subtract(tilt.scale(.52)),center.add(tilt.scale(.52)),.36,0x393d39,1-age*.07);
                    beam(center,center.add(tilt.scale(.46)),.12,0xc4c499,1-age*.07);
                }
            }
            return;
        }
        if(age>3) return;
        double fade=1-age/3, r=spec.fireballDiameter()*.5;
        Vec3 core=at.add(axis.scale(r*.83));
        disc(core,r*1.8,0xff6512,fade*.7);
        for(int i=0;i<17;i++) {
            double a=i*2.4;
            Vec3 edge=core.add(right.scale(Math.cos(a)*r*.72)).add(up.scale(Math.sin(a)*r*.72));
            disc(edge,r*(.45+.22*Math.sin(i*19.3)),0xff570a,fade*.84);
        }
        disc(core,r,0xfffff2,fade);
        disc(core,r*.76,0xfffff2,fade);
        for(int i=0;i<24;i++) {
            double f=i/24.;
            Vec3 axial=at.add(axis.scale(spec.spearLength()*f));
            disc(axial,r*(.60-.45*f),0xff7614,fade*(.70-.33*f));
            disc(axial,r*(.28-.20*f),0xfff5bb,fade*(1-f*.61));
        }
        if(!lit && p.soil!=null) {
            Vec3 center=p.soil.subtract(eye);
            for(int i=0;i<32;i++) {
                double a=i*Math.PI/16,b=a+Math.PI/16;
                point(center,0xffab4c,fade*.87);
                point(center.add(15*Math.cos(a),0,15*Math.sin(a)),0xffac56,0);
                point(center.add(15*Math.cos(b),0,15*Math.sin(b)),0xffac56,0);
            }
        }
    }

    private void disc(Vec3 center,double r,int rgb,double alpha) {
        if(alpha<=0) return;
        Vec3 prev=center.add(right.scale(r));
        for(int i=1;i<=14;i++) {
            double a=i*Math.PI/7;
            Vec3 next=center.add(right.scale(Math.cos(a)*r)).add(up.scale(Math.sin(a)*r));
            point(center,rgb,alpha); point(prev,rgb,0); point(next,rgb,0);
            prev=next;
        }
    }
    private void beam(Vec3 a,Vec3 b,double width,int rgb,double alpha) {
        if(alpha<=0) return;
        Vec3 edge=a.cross(b).normalize().scale(.5*width);
        point(a.add(edge),rgb,alpha*.3); point(a.subtract(edge),rgb,alpha*.3); point(b.add(edge),rgb,alpha);
        point(b.add(edge),rgb,alpha); point(a.subtract(edge),rgb,alpha*.3); point(b.subtract(edge),rgb,alpha);
    }
    private void point(Vec3 p,int rgb,double alpha) {
        out.vertex(matrix,(float)p.x,(float)p.y,(float)p.z).color(rgb>>16,(rgb>>8)&255,rgb&255,(int)(255*alpha)).endVertex();
    }
}
