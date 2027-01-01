package com.yourname.radaraddon.worldgen.continent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import static java.lang.Math.*;

/** Temporary terrain atlas. No level or chunk access. Routes and height corrections are frozen in the guide. */
final class TrunkPathfinder {
    record Point(int x,int z) {
        double distance(Point b) { return hypot(b.x-x,b.z-z); }
    }
    private record Visit(int cell,double cost,double estimate) {}
    private static final int[] DX={1,2,1,1,0,-1,-1,-2,-1,-2,-1,-1,0,1,1,2};
    private static final int[] DZ={0,1,1,2,1,2,1,1,0,-1,-1,-2,-1,-2,-1,-1};
    private final int ox,oz,w,h,step;
    private final ContinentGuide g;
    private final float[] height,cost;
    private final byte[] traffic;
    private final double[] distance, water=new double[6];
    private final int[] prev,seen;
    private final double[] correction=new double[25*25];
    private int epoch;
    private final java.util.BitSet island=new java.util.BitSet();

    TrunkPathfinder(ContinentGuide guide,WonderLayout wonders,ContinentGuideBuilder.Ground survey) {
        g=guide;
        step=max(96,(int)ceil(max(g.nx,g.nz)*g.cell/448));
        ox=(int)floor(g.x0); oz=(int)floor(g.z0);
        w=1+(int)ceil(g.nx*g.cell/step); h=1+(int)ceil(g.nz*g.cell/step);
        height=new float[w*h]; cost=new float[w*h]; traffic=new byte[w*h];
        distance=new double[w*h]; prev=new int[w*h]; seen=new int[w*h];
        if(survey!=null) {
            var stream=java.util.stream.IntStream.range(0,correction.length);
            if(java.util.concurrent.ForkJoinTask.inForkJoinPool()) stream=stream.parallel();
            stream.forEach(i->{
                int x=ox+(i%25)*(w-1)*step/24, z=oz+(i/25)*(h-1)*step/24;
                if(g.coast(x,z)>96 && !g.water(x,z,new double[6])) {
                    double delta=survey.top(x,z)-base(x,z);
                    correction[i]=max(-12,min(22,delta));
                }
            });
        }
        for(int i=0;i<w*h;i++) {
            int x=ox+i%w*step,z=oz+i/w*step;
            height[i]=land(x,z);
            double coast=g.coast(x,z);
            if(coast < -640 || wonders.at(x,z,step+48)!=null) continue;
            if(coast<0) cost[i]=14;
            else if(g.water(x,z,water) && water[0]<0) cost[i]=water[5]==2 ? 48 : 2;
            else cost[i]=(float)(1+max(0,height[i]-92)*.066+max(0,g.lift(x,z)-16)*.095);
        }
    }

    /** Follow the seaward rim of the largest connected lowland. The zone polygon is
     * only a generation boundary and can be several kilometres offshore. */
    List<Point> shoreline() {
        int[] queue=new int[w*h];
        boolean[] land=new boolean[w*h],seen=new boolean[w*h];
        int[] dir={1,w,-1,-w};
        for(int i=w+1;i<w*(h-1)-1;i++)
            land[i]=i%w!=0 && i%w!=w-1 && g.coast(ox+i%w*step,oz+i/w*step)>380;
        int first=0,largest=0;
        for(int i=0;i<land.length;i++) if(land[i] && !seen[i]) {
            seen[i]=true;queue[0]=i;
            int tail=1;
            for(int j=0;j<tail;j++) for(int d:dir) {
                int k=queue[j]+d;
                if(land[k] && !seen[k]) { seen[k]=true;queue[tail++]=k; }
            }
            if(tail>largest){largest=tail;first=i;}
        }
        if(largest==0) return List.of();
        // Do not build dead-end ocean causeways to scattered, unoccupied offshore rocks.
        island.set(first);queue[0]=first;
        int count=1;
        for(int i=0;i<count;i++) for(int d:dir) {
            int j=queue[i]+d;
            if(j<0 || j>=land.length || island.get(j) || g.coast(ox+j%w*step,oz+j/w*step)<=0) continue;
            island.set(j);
            queue[count++]=j;
        }
        var out=new ArrayList<Point>();
        // Start at the northernmost cell, facing east. Water is always on the left.
        int p=first,d=0;
        do {
            int left=dir[(d+3)%4],ahead=dir[d];
            out.add(new Point(ox+p%w*step,oz+p/w*step));
            if(!land[p+ahead]) d=(d+1)%4;
            else if(land[p+ahead+left]) {p+=ahead+left;d=(d+3)%4;}
            else p+=ahead;
        } while((p!=first || d!=0) && out.size()<4*largest);
        return out;
    }

