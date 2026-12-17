import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import java.util.*;

/**
 * Derive the centre from both physical banks, without the new centre API.
 * Compile this same file against d81da899b47e and the current plan.
 */
public final class SpacingCheck {
    static final int[] SLOPES={0,128,-271,396,-493,512};
    static final int FIRST=-4, LAST=4;
    static int samples;
    static long entrances;

    static FrontEdge edge(int slope, boolean vertical, long seed) {
        int cx=-1957;
        return vertical ? new FrontEdge(0,4,cx-slope,-512,cx+slope,512,-1,seed)
                        : new FrontEdge(0,4,-512,cx-slope,512,cx+slope,1,seed);
    }

    static double scale(FrontEdge edge) {
        return Math.hypot(edge.bx()-edge.ax(), edge.bz()-edge.az())/(edge.hi()-edge.lo());
    }

    static void measure(boolean legacy) {
        for(int slope:SLOPES) {
            DoubleSummaryStatistics spacing=new DoubleSummaryStatistics();
            DoubleSummaryStatistics axial=new DoubleSummaryStatistics();
            for(boolean vertical:new boolean[]{false,true}) {
                if(vertical && Math.abs(slope)==512) continue;
                for(int seed=0;seed<3;seed++) {
                    FrontEdge e=edge(slope,vertical,FrontEdge.mix(seed+3));
                    for(int i=FIRST;i<LAST;i++) {
                        int[] sums=new int[32];
                        for(int side:new int[]{-1,1}) {
                            var route=FrontPlan.approach(e,i,side);
                            int origin=e.minor(route.get(0).x(),route.get(0).z());
                            for(var b:route) {
                                int along=e.major(b.x(),b.z())-32*i;
                                int outward=side*(e.minor(b.x(),b.z())-origin);
                                entrances=FrontEdge.mix(entrances ^ (long)along<<48 ^ (long)outward<<32 ^
                                        (long)b.dy()<<24 ^ b.state().hashCode());
                            }
                            int[] lo=new int[32],hi=new int[32];
                            Arrays.fill(lo,Integer.MAX_VALUE);
                            Arrays.fill(hi,Integer.MIN_VALUE);
                            for(var piece:FrontPlan.strip(e,i,side,2)) if(piece.part()<=7) for(var b:piece.blocks()){
                                int u=e.major(b.x(),b.z())-32*i;
                                int m=e.minor(b.x(),b.z());
                                lo[u]=Math.min(lo[u],m);
                                hi[u]=Math.max(hi[u],m);
                            }
                            for(int j=0;j<32;j++){
                                if(lo[j]>hi[j])throw new AssertionError("missing primary at "+(32*i+j));
                                sums[j]+=side*(lo[j]+hi[j]);
                            }
                        }
                        for(int sum:sums) {
                            axial.accept(sum*.5);
                            spacing.accept(sum*.5/scale(e));
                            samples++;
                        }
                    }
                }
            }
            System.out.printf(Locale.ROOT,"slope=%d/512 n=%d opposing main lines axial=%.3f perpendicular mean=%.3f min=%.3f max=%.3f%n",
                    slope,spacing.getCount(),axial.getAverage(),spacing.getAverage(),spacing.getMin(),spacing.getMax());
            if (legacy ? Math.abs(axial.getAverage()-39)>2 : Math.abs(spacing.getAverage()-144)>12)
                throw new AssertionError("unexpected spacing at "+slope);
        }
        // From the same run on d81da899b47e. Ignore only translation along the minor axis.
        if(entrances!=0x918c9d02cc511b04L) throw new AssertionError("changed C entrance "+Long.toHexString(entrances));
        System.out.println("PASS "+samples+" opposing pairs and "+samples*2+" unchanged relative entrances");
    }

    public static void main(String[] args) { measure(args.length==1 && args[0].equals("--legacy")); }
}
