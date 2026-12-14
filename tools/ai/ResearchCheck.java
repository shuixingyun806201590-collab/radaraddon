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
        check(graph.size()==91,"node count "+graph.size());
        var recipes=Pattern.compile("r\\(\"(\\w+)\",\\s*\"[^\"]*\",\\s*\"(\\w+)\"").matcher(seed);
        Set<String> ids=new HashSet<>();
        while(recipes.find()) {
            check(ids.add(recipes.group(1)),"duplicate recipe "+recipes.group(1));
            check(graph.containsKey(recipes.group(2)),"unknown tech "+recipes.group(2));
        }
        check(ids.size()==344,"recipe count "+ids.size());
        Set<String> done=new HashSet<>();
        var initial=new ResearchStages(graph,done::contains);
        Map<String,Map<String,List<String>>> branches=new LinkedHashMap<>();
        var groups=Pattern.compile("n\\(\"(\\w+)\",\\s*\"[^\"]+\",\\s*\"(\\w+)\"").matcher(seed);
        while(groups.find()) branches.computeIfAbsent(groups.group(2),k->new LinkedHashMap<>())
                .put(groups.group(1),graph.get(groups.group(1)));
        check(branches.size()==7,"branches");
        int visible=0;
        for(var branch:branches.values()) {
            var map=new com.yourname.radaraddon.company.tech.ResearchLayout(branch,initial);
            for(String a:branch.keySet()) {
                visible++;
                for(String b:branch.keySet()) if(!a.equals(b) && map.columns.get(a).equals(map.columns.get(b)))
                    check(Math.abs(map.halfRows.get(a)-map.halfRows.get(b))>=2,"overlap "+a+" "+b);
                for(String pre:branch.get(a)) {
                    check(graph.containsKey(pre),"unknown dependency "+pre);
                    if(branch.containsKey(pre)) check(map.columns.get(pre)<map.columns.get(a),"back edge "+a);
                }
            }
        }
        check(visible==graph.size(),"missing cards");
        check(graph.size()+32<=128 && ids.size()+32<=384,"snapshot budget");
        var products=Pattern.compile("r\\(\"dev_\\w+\",\"([^\"]+)\",\"(dev_\\w+)\",.*?\"radaraddon:([^\"]+)\"").matcher(seed);
        var outputs=new HashSet<String>();
        while(products.find()) {
            check(products.group(1).length()<=24 && products.group(3).length()+11<=64,"wire limit");
            check(outputs.add(products.group(3)),"duplicate new product");
        }
        check(outputs.size()==184,"new products");
        System.out.println("PASS seven branches, "+visible+" cards, "+outputs.size()+" new products");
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
        check(done.size()==91,"inaccessible node");
        graph.put("custom",List.of());
        check(new ResearchStages(graph,k->k.equals("custom")).choices(0)==0,"custom counted");
        graph.keySet().removeIf(k->initial.isChoice(k)&&initial.stage(k)==0);
        check(new ResearchStages(graph,id->id.equals("ind_build")).current==1,"removed electives");
        graph.keySet().removeIf(initial::isCore);
        check(!new ResearchStages(graph,done::contains).enabled,"pack fallback");
        System.out.println("PASS 91 nodes / 344 recipes / 3 gates / completed graph / custom packs");
    }
}
