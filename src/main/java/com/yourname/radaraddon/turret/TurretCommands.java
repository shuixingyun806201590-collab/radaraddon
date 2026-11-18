package com.yourname.radaraddon.turret;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-023 P1 test controls (the gun, the crew gunner and the AI come in P2 / P3): {@code /radar_turret} on the turret ring
 * the player looks at (8 blocks; on a ship the hit is in shipyard coordinates, VS2's Level.clip):
 * {@code status}; {@code yaw <deg> [deg/s]} (relative to the turret as built, clockwise seen from above); {@code stop};
 * {@code toggle} (activate / stow, as a right-click); P2: {@code pitch <deg> [deg/s]} (every gun trunnion of the turret,
 * up positive), {@code fire} (every gun: a big cannon one shot, an autocannon a short burst - {@link TurretTrunnionBlockEntity#fire()}). Operators only; writes as a hand ({@link TurretLease#HAND}).
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TurretCommands {
	private TurretCommands() {}

	@SubscribeEvent
	public static void onRegisterCommands(RegisterCommandsEvent event) {
		register(event.getDispatcher());
	}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("radar_turret").requires(s -> s.hasPermission(2))
				.then(Commands.literal("status").executes(TurretCommands::status))
				.then(Commands.literal("toggle").executes(c -> {
					ring(c).requestToggle(c.getSource().getPlayerOrException());
					return 1;
				}))
				.then(Commands.literal("stop").executes(c -> {
					ring(c).halt(TurretLease.HAND);
					return status(c);
				}))
				.then(Commands.literal("pitch")
						.then(Commands.argument("deg", DoubleArgumentType.doubleArg(-90.0, 90.0))
								.executes(c -> pitch(c, Double.NaN))
								.then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.5, TurretTrunnionBlockEntity.RATE_MAX))
										.executes(c -> pitch(c, DoubleArgumentType.getDouble(c, "speed"))))))
				.then(Commands.literal("fire").executes(c -> {
					int n = 0;
					for (TurretTrunnionBlockEntity t : ring(c).trunnions()) {
						if (t.fire()) n++;
					}
					int fired = n;
					c.getSource().sendSuccess(() -> Component.literal("guns fired: " + fired), false);
					return n;
				}))
				.then(Commands.literal("yaw")
						.then(Commands.argument("deg", DoubleArgumentType.doubleArg(-360.0, 360.0))
								.executes(c -> yaw(c, Double.NaN))
								.then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.5, TurretRingBlockEntity.SLEW_MAX))
										.executes(c -> yaw(c, DoubleArgumentType.getDouble(c, "speed")))))));
	}

	private static TurretRingBlockEntity ring(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(8.0));
		BlockHitResult hit = p.level().clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		if (hit.getType() == HitResult.Type.BLOCK && p.level().isLoaded(hit.getBlockPos())
				&& p.level().getBlockEntity(hit.getBlockPos()) instanceof TurretRingBlockEntity be) {
			return be;
		}
		throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Component.translatable("message.radaraddon.turret_ring.look")).create();
	}

	private static int yaw(CommandContext<CommandSourceStack> c, double speed) throws CommandSyntaxException {
		TurretRingBlockEntity be = ring(c);
		if (!be.command(TurretLease.HAND, DoubleArgumentType.getDouble(c, "deg"), speed)) {
			c.getSource().sendFailure(Component.translatable("message.radaraddon.turret_ring.not_active"));
			return 0;
		}
		return status(c);
	}

	private static int pitch(CommandContext<CommandSourceStack> c, double speed) throws CommandSyntaxException {
		TurretRingBlockEntity be = ring(c);
		int n = 0;
		for (TurretTrunnionBlockEntity t : be.trunnions()) {
			if (t.command(DoubleArgumentType.getDouble(c, "deg"), speed)) n++;
		}
		if (n == 0) {
			c.getSource().sendFailure(Component.translatable("message.radaraddon.turret_ring.no_gun"));
			return 0;
		}
		return status(c);
	}

	private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		TurretRingBlockEntity be = ring(c);
		String line = String.format(Locale.ROOT, "turret ring %s: %s, yaw %.1f -> %.1f%s, blocks lost %d", be.getBlockPos().toShortString(),
				be.active() ? (be.stowing() ? "stowing" : "active") : "stowed", be.yaw(), be.yawTarget(), be.turning() ? " (turning)" : "",
				be.lostBlocks());
		c.getSource().sendSuccess(() -> Component.literal(line), false);
		for (TurretTrunnionBlockEntity t : be.trunnions()) {
			String g = String.format(Locale.ROOT, "  trunnion %s: %s, elevation %.1f -> %.1f (%.0f..%.0f)", t.getBlockPos().toShortString(),
					t.running() ? "gun assembled" : "no gun", t.pitch(), t.pitchTarget(), t.pitchRange()[0], t.pitchRange()[1]);
			c.getSource().sendSuccess(() -> Component.literal(g), false);
		}
		return 1;
	}
}
