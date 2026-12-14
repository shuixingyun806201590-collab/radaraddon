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
 *   <li>{@code ground goto <x y z> [速度]}：开到该点停住（速度 m/s，默认普通路段 6、公路自动提速）；GV-9 起前进走 GV-2 寻路（{@link GroundNavGoto}，挑缓坡、绕障碍、堵了重规划），负速度 = 倒车直线开过去；</li>
 *   <li>{@code ground stop}：刹停驻车；</li>
 *   <li>{@code ground status}：状态 / 车速 / 姿态 / 两侧指令 / 距停车点 / 脱困次数 / 主线程平均耗时；战役坦克另加 GV-4 战术行与所在排；</li>
 *   <li>GV-5 战役坦克（作用于离执行者最近的排，虚拟的也算）：{@code ground campaign} 总览（实体 / 建造 / 虚拟数、每车 ms/tick、射线 / tick）、
 *       {@code ground platoon} 排与各车状态、{@code ground spawn} 立刻实体化该排（仍受 8 车上限）、{@code ground clear} 所有实体排回虚拟
 *       （不算击杀、不留残骸）、{@code ground reset_stats} 清零计时（spark 实测前用）。</li>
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
								.executes(c -> go(c.getSource(), Vec3Argument.getVec3(c, "pos"), 6.0, true))
								.then(Commands.argument("speed", DoubleArgumentType.doubleArg(-8.0, 15.0))
										.executes(c -> go(c.getSource(), Vec3Argument.getVec3(c, "pos"), DoubleArgumentType.getDouble(c, "speed"), false)))))
						.then(Commands.literal("stop").executes(c -> stop(c.getSource())))
						.then(Commands.literal("status").executes(c -> status(c.getSource())))
						.then(Commands.literal("campaign").executes(c -> campaign(c.getSource())))
						.then(Commands.literal("platoon").executes(c -> platoon(c.getSource())))
						.then(Commands.literal("spawn").executes(c -> spawn(c.getSource())))
						.then(Commands.literal("clear").executes(c -> clear(c.getSource())))
						.then(Commands.literal("reset_stats").executes(c -> resetStats(c.getSource())))));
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

	private static int go(CommandSourceStack src, Vec3 pos, double speed, boolean travel) {
		double[] n = nearest(src);
		if (n == null) return 0;
		long sid = (long) n[0];
		if (speed > 0) {
			// GV-9：前进走 GV-2 寻路（坡度 / 台阶 / 水 / 障碍代价，堵了重规划），同战役坦克
			String why = travel ? GroundNavGoto.travel(src.getLevel(),sid,pos.x,pos.z,speed)
                    : GroundNavGoto.start(src.getLevel(), sid, pos.x, pos.z, speed);
			if (why == null) {
				say(src, String.format(Locale.ROOT, "船%d（%.0f m 外）寻路开往 (%.1f, %.1f)，"+(travel?"公路自动提速，普通路段":"最高 ")+"%.1f m/s；/radar_ai ground status 看路线", sid, n[4], pos.x, pos.z, speed));
				return 1;
			}
			src.sendFailure(Component.literal("寻路没开始（" + why + "），改直线开"));
		}
		GroundNavGoto.stop(sid);
		GroundPilots.debugOrder(sid, GroundDriveIntent.toPoint(pos.x, pos.z, speed), src.getLevel().getGameTime());
		say(src, String.format(Locale.ROOT, "船%d（%.0f m 外）直线开往 (%.1f, %.1f)，%s %.1f m/s", sid, n[4], pos.x, pos.z,
				speed < 0 ? "倒车" : "前进", Math.abs(speed)));
		return 1;
	}

	private static int stop(CommandSourceStack src) {
		double[] n = nearest(src);
		if (n == null) return 0;
		long sid = (long) n[0];
		GroundNavGoto.stop(sid);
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
		String nav = GroundNavGoto.describe(sid);
		if (nav != null) say(src, nav);
		com.yourname.radaraddon.campaign.CampaignGroundTank rt = com.yourname.radaraddon.campaign.CampaignGroundTanks.byShip(sid);
		if (rt != null) {
			say(src, com.yourname.radaraddon.campaign.CampaignGroundTanks.tankStatus(rt));
			com.yourname.radaraddon.campaign.CampaignGroundPlatoon pl = com.yourname.radaraddon.campaign.CampaignGroundTanks.platoonOf(rt);
			if (pl != null) say(src, com.yourname.radaraddon.campaign.CampaignGroundTanks.platoonStatus(pl));
		}
		return 1;
	}

	/** GV-5：战役坦克总览。 */
	private static int campaign(CommandSourceStack src) {
		say(src, com.yourname.radaraddon.campaign.CampaignGroundTanks.summary(src.getLevel()));
		return 1;
	}

	@org.jetbrains.annotations.Nullable
	private static com.yourname.radaraddon.campaign.CampaignGroundPlatoon nearestPlatoon(CommandSourceStack src) {
		Vec3 at = src.getPosition();
		com.yourname.radaraddon.campaign.CampaignGroundPlatoon p = com.yourname.radaraddon.campaign.CampaignGroundTanks.nearestPlatoon(src.getLevel(), at.x, at.z);
		if (p == null) src.sendFailure(Component.literal("没有战役坦克排（战役未开、不在主世界，或 ground_ai=0）"));
		return p;
	}

	/** GV-5：最近一排与各车状态。 */
	private static int platoon(CommandSourceStack src) {
		com.yourname.radaraddon.campaign.CampaignGroundPlatoon p = nearestPlatoon(src);
		if (p == null) return 0;
		say(src, com.yourname.radaraddon.campaign.CampaignGroundTanks.platoonStatus(p));
		for (com.yourname.radaraddon.campaign.CampaignGroundTank rt : p.members) say(src, "  " + com.yourname.radaraddon.campaign.CampaignGroundTanks.tankStatus(rt));
		return 1;
	}

	/** GV-5：立刻实体化最近一排。 */
	private static int spawn(CommandSourceStack src) {
		com.yourname.radaraddon.campaign.CampaignGroundPlatoon p = nearestPlatoon(src);
		if (p == null) return 0;
		say(src, com.yourname.radaraddon.campaign.CampaignGroundTanks.spawn(src.getLevel(), p));
		return 1;
	}

	/** GV-5：所有实体排回虚拟。 */
	private static int clear(CommandSourceStack src) {
		int n = com.yourname.radaraddon.campaign.CampaignGroundTanks.clearAll(src.getLevel());
		say(src, n + " 个排回到虚拟（车体删除，单位保留）");
		return 1;
	}

	private static int resetStats(CommandSourceStack src) {
		com.yourname.radaraddon.campaign.CampaignGroundTanks.resetStats();
		say(src, "地面 AI 坦克计时已清零");
		return 1;
	}
}
