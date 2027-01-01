package com.yourname.radaraddon.campaign.road;

import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Detached conversion. Native roads are already built. Only the short tee is sent to construction. */
public final class TrunkRoadGraph {
    public static final int SPUR=500_000, NATIVE=1_000_000;
    private final RoadGraph graph=new RoadGraph();
    private final Map<Long,Integer> nodes=new HashMap<>();
    private final Map<TrunkSegment,List<RoadVertex>> taps=new HashMap<>();
    private final ContinentGuide guide;

    private TrunkRoadGraph(ContinentGuide g) { guide=g; }

    public static RoadGraph build(ContinentGuide g,List<RoadVertex> sites,int[] heights) {
        long start=System.nanoTime();
        var plan=new TrunkRoadGraph(g);
        plan.graph.signature=RoadGraph.signature(sites);
        for(int i=0;i<sites.size();i++) plan.spur(sites.get(i),heights[i]);
        plan.graph.construction = new RoadGraph();
        plan.graph.construction.edges.addAll(plan.graph.edges);
        plan.importLines();
        plan.graph.planNanos=System.nanoTime()-start;
        return plan.graph;
    }

    private int node(int x,int z) {
        long key=((long)x<<32)^(z&0xffffffffL);
        Integer found=nodes.get(key);
        if(found!=null) return found;
        int id=20000+nodes.size();
        graph.vertices.add(new RoadVertex(id,x,z,RoadVertex.GATE));
        nodes.put(key,id);
        return id;
    }

    private void spur(RoadVertex site,int ground) {
        graph.vertices.add(site);
        if(site.kind==RoadVertex.GATE || ground<=0) return;
        var net=guide.trunks();
        TrunkSegment target=net.roadNear(site.x,site.z,300);
        if(target==null) return;
        double t=target.projection(site.x,site.z);
        int x=target.x0()+(int)Math.round(t*(target.x1()-target.x0()));
        int z=target.z0()+(int)Math.round(t*(target.z1()-target.z0()));
        int y=target.height(x,z),length=(int)Math.ceil(Math.hypot(site.x-x,site.z-z));
        int run = Math.max(Math.abs(site.x-x), Math.abs(site.z-z));
        if(length<100 || length>300 || Math.abs(ground-y)*4>Math.max(0,run-10)) return;
        double[] water=new double[6];
        // A short alignment ends perpendicular to the through road. Never cut across a track,
        // abutment, wet channel or a second road to reach it.
        for(int i=0;i<=length;i++) {
            int u=site.x+(x-site.x)*i/length,v=site.z+(z-site.z)*i/length;
            if(net.nearest(u,v,12,true)!=null || net.bridge(u,v) || guide.coast(u,v)<0
                    || guide.water(u,v,water) && water[0]<6
                    || i+12<length && net.nearest(u,v,7,false)!=null) return;
        }
        int id=node(x,z);
        taps.computeIfAbsent(target,k->new ArrayList<>()).add(new RoadVertex(id,x,z,RoadVertex.GATE));
        RoadEdge e=new RoadEdge();
        e.a=site.id; e.b=id; e.id=SPUR+site.id;
        // The last ten columns are already at the paved level when the protected kerb begins.
        int toe=Math.min(10,run-1);
        e.px=new int[]{site.x,x+(site.x-x)*toe/run,x};
        e.pz=new int[]{site.z,z+(site.z-z)*toe/run,z};
        e.py=new int[]{ground+1,y+1,y+1};
        e.kind=new byte[]{RoadKind.GROUND,RoadKind.GROUND,RoadKind.GROUND};
        e.arcProfile=true;
        e.length=e.straight=Math.hypot(site.x-x,site.z-z);
        graph.edges.add(e);
    }

