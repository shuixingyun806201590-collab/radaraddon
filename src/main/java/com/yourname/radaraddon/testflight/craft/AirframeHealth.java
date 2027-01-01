package com.yourname.radaraddon.testflight.craft;

import java.util.LinkedHashMap;

/** Per hull, never retains the level, player or physics object. Only the pool callback can run off-thread. */
final class AirframeHealth {
    private static final LinkedHashMap<Long,AirframeHealth> HULLS=new LinkedHashMap<>(64,.75f,true);
    private static final double LETHAL_MASS=.45, PER_BLOCK=.04, HEAVY=.40;
    private static final double LIGHT=.70;
    static final int REPAIR_DELAY=50, REPAIR_TICKS=200;
    static final int START=1, USE=2, END=3;
    private boolean crashed, disabled;
    private long lastRepair=-1, nextSound;
    private double step;
    private double baseMass,lastMass,spent,blocks,hits,reported,measured;
    private long hit=Long.MIN_VALUE;
    private boolean warned;
    private long alertAfter;

    static synchronized AirframeHealth board(long id,double kg){
        var h=HULLS.computeIfAbsent(id,k->new AirframeHealth());
        if(HULLS.size()>1024)HULLS.remove(HULLS.keySet().iterator().next());
        // A new lease may follow unloading. Rebase the sampler, never the damage.
        h.lastMass=valid(kg)?kg:0;
        if(h.baseMass==0)h.baseMass=h.lastMass;
        return h;
    }
    static synchronized boolean known(long id){return HULLS.containsKey(id);}
    static synchronized void forget(long id){HULLS.remove(id);}
    static synchronized void clear(){HULLS.clear();}
    private static boolean valid(double kg){return Double.isFinite(kg) && kg>0;}
    boolean recent(long now){return hit>=0 && now>=hit && now-hit<DistressWindow.TICKS;}

    // Broken cells, reported fraction and delayed inertia updates can describe the SAME burst.
    // Keep the largest estimate during that burst, then bank it before the next independent hit.
    private double loss(){return Math.max(Math.max(blocks,hits),Math.max(reported,measured)/LETHAL_MASS);}
    private boolean beginHit(long now,double amount){
        if(now<0 || !valid(amount) || crashed)return false;
        if(destroyed()){
            hit=Math.max(hit,now);
            return false;
        }
        if(!recent(now) && now>=hit){
            spent+=loss();
            blocks=hits=reported=measured=0;
        }
        hit=Math.max(hit,now);
        return true;
    }
    void cannonHit(long now,double amount){
        if(beginHit(now,amount))hits+=amount;
    }
    void damage(long now,boolean fraction,double amount){
        if(!beginHit(now,amount))return;
        if(fraction)reported+=amount;
        else blocks+=amount*PER_BLOCK;
    }
    boolean canRepair(long now,double kg){
        return !crashed && valid(kg) && hp()<1 && (hit<0 || now>=hit && now-hit>=REPAIR_DELAY);
    }
    // Physical measurements and the repair clock share a single server tick. Never bank time while away.
    int sample(long now,double kg,boolean parked){
        if(!valid(kg))return 0;
        if(baseMass==0)baseMass=kg;
        if(recent(now) && lastMass>kg && !destroyed())measured+=(lastMass-kg)/baseMass;
        lastMass=kg;
        if(!parked || now<=lastRepair || !canRepair(now,kg))return 0;
        boolean start=lastRepair<0 || now!=lastRepair+1;
        if(start){
            spent=Math.min(1,spent+loss());
            blocks=hits=reported=measured=0;
            step=Math.min(1.0/REPAIR_TICKS,spent/20);
        }
        lastRepair=now;
        spent-=step;
        if(spent<=1e-9){
            restore(kg);
            return END;
        }
        if(!heavy())warned=false;
        if(start && now>=nextSound){
            nextSound=now+20;
            return START;
        }
        if(now>=nextSound && spent>=18*step){
            nextSound=now+20;
            return USE;
        }
        return 0;
    }
    boolean crashed(){return crashed;}
    boolean disabled(){return disabled;}
    void disable(long now){
        if(crashed || disabled && destroyed())return;
        disabled=true;
        spent=1;
        hit=now;
        blocks=hits=reported=measured=0;
        lastRepair=-1;
    }
    void crash(){
        destroy();
        crashed=true;
        disabled=false;
    }
    double hp(){
        double left=1-(spent+loss());
        return left<1e-9?0:Math.min(1,left);
    }
    void restore(double kg){
        if(crashed)return;
        disabled=false;
        nextSound=0;
        lastRepair=-1;
        spent=blocks=hits=reported=measured=0;
        baseMass=lastMass=valid(kg)?kg:0;
        warned=false;
        hit=Long.MIN_VALUE;
        alertAfter=0;
    }
    void destroy(){spent=1;}
    boolean destroyed(){return hp()==0;}
    boolean light(){double h=hp();return h>HEAVY+1e-9 && h<=LIGHT+1e-9;}
    boolean heavy(){double hp=hp();return hp>0 && hp<=HEAVY+1e-9;}
    boolean warnOnce(){
        if(disabled || !heavy() || warned)return false;
        warned=true;
        return true;
    }
    boolean alertDue(long now){
        if(now<alertAfter)return false;
        alertAfter=now+100;
        return true;
    }
    double thrustScale(){
        if(disabled || destroyed())return 0;
        if(!heavy())return 1;
        double t=Math.min(1,hp()/HEAVY);
        return .55+.20*t*t*(3-2*t);
    }
}
