package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.nbt.CompoundTag;
import java.util.function.IntUnaryOperator;

final class RemoteRoster {
    private RemoteRoster(){}
    static int hurt(CompoundTag r,double hit,IntUnaryOperator random){
        int lost=0;
        var team=r.getList("people",10);
        while(hit>0 && !team.isEmpty()){
            // Preserve a single wounded survivor across successive hits. The next
            // casualty is random only after the current wound has been resolved.
            int i=random.applyAsInt(team.size());
            if(r.hasUUID("wounded"))for(int n=0;n<team.size();n++){
                var member=team.getCompound(n);
                if(member.hasUUID("UUID") && member.getUUID("UUID").equals(r.getUUID("wounded"))){i=n;break;}
            }
            var m=team.getCompound(i);
            float hp=m.getFloat("Health");
            if(hp>hit){
                m.putFloat("Health",(float)(hp-hit));
                if(m.hasUUID("UUID"))r.putUUID("wounded",m.getUUID("UUID"));
                break;
            }
            r.remove("wounded");
            hit-=Math.max(0,hp);team.remove(i);
            lost++;
        }
        return lost;
    }
}