    private void importLines() {
        var path=new ArrayList<int[]>();
        int id=NATIVE;
        for(TrunkSegment s:guide.trunks().lines()) {
            if(s.rail()) continue;
            if(s.station()==0) {
                id=finish(path,id);
                path.add(new int[]{s.x0(),s.z0(),s.y0()+1,RoadKind.GROUND});
            }
            List<RoadVertex> points=taps.get(s);
            if(points!=null) {
                points.sort(java.util.Comparator.comparingDouble(v->s.projection(v.x,v.z)));
                for(var v:points) {
                    if(v.x==s.x1() && v.z==s.z1())continue;
                    var last=path.get(path.size()-1);
                    if(v.x!=last[0] || v.z!=last[1])path.add(new int[]{v.x,v.z,s.height(v.x,v.z)+1,RoadKind.GROUND});
                    id=finish(path,id);
                    path.add(new int[]{v.x,v.z,s.height(v.x,v.z)+1,RoadKind.GROUND});
                }
            }
            int kind=s.span()==null?RoadKind.GROUND:s.span().kind()==TrunkBridgeSpan.H3?RoadKind.CANYON:RoadKind.BRIDGE;
            int[] p={s.x1(),s.z1(),s.y1()+1,kind};
            path.add(p);
            if(points!=null && points.stream().anyMatch(v->v.x==s.x1() && v.z==s.z1())) {
                id=finish(path,id);
                path.add(p);
            }
        }
        finish(path,id);
    }

    private int finish(ArrayList<int[]> path,int id) {
        int n=path.size();
        if(n>1) {
            RoadEdge e=new RoadEdge();
            e.id=id++; e.state=RoadEdge.BUILT;
            e.px=new int[n];e.pz=new int[n];e.py=new int[n];e.kind=new byte[n];
            int samples=1;
            for(int i=0;i<n;i++) {
                var p=path.get(i);
                e.px[i]=p[0];e.pz[i]=p[1];e.py[i]=p[2];e.kind[i]=(byte)p[3];
                if(i==0)continue;
                double d=Math.hypot(p[0]-e.px[i-1],p[1]-e.pz[i-1]);
                samples+=(int)Math.ceil(d);
                e.length+=d;
                if(RoadKind.elevated(e.kind[i])) { e.bridges++;e.bridgeBlocks+=(int)d; }
            }
            e.a=node(e.px[0],e.pz[0]);e.b=node(e.px[n-1],e.pz[n-1]);
            e.straight=Math.hypot(e.px[0]-e.px[n-1],e.pz[0]-e.pz[n-1]);
            e.done=new long[(samples+64*RoadSection.SECTION-1)/(64*RoadSection.SECTION)];
            Arrays.fill(e.done,-1L);
            graph.edges.add(e);
        }
        path.clear();
        return id;
    }

    /** Do not simplify or spline a surveyed bridge into a different column. */
    static RoadLine line(RoadEdge e) {
        RoadLine l=new RoadLine();
        int n=1;
        for(int i=1;i<e.points();i++) n+=(int)Math.ceil(Math.hypot(e.px[i]-e.px[i-1],e.pz[i]-e.pz[i-1]));
        l.x=new int[n];l.z=new int[n];l.y=new int[n];l.dx=new float[n];l.dz=new float[n];l.kind=new byte[n];
        for(int i=1;i<e.points();i++) {
            int dx=e.px[i]-e.px[i-1],dz=e.pz[i]-e.pz[i-1];
            double len=Math.hypot(dx,dz);
            int steps=(int)Math.ceil(len);
            for(int k=i==1?0:1;k<=steps;k++) {
                int p=l.n++;
                double t=(double)k/steps;
                l.x[p]=e.px[i-1]+(int)Math.round(dx*t);l.z[p]=e.pz[i-1]+(int)Math.round(dz*t);
                l.y[p]=e.py[i-1]+(int)Math.round((e.py[i]-e.py[i-1])*t);
                l.dx[p]=(float)(dx/len);l.dz[p]=(float)(dz/len);l.kind[p]=e.kind[i];
            }
        }
        l.first=0;l.last=l.n-1;
        return l;
    }
}
