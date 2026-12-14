import com.yourname.radaraddon.company.tech.ResearchStages;
import java.util.*;
import java.util.regex.Pattern;
import java.nio.file.*;

public class ResearchCheck {
    static void check(boolean ok,String why) { if(!ok) throw new AssertionError(why); }
    public static void main(String[] args) throws Exception {
        String seed=Files.readString(Path.of("src/main/java/com/yourname/radaraddon/company/tech/TechCatalogSeed.java"));
        var graph=new LinkedHashMap<String,List<String>>();
        var nodes=Pattern.compile("n\\(\"(\\w+)\"[^\n]*?List\\.of\\(([^)]*)\\)").matcher(seed);
        while(nodes.find()) {
            String deps=nodes.group(2).replace("\"","").replace(" ","");
            check(graph.put(nodes.group(1),deps.isEmpty()?List.of():List.of(deps.split(",")))==null,"duplicate node");
        }
        check(graph.size()==61,"node count "+graph.size());
        var recipes=Pattern.compile("r\\(\"(\\w+)\",\\s*\"[^\"]*\",\\s*\"(\\w+)\"").matcher(seed);
        Set<String> ids=new HashSet<>();
        while(recipes.find()) {
            check(ids.add(recipes.group(1)),"duplicate recipe "+recipes.group(1));
            check(graph.containsKey(recipes.group(2)),"unknown tech "+recipes.group(2));
        }
        check(ids.size()==160,"recipe count "+ids.size());
        Set<String> done=new HashSet<>();
        var initial=new ResearchStages(graph,done::contains);
        check(initial.current==0 && !initial.allows("ind_tools",false) && initial.allows("ind_tools",true),"old investment");
        for(var id:graph.keySet()) check(initial.isChoice(id)!=initial.isCore(id),"unassigned "+id);
        for(int s=0;s<3;s++) {
            int tier=s;
            String core=graph.keySet().stream().filter(id->initial.stage(id)==tier&&initial.isCore(id)).findFirst().orElseThrow();
            done.add(core);
            check(new ResearchStages(graph,done::contains).choices(s)==0,"double counted");
            for(int i=0;i<new int[]{2,4,5}[s];i++) {
                check(new ResearchStages(graph,done::contains).current==s,"early advance");
                String id=graph.keySet().stream().filter(k->!done.contains(k)&&k.startsWith("eng_")&&initial.stage(k)==tier&&done.containsAll(graph.get(k))).findFirst().orElseThrow();
                done.add(id);
            }
            done.remove(core);
            check(new ResearchStages(graph,done::contains).current==s,"no core");
            done.add(core);
            check(new ResearchStages(graph,done::contains).current==s+1,"stuck");
        }
        for(int i=0;i<50;i++) for(var id:graph.keySet()) if(done.containsAll(graph.get(id))) done.add(id);
        check(done.size()==61,"inaccessible node");
        graph.put("custom",List.of());
        check(new ResearchStages(graph,k->k.equals("custom")).choices(0)==0,"custom counted");
        graph.keySet().removeIf(k->initial.isChoice(k)&&initial.stage(k)==0);
        check(new ResearchStages(graph,id->id.equals("ind_build")).current==1,"removed electives");
        graph.keySet().removeIf(initial::isCore);
        check(!new ResearchStages(graph,done::contains).enabled,"pack fallback");
        System.out.println("PASS 61 nodes / 160 recipes / 3 gates / completed graph / custom packs");
    }
}
