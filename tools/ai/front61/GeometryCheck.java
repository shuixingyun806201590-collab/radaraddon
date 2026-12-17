import com.yourname.radaraddon.campaign.OperationGeometry;
import com.yourname.radaraddon.campaign.front.FrontAge;
import com.yourname.radaraddon.campaign.front.FrontBlock;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPiece;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import com.yourname.radaraddon.campaign.front.FrontRole;

import com.yourname.radaraddon.campaign.front.FrontShelter;
import java.util.*;

/** Pure Java 17. Compile with OperationGeometry and the campaign/front voxel classes. */
public final class GeometryCheck {
    private static final int[] SIDES = {-1, 1};
    private static int snapshots, pieces, blocks, keys, lines, batches, shortCuts;
    private static final int DEPTH=320;
    private static String context = "";

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason + " " + context);
    }

    private static void clock() {
        long[] at = {144000, 720000, 2592000, 12096000};
        for (long start : new long[]{0, 71, 3_000_000_000L, Long.MAX_VALUE - at[3] - 1}) {
            for (int i = 0; i < at.length; ++i) {
                long now = start + at[i];
                require(FrontAge.stage(now - 1, start) == i, "too early");
                require(FrontAge.remaining(now - 1, start) == 1, "last tick");
                require(FrontAge.stage(now, start) == i + 1, "missed threshold");
                require(FrontAge.stage(now + 1, start) == i + 1, "lost stage");
                long next = i == 3 ? 0 : at[i + 1] - at[i];
                require(FrontAge.remaining(now, start) == next, "countdown");
            }
        }
        require(FrontAge.stage(10, 11) == 0 && FrontAge.stage(Long.MAX_VALUE, -1) == 0, "unknown or future");
        require(FrontAge.stage(Long.MAX_VALUE, 0) == 4, "long epoch");
        Set<String> labels = new HashSet<>();
        for (int i = 0; i <= 4; i++) require(labels.add(FrontAge.name(i)), "duplicate stage");
    }

    private static int[] reverse(int[] polygon) {
        int[] r = new int[polygon.length];
        for (int i = 0; i < r.length; i += 2) System.arraycopy(polygon, i, r, r.length - i - 2, 2);
        return r;
    }

    private static int[] district(int[] border, List<int[]> points, int i) {
        int[] p = points.get(i);
        return OperationGeometry.district(border, p[0], p[1], points);
    }

    private static FrontEdge districtPair(int ox, int oz, int dx, int dz, long seed) {
        int[] border = {ox-320, oz-320, ox+320, oz-320, ox+320, oz+320, ox-320, oz+320};
        int x = ox+dx, z = oz+dz;
        List<int[]> towns = List.of(new int[]{x,z}, new int[]{ox-dx,oz-dz});
        int[] a = district(border, towns, 0), b = district(border, towns, 1);
        List<FrontEdge> result = FrontEdge.between(12, 4, a,b,x,z,seed);
        require(OperationGeometry.borders(a,b) && result.size()==1, "shared map boundary");
        require(result.equals(FrontEdge.between(12,4,reverse(a),reverse(b),x,z,seed)), "winding");
        FrontEdge edge = result.get(0);
        FrontEdge flipped = FrontEdge.between(4,12,b,a,ox-dx,oz-dz,seed).get(0);
        require(edge.home()==-flipped.home() && edge.lo()==flipped.lo() && edge.hi()==flipped.hi(), "swap");
        require(edge.lo()<edge.hi() && edge.at(edge.major(ox,oz))==edge.minor(ox,oz), "midpoint");
        int sign = Integer.signum(edge.minor(x,z)-edge.at(edge.major(x,z)));
        require(sign==edge.home() && edge.town(sign)==12 && edge.town(-sign)==4, "territory");
        for (int k=edge.lo(); k<=edge.hi(); k++) {
            require(edge.at(k)==flipped.at(k), "asymmetric edge");
            if(k>edge.lo()) require(Math.abs(edge.at(k)-edge.at(k-1))<=1, "raster gap");
        }
        int before = Math.floorDiv(edge.lo()-1,32), after = Math.floorDiv(edge.hi(),32);
        require(FrontPlan.strip(edge,before,1,4).isEmpty() && FrontPlan.strip(edge,after,-1,4).isEmpty(), "outside polygon");
        return edge;
    }

    private static void junctions() {
        int[] border = {-384,-384,384,-384,384,384,-384,384};
        List<int[]> towns = List.of(new int[]{-96,-96}, new int[]{96,-96}, new int[]{-96,96}, new int[]{96,96});
        for(int i=0;i<4;i++) for(int j=i+1;j<4;j++) {
            int[] a=district(border,towns,i), b=district(border,towns,j), p=towns.get(i);
            boolean touching = (i ^ j) != 3;
            require(OperationGeometry.borders(a,b)==touching, "map vertex contact");
            require(FrontEdge.between(i,j,a,b,p[0],p[1],41).size()==(touching?1:0), "point-only contact");
        }
        int[] a={0,0,29,0,29,50,0,50}, b={29,0,0,0,0,-50,29,-50};
        require(FrontEdge.between(1,2,a,b,2,8,1).isEmpty(), "edge shorter than one strip");
    }

    private static long column(int x,int z) { return ((long)x<<32) | (z&0xffffffffL); }

    private static void connected(Set<Long> cells) {
        require(!cells.isEmpty(), "no trench");
        ArrayDeque<Long> queue=new ArrayDeque<>();
        long start=cells.iterator().next();
        cells.remove(start);
        queue.add(start);
        while(!queue.isEmpty()){
            long p=queue.remove();
            int x=(int)(p>>32),z=(int)p;
            for(int side:SIDES) {
                long a=column(x+side,z),b=column(x,z+side);
                if(cells.remove(a))queue.add(a);
                if(cells.remove(b))queue.add(b);
            }
        }
        require(cells.isEmpty(), "trench gap across strips or connector");
    }

    private static void checkPlan(FrontEdge edge, int strip, int side, boolean full, Set<Long> cuts) {
        context=edge+" strip="+strip+" side="+side;
        List<FrontPiece> finalPlan=FrontPlan.strip(edge,strip,side,4);
        if(full) for(int s=0;s<=4;s++) {
            int stage=s;
            var want=finalPlan.stream().filter(p->p.stage()<=stage).sorted(Comparator.comparingInt(FrontPiece::part)).toList();
            var got=FrontPlan.strip(edge,strip,side,s).stream().sorted(Comparator.comparingInt(FrontPiece::part)).toList();
            require(got.equals(want), "changed earlier footprint, stage "+s);
            var split=new ArrayList<FrontPiece>();
            for (int band=0;band<6;band++) {
                var batch=FrontPlan.band(edge,strip,side,s,band);
                int since=switch(band){case 0->1;case 2,4->3;default->2;};
                require(FrontPlan.enabled(band,s)==(s>=since),"incorrect band clock");
                if(s<since)require(batch.isEmpty(),"premature band "+band);
                for(var piece:batch)require(bandOf(piece.part())==band,"misplaced piece");
                split.addAll(batch);
                batches++;
            }
            split.sort(Comparator.comparingInt(FrontPiece::part));
            require(split.equals(got),"independent batches disagree with combined plan at stage "+s);
            snapshots++;
        }
        String[] compass={"north","east","south","west"};
        int rotation=edge.alongX()?(side>0?0:2):(side>0?3:1);
        Set<Long> ids=new HashSet<>();
        int[] owners=new int[32*DEPTH], heights=new int[owners.length];
        int flags=0;
        Set<Long> initial=full?new HashSet<>():null;
        int early=0,main=0,second=0,third=0;
        for(FrontPiece p:finalPlan) {
            pieces++;
            int band=bandOf(p.part());
            require(!p.blocks().isEmpty() && band>=0 && FrontPlan.bandFor(p.part())==band, "empty or invalid piece");
            require(ids.add(edge.key(strip,side,p.part())), "duplicate part key");
            flags|=1<<p.stage();
            int expected=p.part()==16?(Math.floorMod(strip,3)==0?3:4):
                    p.part()<4?1:(band==2||band==4)?3:2;
            require(p.stage()==expected, "incorrect phase");
            require(p.level()==(p.part()==16), "inconsistent foundation");
            boolean oriented=false,entrance=false;
            require(p.level()==(p.post()!=null), "post ownership");
            if (p.level()) require(p.part()==16 && p.post().role()==FrontRole.of(strip), "post role");
            List<FrontShelter.Cell> cells=p.level()?FrontShelter.design(p.stage(),edge.key(strip,side,0),p.post().role()):List.of();
            int x0=0,z0=0,n=0;
            for(FrontBlock b:p.blocks()) {
                blocks++;
                int k=edge.major(b.x(),b.z()), r=(edge.minor(b.x(),b.z())-edge.at(k))*side;
                int u=k-strip*32;
                if(u<0 || u>=32 || r<1 || r>=DEPTH) throw new AssertionError("crossed strip or ownership: "+b+" part="+p.part()+" "+context);
                if(p.part()==13 || p.part()==14) require(u/16==p.part()-13, "wire intrudes on next half");
                if(p.level()){
                    var ref=cells.get(n++);
                    int x=ref.x(),z=ref.z();
                    for(int q=0;q<rotation;q++){int t=x;x=-z;z=t;}
                    if(n==1){x0=b.x()-x;z0=b.z()-z;}
                    require(x0+x==b.x() && z0+z==b.z() && ref.y()==b.dy(),"rotated footprint");
                    if(ref.x()==0 && ref.z()==6 && ref.y()==0){
                        require(b.state().equals("air")&&edge.minor(x,z)==6*side,"entrance points away from town");
                        entrance=true;
                    }
                    if(ref.state().contains("_stairs[")) {
                        for(int q=0;q<4;q++)if(ref.state().contains("facing="+compass[q])){
                            require(b.state().contains("facing="+compass[(q+rotation)%4]),"slope orientation");
                            oriented=true;
                        }
                    }
                }
                int i=u*DEPTH+r;
                if(owners[i]!=0 && owners[i]!=p.part()+1) throw new AssertionError("two pieces in one column: "+b+" parts="+(owners[i]-1)+","+p.part()+" "+context);
                owners[i]=p.part()+1;
                require(b.dy()>=-8 && b.dy()<=16 && !b.state().isBlank(), "bad voxel");
                int bit=1<<(b.dy()+8);
                require((heights[i]&bit)==0, "repeated voxel");
                heights[i]|=bit;
                if(b.dy()==0 && b.state().equals("air")){
                    if(p.part()<4){
                        early|=1<<u;
                        if(full)initial.add(column(b.x(),b.z()));
                    }
                    if(p.part()<8)main|=1<<u;
                    if(band==1)second|=1<<u;
                    if(band==2)third|=1<<u;
                    if(full && p.part()<=11)cuts.add(column(b.x(),b.z()));
                }
            }
            if(p.level()){
                require(oriented && entrance && n==cells.size(), "missing slope or entrance");
                require(x0==p.post().x() && z0==p.post().z() && p.post().dy()==FrontShelter.postHeight(p.post().role()),"post centre");
            }
        }
        require(early!=0 && early!=-1,"2 h must be interrupted");
        if(full){connected(initial);shortCuts++;}
        require(main==-1 && second==-1 && third==-1,"missing lane cross section");
        require(flags==(2|4|8|(Math.floorMod(strip,3)==0?0:16)), "missing phase");
    }

    static int bandOf(int part) {
        if(part<0 || part>51 || part>=20 && part<=24)return -1;
        return part<20?0:part<=28?1:part<=32?2:part<=40?3:part<=48?4:5;
    }

    private static void keys() {
        Set<Long> seen = new HashSet<>();
        require(FrontPlan.BANDS==6,"unexpected band count");
        for(int part=-1;part<=63;part++)require(FrontPlan.bandFor(part)==bandOf(part),"legacy seal or band mismatch at "+part);
        for(FrontEdge edge:List.of(districtPair(0,0,0,100,17),districtPair(0,0,100,0,17)))
            for(int strip:new int[]{-937490,-65536,-17,-1,0,1,17,65536,937490})
                for(int side:SIDES) for(int part=0;part<=51;part++) {
                    if(bandOf(part)<0)continue;
                    require(seen.add(edge.key(strip,side,part)), "cross-strip key collision");
                    keys++;
                }
    }

    public static void main(String[] args) {
        clock();
        junctions();
        keys();
        int[][] axes={{0,100},{-100,0},{100,100},{100,-100},{88,-43},{-39,-95},{-96,97}};
        for(int i=0;i<axes.length;i++) {
            int x=i==5?-29_999_000:-101, z=i==5?29_999_000:-237;
            FrontEdge e=districtPair(x,z,axes[i][0],axes[i][1],i+19);
            for(int side:SIDES) {
                Set<Long> cuts=new HashSet<>();
                int strip=Math.floorDiv(e.major(x,z),32);
                for(int j=strip-3;j<=strip+3;j++)checkPlan(e,j,side,true,cuts);
                connected(cuts);
                lines++;
            }
        }
        for(int seed=0;seed<64;seed++) {
            int[] axis=axes[seed%axes.length];
            FrontEdge edge=districtPair(-32,-64,axis[0],axis[1],FrontEdge.mix(seed));
            for(int side:SIDES) for(int i=-3;i<=2;i++)checkPlan(edge,i,side,false,null);
        }
        System.out.printf("PASS 4 age boundaries, %d keys, %d phase snapshots, %d batches, %d initial cuts, %d connected lines, %d pieces, %d voxels%n",
                keys,snapshots,batches,shortCuts,lines,pieces,blocks);
    }
}
