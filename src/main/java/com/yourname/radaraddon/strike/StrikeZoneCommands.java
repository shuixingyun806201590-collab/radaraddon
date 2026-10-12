package com.yourname.radaraddon.strike;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /strikezone spawn} 立刻刷炸战区（OP）。{@code /strikezone hp} 设血量。顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StrikeZoneCommands {

	private StrikeZoneCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("strikezone")
						.executes(ctx -> status(ctx.getSource()))
						.then(Commands.literal("hp")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> hpStatus(ctx.getSource()))
								.then(Commands.literal("auto").executes(ctx -> hpAuto(ctx.getSource())))
								.then(Commands.argument("hp", IntegerArgumentType.integer(1, 100000))
										.executes(ctx -> hpSet(ctx.getSource(),
												IntegerArgumentType.getInteger(ctx, "hp")))))
						.then(Commands.literal("spawn")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> spawnAhead(ctx.getSource(), 0f))
								.then(Commands.literal("here")
										.executes(ctx -> spawnHere(ctx.getSource(), 0f))
										.then(Commands.argument("hp", IntegerArgumentType.integer(1, 100000))
												.executes(ctx -> spawnHere(ctx.getSource(),
														IntegerArgumentType.getInteger(ctx, "hp")))))
								.then(Commands.argument("x", DoubleArgumentType.doubleArg(-2.9e7, 2.9e7))
										.then(Commands.argument("z", DoubleArgumentType.doubleArg(-2.9e7, 2.9e7))
												.executes(ctx -> spawnAt(ctx.getSource(),
														DoubleArgumentType.getDouble(ctx, "x"),
														DoubleArgumentType.getDouble(ctx, "z"),
														0f))
												.then(Commands.argument("hp", IntegerArgumentType.integer(1, 100000))
														.executes(ctx -> spawnAt(ctx.getSource(),
																DoubleArgumentType.getDouble(ctx, "x"),
																DoubleArgumentType.getDouble(ctx, "z"),
																IntegerArgumentType.getInteger(ctx, "hp")))))))
		);
	}

	private static int status(CommandSourceStack src) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		src.sendSuccess(() -> Component.literal(StrikeZoneOps.statusLine(sl)), false);
		return 1;
	}

	private static int hpStatus(CommandSourceStack src) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		src.sendSuccess(() -> Component.literal(StrikeZoneOps.hpScaleLine(sl, StrikeZoneSavedData.get(sl))), false);
		return 1;
	}

	private static int hpSet(CommandSourceStack src, int hp) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		String msg = StrikeZoneOps.setHpOverride(sl, hp);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static int hpAuto(CommandSourceStack src) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		String msg = StrikeZoneOps.clearHpOverride(sl);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static int spawnAhead(CommandSourceStack src, float hp) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		ServerPlayer p = src.getPlayer();
		String msg = StrikeZoneOps.forceSpawnAhead(sl, p, hp);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static int spawnHere(CommandSourceStack src, float hp) {
		ServerLevel sl = overworld(src);
		ServerPlayer p = src.getPlayer();
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		if (p == null) {
			src.sendFailure(Component.literal("§c控制台请用 /strikezone spawn <x> <z> [hp]"));
			return 0;
		}
		String msg = StrikeZoneOps.forceSpawnNow(sl, p, p.getX(), p.getZ(), hp);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static int spawnAt(CommandSourceStack src, double x, double z, float hp) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		String msg = StrikeZoneOps.forceSpawnNow(sl, src.getPlayer(), x, z, hp);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static ServerLevel overworld(CommandSourceStack src) {
		if (src.getServer() == null) return null;
		return src.getServer().getLevel(Level.OVERWORLD);
	}
}
