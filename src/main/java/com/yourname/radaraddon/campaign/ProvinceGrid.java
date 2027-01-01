package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.worldgen.continent.*;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** Owned by one server save. Terrain sampling uses immutable copies and never requests chunks. */
final class ProvinceGrid {
    private static final int MAX_CELLS = 262144;
    private static final int LEGACY_CELLS = 524288;
    final int x,z,w,h,step;
    final long key;
    final int[] sites;
    final BitSet land=new BitSet(),urban=new BitSet(),blue=new BitSet(),origins=new BitSet();
    final byte[] district;
    final int[] total=new int[64],held=new int[64];
    private BitSet reachable;
    private CompoundTag cached;
    private long cityMask;
    private boolean initialized;
    static boolean validSnapshot(CompoundTag t){
        int w=t.getInt("w"),h=t.getInt("h"),step=t.getInt("step");
        if(w<=0||h<=0||(long)w*h>LEGACY_CELLS||step<32||step%16!=0
                ||!t.contains("x",3)||!t.contains("z",3)||!t.contains("bits",12))return false;
        long[] bits=t.getLongArray("bits");
        return bits.length<=(w*h+63)/64 && BitSet.valueOf(bits).length()<=w*h;
    }

    ProvinceGrid(CampaignRegion r,ContinentGuide guide,int[] sites,long key){
        this(r,guide,sites,key,0);
    }
    ProvinceGrid(CampaignRegion r,ContinentGuide guide,int[] sites,long key,int previousStep){
        this.key=key;this.sites=sites;
        x=(int)Math.floor(Arrays.stream(r.x).min().orElseThrow());
        z=(int)Math.floor(Arrays.stream(r.z).min().orElseThrow());
        int a=(int)Math.ceil(Arrays.stream(r.x).max().orElseThrow())-x;
        int b=(int)Math.ceil(Arrays.stream(r.z).max().orElseThrow())-z;
        // Preserve the layout of existing saves, including narrow control corridors.
        int size=32;
        while((a/(long)size+1)*(b/(long)size+1)>MAX_CELLS)size+=16;
        if(previousStep>=32 && previousStep<size && (a/(long)previousStep+1)*(b/(long)previousStep+1)<=LEGACY_CELLS)
            size=previousStep;
        step=size;w=a/step+1;h=b/step+1;
        district=new byte[w*h];Arrays.fill(district,(byte)-1);
        var difficult=WonderLayout.difficult(guide);
        double[] water=new double[6];
        for(int k=0;k<w*h;k++){
            if((k&1023)==0 && Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
            int px=worldX(k),pz=worldZ(k);
            if(!r.contains(px,pz))continue;
            double best=Double.POSITIVE_INFINITY;int cur=-1;
            for(int n=0;n<sites.length;n+=4){
                double dx=sites[n+1]-px,dz=sites[n+2]-pz,ds=dx*dx+dz*dz;
                if(ds<best){best=ds;cur=n;}
            }
            if(cur<0)continue;
            int id=sites[cur],radius=sites[cur+3];
            boolean city=best<=radius*(double)radius;
            if(!city && guide!=null && guide.trunks().reserved(px,pz,6))continue;
            if(!city && (guide!=null && (guide.coast(px,pz)<0 || guide.water(px,pz,water)&&water[0]<0)
                    || difficult.test(px,pz)))continue;
            district[k]=(byte)id;land.set(k);total[id]++;
            if(city)urban.set(k);
        }
    }
    int worldX(int k){return x+(k%w)*step+step/2;}
    int worldZ(int k){return z+(k/w)*step+step/2;}
    int index(int px,int pz){
        int a=Math.floorDiv(px-x,step),b=Math.floorDiv(pz-z,step);
        return a<0||a>=w||b<0||b>=h?-1:b*w+a;
    }
    boolean controls(int px,int pz){int k=index(px,pz);return k>=0 && blue.get(k);}
    /** A coastal installation may occupy a cell whose centre samples the sea. */
    void node(int px,int pz,int id){
        int k=index(px,pz);
        if(k<0 || id<0 || land.get(k))return;
        district[k]=(byte)id;land.set(k);total[id]++;
    }
    void restore(CompoundTag t,BitSet legacy){
        if(t.getInt("w")==w && t.getInt("h")==h && t.getInt("x")==x && t.getInt("z")==z && t.getInt("step")==step)
            blue.or(BitSet.valueOf(t.getLongArray("bits")));
        blue.and(land);
        for(int k=land.nextSetBit(0);k>=0;k=land.nextSetBit(k+1)){
            int id=district[k];if(legacy.get(id))blue.set(k);
            if(blue.get(k))held[id]++;
        }
    }
    boolean set(int k,boolean ally){
        if(k<0||!land.get(k)||blue.get(k)==ally)return false;
        blue.set(k,ally);held[district[k]]+=ally?1:-1;cached=null;reachable=null;return true;
    }
    void cities(long mask){
        if(initialized && mask==cityMask)return;
        initialized=true;
        cityMask=mask;origins.clear();reachable=null;
        for(int k=urban.nextSetBit(0);k>=0;k=urban.nextSetBit(k+1)){
            boolean ours=(mask&(1L<<district[k]))!=0;
            set(k,ours);if(ours)origins.set(k);
        }
    }
    boolean path(int id,int px,int pz,int radius){
        if(origins.isEmpty())return false;
        if(reachable==null)reachable=ControlGrid.connected(blue,origins,w,h);
        int k=index(px,pz);
        if(k<0)return false;
        int span=2+radius/step;
        for(int row=Math.max(0,k/w-span);row<=Math.min(h-1,k/w+span);row++){
            int end=row*w+Math.min(w-1,k%w+span);
            for(int a=reachable.nextSetBit(row*w+Math.max(0,k%w-span));a>=0&&a<=end;a=reachable.nextSetBit(a+1))
                if(district[a]==id && Math.hypot(worldX(a)-px,worldZ(a)-pz)<=radius+step)return true;
        }
        return false;
    }
    CompoundTag snapshot(){
        if(cached==null){
            cached=new CompoundTag();
            cached.putInt("x",x);cached.putInt("z",z);cached.putInt("w",w);cached.putInt("h",h);
            cached.putInt("step",step);cached.putLongArray("bits",blue.toLongArray());
        }
        return cached;
    }
}
