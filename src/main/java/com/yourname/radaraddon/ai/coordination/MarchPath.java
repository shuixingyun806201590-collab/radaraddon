package com.yourname.radaraddon.ai.coordination;

import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import java.util.*;

/** One continuous road itinerary, including the walk to/from the road. Coordinates are block centres. */
public final class MarchPath {
    public static final int BOARD=320, DROP=200, WAIT=240, CLIMB=32;
    public static boolean pickup(double distance,long waitingTicks){return distance>BOARD && waitingTicks<WAIT;}
    public static boolean pickup(RegionGoal goal,double distance,long waitingTicks){
        return goal.fast()?distance>12 && waitingTicks<WAIT:pickup(distance,waitingTicks);
    }
    public static double dropRange(RegionGoal goal,double initial){
        return goal.fast() && initial<=BOARD?Math.max(5,initial*.2):DROP;
    }
    public static boolean drop(double distance){return distance<=DROP;}
    public static int capacity(int candidates,int places){return Math.max(0,Math.min(candidates,places));}
    public final RegionGoal destination;
    public final boolean road;
    private final double[] points;
    private int next;
    private double best=Double.MAX_VALUE;
    private long progress;
    public long touched;
    private RegionGoal prior;
    public MarchPath(GroundRoadGraph graph,double x,double z,RegionGoal target,long now) {
        destination=target;
        double gx=target.x()+.5,gz=target.z()+.5;
        double[] line=graph==null?null:route(graph,x,z,gx,gz,target.fast());
        road=line!=null;
        points=road?line:new double[]{gx,gz};
        progress=touched=now;
    }
    // Split the two nearest road segments at projections. Starting halfway along a highway
    // must not force a visit to the city behind the group, even when both ends share one edge.
    private static double[] snap(GroundRoadGraph graph,double x,double z,double range) {
        return snap(graph,x,z,range,new BitSet());
    }
    private static double[] snap(GroundRoadGraph graph,double x,double z,double range,BitSet excluded) {
        double[] hit=null;
        for(int e=0;e<graph.edgeLines.size();e++) {
            if(excluded.get(e))continue;
            double[] line=graph.edgeLines.get(e);
            for(int i=2;i<line.length;i+=2) {
                double a=line[i-2],b=line[i-1],dx=line[i]-a,dz=line[i+1]-b;
                double f=Math.min(1,Math.max(0,((x-a)*dx+(z-b)*dz)/Math.max(1e-8,dx*dx+dz*dz)));
                double px=a+f*dx,pz=b+f*dz,d=(x-px)*(x-px)+(z-pz)*(z-pz);
                if(d<range*range){range=Math.sqrt(d);hit=new double[]{e,i-2+2*f,px,pz};}
            }
        }
        return hit;
    }
    private static int split(GroundRoadGraph graph,double[] at) {
        int e=(int)at[0],i=((int)at[1]/2)*2;
        double[] line=graph.edgeLines.get(e);
        int[] ab=graph.edgeEnds.get(e);
        if(at[1]<.001)return ab[0];
        if(at[1]>line.length-2.001)return ab[1];
        int mid=graph.addVertex(at[2],at[3]);
        double[] first=Arrays.copyOf(line,i+4);
        first[i+2]=at[2];first[i+3]=at[3];
        double[] second=Arrays.copyOfRange(line,i,line.length);
        second[0]=at[2];second[1]=at[3];
        graph.edgeEnds.set(e,new int[]{ab[0],mid});graph.edgeLines.set(e,first);
        graph.addEdge(mid,ab[1],second);
        return mid;
    }
    private static double[] route(GroundRoadGraph source,double x,double z,double gx,double gz,boolean fast) {
        double distance=Math.hypot(gx-x,gz-z),range=Math.min(900,distance*.70);
        if(distance<(fast?28:96))return null;
        if(fast)return express(source,x,z,gx,gz,distance,range);
        double[] a=snap(source,x,z,range);
        if(a==null)return null;
        GroundRoadGraph g=new GroundRoadGraph();
        g.vertices.addAll(source.vertices);g.edgeEnds.addAll(source.edgeEnds);g.edgeLines.addAll(source.edgeLines);
        int start=split(g,a);
        double[] b=snap(g,gx,gz,range);
        if(b==null)return null;
        int end=split(g,b);
        if(start==end)return null;
        int[] edges=g.route(start,end);
        if(edges==null)return null;
        List<Double> list=new ArrayList<>();
        double px=x,pz=z,total=0;
        for(int edge:edges) {
            int[] ab=g.edgeEnds.get(edge);
            boolean forward=start==ab[0];
            double[] line=g.edgeLines.get(edge);
            for(int j=0;j<line.length;j+=2) {
                int i=forward?j:line.length-2-j;
                double length=Math.hypot(line[i]-px,line[i+1]-pz);
                if(length<5 && j<line.length-2)continue;
                total+=length;
                if(total>distance*2.4+80)return null;
                px=line[i];pz=line[i+1];
                list.add(px);list.add(pz);
            }
            start=forward?ab[1]:ab[0];
        }
        double exit=Math.hypot(gx-px,gz-pz);
        if(total+exit>distance*2.4+80)return null;
        list.add(gx);list.add(gz);
        return list.stream().mapToDouble(v->v).toArray();
    }
    // Split private edge copies only. A nearby disconnected side road must not hide a through route.
    private static Set<Integer> access(GroundRoadGraph g,double x,double z,double range){
        Set<Integer> points=new LinkedHashSet<>();
        BitSet excluded=new BitSet();
        for(int i=0;i<4;i++){
            double[] at=snap(g,x,z,range,excluded);
            if(at==null)break;
            int before=g.edgeLines.size();
            points.add(split(g,at));
            excluded.set((int)at[0]);
            if(g.edgeLines.size()>before)excluded.set(before);
        }
        return points;
    }
    private static double[] express(GroundRoadGraph source,double x,double z,double gx,double gz,double direct,double range){
        GroundRoadGraph g=new GroundRoadGraph();
        g.vertices.addAll(source.vertices);g.edgeEnds.addAll(source.edgeEnds);g.edgeLines.addAll(source.edgeLines);
        Set<Integer> in=access(g,x,z,range),out=access(g,gx,gz,range);
        if(in.isEmpty() || out.isEmpty())return null;
        int n=g.vertices.size();
        List<List<Integer>> edges=new ArrayList<>(n);
        for(int j=0;j<n;j++)edges.add(new ArrayList<>());
        double[] cost=new double[g.edgeEnds.size()];
        for(int e=0;e<cost.length;e++){
            int[] ab=g.edgeEnds.get(e);
            edges.get(ab[0]).add(e);edges.get(ab[1]).add(e);
            double[] p=g.edgeLines.get(e);
            for(int i=2;i<p.length;i+=2)cost[e]+=.48*Math.hypot(p[i]-p[i-2],p[i+1]-p[i-1]);
        }
        // Compare time in equivalent off-road metres, including both approaches at full cost.
        double[] dist=new double[n];Arrays.fill(dist,Double.POSITIVE_INFINITY);
        int[] back=new int[n];Arrays.fill(back,-1);
        PriorityQueue<double[]> open=new PriorityQueue<>(Comparator.comparingDouble(k->k[0]));
        for(int j:in){
            double[] p=g.vertices.get(j);dist[j]=Math.hypot(x-p[0],z-p[1]);
            open.add(new double[]{dist[j],j});
        }
        int end=-1;
        while(!open.isEmpty()){
            double[] node=open.poll();
            int u=(int)node[1];
            if(node[0]>=direct)break;
            if(node[0]>dist[u])continue;
            if(out.contains(u) && back[u]>=0){
                double[] p=g.vertices.get(u);
                double total=dist[u]+Math.hypot(gx-p[0],gz-p[1]);
                if(total<direct){direct=total;end=u;}
            }
            for(int e:edges.get(u)){
                int[] ab=g.edgeEnds.get(e);
                int v=ab[0]==u?ab[1]:ab[0];
                if(dist[u]+cost[e]>=dist[v])continue;
                dist[v]=dist[u]+cost[e];back[v]=e;
                open.add(new double[]{dist[v],v});
            }
        }
        if(end<0)return null;
        Deque<Double> line=new ArrayDeque<>();
        line.add(gx);line.add(gz);
        while(back[end]>=0){
            int e=back[end];int[] ab=g.edgeEnds.get(e);
            double[] p=g.edgeLines.get(e);
            boolean reverse=ab[1]==end;
            for(int i=0;i<p.length-2;i+=2){
                int j=reverse?p.length-2-i:i;
                line.addFirst(p[j+1]);line.addFirst(p[j]);
            }
            end=reverse?ab[0]:ab[1];
        }
        double[] start=g.vertices.get(end);
        line.addFirst(start[1]);line.addFirst(start[0]);
        return line.stream().mapToDouble(v->v).toArray();
    }
    public boolean onRoad(double x,double z) {
        if(!road || next<2 || next>=points.length-2)return false;
        // The cursor enters the next segment up to 8 m early. Keep the incoming one eligible
        // so the look-ahead does not alternate between 28 and 52 m at every dense sample.
        return nearSegment(next,x,z) || next>=4 && nearSegment(next-2,x,z);
    }
    private boolean nearSegment(int i,double x,double z) {
        double ax=points[i-2],az=points[i-1],dx=points[i]-ax,dz=points[i+1]-az;
        double f=Math.min(1,Math.max(0,((x-ax)*dx+(z-az)*dz)/Math.max(.001,dx*dx+dz*dz)));
        return Math.hypot(x-ax-f*dx,z-az-f*dz)<5;
    }
    public int[] preview(){
        if(!road)return new int[0];
        int pairs=(points.length-next)/2,n=Math.min(96,pairs);
        int[] result=new int[2*n];
        for(int i=0;i<n;i++){
            int j=next+2*(int)((long)i*(pairs-1)/Math.max(1,n-1));
            result[2*i]=(int)Math.floor(points[j]);result[2*i+1]=(int)Math.floor(points[j+1]);
        }
        return result;
    }
    public void reset(long now){progress=now;best=Double.MAX_VALUE;prior=null;}
    public void waitForLoad(long now){progress=now;}
    /** Keep the final assignment through small position changes around the transit boundary. */
    public static boolean directApproach(double distance,boolean loaded,boolean alreadyDirect) {
        return loaded && distance <= (alreadyDirect ? 68 : 56);
    }
    public boolean stalled(long now){return now-progress>400;}
    public RegionGoal leg(double x,double z,long now) {return leg(x,z,now,false);}
    public RegionGoal driveLeg(double x,double z,long now) {return leg(x,z,now,true);}
    private RegionGoal leg(double x,double z,long now,boolean driving) {
        touched=now;
        int old=next;
        while(next+2<points.length) {
            double dx=points[next+2]-points[next],dz=points[next+3]-points[next+1];
            double len=Math.hypot(dx,dz),sx=x-points[next],sz=z-points[next+1];
            boolean passed=len>0 && sx*dx+sz*dz>0 && Math.abs(sx*dz-sz*dx)<5*len && Math.hypot(sx,sz)<32;
            if(!passed && Math.hypot(sx,sz)>8)break;
            next+=2;
        }
        double remaining=Math.hypot(points[next]-x,points[next+1]-z);
        if(next!=old || remaining+1<best){progress=now;best=remaining;}
        boolean cruise=driving && onRoad(x,z);
        // Crossing a polyline sample does not invalidate a waypoint further down the same road.
        if(prior!=null && (next==old || driving) && prior.distance(x,z)>(cruise?24:11)
            && prior.distance(x,z)<(driving?58:40) && (prior.x()+.5-x)*(points[next]-x)+(prior.z()+.5-z)*(points[next+1]-z)>0)return prior;
        // Limit the local navigation query to one loaded window and skip dense collinear samples.
        double reach=cruise?52:28,px=x,pz=z;
        for(int i=next;i<points.length;i+=2) {
            double dx=points[i]-px,dz=points[i+1]-pz,len=Math.hypot(dx,dz);
            if(len>reach){px+=dx*reach/len;pz+=dz*reach/len;break;}
            px=points[i];pz=points[i+1];reach-=len;
            if(reach<10 || i+2>=points.length || i==0)break;
            double vx=points[i+2]-px,vz=points[i+3]-pz;
            if(dx*vx+dz*vz<.94*len*Math.hypot(vx,vz)){
                // A short bend must not become a stop every 6 m. Aim just beyond it, still on the road.
                if(cruise && Math.hypot(px-x,pz-z)<15 && dx*vx+dz*vz>0){
                    double f=Math.min(1,10/Math.max(.01,Math.hypot(vx,vz)));
                    px+=vx*f;pz+=vz*f;
                }
                break;
            }
        }
        return prior=new RegionGoal((int)Math.floor(px),(int)Math.floor(pz),-1,-1);
    }
}
