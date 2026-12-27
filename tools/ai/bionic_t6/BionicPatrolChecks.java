package com.yourname.radaraddon.campaign;

import java.util.UUID;

/** Exercise old and new patrol saves through their real CompoundTag codecs. */
public final class BionicPatrolChecks {
    public static void main(String[] args) {
        int checks=0;
        var id=UUID.randomUUID();
        for(int size=10;size<=11;size++) {
            for(int mask=0;mask<1<<size;mask++) {
                var p=new CityRoadPatrol(0,1,id,true,23,10);
                p.bionic=size==11;
                p.roster.restoreLoss(mask,0);
                var v=new FrontTank(p.parked[0].token,true,id,"home");
                v.model=p.model(0);
                v.id=4027;
                v.patrol=v.fielded=true;
                p.parked[0]=null;
                p.tanks[0]=v;
                var q=CityRoadPatrol.load(p.save(90),90);
                if (q.bionic!=p.bionic || q.strength()!=size || q.roster.missing!=mask
                        || q.soldiers(0)!=5-Integer.bitCount(mask&31)
                        || q.soldiers(1)!=size-5-Integer.bitCount(mask>>5)
                        || q.parked[0]!=null || q.parked[1]==null || q.tanks[0].id!=v.id
                        || !q.tanks[0].token.equals(v.token) || !q.tanks[0].restoring
                        || !q.tanks[0].model.equals(size==11 ? "s50":"n54")
                        || !q.model(1).equals("n54") || size==11 && q.roster.replacement(10)!=((mask&1024)!=0))
                    throw new AssertionError("size="+size+" mask="+mask);
                checks++;
            }
        }
        System.out.println("BionicPatrolChecks PASS "+checks+" roster/token/model round trips");
    }
}
