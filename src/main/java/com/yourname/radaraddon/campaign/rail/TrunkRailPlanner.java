package com.yourname.radaraddon.campaign.rail;

import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.yourname.radaraddon.campaign.rail.RailGeom.*;
import static java.lang.Math.*;

/**
 * Fit Create's discrete track axes to the frozen V9 ballast. A node is a real, supported track block.
 * A link is either one adjacent track block or one legal Bezier. The cost is accumulated along the
 * surveyed route, so a ramp can move a few columns to leave room for the preceding and following bends.
 * Planning is detached from the level. No chunks, block lookups or placement calls.
 */
public final class TrunkRailPlanner {
    private static final int MAX_SPAN=32, SAMPLES=32, FRONTIER=1024;
    private static final double MIN_RADIUS=4, LIMIT=2;
    // Anchors stay on the central three ballast columns. Allow less than a pixel
    // between anchors where an oblique deck cannot fit a shorter shift.
    private static final double DECK_CURVE=1.06;
    private static final double SHIFT_THRESHOLD=1.5, MIN_SHIFT=12;
    private static final double HOLD_ANGLE=27.5*PI/180;
    private final ContinentTrunkNet net;
    private final RailBuild out=new RailBuild();
    private final Map<Long,int[]> placed=new HashMap<>();
    private final Map<Long,TrunkSegment> surveyed=new HashMap<>();
    private final Map<Long,Integer> taps=new HashMap<>();
    private record Pair(long a,long b) {}
    private final Set<Long> recesses=new HashSet<>();
    private final Set<Pair> connections=new HashSet<>();

    private TrunkRailPlanner(ContinentTrunkNet net) { this.net=net; }

    /** Track entries extend RailBuild's standard five fields with the merged RailJunction mask at [5]. */
    public static RailBuild plan(ContinentTrunkNet net) {
        return new TrunkRailPlanner(net).build();
    }

    private static long key(int x,int z) { return ((long)x<<32) | (z&0xffffffffL); }

    private RailBuild build() {
        var routes=new ArrayList<List<TrunkSegment>>();
        List<TrunkSegment> path=null;
        TrunkSegment last=null;
        for(TrunkSegment s:net.lines()) {
            if(!s.rail()) continue;
            if(last==null || s.x0()!=last.x1() || s.z0()!=last.z1() || s.y0()!=last.y1()) {
                path=new ArrayList<>();
                routes.add(path);
                if(last!=null) taps.put(key(s.x0(),s.z0()),(int)round(atan2(s.z1()-s.z0(),s.x1()-s.x0())*4/PI)&3);
            }
            path.add(s);
            last=s;
        }
        for(var route:routes) {
            if(!fit(route)) return out;
            for(var s:route) {
                surveyed.put(key(s.x0(),s.z0()),s);
                surveyed.put(key(s.x1(),s.z1()),s);
            }
        }
        out.reached=true;
        return out;
    }

    private static final class Node {
        final int x,y,z,h,preferred,index;
        final TrunkSegment segment;
        final double at,error;
        double cost=Double.POSITIVE_INFINITY;
        Node prev;
        int shift;
        double shiftAt;
        Link link;
        Node(int x,int y,int z,int h,TrunkSegment segment,double at,int preferred,int index) {
            this.x=x; this.y=y; this.z=z; this.h=h;
            this.segment=segment; this.preferred=preferred; this.index=index;
            this.at=at;
            this.error=segment.distance2(x,z);
        }
    }

    private boolean turnout(TrunkSegment first) {
        var s=surveyed.get(key(first.x0(),first.z0()));
        if(s==null) return false;
        double dx=s.x1()-s.x0(),dz=s.z1()-s.z0(),u=first.x1()-first.x0(),v=first.z1()-first.z0();
        return abs(dx*u+dz*v)>=.70*hypot(dx,dz)*hypot(u,v);
    }

