package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.GpsMapNetwork;
import com.yourname.radaraddon.gps.GpsWorldDelivery;
import com.yourname.radaraddon.gps.ReplayMapWorldKey;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Main-thread binding for one remote connection. A new login must receive its own hello. */
public final class GpsClientWorldKey {
    private static Connection owner;
    private static String key = "";
    private static final Set<Connection> retired = Collections.newSetFromMap(new WeakHashMap<>());

    private GpsClientWorldKey() {}

    private static Connection current(Minecraft mc) {
        var listener = mc.getConnection();
        if (mc.getSingleplayerServer() != null || listener == null) return null;
        var connection = listener.getConnection();
        return connection.isConnected() && !retired.contains(connection) ? connection : null;
    }

    public static void accept(GpsWorldDelivery delivery) {
        Connection connection = current(Minecraft.getInstance());
        if (connection == null || connection != delivery.source() || connection == owner) return;
        owner = connection;
        key = ReplayMapWorldKey.remote(delivery.worldId());
    }

    public static String get(Minecraft mc) {
        return owner != null && owner == current(mc) ? key : "";
    }

    public static boolean waiting(Minecraft mc) {
        Connection connection = current(mc);
        return connection != null && connection != owner && GpsMapNetwork.present(connection);
    }

    static void logout(Connection leaving) {
        Connection disconnected = leaving != null ? leaving : current(Minecraft.getInstance());
        if (disconnected != null) retired.add(disconnected);
        if (leaving == null || leaving == owner) {
            owner = null;
            key = "";
        }
    }
}
