package com.yourname.radaraddon.company.tech;

import java.util.*;

/** Compact left-to-right layout for one visible branch. Slot Y uses half rows. */
public final class ResearchLayout {
    public final Map<String,Integer> columns=new LinkedHashMap<>(), halfRows=new HashMap<>();
    public int width, height;

    public ResearchLayout(Map<String,List<String>> graph, ResearchStages stages) {
        Map<String,Integer> depth=new HashMap<>();
        for(String id:graph.keySet()) visit(id,graph,depth,new HashSet<>());
        TreeMap<Integer,List<String>> groups=new TreeMap<>();
        for(String id:graph.keySet()) {
            int rank=stages.stage(id)*(graph.size()+1)+depth.get(id);
            groups.computeIfAbsent(rank,k->new ArrayList<>()).add(id);
        }
        for(var ids:groups.values()) height=Math.max(height,ids.size());
        for(var ids:groups.values()) {
            for(int i=0;i<ids.size();i++) {
                columns.put(ids.get(i),width);
                halfRows.put(ids.get(i),height-ids.size()+2*i);
            }
            width++;
        }
    }

    private static int visit(String id,Map<String,List<String>> graph,Map<String,Integer> depth,Set<String> visiting) {
        if(depth.containsKey(id)) return depth.get(id);
        if(!visiting.add(id)) return 0;
        int d=0;
        for(String parent:graph.get(id)) if(graph.containsKey(parent))
            d=Math.max(d,1+visit(parent,graph,depth,visiting));
        visiting.remove(id);
        depth.put(id,d);
        return d;
    }
}

