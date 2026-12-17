import com.yourname.radaraddon.campaign.front.*;
import java.util.*;

/** Java 17. The checks use the actual strip columns and survey height functions. */
public final class PassageCheck {
    static int houses, rises, blocked, shortest=1000, longest;
    static final Set<String> markers = new HashSet<>();

    static void check(boolean ok,String failure) {
        if(!ok) throw new AssertionError(failure);
    }

    static void levels() {
        for (int min : new int[]{-54,70,298}) for(int range=0;range<=5;range++)
            for (int start=min-7;start<=min+6;start++) for(int end=min-5;end<=min+8;end++) {
                int base=FrontPlan.foundation(min,min+range,start,end);
                if (base==Integer.MIN_VALUE) {
                    check(range>3 || start<min-2 || start>min+range-2 || end<min || end>min+range,
                            "rejected ordinary slope");
                    blocked++;
                    continue;
                }
                check(range<=3 && base>=min+range-1 && base<=min+2,"cut or fill limit");
                int prev=start;
                for (int z=-6;z<=7;z++) {
                    int y=z==7 ? end : FrontPlan.passageFloor(base,start,end,z);
                    check(Math.abs(y-prev)<=1,"vertical gap");
                    if(y!=prev) {
                        int low=y<prev?z:z-1;
                        check(Math.abs(low)>=4,"step enters a low ceiling");
                        rises++;
                    }
                    if(Math.abs(z)<=4)check(y==base-1,"interior not level");
                    if(z<=6)check(y>=min+range-4 && y<=min+3,"ramp outside surveyed volume");
                    prev=y;
                }
            }
        check(FrontPlan.foundation(70,70,68,70)==70,"flat shelter");
        check(rises>0 && blocked>0,"missing varied terrain");
    }

    static void strip(FrontEdge edge,int index,int side) {
        List<FrontBlock> boards=FrontPlan.approach(edge,index,side);
        List<FrontPiece> pieces=FrontPlan.strip(edge,index,side,4);
        FrontPiece house=pieces.stream().filter(p->p.part()==16).findFirst().orElseThrow();
        FrontPost post=house.post();
        check(post.role()==FrontRole.of(index),"role mismatch");
        check(house.stage()==(Math.floorMod(index,3)==0?3:4),"age mismatch");
        check(boards.size()>=3,"missing channel");
        var origin=boards.get(0);
        int k=edge.major(origin.x(),origin.z());
        check(edge.minor(origin.x(),origin.z())==FrontPlan.center(edge,k,side,0),"approach starts outside main trench");
        check(edge.major(post.x(),post.z())==k,"shifted shelter axis");
        check(side*(edge.minor(post.x(),post.z())-edge.minor(origin.x(),origin.z()))==boards.size()+6,
                "unreserved gap in front of doorway");
        shortest=Math.min(shortest,boards.size());
        longest=Math.max(longest,boards.size());
        int start=-6-boards.size();
        Map<Integer,Map<Integer,String>> path=new HashMap<>();
        for (var piece:pieces) for(var b:piece.blocks()) {
            int dx=b.x()-post.x(), dz=b.z()-post.z();
            if(edge.major(dx,dz)!=0) continue;
            int z=side*edge.minor(dx,dz);
            if(z<start || z>8) continue;
            check((Math.abs(z)<=6)==piece.level(),"crossed house boundary");
            if(z<-6)check(piece.part()<=11 && piece.stage()<=2,"connector belongs to wrong piece");
            var row=path.computeIfAbsent(z,key->new HashMap<>());
            check(row.put(b.dy(),b.state())==null,"duplicate route cell");
        }
        for(int z=start;z< -6;z++) {
            var step=boards.get(z-start);
            check(step.x()==post.x()+edge.x(0,z*side) && step.z()==post.z()+edge.z(0,z*side),"board misaligned");
            var row=path.get(z);
            check(step.state().equals(row.get(-2)) && step.state().endsWith("_planks"),"planned board absent");
            check("air".equals(row.get(-1)) && "air".equals(row.get(0)),"blocked approach");
        }
        for(int z=-6;z<=6;z++) {
            var row=path.get(z);
            check(row.containsKey(-1) && !"air".equals(row.get(-1)),"missing floor");
            check("air".equals(row.get(0)) && "air".equals(row.get(1)),"ceiling below two blocks");
            if(Math.abs(z)>=4)check("air".equals(row.getOrDefault(2,"air")),"roof over step");
        }
        check(!path.containsKey(7)&&!path.containsKey(8),"back exit obstructed");
        var roof=path.get(0);
        check(Collections.max(roof.keySet())==post.dy(),"centre covered");
        for(int y=post.dy()-1;y<=post.dy();y++){
            String state=roof.get(y);
            check(state!=null && !state.equals("air") && !state.contains("slab") && !state.contains("stairs"),"hollow post");
        }
        markers.add(roof.get(post.dy()));
        houses++;
    }

    public static void main(String[] args) {
        levels();
        for(int slope:new int[]{-512,-443,0,91,367,511,512}) for(int seed=0;seed<10;seed++) {
            int m=-slope, n=slope;
            for(var edge:List.of(new FrontEdge(0,4,-512,m,512,n,1,seed),
                    new FrontEdge(0,4,m,-512,n,512,-1,seed))) if(edge.hi()>edge.lo())
                for(int side:new int[]{-1,1}) for(int index=-3;index<3;index++) strip(edge,index,side);
        }
        check(markers.size()==3,"role silhouettes indistinct");
        System.out.printf("PASS %d through routes, %d..%d boards, %d grade changes, %d unsafe profiles rejected%n",
                houses,shortest,longest,rises,blocked);
    }
}
