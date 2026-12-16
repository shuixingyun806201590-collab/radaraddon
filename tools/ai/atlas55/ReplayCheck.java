package com.yourname.radaraddon.campaign.city;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Byte order, final states and block coordinates matter to the saved construction cursor. */
public final class ReplayCheck {
    public static void main(String[] args) throws Exception {
        for(String arg:args) {
            int version=Integer.parseInt(arg);
            var p=new CityParams();
            CityPlanner.forVersion(p,version);
            p.radius=version==55?CityParams.TOWN_RADIUS:148;
            p.province=2;
            CityTerrain t=new CityTerrain() {
                public int ground(int x,int z){return water(x,z)>0?61:65;}
                public int water(int x,int z){return Math.abs(z-63-(int)(4*Math.sin(.04*x)))<11?63:Integer.MIN_VALUE;}
                public int seaLevel(){return 63;}
            };
            var plan=CityPlanner.plan(t,p,0,0,-p.radius-12,0,65,21);
            if(plan.size()==0||plan.station==null||plan.houses.isEmpty())throw new AssertionError();
            var hash=MessageDigest.getInstance("SHA-256");
            var ids=new java.util.HashMap<String,byte[]>();
            var pos=ByteBuffer.allocate(12);
            plan.forEach((x,y,z,id)->{
                pos.clear();pos.putInt(x).putInt(y).putInt(z);
                hash.update(pos.array());
                hash.update(ids.computeIfAbsent(id,s->s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                hash.update((byte)0);
            });
            System.out.println(version+" "+plan.houses.size()+" "+plan.size()+" "+HexFormat.of().formatHex(hash.digest()));
        }
    }
}
