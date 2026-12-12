package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.client.perf.ClientVisualBudget;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Bounded cosmetic orange streaks only. No dust, solid debris, wood chips or water particles. */
public final class ConventionalDebris {
    private static final List<ConventionalDebrisParticle> PARTICLES=new ArrayList<>(),PENDING=new ArrayList<>();
    private ConventionalDebris(){}
    public static void clear(){PARTICLES.clear();PENDING.clear();}
    public static boolean isEmpty(){return PARTICLES.isEmpty();}
    private static int budget(int requested,boolean secondary){
        return ClientVisualBudget.streaks(FlightFramePressure.local(),
                PARTICLES.size()+PENDING.size(),requested,secondary);
    }
    public static void spawn(ConventionalShockwaveBurst b,boolean minimal){
        if(b.medium()==ConventionalShockwaveBurst.WATER)return;
        int count=(int)(26+b.strength()*60);if(minimal)count/=2;
        int remaining=budget(count-(count+2)/3,false);
        if(remaining==0)return;
        Random random=new Random(b.seed());
        Vec3 origin=b.origin().add(0,.18,0);
        for(int i=0;i<count&&remaining>0;i++) {
            double a=random.nextDouble()*Math.PI*2,n=random.nextDouble(),n2=random.nextDouble();
            if(i%3==0)continue; // Keep the previous orange density; removed chunks have no replacement.
            double speed=(58+b.power()*2)*(.65+n*.7);
            Vec3 v=new Vec3(Math.cos(a)*speed,speed*(.035+n2*.45),Math.sin(a)*speed);
            remaining--;
            PARTICLES.add(new ConventionalDebrisParticle(origin,v,.018+n*.022,18+n*12,n,false));
        }
    }
    public static void tick(ClientLevel level){
        for(var p:PARTICLES){
            p.previous=p.pos;p.age++;
            if(p.age>=p.end)continue;
            if(!level.hasChunkAt(BlockPos.containing(p.pos))){p.retire(5);continue;}
            p.velocity=p.velocity.add(0,-22*.05,0).scale(p.wet?.72:.965);
            Vec3 target=p.pos.add(p.velocity.scale(.05));
            var hit=ConventionalDebrisCollision.trace(level,p.pos,target);
            if(hit!=null){
                double inward=p.velocity.dot(hit.normal());
                p.pos=hit.point().add(hit.normal().scale(.015+p.size*.4));
                if(!p.impactEmitted&&!p.secondary){impact(p,hit);p.impactEmitted=true;}
                if(inward<0)p.velocity=p.velocity.subtract(hit.normal().scale(inward*1.28)).scale(.58);
                p.retire(p.secondary?7:4);
            }else p.pos=target;
            BlockPos at=BlockPos.containing(p.pos);
            if(!p.wet&&level.hasChunkAt(at)&&level.getFluidState(at).is(FluidTags.WATER)){
                p.wet=true;p.velocity=p.velocity.scale(.36);p.retire(5);
            }
        }
        PARTICLES.removeIf(p->p.age>=p.end);
        if(!PENDING.isEmpty()){PARTICLES.addAll(PENDING);PENDING.clear();}
    }
    private static void impact(ConventionalDebrisParticle source,ConventionalDebrisHit h){
        SoundType sound=h.state().getSoundType();
        if(sound!=SoundType.METAL&&sound!=SoundType.ANVIL&&sound!=SoundType.COPPER&&sound!=SoundType.CHAIN)return;
        int count=budget(7,true);
        if(count==0)return;
        Vec3 origin=h.point().add(h.normal().scale(.06));
        Random random=new Random(Double.doubleToLongBits(source.seed)^h.state().hashCode());
        for(int i=0;i<count;i++){
            Vec3 v=new Vec3(random.nextDouble()-.5,random.nextDouble()-.3,random.nextDouble()-.5);
            if(v.dot(h.normal())<0)v=v.scale(-1);
            v=v.add(h.normal().scale(.7)).scale(8);
            PENDING.add(new ConventionalDebrisParticle(origin,v,.015,
                    12+random.nextInt(10),random.nextDouble(),true));
        }
    }
    public static void render(BufferBuilder out,Matrix4f mat,Vec3 camera,Vec3 right,Vec3 up,double partial){
        for(var p:PARTICLES){
            Vec3 at=p.previous.lerp(p.pos,partial).subtract(camera);
            float fade=(float)(p.alpha(partial)*ConventionalShockwaveBurst.clamp((420-at.length())/80));
            if(fade<.002)continue;
            Vec3 tail=at.subtract(p.velocity.scale(.012+.009*fade));
            ConventionalShockwaveMesh.stripe(out,mat,at,tail,right.scale(p.size),1,.43f,.07f,fade);
            ConventionalShockwaveMesh.stripe(out,mat,at,tail,up.scale(p.size*.55),1,.83f,.39f,fade);
        }
    }
}
