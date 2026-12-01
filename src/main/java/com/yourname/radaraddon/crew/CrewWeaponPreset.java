package com.yourname.radaraddon.crew;

import java.util.*;

/** Saved user group. Membership survives temporarily missing blocks; only an explicit edit removes a reference. */
public final class CrewWeaponPreset {
    public final String id;
    public String name;
    public boolean sequential;
    public final LinkedHashSet<CrewWeaponRef> members=new LinkedHashSet<>();
    public CrewWeaponPreset(String id,String name) { this.id=id;this.name=cleanName(name); }
    public static String cleanName(String name) {
        if(name==null) return "";
        var clean=new StringBuilder();
        name.codePoints().filter(c->!Character.isISOControl(c) && c!=0xA7).limit(32).forEach(clean::appendCodePoint);
        return clean.toString().strip();
    }
}
