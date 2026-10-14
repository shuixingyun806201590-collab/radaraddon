package com.yourname.radaraddon.ai;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.deadlystrike.DsBundledAiSchematics;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.munition.runtime.MunitionSalvoOps;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 进游戏一键探针。OP：{@code /aiprobe}。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiProbeCommands {

	private AiProbeCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("aiprobe")
						.requires(s -> s.hasPermission(2))
						.executes(ctx -> help(ctx.getSource()))
						.then(Commands.literal("help").executes(ctx -> help(ctx.getSource())))
						.then(Commands.literal("dump").executes(ctx -> dump(ctx.getSource())))
						.then(Commands.literal("net").executes(ctx -> net(ctx.getSource())))
						.then(Commands.literal("smoke").executes(ctx -> spawnXgetl(ctx.getSource(), 180.0, "smoke")))
						.then(Commands.literal("xgetl").executes(ctx -> spawnXgetl(ctx.getSource(), 1200.0, "missile")))
						.then(Commands.literal("kit").executes(ctx -> kit(ctx.getSource())))
						.then(Commands.literal("g1").executes(ctx -> g1(ctx.getSource())))
						.then(Commands.literal("g2").executes(ctx -> g2(ctx.getSource())))
						.then(Commands.literal("g4").executes(ctx -> AiG4Probe.setup(ctx.getSource())))
						.then(Commands.literal("all").executes(ctx -> AiG4Probe.setup(ctx.getSource())))
						.then(Commands.literal("salvo")
								.then(Commands.argument("kind", IntegerArgumentType.integer(0, 5))
										.then(Commands.argument("count", IntegerArgumentType.integer(1, 80))
												.executes(ctx -> salvo(ctx.getSource(),
														IntegerArgumentType.getInteger(ctx, "kind"),
														IntegerArgumentType.getInteger(ctx, "count"))))))
		);
	}

	private static int help(CommandSourceStack src) {
		src.sendSuccess(() -> Component.literal(
				"/aiprobe smoke  前方180m刷xgetl（烟雾）\n"
						+ "/aiprobe xgetl  前方1200m刷xgetl（导弹，请站在自己船上）\n"
						+ "/aiprobe kit  刷全部内置CAI蓝图\n"
						+ "/aiprobe dump  打索敌探针\n"
						+ "/aiprobe net  主/ext协议\n"
						+ "/aiprobe g1  记弹药基线\n"
						+ "/aiprobe g2  记租约/强加载/飞行票\n"
						+ "/aiprobe g4  G4已过；仅19需开吊舱HUD泡10分钟\n"
						+ "/aiprobe salvo <kind> <1-80>  或 /radar_munition salvo"), false);
		return 1;
	}

	private static int net(CommandSourceStack src) {
		String line = "main=" + RadarAddonNetwork.protocol()
				+ " packets=" + RadarAddonNetwork.registeredPackets()
				+ " ext=" + ExtNetwork.protocol()
				+ " extPackets=" + ExtNetwork.registeredPackets();
		src.sendSuccess(() -> Component.literal(line), false);
		return 1;
	}

	private static int g1(CommandSourceStack src) {
		net(src);
		String line = MunitionRuntime.get(src.getLevel()).report();
		src.sendSuccess(() -> Component.literal(
				"G1基线。朝空地 /radar_munition salvo 1 50，落地后 /radar_munition status 再 /aiprobe g2"),
				false);
		src.sendSuccess(() -> Component.literal(line), false);
		return 1;
	}

	private static int g2(CommandSourceStack src) {
		ServerLevel level = src.getLevel();
		int[] fly = {0};
		try {
			WeaponFlightChunkSupport.forEachAlive(level, e -> fly[0]++);
		} catch (Throwable ignored) {
		}
		int forced = level.getForcedChunks().size();
		int lease = AmmoChunkLeases.active(level);
		int pend = AmmoChunkLeases.pending(level);
		long rej = AmmoChunkLeases.rejected(level);
		String line = "forced=" + forced + " flyTickets=" + fly[0]
				+ " lease=" + lease + "/" + pend + " rej=" + rej;
		src.sendSuccess(() -> Component.literal(line), false);
		return 1;
	}

	private static int dump(CommandSourceStack src) {
		ServerLevel level = src.getLevel();
		ServerPlayer player;
		try {
			player = src.getPlayerOrException();
		} catch (Throwable t) {
			src.sendFailure(Component.literal("需要玩家"));
			return 0;
		}
		long my = AiMissilePickDump.playerShip(level, player);
		String json = AiMissilePickDump.json(level, player.position(), my,
				AiMissileShip.MSL_MIN, AiMissileShip.MSL_MAX);
		src.sendSuccess(() -> Component.literal(json), false);
		return 1;
	}

	private static int spawnXgetl(CommandSourceStack src, double dist, String mode) {
		ServerPlayer player;
		try {
			player = src.getPlayerOrException();
		} catch (Throwable t) {
			src.sendFailure(Component.literal("需要玩家"));
			return 0;
		}
		ServerLevel level = src.getLevel();
		long my = AiMissilePickDump.playerShip(level, player);
		if ("missile".equals(mode) && my <= 0L) {
			src.sendFailure(Component.literal("导弹测试请站在自己船上，否则 pickBvr 没有敌船"));
			return 0;
		}
		Vec3 at = ahead(player, dist);
		cai(level, at, "default", "xgetl");
		src.sendSuccess(() -> Component.literal(
				"已 /cai spawn default xgetl 于 " + Math.round(dist) + "m  "
						+ ("smoke".equals(mode) ? "站水里等烟雾" : "留在船上等齐射")), true);
		return 1;
	}

	private static int kit(CommandSourceStack src) {
		ServerPlayer player;
		try {
			player = src.getPlayerOrException();
		} catch (Throwable t) {
			src.sendFailure(Component.literal("需要玩家"));
			return 0;
		}
		ServerLevel level = src.getLevel();
		int n = 0;
		for (String file : DsBundledAiSchematics.FILES) {
			String name = file.endsWith(".nbt") ? file.substring("default-".length(), file.length() - 4) : file;
			Vec3 at = ahead(player, 220.0 + n * 70.0);
			cai(level, at, "default", name);
			n++;
		}
		int spawned = n;
		src.sendSuccess(() -> Component.literal("已刷 " + spawned + " 份内置 CAI 蓝图（沿视线 70m 间隔）"), true);
		return spawned;
	}

	private static int salvo(CommandSourceStack src, int kind, int count) {
		ServerPlayer player;
		try {
			player = src.getPlayerOrException();
		} catch (Throwable t) {
			src.sendFailure(Component.literal("需要玩家"));
			return 0;
		}
		ServerLevel level = src.getLevel();
		MunitionRuntime.get(level).enabled(true);
		String msg = MunitionSalvoOps.fire(level, player, kind, count, 2.5);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static void cai(ServerLevel level, Vec3 pos, String ns, String name) {
		MinecraftServer server = level.getServer();
		if (server == null || name == null || name.isBlank()) {
			return;
		}
		try {
			CommandSourceStack at = server.createCommandSourceStack()
					.withLevel(level)
					.withPosition(pos)
					.withPermission(4)
					.withSuppressedOutput();
			server.getCommands().performPrefixedCommand(at, "cai spawn " + ns + " " + name);
		} catch (Throwable ignored) {
		}
	}

	private static Vec3 ahead(ServerPlayer player, double dist) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		if (flat.lengthSqr() < 1.0e-8) {
			flat = new Vec3(0.0, 0.0, 1.0);
		} else {
			flat = flat.normalize();
		}
		Vec3 feet = player.position();
		double y = Math.max(feet.y, player.level().getSeaLevel() + 8.0);
		return new Vec3(feet.x + flat.x * dist, y, feet.z + flat.z * dist);
	}
}
