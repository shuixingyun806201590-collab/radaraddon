package com.yourname.radaraddon.limb;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-1 test controls (controls are not decided yet, user 11-16): {@code /radar_limb} on the limb base the player looks
 * at (8 blocks; on a ship the hit is in shipyard coordinates, VS2's Level.clip):
 * <ul>
 *   <li>{@code joints} - every joint's pitch / yaw value and target;</li>
 *   <li>{@code joint <j> <pitch> [yaw]} - one joint (0 = the one nearest the base), degrees;</li>
 *   <li>{@code all <pitch> [yaw]} - every joint;</li>
 *   <li>{@code speed <deg/s>} - every joint's speed.</li>
 *   <li>LIMB-3 test walker, every leg on the looked-at base's VS ship ({@link LimbWalk}): {@code stand},
 *       {@code walk <m/s> [trot|crawl]} (toward where the looked-at base faces), {@code stop}, {@code relax} (lie down,
 *       feet off), {@code legs} (each leg's gait and load).</li>
 *   <li>R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」): {@code pitch <deg>} (the body's pitch, + nose up, held; 0 =
 *       level; the nose: the walking direction, standing the looked-at base's facing), {@code rock down [deg]} (前俯后仰:
 *       nose down, then up, then back), {@code rock up [deg]} (前仰后俯), {@code jump [rise]} (from standing; the body
 *       rises that many blocks above its stand).</li>
 * </ul>
 * Operators only. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class LimbCommands {
	private LimbCommands() {}

	@SubscribeEvent
	public static void onRegisterCommands(RegisterCommandsEvent event) {
		register(event.getDispatcher());
	}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("walker")
				.then(Commands.literal("inspect").executes(c -> LimbPilot.order(c.getSource().getPlayerOrException(),"inspect",null)))
				.then(Commands.literal("halt").executes(c -> LimbPilot.order(c.getSource().getPlayerOrException(),"halt",null)))
				.then(Commands.literal("follow").executes(c -> LimbPilot.order(c.getSource().getPlayerOrException(),"follow",null)))
				.then(Commands.literal("goto").then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
						.then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).executes(c -> {
							var p = c.getSource().getPlayerOrException();
							return LimbPilot.order(p,"goto",new net.minecraft.world.phys.Vec3(c.getArgument("x",Integer.class),p.getY(),c.getArgument("z",Integer.class)));
						})))));
		d.register(Commands.literal("radar_limb").requires(s -> s.hasPermission(2))
				.then(Commands.literal("joints").executes(LimbCommands::joints))
                .then(Commands.literal("stalker")
                        .then(Commands.literal("hostile").executes(c -> stalker(c,"hostile")))
                        .then(Commands.literal("friendly").executes(c -> stalker(c,"friendly")))
                        .then(Commands.literal("status").executes(c -> stalker(c,"status")))
                        .then(Commands.literal("off").executes(c -> stalker(c,"off"))))
                .then(Commands.literal("mountYawDeg")
                        .executes(c -> mountYaw(c, null))
                        .then(Commands.argument("degrees", DoubleArgumentType.doubleArg(-180, 180))
                                .executes(c -> mountYaw(c, (float) DoubleArgumentType.getDouble(c, "degrees")))))
				.then(Commands.literal("joint")
						.then(Commands.argument("j", IntegerArgumentType.integer(0, LimbChain.MAX_JOINTS - 1))
								.then(Commands.argument("pitch", DoubleArgumentType.doubleArg(-180.0, 180.0))
										.executes(c -> joint(c, Double.NaN))
										.then(Commands.argument("yaw", DoubleArgumentType.doubleArg(-180.0, 180.0))
												.executes(c -> joint(c, DoubleArgumentType.getDouble(c, "yaw")))))))
				.then(Commands.literal("all")
						.then(Commands.argument("pitch", DoubleArgumentType.doubleArg(-180.0, 180.0))
								.executes(c -> all(c, Double.NaN))
								.then(Commands.argument("yaw", DoubleArgumentType.doubleArg(-180.0, 180.0))
										.executes(c -> all(c, DoubleArgumentType.getDouble(c, "yaw"))))))
				.then(Commands.literal("speed")
						.then(Commands.argument("dps", DoubleArgumentType.doubleArg(0.0, 360.0)).executes(LimbCommands::speed)))
				.then(Commands.literal("stand").executes(c -> walker(c, "stand")))
				.then(Commands.literal("stop").executes(c -> walker(c, "stop")))
				.then(Commands.literal("relax").executes(c -> walker(c, "relax")))
				.then(Commands.literal("legs").executes(c -> walker(c, "legs")))
				.then(Commands.literal("core")
						.then(Commands.literal("new").executes(c -> core(c, true)))
						.then(Commands.literal("old").executes(c -> core(c, false))))
				// LIMB-10: a tentacle (the looked-at base): aim its claw at a point, back to its built pose, open / close the claw
				.then(Commands.literal("tentacle")
						.then(Commands.literal("aim").then(Commands.argument("at", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3())
								.executes(c -> tentacle(c, "aim"))))
						.then(Commands.literal("rest").executes(c -> tentacle(c, "rest")))
						.then(Commands.literal("open").executes(c -> tentacle(c, "open")))
						.then(Commands.literal("close").executes(c -> tentacle(c, "close"))))
				.then(Commands.literal("pitch")
						.then(Commands.argument("deg", DoubleArgumentType.doubleArg(-90.0, 90.0)).executes(c -> walker(c, "pitch"))))
				.then(Commands.literal("rock")
						.then(Commands.literal("down").executes(c -> rock(c, LimbPose.ROCK_DOWN, LimbPose.ROCK_DEFAULT))
								.then(Commands.argument("deg", DoubleArgumentType.doubleArg(1.0, 90.0))
										.executes(c -> rock(c, LimbPose.ROCK_DOWN, DoubleArgumentType.getDouble(c, "deg")))))
						.then(Commands.literal("up").executes(c -> rock(c, LimbPose.ROCK_UP, LimbPose.ROCK_DEFAULT))
								.then(Commands.argument("deg", DoubleArgumentType.doubleArg(1.0, 90.0))
										.executes(c -> rock(c, LimbPose.ROCK_UP, DoubleArgumentType.getDouble(c, "deg"))))))
				.then(Commands.literal("jump").executes(c -> jump(c, LimbPose.JUMP_DEFAULT))
						.then(Commands.argument("rise", DoubleArgumentType.doubleArg(LimbPose.JUMP_MIN, LimbPose.JUMP_MAX))
								.executes(c -> jump(c, DoubleArgumentType.getDouble(c, "rise")))))
				.then(Commands.literal("turn")
						.then(Commands.argument("degps", DoubleArgumentType.doubleArg(-90.0, 90.0)).executes(c -> walker(c, "turn"))))
				.then(Commands.literal("walk")
						.then(Commands.argument("mps", DoubleArgumentType.doubleArg(0.05, 30.0))
								.executes(c -> walker(c, "trot"))
								.then(Commands.argument("pattern", StringArgumentType.word())
										.suggests((c, b) -> b.suggest("trot").suggest("crawl").buildFuture())
										.executes(c -> walker(c, StringArgumentType.getString(c, "pattern")))))));
	}

	@Nullable
	/** LIMB-7b: the looked-at base's walker on the new core ({@code on}) or back on the old one (LimbCoreWalkers#set). */
	/** LIMB-10: an order to the looked-at tentacle. */
	private static int tentacle(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
		LimbBaseBlockEntity b = lookedAt(c);
		LimbTentacle t = b == null ? null : b.tentacleControl();
		if (t == null) {
			if (b != null) {
				c.getSource().sendFailure(Component.translatable("message.radaraddon.limb_tentacle.not_tentacle"));
			}
			return 0;
		}
		switch (what) {
			case "aim" -> t.aim(net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "at"), null, LimbTentacle.SPEED);
			case "rest" -> t.rest();
			case "open" -> t.claw(true);
			default -> t.claw(false);
		}
		c.getSource().sendSuccess(() -> Component.translatable("message.radaraddon.limb_tentacle." + what), false);
		return 1;
	}

	private static int core(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
		LimbBaseBlockEntity b = lookedAt(c);
		if (b == null || !(b.getLevel() instanceof net.minecraft.server.level.ServerLevel sl)) {
			return 0;
		}
		Component said = LimbCoreWalkers.set(sl, b.getBlockPos(), on);
		c.getSource().sendSuccess(() -> said, false);
		return 1;
	}

	static LimbBaseBlockEntity lookedAt(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return lookedAt(c, true);
    }

    private static int stalker(CommandContext<CommandSourceStack> c, String op) throws CommandSyntaxException {
        LimbBaseBlockEntity base = lookedAt(c, false);
        if (base == null) return 0;
        String result = StalkerUnit.command(c.getSource().getLevel(),base,op);
        c.getSource().sendSuccess(() -> Component.literal("[limb] " + result), false);
        return 1;
    }

    private static int mountYaw(CommandContext<CommandSourceStack> c, Float deg) throws CommandSyntaxException {
        LimbBaseBlockEntity base = lookedAt(c, false);
        if (base == null) return 0;
        if (deg != null) base.setMountYawDeg(deg);
        c.getSource().sendSuccess(() -> Component.literal("[limb] " + base.getBlockPos().toShortString()
                + "  mountYawDeg = " + base.mountYawDeg() + "°"), false);
        return 1;
    }

    private static LimbBaseBlockEntity lookedAt(CommandContext<CommandSourceStack> c, boolean assembled) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		HitResult hit = player.pick(8.0, 1.0F, false);
		if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK
				|| !(player.level().getBlockEntity(bh.getBlockPos()) instanceof LimbBaseBlockEntity base)) {
			c.getSource().sendFailure(Component.literal("[limb] not looking at a limb base (8 blocks)"));
			return null;
		}
		if (assembled && !base.assembled()) {
			c.getSource().sendFailure(Component.literal("[limb] this limb base is not assembled"));
			return null;
		}
		return base;
	}

	static int joints(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		CraneRigServo s = base == null ? null : base.servo();
		if (s == null) {
			return 0;
		}
		StringBuilder sb = new StringBuilder("[limb] base " + base.getBlockPos().toShortString() + ":");
		for (int j = 0; 2 * j + 1 < s.size(); j++) {
			sb.append(String.format(Locale.ROOT, "\n joint %d pitch %.1f -> %.1f, yaw %.1f -> %.1f, %.0f deg/s", j, s.value(2 * j),
					s.target(2 * j), s.value(2 * j + 1), s.target(2 * j + 1), s.speed(2 * j)));
		}
		String text = sb.toString();
		c.getSource().sendSuccess(() -> Component.literal(text), false);
		return s.size() / 2;
	}

	static int joint(CommandContext<CommandSourceStack> c, double yaw) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		if (base == null) {
			return 0;
		}
		int j = IntegerArgumentType.getInteger(c, "j");
		if (!base.setJoint(j, DoubleArgumentType.getDouble(c, "pitch"), yaw)) {
			c.getSource().sendFailure(Component.literal("[limb] no joint " + j + " (this limb has " + base.jointCount() + ")"));
			return 0;
		}
		return joints(c);
	}

	static int all(CommandContext<CommandSourceStack> c, double yaw) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		if (base == null || !base.setAll(DoubleArgumentType.getDouble(c, "pitch"), yaw)) {
			return 0;
		}
		return joints(c);
	}

	/** LIMB-3: the walker commands (every leg of the looked-at base's ship). */
	static int walker(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		if (base == null || !(base.getLevel() instanceof ServerLevel level)) {
			return 0;
		}
		String text = switch (what) {
			case "stand" -> LimbWalk.stand(level, base.getBlockPos());
			case "stop" -> LimbWalk.stop(level, base.getBlockPos());
			case "relax" -> LimbWalk.relax(level, base.getBlockPos());
			case "legs" -> LimbWalk.status(level, base.getBlockPos());
			case "turn" -> LimbWalk.turn(level, base.getBlockPos(), DoubleArgumentType.getDouble(c, "degps"));
			case "pitch" -> LimbWalk.pose(level, base.getBlockPos(), LimbPose.HOLD, DoubleArgumentType.getDouble(c, "deg"));
			case "trot", "crawl" -> LimbWalk.walk(level, base.getBlockPos(), DoubleArgumentType.getDouble(c, "mps"),
					"crawl".equals(what) ? LimbGait.CRAWL : LimbGait.TROT);
			default -> "[limb] unknown pattern '" + what + "': trot or crawl";
		};
		c.getSource().sendSuccess(() -> Component.literal(text), false);
		return 1;
	}

	/** R3c: rock the body {@code deg} each way (LimbPose ROCK_DOWN 前俯后仰 / ROCK_UP 前仰后俯). */
	static int rock(CommandContext<CommandSourceStack> c, int kind, double deg) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		if (base == null || !(base.getLevel() instanceof ServerLevel level)) {
			return 0;
		}
		String text = LimbWalk.pose(level, base.getBlockPos(), kind, deg);
		c.getSource().sendSuccess(() -> Component.literal(text), false);
		return 1;
	}

	/** R3c: every leg jumps (the body rises {@code rise} blocks above its stand). */
	static int jump(CommandContext<CommandSourceStack> c, double rise) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		if (base == null || !(base.getLevel() instanceof ServerLevel level)) {
			return 0;
		}
		String text = LimbWalk.jump(level, base.getBlockPos(), rise);
		c.getSource().sendSuccess(() -> Component.literal(text), false);
		return 1;
	}

	static int speed(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		LimbBaseBlockEntity base = lookedAt(c);
		if (base == null) {
			return 0;
		}
		double v = base.setSpeed(DoubleArgumentType.getDouble(c, "dps"));
		String text = String.format(Locale.ROOT, "[limb] speed %.1f deg/s", v);
		c.getSource().sendSuccess(() -> Component.literal(text), true);
		return 1;
	}
}
