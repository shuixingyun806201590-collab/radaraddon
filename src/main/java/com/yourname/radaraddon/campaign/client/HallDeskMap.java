package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.OperationGeometry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Reduce the strategic map to a few strokes for the desk. Never samples a level or uploads a texture. */
final class HallDeskMap {
    private static final int SIZE = OperationGeometry.RELIEF;
    private static final int LIMIT = 144;
    private double left = Double.POSITIVE_INFINITY, top = Double.POSITIVE_INFINITY;
    private double right = Double.NEGATIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
    private final List<HallContour> strokes = new ArrayList<>();
    private final List<int[]> borders = new ArrayList<>();

    HallDeskMap(CompoundTag intel, CompoundTag atlas, Collection<BlockPos> cities) {
        for (BlockPos city : cities) include(city.getX(), city.getZ());
        var relief = atlas.getCompound("relief");
        byte[] pixels = relief.getByteArray("image");
        double x=relief.getDouble("x"), z=relief.getDouble("z");
        double width=relief.getDouble("w"), height=relief.getDouble("h");
        if (pixels.length == SIZE*SIZE && width>0 && height>0 && Double.isFinite(x+z+width+height)) {
            include(x,z);
            include(x+width,z+height);
            // Complete coast first. Reduce resolution rather than clipping part of a long coastline.
            for (int scale=4; scale>0; scale--) {
                strokes.clear();
                trace(pixels,x,z,width,height,7*scale,4*scale,2);
                if (strokes.size() <= LIMIT) break;
            }
            int coast = strokes.size();
            trace(pixels,x,z,width,height,21,12,4);
            if (strokes.size()>LIMIT) strokes.subList(coast,strokes.size()).clear();
            if (!strokes.isEmpty()) return;
        }
        for (Tag tag : intel.getList("regions",Tag.TAG_COMPOUND)) {
            var region=(CompoundTag)tag;
            if (!region.contains("x11") || !region.contains("z11")) continue;
            int[] polygon=new int[24];
            for (int i=0; i<12; i++) {
                polygon[2*i]=(int)Math.round(region.getDouble("x"+i));
                polygon[2*i+1]=(int)Math.round(region.getDouble("z"+i));
            }
            borders.add(polygon);
        }
        if (borders.isEmpty()) {
            var regions=atlas.getList("regions",Tag.TAG_INT_ARRAY);
            for (int i=0; i<regions.size(); i++) borders.add(regions.getIntArray(i));
        }
        for (var p:borders) for(int i=1;i<p.length;i+=2) include(p[i-1],p[i]);
        for (var p:borders) {
            if (p.length<6 || p.length%2!=0) continue;
            for (int i=0,j=p.length-2;i<p.length && strokes.size()<LIMIT;j=i,i+=2)
                strokes.add(new HallContour(u(p[j]),v(p[j+1]),u(p[i]),v(p[i+1]),false));
        }
    }

    private void include(double x,double z) {
        left=Math.min(left,x); top=Math.min(top,z);
        right=Math.max(right,x); bottom=Math.max(bottom,z);
    }
    private static float project(double value,double lo,double hi) {
        if (hi<lo) return -1;
        return hi<=lo ? .5f : (float)(.05+.9*Math.min(1,Math.max(0,(value-lo)/(hi-lo))));
    }
    float u(double x) { return project(x,left,right); }
    float v(double z) { return project(z,top,bottom); }
    List<HallContour> lines() { return List.copyOf(strokes); }

    private static boolean inside(byte[] pixels,int i,int j,int cols,int rows,int band) {
        // OperationAtlas: 0/1 sea, 2..5 distance inland, 6 inland waterways.
        return pixels[(j*(SIZE-1)/rows)*SIZE+i*(SIZE-1)/cols]>=band;
    }
    private void trace(byte[] pixels,double x,double z,double w,double h,int cols,int rows,int band) {
        for (int j=0; j<rows; j++) for (int i=0; i<cols; i++) {
            boolean a=inside(pixels,i,j,cols,rows,band), b=inside(pixels,i+1,j,cols,rows,band);
            boolean c=inside(pixels,i+1,j+1,cols,rows,band), d=inside(pixels,i,j+1,cols,rows,band);
            if (a==b && b==c && c==d) continue;
            float l=u(x+i*w/cols), r=u(x+(i+1)*w/cols), t=v(z+j*h/rows), f=v(z+(j+1)*h/rows);
            float midX=(l+r)*.5f, midY=(t+f)*.5f;
            boolean coast=band==2;
            if (a!=b) {
                if (b!=c) strokes.add(new HallContour(midX,t,r,midY,coast));
                else if (c!=d) strokes.add(new HallContour(midX,t,midX,f,coast));
                else strokes.add(new HallContour(midX,t,l,midY,coast));
            } else if (b!=c) {
                if (c!=d) strokes.add(new HallContour(r,midY,midX,f,coast));
                else strokes.add(new HallContour(r,midY,l,midY,coast));
            }
            if (c!=d && d!=a) strokes.add(new HallContour(midX,f,l,midY,coast));
            if (strokes.size()>LIMIT) return;
        }
    }
}
