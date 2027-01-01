package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignRegion;
import com.yourname.radaraddon.campaign.OperationGeometry;
import net.minecraft.nbt.CompoundTag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** One completed province snapshot. Ownership and its public city flags are never edited. */
final class XaeroTerritory {
    final CampaignRegion region;
    final XaeroLand land;
    final XaeroMesh mesh;
    private final XaeroTerrain source;
    private final List<double[]> borders=new ArrayList<>();

    XaeroTerritory(CompoundTag tag,XaeroTerrain source,XaeroTerritory previous) {
        this.source=source;
        region=CampaignRegion.load(tag);
        var grid=new ControlLayer(tag.getCompound("control92"));
        land=previous!=null && source==previous.source && previous.land.sameShape(grid)
                && Arrays.equals(previous.region.x,region.x) && Arrays.equals(previous.region.z,region.z)
                && previous.region.exclusions.equals(region.exclusions)
                ? previous.land : new XaeroLand(region,grid,source);
        int[] sites=tag.getIntArray("districtSites");
        if (sites.length>48) sites=Arrays.copyOf(sites,48);
        byte[] colors=tag.getBoolean("venue") ? land.landOnly() : land.colors(grid,sites);
        mesh=new XaeroMesh(land,colors);
        districts(sites,colors);
    }

    private void districts(int[] sites,byte[] colors) {
        int[] outer=new int[24];
        for (int i=0;i<12;i++) {
            outer[2*i]=(int)Math.round(region.x[i]);
            outer[2*i+1]=(int)Math.round(region.z[i]);
        }
        List<int[]> towns=new ArrayList<>();
        for (int i=0;i+2<sites.length;i+=3) towns.add(new int[]{sites[i],sites[i+1]});
        var first=new HashSet<XaeroDistrictEdge>();
        for (int[] city:towns) {
            int[] p=OperationGeometry.district(outer,city[0],city[1],towns);
            for (int i=0,j=p.length-2;i<p.length;j=i,i+=2) {
                if (p[i]==p[j] && p[i+1]==p[j+1]) continue;
                var edge=XaeroDistrictEdge.of(p[i],p[i+1],p[j],p[j+1]);
                if (!first.add(edge)) inlandEdge(edge,colors);
            }
        }
    }

    // Keep the outer perimeter at sea, but clip the administrative strokes to land at survey time.
    private void inlandEdge(XaeroDistrictEdge e,byte[] colors) {
        double dx=(double)e.bx()-e.ax(),dz=(double)e.bz()-e.az();
        int samples=Math.max(1,Math.min(8192,(int)Math.ceil(2*Math.hypot(dx,dz)/land.step)));
        int start=-1;
        for (int i=0;i<=samples;i++) {
            double t=(i+.5)/samples;
            int col=(int)Math.floor((e.ax()+t*dx-land.x)/land.step);
            int row=(int)Math.floor((e.az()+t*dz-land.z)/land.step);
            if (i<samples && col>=0 && col<land.w && row>=0 && row<land.h && colors[row*land.w+col]!=0) {
                if (start<0) start=i;
            } else if (start>=0) {
                borders.add(new double[]{e.ax()+dx*start/samples,e.az()+dz*start/samples,
                        e.ax()+dx*i/samples,e.az()+dz*i/samples});
                start=-1;
            }
        }
    }

    void draw(ThreatCanvas canvas,XaeroViewport v) {
        mesh.draw(canvas,v,false);
        if (v.pixels(land.step)>=1.3) for (int i=0;i<borders.size();i++) {
            var e=borders.get(i);
            v.border(canvas,v.x(e[0]),v.y(e[1]),v.x(e[2]),v.y(e[3]),0xc2c7b8,false);
        }
        for (int i=0,j=11;i<12;j=i++)
            v.border(canvas,v.x(region.x[j]),v.y(region.z[j]),v.x(region.x[i]),v.y(region.z[i]),0xc57f72,true);
        source.roads(canvas,v);
        mesh.draw(canvas,v,true);
    }
}
