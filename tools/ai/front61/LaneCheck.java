import com.yourname.radaraddon.campaign.front.*;
import java.util.*;

/**
 * Pure Java 17. Use actual floor and air voxels, never treating nearby
 * board textures, houses, decorations or craters as connected paths.
 */
public final class LaneCheck {
    private static final int DEPTH=320;
    private static final int[] TARGET={72,120,165};
    private static final DoubleSummaryStatistics[] DIST={
        new DoubleSummaryStatistics(), new DoubleSummaryStatistics(), new DoubleSummaryStatistics()};
    private static int lanes,joins,groups,networks,shortEdges,maxR;
    private static long openCells;
    private final FrontEdge edge;
    private final int first,side,span;
    private final int[] base,queue,seen;
    private final byte[] shape,band;
    private int stamp;

    LaneCheck(FrontEdge edge,int first,int strips,int side) {
        this.edge=edge;
        this.first=first*32;
        this.side=side;
        span=32*strips;
        base=new int[span];
        for(int u=0;u<span;u++)base[u]=edge.at(this.first+u);
        int size=span*DEPTH;
        queue=new int[size]; seen=new int[size]; shape=new byte[size]; band=new byte[size];
        for(int i=first;i<first+strips;i++) {
            for(var piece:FrontPlan.strip(edge,i,side,4)){
                int part=piece.part();
                if(part>11 && part<25 || part>=49)continue;
                int id=part<=11?0:part<=28?1:part<=32?2:part<=40?3:4;
                for(var b:piece.blocks()) {
                    int u=edge.major(b.x(),b.z())-this.first;
                    int r=side*(edge.minor(b.x(),b.z())-base[u]);
                    if(r<=0 || r>=DEPTH)fail("outside lane grid",u*DEPTH);
                    maxR=Math.max(maxR,r);
                    int p=u*DEPTH+r;
                    band[p]=(byte)(1<<id);
                    boolean air=b.state().equals("air");
                    if(b.dy()==0 && air)shape[p]|=1;
                    else if(b.dy()==-1)shape[p]|=air?2:8;
                    else if(b.dy()==-2 && !air)shape[p]|=4;
                    else if(b.dy()>0 && !air)shape[p]|=16;
                }
            }
        }
        for(int p=0;p<shape.length;p++) {
            // Raised mud banks and shallow ledges alongside later lanes must
            // never rescue a broken two-block channel in this flood fill.
            if((shape[p]&1)==0 || band[p]!=1 && shape[p]==9)band[p]=0;
            else {
                // The original first lane also has short exit steps at -1.
                if(shape[p]!=7 && shape[p]!=9)fail("missing floor or blocked head",p);
                openCells++;
            }
        }
    }

    private void fail(String reason,int p) {
        int k=first+p/DEPTH;
        throw new AssertionError(reason+" edge="+edge+" side="+side+" k="+k+" strip="+Math.floorDiv(k,32)
                +" r="+(p%DEPTH)+" band bits="+band[p]);
    }

    private void centers() {
        int m0=edge.minor(edge.ax(),edge.az()),m1=edge.minor(edge.bx(),edge.bz());
        double scale=Math.hypot(edge.bx()-edge.ax(),edge.bz()-edge.az())/(edge.hi()-edge.lo());
        for(int u=0;u<span;u++) {
            int k=first+u;
            double border=m0+(double)(k-edge.lo())*(m1-m0)/(edge.hi()-edge.lo());
            double previous=0;
            for(int i=0;i<3;i++) {
                int m=FrontPlan.center(edge,k,side,i);
                int r=side*(m-base[u]);
                if(r<=0 || r>=DEPTH)fail("centre beyond strip",u*DEPTH);
                int p=u*DEPTH+r;
                if(band[p]!=(1<<i) || shape[p]!=7)fail("centre does not traverse actual channel",p);
                double distance=side*(m-border)/scale;
                if(Math.abs(distance-TARGET[i])>13 || distance-previous<20)fail("wrong perpendicular spacing",p);
                if(FrontPlan.focus(edge,k,side,i)!=m)fail("lane focus offset",p);
                int gap=i==0?5:i+2;
                double focus=side*(FrontPlan.focus(edge,k,side,gap)-border)/scale;
                if(focus<=previous || focus>=distance)fail("gap focus outside adjacent lines",p);
                DIST[i].accept(distance);
                previous=distance;
            }
        }
    }