    boolean mainland(int x,int z) { return island.get(cell(new Point(x,z))); }
    void reset() { java.util.Arrays.fill(traffic,(byte)0); }

    private double base(int x,int z) {
        return 66+ContinentShaping.TILT*ContinentShaping.smoothstep(0,ContinentShaping.TILT_TO,g.coast(x,z))
                +g.lift(x,z)+max(0,.28-g.erosion(x,z))*16;
    }

    int land(int x,int z) {
        double u=max(0,min(23.999,(x-ox)*24./((w-1)*step)));
        double v=max(0,min(23.999,(z-oz)*24./((h-1)*step)));
        int p=(int)u+(int)v*25;
        u-=floor(u); v-=floor(v);
        double d=(correction[p]*(1-u)+correction[p+1]*u)*(1-v)
                +(correction[p+25]*(1-u)+correction[p+26]*u)*v;
        return max(65,min(235,(int)round(base(x,z)+d)));
    }

    /** A high mountain sample can bias the cost atlas, but cannot raise an entire
     * neighbouring lowland. Bound the formation level by the local guide datum. */
    int formation(int x,int z) {
        double coast=g.coast(x,z);
        double inland=ContinentShaping.smoothstep(0,ContinentShaping.TILT_TO,coast);
        double shoulder=ContinentShaping.smoothstep(250,1300,coast)
                *(1-ContinentShaping.smoothstep(-.24,.10,g.erosion(x,z)));
        int ceiling=(int)round(68+ContinentShaping.TILT*inland+g.lift(x,z)+17*shoulder);
        return min(land(x,z),ceiling);
    }

    private int cell(Point a) {
        return floorDiv(a.x-ox+step/2,step)+floorDiv(a.z-oz+step/2,step)*w;
    }

    void mark(TrunkRoute r) {
        for(int i=0;i<=r.last;i++) {
            int p=cell(new Point(r.x[i],r.z[i]));
            if(p<0 || p>=traffic.length) continue;
            if(traffic[p]==0) traffic[p]=1;
            // Share dry approaches, but leave room for the previous span and its end portals.
            if(i<r.last && r.end[i]>0) {
                int j=r.end[i];
                for(int k=0;k<=j-i;k++) {
                    int q=cell(new Point(r.x[i]+(r.x[j]-r.x[i])*k/(j-i),r.z[i]+(r.z[j]-r.z[i])*k/(j-i)));
                    for(int z=-1;z<=1;z++) for(int x=-1;x<=1;x++) {
                        int b=q+z*w+x;
                        if(b>=0 && b<traffic.length) traffic[b]=2;
                    }
                }
            }
        }
    }

    private double heuristic(int p,int goal) { return .82*hypot(goal%w-p%w,goal/w-p/w); }

