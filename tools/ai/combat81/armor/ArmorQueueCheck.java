package com.yourname.radaraddon.ai.ground.ifv;

import net.minecraft.world.phys.Vec3;

public final class ArmorQueueCheck {
    private static GroundIfvTarget target(String key, long ship, String provider, int distance) {
        return new GroundIfvTarget(key, null, ship, null, provider, "", new Vec3(distance,0,0), Vec3.ZERO, 1);
    }

    public static void main(String[] args) {
        for (boolean armorFirst : new boolean[]{false,true}) {
            var out = new GroundIfvTarget[GroundIfvTargets.MAX_CANDIDATES];
            int count = 0;
            for (int i=50;i>0;i--)
                count = GroundIfvTargets.offer(out,count,out.length,target("infantry:"+i,0,"",i),Vec3.ZERO,armorFirst);
            assert count == 32 && out[0].key().equals("infantry:1");
            for (var t : new GroundIfvTarget[]{
                    target("ship:3",3,"",65),
                    target("campaignTank:A",1,"",249),
                    target("provider:B",2,"radaraddon:armor_support",210),
                    target("provider:duplicate",2,"radaraddon:armor_support",200)})
                count = GroundIfvTargets.offer(out,count,out.length,t,Vec3.ZERO,armorFirst);
            assert count == 32;
            if (armorFirst) {
                assert out[0].key().equals("provider:B");
                assert out[1].shipId() == 1 && out[2].shipId() == 3 && out[3].shipId() == 0;
                assert out[31].key().equals("infantry:29");
                count = GroundIfvTargets.offer(out,count,out.length,
                        target("provider:passenger",3,"radaraddon:armor_support",65),Vec3.ZERO,true);
                assert count == 32 && out[0].key().equals("provider:passenger");
                assert out[1].shipId()==2 && out[2].shipId()==1 && out[3].shipId()==0;
                assert out[31].key().equals("infantry:29");
            } else {
                assert out[0].shipId() == 0 && out[31].key().equals("infantry:32");
            }
        }
        System.out.println("ArmorQueueCheck OK");
    }
}
