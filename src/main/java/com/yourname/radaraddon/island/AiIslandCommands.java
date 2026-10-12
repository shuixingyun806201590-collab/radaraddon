package com.yourname.radaraddon.island;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.AiIslandSnapshotPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiIslandCommands {

	private AiIslandCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("aiisland")
						.requires(s -> s.hasPermission(AiIslandOps.PERM))
						.executes(ctx -> openCmd(ctx.getSource(), false))
						.then(Commands.literal("near").executes(ctx -> openCmd(ctx.getSource(), true)))
						.then(Commands.literal("list").executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							ctx.getSource().sendSuccess(() -> Component.literal(AiIslandOps.listNear(p)), false);
							return 1;
						}))
		);
	}

	private static int openCmd(CommandSourceStack src, boolean near) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = src.getPlayerOrException();
		String err = openFor(player, near);
		if (err != null) {
			src.sendFailure(Component.literal(err));
			return 0;
		}
		src.sendSuccess(() -> Component.literal("§a打开岛屿编辑器"), false);
		return 1;
	}

	/** @return 错误信息，成功为 null */
	public static String openFor(ServerPlayer player, boolean allowAffectRange) {
		if (player == null || !AiIslandOps.isOp(player)) return "§c需要 OP";
		try {
			var hitOpt = AiIslandOps.islandAt(player.serverLevel(), player.blockPosition());
			if (hitOpt.isEmpty()) return "§c这里没有 TAOV 岛屿（先 /aiisland list）";
			AiIslandOps.Hit hit = hitOpt.get();
			if (hit.dist >= hit.range && !allowAffectRange) {
				return "§c你不在这座岛范围内（d=" + hit.dist + " range=" + hit.range
						+ "）。快捷键会用影响圈；命令请 /aiisland near";
			}
			if (hit.dist >= 2500) {
				return "§c离最近岛屿太远（d=" + hit.dist + "）";
			}
			return sync(player, hit.key, true);
		} catch (Throwable t) {
			return "§cTAOV 岛屿 API 不可用: " + t.getClass().getSimpleName() + ": " + t.getMessage();
		}
	}

	public static String sync(ServerPlayer player, long key, boolean open) {
		try {
			if (AiIslandOps.getHit(player.serverLevel(), key) == null) return "§c找不到岛屿";
			RadarAddonNetwork.INSTANCE.send(
					PacketDistributor.PLAYER.with(() -> player),
					new AiIslandSnapshotPacket(open, AiIslandOps.snapshot(player, key)));
			return null;
		} catch (Throwable t) {
			return "§c同步失败: " + t.getClass().getSimpleName() + ": " + t.getMessage();
		}
	}
}
