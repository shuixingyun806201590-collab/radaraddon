package com.yourname.radaraddon.campaign.soldier;

import java.util.UUID;

/** A single squad observation, including a fixed radio coordinate. No retained world or entity. */
final class BionicMark {
    static final int LIFE=12*20;
    final UUID sender,target;
    final int squad;
    final double x,y,z;
    final boolean friendly;
    final long expires;
    private boolean claimed;

    BionicMark(long now,int squad,UUID sender,UUID target,boolean friendly,double x,double y,double z){
        this.squad=squad; this.sender=sender; this.target=target; this.friendly=friendly;
        this.x=x; this.y=y; this.z=z; expires=now+LIFE;
    }
    boolean current(long now){return now>=expires-LIFE && now<expires;}
    void offer(long now,java.util.function.BooleanSupplier accept){
        if(!claimed && current(now) && now%10==0)claimed=accept.getAsBoolean();
    }
    boolean blocks(long now,int squad,UUID target,boolean friendly){
        return current(now) && this.friendly==friendly && (this.squad==squad || this.target.equals(target));
    }
}
