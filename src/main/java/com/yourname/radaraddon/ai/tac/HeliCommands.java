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
 * OP {@code /radar_ai heli} (HA-1): which helicopters the attack-helicopter AI flies. On by default for HeliRoster.DEFAULT_BLUEPRINTS
 * (rseji, rsAGM / rseji-AGM, rseji-aa, rseji-rk; not the ch53 transports); command changes last until the server restarts.
 * <ul>
 * <li>{@code heli}: active hulls, listed blueprints</li>
 * <li>{@code heli on <ship>} / {@code heli off <ship>} / {@code heli off all} (all = every blueprint too, until restart)</li>
 * <li>{@code heli near <blueprint> [radius=1500]}: name every loaded hull of that TAOV blueprint around the caller</li>
 * <li>{@code heli blueprint add|remove <name>} (an added blueprint flies as a gun ship)</li>
 * <li>{@code heli show <ship>}: mode, phase, target, magazines, attitude, recent decisions</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HeliCommands {
	private HeliCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ai")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("heli")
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
								.executes(c -> show(c.getSource(), LongArgumentType.getLong(c, "ship")))))));
	}

	private static void say(CommandSourceStack src, String msg, boolean broadcast) {
		src.sendSuccess(() -> Component.literal(msg), broadcast);
	}

	private static int list(CommandSourceStack src) {
		List<Long> active = HeliRoster.active();
		List<String> bps = HeliRoster.blueprints();
		say(src, "攻击直升机 AI 在飞 " + active.size() + " 架" + (active.isEmpty() ? "" : "：" + active)
				+ "；名单蓝图 " + (bps.isEmpty() ? "无" : String.join("、", bps)) + "（重启后恢复默认 " + String.join("、", HeliRoster.DEFAULT_BLUEPRINTS) + "）", false);
		return active.size();
	}

	private static int on(CommandSourceStack src, long sid) {
		String no = HeliDriver.start(src.getLevel(), sid);
		if (no != null) {
			src.sendFailure(Component.literal("船" + sid + " 已记入名单，但暂不能飞：" + no));
			return 0;
		}
		say(src, "船" + sid + " 改由攻击直升机 AI 驾驶（运动学飞行、虚空武器）", true);
		return 1;
	}

	private static int off(CommandSourceStack src, long sid) {
		HeliRoster.name(sid, false);
		HeliDriver.stop(src.getLevel(), sid);
		say(src, "船" + sid + " 交还物理与原 AI" + (HeliRoster.listed(nameOf(src.getLevel(), sid)) ? "（其蓝图仍在名单里，下次扫描会再接管）" : ""), true);
		return 1;
	}

	private static int offAll(CommandSourceStack src) {
		List<Long> active = HeliRoster.active();
		for (String bp : HeliRoster.blueprints()) HeliRoster.list(bp, false);
		for (long sid : active) {
			HeliRoster.name(sid, false);
			HeliDriver.stop(src.getLevel(), sid);
		}
		say(src, "攻击直升机 AI 全部关闭（含默认蓝图，重启前有效），" + active.size() + " 架交还物理与原 AI", true);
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
			String no = HeliDriver.start(l, sid);
			if (no == null) n++;
			else refused.append("\n  船").append(sid).append("：").append(no);
		}
		if (n == 0 && refused.length() == 0) {
			src.sendFailure(Component.literal("半径 " + (int) radius + " 内没有蓝图 " + blueprint + "（按 TAOV 实时蓝图名）"));
			return 0;
		}
		say(src, "攻击直升机 AI 接管 " + n + " 架 " + blueprint + (refused.length() == 0 ? "" : "，未接管：" + refused), true);
		return n;
	}

	private static int blueprint(CommandSourceStack src, String name, boolean add) {
		boolean changed = HeliRoster.list(name, add);
		say(src, (add ? "名单加入蓝图 " : "名单移除蓝图 ") + name + (changed ? "" : "（原本就" + (add ? "在" : "不在") + "）")
				+ (add ? "：下次扫描（2 秒内）接管本维度所有该蓝图直升机" : "：下次扫描交还原 AI"), true);
		return changed ? 1 : 0;
	}

	private static int show(CommandSourceStack src, long sid) {
		HeliPilot p = HeliDriver.pilot(sid);
		if (p == null) {
			src.sendFailure(Component.literal("船" + sid + " 不由攻击直升机 AI 驾驶" + (HeliRoster.named(sid) ? "（在名单里，暂不能飞）" : "")));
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
