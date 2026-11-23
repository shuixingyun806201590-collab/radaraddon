package com.yourname.radaraddon.client.vapor;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * VAPOR-1: {@code /radar_vapor debug on|off} (wing outlines, leading edge, tips, normal, read-out line) and
 * {@code /radar_vapor here} (the ridden or nearest ship's judgement and extraction, to chat and the log as {@code [VAPOR]}).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class VaporDebugCommands {
	private VaporDebugCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterClientCommandsEvent event) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("radar_vapor")
				.then(Commands.literal("debug")
						.then(Commands.literal("on").executes(ctx -> debug(ctx.getSource(), true)))
						.then(Commands.literal("off").executes(ctx -> debug(ctx.getSource(), false))))
				.then(Commands.literal("here").executes(ctx -> here(ctx.getSource())));
		event.getDispatcher().register(root);
	}

	private static int debug(CommandSourceStack src, boolean on) {
		VaporClient.debug = on;
		src.sendSuccess(() -> Component.literal("[VAPOR] debug " + (on ? "on" : "off")), false);
		return 1;
	}

	private static int here(CommandSourceStack src) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || !VsPhysics.isLiveLevel(mc.level)) return 0;
		Object ship = VsPhysics.entityShip(mc.player);
		if (ship == null) {
			double best = 128 * 128;
			for (Object s : VsPhysics.allShips(mc.level)) {
				Vec3 p = VsPhysics.worldPos(s);
				double d = p == null ? Double.MAX_VALUE : p.distanceToSqr(mc.player.position());
				if (d < best) { best = d; ship = s; }
			}
		}
		if (ship == null) {
			say(src, "[VAPOR] here: no ship within 128 blocks");
			return 0;
		}
		long id = VsPhysics.shipId(ship);
		VaporClient.pinned = id;
		for (String line : report(ship, id)) say(src, line);
		return 1;
	}

	static String[] report(Object ship, long id) {
		WingScanEntry s = VaporClient.SCANS.get(id);
		VaporAircraft a = VaporClient.AIRCRAFT.get(id);
		Vec3 v = VsPhysics.linearVelocity(ship), w = VsPhysics.angularVelocity(ship);
		String head = String.format(Locale.ROOT, "[VAPOR] here ship %d V %.1f v (%.1f %.1f %.1f) omega (%.3f %.3f %.3f)",
				id, v.length(), v.x, v.y, v.z, w.x, w.y, w.z);
		if (!VaporConfig.enabled()) return new String[]{head, "[VAPOR] disabled (radaraddon-vapor-client.toml enabled=false)"};
		if (s == null || s.geometry == null) return new String[]{head, "[VAPOR] scanning; ask again in a moment"};
		String scan = String.format(Locale.ROOT, "[VAPOR] scan size %dx%dx%d blocks %d: %.2f ms over %d ticks, max %.3f ms/tick, extract %.2f ms, missing chunks %d%s",
				s.sx, s.sy, s.sz, s.lastBlocks, s.lastScanMs, s.lastScanTicks, s.lastMaxTickMs, s.lastExtractMs, s.lastMissingChunks,
				s.tooBig ? " (too big: not an aircraft)" : "");
		String wing = "[VAPOR] wing " + WingScan.describe(s.geometry);
		if (a == null) return new String[]{head, scan, wing, "[VAPOR] not judged (no wing or not among the nearest)"};
		VaporState st = a.state;
		String judge = String.format(Locale.ROOT, "[VAPOR] n %.2f up (%.2f %.2f %.2f) nose %+d clearance %s above sea %.1f overworld %s sheet %.2f (target %.2f) tip %.2f (target %.2f) trails %d/%d",
				st.n, a.ux, a.uy, a.uz, a.nose, Double.isInfinite(st.clearance) ? "inf" : String.format(Locale.ROOT, "%.1f", st.clearance),
				st.heightAboveSea, a.overworld, st.sheet, st.sheetTarget, st.tip, st.tipTarget, a.trails[0].count, a.trails[1].count);
		return new String[]{head, scan, wing, judge};
	}

	private static void say(CommandSourceStack src, String line) {
		WingScan.LOG.info(line);
		src.sendSuccess(() -> Component.literal(line), false);
	}
}
