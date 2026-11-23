package com.yourname.radaraddon.airc.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airc.game.AircConfig;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * AIRC-VIS-1: /radar_airc mask [off|depth], on the client, until it restarts: how the sea's surface is kept out of dry cabins
 * under a shader pack (see AircConfig.maskWithShaders). The rest of /radar_airc (here, drain, the bare command) is the
 * server's: Forge hands a command the client's tree does not know on to the server.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AircClientCommands {
	private AircClientCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterClientCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_airc").then(Commands.literal("mask").executes(AircClientCommands::show)
				.then(Commands.literal("off").executes(c -> set(c, "off"))).then(Commands.literal("depth").executes(c -> set(c, "depth")))
				// AIRC-VIS-1 A2, a trial: the mask's distance off the sea under a shader pack, until the game restarts
				.then(Commands.literal("offset").then(Commands.argument("blocks", DoubleArgumentType.doubleArg(0.0, 1.0)).executes(c -> {
					AircWaterRender.shaderOffset = DoubleArgumentType.getDouble(c, "blocks");
					return show(c);
				})))));
	}

	private static int set(CommandContext<CommandSourceStack> c, String mode) {
		AircConfig.setMaskWithShaders(mode);
		return show(c);
	}

	private static int show(CommandContext<CommandSourceStack> c) {
		String mode = AircConfig.maskWithShadersMode();
		boolean pack = ShaderPipelineCompat.packInUse();
		c.getSource().sendSuccess(() -> Component.literal("[AIRC] maskWithShaders = " + mode + " (shader pack " + (pack ? "on" : "off") + "; offset under a pack " + AircWaterRender.shaderOffset + "; until the game restarts, the file keeps its own value)"), false);
		return 1;
	}
}
