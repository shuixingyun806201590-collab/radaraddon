package com.yourname.radaraddon.ship;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 简易编队通道：同频道舰共享目标高度 / 可选航向（推力符号）。
 */
public final class AirshipFormationBus {

    private static final ConcurrentHashMap<Long, Integer> SHIP_CHANNEL = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, Double> CHANNEL_ALT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, Float> CHANNEL_THRUST = new ConcurrentHashMap<>();

    private AirshipFormationBus() {}

    public static void join(long shipId, int channel) {
        if (shipId <= 0L) return;
        if (channel <= 0) {
            SHIP_CHANNEL.remove(shipId);
        } else {
            SHIP_CHANNEL.put(shipId, Math.min(15, channel));
        }
    }

    public static int channelOf(long shipId) {
        return SHIP_CHANNEL.getOrDefault(shipId, 0);
    }

    public static void publishAltitude(int channel, double y, @Nullable Object leaderShip) {
        if (channel <= 0) return;
        CHANNEL_ALT.put(channel, y);
        for (Map.Entry<Long, Integer> e : SHIP_CHANNEL.entrySet()) {
            if (e.getValue() == channel) {
                AirshipForceBus.setAltitudeTarget(e.getKey(), null, y);
                AirshipForceBus.setAltitudeAuto(e.getKey(), null, true);
            }
        }
    }

    public static void publishThrust(int channel, float thrust) {
        if (channel <= 0) return;
        CHANNEL_THRUST.put(channel, thrust);
        for (Map.Entry<Long, Integer> e : SHIP_CHANNEL.entrySet()) {
            if (e.getValue() == channel) {
                AirshipForceBus.setThrust(e.getKey(), null, thrust);
            }
        }
    }

    /** 跟随舰每 tick 可调用：若频道有高度则同步 */
    public static void tickFollower(long shipId, @Nullable Object ship) {
        int ch = channelOf(shipId);
        if (ch <= 0) return;
        Double alt = CHANNEL_ALT.get(ch);
        if (alt != null) {
            AirshipForceBus.setAltitudeTarget(shipId, ship, alt);
            AirshipForceBus.setAltitudeAuto(shipId, ship, true);
        }
    }
}
