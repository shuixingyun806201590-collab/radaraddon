package com.yourname.radaraddon.weaponecho;

import java.util.*;

final class WeaponEchoWorld {
    final ArrayList<WeaponEchoCandidate> active = new ArrayList<>();
    final ArrayList<WeaponEchoCandidate> nativeMoved = new ArrayList<>();
    final Map<UUID, WeaponEchoCandidate> byId = new HashMap<>();
    final Map<UUID, WeaponEchoAudience> audience = new HashMap<>();
    long overflow, limited;

    void remove(int index) {
        var entry = active.remove(index);
        byId.remove(entry.id);
        for (var a : audience.values()) a.nativeTracking.remove(entry.id);
    }
}
