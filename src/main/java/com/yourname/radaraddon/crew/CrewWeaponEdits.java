package com.yourname.radaraddon.crew;

/** Validated, deterministic edits shared by the server request handler and production-data tests. */
public final class CrewWeaponEdits {
    private CrewWeaponEdits() {}
    public static boolean current(CrewWeaponConfig config,String group,long revision) {
        return revision==config.revision && group.equals(config.group);
    }
    public static boolean apply(CrewWeaponConfig config,CrewWeaponInventory inventory,CrewWeaponFrame frame,int action,String value) {
        config.ensureGroup();var preset=config.current();var mount=inventory.mount(value);
        switch(action) {
            case CrewWeaponPacket.SELECT, CrewWeaponPacket.NEXT -> {
                if(action==CrewWeaponPacket.NEXT) {
                    var ids=inventory.ids();if(ids.isEmpty()) return false;
                    var current=config.selected==null?"":config.selected.resolve(frame);
                    mount=inventory.mount(ids.get(Math.floorMod(ids.indexOf(current)+1,ids.size())));
                }
                if(mount==null) return false;
                var ref=CrewWeaponRef.of(mount,frame);
                if(ref.equals(config.selected) && !config.grouped) return false;
                config.selected=ref;config.grouped=false;return true;
            }
            case CrewWeaponPacket.TOGGLE_GROUP -> {
                if(mount==null) return false;var ref=CrewWeaponRef.of(mount,frame);
                if(!preset.members.remove(ref)) preset.members.add(ref);return true;
            }
            case CrewWeaponPacket.USE_GROUP -> {
                if(config.grouped || preset.members.isEmpty()) return false;config.grouped=true;return true;
            }
            case CrewWeaponPacket.CREATE_GROUP -> { config.create(value);return true; }
            case CrewWeaponPacket.DELETE_GROUP -> { config.deleteGroup();return true; }
            case CrewWeaponPacket.RENAME_GROUP -> {
                var name=CrewWeaponPreset.cleanName(value);if(name.equals(preset.name)) return false;preset.name=name;return true;
            }
            case CrewWeaponPacket.PREV_GROUP, CrewWeaponPacket.NEXT_GROUP -> {
                if(config.groups.size()<2) return false;config.cycleGroup(action==CrewWeaponPacket.PREV_GROUP?-1:1);return true;
            }
            case CrewWeaponPacket.TOGGLE_MODE -> { preset.sequential=!preset.sequential;return true; }
            case CrewWeaponPacket.CLEAR_GROUP -> { if(preset.members.isEmpty()) return false;preset.members.clear();return true; }
            default -> { return false; }
        }
    }
}
