package com.yourname.radaraddon.worldgen.continent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static java.lang.Math.*;

/** One survey of the finished hydrology. Route costs use guide samples. Only shortlisted dry cuts need raw height columns. */
final class TrunkPlanner {
    private static final int STEP=32, HUB=2048, SIDE=19, BAND=2*SIDE+1;
    private final ContinentGuide g;
    private final WonderLayout wonders;
    private final double[] water=new double[6];
    private final List<TrunkRoute> routes=new ArrayList<>();

    private final ContinentGuideBuilder.Ground survey;
    private static final int MAX_COLUMNS=1024;

    private TrunkPlanner(ContinentGuide guide, ContinentGuideBuilder.Ground survey) {
        g=guide;
        this.survey=survey;
        // Select the same cores as the published guide, without caching this provisional layout
        // or selecting lookout sites before the alignments exist.
        wonders=new WonderLayout(guide,true);
    }

    static ContinentTrunkNet plan(ContinentGuide guide) { return plan(guide,null); }

    static ContinentTrunkNet plan(ContinentGuide guide,ContinentGuideBuilder.Ground survey) {
        return new TrunkPlanner(guide,survey).build();
    }

    private ContinentTrunkNet build() {
        int cols=(int)ceil(g.nx*g.cell/HUB), rows=(int)ceil(g.nz*g.cell/HUB);
        int n=cols*rows;
        int[] x=new int[n],z=new int[n],h=new int[n],group=new int[n];
        int count=0;
        for(int i=0;i<n;i++) {
            int cx=(int)g.x0+i%cols*HUB+HUB/2,cz=(int)g.z0+i/cols*HUB+HUB/2;
            double best=Double.POSITIVE_INFINITY;
            // One hub per occupied basin. Prefer gentle land and dry estuary approaches.
            for(int b=-768;b<=768;b+=128) for(int a=-768;a<=768;a+=128) {
                int u=cx+a,v=cz+b;
                double coast=g.coast(u,v);
                if(coast<176 || wonders.at(u,v,176)!=null || g.water(u,v,water)) continue;
                double cost=hypot(a,b)+9*g.lift(u,v)-min(90,g.erosion(u,v)*180)
                        +max(0,abs(coast-260)-150)*.015;
                if(cost<best) {
                    best=cost; x[i]=u; z[i]=v; h[i]=land(u,v);
                }
            }
            if(h[i]!=0) { group[i]=i; count++; }
        }
        if(count<2) return ContinentTrunkNet.EMPTY;

        // Connect adjacent basins first. Retain loops so one closed crossing does not isolate a coast.
        for(int i=0;i<n;i++) if(h[i]>0) {
            if(i%cols!=0 && h[i-1]!=0 && connect(x,z,i-1,i)) join(group,i-1,i);
            if(i>=cols && h[i-cols]!=0 && connect(x,z,i-cols,i)) join(group,i-cols,i);
        }
        // A peninsula or island can leave a gap in the lattice. Join components by the shortest valid link.
        boolean[] blocked=new boolean[n];
        for(;;) {
            int a=-1,b=-1;
            double best=12000;
            for(int i=0;i<n;i++) if(h[i]!=0 && !blocked[i])
                for(int k=0;k<n;k++) if(h[k]!=0 && group[k]!=group[i]) {
                    double r=hypot(x[k]-x[i],z[k]-z[i]);
                    if(r<best) {a=i;b=k;best=r;}
                }
            if(a<0) break;
            if(connect(x,z,a,b)) join(group,a,b);
            else blocked[a]=true;
        }
        if(survey!=null) surveyCuts();
        // Share the highest necessary approach at each junction before interpolating either mode.
        for(int pass=0;pass<=routes.size();pass++) {
            boolean raised=false;
            for(TrunkRoute r:routes) raised|=r.grade(h);
            if(!raised) break;
        }
        var segments=new ArrayList<TrunkSegment>();
        for(TrunkRoute r:routes) r.emit(segments,null);
        ContinentTrunkNet roads=new ContinentTrunkNet(segments);
        for(TrunkRoute r:routes) r.emit(segments,roads);
        protectCables(segments);
        return new ContinentTrunkNet(segments);
    }

