package com.yourname.radaraddon.worldgen.continent;

import java.util.List;
import static java.lang.Math.*;

/** Temporary station data owned by one guide build. Adjacent alignments share abutments and grade limits. */
final class TrunkRoute {
    final int last,tier;
    final int[] x,z,y,end,hub;
    private final int[] depth;
    private final boolean[] water;
    private final java.util.BitSet cables=new java.util.BitSet();

    TrunkRoute(int tier,int[] x,int[] z,int[] y) {
        this.tier=tier; this.x=x; this.z=z; this.y=y;
        last=x.length-1;
        end=new int[last]; depth=new int[last]; water=new boolean[last];
        hub=new int[last+1];
    }

    int farBank(int[] wet,int i) {
        int j=i+1;
        while(j<last && (wet[j]!=0 || j+1<last && wet[j+1]!=0)) j++;
        return j;
    }

    int next(int i) { return end[i]==0?i+1:end[i]; }

    // Test the final chord angles after replacing water crossings by straight bridges.
    boolean smoothRail() {
        for(int a=0,b=next(0);b<last;a=b,b=next(b)) {
            int c=next(b);
            double dx=x[b]-x[a],dz=z[b]-z[a],ux=x[c]-x[b],uz=z[c]-z[b];
            double one=hypot(dx,dz),two=hypot(ux,uz);
            if(min(one,two)<1 || (dx*ux+dz*uz)/(one*two)<cos(min(.40,min(one,two)/90))) return false;
        }
        return true;
    }

    void raiseShippingDeck(int i,int level) {
        cables.set(i);
        int deck=max(y[i],level+65);
        depth[i]+=deck-y[i];
        for(int k=i;k<=end[i];k++) y[k]=deck;
    }

    boolean crossings(int[] wet,int[] bottom,boolean[] openWater,WonderLayout wonders) {
        for(int i=0;i<last;) {
            if(wet[i]==0) { i++;continue; }
            int j=farBank(wet,i),level=wet[i],bed=bottom[i];
            for(int k=i+1;k<j;k++) {
                level=max(level,wet[k]); bed=min(bed,bottom[k]);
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
            // Only the two globally selected navigation channels receive high approaches.
            int clearance=tier==TrunkSegment.RURAL?5:10;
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
            if(!dryChord(i,wet) || h-low<24 || hypot(x[i+3]-x[i],z[i+3]-z[i])>120) continue;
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
        for(int k=i-1;k<=i+3;k++) if((wet!=null && wet[k]!=0) || end[k]!=0 || hub[k]!=0) return false;
        for(int k=1;k<=2;k++)
            if(hypot(x[i+k]-x[i]-(x[i+3]-x[i])*k/3.,z[i+k]-z[i]-(z[i+3]-z[i])*k/3.)>2) return false;
        return true;
    }

    static int relief(int[] heights,int i) {
        return min(heights[i],heights[i+3])-min(heights[i+1],heights[i+2]);
    }

    boolean surveyArch(int i,int[] road,ContinentGuideBuilder.Ground survey) {
        double len=max(1,hypot(x[i+3]-x[i],z[i+3]-z[i]));
        int[] shoulder=new int[4];
        for(int k=0;k<4;k++) shoulder[k]=survey.top(x[i+k]+(int)round((z[i]-z[i+3])*9/len),z[i+k]+(int)round((x[i+3]-x[i])*9/len));
        int drop=min(relief(road,i),relief(shoulder,0));
        int deck=max(max(road[i],road[i+3]),max(shoulder[0],shoulder[3]));
        int low=min(min(road[i],road[i+3]),min(shoulder[0],shoulder[3]));
        if(drop<24 || deck>245 || deck-low>14) return false;
        if(tier==TrunkSegment.RAIL) {
            end[i]=i+3;
            boolean smooth=smoothRail();
            end[i]=0;
            if(!smooth) return false;
        }
        end[i]=i+3;
        depth[i]=drop;
        for(int k=i;k<=i+3;k++) y[k]=deck;
        return true;
    }

    boolean grade(int[] hubs) {
        for(int i=0;i<=last;i++) if(hub[i]!=0) y[i]=max(hubs[hub[i]],y[i]);
        gradeLine(y);
        boolean changed=false;
        for(int i=0;i<=last;i++) if(hub[i]!=0 && hubs[hub[i]]<y[i]) {
            hubs[hub[i]]=y[i];
            changed=true;
        }
        return changed;
    }

    private void gradeLine(int[] h) {
        int limit=tier==TrunkSegment.RAIL?2:3;
        for(int i=0;i<last;i=next(i)) {
            int j=next(i);
            h[j]=max(h[j],h[i]-(end[i]>0?0:limit));
        }
        for(int i=last-1;i>=0;i--)
            h[i]=max(h[i],h[next(i)]-(end[i]>0?0:limit));
    }

    void clearRoads(ContinentTrunkNet roads) {
        // Check actual projected pavement, including unrelated routes and diagonal approaches.
        // Raise the two endpoints together. A span is one rigid edge, never two independent ramps.
        for(int i=0;i<last;) {
            int j=end[i]>0 ? end[i] : i+1;
            int n=(int)ceil(hypot(x[j]-x[i],z[j]-z[i])/4);
            for(int k=0;k<=n;k++) {
                int u=x[i]+(x[j]-x[i])*k/n,v=z[i]+(z[j]-z[i])*k/n;
                var under=roads.nearest(u,v,16,false);
                if(under==null) continue;
                int floor=under.height(u,v)+11;
                y[i]=max(y[i],floor);y[j]=max(y[j],floor);
            }
            i=j;
        }
    }

    void emit(List<TrunkSegment> out) {
        boolean rail=tier==TrunkSegment.RAIL;
        int[] h=y;
        int station=0;
        for(int i=0;i<last;) {
            if(!rail && hub[i]!=0) station=0;
            boolean bridge=end[i]>0;
            int j=bridge?end[i]:i+1;
            int len=(int)round(hypot(x[j]-x[i],z[j]-z[i]));
            TrunkBridgeSpan span=bridge ? new TrunkBridgeSpan(x[i],z[i],x[j],z[j],h[i],depth[i],
                    kind(i,len,rail)) : null;
            out.add(new TrunkSegment(x[i],z[i],x[j],z[j],h[i],h[j],station,rail,span,tier));
            station+=len;i=j;
        }
    }

    private int kind(int i,int length,boolean rail) {
        int type=TrunkBridgeSpan.classify(rail,length,depth[i],water[i]);
        return type==TrunkBridgeSpan.H2 && !cables.get(i) ? TrunkBridgeSpan.H1 : type;
    }
}