    // Orthogonal world neighbours. A +1 change along a diagonal border
    // sometimes shifts the signed minor coordinate by -1 or +1 as well.
    private int neighbor(int p,int dir) {
        if(dir==0)return p-1;
        if(dir==1)return p+1;
        int u=p/DEPTH,v=u+(dir==2?-1:1);
        if(v<0 || v>=span)return -1;
        return v*DEPTH+p%DEPTH+side*(base[u]-base[v]);
    }

    private int fill(int start,int mask) {
        int n=1,touch=0;
        seen[start]=stamp;
        queue[0]=start;
        for(int head=0;head<n;head++)for(int d=0;d<4;d++){
            int q=neighbor(queue[head],d);
            if(q<0 || q>=band.length || seen[q]==stamp)continue;
            if((band[q]&mask)==0){touch|=band[q];continue;}
            queue[n++]=q;
            seen[q]=stamp;
        }
        return touch;
    }

    private void connected(int mask) {
        stamp++;
        int n=0;
        for(int i=0;i<band.length;i++)if((band[i]&mask)!=0 && seen[i]!=stamp){
            if(n++>0)fail("separate component for mask "+mask,i);
            fill(i,mask);
        }
        if(n==0)fail("no walkable channel",0);
    }

    private void links(int gap) {
        stamp++;
        int mask=8<<gap;
        for(int a=0,end;a<span;a=end) {
            end=Math.min(span,a+((Math.floorDiv(first+a,32)&1)==0?64:32));
            boolean found=false;
            for(int i=a*DEPTH;i<end*DEPTH;i++)if(band[i]==mask) {
                found=true;
                if(seen[i]==stamp)continue;
                int touch=fill(i,mask);
                if((touch&(3<<gap))!=(3<<gap))fail("dead communication path, touches "+touch,i);
                joins++;
            }
            if(!found)fail("no path for gap "+gap+" in paired strips",a*DEPTH);
            groups++;
        }
    }

    private void run() {
        centers();
        for(int i=0;i<3;i++){ connected(1<<i); lanes++; }
        links(0); links(1);
        connected(1|2|8); // End of stage 2, before the third lane can bridge anything.
        connected(1|2|4|8|16);
        networks+=2;
    }

    public static void main(String[] args) {
        for(int slope:new int[]{0,-1,1,-67,71,-103,133,-186,225,256,-287,301,-355,399,-414,466,-480,499,-510,511,512,-512}) {
            for(boolean alongX:new boolean[]{true,false}){
                if(!alongX && Math.abs(slope)==512)continue;
                for(int offset:new int[]{-29_999_008,-33312,-64,96,29_998_976}){
                    int x=alongX?512:slope,z=alongX?slope:512;
                    var edge=new FrontEdge(12,4,offset-x,-offset-z,offset+x,-offset+z,alongX?1:-1,
                            FrontEdge.mix((long)offset*97+slope));
                    int mid=offset/32*(alongX?1:-1);
                    int first=Math.floorDiv(mid,2)*2-4;
                    for(int side:new int[]{-1,1})new LaneCheck(edge,first,8,side).run();
                }
            }
        }
        for(int i:new int[]{-4,-3,-1,0,1,2})for(int side:new int[]{-1,1}){
            var edge=new FrontEdge(12,4,i*32,0,i*32+32,23,1,i);
            new LaneCheck(edge,i,1,side).run();
            shortEdges++;
            // A clipped edge with one missing mate at each end.
            int start=2*i+1;
            var shortRun=new FrontEdge(12,4,start*32-17,43,start*32+64+11,-46,-1,~i);
            new LaneCheck(shortRun,start,2,side).run();
        }
        for(int i=0;i<3;i++){
            var d=DIST[i];
            if(Math.abs(d.getAverage()-TARGET[i])>3)throw new AssertionError("biased lane "+i);
            System.out.printf(Locale.ROOT,"lane %d true perpendicular distance n=%d mean=%.3f range %.3f..%.3f%n",
                    i,d.getCount(),d.getAverage(),d.getMin(),d.getMax());
        }
        System.out.printf("PASS %d lanes, %d links across %d pair/gap checks, %d networks, %d single strips, %d cuts, max r=%d%n",
                lanes,joins,groups,networks,shortEdges,openCells,maxR);
    }
}