    /** 38 surveyed metres include a curve's end blocks and bend allowance. At most 39 layers,
     * eleven columns and two headings per layer are live. A spur can follow its actual mainline
     * until the first common block with a compatible tangent, including a reverse departure. */
    private boolean fit(List<TrunkSegment> route) {
        boolean branch=turnout(route.get(0));
        Node[] frontier=new Node[FRONTIER];
        int first=0,end=0;
        double base=0,through=0;
        Node best=null;
        int preferred=-1;
        for(int i=0;i<route.size();i++) {
            var s=route.get(i);
            int dx=s.x1()-s.x0(),dz=s.z1()-s.z0(),n=max(abs(dx),abs(dz));
            double length=hypot(dx,dz),a=atan2(dz,dx)*4/PI;
            int lo=(int)floor(a+1e-8),hi=(int)ceil(a-1e-8);
            // Fit a chord across neighbouring survey segments. Keep the previous compass
            // heading through the quantisation boundary until the route really turns.
            int back=i, ahead=i;
            while(back>0 && hypot(s.x0()-route.get(back).x0(),s.z0()-route.get(back).z0())<24) back--;
            while(ahead+1<route.size() && hypot(s.x1()-route.get(ahead).x1(),s.z1()-route.get(ahead).z1())<24) ahead++;
            double heading=atan2(route.get(ahead).z1()-route.get(back).z0(),route.get(ahead).x1()-route.get(back).x0());
            if(preferred<0 || cos(heading-preferred*PI/4)<cos(HOLD_ANGLE)) preferred=(int)round(heading*4/PI)&7;
            boolean majorX=abs(dx)>=abs(dz);
            for(int j=i==0?0:1;j<=n;j++) {
                boolean start=i==0 && j==0,finish=i==route.size()-1 && j==n;
                // An S curve on the main line must not skip the only shared ballast at a turnout.
                boolean force=start || finish || j==n && taps.containsKey(key(s.x1(),s.z1()));
                // On an axial grade, leave four level blocks for the common turnout
                // throat so the branch need not put a block on the sloping curve.
                if(n>16 && s.y0()!=s.y1() && (dx==0 || dz==0))
                    force|=j==n-4 && taps.containsKey(key(s.x1(),s.z1()))
                            || j==4 && taps.containsKey(key(s.x0(),s.z0()));
                double at=base+length*j/n;
                int x0=s.x0()+(int)round((double)dx*j/n),z0=s.z0()+(int)round((double)dz*j/n);
                while(first<end && frontier[first&(FRONTIER-1)].at<at-38) first++;
                int oldEnd=end;
                if(force) best=null;
                int width=force?0:s.span()!=null?2:3;
                for(int off=-width;off<=width;off++) {
                    int x=x0+(majorX?0:off),z=z0+(majorX?off:0);
                    if(s.distance2(x,z)>(s.span()!=null?1:LIMIT*LIMIT)) continue;
                    var under=net.nearest(x,z,6,true);
                    if(under==null || under.distance2(x,z)>(under.span()!=null?1:LIMIT*LIMIT)) continue;
                    if(!recesses.isEmpty() && recesses.contains(key(x,z))) continue;
                    int y=under.height(x,z)+1;
                    int[] old=placed.get(key(x,z));
                    if(old!=null && old[1]!=y) continue;
                    int low=lo,high=hi;
                    if(low==high && abs(((preferred-low+4)&7)-4)==1) {
                        if(((preferred-low)&7)==1) high++;
                        else low--;
                    }
                    if(start && old!=null && branch) {
                        int h=old[3];
                        if(DX[h]*dx+DZ[h]*dz<0) h=(h+4)&7;
                        if(DX[h]*dx+DZ[h]*dz>0) low=high=h;
                    }
                    for(int dir=low;dir<=high;dir++) {
                        Node b=new Node(x,y,z,dir&7,under.span()!=null?under:s,at,preferred,i);
                        if(start && !branch) b.cost=0;
                        else if(branch && at<=36 && old!=null && (old[5]&RailJunction.axes(shape(b.h)))!=0)
                            b.cost=-at;
                        else for(int k=oldEnd-1;k>=first;k--) {
                            Node prev=frontier[k&(FRONTIER-1)];
                            if(prev.cost>=b.cost) continue;
                            consider(prev,b,route,force);
                        }
                        if(!Double.isFinite(b.cost)) continue;
                        // Reserve the shared tangent for a spur leaving on the reverse side.
                        if(force && !start) {
                            if(taps.getOrDefault(key(x,z),dir&3)!=(dir&3)) b.cost+=2000;
                        }
                        if(end-first>=frontier.length) throw new IllegalStateException("rail frontier overflow");
                        frontier[end++&(FRONTIER-1)]=b;
                        if(force && (best==null || b.cost<best.cost)) best=b;
                        through=at;
                    }
                }
                if(force) first=oldEnd;
                if(first==end && (!branch || at>36 || finish)) {
                    out.log.add("No continuous rail at "+x0+","+z0+" station "+round(at)+" last "+round(through));
                    return false;
                }
            }
            base+=length;
        }
        if(best==null) return false;
        var chosen=new ArrayList<Node>();
        for(Node b=best;b!=null;b=b.prev) chosen.add(b);
        Collections.reverse(chosen);
        for(Node b:chosen) if(!emit(b)) return false;
        return true;
    }

