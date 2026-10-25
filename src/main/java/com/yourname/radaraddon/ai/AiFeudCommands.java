package com.yourname.radaraddon.ai;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * OP {@code /radar_ai feud}: make chosen AI ships hostile to each other for a while ({@link AiFeud}).
 * <ul>
 * <li>{@code feud <shipA> <shipB> [seconds=300]} by VS ship id</li>
 * <li>{@code feud near <blueprintA> <blueprintB> [radius=1500] [seconds=300]}: every loaded hull within radius of the caller whose
 * TAOV blueprint (AiInfoName, e.g. {@code FV-80}, {@code noxes2}) matches A is paired with every one matching B</li>
 * <li>{@code feud list}, {@code feud clear}</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiFeudCommands {
	static final double DEFAULT_RADIUS = 1500.0;

	private AiFeudCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ai")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("feud")
						.then(Commands.literal("list").executes(c -> list(c.getSource())))
						.then(Commands.literal("clear").executes(c -> clear(c.getSource())))
						.then(Commands.literal("near")
								.then(Commands.argument("blueprintA", StringArgumentType.string())
										.then(Commands.argument("blueprintB", StringArgumentType.string())
												.executes(c -> near(c.getSource(), StringArgumentType.getString(c, "blueprintA"),
														StringArgumentType.getString(c, "blueprintB"), DEFAULT_RADIUS, AiFeud.DEFAULT_SECONDS))
												.then(Commands.argument("radius", DoubleArgumentType.doubleArg(16.0, 20000.0))
														.executes(c -> near(c.getSource(), StringArgumentType.getString(c, "blueprintA"),
																StringArgumentType.getString(c, "blueprintB"), DoubleArgumentType.getDouble(c, "radius"),
																AiFeud.DEFAULT_SECONDS))
														.then(Commands.argument("seconds", IntegerArgumentType.integer(1, AiFeud.MAX_SECONDS))
																.executes(c -> near(c.getSource(), StringArgumentType.getString(c, "blueprintA"),
																		StringArgumentType.getString(c, "blueprintB"), DoubleArgumentType.getDouble(c, "radius"),
																		IntegerArgumentType.getInteger(c, "seconds"))))))))
						.then(Commands.argument("shipA", LongArgumentType.longArg(1L))
								.then(Commands.argument("shipB", LongArgumentType.longArg(1L))
										.executes(c -> pair(c.getSource(), LongArgumentType.getLong(c, "shipA"), LongArgumentType.getLong(c, "shipB"),
												AiFeud.DEFAULT_SECONDS))
										.then(Commands.argument("seconds", IntegerArgumentType.integer(1, AiFeud.MAX_SECONDS))
												.executes(c -> pair(c.getSource(), LongArgumentType.getLong(c, "shipA"), LongArgumentType.getLong(c, "shipB"),
														IntegerArgumentType.getInteger(c, "seconds"))))))));
	}

	private static int pair(CommandSourceStack src, long a, long b, int seconds) {
		String[] why = new String[1];
		AiFeudPair f = AiFeud.start(src.getLevel(), a, b, seconds, why);
		if (f == null) {
			src.sendFailure(Component.literal("仇恨未建立：" + why[0]));
			return 0;
		}
		src.sendSuccess(() -> Component.literal("仇恨 " + seconds + " 秒：" + f.label()), true);
		return 1;
	}

	private static int near(CommandSourceStack src, String bpA, String bpB, double radius, int seconds) {
		ServerLevel level = src.getLevel();
		Vec3 at = src.getPosition();
		List<Long> as = new ArrayList<>(), bs = new ArrayList<>();
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			if (!VS2ReflectionHelper.isShipInDimension(ship, level)) continue;
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id <= 0L) continue;
			Vec3 p = VS2ReflectionHelper.getRawPositionInWorld(ship);
			if (p == null) p = VS2ReflectionHelper.getShipPos(ship);
			if (p == null || p.distanceTo(at) > radius) continue;
			String name = AiInfoName.of(ship);
			if (name.equalsIgnoreCase(bpA)) as.add(id);
			if (name.equalsIgnoreCase(bpB)) bs.add(id);
		}
		if (as.isEmpty() || bs.isEmpty()) {
			src.sendFailure(Component.literal("半径 " + (int) radius + " 内没找到" + (as.isEmpty() ? "蓝图 " + bpA : "蓝图 " + bpB)
					+ "（按 TAOV 船上实时蓝图名，不分大小写）"));
			return 0;
		}
		StringBuilder made = new StringBuilder();
		String refused = null;
		int n = 0;
		String[] why = new String[1];
		for (long a : as) {
			for (long b : bs) {
				if (a == b) continue;
				AiFeudPair f = AiFeud.start(level, a, b, seconds, why);
				if (f == null) {
					refused = why[0];
					continue;
				}
				n++;
				made.append("\n  ").append(f.label());
			}
		}
		if (n == 0) {
			src.sendFailure(Component.literal("仇恨未建立：" + (refused == null ? "只有同一艘船" : refused)));
			return 0;
		}
		final String msg = "仇恨 " + seconds + " 秒，" + n + " 对：" + made + (refused == null ? "" : "\n  部分未建立：" + refused);
		src.sendSuccess(() -> Component.literal(msg), true);
		return n;
	}

	private static int list(CommandSourceStack src) {
		List<String> rows = AiFeud.describe(src.getServer());
		final String msg = rows.isEmpty() ? "当前没有仇恨" : "仇恨 " + rows.size() + " 对：\n  " + String.join("\n  ", rows);
		src.sendSuccess(() -> Component.literal(msg), false);
		return rows.size();
	}

	private static int clear(CommandSourceStack src) {
		int n = AiFeud.clear();
		src.sendSuccess(() -> Component.literal("已清除 " + n + " 对仇恨"), true);
		return n;
	}
}
