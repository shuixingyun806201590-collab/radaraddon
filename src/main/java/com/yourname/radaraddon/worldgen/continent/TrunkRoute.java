package com.yourname.radaraddon.worldgen.continent;

import java.util.List;
import static java.lang.Math.*;

/** Temporary station data owned by one guide build. Adjacent alignments share abutments and grade limits. */
final class TrunkRoute {
    private final int a,b,last;
    private final int[] x,z,y,end,depth;
    private final boolean[] water;
    private final double nx,nz;

    TrunkRoute(int a,int b,int[] x,int[] z,int[] y,double nx,double nz) {
        this.a=a; this.b=b; this.x=x; this.z=z; this.y=y;
        this.nx=nx; this.nz=nz;
        last=x.length-1;
        end=new int[last]; depth=new int[last]; water=new boolean[last];
    }

    boolean crossings(int[] wet,int[] bottom,boolean[] openWater,WonderLayout wonders) {
        for(int i=0;i<last;) {
            if(wet[i]==0) { i++;continue; }
            int j=i+1,level=wet[i],bed=bottom[i];
            while(j<last && (wet[j]!=0 || j+1<last && wet[j+1]!=0)) {
                level=max(level,wet[j]); bed=min(bed,bottom[j]); j++;
            }
            if(i==0 || j==last) return false;
            // A bridge is straight. Reject a chord through protected rock even if the surveyed banks are clear.
            for(int s=0;s<=j-i;s++)
                if(wonders.at(x[i]+(x[j]-x[i])*s/(j-i),z[i]+(z[j]-z[i])*s/(j-i),56)!=null) return false;
            int span=(int)round(hypot(x[j]-x[i],z[j]-z[i]));
            // Measure the natural ravine before grading. Never infer a gorge from a raised shipping deck.
            int relief=min(y[i],y[j])-level;
            boolean gorge=relief>=24 && span>=60 && span<=120;
            for(int k=i;k<j;k++) if(openWater[k]) gorge=false;
            // Only the navigable main span needs shipping clearance. A short rail truss
            // over a stream shares its road alignment, not a deep-water approach ramp.
            int clearance=!gorge && span>=110?65:10;
            int deck=max(max(y[i],y[j]),level+clearance);
            if(deck>245) return false;
            for(int k=i;k<=j;k++) y[k]=deck;
            end[i]=j; depth[i]=gorge?relief:deck-bed; water[i]=!gorge;
            i=j;
        }
        // Dry valley: preserve the cut under the chord instead of filling it with an embankment.
        for(int i=1;i+3<last;i++) {
            if(end[i]!=0 || end[i-1]!=0 || end[i+1]!=0 || end[i+2]!=0
                    || wet[i-1]!=0 || wet[i]!=0 || wet[i+1]!=0 || wet[i+2]!=0) continue;
            int low=min(y[i+1],y[i+2]),h=min(y[i],y[i+3]);
            if(h-low<24 || hypot(x[i+3]-x[i],z[i+3]-z[i])>120) continue;
            end[i]=i+3; depth[i]=h-low;
            h=max(y[i],y[i+3]);
            for(int k=i;k<=i+3;k++)y[k]=h;
            i+=3;
        }
        return true;
    }

    private int[] samples;

    void markDry(ContinentGuide g,int[] wet) {
        for(int i=1;i+3<last;i++) {
            double erosion=g.erosion(x[i],z[i]);
            if(erosion<-.38 || erosion>-.06 || g.lift(x[i],z[i])>20 || !dryChord(i,wet)) continue;
            if(samples==null) samples=new int[last+1];
            for(int k=i;k<=i+3;k++) samples[k]=-1;
        }
    }

    int stations(int[] xs,int[] zs,int n,int limit) {
        if(samples==null) return n;
        for(int i=1;i<last;i++) if(samples[i]<0 && n<limit) {
            xs[n]=x[i]; zs[n]=z[i]; samples[i]=++n;
        }
        return n;
    }

    int arches(int[] heights,ContinentGuideBuilder.Ground survey,int limit) {
        if(samples==null) return 0;
        int used=0;
        for(int i=1;i<last;i++) samples[i]=samples[i]>0?heights[samples[i]]:Integer.MIN_VALUE;
        for(int i=1;i+3<last && used+4<=limit;i++) {
            if(min(min(samples[i],samples[i+3]),min(samples[i+1],samples[i+2]))<0 || relief(samples,i)<24) continue;
            if(!dryChord(i,null)) continue;
            used+=4;
            if(surveyArch(i,samples,survey)) i+=3;
        }
        return used;
    }

