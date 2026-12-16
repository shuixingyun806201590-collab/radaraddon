package com.yourname.radaraddon.campaign.city;

import java.util.LinkedHashMap;
import java.util.Random;

public class CityOrderCheck {
    public static void main(String[] args) {
        var expected = new LinkedHashMap<Long,String>();
        var plan = new CityPlan(0,0,400);
        Random random = new Random(17);
        String[] ids={"minecraft:glass","minecraft:air","minecraft:water","minecraft:stone"};
        int[] checkpoints={0};
        CityPlan.runWorker(()->{
            for (int i=0; i<1_000_000; i++) {
                int key=random.nextInt(160000), x=key%400-200, z=key/400-200, y=key%300-60;
                long k=CityPlan.pack(x,y,z);
                String id=ids[i&3];
                expected.remove(k); expected.put(k,id);
                plan.set(x,y,z,id);
                assert plan.get(x,y,z).equals(id);
            }
        }, ()->checkpoints[0]++);
        assert CityPlan.WORKER.get()==null && checkpoints[0]>1;
        int n=plan.size();
        assert n==expected.size();
        int[] xs=new int[n],ys=new int[n],zs=new int[n],states=new int[n];
        plan.copyIndex(xs,ys,zs,states);
        int i=0;
        for(var entry:expected.entrySet()) {
            assert entry.getKey()==CityPlan.pack(xs[i],ys[i],zs[i]);
            assert entry.getValue().equals(plan.palette.get(states[i]));
            assert entry.getValue().equals(plan.get(xs[i],ys[i],zs[i]));
            i++;
        }
        System.out.println("PASS 1000000 writes, "+n+" live, "+checkpoints[0]+" checkpoints");
    }
}
