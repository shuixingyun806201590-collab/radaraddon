package com.yourname.radaraddon.bread.hardkill;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;

/**
 * BREAD-B2A 3.4: the live threat table, one list per dimension, kept by join / leave events. APS never queries the
 * world for entities; with nothing on the whitelist in flight every APS tick is one isEmpty().
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class BreadApsThreats {
	private static final Map<ResourceKey<Level>, List<Entity>> LIVE = new HashMap<>();
	private static final Map<String, TagKey<EntityType<?>>> TAGS = new HashMap<>();
	private static int scannedThisTick;
	private static int clipsThisTick;
	private static int scannedLastTick;
	private static int clipsLastTick;
	private static int maxScanned;
	private static int maxClips;
	private static long kills;

	private BreadApsThreats() {}

	public static boolean eligible(EntityType<?> type) {
		ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
		return id != null && BreadApsEligibility.eligible(id.toString(), (tag, ignored) -> type.is(tag(tag)));
	}

	private static TagKey<EntityType<?>> tag(String name) {
		return TAGS.computeIfAbsent(name, n -> TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(n)));
	}

	/** The live list for this level (never null; empty when nothing is in flight). Callers must not modify it. */
	public static List<Entity> live(ServerLevel level) {
		List<Entity> l = LIVE.get(level.dimension());
		return l == null ? Collections.emptyList() : l;
	}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Entity e = event.getEntity();
		if (!eligible(e.getType())) {
			return;
		}
		List<Entity> l = LIVE.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
		if (!l.contains(e)) {
			l.add(e);
		}
	}

	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		List<Entity> l = LIVE.get(level.dimension());
		if (l != null) {
			l.remove(event.getEntity());
		}
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) {
			LIVE.remove(level.dimension());
		}
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		clear();
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase == TickEvent.Phase.START) {
			scannedLastTick = scannedThisTick;
			clipsLastTick = clipsThisTick;
			scannedThisTick = 0;
			clipsThisTick = 0;
		}
	}

	public static void clear() {
		LIVE.clear();
	}

	static void noteScanned(int n) {
		scannedThisTick += n;
		maxScanned = Math.max(maxScanned, scannedThisTick);
	}

	static void noteClip() {
		clipsThisTick++;
		maxClips = Math.max(maxClips, clipsThisTick);
	}

	static void noteKill() {
		kills++;
	}

	public static int size() {
		int n = 0;
		for (List<Entity> l : LIVE.values()) n += l.size();
		return n;
	}

	/** One status line: table size, last tick's scanned / clip counts, their maxima since start, total kills. */
	public static String stats() {
		return String.format(java.util.Locale.ROOT, "bread APS: threats=%d scanned(last tick)=%d clips(last tick)=%d max scanned/tick=%d max clips/tick=%d kills=%d",
				size(), scannedLastTick, clipsLastTick, maxScanned, maxClips, kills);
	}

	public static void resetStats() {
		maxScanned = 0;
		maxClips = 0;
		kills = 0;
	}
}
