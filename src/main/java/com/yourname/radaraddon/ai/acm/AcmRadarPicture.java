package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.radar.AirborneTrackFile;
import com.yourname.radaraddon.radar.RadarObservation;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Receiver-local radar measurements shared with that aircraft's native missile handoff. */
public final class AcmRadarPicture {
    private static final int MAX_RECEIVERS = 256;
    private static final Map<ServerLevel, Map<Long, AcmRadarPicture>> LEVELS = new WeakHashMap<>();
    private final long tick;
    private final long locked;
    private final Map<Long, RadarObservation> observations;

    private AcmRadarPicture(long tick, long locked, List<RadarObservation> observations) {
        this.tick = tick;
        this.locked = locked;
        this.observations = new LinkedHashMap<>();
        if (observations != null) {
            for (RadarObservation observation : observations) {
                if (observation != null && observation.usable() && this.observations.size() < AcmPerception.MAX_TRACKS)
                    this.observations.put(observation.targetId, observation);
            }
        }
    }

    public static void publish(ServerLevel level, long receiver, long locked, List<RadarObservation> observations) {
        if (level == null || receiver == 0L) return;
        long now = level.getGameTime();
        Map<Long, AcmRadarPicture> receivers = LEVELS.computeIfAbsent(level, k -> new LinkedHashMap<>());
        receivers.entrySet().removeIf(e -> expired(e.getValue(), now));
        if (!receivers.containsKey(receiver) && receivers.size() >= MAX_RECEIVERS)
            receivers.remove(receivers.keySet().iterator().next());
        receivers.put(receiver, new AcmRadarPicture(now, locked, observations));
    }

    private static boolean expired(AcmRadarPicture picture, long now) {
        return picture == null || now < picture.tick || now - picture.tick >= AirborneTrackFile.MEMORY_TICKS;
    }

    private static AcmRadarPicture picture(ServerLevel level, long receiver) {
        if (level == null) return null;
        Map<Long, AcmRadarPicture> receivers = LEVELS.get(level);
        AcmRadarPicture picture = receivers == null ? null : receivers.get(receiver);
        if (expired(picture, level.getGameTime())) {
            if (receivers != null) receivers.remove(receiver);
            return null;
        }
        return picture;
    }

    public static boolean hasReceiver(ServerLevel level, long receiver) {
        return picture(level, receiver) != null;
    }

    public static RadarObservation observation(ServerLevel level, long receiver, long target) {
        AcmRadarPicture picture = picture(level, receiver);
        RadarObservation observation = picture == null ? null : picture.observations.get(target);
        if (observation == null) return null;
        long now = level.getGameTime();
        return now - picture.tick > AcmRadar.TRACK_EVERY
                ? observation.memoryAt(now) : observation.at(now);
    }

    public static boolean stableLock(ServerLevel level, long receiver, long target) {
        AcmRadarPicture picture = picture(level, receiver);
        if (picture == null || target == 0L || picture.locked != target) return false;
        RadarObservation observation = observation(level, receiver, target);
        return observation != null && observation.stable();
    }

    public static void remove(ServerLevel level, long receiver) {
        Map<Long, AcmRadarPicture> receivers = LEVELS.get(level);
        if (receivers != null) receivers.remove(receiver);
    }
}
