package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignRegion;
import com.yourname.radaraddon.campaign.OperationGeometry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/** Cached per region snapshot. City ownership is only a fallback when no live control grid exists. */
final class XaeroTerritory {
    static final int RED=0xf16663, BLUE=0x72baff;
    final CampaignRegion region;
    private final ControlLayer grid;
    private final boolean live;
    private final List<int[]> held=new ArrayList<>();
    private final Map<XaeroDistrictEdge,Integer> borders=new LinkedHashMap<>();
    private final double[] intersections=new double[64];
    private final BitSet land=new BitSet(), red=new BitSet(), blue=new BitSet();
    private final BitSet lastRed=new BitSet(),lastBlue=new BitSet(),crossings=new BitSet();
    private final BitSet gridPixels=new BitSet();
    private int firstColumn,lastColumn,cachedRow;
    private final XaeroSweep hatch=new XaeroSweep(true), front=new XaeroSweep(false);

    XaeroTerritory(CompoundTag tag) {
        region=CampaignRegion.load(tag);
        grid=new ControlLayer(tag.getCompound("control92"));
        live=grid.step>0 && grid.w>0 && grid.h>0 && (long)grid.w*grid.h<=524288;
        int[] outer=new int[24];
        for(int i=0;i<12;i++) {
            outer[2*i]=(int)Math.round(region.x[i]);
            outer[2*i+1]=(int)Math.round(region.z[i]);
        }
        List<int[]> towns=new ArrayList<>();
        int[] sites=tag.getIntArray("districtSites");
        for (int i=0;i+2<sites.length && towns.size()<16;i+=3)
            towns.add(new int[]{sites[i],sites[i+1],sites[i+2]});
        var first=new LinkedHashMap<XaeroDistrictEdge,Integer>();
        for(int[] city:towns) {
            int[] p=OperationGeometry.district(outer,city[0],city[1],towns);
            if (p.length<6) continue;
            if (!live && city[2]!=0) held.add(p);
            for(int i=0,j=p.length-2;i<p.length;j=i,i+=2) {
                if (p[i]==p[j] && p[i+1]==p[j+1]) continue;
                var edge=XaeroDistrictEdge.of(p[i],p[i+1],p[j],p[j+1]);
                int side=city[2]!=0 ? 2 : 1;
                Integer previous=first.putIfAbsent(edge,side);
                if (previous!=null) borders.put(edge,previous|side);
            }
        }
    }

    /** Rasterise at GUI resolution, never at the potentially enormous projected world resolution.
     * A row is split at actual ownership changes. Long hatches and vertical fronts are emitted
     * as single strokes, not one rectangle per pixel. */
    void draw(ThreatCanvas canvas,XaeroViewport view) {
        double minX=Double.MAX_VALUE,minY=minX,maxX=-minX,maxY=-minY;
        for (int i=0;i<12;i++) {
            double x=view.x(region.x[i]), y=view.y(region.z[i]);
            minX=Math.min(minX,x); maxX=Math.max(maxX,x);
            minY=Math.min(minY,y); maxY=Math.max(maxY,y);
        }
        if (minX>view.w()+2 || minY>view.h()+2 || maxX<-2 || maxY<-2) return;
        int y0=Math.max(0,(int)Math.floor(minY)), end=Math.min(view.h(),(int)Math.ceil(maxY));
        int pitch=Math.max(1,(end-y0+1079)/1080);
        lastBlue.clear(); lastRed.clear();
        if (live) {
            firstColumn=Math.max(0,(int)Math.floor((view.worldX(0)-grid.x)/grid.step));
            lastColumn=Math.min(grid.w,(int)Math.ceil((view.worldX(view.w())-grid.x)/grid.step));
            cachedRow=-1;
        }
        for (int y=y0;y<end;y+=pitch) {
            int bottom=Math.min(y+pitch,end);
            double center=(y+bottom)*.5;
            classify(view,view.worldZ(center));
            spans(canvas,red,false,center,bottom-y);
            spans(canvas,blue,true,center,bottom-y);
            if (live) {
                horizontal(canvas,lastRed,blue,y);
                horizontal(canvas,lastBlue,red,y);
                front.advance(canvas,y);
                lastRed.clear(); lastRed.or(red);
                lastBlue.clear(); lastBlue.or(blue);
            }
            hatch.advance(canvas,y);
        }
        hatch.advance(canvas,end);
        front.advance(canvas,end);
        for (var entry:borders.entrySet()) {
            var edge=entry.getKey();
            int side=entry.getValue();
            view.border(canvas,view.x(edge.ax()),view.y(edge.az()),view.x(edge.bx()),view.y(edge.bz()),
                    side==1 ? RED : side==2 ? BLUE : 0xf8b184,side==3 && !live);
        }
        for(int i=0,j=11;i<12;j=i++)
            view.border(canvas,view.x(region.x[j]),view.y(region.z[j]),view.x(region.x[i]),view.y(region.z[i]),RED,true);
    }