    private void consider(Node a,Node b,List<TrunkSegment> route,boolean force) {
        int dx=b.x-a.x,dz=b.z-a.z,dy=abs(b.y-a.y);
        if(abs(dx)>MAX_SPAN || abs(dz)>MAX_SPAN || dx*dx+dz*dz+dy*dy>1024) return;
        int delta=((b.h-a.h+4)&7)-4;
        if(abs(delta)>2) return;
        Link l=Library.table[index(a.h,delta,dx,dz)];
        if(l==null || l.kind==1 && dy==0 || dy>l.rise) return;
        double cost=a.cost+l.cost+(l.kind==0 && dy>0?100:0)+.025*(a.error+b.error)*l.length;
        if(a.h!=a.preferred || b.h!=b.preferred) cost+=2*l.length;
        // Leave the tangent exit available on both sides of a switch.
        if(l.kind<0 && a.segment.y0()!=a.segment.y1()
                && (force || taps.containsKey(key(a.x,a.z)))) cost+=2000;
        if(l.kind==2) {
            double side=(dx*DZ[a.h]-dz*DX[a.h])/stepLength(a.h);
            double along=(dx*DX[a.h]+dz*DZ[a.h])/stepLength(a.h);
            double scale=along/stepLength(a.h);
            double drift=b.segment.distance2(a.x+DX[a.h]*scale,a.z+DZ[a.h]*scale);
            // A bridge has only one column of anchor tolerance. At a bearing
            // the track has to be back on that deck before the next ramp.
            if(!force && drift<=SHIFT_THRESHOLD*SHIFT_THRESHOLD) {
                if(a.segment.span()==null && b.segment.span()==null) return;
                cost+=120;
            }
            if(a.shift*side<0 && b.at-a.shiftAt<48) return;
        }
        if(cost>=b.cost) return;
        if(l.kind>=0) {
            double max=0;
            for(int i=0;i<l.xz.length;i+=2) {
                double x=a.x+l.xz[i],z=a.z+l.xz[i+1];
                double d=a.segment.distance2(x,z);
                if(a.segment==b.segment) {
                    if(d>(a.segment.span()==null?LIMIT*LIMIT:DECK_CURVE*DECK_CURVE)) return;
                    if(a.segment.span()!=null && d>.995) cost+=3000;
                } else {
                    double db=b.segment.distance2(x,z);
                    // A block centre rounding onto a bearing already belongs to the bridge.
                    if(a.segment.span()!=null && d<=db+.55 && d>.99 ||
                       b.segment.span()!=null && db<=d+.55 && db>.99) return;
                    d=min(d,db);
                    for(int j=a.index+1;j<b.index;j++) d=min(d,route.get(j).distance2(x,z));
                    if(d>LIMIT*LIMIT) return;
                }
                max=max(max,d);
            }
            cost+=.05*max*l.length;
            // A descending switch must not sink into the straight path at the fork.
            // A bridge deck is structural and cannot be recessed like loose ballast.
            if(dy>0 && cost<b.cost && (a.segment.span()!=null || b.segment.span()!=null || !placed.isEmpty())) {
                int low=min(a.y,b.y);
                for(int i=2;i<l.xz.length-2;i+=2) {
                    int x=a.x+(int)floor(l.xz[i]+.5),z=a.z+(int)floor(l.xz[i+1]+.5);
                    int[] track=placed.get(key(x,z));
                    if(track!=null && track[1]>low) return;
                    if(a.segment.span()==null && b.segment.span()==null) continue;
                    var bed=net.nearest(x,z,6,true);
                    if(bed!=null && bed.span()!=null && bed.height(x,z)>=low) return;
                }
            }
        }
        if(cost<b.cost) {
            b.cost=cost; b.prev=a; b.link=l;
            b.shiftAt=l.kind==2 ? b.at : a.shiftAt;
            b.shift=l.kind==2 ? Integer.signum(dx*DZ[a.h]-dz*DX[a.h]) : l.kind==0 ? 0 : a.shift;
        }
    }

