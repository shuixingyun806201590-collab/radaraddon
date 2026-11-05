package com.yourname.radaraddon.crane.rig;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * RIG-2 debug commands under {@code /radar_crane_rig} (permission 2, registered with the RIG-0 spike): the crane base the
 * player looks at (8 blocks; on a ship the hit is in shipyard coordinates) -
 * {@code joints} lists every joint, {@code joint <row> <target> [speed]} sets one. For the in-game checks until RIG-3's
 * controls; kept afterwards. Top-level class.
 */
public final class CraneRigCommands {

	static final String[] KIND = {"root", "luff", "slide", "hoist", "trolley", "travel"};

	private CraneRigCommands() {}

	/** RIG-P: {@code probe on|off} - the [crane-rig] info lines (warnings and the RIG-0 spike line are not switched). */
	static LiteralArgumentBuilder<CommandSourceStack> probeNode() {
		return Commands.literal("probe")
				.then(Commands.literal("on").executes(c -> probe(c, true)))
				.then(Commands.literal("off").executes(c -> probe(c, false)));
	}

	static int probe(CommandContext<CommandSourceStack> c, boolean on) {
		CraneRigProbeLog.setOn(on);
		c.getSource().sendSuccess(() -> Component.literal("[crane-rig] probe lines " + (on ? "on" : "off")), true);
		return 1;
	}

	static LiteralArgumentBuilder<CommandSourceStack> jointsNode() {
		return Commands.literal("joints").executes(CraneRigCommands::joints);
	}

	static LiteralArgumentBuilder<CommandSourceStack> jointNode() {
		return Commands.literal("joint")
				.then(Commands.argument("row", IntegerArgumentType.integer(0, CraneRigLayout.MAX_PARTS - 1))
						.then(Commands.argument("target", DoubleArgumentType.doubleArg())
								.executes(c -> joint(c, Double.NaN))
								.then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.0))
										.executes(c -> joint(c, DoubleArgumentType.getDouble(c, "speed"))))));
	}

	@Nullable
	static CraneBaseBlockEntity lookedAt(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		HitResult hit = player.pick(8.0, 1.0F, false);
		// on a ship the hit is in shipyard coordinates (VS2's Level.clip); never guessed from the player's world position
		if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK
				|| !(player.level().getBlockEntity(bh.getBlockPos()) instanceof CraneBaseBlockEntity base)) {
			c.getSource().sendFailure(Component.literal("[crane-rig] not looking at a crane base (8 blocks)"));
			return null;
		}
		if (!base.assembled()) {
			c.getSource().sendFailure(Component.literal("[crane-rig] this crane base is not assembled"));
			return null;
		}
		return base;
	}

	static int joints(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		CraneBaseBlockEntity base = lookedAt(c);
		CraneRigServo s = base == null ? null : base.servo();
		if (s == null) {
			return 0;
		}
		StringBuilder sb = new StringBuilder("[crane-rig] base " + base.getBlockPos().toShortString() + ":");
		for (int i = 0; i < s.size(); i++) {
			sb.append(String.format(Locale.ROOT, "\n %d %s value %.2f target %.2f limits [%s, %s] speed %.2f/s%s", i,
					KIND[Math.max(0, Math.min(KIND.length - 1, s.kind(i)))], s.value(i), s.target(i), lim(s.min(i)), lim(s.max(i)), s.speed(i),
					s.stalled(i) ? String.format(Locale.ROOT, " stalled at %.2f (%s)", s.stallAt(i), s.stallDir(i) > 0 ? "+" : "-") : ""));
		}
		String text = sb.toString();
		c.getSource().sendSuccess(() -> Component.literal(text), false);
		return s.size();
	}

	static int joint(CommandContext<CommandSourceStack> c, double speed) throws CommandSyntaxException {
		CraneBaseBlockEntity base = lookedAt(c);
		if (base == null) {
			return 0;
		}
		int row = IntegerArgumentType.getInteger(c, "row");
		double target = DoubleArgumentType.getDouble(c, "target");
		double sp = Double.isNaN(speed) ? Double.NaN : base.setJointSpeed(row, speed);
		double dest = base.setJointTarget(row, target);
		if (Double.isNaN(dest)) {
			c.getSource().sendFailure(Component.literal("[crane-rig] no joint " + row));
			return 0;
		}
		String text = String.format(Locale.ROOT, "[crane-rig] joint %d -> %.2f%s", row, dest,
				Double.isNaN(sp) ? "" : String.format(Locale.ROOT, " at %.2f/s", sp));
		c.getSource().sendSuccess(() -> Component.literal(text), true);
		return 1;
	}

	static String lim(double v) {
		return Double.isInfinite(v) ? (v < 0 ? "-inf" : "inf") : String.format(Locale.ROOT, "%.1f", v);
	}
}