    boolean dryChord(int i,int[] wet) {
        for(int k=i-1;k<=i+3;k++) if((wet!=null && wet[k]!=0) || end[k]!=0) return false;
        for(int k=1;k<=2;k++)
            if(hypot(x[i+k]-x[i]-(x[i+3]-x[i])*k/3.,z[i+k]-z[i]-(z[i+3]-z[i])*k/3.)>2) return false;
        return true;
    }

    static int relief(int[] heights,int i) {
        return min(heights[i],heights[i+3])-min(heights[i+1],heights[i+2]);
    }

    boolean surveyArch(int i,int[] road,ContinentGuideBuilder.Ground survey) {
        int[] rail=new int[4];
        for(int k=0;k<4;k++) rail[k]=survey.top(x[i+k]+(int)round(nx*18),z[i+k]+(int)round(nz*18));
        int drop=min(relief(road,i),relief(rail,0));
        int deck=max(max(road[i],road[i+3]),max(rail[0],rail[3]));
        int low=min(min(road[i],road[i+3]),min(rail[0],rail[3]));
        if(drop<24 || deck>245 || deck-low>14) return false;
        end[i]=i+3;
        depth[i]=drop;
        for(int k=i;k<=i+3;k++) y[k]=deck;
        return true;
    }

    boolean grade(int[] hubs) {
        y[0]=max(hubs[a],y[0]); y[last]=max(hubs[b],y[last]);
        for(int i=0;i<last;) {
            int j=end[i]>0 ? end[i] : i+1;
            y[j]=max(y[j],y[i]-(end[i]>0?0:3));
            i=j;
        }
        for(int i=last-1;i>=0;i--) {
            int j=end[i]>0 ? end[i] : i+1;
            y[i]=max(y[i],y[j]-(end[i]>0?0:3));
        }
        boolean changed=hubs[a]<y[0] || hubs[b]<y[last];
        hubs[a]=y[0];hubs[b]=y[last];
        return changed;
    }

    void emit(List<TrunkSegment> out,ContinentTrunkNet roads) {
        boolean rail=roads!=null;
        int[] ax=x,az=z,h=y;
        if(rail) {
            ax=x.clone();az=z.clone();h=y.clone();
            for(int i=1;i<last;i++) {
                ax[i]+=(int)round(nx*18); az[i]+=(int)round(nz*18);
            }
            // Check actual projected pavement, including unrelated routes and diagonal approaches.
            // Raise the two endpoints together. A span is one rigid edge, never two independent ramps.
            for(int i=0;i<last;) {
                int j=end[i]>0 ? end[i] : i+1;
                int n=(int)ceil(hypot(ax[j]-ax[i],az[j]-az[i])/4);
                for(int k=0;k<=n;k++) {
                    int u=ax[i]+(ax[j]-ax[i])*k/n,v=az[i]+(az[j]-az[i])*k/n;
                    var under=roads.nearest(u,v,13,false);
                    if(under==null) continue;
                    int floor=under.height(u,v)+11;
                    h[i]=max(h[i],floor);h[j]=max(h[j],floor);
                }
                i=j;
            }
            h[0]=max(h[0],y[0]+12);h[last]=max(h[last],y[last]+12);
            for(int i=0;i<last;) {
                int j=end[i]>0?end[i]:i+1;
                h[j]=max(h[j],h[i]-(end[i]>0?0:3));i=j;
            }
            for(int i=last-1;i>=0;i--) {
                int j=end[i]>0?end[i]:i+1;
                h[i]=max(h[i],h[j]-(end[i]>0?0:3));
            }
        }
        int station=0;
        for(int i=0;i<last;) {
            boolean bridge=end[i]>0;
            int j=bridge?end[i]:i+1;
            int len=(int)round(hypot(ax[j]-ax[i],az[j]-az[i]));
            TrunkBridgeSpan span=bridge ? new TrunkBridgeSpan(ax[i],az[i],ax[j],az[j],h[i],depth[i],
                    TrunkBridgeSpan.classify(rail,len,depth[i],water[i])) : null;
            out.add(new TrunkSegment(ax[i],az[i],ax[j],az[j],h[i],h[j],station,rail,span));
            station+=len;i=j;
        }
    }
}
