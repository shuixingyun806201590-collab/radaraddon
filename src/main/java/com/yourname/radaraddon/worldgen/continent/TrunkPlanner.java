package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.continent.TrunkPathfinder.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import static com.yourname.radaraddon.worldgen.continent.TrunkSegment.*;
import static java.lang.Math.*;

/** One survey of the finished hydrology, independent of chunk order and campaign activation. */
final class TrunkPlanner {
    private record Tap(TrunkRoute road,int index) {
        Point at() { return new Point(road.x[index],road.z[index]); }
    }
    private record Channel(TrunkRoute road,int i,int width,int level,TrunkSegment line) {}
    private final ContinentGuide g;
    private final WonderLayout wonders;
    private final double[] water=new double[6];
    private final List<TrunkRoute> routes=new ArrayList<>();
    private final List<TrunkSegment> crossings=new ArrayList<>();
    private final List<Tap> taps=new ArrayList<>();
    private final TrunkPathfinder terrain;
    private final ContinentGuideBuilder.Ground survey;
    private int hubs;
    private ContinentTrunkNet roadIndex;

    private TrunkPlanner(ContinentGuide guide, ContinentGuideBuilder.Ground survey) {
        g=guide;
        this.survey=survey;
        wonders=new WonderLayout(guide,true);
        terrain=new TrunkPathfinder(g,wonders,survey);
    }

    static ContinentTrunkNet plan(ContinentGuide guide) { return plan(guide,null); }

    static ContinentTrunkNet plan(ContinentGuide guide,ContinentGuideBuilder.Ground survey) {
        return new TrunkPlanner(guide,survey).build();
    }

    private ContinentTrunkNet build() {
        List<Point> ring=coast();
        closeRing(ring);
        int n=ring.size();
        if(n<3) return ContinentTrunkNet.EMPTY;
        hubs=n;
        connector(axis(ring,n/12),axis(ring,n/3));
        branches(ring);
        // A port-to-port spine and shorter terminal lines, never a translated copy of every road.
        var alignments=new ArrayList<TrunkSegment>();
        for(TrunkRoute r:routes) r.emit(alignments);
        roadIndex=new ContinentTrunkNet(alignments);
        rail(ring);
        if(survey!=null) surveyCuts();
        chooseChannels();
        int[] grades=new int[hubs+1];
        for(int pass=0;pass<=routes.size();pass++) {
            boolean raised=false;
            for(TrunkRoute r:routes) raised|=r.grade(grades);
            if(!raised) break;
        }
        var segments=new ArrayList<TrunkSegment>();
        for(TrunkRoute r:routes) if(r.tier!=RAIL) r.emit(segments);
        ContinentTrunkNet roads=new ContinentTrunkNet(segments);
        for(TrunkRoute r:routes) if(r.tier==RAIL) r.clearRoads(roads);
        for(int pass=0;pass<4;pass++) for(TrunkRoute r:routes) if(r.tier==RAIL) r.grade(grades);
        for(TrunkRoute r:routes) if(r.tier==RAIL) r.emit(segments);
        protectCables(segments);
        return new ContinentTrunkNet(segments);
    }

    /** A failed coastal leg must not leave two dead ends. Bypass the unsuitable gate and
     * replan the closure from the previous bank, discarding all provisional discounts. */
    private void closeRing(List<Point> ring) {
        for(int attempt=0;attempt<8 && ring.size()>=3;attempt++) {
            routes.clear(); taps.clear(); crossings.clear(); terrain.reset();
            int i=0;
            while(i<ring.size()-1) {
                TrunkRoute r=connect(ring.get(i),ring.get(i+1),HIGHWAY);
                if(r==null) { ring.remove(i+1); continue; }
                r.hub[0]=i+1;
                r.hub[r.last]=i+2;
                i++;
            }
            if(i<2) break;
            TrunkRoute last=connect(ring.get(i),ring.get(0),HIGHWAY);
            if(last!=null) {
                last.hub[0]=i+1;
                last.hub[last.last]=1;
                return;
            }
            ring.remove(i);
        }
        ring.clear();
    }

    private void connector(TrunkRoute a,TrunkRoute b) {
        if(a==null || b==null) return;
        for(int k=0;k<8;k++) {
            Tap one=interior(a,.38+.08*(k%4)),two=interior(b,.65-.13*(k/2));
            if(one==null || two==null || one.at().distance(two.at())<=320) continue;
            TrunkRoute link=connect(one.at(),two.at(),NATIONAL);
            if(link==null) continue;
            link.hub[0]=hub(one);
            link.hub[link.last]=hub(two);
            return;
        }
    }

