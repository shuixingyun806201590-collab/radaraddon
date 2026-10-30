package com.yourname.radaraddon.ai.tac;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * OP {@code /radar_ai strike} (GA-1): which aircraft the ground-attack AI flies. On by default for GaRoster.DEFAULT_BLUEPRINTS (jh17);
 * command changes last until the server restarts.
 * <ul>
 * <li>{@code strike}: active hulls, listed blueprints</li>
 * <li>{@code strike on <ship>} / {@code strike off <ship>} / {@code strike off all} (all = every blueprint too, until restart)</li>
 * <li>{@code strike near <blueprint> [radius=1500]}: name every loaded hull of that TAOV blueprint around the caller</li>
 * <li>{@code strike blueprint add|remove <name>}</li>
 * <li>{@code strike show <ship>}: mode, reason, target, magazine, recent decisions (JH-2: each pass's turn-in geometry and its shots)</li>
 * <li>{@code strike agm_refill [seconds]}: show / set the AGM refill (one round every that many s out of a pass; GaAgmStock)</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GaCommands {
	private GaCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ai")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("strike")
						.executes(c -> list(c.getSource()))
						.then(Commands.literal("on").then(Commands.argument("ship", LongArgumentType.longArg(1L))
								.executes(c -> on(c.getSource(), LongArgumentType.getLong(c, "ship")))))
						.then(Commands.literal("off")
								.then(Commands.literal("all").executes(c -> offAll(c.getSource())))
								.then(Commands.argument("ship", LongArgumentType.longArg(1L))
										.executes(c -> off(c.getSource(), LongArgumentType.getLong(c, "ship")))))
						.then(Commands.literal("near").then(Commands.argument("blueprint", StringArgumentType.string())
								.executes(c -> near(c.getSource(), StringArgumentType.getString(c, "blueprint"), 1500))
								.then(Commands.argument("radius", DoubleArgumentType.doubleArg(16, 20000))
										.executes(c -> near(c.getSource(), StringArgumentType.getString(c, "blueprint"), DoubleArgumentType.getDouble(c, "radius"))))))
						.then(Commands.literal("blueprint")
								.then(Commands.literal("add").then(Commands.argument("name", StringArgumentType.string())
										.executes(c -> blueprint(c.getSource(), StringArgumentType.getString(c, "name"), true))))
								.then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.string())
										.executes(c -> blueprint(c.getSource(), StringArgumentType.getString(c, "name"), false)))))
						.then(Commands.literal("show").then(Commands.argument("ship", LongArgumentType.longArg(1L))
								.executes(c -> show(c.getSource(), LongArgumentType.getLong(c, "ship")))))
						.then(Commands.literal("agm_refill").executes(c -> agmRefill(c.getSource(), Double.NaN))
								.then(Commands.argument("seconds", DoubleArgumentType.doubleArg(GaAgmStock.MIN_EVERY, GaAgmStock.MAX_EVERY))
										.executes(c -> agmRefill(c.getSource(), DoubleArgumentType.getDouble(c, "seconds")))))));
	}

	private static void say(CommandSourceStack src, String msg, boolean broadcast) {
		src.sendSuccess(() -> Component.literal(msg), broadcast);
	}

	private static int list(CommandSourceStack src) {
		List<Long> active = GaRoster.active();
		List<String> bps = GaRoster.blueprints();
		say(src, "对地攻击 AI 在飞 " + active.size() + " 架" + (active.isEmpty() ? "" : "：" + active)
				+ "；名单蓝图 " + (bps.isEmpty() ? "无" : String.join("、", bps)) + "（重启后恢复默认 " + String.join("、", GaRoster.DEFAULT_BLUEPRINTS) + "）", false);
		return active.size();
	}

	private static int on(CommandSourceStack src, long sid) {
		String no = GaDriver.start(src.getLevel(), sid);
		if (no != null) {
			src.sendFailure(Component.literal("船" + sid + " 已记入名单，但暂不能飞：" + no));
			return 0;
		}
		say(src, "船" + sid + " 改由对地攻击 AI 驾驶（虚空武器）", true);
		return 1;
	}

	private static int off(CommandSourceStack src, long sid) {
		GaRoster.name(sid, false);
		GaDriver.stop(src.getLevel(), sid);
		say(src, "船" + sid + " 交还原 AI" + (GaRoster.listed(nameOf(src.getLevel(), sid)) ? "（其蓝图仍在名单里，下次扫描会再接管）" : ""), true);
		return 1;
	}

	private static int offAll(CommandSourceStack src) {
		List<Long> active = GaRoster.active();
		for (String bp : GaRoster.blueprints()) GaRoster.list(bp, false);
		for (long sid : active) {
			GaRoster.name(sid, false);
			GaDriver.stop(src.getLevel(), sid);
		}
		say(src, "对地攻击 AI 全部关闭（含默认蓝图，重启前有效），" + active.size() + " 架交还原 AI", true);
		return active.size();
	}

	private static int near(CommandSourceStack src, String blueprint, double radius) {
		ServerLevel l = src.getLevel();
		Vec3 at = src.getPosition();
		int n = 0;
		StringBuilder refused = new StringBuilder();
		for (Object ship : VS2ReflectionHelper.getAllShips(l)) {
			if (!VS2ReflectionHelper.isShipInDimension(ship, l) || !AiInfoName.of(ship).equalsIgnoreCase(blueprint)) continue;
			Vec3 p = VsPhysics.worldPos(ship);
			if (p == null || p.distanceTo(at) > radius) continue;
			long sid = VS2ReflectionHelper.getShipId(ship);
			String no = GaDriver.start(l, sid);
			if (no == null) n++;
			else refused.append("\n  船").append(sid).append("：").append(no);
		}
		if (n == 0 && refused.length() == 0) {
			src.sendFailure(Component.literal("半径 " + (int) radius + " 内没有蓝图 " + blueprint + "（按 TAOV 实时蓝图名）"));
			return 0;
		}
		say(src, "对地攻击 AI 接管 " + n + " 架 " + blueprint + (refused.length() == 0 ? "" : "，未接管：" + refused), true);
		return n;
	}

	private static int blueprint(CommandSourceStack src, String name, boolean add) {
		boolean changed = GaRoster.list(name, add);
		say(src, (add ? "名单加入蓝图 " : "名单移除蓝图 ") + name + (changed ? "" : "（原本就" + (add ? "在" : "不在") + "）")
				+ (add ? "：下次扫描（2 秒内）接管本维度所有该蓝图飞机" : "：下次扫描交还原 AI"), true);
		return changed ? 1 : 0;
	}

	/** JH-2: the AGM refill interval (s a round, out of a pass), every GA aircraft; back to the default on server stop. */
	private static int agmRefill(CommandSourceStack src, double seconds) {
		if (Double.isNaN(seconds)) {
			say(src, "对地攻击机 AGM：脱离/盘旋/巡逻时每 " + GaAgmStock.every() + " 秒补回 1 发，最多 " + GaAgmStock.ROUNDS + " 发（默认 "
					+ GaAgmStock.DEFAULT_EVERY + "，重启恢复）", false);
			return (int) Math.round(GaAgmStock.every());
		}
		GaAgmStock.setEvery(seconds);
		say(src, "对地攻击机 AGM 补弹改为每 " + GaAgmStock.every() + " 秒 1 发（脱离/盘旋/巡逻时；重启恢复 " + GaAgmStock.DEFAULT_EVERY + "）", true);
		return 1;
	}

	private static int show(CommandSourceStack src, long sid) {
		GaPilot p = GaDriver.pilot(sid);
		if (p == null) {
			src.sendFailure(Component.literal("船" + sid + " 不由对地攻击 AI 驾驶" + (GaRoster.named(sid) ? "（在名单里，暂不能飞）" : "")));
			return 0;
		}
		say(src, String.join("\n", p.describe()), false);
		return 1;
	}

	private static String nameOf(ServerLevel l, long sid) {
		Object ship = VsPhysics.shipById(l, sid);
		return ship == null ? "" : AiInfoName.of(ship);
	}
}
