package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static com.yourname.radaraddon.client.ConventionalDebrisParticle.*;

/** Bounded, client-only cosmetic debris. Collisions emit material-specific children once. */
public final class ConventionalDebris {
    private static final int MAX=1024, PRIMARY_RESERVE=720;
    private static final List<ConventionalDebrisParticle> PARTICLES=new ArrayList<>(),PENDING=new ArrayList<>();
    private ConventionalDebris(){}
    public static void clear(){PARTICLES.clear();PENDING.clear();}
    public static boolean isEmpty(){return PARTICLES.isEmpty();}
    private static void add(ConventionalDebrisParticle p,boolean child){
        // Refuse new emission at the budget; never erase a visible settled fragment to make room.
        if(PARTICLES.size()+PENDING.size()<(child?MAX:PRIMARY_RESERVE))PENDING.add(p);
    }
    public static void spawn(ConventionalShockwaveBurst b,boolean minimal){
        Random random=new Random(b.seed());boolean water=b.medium()==ConventionalShockwaveBurst.WATER;
        if(water)return; // Surface water jets are emitted at their actual arrival time, below.
        int count=(int)(26+b.strength()*60);if(minimal)count/=2;
        for(int i=0;i<count;i++) {
            double a=random.nextDouble()*Math.PI*2,n=random.nextDouble(),n2=random.nextDouble();
            boolean ember=i%3!=0;
            double speed=ember?(58+b.power()*2)*( .65+n*.7):(9+b.power()*.42)*(.6+n);
            double elevation=ember?.035+n2*.45:.35+n2*.85;
            Vec3 at=b.origin().add(0,.18,0);
            Vec3 v=new Vec3(Math.cos(a)*speed,speed*elevation,Math.sin(a)*speed);
            double size=ember?.018+n*.022:.08+n*.13;
            add(new ConventionalDebrisParticle(at,v,ember?EMBER:CHUNK,size,
                    ember?200+n*80:240+n*100,n,.42f*b.light(),.37f*b.light(),.29f*b.light()),false);
        }
        PARTICLES.addAll(PENDING);PENDING.clear();
    }
    public static void water(ConventionalShockwaveBurst b,boolean minimal){
        if(!Double.isFinite(b.surfaceY()))return;
        Random random=new Random(b.seed());double depth=Math.max(0,b.surfaceY()-b.origin().y);
        double transmission=Math.exp(-depth/18);int count=(int)((50+b.strength()*85)*transmission);
        if(minimal)count/=2;
        for(int i=0;i<count;i++) {
            double angle=random.nextDouble()*Math.PI*2,n=random.nextDouble(),n2=random.nextDouble();
            double spread=(2+b.power()*.13)*Math.sqrt(n)*transmission;
            Vec3 at=new Vec3(b.origin().x+Math.cos(angle)*spread,b.surfaceY()+.1,b.origin().z+Math.sin(angle)*spread);
            double speed=(5+b.power()*.34)*(.45+n2)*transmission;
            Vec3 velocity=new Vec3(Math.cos(angle)*speed,(11+b.power()*.6)*(.5+n)*Math.sqrt(transmission),Math.sin(angle)*speed);
            add(new ConventionalDebrisParticle(at,velocity,DROP,.04+n2*.11,160+n*40,n,.66f,.85f,.94f),false);
        }
        PARTICLES.addAll(PENDING);PENDING.clear();
    }
    public static void tick(ClientLevel level){
        for(var p:PARTICLES){
            p.previous=p.pos;p.oldSpin=p.spin;p.age++;
            if(p.age>=p.end)continue;
            if(p.restTicks>0){
                p.restTicks++;
                Object ship=p.restShip==0?null:VsPhysics.shipById(level,p.restShip);
                if(p.restShip!=0){
                    Vec3 moved=ship==null?null:VsPhysics.pointToWorld(ship,p.localRest,false);
                    if(moved==null){p.retire(20);continue;}p.pos=moved;
                }
                if(p.restTicks%10==0&&p.support!=null){
                    var yard=VsPhysics.shipLevel(level,ship);
                    if(!yard.hasChunkAt(p.support)){p.retire(20);continue;}
                    if(yard.getBlockState(p.support).getCollisionShape(yard,p.support).isEmpty()){
                        p.restTicks=0;p.velocity=ship==null?Vec3.ZERO:VsPhysics.pointVelocity(ship,p.pos);
                    }
                }
                continue;
            }
            BlockPos here=BlockPos.containing(p.pos);
            if(!level.hasChunkAt(here)){p.retire(15);continue;}
            if(p.kind==FOAM){p.velocity=p.velocity.scale(.92);p.pos=p.pos.add(p.velocity.scale(.05));continue;}
            double gravity=p.kind==DUST?-1.5:p.kind==DROP?18:22;
            double drag=p.kind==DUST?.91:p.wet?.72:p.kind==EMBER||p.kind==SPARK?.965:.985;
            p.velocity=p.velocity.add(0,-gravity*.05,0).scale(drag);
            Vec3 target=p.pos.add(p.velocity.scale(.05));
            var hit=ConventionalDebrisCollision.trace(level,p.pos,target);
            if(hit!=null){
                double inward=p.velocity.dot(hit.normal());
                p.pos=hit.point().add(hit.normal().scale(.015+p.size*.4));p.hits++;
                if(!p.impactEmitted&&(p.kind==EMBER||p.kind==CHUNK)){
                    impact(p,hit,level);p.impactEmitted=true;
                }
                if(inward<0)p.velocity=p.velocity.subtract(hit.normal().scale(inward*1.28)).scale(.58);
                p.spinSpeed*=.5;
                if(p.kind==EMBER)p.heatTicks=Math.min(p.heatTicks,p.age+4);
                if(p.kind==SPARK)p.retire(7);
                if(p.kind==DUST||p.kind==DROP)p.retire(12);
                if(hit.normal().y>.45&&(p.velocity.lengthSqr()<5||p.hits>=3)){
                    p.restTicks=1;p.velocity=Vec3.ZERO;p.support=hit.block();p.restShip=hit.shipId();
                    if(p.restShip!=0)p.localRest=VsPhysics.pointToLocal(VsPhysics.shipById(level,p.restShip),p.pos,false);
                    if(p.kind==CHUNK||p.kind==WOOD)p.end=Math.max(p.end,p.age+120+60*p.seed);
                }
            }else p.pos=target;
            p.spin+=p.spinSpeed;
            // Droplets cross the real fluid surface; an impact leaves foam that fades independently.
            BlockPos at=BlockPos.containing(p.pos);
            if(level.hasChunkAt(at)&&level.getFluidState(at).is(FluidTags.WATER)){
                if(!p.wet){
                    p.wet=true;p.velocity=p.velocity.scale(.36);
                    if(p.kind==DROP){splash(p,level,at);p.retire(10);}
                    else if(p.kind==EMBER||p.kind==SPARK)p.retire(5);
                    else p.retire(45);
                }
            }
        }
        PARTICLES.removeIf(p->p.age>=p.end);
        PARTICLES.addAll(PENDING);PENDING.clear();
    }
    private static void impact(ConventionalDebrisParticle source,ConventionalDebrisHit h,ClientLevel level){
        var state=h.state();SoundType sound=state.getSoundType();
        boolean wood=state.is(BlockTags.PLANKS)||state.is(BlockTags.LOGS)||sound==SoundType.WOOD||sound==SoundType.BAMBOO_WOOD;
        boolean metal=sound==SoundType.METAL||sound==SoundType.ANVIL||sound==SoundType.COPPER||sound==SoundType.CHAIN;
        var yard=VsPhysics.shipLevel(level,h.shipId()==0?null:VsPhysics.shipById(level,h.shipId()));
        int color=state.getMapColor(yard,h.block()).col;
        float red=.18f+.72f*((color>>16)&255)/255f;
        float green=.18f+.72f*((color>>8)&255)/255f;
        float blue=.18f+.72f*(color&255)/255f;
        Random random=new Random(Double.doubleToLongBits(source.seed)^state.hashCode());
        int count=metal?7:5;
        for(int i=0;i<count;i++){
            Vec3 v=new Vec3(random.nextDouble()-.5,random.nextDouble()-.3,random.nextDouble()-.5);
            if(v.dot(h.normal())<0)v=v.scale(-1);
            v=v.add(h.normal().scale(.7)).scale(metal?8:wood?4:2);
            int kind=metal?SPARK:wood?WOOD:DUST;
            add(new ConventionalDebrisParticle(h.point().add(h.normal().scale(.06)),v,kind,
                    metal?.015:wood?.045:.13,metal?12+random.nextInt(10):wood?160+random.nextInt(80):35+random.nextInt(25),
                    random.nextDouble(),metal?1:red,metal?.68f:green,metal?.22f:blue),true);
        }
    }
    private static void splash(ConventionalDebrisParticle source,ClientLevel level,BlockPos pos){
        if(level.getFluidState(pos.above()).is(FluidTags.WATER))return;
        double surface=pos.getY()+level.getFluidState(pos).getHeight(level,pos)+.03;
        for(int i=0;i<2;i++){
            double a=source.seed*19+i*Math.PI;
            add(new ConventionalDebrisParticle(new Vec3(source.pos.x,surface,source.pos.z),
                    new Vec3(Math.cos(a),0,Math.sin(a)),FOAM,.16+source.size,42+source.seed*35,source.seed,.8f,.94f,1),true);
        }
    }
    public static void render(BufferBuilder out,Matrix4f mat,Vec3 camera,Vec3 right,Vec3 up,double partial,
            List<ConventionalShockwavePuff> puffs){
        for(var p:PARTICLES){
            Vec3 at=p.previous.lerp(p.pos,partial).subtract(camera);
            float fade=(float)(p.alpha(partial)*ConventionalShockwaveBurst.clamp((420-at.length())/80));
            if(fade<.002)continue;
            double t=(p.age+partial)/20,spin=p.oldSpin+(p.spin-p.oldSpin)*partial;
            if(p.kind==DUST){
                puffs.add(new ConventionalShockwavePuff(at,p.size*(1+t*3),p.size*(1+t*2),0,
                        p.red,p.green,p.blue,fade*.5f,(int)(p.seed*15)));continue;
            }
            if(p.kind==EMBER||p.kind==SPARK){
                double heat=ConventionalShockwaveBurst.smooth(((p.kind==EMBER?p.heatTicks:p.end)-p.age-partial)/10);
                Vec3 tail=at.subtract(p.velocity.scale(.012+.009*heat));
                ConventionalShockwaveMesh.stripe(out,mat,at,tail,right.scale(p.size),1,.43f,.07f,(float)(fade*heat));
                ConventionalShockwaveMesh.stripe(out,mat,at,tail,up.scale(p.size*.55),1,.83f,.39f,(float)(fade*heat));
                if(p.kind==EMBER)ConventionalShockwaveMesh.cube(out,mat,at,p.size,p.size*.5,p.size,
                        spin,p.restTicks>0?0:spin*.7,p.red,p.green,p.blue,(float)(fade*(1-heat)));
                continue;
            }
            if(p.kind==DROP){
                ConventionalShockwaveMesh.stripe(out,mat,at,at.subtract(p.velocity.scale(.035)),right.scale(p.size),
                        p.red,p.green,p.blue,fade*.8f);
            }
            double size=p.kind==FOAM?p.size*(1+t*.9):p.size;
            ConventionalShockwaveMesh.cube(out,mat,at,size,p.kind==FOAM?.012:p.kind==WOOD?size*.3:size*.6,size,
                    p.kind==FOAM?0:spin,p.restTicks>0||p.kind==FOAM?0:spin*.7,p.red,p.green,p.blue,fade);
        }
    }
}
