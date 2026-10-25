package com.yourname.radaraddon.ai;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovFlightEnvelope;
import com.yourname.radaraddon.compat.taov.TaovPilotAuthority;
import com.yourname.radaraddon.compat.taov.TaovPilotEvent;
import com.yourname.radaraddon.compat.taov.TaovPilotLease;
import com.yourname.radaraddon.ship.TaovStepWatch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Locale;

/**
 * OP {@code /radar_ai pilot} (S0, TK-006): who holds each TAOV hull's stick ({@link TaovPilotAuthority}) and why.
 * <ul>
 * <li>{@code pilot}: every held hull in this dimension</li>
 * <li>{@code pilot <ship>}: holder, pre-takeover snapshot, last refusal, TAOV's dropped steps, flight knobs and the real turn caps
 * at the current forward speed ({@link TaovFlightEnvelope})</li>
 * <li>{@code pilot log [ship]}: the last stick events</li>
 * <li>{@code target_players [on|off]}: non-campaign TAOV air AI may pick players ({@link AiPlayerTargeting}, off by default)</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiPilotCommands {
	static final int LOG_LINES = 20;

	private AiPilotCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ai")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("pilot")
						.executes(c -> list(c.getSource()))
						.then(Commands.literal("log")
								.executes(c -> log(c.getSource(), 0L))
								.then(Commands.argument("ship", LongArgumentType.longArg(1L))
										.executes(c -> log(c.getSource(), LongArgumentType.getLong(c, "ship")))))
						.then(Commands.argument("ship", LongArgumentType.longArg(1L))
								.executes(c -> show(c.getSource(), LongArgumentType.getLong(c, "ship")))))
				.then(Commands.literal("target_players")
						.executes(c -> players(c.getSource(), null))
						.then(Commands.literal("on").executes(c -> players(c.getSource(), Boolean.TRUE)))
						.then(Commands.literal("off").executes(c -> players(c.getSource(), Boolean.FALSE)))));
	}

	private static int list(CommandSourceStack src) {
		ServerLevel level = src.getLevel();
		long now = level.getGameTime();
		List<TaovPilotLease> rows = TaovPilotAuthority.leases(TaovAirFlightBridge.worldKey(level));
		StringBuilder sb = new StringBuilder(rows.isEmpty() ? "本维度没有被接管的 TAOV 飞机" : "接管中 " + rows.size() + " 艘：");
		for (TaovPilotLease l : rows) {
			sb.append("\n  船").append(l.shipId).append(" ").append(l.owner.label)
					.append(l.mode.isEmpty() ? "" : "/" + l.mode)
					.append("，已持 ").append((now - l.sinceTick) / 20).append(" 秒，上次 ").append(now - l.lastTick).append(" 拍前")
					.append(l.handoffs > 0 ? "，换手 " + l.handoffs : "")
					.append(TaovStepWatch.count(l.shipId) > 0 ? "，TAOV 跳步 " + TaovStepWatch.count(l.shipId) : "");
		}
		final String msg = sb.toString();
		src.sendSuccess(() -> Component.literal(msg), false);
		return rows.size();
	}

	private static int show(CommandSourceStack src, long shipId) {
		ServerLevel level = src.getLevel();
		long now = level.getGameTime();
		String world = TaovAirFlightBridge.worldKey(level);
		TaovPilotLease l = TaovPilotAuthority.holder(world, shipId);
		StringBuilder sb = new StringBuilder("船").append(shipId).append("：");
		if (l == null) {
			sb.append("无人接管（TAOV 自己飞）");
		} else {
			sb.append(l.owner.label).append(l.mode.isEmpty() ? "" : "/" + l.mode).append("，已持 ").append((now - l.sinceTick) / 20)
					.append(" 秒，写入 ").append(l.writes).append(" 次，换手 ").append(l.handoffs)
					.append(l.owner.expires ? "，停驾 " + TaovPilotAuthority.LEASE_TICKS / 20 + " 秒自动交还" : "，脑块移除时交还")
					.append("\n  接管前：").append(l.snapshot == null ? "无记录" : l.snapshot.describe());
		}
		String refusal = TaovPilotAuthority.lastRefusal(world, shipId);
		if (refusal != null) sb.append("\n  最近接管失败：").append(refusal);
		sb.append("\n  TAOV 整步不施力累计 ").append(TaovStepWatch.count(shipId)).append(" 次");
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		double[] p = ship == null ? null : TaovAirFlightBridge.flightParams(level, ship);
		if (p != null) {
			Vec3 nose = TaovAirFlightBridge.noseWorld(level, ship);
			Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
			double vz = nose == null || vel == null ? Double.NaN : vel.dot(nose);
			double[] caps = TaovFlightEnvelope.caps(p[0], p[1], p[2], p[3], vz);
			sb.append(String.format(Locale.ROOT, "\n  飞控：俯仰 %.2f 偏航 %.2f 横滚 %.2f rad/s，理想 %.0f m/s，指令 %.0f m/s，每拍增速 %.2f×%.0f",
					p[0], p[1], p[2], p[3], p[4], p[5], p[6]));
			sb.append(String.format(Locale.ROOT, "\n  前向 %.0f m/s 时实际上限：俯仰 %.2f 偏航 %.2f 横滚 %.2f rad/s；最小转弯半径 %.0f m",
					vz, caps[2], caps[1], caps[0], TaovFlightEnvelope.turnRadius(vz, Math.max(caps[1], caps[2]))));
		}
		final String msg = sb.toString();
		src.sendSuccess(() -> Component.literal(msg), false);
		return l == null ? 0 : 1;
	}

	private static int log(CommandSourceStack src, long shipId) {
		List<TaovPilotEvent> rows = TaovPilotAuthority.recent(shipId, LOG_LINES);
		StringBuilder sb = new StringBuilder(rows.isEmpty() ? "没有持杆记录" : "持杆记录（最近 " + rows.size() + " 条）：");
		for (TaovPilotEvent e : rows) sb.append("\n  ").append(e.line());
		final String msg = sb.toString();
		src.sendSuccess(() -> Component.literal(msg), false);
		return rows.size();
	}

	private static int players(CommandSourceStack src, Boolean on) {
		if (on != null) AiPlayerTargeting.set(on);
		final String msg = "非战役 TAOV 空中 AI 打玩家：" + (AiPlayerTargeting.enabled() ? "开（TAOV 自选玩家，重启后恢复关）" : "关（只打 VS 船，默认）");
		src.sendSuccess(() -> Component.literal(msg), on != null);
		return AiPlayerTargeting.enabled() ? 1 : 0;
	}
}
