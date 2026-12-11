package net.minecraft.server.level;
public final class ServerLevel {
    private final net.minecraft.server.MinecraftServer server;
    public ServerLevel(net.minecraft.server.MinecraftServer server){this.server=server;}
    public net.minecraft.server.MinecraftServer getServer(){return server;}
}
