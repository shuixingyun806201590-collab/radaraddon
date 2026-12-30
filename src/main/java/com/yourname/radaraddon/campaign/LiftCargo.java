package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import static com.yourname.radaraddon.campaign.LiftRules.*;

/** A destination has a separate clock from its aircraft and its neighbour on the same aircraft. */
final class LiftCargo {
    final String key;
    final Vec3 pad;
    UUID unit,owner;
    LiftArmor armor;
    boolean home;
    int town=-1,people,state,dead;
    int delivered;
    long retry;
    transient long nextDropNotice;
    final int[] wounds=new int[12];
    long released,landing;
    Vec3 ramp=Vec3.ZERO;
    final transient LiftLoadEntity[] bodies=new LiftLoadEntity[12];
    LiftCargo(String key,Vec3 pad){this.key=key;this.pad=pad;}
    // Reuse the virtual landing receipt. The owner consumes it once, including after a reload.
    void ground(long now,String reason) {
        if(people!=0 || state==LOST || armor!=null)return;
        state=LANDED;landing=now;
        com.mojang.logging.LogUtils.getLogger().info("[CampaignLift] ground handoff cargo={} pad={} reason={}",key,pad,reason);
    }
    void release(Vec3 p,long now) {
        if(state!=ABOARD)return;
        state=FALLING;ramp=p;released=now;landing=now+fallTicks(p.y-pad.y,people>0);
    }
    boolean destroyed(int i){return wire(dead,i);}
    int waiting(){return Math.max(0,survivors(people,dead)-delivered);}
    boolean delivered(int count,long now){
        delivered+=Math.min(waiting(),Math.max(0,count));
        retry=now+40;
        return waiting()==0;
    }
    boolean takeHit(int i,float amount){
        wounds[i]+=Math.min(1000,(int)Math.ceil(amount));
        if(wounds[i]<(people==0?150:20))return false;
        casualty(i);return true;
    }
    void casualty(int i) {
        dead|=1<<i;
        if(people==0 || survivors(people,dead)==0)state=LOST;
    }
    Vec3 at(long now,int i) {
        double f=Math.min(1,Math.max(0,(now-released)/(double)Math.max(1,landing-released)));
        Vec3 p=ramp.lerp(pad,glide(f));
        double extra=people==0?0:((i%3)-1)*3;
        return new Vec3(p.x+extra*(1+glide(f)),ramp.y+(pad.y-ramp.y)*f,
                p.z+(people==0?0:(i/3-(people-1)/6.0)*4*(1+glide(f))));
    }
    void removeBodies(){
        for(int i=0;i<bodies.length;i++){
            if(bodies[i]!=null)bodies[i].discard();
            bodies[i]=null;
        }
    }
    CompoundTag tag(){
        var t=new CompoundTag();t.putString("key",key);
        if(armor!=null)t.put("nativeArmor",armor.tag());
        if(unit!=null)t.putUUID("unit",unit);
        if(owner!=null)t.putUUID("owner",owner);
        t.putInt("town",town);t.putInt("people",people);t.putInt("dead",dead);t.putInt("state",state);
        t.putLong("released",released);t.putLong("landing",landing);
        t.putInt("delivered",delivered);t.putLong("retry",retry);
        t.putIntArray("wounds",wounds);
        CampaignUnit.vector(t,"pad",pad);CampaignUnit.vector(t,"ramp",ramp);
        return t;
    }
    static LiftCargo load(CompoundTag t){
        LiftCargo c=new LiftCargo(t.getString("key"),CampaignUnit.vector(t,"pad"));
        if(t.hasUUID("unit"))c.unit=t.getUUID("unit");
        if(t.hasUUID("owner"))c.owner=t.getUUID("owner");
        if(t.contains("nativeArmor")){
            c.armor=LiftArmor.load(t.getCompound("nativeArmor"));
            if(c.armor==null)return null;
        }
        c.town=t.getInt("town");c.people=t.getInt("people");c.dead=t.getInt("dead");c.state=t.getInt("state");
        c.released=t.getLong("released");c.landing=t.getLong("landing");c.ramp=CampaignUnit.vector(t,"ramp");
        c.delivered=Math.max(0,t.getInt("delivered"));c.retry=t.getLong("retry");
        int[] hits=t.getIntArray("wounds");System.arraycopy(hits,0,c.wounds,0,Math.min(hits.length,12));
        if(c.key.isEmpty() || c.people<0 || c.people>12 || c.state<ABOARD || c.state>LOST
                || !Double.isFinite(c.pad.lengthSqr()+c.ramp.lengthSqr()) || !CampaignIntel.inWorld(c.pad)
                || (c.people>0 && c.owner==null))return null;
        return c;
    }
}
