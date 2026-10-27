package com.yourname.radaraddon.observer.net;

import java.util.function.Consumer;

/** Dedicated-server safe bridge: this class never refers to net.minecraft.client. */
public final class ObserverClientBridge {
    private static Consumer<ObserverStatePacket> receiver = p -> {};
    private static Consumer<ObserverFeedPacket> feed = p -> {};
    private ObserverClientBridge() {}
    public static void install(Consumer<ObserverStatePacket> handler) { receiver = handler == null ? p -> {} : handler; }
    public static void accept(ObserverStatePacket packet) { receiver.accept(packet); }
    /** OBS-05: the recorder's receiver of the server's replay feed. */
    public static void installFeed(Consumer<ObserverFeedPacket> handler) { feed = handler == null ? p -> {} : handler; }
    public static void acceptFeed(ObserverFeedPacket packet) { feed.accept(packet); }
}
