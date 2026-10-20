package com.yourname.radaraddon.ops;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * OP {@code /flyspeed <倍数> [玩家]}、{@code /flyspeed reset [玩家]}、{@code /flyspeed}（查询）。
 * 改玩家能力里的飞行速度（原版默认 0.05）并同步客户端；随玩家存档保存，重进游戏仍有效。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlySpeedCommands {

	static final float DEFAULT = 0.05F;
	static final float MIN_MULT = 0.1F;
	static final float MAX_MULT = 10.0F;

	private FlySpeedCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("flyspeed")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> query(ctx.getSource(), ctx.getSource().getPlayerOrException()))
				.then(Commands.literal("reset")
						.executes(ctx -> set(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), 1.0F))
						.then(Commands.argument("targets", EntityArgument.players())
								.executes(ctx -> set(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), 1.0F))))
				.then(Commands.argument("multiplier", FloatArgumentType.floatArg(MIN_MULT, MAX_MULT))
						.executes(ctx -> set(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()),
								FloatArgumentType.getFloat(ctx, "multiplier")))
						.then(Commands.argument("targets", EntityArgument.players())
								.executes(ctx -> set(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"),
										FloatArgumentType.getFloat(ctx, "multiplier"))))));
	}

	private static int set(CommandSourceStack src, Collection<ServerPlayer> players, float mult) {
		float m = Math.max(MIN_MULT, Math.min(MAX_MULT, mult));
		for (ServerPlayer p : players) {
			p.getAbilities().setFlyingSpeed(DEFAULT * m);
			p.onUpdateAbilities();
		}
		String text = String.format(Locale.ROOT, "飞行速度已设为 %.1f 倍（%d 名玩家）", m, players.size());
		src.sendSuccess(() -> Component.literal(text), true);
		return players.size();
	}

	private static int query(CommandSourceStack src, ServerPlayer p) {
		float m = p.getAbilities().getFlyingSpeed() / DEFAULT;
		src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
				"当前飞行速度 %.1f 倍。用法：/flyspeed <%.1f~%.0f> [玩家]，/flyspeed reset [玩家]", m, MIN_MULT, MAX_MULT)), false);
		return 1;
	}
}