    private boolean dry(int x,int z) {
        return g.coast(x,z)>96 && wonders.at(x,z,188)==null && !g.water(x,z,water);
    }

    private List<Point> coast() {
        var rim=terrain.shoreline();
        var coast=new ArrayList<Point>();
        int advance=max(1,rim.size()/160);
        for(int i=0;i<rim.size();i+=advance) {
            Point base=rim.get(i);
            if(coast.stream().anyMatch(q->q.distance(base)<1450)) continue;
            double best=Double.POSITIVE_INFINITY;
            Point next=null;
            for(int dz=-700;dz<=700;dz+=100) for(int dx=-700;dx<=700;dx+=100) {
                int u=base.x()+dx,v=base.z()+dz;
                if(!dry(u,v)) continue;
                double d=hypot(dx,dz)+abs(g.coast(u,v)-450)*.85+16*max(0,terrain.land(u,v)-80);
                if(d<best) { best=d; next=new Point(u,v); }
            }
            if(next==null) continue;
            boolean close=false;
            for(Point q:coast) if(q.distance(next)<1100) { close=true;break; }
            if(!close) coast.add(next);
        }
        return coast;
    }

    private TrunkRoute axis(List<Point> ring,int i) {
        for(int offset=0;offset<min(6,ring.size()/4+1);offset++) {
            int a=(i+offset)%ring.size(),b=(a+ring.size()/2)%ring.size();
            TrunkRoute r=connect(ring.get(a),ring.get(b),NATIONAL);
            if(r!=null) { r.hub[0]=a+1; r.hub[r.last]=b+1; return r; }
        }
        return null;
    }

    private void rail(List<Point> ring) {
        int n=ring.size();
        TrunkRoute trunk=null;
        for(int k=0;k<4 && trunk==null;k++)
            trunk=connect(port(ring.get(n/6)),port(ring.get((n*2/3+k)%n)),RAIL);
        if(trunk==null || trunk.last<60) return;
        terrain.mark(trunk);
        if(n>=9) spur(trunk,.68,ring,n*5/6);
        if(n>=15) spur(trunk,.32,ring,n/3);
    }

    private Point port(Point gate) {
        Point best=gate;
        double score=Double.POSITIVE_INFINITY;
        for(int i=-4;i<=4;i++) for(int j=-4;j<=4;j++) {
            int x=gate.x()+i*96,z=gate.z()+j*96;
            if(!dry(x,z) || roadIndex.nearest(x,z,36,false)!=null) continue;
            double d=abs(g.coast(x,z)-170)+12*max(0,terrain.land(x,z)-76)+24*hypot(i,j);
            if(d<score) {score=d;best=new Point(x,z);}
        }
        return best;
    }

    /** Tangential turnouts share their grade with the trunk. Reject sharp joins even at a port. */
    private void spur(TrunkRoute trunk,double fraction,List<Point> ring,int terminal) {
        for(int k=0;k<12;k++) {
            int i=(int)round(trunk.last*(fraction+.025*(k%4-2)));
            if(i<6 || i+6>=trunk.last || !trunk.dryChord(i-1,null)) continue;
            var tap=new Tap(trunk,i);
            Point at=tap.at(),target=port(ring.get((terminal+k/4)%ring.size()));
            if(!dry(at.x(),at.z()) || roadIndex.nearest(at.x(),at.z(),36,false)!=null) continue;
            double dx=trunk.x[i+1]-trunk.x[i-1],dz=trunk.z[i+1]-trunk.z[i-1];
            double sign=dx*(target.x()-at.x())+dz*(target.z()-at.z())<0?-1:1;
            Point lead=new Point(at.x()+(int)round(sign*dx*5),at.z()+(int)round(sign*dz*5));
            if(!dry(lead.x(),lead.z())) continue;
            var path=terrain.route(lead,target,RAIL);
            if(path.isEmpty()) continue;
            var branch=new ArrayList<Point>();
            branch.add(at);
            branch.addAll(path);
            TrunkRoute r=align(branch,RAIL);
            if(r==null) continue;
            double u=r.x[1]-r.x[0],v=r.z[1]-r.z[0];
            if(sign*(u*dx+v*dz)<.963*hypot(u,v)*hypot(dx,dz)) {
                routes.remove(routes.size()-1);
                continue;
            }
            r.hub[0]=hub(tap);
            terrain.mark(r);
            return;
        }
    }

