package com.yourname.radaraddon.weaponecho;
import java.util.*;
final class WeaponEchoAudience {
    final Set<UUID> nativeTracking=new HashSet<>();
    final Map<UUID,Long> stopped=new HashMap<>();
    final Map<UUID,Long> lastSent=new HashMap<>();
    final ArrayList<WeaponEchoCandidate> candidates=new ArrayList<>();
    final ArrayList<WeaponEchoRow> updates=new ArrayList<>();
    final ArrayList<UUID> removals=new ArrayList<>();
    final Set<UUID> wanted=new HashSet<>();
}
