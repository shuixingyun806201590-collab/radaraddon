package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.cannon.BlastProfile;
import com.yourname.radaraddon.cannon.CannonShake;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.tank.TankAmmoKind;
import com.yourname.radaraddon.tank.TankEffects;
import com.yourname.radaraddon.tank.TankGunSpec;
import java.util.ArrayList;
import static com.yourname.radaraddon.tank.client.TankPlume.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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

/** Camera-relative transient geometry. No dummy projectile entities, no chunk tickets. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class TankVisuals {
    private static final int LIMIT=192;
    private static final ArrayList<TankEffects> events=new ArrayList<>();
    private static final ArrayList<Pulse> pulses=new ArrayList<>();
    private static final ImmediateMeshGuard MESH=ImmediateMeshGuard.worldGlow("tank.flash",131072);
    private static final TankPlumeBatch BATCH=new TankPlumeBatch();
    private static ClientLevel world;

    private static boolean explosive(TankEffects e) {
        return e.event().equals("impact") && e.kind()!=null && e.kind().explosionFlash();
    }

    private static final class Pulse {
        final long born;
        final int life;
        final Vec3 soil;
        final int tint;
        double first=-1;
        final int seed;
        boolean mark;
        Vec3 normal;
        double floor=-16;
        Pulse(TankEffects e,boolean nearby) {
            born=world.getGameTime();
            seed=(int)(born*43+e.position().hashCode());
            if(e.event().equals("impact") || e.event().equals("bounce")) {
                normal=e.dir().normalize().scale(e.event().equals("impact")?-1:1);
                Vec3 pos=e.position();
                if(nearby && world.hasChunkAt(BlockPos.containing(pos))) {
                    var wall=clip(pos.add(normal.scale(.25)),pos.subtract(normal.scale(.1)));
                    if(wall.getType()==HitResult.Type.BLOCK && wall.getLocation().distanceToSqr(pos)<.003) {
                        mark=true;
                        normal=Vec3.atLowerCornerOf(wall.getDirection().getNormal());
                    }
                    Vec3 origin=pos.add(normal.scale(.045));
                    var earth=clip(origin,origin.add(0,-12,0));
                    if(earth.getType()==HitResult.Type.BLOCK) floor=Math.min(0,earth.getLocation().y-origin.y);
                }
            }
            life=switch(e.event()) {
                case "fire" -> (int)SMOKE_TICKS;
                case "vent" -> 80;
                case "trace" -> 2;
                case "impact" -> explosive(e) ? BlastProfile.of(e.caliber()).smokeTicks : 30;
                default -> 30;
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

    private static net.minecraft.world.phys.BlockHitResult clip(Vec3 a,Vec3 b) {
        return world.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,Minecraft.getInstance().player));
    }

    private static void clear() { world=null; events.clear(); pulses.clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) { if(world==e.getLevel()) { clear(); BATCH.close(); TankFlashLight.release(); } }

    public static void receive(TankEffects e) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null) return;
        if(world!=mc.level) { clear(); world=mc.level; }
        Vec3 at=e.position();
        double d=mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        if(!Double.isFinite(d) || !Double.isFinite(e.dir().lengthSqr())) return;
        if(d < 192 && !e.event().equals("vent"))
            com.yourname.radaraddon.weather.client.WonderAtmosphereClient.combat();
        if(!e.event().equals("trace")) TankAudio.receive(e,d);
        if(explosive(e)) {
            var fx=BlastProfile.of(e.caliber());
            ClientRecoilHandler.cannonPulse(world,CannonShake.delay(d),fx.shakeTicks,fx.pulse(d));
        }
        switch(e.event()) {
            case "fire" -> {
                if (d>400) return;
                int c=e.caliber();
                double near=c==105?12:c==120?16:18, far=c==105?42:c==120?56:60;
                if(d<far) ClientRecoilHandler.triggerScreenShake((float)((c==105?.85:c==120?1.15:1.25)
                        *Math.min(1,(far-d)/(far-near))),c==105?5:c==120?7:8);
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
            if(e.event().equals("vent")) {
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
        int oldTexture=RenderSystem.getShaderTexture(0);
        try(WorldRenderState ignored=new WorldRenderState(false)) {
            Vec3 eye=e.getCamera().getPosition();
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            double time=world.getGameTime()+e.getPartialTick();
            boolean captured=false,attempted=false;
            for(int i=0;i<events.size();i++) {
                Pulse p=pulses.get(i);
                if(p.first<0) p.first=time;
                double age=Math.max(0,time-p.first);
                TankEffects fx=events.get(i);
                if(!fx.event().equals("fire") || age>=FLASH_TICKS || fx.position().distanceToSqr(eye)>128*128) continue;
                if(!attempted) {
                    captured=TankFlashLight.capture(e);
                    attempted=true;
                }
                if(captured) {
                    double r=TankGunSpec.of(fx.caliber()).fireballDiameter()*.5;
                    TankFlashLight.illuminate(fx.position().subtract(eye).add(fx.dir().scale(bellCenter(r))),
                            (float)(1-smooth(age/FLASH_TICKS)));
                }
            }
            if(captured) TankFlashLight.flush();
            BATCH.begin(MESH,e.getPoseStack().last().pose());
            for(int i=0;i<events.size();i++) {
                Pulse p=pulses.get(i);
                draw(events.get(i),p,eye,Math.max(0,time-p.first));
            }
            MESH.drawIfBuilding();
        } finally {
            RenderSystem.setShaderTexture(0,oldTexture);
            MESH.discardQuiet();
            MESH.exit();
        }
    }

    private static void draw(TankEffects e,Pulse p,Vec3 eye,double age) {
        var spec=TankGunSpec.of(e.caliber());
        Vec3 axis=e.dir(),at=e.position().subtract(eye);
        if(e.event().equals("trace")) {
            trace(at,axis,age,spec,p.seed);
        } else if(e.event().equals("vent")) {
            for(int i=0;i<6;i++) {
                double f=((age+i*1.4)%8)/8;
                BATCH.puff(FLAME,at.add(axis.scale(6*f)),1.7-f,age*.15+i,0xffffff,.82-f*.55);
            }
        } else if(e.event().equals("fire")) {
            if(p.soil!=null && age<18) dust(p,eye,age,spec);
            double r=spec.fireballDiameter()*.5;
            plume(at,axis,r,age,p.seed);
            if(age<FLASH_TICKS) flash(at,axis,r,age,spec,p.soil==null ? r*2 : e.position().y-p.soil.y);
            if(age<14 && e.kind()==TankAmmoKind.APFSDS) petals(at,axis,age,p.seed);
        } else {
            impact(e,p,at,age);
        }
    }

    private static void dust(Pulse p,Vec3 eye,double age,TankGunSpec spec) {
        Vec3 ground=p.soil.subtract(eye);
        double radius=spec.dustWaveRadius()*(1-Math.exp(-(.75+age)*.24));
        for(int i=0;i<40;i++) {
            double a=i*2.4,r=radius*(.89+.11*Math.sin(i*4.11));
            BATCH.puff(SMOKE,ground.add(r*Math.cos(a),.32+age*(.05+.028*Math.sin(i*31)),r*Math.sin(a)),
                    .85+.059*age+.25*Math.sin(i*55),a+age*.07,p.tint,.47*(1-age/18));
        }
    }

    private static void plume(Vec3 at,Vec3 axis,double r,double age,int seed) {
        if(age>=SMOKE_TICKS) return;
        // Gunpowder rolls out from the bore, then lifts and shears sideways.
        Vec3 side=TankPlumeBatch.across(axis),up=axis.cross(side);
        double bloom=1-Math.exp(-.32*age), fade=1-smooth((age-6)/(SMOKE_TICKS-6));
        Vec3 wind=new Vec3(.026*age,.031*age+.00093*age*age,.012*age);
        int count=at.lengthSqr()>160*160?6:15;
        for(int i=0;i<count;i++) {
            double f=noise(seed+17*i),w=noise(seed+7*i+1),a=i*2.4+age*(.026-.05*f);
            double offset=(.51+.48*w)*r*(.92-.50*bloom+.01*age);
            double radius=r*(.35+.24*f+.25*bloom)+age*.022;
            double axial=r*(.64+.61*f)+bloom*(.25+1.45*w)+.024*age;
            Vec3 c=at.add(axis.scale(Math.max(radius+.02,axial))).add(wind)
                    .add(side.scale(Math.cos(a)*offset)).add(up.scale(Math.sin(a)*offset));
            int color=tint(0x3a3431,0xb9b2a4,.17+.37*w+age*.012);
            BATCH.puff(SMOKE,c,radius,a+age*(.04+.09*w),color,(.68-.19*f)*fade);
        }
        double root=.24+r*(.09+.22*bloom);
        BATCH.puff(SMOKE,at.add(axis.scale(root)).add(wind.scale(.54)),root,age*.2,0x393431,.91*fade);
    }

    private static void flash(Vec3 at,Vec3 axis,double r,double age,TankGunSpec spec,double clearance) {
        // Axial sheet is bounded by the muzzle plane. End-on, rotate it towards a transverse cap.
        double fade=CORE_OPACITY*(1-smooth(age/FLASH_TICKS));
        Vec3 center=at.add(axis.scale(bellCenter(r)));
        Vec3 eyeRay=center.normalize();
        Vec3 across=axis.cross(eyeRay);
        Vec3 vertical=across.lengthSqr()<1e-8?TankPlumeBatch.across(axis):across.normalize();
        Vec3 horizontal=eyeRay.cross(vertical).normalize();
        double alignment=Math.abs(axis.dot(eyeRay));
        double width=bellHalfWidth(r,alignment);
        double front=smooth((alignment-.50)/.41);
        if(age<JET_TICKS) {
            Vec3 tail=at.add(axis.scale(.85*r));
            BATCH.taper(JET,tail,at.add(axis.scale(spec.spearLength())),r*.65,0,0xffffff,CORE_OPACITY*.96*(1-smooth(age/JET_TICKS)));
        }
        double room=clearance+axis.y*bellCenter(r);
        double lower=Math.max(.18,Math.min(r*1.10,room/Math.max(.01,Math.abs(vertical.y))));
        BATCH.bell(center,horizontal.scale(width),vertical,r*1.10,lower,fade*(1-front));
        BATCH.panel(FLAME,center,horizontal.scale(width),vertical.scale(r*1.10),0xffffff,fade*front);
        // Narrow soot collar begins just beyond the bore. Do not spread the flash back over the barrel.
        double throat=.19*r;
        BATCH.puff(SMOKE,at.subtract(axis.scale(spec.recoil((float)age)*.43)),.25*r,.81-age*.34,0x1e1c1b,.94-age*.17);
        BATCH.puff(SMOKE,at.add(axis.scale(throat+.02)),throat,.37+age*.15,0x292825,.96-age*.16);
    }

    private static void petals(Vec3 at,Vec3 axis,double age,int seed) {
        Vec3 u=TankPlumeBatch.across(axis),v=axis.cross(u);
        for(int i=0;i<3;i++) {
            double a=i*(2*Math.PI/3)+noise(seed)*2*Math.PI;
            Vec3 radial=u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
            Vec3 center=at.add(axis.scale(1.35+age*(1.03+.22*noise(seed+i))))
                    .add(radial.scale(.32+age*.295)).add(0,-age*age*.032,0);
            BATCH.petal(center,axis,radial,age+.4,seed+i*17,1-smooth((age-7)/7));
        }
    }
    private static void trace(Vec3 at,Vec3 delta,double age,TankGunSpec spec,int seed) {
        if(age>=2 || delta.lengthSqr()<.0025) return;
        Vec3 axis=delta.normalize(), side=TankPlumeBatch.across(axis),up=axis.cross(side);
        double traveled=delta.length()*Math.min(1,.55+.38*age);
        double fade=1-smooth((age-1)/1.);
        Vec3 tip=at.add(axis.scale(traveled));
        // The profile dimensions describe the turbulent wake. Only the moving tip is luminous.
        double length=Math.min(traveled*.85,glintLength(spec.caliber()));
        BATCH.needle(tip.subtract(axis.scale(length)),tip,NEEDLE_WIDTH,0xfffbe0,0xff8544,fade);
        double wake=Math.min(traveled*.92,spec.tracerLength())-length;
        if(wake>.35) {
            Vec3 start=tip.subtract(axis.scale(length));
            Vec3 drift=side.scale((noise(seed)-.5)*.045).add(up.scale(.018));
            BATCH.taper(AIR,start.subtract(axis.scale(wake)).add(drift),start,.006,.021,0xe1e4e5,WAKE_OPACITY*fade);
        }
    }

    private static void penetration(Pulse p,Vec3 base,Vec3 normal,Vec3 u,Vec3 v,double age) {
        if(p.mark) BATCH.contact(base,normal,SCAR_DIAMETER*.5,1-smooth((age-16)/14),false);
        if(age>=19) return;
        double spray=1-Math.exp(-.72*(age+1.1));
        for(int i=0;i<6;i++) {
            double f=noise(p.seed+i), a=i*2.4;
            Vec3 c=base.add(normal.scale((.62+.48*f)*spray)).add(0,.036*age,0)
                    .add(u.scale(Math.cos(a)*.31*spray)).add(v.scale(Math.sin(a)*.31*spray));
            BATCH.puff(SMOKE,c,.24+.19*f+.031*age,a+age*.14,0xf1f0ed,.68*(1-smooth(age/12)));
        }
        BATCH.contact(base.add(normal.scale(.04)),normal,CONTACT_DIAMETER*.5,contactOpacity(age),true);
        for(int i=0;i<DART_STREAKS;i++) {
            int k=p.seed+31*i;
            double rnd=noise(k), t=age+.72+.82*noise(k+1);
            double phase=age/(9+8*rnd), fade=1-smooth(phase);
            if(fade<.01) continue;
            double angle=(i+.65*noise(k+2))*2*Math.PI/DART_STREAKS;
            double spread=.52+.93*noise(k+3);
            Vec3 velocity=u.scale(Math.cos(angle)*spread).add(v.scale(Math.sin(angle)*spread))
                    .add(normal.scale(.61+.63*rnd));
            // Differentiate the same damped trajectory after any floor rebound.
            Vec3 tip=spark(base,velocity,t,p.floor);
            Vec3 instantaneous=spark(base,velocity,t+.001,p.floor).subtract(tip).scale(1000);
            double speed=instantaneous.length();
            if(speed<.075) continue;
            double width=streakWidth(k+4);
            Vec3 tail=tip.subtract(instantaneous.scale(streakLength(speed,width)/speed));
            if(instantaneous.y>0 && tail.y<base.y+p.floor) {
                Vec3 lift=instantaneous.scale((base.y+p.floor-tail.y)/instantaneous.y);
                tail=tail.add(lift);
                tip=tip.add(lift);
            }
            BATCH.needle(tail,tip,width,streakColor(phase),streakColor(phase+.115),fade);
        }
    }

    private static void detonation(TankEffects e,Pulse p,Vec3 at,Vec3 base,double age,BlastProfile fx) {
        double r=fx.radius, t=age/fx.smokeTicks;
        if(t>=1) return;
        double phase=p.seed*.0001;
        // Dust travels along the surface. Air detonations have no ground ring.
        if(p.floor>=-2 && age<21) {
            Vec3 ground=base.add(0,p.floor+.04,0);
            double wave=clamp((age+.6)/7);
            double front=r*(1-Math.pow(1-wave,3));
            if(wave<1) BATCH.pressure(ground,front,.39*(1-wave*wave));
            for(int i=0;i<18;i++) {
                double rnd=noise(p.seed+73*i), a=phase+i*2.4;
                double spread=front*(.76+.28*rnd)+age*.033;
                Vec3 swirl=ground.add(spread*Math.cos(a),age*(.034+.027*rnd),spread*Math.sin(a));
                BATCH.puff(SMOKE,swirl,r*(.19+.11*rnd+.012*age),a+age*.11,0xc2a886,.73*(1-age/21));
            }
        }
        Vec3 focus=base.add(p.normal.scale(.29*r));
        double smokeR=.5*fx.smokeDiameter;
        double lift=1-Math.exp(-age*.052);
        for(int i=0;i<9;i++) {
            double rnd=noise(p.seed+37*i), a=phase+i*2.4+age*(.018+.023*rnd);
            double h=i/8., w=(.13+.28*rnd)*smokeR*lift;
            Vec3 pos=focus.add(Math.cos(a)*w,smokeR*(h*2.92+.16)*lift,Math.sin(a)*w);
            double opacity=(.52+.44*rnd)*smooth(age*.28)*(1-smooth(t));
            BATCH.puff(SMOKE,pos,smokeR*(.45+.43*h+.17*rnd)*(.53+.69*lift),
                    a+age*.037,tint(0x272524,0x868481,.22*rnd+.78*t),opacity);
        }
        if(age<fx.flashTicks) {
            double u=age/fx.flashTicks;
            double radius=r*(1-.36*Math.pow(1-u,4));
            BATCH.puff(FLAME,focus,radius,phase+.29*u,0xffffff,1-u*u);
            for(int i=0;i<4;i++) {
                double a=phase+i*2.4, f=noise(p.seed+13*i);
                Vec3 lobe=focus.add(radius*.46*Math.cos(a),radius*f*.39,radius*.46*Math.sin(a));
                BATCH.puff(FLAME,lobe,radius*(.41+.12*f),a-u*.27,0xffe4c6,.79*(1-u*u));
            }
            if(e.kind()==TankAmmoKind.HEATFS)
                BATCH.taper(JET,at,at.add(e.dir().scale(1.65*r)),.096*r,0,0xffda91,.93*(1-u));
        }
    }

    private static void impact(TankEffects e,Pulse p,Vec3 at,double age) {
        BlastProfile fx=explosive(e) ? BlastProfile.of(e.caliber()) : null;
        Vec3 normal=p.normal;
        Vec3 base=at.add(normal.scale(.045));
        if(fx!=null) detonation(e,p,at,base,age,fx);
        Vec3 u=TankPlumeBatch.across(normal),v=normal.cross(u);
        if(e.kind()==TankAmmoKind.APFSDS && e.event().equals("impact")) {
            penetration(p,base,normal,u,v,age);
            return;
        }
        if(fx==null && p.mark && age<30)
            BATCH.panel(SOOT,base,u.scale(.17),v.scale(.15),0x1c1917,1-smooth((age-16)/14));
        if(age>=19) return;
        if(fx==null) {
            Vec3 cloud=base.add(normal.scale(.12+age*.052)).add(0,age*.052,0);
            for(int i=0;i<5;i++) {
                double f=noise(p.seed+i), a=i*2.4;
                Vec3 c=cloud.add(u.scale(Math.cos(a)*(.13+.035*age))).add(v.scale(Math.sin(a)*(.1+.023*age)));
                BATCH.puff(SMOKE,c,.31+age*.048+f*.28,a+age*.14,0xe1ded4,.74*(1-age/19));
            }
        }
        int count=fx==null ? SPARKS : fx.sparks;
        for(int i=0;i<count;i++) {
            int k=p.seed+31*i;
            double rnd=noise(k), t=age+.35+noise(k+1)*1.08;
            double fade=1-smooth(t/(10+8*rnd));
            if(fade<.01) continue;
            double a=noise(k+2)*2*Math.PI, scatter=.19+.69*noise(k+3);
            Vec3 velocity=u.scale(Math.cos(a)*scatter).add(v.scale(Math.sin(a)*scatter))
                    .add(normal.scale(.12+.44*rnd)).add(0,.16,0);
            if(fx!=null) velocity=velocity.scale(fx.speed);
            Vec3 end=spark(base,velocity,t,p.floor);
            Vec3 start=spark(base,velocity,t-.07-.13*noise(k+4),p.floor);
            int color=tint(0xd25216,0xffefb2,fade*(.42+.58*noise(k+5)));
            BATCH.taper(STREAK,start,end,.009,.035,color,fade);
            BATCH.puff(FLAME,end,.031+.018*rnd,a,color,fade);
        }
    }

    private static Vec3 spark(Vec3 origin,Vec3 velocity,double time,double floor) {
        double drag=(1-Math.exp(-time*.088))/.088;
        return origin.add(velocity.x*drag,sparkHeight(time,velocity.y,floor),velocity.z*drag);
    }
}
