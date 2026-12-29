package com.yourname.radaraddon.company.tech;

import java.util.*;
import java.util.function.Predicate;

/** Rebuilt from the visible catalogue and the world's completed IDs. No new save or wire format. */
public final class ResearchStages {
    private static final String[] TITLES = {"起步即战", "专精成型", "体系换代", "终局威慑"};
    private static final int[] TARGETS = {2,4,5,0};
    private static final List<String> CORES = List.of("ind_build","ind_tools","ind_freight","ind_control");
    private static final List<Set<String>> CHOICES = List.of(
        Set.of("radar_search", "msl_pads", "radar_airborne", "msl_ir", "n001",
                "radar_sonar", "dev_naval_1", "dev_wheel", "dev_ground_1", "army_fob_base"),
        Set.of("ecm_esm", "radar_track", "dev_landing", "bmb_med", "msl_sarh",
                "radar_nfc", "ecm_gun", "msl_vls", "dev_rig", "dev_atgm_2",
                "msl_rkt_mlrs", "army_armor_heli"),
        Set.of("radar_cbr", "ecm_ciws", "dev_recovery", "dev_payload", "bmb_jdam", "msl_arh_med",
                "ecm_spec", "dev_deck", "dev_naval_mk41", "dev_heavy", "dev_limb",
                "dev_heli", "army_adv_air"),
        Set.of("radar_aesa", "dev_sam", "dev_air", "dev_special", "dev_large",
                "bmb_nuke", "dev_ocean", "dev_strike", "msl_ncruise")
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