    /** Exact 2D clearance after projecting every route, including rails of unrelated corridors. */
    static void protectCables(List<TrunkSegment> lines) {
        for(int i=0;i<lines.size();i++) {
            TrunkSegment s=lines.get(i);
            TrunkBridgeSpan span=s.span();
            if(span==null || span.kind()!=TrunkBridgeSpan.H2) continue;
            boolean safe=span.length()>=TrunkBridgeSpan.MIN_CABLE_LENGTH;
            for(int k=0;safe && k<lines.size();k++) {
                TrunkSegment r=lines.get(k);
                if(r.rail() && conflicts(s,r)) safe=false;
            }
            if(safe) continue;
            // Keep the existing grade, navigation clearance and approaches. Only the superstructure changes.
            TrunkBridgeSpan plain=new TrunkBridgeSpan(s.x0(),s.z0(),s.x1(),s.z1(),s.y0(),span.depth(),TrunkBridgeSpan.H1);
            lines.set(i,new TrunkSegment(s.x0(),s.z0(),s.x1(),s.z1(),s.y0(),s.y1(),s.station(),false,plain));
        }
    }

    private static double side(TrunkSegment a,int x,int z) {
        return (double)(a.x1()-a.x0())*(z-a.z0())-(double)(a.z1()-a.z0())*(x-a.x0());
    }

    static boolean conflicts(TrunkSegment a,TrunkSegment b) {
        final int gap=26;
        if(max(a.x0(),a.x1())+gap<=min(b.x0(),b.x1()) || min(a.x0(),a.x1())-gap>=max(b.x0(),b.x1())
            || max(a.z0(),a.z1())+gap<=min(b.z0(),b.z1()) || min(a.z0(),a.z1())-gap>=max(b.z0(),b.z1())) return false;
        if(a.distance2(b.x0(),b.z0())<gap*gap || a.distance2(b.x1(),b.z1())<gap*gap
            || b.distance2(a.x0(),a.z0())<gap*gap || b.distance2(a.x1(),a.z1())<gap*gap) return true;
        return side(a,b.x0(),b.z0())*side(a,b.x1(),b.z1())<0 && side(b,a.x0(),a.z0())*side(b,a.x1(),a.z1())<0;
    }

    private static void join(int[] group,int a,int b) {
        int from=group[b],to=group[a];
        if(from!=to) for(int i=0;i<group.length;i++) if(group[i]==from) group[i]=to;
    }

    private int land(int x,int z) {
        double inland=ContinentShaping.smoothstep(0,3000,g.coast(x,z));
        return (int)round(66+inland*10+g.lift(x,z)+max(0,.32-g.erosion(x,z))*18);
    }

