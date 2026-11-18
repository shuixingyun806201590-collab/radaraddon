package com.yourname.radaraddon.grapple;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.TetherRegistry;
import com.yourname.radaraddon.vs2.TetherReport;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * GRP-1 A-phase debug command (OP 2), for the A3 real-VS runs:
 * <ul>
 *   <li>{@code /radar_grapple tether <shipA> <shipB> [dxA dyA dzA dxB dyB dzB]}: a rope between the two ships' centres of
 *       mass (plus optional offsets in the ship frame); A is the cannon end, B the hook end;</li>
 *   <li>{@code /radar_grapple tether <ship> ground <x y z> [dx dy dz]}: the ship (hook end) to a world point;</li>
 *   <li>{@code /radar_grapple set <rope> length|tmax <value>} (tmax in kN);</li>
 *   <li>{@code /radar_grapple list}, {@code clear}, {@code log <rope>} (per-tick line on the server log).</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID)
public final class GrappleCommands {
	private GrappleCommands() {}

	@SubscribeEvent
	public static void register(RegisterCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_grapple").requires(s -> s.hasPermission(2))
				.then(Commands.literal("tether")
						.then(Commands.argument("a", LongArgumentType.longArg(1))
								.then(Commands.literal("ground")
										.then(Commands.argument("pos", Vec3Argument.vec3(false))
												.executes(c -> ground(c, false))
												.then(offset("d", c -> ground(c, true)))))
								.then(Commands.argument("b", LongArgumentType.longArg(1))
										.executes(c -> ships(c, false))
										.then(Commands.argument("dxA", DoubleArgumentType.doubleArg())
												.then(Commands.argument("dyA", DoubleArgumentType.doubleArg())
														.then(Commands.argument("dzA", DoubleArgumentType.doubleArg())
																.then(offset("dB", c -> ships(c, true)))))))))
				.then(Commands.literal("set")
						.then(Commands.argument("rope", LongArgumentType.longArg(1))
								.then(Commands.literal("length").then(Commands.argument("v", DoubleArgumentType.doubleArg(0.0, 2000.0))
										.executes(c -> set(c, true))))
								.then(Commands.literal("tmax").then(Commands.argument("v", DoubleArgumentType.doubleArg(0.0, 100000.0))
										.executes(c -> set(c, false))))))
				.then(Commands.literal("list").executes(GrappleCommands::list))
				.then(Commands.literal("clear").executes(c -> {
					int n = GrappleTethers.clear("cleared by command");
					c.getSource().sendSuccess(() -> Component.literal("cleared " + n + " ropes"), true);
					return n;
				}))
				.then(Commands.literal("log").then(Commands.argument("rope", LongArgumentType.longArg(1)).executes(c -> {
					GrappleTether t = GrappleTethers.get(LongArgumentType.getLong(c, "rope"));
					if (t == null) return fail(c, "no such rope");
					t.log = !t.log;
					c.getSource().sendSuccess(() -> Component.literal("rope " + t.id + " log " + (t.log ? "on" : "off")), false);
					return 1;
				}))));
	}

	/** {@code <prefix>x <prefix>y <prefix>z} offset arguments ending in {@code run}. */
	private static ArgumentBuilder<CommandSourceStack, ?> offset(String prefix, com.mojang.brigadier.Command<CommandSourceStack> run) {
		return Commands.argument(prefix + "x", DoubleArgumentType.doubleArg())
				.then(Commands.argument(prefix + "y", DoubleArgumentType.doubleArg())
						.then(Commands.argument(prefix + "z", DoubleArgumentType.doubleArg()).executes(run)));
	}

	private static WheelVec offsetOf(CommandContext<CommandSourceStack> c, String x, String y, String z) {
		return new WheelVec(DoubleArgumentType.getDouble(c, x), DoubleArgumentType.getDouble(c, y), DoubleArgumentType.getDouble(c, z));
	}

	/** A ship's centre of mass in its shipyard, plus an offset; null when not loaded. */
	private static WheelVec centre(ServerLevel level, long ship, WheelVec off) {
		Object s = VsPhysics.loadedShipById(level, ship);
		Vec3 com = s == null ? null : VsPhysics.centerOfMassInShip(s);
		return com == null ? null : new WheelVec(com.x + off.x, com.y + off.y, com.z + off.z);
	}

	private static int ships(CommandContext<CommandSourceStack> c, boolean offsets) {
		ServerLevel level = c.getSource().getLevel();
		long a = LongArgumentType.getLong(c, "a"), b = LongArgumentType.getLong(c, "b");
		WheelVec oa = offsets ? offsetOf(c, "dxA", "dyA", "dzA") : WheelVec.ZERO;
		WheelVec ob = offsets ? offsetOf(c, "dBx", "dBy", "dBz") : WheelVec.ZERO;
		WheelVec la = centre(level, a, oa), lb = centre(level, b, ob);
		if (la == null || lb == null) return fail(c, "ship not loaded here");
		return made(c, GrappleTethers.add(level, a, la, b, lb, TetherMath.tmaxNewtons(TetherMath.DEFAULT_POWER), "debug", new String[1]));
	}

	private static int ground(CommandContext<CommandSourceStack> c, boolean offsets) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerLevel level = c.getSource().getLevel();
		long b = LongArgumentType.getLong(c, "a");
		Vec3 p = Vec3Argument.getVec3(c, "pos");
		WheelVec lb = centre(level, b, offsets ? offsetOf(c, "dx", "dy", "dz") : WheelVec.ZERO);
		if (lb == null) return fail(c, "ship not loaded here");
		String[] why = new String[1];
		return made(c, GrappleTethers.add(level, 0, new WheelVec(p.x, p.y, p.z), b, lb, TetherMath.tmaxNewtons(TetherMath.DEFAULT_POWER),
				"debug", why), why);
	}

	private static int made(CommandContext<CommandSourceStack> c, GrappleTether t) {
		return made(c, t, new String[] {"refused"});
	}

	private static int made(CommandContext<CommandSourceStack> c, GrappleTether t, String[] why) {
		if (t == null) return fail(c, why[0] == null ? "refused" : why[0]);
		c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "rope %d: ship %d -> ship %d, length %.1f, %.0f kN",
				t.id, t.shipA, t.shipB, t.length, t.tmax / 1000.0)), true);
		return (int) t.id;
	}

	private static int set(CommandContext<CommandSourceStack> c, boolean length) {
		GrappleTether t = GrappleTethers.get(LongArgumentType.getLong(c, "rope"));
		if (t == null) return fail(c, "no such rope");
		double v = DoubleArgumentType.getDouble(c, "v");
		if (length) {
			t.length = v;
			t.speed = 0.0;
		} else {
			t.tmax = v * 1000.0;
		}
		c.getSource().sendSuccess(() -> Component.literal("rope " + t.id + (length ? " length " : " tmax kN ") + v), true);
		return 1;
	}

	private static int list(CommandContext<CommandSourceStack> c) {
		StringBuilder s = new StringBuilder("ropes: ").append(GrappleTethers.count()).append(" / ").append(TetherMath.MAX_TETHERS)
				.append(", hooks in flight: ").append(GrappleCannons.inFlight());
		double mainSum = 0, physSum = 0;
		int n = 0;
		for (GrappleTether t : GrappleTethers.all()) {
			TetherReport r = TetherRegistry.reportOf(t.id);
			double mainUs = t.mainCount == 0 ? 0 : t.mainNsSum / 1000.0 / t.mainCount, physUs = t.physCount == 0 ? 0 : t.physUsSum / t.physCount;
			mainSum += mainUs;
			physSum += physUs;
			n++;
			s.append(String.format(Locale.ROOT, "\n#%d %s A=%d B=%d by=%d L=%.2f d=%.2f v=%.2f T=%.1fkN cap=%.1fkN Leff=%.2f main %.1f/%.1f(warm)/%.1fus phys %.1f/%.1fus",
					t.id, t.kind, t.shipA, t.shipB, t.computeShip, t.length, t.distance, t.speed, r == null ? 0 : r.tension() / 1000.0,
					r == null ? 0 : r.tcap() / 1000.0, r == null ? 0 : r.effectiveLength(), mainUs, t.mainNsMaxWarm / 1000.0, t.mainNsMax / 1000.0, physUs, t.physUsMax));
		}
		if (n > 0) {
			s.append(String.format(Locale.ROOT, "\nmean per rope: main %.2f us, physics %.2f us per step; 64 ropes ~ main %.2f ms/tick",
					mainSum / n, physSum / n, mainSum / n * 64 / 1000.0));
		}
		String out = s.toString();
		System.out.println("[RadarGrapple] " + out);
		c.getSource().sendSuccess(() -> Component.literal(out), false);
		return n;
	}

	private static int fail(CommandContext<CommandSourceStack> c, String why) {
		c.getSource().sendFailure(Component.literal(why));
		return 0;
	}
}