    private static int index(int h,int delta,int dx,int dz) {
        return ((h*5+delta+2)*65+dx+32)*65+dz+32;
    }

    /** All translations of a given move share legality and the same centre-line samples. */
    private static final class Library {
        static final Link[] table=new Link[8*5*65*65];
        static {
            for(int h=0;h<8;h++) for(int turn=-2;turn<=2;turn++)
                for(int dx=-32;dx<=32;dx++) for(int dz=-32;dz<=32;dz++) {
                    if(dx*dx+dz*dz>1024) continue;
                    table[index(h,turn,dx,dz)]=move(h,(h+turn)&7,dx,dz);
                }
        }
    }

    private record Link(int kind,int rise,double length,double cost,double[] xz) {}

    private static Link move(int a,int b,int dx,int dz) {
        double d=hypot(dx,dz),ax=DX[a]/stepLength(a),az=DZ[a]/stepLength(a);
        if(a==b && dx==DX[a] && dz==DZ[a]) return new Link(-1,0,d,0,null);
        double bx=DX[b]/stepLength(b),bz=DZ[b]/stepLength(b);
        double sx=DX[a]*.5,sz=DZ[a]*.5,ex=dx-DX[b]*.5,ez=dz-DZ[b]*.5;
        double x=ex-sx,z=ez-sz,run=x*ax+z*az,off=abs(x*az-z*ax);
        if(run<0) return null;
        int kind;
        if(a==b) {
            if(off<1e-8) {
                if(run<6) return null;
                kind=1;
            } else {
                if(run+stepLength(a)<MIN_SHIFT || run+1e-8<2*off) return null;
                kind=2;
            }
        } else {
            double cross=ax*bz-az*bx,u=(x*bz-z*bx)/cross,v=(z*ax-x*az)/cross;
            // Create TrackPlacement measures the shorter tangent arm less a tenth of a block.
            if(min(u,v)<(abs(ax*bx+az*bz)<.01?7.1:3.35) || abs(u-v)>1.25) return null;
            kind=0;
        }
        double h=handle(sx,0,sz,ex,0,ez,ax,az,-bx,-bz);
        double mx=sx+ax*h,mz=sz+az*h,nx=ex-bx*h,nz=ez-bz*h;
        double[] samples=new double[2*(SAMPLES+1)];
        for(int i=0;i<=SAMPLES;i++) {
            double t=i/(double)SAMPLES,q=1-t;
            double vx=3*(q*q*(mx-sx)+2*q*t*(nx-mx)+t*t*(ex-nx));
            double vz=3*(q*q*(mz-sz)+2*q*t*(nz-mz)+t*t*(ez-nz));
            double wx=6*(q*(nx-2*mx+sx)+t*(ex-2*nx+mx));
            double wz=6*(q*(nz-2*mz+sz)+t*(ez-2*nz+mz));
            double speed=hypot(vx,vz);
            if(speed<1e-6 || speed*speed*speed<MIN_RADIUS*abs(vx*wz-vz*wx)) return null;
            samples[2*i]=cubic(sx,mx,nx,ex,t);
            samples[2*i+1]=cubic(sz,mz,nz,ez,t);
        }
        // TrackPlacement permits a one-block elevation difference on a 45/90 turn with both
        // normals UP (its extra tangent allowance starts at 1.5 / 3 blocks). Penalise it heavily:
        // only continuous hills without room for a separate flat bend need this. S curves stay level.
        // Reserve six metres of exposed slope per vertical block. Four permits short two-block
        // diagonal ramps whose flat-ended cubic peaks above a 35% grade midway along the rail.
        int rise=kind==1?min(4,(int)(run/6)):kind==0 && d>=7?1:0;
        // Charge per connection and for bending, instead of continuously chasing
        // the rounded ballast centre. Prefer one long grade to a staircase of short ramps.
        double cost=kind==1 ? 100+800/run : kind==2 ? 65+2*run+12000*off*off/(run*run*run)
                : 220+1600/d;
        return new Link(kind,rise,d,cost,samples);
    }

