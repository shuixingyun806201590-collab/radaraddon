package com.yourname.radaraddon.airc.game;

import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** AIRC-3: drives the air chambers of the server's worlds, and the command that shows them (/radar_airc, operators). */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AircServerEvents {
	private static boolean failed;

	private AircServerEvents() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (failed || e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
		try {
			AircWorld.of(level).tick(level);
		} catch (Throwable t) {
			failed = true;
			RadarAddonMod.LOGGER.error("[AIRC] server tick failed; air chambers are off until the server restarts", t);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel level) AircWorld.drop(level);
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		AircWorld.dropAll();
		AircJobs.shutdown();
		failed = false;
	}

	@SubscribeEvent
	public static void onCommands(RegisterCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_airc").requires(s -> s.hasPermission(2)).executes(AircServerEvents::status));
	}

	private static int status(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		ServerLevel level = src.getLevel();
		AircWorld w = AircWorld.peek(level);
		if (!AircConfig.enabled()) src.sendSuccess(() -> Component.literal("[AIRC] switched off in " + AircConfig.FILE), false);
		else if (w == null) src.sendSuccess(() -> Component.literal("[AIRC] nothing in this world yet"), false);
		else for (String line : w.report()) src.sendSuccess(() -> Component.literal("[AIRC] " + line), false);
		return 1;
	}
}