    private boolean openEnds(TrunkRoute r) {
        for(int i=0;i<r.last;i=r.next(i)) if(r.end[i]!=0) {
            int j=r.end[i];
            if(roadIndex.nearest(r.x[i],r.z[i],20,false)!=null ||
               roadIndex.nearest(r.x[j],r.z[j],20,false)!=null) return false;
        }
        return true;
    }

    private int hub(Tap t) {
        if(t.road.hub[t.index]==0) t.road.hub[t.index]=++hubs;
        return t.road.hub[t.index];
    }

    private Tap interior(TrunkRoute r,double fraction) {
        Tap result=null;
        for(Tap t:taps) if(t.road==r &&
                (result==null || abs(t.index-r.last*fraction)<abs(result.index-r.last*fraction))) result=t;
        return result;
    }

    private void branches(List<Point> ring) {
        var random=new SplittableRandom(g.seed);
        var sites=new ArrayList<Point>();
        // Select separated farm, valley and headland sites without axial neighbours or grid jitter.
        int budget=min(380,max(10,(int)(g.nx*g.cell*g.nz*g.cell/2_450_000)));
        for(int k=0;k<budget*15 && sites.size()<budget;k++) {
            int x=(int)(g.x0+random.nextDouble()*g.nx*g.cell),z=(int)(g.z0+random.nextDouble()*g.nz*g.cell);
            if(!dry(x,z) || !terrain.mainland(x,z) || terrain.land(x,z)>113 || g.lift(x,z)>28) continue;
            Point p=new Point(x,z);
            if(sites.stream().anyMatch(q->q.distance(p)<810)) continue;
            if(ring.stream().anyMatch(q->q.distance(p)<520)) continue;
            sites.add(p);
        }
        // Grow from the nearest connected branch. Reusing a station makes a true tee in the saved graph.
        double[] dist=new double[sites.size()];
        java.util.Arrays.fill(dist,Double.POSITIVE_INFINITY);
        Tap[] near=new Tap[sites.size()];
        int first=0;
        for(;;) {
            int pick=-1;
            for(int i=0;i<sites.size();i++) if(dist[i]>0) {
                Point p=sites.get(i);
                for(int j=first;j<taps.size();j++) {
                    Tap t=taps.get(j);
                    double d=hypot(t.road.x[t.index]-p.x(),t.road.z[t.index]-p.z());
                    if(d<dist[i]) {dist[i]=d;near[i]=t;}
                }
                if(near[i]!=null && (pick<0 || dist[i]<dist[pick])) pick=i;
            }
            if(pick<0) break;
            first=taps.size();
            Tap t=near[pick];
            Point p=sites.get(pick);
            if(dist[pick]>=365 && dist[pick]<=5500) {
                boolean headland=t.road.tier==HIGHWAY && g.coast(p.x(),p.z())<310 && dist[pick]>1350;
                TrunkRoute r=connect(t.at(),p,headland?HIGHWAY:RURAL);
                if(r!=null) r.hub[0]=hub(t);
            }
            dist[pick]=0;
        }
    }

    private TrunkRoute connect(Point a,Point b,int tier) {
        if(a.distance(b)<128) return null;
        return align(terrain.route(a,b,tier),tier);
    }

