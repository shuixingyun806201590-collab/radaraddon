package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

/** Feed exact plate contacts into the real per-tick walk, modelling the ledger in whole points. */
public final class CannonPenetrationTest implements CannonFlight.Space {
    private static final int IRON=90;
    private final int[] hp;
    private int callbacks, missing;
    private boolean far, victim, hitVictim;
    private double origin=1;

    private CannonPenetrationTest(int... hp){this.hp=hp;}
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    @Override public boolean loaded(int x,int z){return !far || x==0;}
    @Override public boolean far(AutocannonShot shot,Vec3 start,Vec3 end){
        check(start.x==16,"unloaded boundary");
        missing++;
        return true;
    }
    @Override public boolean sweep(AutocannonShot shot,Vec3 start,Vec3 end){
        check(start.x<=end.x && (!far || end.x<=16),"residual ray reversed or left loaded columns");
        for(int i=0;i<hp.length;i++){
            double plane=origin+1+i;
            if(hp[i]==0 || plane<start.x || plane>end.x)continue;
            Vec3 impact=start.lerp(end,(plane-start.x)/(end.x-start.x));
            check(Math.abs(impact.z-(3+(plane-origin)*.25))<1.e-8,"off-axis rescan");
            if(!shot.canDamageCell())return true;
            double budget=shot.blockBudget(IRON);
            check(budget>0 && ++callbacks<=20,"invalid debit");
            int used=hp[i];
            if(used>0)hp[i]=Math.max(0,used-(int)budget);
            boolean open=shot.settled(impact,hp[i]==0 ? used : -1);
            check(open==(hp[i]==0),"incorrect opening");
            if(shot.ammoType()==APHE)shot.armAt(impact);
            return true;
        }
        if(victim){
            hitVictim=true;
            check(shot.baseDamage()==shot.profile().direct(shot.ammoType(),false),"entity damage changed");
            return true;
        }
        return false;
    }
    private AutocannonShot fire(AircraftCannonProfile gun,CannonAmmo ammo){
        var shot=new AutocannonShot(99,null,new Vec3(origin,40,3),new Vec3(8,0,2),0,null,gun,ammo,true);
        shot.advance(this,null,-64);
        return shot;
    }
    private static void single(AircraftCannonProfile gun,CannonAmmo ammo,int hits){
        var wall=new CannonPenetrationTest(IRON,IRON);
        for(int i=1;i<=hits;i++){
            var shot=wall.fire(gun,ammo);
            check(shot.fuseArmed()==(ammo==APHE),"fuse");
            check(shot.isRemoved()==(ammo!=APHE),"contact terminal");
            check((wall.hp[0]==0)==(i==hits) && wall.hp[1]==IRON && wall.callbacks==i,"double debit");
        }
    }
    public static void main(String[] args){
        for(var ammo:new CannonAmmo[]{API,APHE}){
            single(SINGLE_75,ammo,1);single(SINGLE_57,ammo,3);single(SINGLE_40,ammo,5);
        }
        {
            var wall=new CannonPenetrationTest(IRON,IRON,IRON);
            var first=wall.fire(SINGLE_57,APDS);
            check(first.isRemoved() && first.blockBudget(IRON)==0 && Arrays.equals(wall.hp,new int[]{0,45,IRON}),"57 first");
            // Repair timing is exercised separately against the destruction service.
            var second=wall.fire(SINGLE_57,APDS);
            check(!second.isRemoved() && second.blockBudget(IRON)==0 && Arrays.equals(wall.hp,new int[3]),"57 residual");
            var trace=second.afterPlate();
            check(second.tickCount==1 && trace.id()==99 && trace.tracer() && trace.ammo()==APDS
                    && trace.remainingTicks()==second.maxAge()-1 && trace.muzzle().equals(new Vec3(9,40,5))
                    && trace.velocity().equals(CannonFlight.velocity(SINGLE_57,new Vec3(8,0,2))),"continuation physics");
        }
        var thick=new CannonPenetrationTest(IRON,IRON,IRON);
        check(thick.fire(SINGLE_75,APDS).isRemoved() && Arrays.equals(thick.hp,new int[]{0,0,IRON}),"75 third plate");
        var middle=new CannonPenetrationTest(IRON,IRON);
        check(middle.fire(SINGLE_40,APDS).isRemoved() && Arrays.equals(middle.hp,new int[]{0,63}),"40 second plate");
        var thin=new CannonPenetrationTest(1,2,1,1);
        check(thin.fire(SINGLE_75,APDS).isRemoved() && Arrays.equals(thin.hp,new int[]{0,0,0,1}),"layer cap");
        var open=new CannonPenetrationTest(1,2,1);
        open.victim=true;
        check(open.fire(SINGLE_75,APDS).isRemoved() && open.hitVictim && open.callbacks==3,"entity behind three openings");
        var shield=new CannonPenetrationTest(1,-1,IRON);
        check(shield.fire(SINGLE_75,APDS).isRemoved() && Arrays.equals(shield.hp,new int[]{0,-1,IRON}),"protected");
        var target=new CannonPenetrationTest(IRON,IRON);
        target.victim=true;
        check(target.fire(SINGLE_75,APDS).isRemoved() && target.hitVictim,"entity behind two openings");
        var spaced=new CannonPenetrationTest(IRON);
        var live=spaced.fire(SINGLE_57,APDS);
        check(live.blockBudget(IRON*2)==45,"budget renewed between materials");
        live.advance(new CannonFlight.Space(){
            public boolean loaded(int x,int z){return true;}
            public boolean sweep(AutocannonShot s,Vec3 start,Vec3 end){
                s.continueAfterBounce(start.lerp(end,.5),new Vec3(0,1,0),new Vec3(3,.2,0));
                return true;
            }
        },null,-64);
        check(!live.isRemoved() && live.blockBudget(IRON)==45 && !live.fuseArmed(),"bounce drained budget");
        var blocked=new CannonPenetrationTest(IRON);
        blocked.victim=true;
        check(blocked.fire(SINGLE_30,APDS).isRemoved() && !blocked.hitVictim && blocked.hp[0]>0,"unbroken plate");
        for(var ammo:new CannonAmmo[]{API,APHE,APDS,HEI}) {
            var light=new AutocannonShot(20,null,Vec3.ZERO,new Vec3(6,0,0),0,null,HMG_127,ammo,true);
            double soft=light.blockBudget(IRON,false);
            check(soft==Math.floor(HMG_127.direct(ammo,false)),"soft skin changed");
            check(light.blockBudget(IRON,true)<soft,"armour did not attenuate light round");
        }
        var crossing=new CannonPenetrationTest(IRON);
        crossing.origin=14;
        crossing.far=true;
        check(crossing.fire(SINGLE_40,APDS).isRemoved() && crossing.missing==1 && crossing.callbacks==1,"far segment");
        System.out.println("CannonPenetrationTest PASS AP-I/APHE 75/57/40=1/3/5 hits, APDS 57 x2=3 layers (45 remaining after first shot), cap, protected, oblique, entity, far, trace");
    }
}
