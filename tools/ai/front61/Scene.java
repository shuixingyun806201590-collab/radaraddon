import com.yourname.radaraddon.campaign.front.*;
import java.nio.file.*;
import java.util.*;

public class Scene {
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]); Files.createDirectories(dir);
        FrontEdge edge=new FrontEdge(0,4,-2048,0,2048,0,1,345673L);
        for (int stage=1;stage<=Integer.parseInt(args[1]);stage++) {
            Set<String> seen=new HashSet<>();
            // Sidecars allow a preview to hide only the selected shelter's roof,
            // without guessing its extent or changing the block-state export.
            try (var w=Files.newBufferedWriter(dir.resolve(stage+".tsv"));
                 var lanes=Files.newBufferedWriter(dir.resolve(stage+"-lanes.tsv"));
                 var sites=Files.newBufferedWriter(dir.resolve(stage+"-sites.tsv"));
                 var roofs=Files.newBufferedWriter(dir.resolve(stage+"-roofs.tsv"))) {
                for(int i=-4;i<4;i++)for(int side:new int[]{1,-1})
                    for(FrontPiece p:FrontPlan.strip(edge,i,side,stage)) {
                        int band=FrontPlan.bandFor(p.part());
                        FrontPost post=p.post();
                        String id=i+"\t"+side+"\t";
                        if(post!=null) {
                            FrontBlock floor=FrontPlan.approach(edge,i,side).get(0);
                            sites.write(id+post.x()+"\t"+post.dy()+"\t"+post.z()+"\t"
                                    +floor.x()+"\t"+floor.dy()+"\t"+floor.z()+"\n");
                        }
                        for(FrontBlock b:p.blocks()) {
                            String key=b.x()+"\t"+b.dy()+"\t"+b.z();
                            if(!seen.add(key))throw new AssertionError("overlap "+key+" "+p.part());
                            w.write(key+"\t"+b.state()+"\n");
                            // Only label centre cells actually dug in this stage. The first stage has gaps.
                            if(band>=0 && band<3 && b.dy()==0 && b.state().equals("air")
                                    && b.z()==FrontPlan.center(edge,b.x(),side,band))
                                lanes.write(side+"\t"+band+"\t"+b.x()+"\t"+b.z()+"\n");
                            if(post!=null && b.dy()>=2 && !b.state().equals("air")) roofs.write(id+key+"\n");
                        }
                    }
            }
            System.out.println(stage+" : "+seen.size());
        }
    }
}
