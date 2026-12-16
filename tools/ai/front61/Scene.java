import com.yourname.radaraddon.campaign.front.*;
import java.nio.file.*;
import java.util.*;

public class Scene {
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]);Files.createDirectories(dir);
        FrontEdge edge=new FrontEdge(0,4,-2048,0,2048,0,1,345673L);
        for (int stage=1;stage<=Integer.parseInt(args[1]);stage++) {
            Set<String> seen=new HashSet<>();
            try (var w=Files.newBufferedWriter(dir.resolve(stage+".tsv"))) {
                for(int i=-4;i<4;i++)for(int side:new int[]{1,-1})
                    for(FrontPiece p:FrontPlan.strip(edge,i,side,stage))for(FrontBlock b:p.blocks()) {
                        String key=b.x()+"\t"+b.dy()+"\t"+b.z();
                        if(!seen.add(key))throw new AssertionError("overlap "+key+" "+p.part());
                        w.write(key+"\t"+b.state()+"\n");
                    }
            }
            System.out.println(stage+" : "+seen.size());
        }
    }
}