    private void spans(ThreatCanvas c,BitSet bits,boolean ally,double y,int height) {
        for (int i=bits.nextSetBit(0);i>=0;) {
            int j=bits.nextClearBit(i);
            c.mapLine(i,y,j,y,height,ally?0x4999ed:0xda414a,ally?.25f:22f/255);
            if (!ally) hatch.interval(i,j,y);
            else if (live) {
                if (i>0 && red.get(i-1)) front.edge(i);
                if (red.get(j)) front.edge(j);
            }
            i=bits.nextSetBit(j);
        }
    }
    private void horizontal(ThreatCanvas c,BitSet previous,BitSet current,int y) {
        crossings.clear(); crossings.or(previous); crossings.and(current);
        for (int i=crossings.nextSetBit(0);i>=0;) {
            int j=crossings.nextClearBit(i);
            XaeroViewport.front(c,i,y,j,y,BLUE);
            i=crossings.nextSetBit(j);
        }
    }
    private static int clip(double x,int width) {
        return (int)Math.max(0,Math.min(width,Math.round(x)));
    }
    private void spanPairs(BitSet bits,int n,XaeroViewport view) {
        Arrays.sort(intersections,0,n);
        for (int i=0;i+1<n;i+=2)
            bits.set(clip(view.x(intersections[i]),view.w()),clip(view.x(intersections[i+1]),view.w()));
    }
    private void classify(XaeroViewport view,double z) {
        land.clear(); blue.clear(); red.clear();
        int n=0;
        for(int i=0,j=11;i<12;j=i++) {
            double a=region.z[j], b=region.z[i];
            if ((a>z)!=(b>z))
                intersections[n++]=region.x[j]+(z-a)*(region.x[i]-region.x[j])/(b-a);
        }
        spanPairs(land,n,view);
        if (land.isEmpty()) return;
        cut(view,z,region.exclusions);
        cut(view,z,region.holes);
        if (live) {
            int row=(int)Math.floor((z-grid.z)/grid.step);
            if (row>=0 && row<grid.h && firstColumn<lastColumn) {
                if (row!=cachedRow) projectGridRow(view,row);
                blue.or(gridPixels);
            }
        } else for(int[] p:held) {
            n=0;
            for(int i=0,j=p.length-2;i<p.length;j=i,i+=2) {
                double a=p[j+1], b=p[i+1];
                if ((a>z)!=(b>z)) intersections[n++]=p[j]+(z-a)*(p[i]-p[j])/(b-a);
            }
            spanPairs(blue,n,view);
        }
        blue.and(land);
        red.or(land); red.andNot(blue);
    }
    // At high zoom many GUI rows share one ownership row. Build just the visible slice once.
    private void projectGridRow(XaeroViewport view,int row) {
        cachedRow=row;
        gridPixels.clear();
        int start=row*grid.w,end=start+lastColumn;
        for(int i=grid.blue.nextSetBit(start+firstColumn);i>=0 && i<end;) {
            int j=Math.min(end,grid.blue.nextClearBit(i));
            int a=clip(view.x(grid.x+(i-start)*(double)grid.step),view.w());
            int b=clip(view.x(grid.x+(j-start)*(double)grid.step),view.w());
            if (b>a) gridPixels.set(a,b);
            i=grid.blue.nextSetBit(j);
        }
    }
    private void cut(XaeroViewport view,double z,List<net.minecraft.world.phys.Vec3> holes) {
        for (int i=0;i<holes.size();i++) {
            var hole=holes.get(i);
            double dz=z-hole.z;
            if (Math.abs(dz)>=hole.y) continue;
            double r=Math.sqrt(hole.y*hole.y-dz*dz);
            land.clear(clip(view.x(hole.x-r),view.w()),clip(view.x(hole.x+r),view.w()));
        }
    }
}
