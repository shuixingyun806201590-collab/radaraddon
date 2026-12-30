package com.yourname.radaraddon.vessel;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;

import static com.yourname.radaraddon.vessel.VesselCells.*;
import static com.yourname.radaraddon.vessel.VesselLight.*;

public record VesselLights(List<VesselLight> lamps,boolean colored,VesselLight[] candidates) {
    public static VesselLights extract(VesselCells cells) {return extract(cells,true);}
    public static VesselLights extract(VesselCells cells,boolean root) {
        var lit=new Int2IntOpenHashMap();
        lit.defaultReturnValue(-1);
        int[] keys=cells.positions(), m=cells.materials();
        var lamps=new ArrayList<VesselLight>();
        boolean red=false,green=false;
        for (int i=0;i<keys.length;i++) {
            int effect=cells.effects()[i]&255, k=keys[i];
            if ((effect&15)>0) {
                lit.put(k,i);
                int r=m[i]>>16&255,g=m[i]>>8&255,b=m[i]&255;
                red|=r>1.45*g && r>1.45*b;
                green|=g>1.3*r && g>1.3*b;
            }
            int face=(effect>>4)-1;
            if (face>=0 && face<6 && lamps.size()<16)
                lamps.add(surface(k,m[i],face,.4f,0xff9c4c,EXHAUST));
        }
        var group=new IntArrayList();
        for (int key:keys) {
            int seed=lit.remove(key);
            if (seed<0 || lamps.size()>=64) continue;
            group.clear();
            group.add(seed);
            int rgb=m[seed]&MASK;
            double x=0,y=0,z=0,weight=0;
            for (int j=0;j<group.size();j++) {
                int i=group.getInt(j), k=keys[i], w=cells.effects()[i]&15;
                x+=axis(k,0)*w; y+=axis(k,1)*w; z+=axis(k,2)*w; weight+=w;
                for (int f=0;f<6;f++) {
                    int adj=neighbor(k,f/2,(f&1)*2-1), n=lit.get(adj);
                    if (n>=0 && (m[n]&MASK)==rgb) { lit.remove(adj); group.add(n); }
                }
            }
            x/=weight; y/=weight; z/=weight;
            // A concave ring can have an empty centroid. Clamp to the nearest real member in that case.
            double best=Double.MAX_VALUE;
            int nearest=key;
            for (int j=0;j<group.size();j++) {
                int k=keys[group.getInt(j)];
                double d=sq(x-axis(k,0))+sq(y-axis(k,1))+sq(z-axis(k,2));
                if (d<best) { best=d; nearest=k; }
            }
            if (best>.25) { x=axis(nearest,0); y=axis(nearest,1); z=axis(nearest,2); }
            lamps.add(new VesselLight((float)x+.5f,(float)y+.5f,(float)z+.5f,rgb,LAMP,
                    (float)Math.min(1,.4+weight/25)));
        }
        return new VesselLights(List.copyOf(lamps),red && green,root && keys.length>0
                ? anchors(keys,m,lamps.stream().anyMatch(l->l.type()==EXHAUST)) : new VesselLight[0]);
    }

    // 160..223: four local headings, sixteen roles each. A changed contact only changes the shader mask.
    private static VesselLight[] anchors(int[] keys,int[] m,boolean nozzles) {
        var out=new ArrayList<VesselLight>();
        int[] face={4,1,5,0}; // north, east, south, west
        int[] lo={1024,1024,1024},hi={0,0,0};
        for(int k:keys)for(int a=0;a<3;a++){
            lo[a]=Math.min(lo[a],axis(k,a));
            hi[a]=Math.max(hi[a],axis(k,a));
        }
        for(int h=0;h<4;h++){
            int tag=160+16*h,front=face[h],rear=front^1;
            for(int side=0;side<2;side++){
                int rim=face[(h+(side==0?3:1))&3],rgb=side==0?0xff2620:0x27ff75;
                out.add(extreme(keys,m,rim,rgb,tag+side)); // wings
                out.add(near(keys,m,lo,hi,rim,front,.24,.52,.58,rgb,tag+3+side)); // cabin
                out.add(near(keys,m,lo,hi,rim,front,.23,.74,.49,rgb,tag+5+side)); // bridge
                out.add(near(keys,m,lo,hi,rim,front,.35,.43,1,0xfff6db,tag+9+side));
                out.add(near(keys,m,lo,hi,rim,front,.35,.43,0,0x9c1713,tag+11+side));
            }
            out.add(extreme(keys,m,rear,0xffffff,tag+2));
            out.add(extreme(keys,m,3,0xffffff,tag+7)); // mast / dorsal beacon
            out.add(near(keys,m,lo,hi,front^1,front,0,.12,1,0xfff9dd,tag+8));
            out.add(extreme(keys,m,front,0xfff7d9,tag+13)); // bow
            if (!nozzles) out.add(extreme(keys,m,rear,0xff9442,tag+14));
        }
        return out.toArray(VesselLight[]::new);
    }

    private static VesselLight near(int[] keys,int[] m,int[] lo,int[] hi,int rim,int front,
                                    double spread,double height,double reach,int rgb,int tag){
        int f=front/2,r=2-f;
        double width=(hi[r]-lo[r]+1),length=hi[f]-lo[f]+1;
        double across=.5+((rim&1)==0?-spread:spread),along=(front&1)==0?1-reach:reach;
        // Keep matching lights on real hull cells, even for a hollow bow or an off-centre bridge.
        int best=0;
        double d=Double.MAX_VALUE;
        for(int i=0;i<keys.length;i++){
            int k=keys[i];
            double score=sq((axis(k,r)-lo[r]+.5)/width-across)
                    +sq((axis(k,1)-lo[1]+.5)/(hi[1]-lo[1]+1)-height)
                    +sq((axis(k,f)-lo[f]+.5)/length-along)*(reach==0 || reach==1 ? 9:1);
            if(score<d){d=score;best=i;}
        }
        return surface(keys[best],m[best],reach==1?front:reach==0?front^1:rim,.04f,rgb,tag);
    }

    private static double sq(double n) { return n*n; }
    private static VesselLight extreme(int[] keys,int[] m,int face,int rgb,int type) {
        int a=face/2, sign=(face&1)*2-1, along=a==0?2:0;
        int best=-1025, top=-1; double sum=0; int n=0;
        for (int k:keys) {
            int value=sign*axis(k,a), h=axis(k,1);
            if (value>best || value==best && h>top) { best=value; top=h; sum=0; n=0; }
            if (value==best && h==top) { sum+=axis(k,along); n++; }
        }
        int index=0; double d=Double.MAX_VALUE;
        for (int i=0;i<keys.length;i++) {
            int k=keys[i];
            if (sign*axis(k,a)!=best || axis(k,1)!=top) continue;
            double delta=Math.abs(axis(k,along)-sum/n);
            if (delta<d) { d=delta; index=i; }
        }
        return surface(keys[index],m[index],face,.025f,rgb,type);
    }
    private static VesselLight surface(int k,int m,int face,float offset,int rgb,int type) {
        float[] point=new float[3];
        for (int a=0;a<3;a++) {
            int side=face&1;
            point[a]=axis(k,a)+(face/2==a ? edge(m,a,side)+offset*(side*2-1)
                    : (edge(m,a,0)+edge(m,a,1))*.5f);
        }
        return new VesselLight(point[0],point[1],point[2],rgb,type,1);
    }
}
