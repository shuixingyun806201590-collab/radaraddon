package com.yourname.radaraddon.crew;

import java.util.*;

/** Pure selection policy. Unlimited entries; wire paging is separate from the size of the vehicle's armament. */
public final class CrewWeaponSelection {
    private final LinkedHashSet<String> group=new LinkedHashSet<>();
    private String selected="";
    private boolean grouped;
    public String selected() { return selected; }
    public boolean grouped() { return grouped; }
    public Set<String> group() { return Collections.unmodifiableSet(group); }
    /** Restores runtime ids from the saved profile; an unavailable selected weapon deliberately remains unavailable. */
    public void restore(String selected,List<String> members,boolean grouped) {
        this.selected=selected;group.clear();group.addAll(members);this.grouped=grouped;
    }
    public void reconcile(List<String> available) {
        var valid=new HashSet<>(available);
        group.retainAll(valid);
        if(!valid.contains(selected)) selected=available.isEmpty()?"":available.get(0);
        if(group.isEmpty()) grouped=false;
    }
    public boolean select(String id,List<String> available) {
        if(!available.contains(id)) return false;
        selected=id;grouped=false;return true;
    }
    public void cycle(List<String> available) {
        if(available.isEmpty()) return;
        selected=available.get(Math.floorMod(available.indexOf(selected)+1,available.size()));grouped=false;
    }
    public boolean toggleMember(String id,List<String> available) {
        if(!available.contains(id)) return false;
        if(!group.remove(id)) group.add(id);
        if(group.isEmpty()) grouped=false;
        return true;
    }
    public boolean useGroup() { if(group.isEmpty()) return false; grouped=true;return true; }
    public List<String> active() { return grouped?List.copyOf(group):selected.isEmpty()?List.of():List.of(selected); }
}
