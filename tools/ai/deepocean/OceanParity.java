package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignSingleZone;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Arrays;

/** In a separate offline process only. Freeze stage-2 input so the serialization comparison
 * isolates guide creation. The pooled scene independently checks the actual generator. */
public final class OceanParity {
    private static ContinentGuide build(long seed,int version) {
        var polygon=CampaignSingleZone.shape(seed,new CampaignSingleZone.Params(5000,150));
        return ContinentGuideBuilder.buildAll(seed,polygon.xs(),polygon.zs(),(x,z)->72,version);
    }
    private static byte[] bytes(ContinentGuide g) throws Exception {
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        g.write(new DataOutputStream(buffer));
        byte[] bytes=buffer.toByteArray();
        if(bytes[7]!=g.version) throw new AssertionError("version");
        bytes[7]=0;
        return bytes;
    }
    public static void main(String[] args) throws Exception {
        for(long seed:new long[]{42L, 4387L, -918273L}) {
            var old=build(seed,8);
            var now=build(seed,9);
            byte[] before=bytes(old),after=bytes(now);
            if(!Arrays.equals(before,after))throw new AssertionError("changed guide data at "+Arrays.mismatch(before,after));
            int inland=0,shelf=0,abyss=0,points=0;
            double[] r=new double[6];
            for(int i=0;i<now.nx;i+=2)for(int k=0;k<now.nz;k+=2) {
                int x=(int)(now.x0+(i+.5)*now.cell),z=(int)(now.z0+(k+.5)*now.cell);
                double coast=now.coast(x,z);
                var b=ContinentShaping.oceanBed(now,-2048,x,z);
                if(coast>=0)inland++;
                else if(coast>=-384)shelf++;
                if((coast>=-384||now.water(x,z,r))&&b!=null)throw new AssertionError("protected water or land");
                if(b!=null && b.high()==-59)abyss++;
                if(ContinentShaping.offset(-.49,-2048,x,z,old,r)!=ContinentShaping.offset(-.49,-2048,x,z,now,r))
                    throw new AssertionError("changed offset");
                points++;
            }
            if(inland==0||shelf==0||abyss==0)throw new AssertionError("bad coverage");
            System.out.printf("PASS seed=%d equal guide payload=%d B rivers=%d lakes=%d points=%d inland=%d shelf=%d abyss=%d%n",
                    seed,after.length,now.riverPoints(),now.lakes(),points,inland,shelf,abyss);
        }
    }
}
