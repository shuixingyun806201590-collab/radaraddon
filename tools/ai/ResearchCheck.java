import com.yourname.radaraddon.company.tech.ResearchStages;
import com.yourname.radaraddon.company.tech.ResearchLayout;
import java.util.*;
import java.util.regex.Pattern;
import java.nio.file.*;

/** Pure JDK smoke test. Compile with ResearchStages.java and ResearchLayout.java. */
public class ResearchCheck {
    static void check(boolean ok,String why) { if(!ok) throw new AssertionError(why); }

    public static void main(String[] args) throws Exception {
        var dir = Path.of("src/main/java/com/yourname/radaraddon/company/tech");
        String seed = Files.readString(dir.resolve("TechCatalogSeed.java"));
        String catalog = Files.readString(dir.resolve("TechCatalog.java"));
        Map<String,List<String>> graph = new LinkedHashMap<>();
        Map<String,Map<String,List<String>>> branches = new LinkedHashMap<>();
        Map<String,int[]> costs = new LinkedHashMap<>();
        var nodes = Pattern.compile("n\\(\"(\\w+)\", \"([^\"]+)\", \"(\\w+)\", List\\.of\\(([^)]*)\\), (\\d+), (\\d+), (\\d+),").matcher(seed);
        while (nodes.find()) {
            String id=nodes.group(1), deps=nodes.group(4).replace("\"","").replace(" ","");
            check(graph.put(id, deps.isEmpty() ? List.of() : List.of(deps.split(",")))==null, "duplicate node "+id);
            check(nodes.group(2).length()<=24 && id.length()<=24 && nodes.group(3).length()<=16, "node wire limit "+id);
            branches.computeIfAbsent(nodes.group(3), k->new LinkedHashMap<>()).put(id, graph.get(id));
            costs.put(id,new int[]{1,Integer.parseInt(nodes.group(5)),Integer.parseInt(nodes.group(6)),Integer.parseInt(nodes.group(7))});
        }
        check(graph.size()==48,"node count "+graph.size());
        check(branches.keySet().equals(Set.of("industry","radar","aviation","naval","ground","army_logistics")),"branches");
        check(graph.get("army_fob_base").equals(List.of("dev_wheel")) &&
                graph.get("army_armor_heli").equals(List.of("army_fob_base")) &&
                graph.get("army_adv_air").equals(List.of("army_armor_heli","bmb_jdam")) &&
                graph.get("bmb_jdam").contains("msl_sarh") && graph.get("msl_sarh").contains("msl_ir"), "army prerequisites");
        Set<String> done=new HashSet<>();
        var initial=new ResearchStages(graph,done::contains);
        check(graph.get("msl_arh_med").equals(List.of("msl_sarh")) && initial.isChoice("msl_arh_med")
                && initial.stage("msl_arh_med")==2, "medium radar stage");
        Map<String,List<String>> bare=new LinkedHashMap<>();
        graph.keySet().forEach(id->bare.put(id,List.of()));
        var declared=new ResearchStages(bare,done::contains);
        for(String id:graph.keySet()) check(initial.stage(id)==declared.stage(id),"forward dependency "+id);
        int[][] sums=new int[4][4];
        for (var branch:branches.values()) {
            var layout=new ResearchLayout(branch,initial);
            for(String a:branch.keySet()) {
                check(initial.isChoice(a)!=initial.isCore(a),"unassigned "+a);
                for(int i=0;i<4;i++) sums[initial.stage(a)][i]+=costs.get(a)[i];
                for(String b:branch.keySet()) if(!a.equals(b) && layout.columns.get(a).equals(layout.columns.get(b)))
                    check(Math.abs(layout.halfRows.get(a)-layout.halfRows.get(b))>=2,"overlap "+a+" "+b);
                for(String pre:branch.get(a)) {
                    check(graph.containsKey(pre),"unknown dependency "+pre);
                    if(branch.containsKey(pre)) check(layout.columns.get(pre)<layout.columns.get(a),"back edge "+a);
                }
            }
        }
        check(Arrays.deepEquals(sums,new int[][]{{11,4450,100,45},{13,10900,248,188},{14,25600,588,410},{10,44000,995,670}}),Arrays.deepToString(sums));
        for (String id:List.of("bmb_nuke","msl_ncruise")) check(costs.get(id)[3]==120,"nuclear cap");
        check(initial.current==0 && !initial.allows("ind_tools",false) && initial.allows("ind_tools",true),"old investment");
        for(int s=0;s<3;s++) {
            int tier=s;
            String core=graph.keySet().stream().filter(id->initial.stage(id)==tier&&initial.isCore(id)).findFirst().orElseThrow();
            done.add(core);
            check(new ResearchStages(graph,done::contains).choices(s)==0,"double counted");
            for(int i=0;i<new int[]{2,4,5}[s];i++) {
                check(new ResearchStages(graph,done::contains).current==s,"early advance");
                String id=graph.keySet().stream().filter(k->!done.contains(k)&&initial.isChoice(k)&&initial.stage(k)==tier&&done.containsAll(graph.get(k))).findFirst().orElseThrow();
                done.add(id);
            }
            done.remove(core);
            check(new ResearchStages(graph,done::contains).current==s,"no core");
            done.add(core);
            var next=new ResearchStages(graph,done::contains);
            check(next.current==s+1,"stuck");
            for(String id:graph.keySet()) if(initial.stage(id)<=s && !done.contains(id)) check(next.allows(id,false),"late funding "+id);
            // Make all earlier choices available as prerequisites for the next boundary test.
            for(String id:graph.keySet()) if(initial.stage(id)==s && done.containsAll(graph.get(id))) done.add(id);
        }
        for(int i=0;i<graph.size();i++) for(var id:graph.keySet())
            if(done.containsAll(graph.get(id)) && new ResearchStages(graph,done::contains).allows(id,false)) done.add(id);
        check(done.size()==graph.size(),"inaccessible node");
        var recipes=Pattern.compile("r\\(\"(\\w+)\", \"([^\"]+)\", \"(\\w+)\", .*?\"((?:minecraft|radaraddon):\\w+)\", \\d+, \\d+").matcher(seed);
        Set<String> ids=new HashSet<>();
        Map<String,String> outputs=new HashMap<>();
        while(recipes.find()) {
            String id=recipes.group(1), tech=recipes.group(3), out=recipes.group(4);
            check(ids.add(id),"duplicate recipe "+id);
            check(graph.containsKey(tech),"unknown tech "+tech);
            check(id.length()<=24 && recipes.group(2).length()<=24 && out.length()<=64,"recipe wire limit "+id);
            check(outputs.put(out,tech)==null,"duplicate product "+out);
            check(!out.matches(".*:(steering_gear|engine_telegraph|.*torpedo(item|block)|fightercockpit.*|tank_gun_.*|tank_apfsds_round|naval_(core|panel|edge|corner)|carrier_deck|portable_aps|rotary_giant_.*|.*armor_steel.*|era_.*)"),"excluded "+out);
        }
        // Four industrial nodes retain research effects. Their vanilla recipes were retired.
        var separate=new HashSet<>(graph.keySet());
        separate.removeAll(outputs.values());
        check(ids.size()==372 && separate.equals(Set.of("ind_build","ind_tools","ind_control","ind_freight",
                "army_fob_base","army_armor_heli","army_adv_air")),"factory count "+ids.size()+" "+separate);
        for (String path : List.of("lmur_305","lmur_305_rack","lmur_305_quad_rack"))
            check("bmb_jdam".equals(outputs.get("radaraddon:"+path)), "optical unlock "+path);
        for (String path : List.of("closemissile_3","close_missile_3rack","medium_radar_d","medium_radar_d_rack","far_missile_2","far_missile_2rack"))
            check("dev_air".equals(outputs.get("radaraddon:"+path)), "air unlock "+path);
        var heavy=Files.readString(dir.resolve("HeavyRecipes.java"));
        check(seed.contains("HeavyRecipes.install();"),"heavy production missing");
        var lines=Pattern.compile("^\\s+(unit|recipe)\\(\"([\\w-]+)\",",Pattern.MULTILINE).matcher(heavy);
        int units=0;
        while(lines.find()){
            boolean unit=lines.group(1).equals("unit");
            String key=lines.group(2);
            if(unit){units++;key="unit_"+key.toLowerCase(Locale.ROOT).replace('-','_');}
            check(ids.add(key),"duplicate industrial recipe "+key);
        }
        check(units==17 && ids.size()==396 && ids.containsAll(Set.of("industrial_materials","fuel_supply",
                "dispatch_terminal","barracks_core","airport_control","fob_core")),"industrial outputs "+ids.size());
        check("dev_sam".equals(outputs.get("radaraddon:patriot_radar")) && "msl_ncruise".equals(outputs.get("radaraddon:naval_nuke_shell")),"endgame");
        check("radar_airborne".equals(outputs.get("radaraddon:seatblock")) && "radar_sonar".equals(outputs.get("radaraddon:torpedo_net")),"entry kit");
        check(graph.get("radar_track").equals(List.of("radar_search")) &&
                "radar_search".equals(outputs.get("radaraddon:tracking_radar")) &&
                "radar_track".equals(outputs.get("radaraddon:missile_fueler")) &&
                "radar_track".equals(outputs.get("radaraddon:antiairmissilelauncherblock")), "radar split");
        check("msl_ir".equals(outputs.get("radaraddon:norden_bombsight")) &&
                "msl_ir".equals(outputs.get("radaraddon:bombitem")), "starter bombing");
        for (String gear : List.of("main","nose","flat","main_big","nose_big","pod","tail","tail_big","tandem")) {
            String bundle = gear.equals("main") || gear.equals("nose") ? "dev_wheel" : "dev_landing";
            check(bundle.equals(outputs.get("radaraddon:landing_gear_"+gear)), "gear "+gear);
        }
        var constants=Pattern.compile("public static final int (MAX_CUSTOM|SYNC_MAX_NODES|SYNC_MAX_RECIPES) = (\\d+);").matcher(catalog);
        Map<String,Integer> limits=new HashMap<>();
        while(constants.find()) limits.put(constants.group(1), Integer.parseInt(constants.group(2)));
        check(graph.size()+limits.get("MAX_CUSTOM")<=limits.get("SYNC_MAX_NODES") &&
                ids.size()+limits.get("MAX_CUSTOM")<=limits.get("SYNC_MAX_RECIPES"),"snapshot budget");
        graph.put("custom",List.of());
        check(new ResearchStages(graph,k->k.equals("custom")).choices(0)==0,"custom counted");
        graph.keySet().removeIf(k->initial.isChoice(k)&&initial.stage(k)==0);
        check(new ResearchStages(graph,id->id.equals("ind_build")).current==1,"removed electives");
        graph.keySet().removeIf(initial::isCore);
        check(!new ResearchStages(graph,done::contains).enabled,"pack fallback");
        System.out.println("PASS 48 nodes, 4 eras, "+ids.size()+" products, 3 gates, backfill, DAG, 84950 / 1931 / 1313, custom packs");
    }
}
