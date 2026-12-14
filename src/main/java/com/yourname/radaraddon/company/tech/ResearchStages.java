package com.yourname.radaraddon.company.tech;

import java.util.*;
import java.util.function.Predicate;

/** Rebuilt from the visible catalogue and the world's completed IDs. No new save or wire format. */
public final class ResearchStages {
    private static final String[] TITLES = {"基础工程", "精密制造", "系统集成", "先进技术"};
    private static final int[] TARGETS = {2,4,5,0};
    private static final List<String> CORES = List.of("ind_build","ind_tools","ind_freight","ind_control");
    private static final List<Set<String>> CHOICES = List.of(
        Set.of("dev_radio","dev_rescue","dev_wheel",
                "eng_storage","eng_survey",
                "radar_search","radar_ant","radar_sonar","radar_disp","msl_ir","msl_rkt","bmb_small","bmb_he"),
        Set.of("dev_cargo","dev_rig","dev_track","dev_landing","dev_ship","dev_rack",
                "eng_casting","eng_cutting","eng_cart","eng_mapping",
                "radar_track","radar_feed","radar_gps","radar_fuel","radar_nfc","msl_sarh","msl_agm",
                "msl_pads","msl_torp","bmb_med","bmb_fire","bmb_mine","ecm_esm","ecm_smoke"),
        Set.of("dev_yard","dev_limb","dev_heavy","dev_recovery","dev_heli","dev_deck","dev_quad","dev_scan","dev_counter","dev_naval","dev_tactical","dev_payload","dev_marine",
                "eng_signal","eng_transfer","eng_switch","eng_sort","eng_relay",
                "radar_airborne","radar_scope","radar_cbr","msl_arh","msl_laser","msl_tv","msl_vls",
                "bmb_cluster","bmb_gas","bmb_jdam","bmb_pen","ecm_rwr","ecm_cm","ecm_gun"),
        Set.of("dev_array","dev_defence","dev_ocean","dev_air","dev_strike","dev_special","dev_sam","dev_large",
                "radar_aesa","radar_fcr","radar_eopt","msl_arm","msl_cruise","msl_ncruise",
                "bmb_glide","bmb_nuke","ecm_ciws","ecm_spec")
    );
    public static final int COUNT=4;
    private final int[] core=new int[COUNT], done=new int[COUNT], total=new int[COUNT];
    private final Map<String,Integer> tiers=new HashMap<>();
    public final int current;
    public final boolean enabled;

    public ResearchStages(Map<String,List<String>> graph, Predicate<String> complete) {
        enabled=CORES.stream().anyMatch(graph::containsKey);
        for (String id:graph.keySet()) tiers.put(id,enabled ? tier(id) : 0);
        // An edited prerequisite may point forward. Bring it into the earlier
        // stage rather than make advancement depend on an inaccessible node.
        boolean changed;
        do {
            changed=false;
            for (var e:graph.entrySet()) {
                int t=stage(e.getKey());
                for(String pre:e.getValue()) if (stage(pre)>t) {
                    tiers.put(pre,t);
                    changed=true;
                }
            }
        } while(changed);
        for(String id:graph.keySet()) {
            int t=stage(id);
            if(isCore(id)) {
                if(!complete.test(id)) core[t]++;
            } else if(isChoice(id)) {
                total[t]++;
                if(complete.test(id)) done[t]++;
            }
        }
        int s=0;
        while(enabled && s<COUNT-1 && core[s]==0 && done[s]>=target(s)) s++;
        current=s;
    }

    private static int tier(String id) {
        for(int i=0;i<COUNT;i++) if(CORES.get(i).equals(id)||CHOICES.get(i).contains(id)) return i;
        return 0;
    }
    public boolean isCore(String id) { return CORES.contains(id); }
    public boolean isChoice(String id) { return CHOICES.get(tier(id)).contains(id); }
    public int stage(String id) { return tiers.getOrDefault(id,0); }
    public int target(int s) { return Math.min(total[s],TARGETS[s]); }
    public int choices(int s) { return done[s]; }
    public String title(int s) { return enabled ? (s+1)+" "+TITLES[s] : "自定义科技"; }
    public String summary(int s) {
        if(!enabled) return "按前置研究";
        return (core[s]==0 ? "核心已完成" : "核心待研 "+core[s])+"   自选 "+done[s]+"/"+
                (s==COUNT-1 ? total[s] : target(s));
    }
    public boolean allows(String id,boolean invested) {
        return invested || stage(id)<=current;
    }
}

