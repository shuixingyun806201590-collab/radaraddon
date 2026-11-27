package com.yourname.radaraddon.munition.runtime.net;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
final class MunitionAudience {
    final UUID session = UUID.randomUUID();
    final Map<UUID, Map<UUID, MunitionInterest>> players = new HashMap<>();
    long lastTick = Long.MIN_VALUE;
    boolean hasKnown;
}
