import com.yourname.radaraddon.campaign.rail.*;
import java.nio.file.*;
import java.util.*;

public class RailRepairCheck {
    public static void main(String[] args) throws Exception {
        for (int i=1; i<16; i++) {
            String shape = RailJunction.shape(i);
            if (Integer.bitCount(i)<=2 ? RailJunction.axes(shape)!=i : !shape.isEmpty()) throw new AssertionError(i);
        }
        if (!RailJunction.shape(3).equals("cr_o") || !RailJunction.shape(6).equals("cr_pdz")
                || !RailJunction.shape(12).equals("cr_d") || RailJunction.axes("ascending")!=0) throw new AssertionError();
        var fence = new RailRepairPatch(0,"minecraft:spruce_fence[east=false,north=false,south=false,waterlogged=false,west=false]","xo",false);
        if (!fence.matches(fence.after().replace("south=false","south=true").replace("north=false","north=true"))
                || fence.matches("minecraft:air") || fence.matches(fence.after().replace("spruce","oak"))
                || fence.matches(fence.after().replace("waterlogged=false","waterlogged=true"))) throw new AssertionError("fence guard");
        if (args.length==0) return;
        Map<Integer,List<int[]>> routes = new TreeMap<>();
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            int[] v = Arrays.stream(line.split(" ")).mapToInt(Integer::parseInt).toArray();
            List<int[]> route = new ArrayList<>();
            for (int i=1; i<v.length; i+=5) route.add(Arrays.copyOfRange(v,i,i+5));
            routes.put(v[0],route);
        }
        var plan = RailRepairPlan.read(Path.of(args[1]), routes);
        System.out.println("routes="+routes.size()+" patches="+plan.patches.size()+" curves="+plan.curves.size());
        if (plan.patches.stream().noneMatch(p -> p.key()==RailRepairPlan.key(-12805,95,-7461) && p.turn() && p.after().equals("minecraft:air"))
            || plan.patches.stream().noneMatch(p -> p.key()==RailRepairPlan.key(-13193,96,-8025) && p.shape().equals("cr_pdz") && p.turn())
            || plan.curves.stream().noneMatch(c -> (c[0]==-12805 && c[2]==-7485) || (c[3]==-12805 && c[5]==-7485)))
            throw new AssertionError("lost approach or missing crossing");
    }
}