    private boolean emit(Node b) {
        Node a=b.prev;
        boolean curve=b.link!=null && b.link.kind>=0;
        int mask=RailJunction.axes(shape(b.h));
        int[] track=placed.get(key(b.x,b.z));
        if(track==null) {
            track=new int[]{b.x,b.y,b.z,b.h,0,mask};
            placed.put(key(b.x,b.z),track);
            out.track.add(track);
        } else if((track[5]&mask)==0) {
            if(RailJunction.shape(track[5]|mask).isEmpty()) {
                out.log.add("Unsupported crossing at "+b.x+","+b.z);
                return false;
            }
            track[5]|=mask;
            out.crossings++;
        }
        if(a==null) return true;
        out.length+=hypot(b.x-a.x,b.z-a.z);
        if(!curve) return true;
        int[] prev=placed.get(key(a.x,a.z));
        prev[4]=track[4]=1;
        long from=key(a.x,a.z),to=key(b.x,b.z);
        if(!connections.add(new Pair(min(from,to),max(from,to)))) return true;
        int kind=b.link.kind;
        var bend=RailGeom.link(a.x,a.z,a.h,b.x,b.z,b.h);
        out.curves.add(new double[]{a.x,a.y,a.z,b.x,b.y,b.z,
                bend.s1x,a.y,bend.s1z,bend.s2x,b.y,bend.s2z,
                bend.a1x,bend.a1z,bend.a2x,bend.a2z,kind});
        if(a.y!=b.y) {
            // A later branch must not use a recessed column as a full-height support.
            for(double[] sample:RailGeom.sample(bend.s1x,a.y,bend.s1z,bend.s2x,b.y,bend.s2z,
                    bend.a1x,bend.a1z,bend.a2x,bend.a2z,.125)) {
                int x=(int)floor(sample[0]),z=(int)floor(sample[2]);
                var under=net.nearest(x,z,6,true);
                if(under!=null && under.height(x,z)+1>sample[1]+1e-6) recesses.add(key(x,z));
            }
            out.ramps++;
            out.worstGrade=max(out.worstGrade,abs(b.y-a.y)/b.link.length);
        }
        if(kind==0) out.bends++;
        if(kind==2) out.shifts++;
        return true;
    }
}
