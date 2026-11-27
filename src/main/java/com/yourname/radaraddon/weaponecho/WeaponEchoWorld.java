package com.yourname.radaraddon.weaponecho;
import net.minecraft.world.entity.Entity;
import java.lang.ref.WeakReference;
import java.util.*;
final class WeaponEchoWorld {
    final LinkedHashMap<UUID,WeakReference<Entity>> active=new LinkedHashMap<>();
    final Map<UUID,WeaponEchoAudience> audience=new HashMap<>();
    final Map<UUID,WeaponEchoRow> samples=new HashMap<>();
    final Set<UUID> players=new HashSet<>();
    long overflow, limited;
}
