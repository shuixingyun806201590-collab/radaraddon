package com.yourname.radaraddon.deadlystrike;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Operator command. Refunding from here is the only workbench refund outside a failed payment call. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsPaymentAdmin {
	private DsPaymentAdmin() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("dsworkbench").requires(source -> source.hasPermission(2))
				.then(Commands.literal("payments")
						.then(Commands.literal("list").executes(ctx -> {
							ctx.getSource().sendSuccess(() -> Component.literal(list(ctx.getSource().getServer())), false);
							return 1;
						}))
						.then(Commands.literal("resolve")
								.then(Commands.argument("id", StringArgumentType.word())
										.then(Commands.literal("refund").executes(ctx -> act(ctx, "refund")))
										.then(Commands.literal("keep").executes(ctx -> act(ctx, "keep")))
										.then(Commands.literal("delete-ship").executes(ctx -> act(ctx, "delete-ship")))))));
	}

	private static int act(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx, String action) {
		String id = StringArgumentType.getString(ctx, "id");
		DsPaymentSavedData data = DsPaymentSavedData.get(ctx.getSource().getServer());
		ServerPlayer executor = ctx.getSource().getPlayer();
		DsPaymentTxn.Wallet wallet = null;
		String walletPlayer = null;
		String spawnPhase = "";
		if ("refund".equals(action) && executor != null) {
			DsPaymentRecord row = data.book.find(id);
			ServerPlayer owner = row == null ? null : online(ctx.getSource().getServer(), row.player);
			if (owner != null) {
				wallet = DsPaymentService.wallet(owner);
				walletPlayer = owner.getUUID().toString();
				spawnPhase = DsRtbExchange.spawnPhase(owner, id);
			}
		}
		String note = DsPaymentTxn.resolve(data.book, wallet, id, action, walletPlayer, spawnPhase);
		data.setDirty();
		ctx.getSource().sendSuccess(() -> Component.literal(note), true);
		return 1;
	}

	private static ServerPlayer online(net.minecraft.server.MinecraftServer server, String id) {
		if (server == null || id == null || id.isBlank()) return null;
		try {
			return server.getPlayerList().getPlayer(java.util.UUID.fromString(id));
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static String list(net.minecraft.server.MinecraftServer server) {
		StringBuilder out = new StringBuilder();
		for (DsPaymentRecord row : DsPaymentSavedData.get(server).book.all()) {
			if (out.length() > 0) out.append('\n');
			out.append(row.requestId).append(' ').append(row.phase).append(' ').append(row.price);
			if (out.length() > 1000) break;
		}
		return out.length() == 0 ? "没有支付记录" : out.toString();
	}
}
