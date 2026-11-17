package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * PC-7 (PL-021 R13): the jump lights a drop run has turned green itself (NpcParachutes.greenLight) - a second source next
 * to redstone: a light is green while either says so (JumpLightBlock). Kept by cable (JumpLightBook), so a run puts out
 * exactly what it lit even when those lights are not loaded now. Server only, never saved: when the server stops every
 * loaded light it lit is read again from redstone alone (its state is saved), and a light found lit by no one (left so by
 * a crash, or unloaded when it was put out) is put right when it is next looked for (StaticLineHooks.findLights).
 * Top-level class.
 */
public final class JumpLightAuto {
	private JumpLightAuto() {}

	private static final JumpLightBook BOOK = new JumpLightBook();

	private static String key(ResourceKey<Level> dim, BlockPos pos) {
		return dim.location() + "@" + pos.asLong();
	}

	public static boolean on(Level level, BlockPos pos) {
		return !level.isClientSide() && BOOK.on(key(level.dimension(), pos));
	}

	/** {@code cable}'s run turns {@code lights} green ({@code go}), or puts out what it lit; each light so changed is read again. */
	static void set(ServerLevel level, BlockPos cable, List<BlockPos> lights, boolean go) {
		String c = key(level.dimension(), cable);
		List<String> keys = new ArrayList<>();
		for (BlockPos lp : lights) {
			keys.add(key(level.dimension(), lp));
		}
		refreshAll(level.getServer(), go ? BOOK.light(c, keys) : BOOK.putOut(c));
	}

	/** The server stops: forget every run, and read the loaded lights they lit again from redstone alone. */
	public static void clear(@Nullable MinecraftServer server) {
		refreshAll(server, BOOK.clear());
	}

	private static void refreshAll(@Nullable MinecraftServer server, Set<String> lights) {
		if (server == null) {
			return;
		}
		for (String k : lights) {
			int at = k.lastIndexOf('@');
			ResourceLocation dim = ResourceLocation.tryParse(k.substring(0, at));
			ServerLevel level = dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
			if (level != null) {
				JumpLightBlock.refresh(level, BlockPos.of(Long.parseLong(k.substring(at + 1))));
			}
		}
	}
}