    private TrunkRoute align(List<Point> path,int tier) {
        if(path.isEmpty()) return null;
        for(int radius:tier==RAIL?new int[]{8,12,18,24}:new int[]{4,2,1}) {
            int[][] coords=TrunkPathfinder.smooth(path,radius);
            int[] x=coords[0],z=coords[1],y=new int[x.length];
            int n=x.length-1;
            boolean clear=true;
            for(int i=0;i<=n;i++) {
                if(wonders.at(x[i],z[i],48)!=null || i>0 && x[i]==x[i-1] && z[i]==z[i-1]) {clear=false;break;}
                y[i]=terrain.formation(x[i],z[i]);
            }
            if(!clear) continue;
            TrunkRoute r=new TrunkRoute(tier,x,z,y);
            int[] wet=new int[n],bottom=new int[n];
            boolean[] open=new boolean[n];
            for(int i=0;i<n;i++) {
                bottom[i]=y[i];
                for(int k=0;k<=8;k++) {
                    int u=x[i]+(x[i+1]-x[i])*k/8,v=z[i]+(z[i+1]-z[i])*k/8;
                    if(g.coast(u,v)<7) {open[i]=true;wet[i]=max(63,wet[i]);bottom[i]=min(40,bottom[i]);}
                    if(g.nearWater(u,v) && g.water(u,v,water) && water[0]<7) {
                        open[i]|=water[5]!=1;
                        wet[i]=max(wet[i],(int)water[2]);
                        bottom[i]=min(bottom[i],(int)floor(water[1]));
                    }
                }
            }
            if(!r.crossings(wet,bottom,open,wonders) || tier==RAIL && (!r.smoothRail() || !openEnds(r))) continue;
            if(tier==RURAL && overWater(r,open)) continue;
            if(tier==HIGHWAY && longCauseway(r)) continue;
            if(tier!=RAIL && !reserveCrossings(r)) continue;
            if(survey!=null) r.markDry(g,wet);
            routes.add(r);
            if(tier!=RAIL) {
                terrain.mark(r);
                for(int i=0;i<=n;i+=4) {
                    if(i<4 || i<n && (wet[i-1]!=0 || wet[i]!=0) || !dry(x[i],z[i])) continue;
                    if(i>=3 && i<n && !r.dryChord(i-3,null)) continue;
                    taps.add(new Tap(r,i));
                }
                if(tier==RURAL) taps.add(new Tap(r,n));
            }
            return r;
        }
        return null;
    }

    private boolean reserveCrossings(TrunkRoute r) {
        int start=crossings.size();
        for(int i=0;i<r.last;i=r.next(i)) if(r.end[i]!=0) {
            int j=r.end[i];
            var span=new TrunkSegment(r.x[i],r.z[i],r.x[j],r.z[j],r.y[i],r.y[j],0,false,null);
            for(int k=0;k<start;k++) if(conflicts(crossings.get(k),span)) {
                crossings.subList(start,crossings.size()).clear();
                return false;
            }
            crossings.add(span);
        }
        return true;
    }

    private static boolean longCauseway(TrunkRoute r) {
        for(int i=0;i<r.last;i=r.next(i)) if(r.next(i)-i>30) return true;
        return false;
    }

    private static boolean overWater(TrunkRoute r,boolean[] open) {
        for(int i=0;i<r.last;i=r.next(i)) {
            if(r.next(i)-i>10) return true;
            for(int j=i;j<r.next(i);j++) if(open[j]) return true;
        }
        return false;
    }

    /** Rank contiguous navigable water along the final chord, never the length of dry approaches. */
    private void chooseChannels() {
        var candidates=new ArrayList<Channel>();
        var rail=new ArrayList<TrunkSegment>();
        for(TrunkRoute r:routes) for(int i=0;i<r.last;i=r.next(i)) {
            int j=r.next(i);
            if(r.tier==RURAL || r.tier!=RAIL && r.end[i]==0) continue;
            var line=new TrunkSegment(r.x[i],r.z[i],r.x[j],r.z[j],r.y[i],r.y[j],0,r.tier==RAIL,null);
            if(r.tier==RAIL) {rail.add(line);continue;}
            int len=(int)round(hypot(r.x[j]-r.x[i],r.z[j]-r.z[i]));
            if(len<TrunkBridgeSpan.MIN_CABLE_LENGTH) continue;
            int wet=0,width=0,level=63;
            for(int k=0;k<len;k++) {
                int x=r.x[i]+(r.x[j]-r.x[i])*k/len,z=r.z[i]+(r.z[j]-r.z[i])*k/len;
                boolean ocean=g.coast(x,z)<0;
                boolean mouth=g.water(x,z,water) && water[0]<0 && water[5]==1 && water[2]<=66;
                if(mouth) level=max(level,(int)water[2]);
                wet=ocean||mouth ? wet+1 : 0;
                width=max(width,wet);
            }
            if(width>=80) candidates.add(new Channel(r,i,width,level,line));
        }
        candidates.sort(Comparator.comparingInt(Channel::width).reversed());
        Channel first=null;
        for(Channel c:candidates) {
            if(rail.stream().anyMatch(q->conflicts(c.line,q))) continue;
            if(first!=null && first.line.distance2(c.line.x0(),c.line.z0())<1800*1800) continue;
            c.road.raiseShippingDeck(c.i,c.level);
            if(first!=null) break;
            first=c;
        }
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
            lines.set(i,new TrunkSegment(s.x0(),s.z0(),s.x1(),s.z1(),s.y0(),s.y1(),s.station(),false,plain,s.tier()));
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

    private void surveyCuts() {
        final int MAX_COLUMNS=1024-25*25;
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
