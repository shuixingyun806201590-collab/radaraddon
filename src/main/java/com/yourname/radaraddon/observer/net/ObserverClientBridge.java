package com.yourname.radaraddon.observer.net;

import java.util.function.Consumer;

/** Dedicated-server safe bridge: this class never refers to net.minecraft.client. */
public final class ObserverClientBridge {
    private static Consumer<ObserverStatePacket> receiver = p -> {};
    private static Consumer<ObserverFeedPacket> feed = p -> {};
    private static java.util.function.BiConsumer<net.minecraft.network.Connection,ObserverCombatPacket> combat=(c,p)->{};
    public static void installCombat(java.util.function.BiConsumer<net.minecraft.network.Connection,ObserverCombatPacket> handler){combat=handler;}
    public static void acceptCombat(net.minecraft.network.Connection source,ObserverCombatPacket p){combat.accept(source,p);}
    private static java.util.function.BiConsumer<net.minecraft.network.Connection,ObserverAnchorPacket> anchor=(c,p)->{};
    public static void installAnchor(java.util.function.BiConsumer<net.minecraft.network.Connection,ObserverAnchorPacket> handler){anchor=handler;}
    public static void acceptAnchor(net.minecraft.network.Connection source,ObserverAnchorPacket p){anchor.accept(source,p);}
    private ObserverClientBridge() {}
    public static void install(Consumer<ObserverStatePacket> handler) { receiver = handler == null ? p -> {} : handler; }
    public static void accept(ObserverStatePacket packet) { receiver.accept(packet); }
    /** OBS-05: the recorder's receiver of the server's replay feed. */
    public static void installFeed(Consumer<ObserverFeedPacket> handler) { feed = handler == null ? p -> {} : handler; }
    public static void acceptFeed(ObserverFeedPacket packet) { feed.accept(packet); }
    private static Consumer<ObserverArchiveListPacket> archive = p -> {};
    private static Consumer<ObserverArchiveChunkPacket> chunk = p -> {};
    /** OBS-07: the library screen's receivers of server recording listings and download pieces. */
    public static void installArchive(Consumer<ObserverArchiveListPacket> list, Consumer<ObserverArchiveChunkPacket> piece) {
        archive = list == null ? p -> {} : list;
        chunk = piece == null ? p -> {} : piece;
    }
    public static void acceptArchive(ObserverArchiveListPacket packet) { archive.accept(packet); }
    public static void acceptChunk(ObserverArchiveChunkPacket packet) { chunk.accept(packet); }
}
