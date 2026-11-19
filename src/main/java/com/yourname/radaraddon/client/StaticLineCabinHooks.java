package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.StaticLineCableBlockEntity;
import com.yourname.radaraddon.parachute.StaticLineMath;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * User 11-18 (PA-3: "钢索在飞机里面没渲染，但是在伞兵出去后才渲染"): an NPC is hooked onto the cable only as he goes out of the
 * door (NpcParachutes.hookAtDoor), so in the cabin - hooked up and standing in the door - the cable had no line to him. A
 * caller that knows he is hooked up in the cabin (para.client.ParatrooperPoses: HOOK_UP / IN_DOOR on his carrier) says so
 * every frame it draws him, with a point of the cabin near him ({@code near}: his carrier's block, the cable's frame); the
 * nearest cable block within the line's reach (StaticLineMath.LINE + 1, loaded block entities only) is his, and
 * StaticLineCableRenderer draws a line from it to his pack while this is fresh ({@link #FRESH} ticks) - one cable block
 * each, so never twice. The real hook takes over at the door. Client only, render thread; cleared on logout. Top-level.
 */
@OnlyIn(Dist.CLIENT)
public final class StaticLineCabinHooks {
	private StaticLineCabinHooks() {}

	/** Ticks a hook stays drawn after its last show. */
	public static final int FRESH = 2;
	/** Ticks between looks for his cable block (or when his {@code near} block changes). */
	static final int RELOOK = 20;

	private static final Map<UUID, StaticLineCabinHook> HOOKS = new HashMap<>();

	/** {@code jumper} is hooked up in the cabin this frame; {@code near}: a block of the cabin by him (the cable's frame). */
	public static void show(Level level, LivingEntity jumper, BlockPos near) {
		long now = level.getGameTime();
		StaticLineCabinHook h = HOOKS.get(jumper.getUUID());
		if (h == null || !h.near.equals(near) || now - h.lookedAt >= RELOOK) {
			BlockPos cable = nearestCable(level, near);
			if (cable == null) {
				HOOKS.remove(jumper.getUUID());
				return;
			}
			h = new StaticLineCabinHook(jumper.getId(), near.immutable(), cable, now);
			HOOKS.put(jumper.getUUID(), h);
		}
		h.shownAt = now;
	}

	/** Hooked up in the cabin, shown within FRESH ticks. */
	public static boolean shown(UUID id, long now) {
		StaticLineCabinHook h = HOOKS.get(id);
		return h != null && now - h.shownAt <= FRESH;
	}

	/** Entity ids of the fresh cabin hooks on cable block {@code cable}. */
	public static List<Integer> on(BlockPos cable, long now) {
		List<Integer> ids = new ArrayList<>();
		HOOKS.values().removeIf(h -> now - h.shownAt > RELOOK);
		for (StaticLineCabinHook h : HOOKS.values()) {
			if (h.cable.equals(cable) && now - h.shownAt <= FRESH) {
				ids.add(h.entity);
			}
		}
		return ids;
	}

	public static void clear() {
		HOOKS.clear();
	}

	/** The cable block nearest {@code near} within StaticLineMath.LINE + 1, among the block entities already loaded. */
	@Nullable
	static BlockPos nearestCable(Level level, BlockPos near) {
		int r = (int) Math.ceil(StaticLineMath.LINE) + 1;
		Vec3 c = Vec3.atCenterOf(near);
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int cx = (near.getX() - r) >> 4; cx <= (near.getX() + r) >> 4; cx++) {
			for (int cz = (near.getZ() - r) >> 4; cz <= (near.getZ() + r) >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof StaticLineCableBlockEntity)) {
						continue;
					}
					BlockPos p = be.getBlockPos();
					double d = Vec3.atCenterOf(p).distanceTo(c);
					if (d <= r && d < bestD) {
						bestD = d;
						best = p;
					}
				}
			}
		}
		return best;
	}
}
