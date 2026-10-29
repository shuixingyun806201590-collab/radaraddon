package com.yourname.radaraddon.ai.ground;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.core.GroundCores;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * OP（权限 2）{@code /radar_ai ground}（GV-1 实机验收用）：作用于离执行者最近（{@link #RANGE} m 内）的带 {@code ground_ai_core} 的车。
 * <ul>
 *   <li>{@code ground goto <x y z> [速度]}：开到该点停住（速度 m/s，默认 6；负 = 倒车开过去）；</li>
 *   <li>{@code ground stop}：刹停驻车；</li>
 *   <li>{@code ground status}：状态 / 车速 / 姿态 / 两侧指令 / 距停车点 / 脱困次数 / 主线程平均耗时。</li>
 * </ul>
 * 调试意图一直有效（指令自己当心跳源），上层（GV-2 / GV-4）一 {@code post} 就接管。不加任何刷物品类指令。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundCommands {
	/** 找车的最远距离 m。 */
	public static final double RANGE = 256.0;

	private GroundCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ai")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("ground")
						.then(Commands.literal("goto").then(Commands.argument("pos", Vec3Argument.vec3())
								.executes(c -> go(c.getSource(), Vec3Argument.getVec3(c, "pos"), 6.0))
								.then(Commands.argument("speed", DoubleArgumentType.doubleArg(-8.0, 15.0))
										.executes(c -> go(c.getSource(), Vec3Argument.getVec3(c, "pos"), DoubleArgumentType.getDouble(c, "speed"))))))
						.then(Commands.literal("stop").executes(c -> stop(c.getSource())))
						.then(Commands.literal("status").executes(c -> status(c.getSource())))));
	}

	private static void say(CommandSourceStack src, String msg) {
		src.sendSuccess(() -> Component.literal(msg), false);
	}

	/** 最近的车 {船 id, …, 距离}；没有就报错返回 null。 */
	private static double[] nearest(CommandSourceStack src) {
		double[] n = GroundCores.nearest(src.getLevel(), src.getPosition());
		if (n == null || n[4] > RANGE) {
			src.sendFailure(Component.literal(String.format(Locale.ROOT, "%.0f m 内没有带地面 AI 核心（ground_ai_core）的车", RANGE)));
			return null;
		}
		return n;
	}

	private static int go(CommandSourceStack src, Vec3 pos, double speed) {
		double[] n = nearest(src);
		if (n == null) return 0;
		long sid = (long) n[0];
		GroundPilots.debugOrder(sid, GroundDriveIntent.toPoint(pos.x, pos.z, speed), src.getLevel().getGameTime());
		say(src, String.format(Locale.ROOT, "船%d（%.0f m 外）开往 (%.1f, %.1f)，%s %.1f m/s", sid, n[4], pos.x, pos.z,
				speed < 0 ? "倒车" : "前进", Math.abs(speed)));
		return 1;
	}

	private static int stop(CommandSourceStack src) {
		double[] n = nearest(src);
		if (n == null) return 0;
		long sid = (long) n[0];
		GroundPilots.debugOrder(sid, GroundDriveIntent.STOP, src.getLevel().getGameTime());
		say(src, "船" + sid + " 刹停");
		return 1;
	}

	private static int status(CommandSourceStack src) {
		double[] n = nearest(src);
		if (n == null) return 0;
		long sid = (long) n[0];
		GroundPilot p = GroundPilots.pilot(sid);
		if (p == null) {
			say(src, "船" + sid + " 的核心还没跑过（车上没有车轮 / 履带，或物理还没开始）");
			return 1;
		}
		say(src, p.describe(src.getLevel().getGameTime()));
		return 1;
	}
}
