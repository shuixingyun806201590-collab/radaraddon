package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.OperationGeometry;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import java.util.Arrays;

/** Immutable terrain source for a province survey. No chunk or mutable world access by the mesh worker. */
final class XaeroTerrain {
    static final byte OUT=0, LAND=1, SEA=2, WATER=3, UNKNOWN=4;
    static final XaeroTerrain NONE=new XaeroTerrain(null,null);
    private final ContinentGuide guide;
    private final byte[] image;
    private final int[] trunks;
    private final double x,z,w,h;

    static XaeroTerrain current(Minecraft mc,XaeroTerrain old) {
        var server=mc.getSingleplayerServer();
        if (server!=null) {
            var g=ContinentTerrain.guide();
            var snap=g==null ? null : TerrainWorldSnapshot.capture(server,g.seed);
            if (snap!=null && snap.guide()!=null)
                return old.guide==snap.guide() ? old : new XaeroTerrain(snap.guide(),null);
        }
        return chart(OperationView.atlas.getCompound("relief"),old);
    }

    static XaeroTerrain chart(CompoundTag chart,XaeroTerrain old) {
        double x=chart.getDouble("x"),z=chart.getDouble("z"),w=chart.getDouble("w"),h=chart.getDouble("h");
        byte[] data=chart.getByteArray("image");
        if (data.length!=OperationGeometry.RELIEF*OperationGeometry.RELIEF || !(w>0 && h>0)
                || !Double.isFinite(x+z+w+h)) return NONE;
        if (old.x==x && old.z==z && old.w==w && old.h==h && Arrays.equals(data,old.image) && Arrays.equals(chart.getIntArray("trunks"),old.trunks)) return old;
        return new XaeroTerrain(null,chart);
    }

    private XaeroTerrain(ContinentGuide guide,CompoundTag chart) {
        this.guide=guide;
        trunks=guide!=null?guide.trunks().chart():chart==null?new int[0]:chart.getIntArray("trunks").clone();
        x=chart==null ? 0 : chart.getDouble("x");
        z=chart==null ? 0 : chart.getDouble("z");
        w=chart==null ? 0 : chart.getDouble("w");
        h=chart==null ? 0 : chart.getDouble("h");
        image=chart==null ? null : chart.getByteArray("image").clone();
    }

    void roads(ThreatCanvas c,XaeroViewport v) {
        if(c.terrainOnly)return;
        for(int i=0;i+4<trunks.length;i+=5){
            int type=trunks[i+4];
            if(type==1 && v.pixels(18)<2)continue;
            double x=v.x(trunks[i]),z=v.y(trunks[i+1]),u=v.x(trunks[i+2]),w=v.y(trunks[i+3]);
            if(Math.max(x,u)<0 || Math.max(z,w)<0 || Math.min(x,u)>v.w() || Math.min(z,w)>v.h())continue;
            c.mapLine(x,z,u,w,type>=2?1.6:.85,type>=2?0xffc581:type==1?0x8babae:0xe6cd9c,type>=2?.9f:.63f);
        }
    }

    byte sample(double px,double pz,double[] scratch) {
        if (guide!=null) {
            if (guide.coast(px,pz)<0) return SEA;
            return guide.water(px,pz,scratch) && scratch[0]<0 ? WATER : LAND;
        }
        if (image==null) return UNKNOWN;
        int n=OperationGeometry.RELIEF;
        int i=(int)Math.floor((px-x)*n/w),j=(int)Math.floor((pz-z)*n/h);
        if (i<0 || j<0 || i>=n || j>=n) return SEA;
        return switch(image[j*n+i]) {
            case 0,1 -> SEA;
            case 2,3,4,5 -> LAND;
            case 6 -> WATER;
            default -> UNKNOWN;
        };
    }
}