    /** Bounded dynamic programming in a strip, not a continent-wide open set. */
    private boolean connect(int[] hx,int[] hz,int a,int b) {
        int dx=hx[b]-hx[a],dz=hz[b]-hz[a];
        double length=hypot(dx,dz),nx=-dz/length,nz=dx/length;
        int steps=(int)ceil(length/STEP);
        int[] prev=new int[(steps+1)*BAND];
        double[] d=new double[prev.length];
        Arrays.fill(d,Double.POSITIVE_INFINITY);
        d[SIDE]=0;
        for(int i=1;i<=steps;i++) {
            int o=i*BAND,side=min(SIDE,min(i,steps-i));
            for(int k=SIDE-side;k<=SIDE+side;k++) {
                int x=hx[a]+(int)round(dx*(double)i/steps+nx*(k-SIDE)*STEP);
                int z=hz[a]+(int)round(dz*(double)i/steps+nz*(k-SIDE)*STEP);
                if(wonders.at(x,z,72)!=null) continue;
                double coast=g.coast(x,z);
                double cost=abs(k-SIDE)*.045+max(0,g.lift(x,z))*.027
                        +max(0,.35-g.erosion(x,z))*.8+(coast<0?2:0);
                if(g.nearWater(x,z) && g.water(x,z,water)) cost+=water[0]<0?1.15:.2;
                for(int j=max(0,k-1);j<=min(BAND-1,k+1);j++) {
                    double val=d[o-BAND+j]+cost+(j==k?0:1.4);
                    if(i>1 && prev[o-BAND+j]-j!=j-k) val+=1.65;
                    if(val<d[o+k]) { d[o+k]=val; prev[o+k]=j; }
                }
            }
        }
        if(!Double.isFinite(d[steps*BAND+SIDE])) return false;
        int[] x=new int[steps+1],z=new int[steps+1],y=new int[steps+1];
        for(int i=steps,k=SIDE;i>=0;i--) {
            x[i]=hx[a]+(int)round(dx*(double)i/steps+nx*(k-SIDE)*STEP);
            z[i]=hz[a]+(int)round(dz*(double)i/steps+nz*(k-SIDE)*STEP);
            k=prev[i*BAND+k];
        }
        int[] wet=new int[steps],bottom=new int[steps];
        boolean[] openWater=new boolean[steps];
        for(int i=0;i<=steps;i++) {
            y[i]=land(x[i],z[i]);
            if(i<steps) bottom[i]=y[i];
        }
        TrunkRoute route=new TrunkRoute(a,b,x,z,y,nx,nz);
        surveyWater(route,x,z,wet,bottom,openWater,false);
        // A displaced rail can move a bank. Only extend the wet mask, so even an oblique
        // channel converges in at most one pass per additional station.
        while(route.separate(wet) && surveyWater(route,x,z,wet,bottom,openWater,true)) {
            if(wet[0]!=0 || wet[steps-1]!=0) return false;
        }
        if(!route.crossings(wet,bottom,openWater,wonders)) return false;
        if(survey!=null) route.markDry(g,wet);
        routes.add(route);
        return true;
    }

    private boolean surveyWater(TrunkRoute route,int[] x,int[] z,int[] wet,int[] bottom,boolean[] open,boolean chords) {
        boolean extended=false;
        for(int i=0;i<wet.length;) {
            int j=chords && wet[i]!=0?route.farBank(wet,i):i+1;
            for(int lane=0;lane<2;lane++) {
                int x0=lane==0?x[i]:route.railX(i),z0=lane==0?z[i]:route.railZ(i);
                int dx=(lane==0?x[j]:route.railX(j))-x0,dz=(lane==0?z[j]:route.railZ(j))-z0;
                int n=(j-i)*8;
                for(int k=0;k<=n;k++) {
                    int at=min(i+k/8,j-1);
                    int u=x0+(int)round(dx*k/(double)n),v=z0+(int)round(dz*k/(double)n);
                    boolean dry=wet[at]==0;
                    if(g.coast(u,v)<5) {open[at]=true;wet[at]=max(63,wet[at]);bottom[at]=min(40,bottom[at]);}
                    if(g.nearWater(u,v) && g.water(u,v,water) && water[0]<7) {
                        open[at]|=water[5]!=1;
                        wet[at]=max(wet[at],(int)water[2]);
                        bottom[at]=min(bottom[at],(int)floor(water[1]));
                    }
                    extended|=dry && wet[at]!=0;
                }
            }
            i=j;
        }
        return extended;
    }

    private void surveyCuts() {
        // Bound the entire map, including the four rail checks per candidate. Assign slots
        // in alignment order before submitting work so worker count cannot affect the map.
        int[] xs=new int[MAX_COLUMNS],zs=new int[MAX_COLUMNS],heights=new int[MAX_COLUMNS+1];
        int n=0;
        for(TrunkRoute route:routes) n=route.stations(xs,zs,n,MAX_COLUMNS-128);
        var columns=java.util.stream.IntStream.range(0,n);
        if(java.util.concurrent.ForkJoinTask.inForkJoinPool()) columns=columns.parallel();
        columns.forEach(k->heights[k+1]=survey.top(xs[k],zs[k]));
        for(TrunkRoute route:routes) n=route.arches(heights,survey,MAX_COLUMNS-n)+n;
    }
}
