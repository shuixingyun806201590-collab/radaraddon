package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.deadlystrike.DsLaunchContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import static com.yourname.radaraddon.ai.tac.HeliPlanner.*;

/** Front patrols keep the campaign stick, but use the same physical pylons as the tactical helicopters. */
public final class FrontHeliWeapons {
    public static final int POD=14, SHORT=1;
    private final HeliStores stores = new HeliStores();
    private long checkAt;
    private int side = 1;

    public void check(ServerLevel l,Object hull,long id,String blueprint,long now,boolean patrol,int remaining,int airSpent) {
        if(now < checkAt)return;
        checkAt=now+20;
        if(!stores.initialized) {
            stores.scan(l,hull,id,HeliRoster.kind(blueprint.substring(blueprint.indexOf(':')+1)));
            if(stores.initialized){
                if(patrol)fit(id,remaining,airSpent);
                stores.save(id);
            }
        } else stores.verify(id);
    }

    public static int shortLeft(int total,int airSpent){
        return total>0 && airSpent==0?SHORT:0;
    }
    public static int rocketsLeft(int total,int airSpent){
        return Math.max(0,Math.min(POD,total-shortLeft(total,airSpent)));
    }

    // The bundled hull has two PRIMARY locations and no separate wingtips. Fit a mixed
    // load only on front patrols. Never refill a restored rack or create a missing one.
    private void fit(long id,int total,int airSpent){
        if(stores.racks.size()==2 && stores.loaded(KIND_RK)==2){
            var old=stores.racks.get(1);
            if(old.left==old.capacity && old.intact(stores.yard,id)){
                var aa=new HeliRack(old.pos,KIND_AA,old.facing,old.side);
                if(aa.show(stores.yard,shortLeft(total,airSpent)))stores.racks.set(1,aa);
            }
        }
        int aa=shortLeft(total,airSpent),pod=rocketsLeft(total,airSpent);
        for(var rack:stores.racks){
            if(!rack.intact(stores.yard,id))continue;
            int keep=Math.min(rack.left,rack.type==KIND_AA?aa:pod);
            if(rack.type==KIND_AA)aa-=keep;
            else if(rack.type==KIND_RK)pod-=keep;
            else continue;
            if(keep<rack.left)rack.show(stores.yard,keep);
        }
    }

    public boolean launch(ServerLevel l,Object hull,long id,Vec3 pos,Vec3 nose,long target,Vec3 point) {
        boolean air=target>0;
        var rack=stores.next(air?KIND_AA:KIND_RK,air?0:-side,id);
        if(rack==null)return false;
        DsLaunchContext.begin(target,false,id);
        try {
            boolean fired=air ? TacWeapons.missile(l,hull,id,target,pos,nose,point,true)
                    : GaWeapons.rocketAt(l,hull,pos,nose,point,Vec3.ZERO,rack.side);
            if(!fired)return false;
            side=rack.side;
            stores.consume(rack);
            stores.save(id);
            return true;
        } finally {
            DsLaunchContext.end();
        }
    }

    public static void flares(ServerLevel l,Object hull,long id,Vec3 pos,Vec3 nose){
        TacWeapons.flares(l,hull,id,pos,nose);
    }
}
