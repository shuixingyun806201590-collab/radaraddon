package net.minecraftforge.common.util;

/** Forge API marker for the mapped vanilla sandbox. Never part of the game jar. */
public abstract class FakePlayer extends net.minecraft.server.level.ServerPlayer {
    protected FakePlayer() { super(null,null,null); }
}
