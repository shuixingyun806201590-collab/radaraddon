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
				.then(Commands.literal("here").executes(ctx -> here(ctx.getSource())))
				.then(Commands.literal("mode")
						.then(Commands.literal("mesh").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_MESH)))
						.then(Commands.literal("volume").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_VOLUME)))
						.then(Commands.literal("flat").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_FLAT)))
						.then(Commands.literal("hybrid").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_HYBRID)))
						.then(Commands.literal("puffs").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_PUFFS)))
						.then(Commands.literal("cloud").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_PUFFS)))
						.then(Commands.literal("particles").executes(ctx -> mode(ctx.getSource(), VaporClient.MODE_PARTICLES))));
		event.getDispatcher().register(root);
	}

	private static int debug(CommandSourceStack src, boolean on) {
		VaporClient.debug = on;
		src.sendSuccess(() -> Component.literal("[VAPOR] debug " + (on ? "on" : "off")), false);
		return 1;
	}

	private static int mode(CommandSourceStack src, int mode) {
		VaporClient.modeOverride = mode;
		String name = mode == VaporClient.MODE_FLAT ? "flat" : mode == VaporClient.MODE_VOLUME ? "volume" : mode == VaporClient.MODE_HYBRID ? "hybrid"
				: mode == VaporClient.MODE_PUFFS ? "cloud" : mode == VaporClient.MODE_PARTICLES ? "particles" : "mesh";
		src.sendSuccess(() -> Component.literal("[VAPOR] render mode " + name + " (until restart; config renderMode)"), false);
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
		java.util.List<String> out = new java.util.ArrayList<>();
		Vec3 v = VsPhysics.linearVelocity(ship), w = VsPhysics.angularVelocity(ship);
		out.add(String.format(Locale.ROOT, "[VAPOR] here ship %d V %.1f v (%.1f %.1f %.1f) omega (%.3f %.3f %.3f)",
				id, v.length(), v.x, v.y, v.z, w.x, w.y, w.z));
		if (!VaporConfig.enabled()) {
			out.add("[VAPOR] disabled (radaraddon-vapor-client.toml enabled=false)");
			return out.toArray(new String[0]);
		}
		WingScanEntry s = VaporClient.SCANS.get(id);
		if (s == null || s.geometry == null) {
			out.add("[VAPOR] scanning; ask again in a moment");
			return out.toArray(new String[0]);
		}
		VaporAircraft a = VaporClient.of(id);
		if (a == null) {
			out.add(scanLine("ship " + id, s));
			out.add("[VAPOR] wing " + WingScan.describe(s.geometry));
			out.add("[VAPOR] not judged (no wing or not among the nearest)");
			return out.toArray(new String[0]);
		}
		out.add(String.format(Locale.ROOT, "[VAPOR] aircraft %d: %d part(s), main ship %d", a.id, a.parts.size(), a.main == null ? 0 : a.main.key));
		for (VaporPart p : a.parts) {
			String name = p.isContraption() ? "contraption " + (-p.key - 1) : "ship " + p.key;
			out.add(scanLine(name + (p == a.main ? " (main)" : ""), p.scan));
			out.add("[VAPOR]   " + name + " wing " + WingScan.describe(p.geometry) + (p.madeTipward == -2 ? "" : " (aircraft axes, tipward " + p.madeTipward + ")"));
		}
		VaporState st = a.state;
		out.add(String.format(Locale.ROOT, "[VAPOR] n %.2f up (%.2f %.2f %.2f) nose %+d clearance %s above sea %.1f overworld %s sheet %.2f (target %.2f) tip %.2f (target %.2f) trails %d/%d",
				st.n, a.up[0], a.up[1], a.up[2], a.nose, Double.isInfinite(st.clearance) ? "inf" : String.format(Locale.ROOT, "%.1f", st.clearance),
				st.heightAboveSea, a.overworld, st.sheet, st.sheetTarget, st.tip, st.tipTarget, a.trails[0].count, a.trails[1].count));
		VaporAeroResult r = a.aero;
		if (r != null) {
			int tris = 0;
			for (VaporMesh m : r.shells) if (m != null) tris += m.triangles;
			out.add(String.format(Locale.ROOT, "[VAPOR] 3d: load %.2f vis %.2f field %dx%dx%d h %.2f max cooling %.2f K cloud %.1f block3 shells %d tris tip circulation %.0f/%.0f m2/s worker %.1f ms; puffs: strength %.2f emit points %d spacing %.2f slot %d alive %d drawn %d riding %d",
					a.nSmooth, a.vis, r.field.nx, r.field.ny, r.field.nz, r.field.h, r.field.maxCooling, r.field.total(), tris,
					r.field.tipGammaLeft, r.field.tipGammaRight, r.millis, r.strength, r.emitCumulative.length, r.emitSpacing, a.slot,
					VaporPuffs.count(), VaporPuffs.drawn, VaporPuffs.drawnRiding));
			if (r.emitCumulative.length > 0 && a.main != null && a.main.frameOk) {
				double[] l = new double[3], wpt = new double[3];
				int[] probe = {0, r.emitCumulative.length / 2, r.emitCumulative.length - 1};
				StringBuilder b = new StringBuilder("[VAPOR] emit probe (aero -> world), centre ").append(String.format(Locale.ROOT, "(%.1f %.1f %.1f)", a.centre[0], a.centre[1], a.centre[2]));
				for (int k : probe) {
					float ax = r.emitPoints[k * 3], ay = r.emitPoints[k * 3 + 1], az = r.emitPoints[k * 3 + 2];
					for (int q = 0; q < 3; q++) l[q] = r.ex[q] * ax + r.ey[q] * ay + r.ez[q] * az;
					VaporPart.apply(a.main.frame, l[0], l[1], l[2], wpt);
					b.append(String.format(Locale.ROOT, " (%.1f %.1f %.1f)->(%.1f %.1f %.1f)", ax, ay, az, wpt[0], wpt[1], wpt[2]));
				}
				float y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE, x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE;
				for (int k = 0; k < r.emitCumulative.length; k++) {
					y0 = Math.min(y0, r.emitPoints[k * 3 + 1]); y1 = Math.max(y1, r.emitPoints[k * 3 + 1]);
					x0 = Math.min(x0, r.emitPoints[k * 3]); x1 = Math.max(x1, r.emitPoints[k * 3]);
				}
				b.append(String.format(Locale.ROOT, "; emit x %.1f..%.1f y %.1f..%.1f; field x %.1f..%.1f y %.1f..%.1f z %.1f..%.1f", x0, x1, y0, y1,
						r.field.ox, r.field.ox + r.field.nx * r.field.h, r.field.oy, r.field.oy + r.field.ny * r.field.h, r.field.oz, r.field.oz + r.field.nz * r.field.h));
				out.add(b.toString());
			}
		}
		return out.toArray(new String[0]);
	}

	private static String scanLine(String name, WingScanEntry s) {
		return String.format(Locale.ROOT, "[VAPOR] %s scan size %dx%dx%d blocks %d: %.2f ms over %d ticks, max %.3f ms/tick, extract %.2f ms, missing chunks %d%s",
				name, s.sx, s.sy, s.sz, s.lastBlocks, s.lastScanMs, s.lastScanTicks, s.lastMaxTickMs, s.lastExtractMs, s.lastMissingChunks,
				s.tooBig ? " (too big)" : "");
	}

	private static void say(CommandSourceStack src, String line) {
		WingScan.LOG.info(line);
		src.sendSuccess(() -> Component.literal(line), false);
	}
}
