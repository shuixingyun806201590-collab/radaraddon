package com.yourname.radaraddon.crew;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.*;
import java.util.function.UnaryOperator;

/** Vehicle armament choices only: no occupants, targets, trigger queue, ammunition, or runtime ship identifiers. */
public final class CrewWeaponConfig {
    public static final int VERSION=1;
    public final LinkedHashMap<String,CrewWeaponPreset> groups=new LinkedHashMap<>();
    public CrewWeaponRef selected;
    public String group="";
    public boolean grouped;
    public long revision;
    public CrewWeaponPreset current() { return groups.get(group); }
    public CrewWeaponPreset create(String name) {
        var preset=new CrewWeaponPreset(UUID.randomUUID().toString(),name);
        groups.put(preset.id,preset);group=preset.id;grouped=false;return preset;
    }
    public void ensureGroup() { if(groups.isEmpty()) create("");if(!groups.containsKey(group)) group=groups.keySet().iterator().next(); }
    public boolean chooseGroup(String id) {
        if(!groups.containsKey(id)) return false;group=id;grouped=true;return true;
    }
    public void cycleGroup(int step) {
        ensureGroup();var ids=new ArrayList<>(groups.keySet());group=ids.get(Math.floorMod(ids.indexOf(group)+step,ids.size()));grouped=true;
    }
    public void deleteGroup() {
        groups.remove(group);ensureGroup();grouped=false;
    }
    public void apply(CrewWeaponInventory inventory,CrewWeaponFrame frame) {
        ensureGroup();
        if(selected==null && !inventory.mounts().isEmpty()) selected=CrewWeaponRef.of(inventory.mounts().get(0),frame);
        var available=new HashSet<>(inventory.ids());
        var members=current().members.stream().map(r->r.resolve(frame)).filter(available::contains).toList();
        inventory.selection.restore(selected==null?"":selected.resolve(frame),members,grouped);
        inventory.sequential(current().sequential);
    }
    public CompoundTag save() {
        var tag=new CompoundTag();tag.putInt("Version",VERSION);tag.putLong("Revision",revision);
        if(selected!=null) tag.put("Selected",selected.save());
        tag.putString("Group",group);tag.putBoolean("Grouped",grouped);var list=new ListTag();
        for(var preset:groups.values()) {
            var row=new CompoundTag();row.putString("Id",preset.id);row.putString("Name",preset.name);row.putBoolean("Sequential",preset.sequential);
            var members=new ListTag();for(var ref:preset.members) members.add(ref.save());row.put("Members",members);list.add(row);
        }
        tag.put("Groups",list);return tag;
    }
    public static CrewWeaponConfig read(CompoundTag tag) {
        var config=new CrewWeaponConfig();
        if(tag.getInt("Version")!=VERSION) return config;
        config.revision=Math.max(0,tag.getLong("Revision"));
        config.selected=CrewWeaponRef.read(tag.getCompound("Selected"));
        var list=tag.getList("Groups",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++) {
            var row=list.getCompound(i);String id=row.getString("Id");
            if(!id.matches("[A-Za-z0-9_-]{1,64}") || config.groups.containsKey(id)) continue;
            var preset=new CrewWeaponPreset(id,row.getString("Name"));preset.sequential=row.getBoolean("Sequential");
            var members=row.getList("Members",Tag.TAG_COMPOUND);
            for(int n=0;n<members.size();n++) { var ref=CrewWeaponRef.read(members.getCompound(n));if(ref!=null) preset.members.add(ref); }
            config.groups.put(id,preset);
        }
        config.group=tag.getString("Group");config.grouped=tag.getBoolean("Grouped");config.ensureGroup();return config;
    }
    public CrewWeaponConfig mapRefs(UnaryOperator<CrewWeaponRef> transform) {
        var copy=read(save());copy.selected=selected==null?null:transform.apply(selected);
        for(var preset:copy.groups.values()) {
            var refs=preset.members.stream().map(transform).toList();preset.members.clear();preset.members.addAll(refs);
        }
        return copy;
    }
    public CrewWeaponConfig rebase(CrewWeaponFrame from,CrewWeaponFrame to) { return mapRefs(r->r.rebase(from,to)); }
}