    List<Point> route(Point start,Point finish,int tier) {
        int a=cell(start),b=cell(finish);
        if(a==b) return List.of(start,finish);
        var queue=new PriorityQueue<>(Comparator.comparingDouble(Visit::estimate).thenComparingInt(Visit::cell));
        boolean rail=tier==TrunkSegment.RAIL;
        double turn=rail?16:tier==TrunkSegment.RURAL?3:8;
        queue.add(new Visit(a,0,heuristic(a,b)));
        seen[a]=++epoch; distance[a]=0; prev[a]=-1;
        while(!queue.isEmpty()) {
            Visit next=queue.remove();
            int i=next.cell;
            if(next.cost!=distance[i]) continue;
            if(i==b) {
                var path=new ArrayList<Point>();
                path.add(finish);
                for(int k=prev[i];k!=a;k=prev[k]) path.add(new Point(ox+k%w*step,oz+k/w*step));
                path.add(start);
                Collections.reverse(path);
                return simplify(path,rail?95:tier==TrunkSegment.RURAL?46:72);
            }
            int from=prev[i],ux=from<0?0:i%w-from%w,uz=from<0?0:i/w-from/w;
            double length=hypot(ux,uz);
            for(int k=0;k<16;k++) {
                int dx=DX[k],dz=DZ[k],x=i%w+dx,z=i/w+dz;
                if(x<0 || z<0 || x>=w || z>=h) continue;
                int j=x+z*w;
                if(cost[j]==0 && j!=b) continue;
                double len=hypot(dx,dz), stepCost=max(1,cost[j]);
                if(len>1) {
                    // A long diagonal may not skip a narrow lake or the rim of a protected landmark.
                    float m=cost[i+Integer.signum(dx)+Integer.signum(dz)*w];
                    if(m==0 && i!=a && j!=b) continue;
                    stepCost=max(stepCost,m*.55);
                }
                double slope=abs(height[i]-height[j])/(step*len);
                stepCost+=max(0,slope-(rail?.035:.065))*(rail?85:45);
                if(traffic[j]==2) stepCost+=9;
                else if(traffic[j]==1) stepCost*=rail?1.55:.82;
                double angle=length==0?0:1-(ux*dx+uz*dz)/(len*length);
                double nd=next.cost+len*stepCost+turn*angle;
                if(seen[j]==epoch && nd>=distance[j]) continue;
                prev[j]=i; distance[j]=nd; seen[j]=epoch;
                queue.add(new Visit(j,nd,nd+heuristic(j,b)));
            }
        }
        return List.of();
    }

    static List<Point> simplify(List<Point> input,double tolerance) {
        var out=new ArrayList<Point>();
        out.add(input.get(0));
        rdp(input,0,input.size()-1,tolerance,out);
        return out;
    }

    private static void rdp(List<Point> path,int lo,int hi,double tolerance,List<Point> out) {
        Point a=path.get(lo),b=path.get(hi);
        double dx=b.x-a.x,dz=b.z-a.z,best=tolerance;
        int pick=-1;
        for(int i=lo+1;i<hi;i++) {
            double x=path.get(i).x-a.x,z=path.get(i).z-a.z;
            double t=min(1,max(0,(dx*x+dz*z)/max(1,dx*dx+dz*dz)));
            double d=hypot(x-t*dx,z-t*dz);
            if(d>best){best=d;pick=i;}
        }
        if(pick<0) out.add(b);
        else { rdp(path,lo,pick,tolerance,out); rdp(path,pick,hi,tolerance,out); }
    }

    /** Arc-length resampling and quadratic B-spline filtering. Linear pieces are fixed points of the filter. */
    static int[][] smooth(List<Point> path,int radius) {
        double[] chain=new double[path.size()];
        for(int i=1;i<chain.length;i++) chain[i]=chain[i-1]+path.get(i).distance(path.get(i-1));
        double len=chain[chain.length-1];
        int n=max(1,(int)round(len/32));
        int[][] out=new int[2][n+1];
        for(int axis=0;axis<2;axis++) {
            double[] t=new double[n+1],buf=new double[n+1];
            for(int i=0,j=1;i<=n;i++) {
                double s=len*i/n;
                while(j<chain.length-1 && chain[j]<s) j++;
                Point a=path.get(j-1),b=path.get(j);
                double u=(s-chain[j-1])/(chain[j]-chain[j-1]);
                t[i]=axis==0 ? a.x+u*(b.x-a.x) : a.z+u*(b.z-a.z);
            }
            // Three equal box convolutions produce a quadratic spline kernel. Extend the
            // endpoints by reflection so no control point or junction is moved.
            for(int pass=0;pass<3;pass++) {
                int r=min(n,radius);
                for(int i=0;i<=n;i++) {
                    double sum=0;
                    for(int k=i-r;k<=i+r;k++)
                        sum+=k<0 ? 2*t[0]-t[-k] : k>n ? 2*t[n]-t[2*n-k] : t[k];
                    buf[i]=sum/(2*r+1);
                }
                double[] swap=t;t=buf;buf=swap;
            }
            for(int i=0;i<=n;i++) out[axis][i]=(int)round(t[i]);
        }
        return out;
    }
}
