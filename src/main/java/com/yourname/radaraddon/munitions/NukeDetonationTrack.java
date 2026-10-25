package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BombDropSafe;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 核弹飞行票。独立顶层类，禁止挂在 EventBus 的 {@code NukeDetonationGuard} 上。 */
public final class NukeDetonationTrack {
    public final java.util.UUID id;
	public final ResourceKey<Level> dim;
	public final boolean airbomb;
	/** The ground-attack AI's nuke, and one aimed at a campaign node (AiNukeTag): kept here for a detonation after the entity is gone. */
	public final boolean ai, aiNode;
	public Vec3 pos;
	public Vec3 vel;
	public ChunkPos ticket;
	public int missingTicks;
	public boolean detonated;
	public boolean dropTagged;
	public long fuseUntil;

	public NukeDetonationTrack(ServerLevel level, Entity e) {
        this.id=e.getUUID();
		this.dim = level.dimension();
		this.airbomb = TaovNukeStrike.isNuclearAirbomb(e);
		this.ai = AiNukeTag.ai(e);
		this.aiNode = AiNukeTag.node(e);
		this.pos = e.position();
		this.vel = e.getDeltaMovement();
		refreshFuse(level, e);
	}

	public void refreshFuse(ServerLevel level, Entity e) {
		this.dropTagged = BombDropSafe.isDropTagged(e);
		int remaining = 0;
		if (this.dropTagged) {
			remaining = Math.max(0, BombDropSafe.fuseTicks(e) - e.tickCount);
		}
		this.fuseUntil = level.getGameTime() + remaining;
	}
}
