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

	static {
		// a hull that goes back to TAOV's AI pool gives its id to the next AI: the water kept under the id goes with it
		com.yourname.radaraddon.vs2.VsPhysics.onShipPooled(AircWorld::shipPooled);
	}

	private AircServerEvents() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (failed || e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
		try {
			AircWorld.of(level).tick(level);
		} catch (Throwable t) {
			failed = true;
			// nothing stale is left for the entity hooks to read
			AircWorld.dropAll();
			RadarAddonMod.LOGGER.error("[AIRC] server tick failed; air chambers are off until the server restarts", t);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel level) AircWorld.drop(level);
	}

	/**
	 * The world's water still lies where a ship's dry cabin is, and the game would let fish and the drowned spawn in it. Nothing
	 * spawns by itself at a place a chamber keeps dry.
	 */
	@SubscribeEvent
	public static void onSpawnPlace(net.minecraftforge.event.entity.living.MobSpawnEvent.PositionCheck e) {
		try {
			if (failed || e.getSpawnType() != net.minecraft.world.entity.MobSpawnType.NATURAL || !(e.getLevel() instanceof ServerLevel level)) return;
			double surface = AircDry.surfaceAt(level, e.getX(), e.getY() + 0.5, e.getZ());
			if (!Double.isNaN(surface) && e.getY() + 0.5 >= surface && wet(level, net.minecraft.core.BlockPos.containing(e.getX(), e.getY(), e.getZ()))) {
				e.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
			}
		} catch (Throwable ignored) {
			// spawning goes on as the game would have it
		}
	}

	/** Is there a fluid at this block, if its chunk is loaded (a spawn check must not load one)? */
	private static boolean wet(ServerLevel level, net.minecraft.core.BlockPos pos) {
		net.minecraft.world.level.block.state.BlockState state = com.yourname.radaraddon.world.LoadedBlocks.state(level, pos);
		return state != null && !state.getFluidState().isEmpty();
	}

	/** Before the worlds are saved for the last time: what the ships hold is written down. */
	@SubscribeEvent
	public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent e) {
		try {
			for (ServerLevel level : e.getServer().getAllLevels()) {
				AircWorld w = AircWorld.peek(level);
				if (w != null) w.flush(level);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[AIRC] writing down the ships' water failed", t);
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		AircWorld.dropAll();
		AircJobs.shutdown();
		failed = false;
	}

	@SubscribeEvent
	public static void onCommands(RegisterCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_airc").requires(s -> s.hasPermission(2)).executes(AircServerEvents::status)
				.then(Commands.literal("drain").executes(AircServerEvents::drain)).then(Commands.literal("here").executes(AircServerEvents::here)));
	}

	/**
	 * /radar_airc here: what the chambers make of the place the player stands at (feet and eyes) and of the block looked at
	 * (the point just in front of it and the point just inside it). For telling what is wrong where something looks wrong.
	 */
	private static int here(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		AircWorld w = AircWorld.peek(src.getLevel());
		net.minecraft.world.entity.Entity e = src.getEntity();
		if (w == null || e == null) {
			src.sendSuccess(() -> Component.literal("[AIRC] nothing here"), false);
			return 0;
		}
		String feet = w.describe(e.getX(), e.getY() + 0.1, e.getZ()), eyes = w.describe(e.getX(), e.getEyeY(), e.getZ());
		src.sendSuccess(() -> Component.literal("[AIRC] feet: " + feet), false);
		src.sendSuccess(() -> Component.literal("[AIRC] eyes: " + eyes), false);
		net.minecraft.world.phys.HitResult hit = e.pick(8.0, 1.0f, false);
		if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			net.minecraft.world.phys.Vec3 at = hit.getLocation(), look = e.getLookAngle();
			if (hit instanceof net.minecraft.world.phys.BlockHitResult bh) {
				// which block it is and whether it holds water by the rule: what is needed to tell why a plate leaks
				net.minecraft.world.level.block.state.BlockState state = src.getLevel().getBlockState(bh.getBlockPos());
				String what = state.toString() + (new AircWatertight().solid(state) ? ": holds water" : ": does NOT hold water (taken for an opening)");
				src.sendSuccess(() -> Component.literal("[AIRC] the block: " + what), false);
			}
			String before = w.describe(at.x - look.x * 0.1, at.y - look.y * 0.1, at.z - look.z * 0.1), inside = w.describe(at.x + look.x * 0.1, at.y + look.y * 0.1, at.z + look.z * 0.1);
			src.sendSuccess(() -> Component.literal("[AIRC] in front of what you look at: " + before), false);
			src.sendSuccess(() -> Component.literal("[AIRC] just inside it: " + inside), false);
		}
		return 1;
	}

	/** /radar_airc drain: the ships of this world are emptied of their water (for trying things out, and for a ship beyond saving). */
	private static int drain(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		AircWorld w = AircWorld.peek(src.getLevel());
		int n = w == null ? 0 : w.drain();
		src.sendSuccess(() -> Component.literal("[AIRC] " + n + " ships emptied of their water"), true);
		return n;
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
