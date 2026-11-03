package com.yourname.radaraddon.ai.ground.gun;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankLayout;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * OP {@code /radar_gv3} (GV-3 acceptance; GV-4 / GV-5 replace it with the tactical layer and campaign spawning):
 * <ul>
 * <li>{@code spawn}: builds the T-72 blueprint 12 m in front of you, nose along your view (overworld only);</li>
 * <li>{@code adopt}: GV-9 — the nearest hull (32 m) with a CBC mount, e.g. one from {@code /cai spawn default T72}: assemble the mount
 * and hand the gun to GV-3 (drive it with {@code /radar_ai ground});</li>
 * <li>{@code layout}: GV-9 — lays the same blueprint out 12 m ahead as plain blocks with its glue (nose south, no ship), to check the
 * TAOV structure turret and save it with the {@code ai_schematic} block;</li>
 * <li>{@code target me|at <pos>|none}: the nearest GV-3 tank tracks you / a point / nothing;</li>
 * <li>{@code fire}: one round if the gate allows (else says why); {@code auto <on|off>}: fire whenever ready;</li>
 * <li>{@code status}: per tank — gate, aim error, range, time of flight, rounds, hull rate.</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundGunCommands {
	static final double SPAWN_AHEAD = 12.0;

	private GroundGunCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_gv3")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("spawn").executes(c -> spawn(c.getSource()))
						// GV-11: the same T-72 under the full ground AI (nav + gunnery + tactics + crew); red / blue fight each other
						.then(Commands.literal("tac").executes(c -> spawnTac(c.getSource(), 0, false)))
						.then(Commands.literal("red").executes(c -> spawnTac(c.getSource(), 1, false)))
						.then(Commands.literal("blue").executes(c -> spawnTac(c.getSource(), 2, false)))
						// GV-15: the IFV (heavy RCWS: autocannon + anti-tank missiles), same teams
						.then(Commands.literal("ifv").executes(c -> spawnTac(c.getSource(), 0, true))
								.then(Commands.literal("tac").executes(c -> spawnTac(c.getSource(), 0, true)))
								.then(Commands.literal("red").executes(c -> spawnTac(c.getSource(), 1, true)))
								.then(Commands.literal("blue").executes(c -> spawnTac(c.getSource(), 2, true)))
								// GV-10: the ACV-style 6x6 on CT-1 medium tires, driven as a car
								.then(Commands.literal("wheeled").executes(c -> spawnTac(c.getSource(), 0, true, true))
										.then(Commands.literal("tac").executes(c -> spawnTac(c.getSource(), 0, true, true)))
										.then(Commands.literal("red").executes(c -> spawnTac(c.getSource(), 1, true, true)))
										.then(Commands.literal("blue").executes(c -> spawnTac(c.getSource(), 2, true, true))))))
				.then(Commands.literal("tac")
						.then(Commands.literal("status").executes(c -> tacStatus(c.getSource())))
						.then(Commands.literal("clear").executes(c -> tacClear(c.getSource()))))
				.then(Commands.literal("layout").executes(c -> layout(c.getSource())))
				.then(Commands.literal("adopt").executes(c -> adopt(c.getSource())))
				.then(Commands.literal("target")
						.then(Commands.literal("me").executes(c -> targetMe(c.getSource())))
						.then(Commands.literal("none").executes(c -> targetNone(c.getSource())))
						.then(Commands.literal("at").then(Commands.argument("pos", Vec3Argument.vec3())
								.executes(c -> targetAt(c.getSource(), Vec3Argument.getVec3(c, "pos"))))))
				.then(Commands.literal("fire").executes(c -> fire(c.getSource())))
				.then(Commands.literal("auto").then(Commands.argument("on", BoolArgumentType.bool())
						.executes(c -> auto(c.getSource(), BoolArgumentType.getBool(c, "on")))))
				.then(Commands.literal("status").executes(c -> status(c.getSource()))));
	}

	private static void say(CommandSourceStack src, String msg) {
		src.sendSuccess(() -> Component.literal(msg), false);
	}

	private static int spawn(CommandSourceStack src) {
		Entity e = src.getEntity();
		ServerLevel level = src.getLevel();
		if (e == null) {
			src.sendFailure(Component.literal("要由玩家执行"));
			return 0;
		}
		float yaw = e.getYRot();
		Vec3 look = Vec3.directionFromRotation(0.0F, yaw);
		Vec3 at = e.position().add(look.scale(SPAWN_AHEAD));
		double heading = Math.round(yaw / 90.0) * 90.0;
		GroundTankBuild b = GroundTankSpawner.request(level, "t72", new Vec3(Math.floor(at.x) + 0.5, Math.floor(e.getY()),
				Math.floor(at.z) + 0.5), heading);
		if (b == null) {
			src.sendFailure(Component.literal("没开始：蓝图读不到或同时在造的太多"));
			return 0;
		}
		say(src, "GV-3：在前方 " + (int) SPAWN_AHEAD + " 格造 T-72（车头 " + (int) heading + "°），结果看日志 [GV-3] 或 /radar_gv3 status");
		return 1;
	}

	private static int spawnTac(CommandSourceStack src, int team, boolean ifv) {
		return spawnTac(src, team, ifv, false);
	}

	private static int spawnTac(CommandSourceStack src, int team, boolean ifv, boolean wheeled) {
		Entity e = src.getEntity();
		ServerLevel level = src.getLevel();
		if (e == null) {
			src.sendFailure(Component.literal("要由玩家执行"));
			return 0;
		}
		float yaw = e.getYRot();
		Vec3 at = e.position().add(Vec3.directionFromRotation(0.0F, yaw).scale(SPAWN_AHEAD));
		double heading = Math.round(yaw / 90.0) * 90.0;
		String why = com.yourname.radaraddon.ai.ground.GroundTacTest.spawn(level, new Vec3(Math.floor(at.x) + 0.5, Math.floor(e.getY()), Math.floor(at.z) + 0.5), heading, team,
				ifv, wheeled);
		if (why != null) {
			src.sendFailure(Component.literal("没开始：" + why));
			return 0;
		}
		String who = team == 1 ? "红队（打蓝队和玩家）" : team == 2 ? "蓝队（打红队和玩家）" : "打 700 m 内的生存模式玩家";
		say(src, "GV-11：前方 " + (int) SPAWN_AHEAD + " 格造" + (wheeled ? "轮式步战车（ACV 式 6×6、中号轮胎，按汽车开：前轮转向、不原地转；重型机炮遥控武器站）"
				: ifv ? "步战车（重型机炮遥控武器站：机炮 + 反坦克导弹）" : " T-72") + "，挂完整地面 AI，" + who
				+ "。创造 / 旁观模式不会被打（战役 engage_creative 可改）。看 /radar_gv3 tac status、日志 [GV-11]");
		return 1;
	}

	private static int tacStatus(CommandSourceStack src) {
		for (String line : com.yourname.radaraddon.ai.ground.GroundTacTest.status()) say(src, line);
		return 1;
	}

	private static int tacClear(CommandSourceStack src) {
		say(src, "GV-11：放开 " + com.yourname.radaraddon.ai.ground.GroundTacTest.clear() + " 辆测试坦克的 AI（车体留在原地）");
		return 1;
	}

	private static int adopt(CommandSourceStack src) {
		ServerLevel level = src.getLevel();
		String why = GroundTankAdopt.adopt(level, src.getPosition(), 32.0);
		if (why.startsWith("!")) {
			src.sendFailure(Component.literal(why.substring(1)));
			return 0;
		}
		say(src, why);
		return 1;
	}

	private static int layout(CommandSourceStack src) {
		Entity e = src.getEntity();
		ServerLevel level = src.getLevel();
		if (e == null) {
			src.sendFailure(Component.literal("要由玩家执行"));
			return 0;
		}
		GroundBlueprint bp = GroundTankSpawner.blueprint(level, "t72");
		if (bp == null) {
			src.sendFailure(Component.literal("蓝图读不到"));
			return 0;
		}
		Vec3 at = e.position().add(Vec3.directionFromRotation(0.0F, e.getYRot()).scale(SPAWN_AHEAD));
		String why = GroundTankLayout.place(level, bp, new Vec3(Math.floor(at.x) + 0.5, Math.floor(e.getY()), Math.floor(at.z) + 0.5));
		if (why != null) {
			src.sendFailure(Component.literal("没摆：" + why));
			return 0;
		}
		say(src, "GV-9：前方 " + (int) SPAWN_AHEAD + " 格摆好 T-72（车头朝南，带胶）。检查炮座 / cannon_companion / 炮后，右键车尾左侧 ai_schematic 存蓝图，把 ai_schematics 下的 .nbt 发回");
		return 1;
	}

	@Nullable
	private static GroundGunEntry nearest(CommandSourceStack src) {
		Vec3 me = src.getPosition();
		GroundGunEntry best = null;
		double bd = Double.MAX_VALUE;
		for (GroundGunEntry e : GroundGunRegistry.all()) {
			double[] p = e.mount.alive() ? e.mount.shipWorld() : null;
			if (p == null || e.level != src.getLevel()) {
				continue;
			}
			double d = me.distanceToSqr(p[0], p[1], p[2]);
			if (d < bd) {
				bd = d;
				best = e;
			}
		}
		if (best == null) {
			src.sendFailure(Component.literal("附近没有 GV-3 坦克（/radar_gv3 spawn）"));
		}
		return best;
	}

	private static int targetMe(CommandSourceStack src) {
		GroundGunEntry e = nearest(src);
		if (e == null || src.getEntity() == null) {
			return 0;
		}
		e.targetEntity = src.getEntity().getUUID();
		e.targetPoint = null;
		say(src, "坦克 " + e.shipId() + " 瞄准你");
		return 1;
	}

	private static int targetAt(CommandSourceStack src, Vec3 p) {
		GroundGunEntry e = nearest(src);
		if (e == null) {
			return 0;
		}
		e.targetEntity = null;
		e.targetPoint = new double[] {p.x, p.y, p.z};
		say(src, "坦克 " + e.shipId() + " 瞄准 " + String.format("%.1f %.1f %.1f", p.x, p.y, p.z));
		return 1;
	}

	private static int targetNone(CommandSourceStack src) {
		GroundGunEntry e = nearest(src);
		if (e == null) {
			return 0;
		}
		e.targetEntity = null;
		e.targetPoint = null;
		e.autoFire = false;
		say(src, "坦克 " + e.shipId() + " 炮塔回正");
		return 1;
	}

	private static int fire(CommandSourceStack src) {
		GroundGunEntry e = nearest(src);
		if (e == null) {
			return 0;
		}
		boolean shot = e.gunnery.fire();
		say(src, shot ? "开火（剩 " + e.gunnery.ammo() + " 发）" : "没开火：" + e.gunnery.blockReason());
		return shot ? 1 : 0;
	}

	private static int auto(CommandSourceStack src, boolean on) {
		GroundGunEntry e = nearest(src);
		if (e == null) {
			return 0;
		}
		e.autoFire = on;
		say(src, "坦克 " + e.shipId() + " 自动开火 " + (on ? "开" : "关"));
		return 1;
	}

	private static int status(CommandSourceStack src) {
		int n = 0;
		for (GroundGunEntry e : GroundGunRegistry.all()) {
			GroundGunnery g = e.gunnery;
			say(src, String.format("坦克 %d：%s，误差 %.3f°（门 %.3f°），距离 %.0f m，飞行 %.2f s，弹 %d，膛 %d，车体角速度 %.1f°/s%s",
					e.shipId(), g.blockReason(), g.aimError(), g.errLimit(), g.range(), g.timeOfFlight(), g.ammo(),
					e.mount.bore(), g.hullRateDps(), e.autoFire ? "，自动开火" : ""));
			n++;
		}
		if (n == 0) {
			say(src, "没有 GV-3 坦克");
		}
		return n;
	}
}
