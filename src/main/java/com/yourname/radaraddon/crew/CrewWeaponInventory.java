package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Session-local discovery and bound backend cache; no live state is shared by different weapon instances. */
public final class CrewWeaponInventory {
    public final CrewWeaponSelection selection=new CrewWeaponSelection();
    private LinkedHashMap<String,CrewWeaponMount> mounts=new LinkedHashMap<>();
    private List<String> activeIds=List.of();
    private CrewGunBackend active=CrewGunBackend.NONE;
    private List<CrewGunBackend> activeBindings=List.of();
    private boolean sequential,activeSequential;
    private long scanAt=Long.MIN_VALUE/2;
    public List<CrewWeaponMount> mounts() { return List.copyOf(mounts.values()); }
    public List<String> ids() { return List.copyOf(mounts.keySet()); }
    public CrewWeaponMount mount(String id) { return mounts.get(id); }
    public void sequential(boolean value) { sequential=value; }
    public void refresh(List<CrewGunBackend> providers,ServerLevel level,Object ship,long tick) {
        if(tick-scanAt<20) return;
        scanAt=tick;
        var next=new LinkedHashMap<String,CrewWeaponMount>();
        for(var provider:providers) for(var found:provider.weapons(level,ship)) {
            var old=mounts.get(found.id());
            next.putIfAbsent(found.id(),old!=null?new CrewWeaponMount(found.id(),found.name(),found.position(),old.backend()):found);
        }
        mounts=next;
        selection.reconcile(ids());
    }
    public CrewGunBackend selected(ServerLevel level,Object ship) {
        var ids=selection.active();
        var children=ids.stream().map(mounts::get).filter(Objects::nonNull).map(CrewWeaponMount::backend).toList();
        if(!ids.equals(activeIds) || !children.equals(activeBindings) || sequential!=activeSequential) {
            activeIds=ids;
            activeBindings=children;activeSequential=sequential;
            active=children.isEmpty()?CrewGunBackend.NONE:children.size()==1?children.get(0):new CrewWeaponGroup(children,sequential);
        }
        return active.present(level,ship)?active:CrewGunBackend.NONE;
    }
    public void invalidate() { scanAt=Long.MIN_VALUE/2; }
    public void forget(long ship) {
        for(var mount:mounts.values()) mount.backend().forget(ship);
        active.forget(ship); mounts.clear();active=CrewGunBackend.NONE;activeIds=List.of();activeBindings=List.of();
    }
}
