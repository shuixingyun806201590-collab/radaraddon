package com.yourname.radaraddon.crane.rig;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RIG-0 spike owner (server side; the client side is client/CraneRigSpikeClient): {@code /radar_crane_rig spike x1 y1 z1
 * x2 y2 z2 ax ay az degPerSec} turns the blocks of a box into one crane part spinning about the given axis through the box's
 * centre block; {@code /radar_crane_rig stop} turns the level's spike parts back to rest and puts their blocks back.
 * Coordinates are the block coordinates of the command's level (a ship's blocks: their shipyard positions, F3 Targeted
 * Block); no {@code ~}. Every tick, after entities ticked, each spike part gets its pose; every 5 s a {@code [crane-rig]}
 * probe line. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CraneRigSpike {

	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	/** Most blocks a spike box may span. */
	static final int MAX_BOX = CranePartContraption.MAX_BLOCKS;
	static final long PROBE_TICKS = 100L;

	private static final Map<Level, Set<CranePartEntity>> PARTS = new WeakHashMap<>();
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

	private CraneRigSpike() {}

	/** Spike motion: about the unit {@code axis} through the pivot, {@code degPerSec} from {@code startTick}. */
	public static final class Params {
		public final double ax, ay, az, degPerSec;
		public final long startTick;
		public final BlockPos pivot;

		public Params(double ax, double ay, double az, double degPerSec, long startTick, BlockPos pivot) {
			double n = Math.sqrt(ax * ax + ay * ay + az * az);
			this.ax = n > 1.0e-9 ? ax / n : 0.0;
			this.ay = n > 1.0e-9 ? ay / n : 1.0;
			this.az = n > 1.0e-9 ? az / n : 0.0;
			this.degPerSec = degPerSec;
			this.startTick = startTick;
			this.pivot = pivot.immutable();
		}

		/** Rotation at game tick {@code tick}. */
		public double[] rotationAt(long tick) {
			return CraneRigMath.axisAngle(ax, ay, az, angleAt(tick));
		}

		public double angleAt(long tick) {
			return CraneRigMath.wrap((tick - startTick) * degPerSec / 20.0);
		}

		/** Entity anchor: the pivot block's corner (pivot centre minus half a block). */
		public Vec3 anchor() {
			return Vec3.atLowerCornerOf(pivot);
		}

		/** The same motion started so that it shows {@code q} at {@code tick} (q about this axis). */
		public Params rephased(double[] q, long tick) {
			double s = q[1] * ax + q[2] * ay + q[3] * az;
			double deg = Math.toDegrees(2.0 * Math.atan2(s, q[0]));
			if (Math.abs(degPerSec) < 1.0e-9) {
				return this;
			}
			long start = tick - Math.round(deg * 20.0 / degPerSec);
			return new Params(ax, ay, az, degPerSec, start, pivot);
		}

		public CompoundTag save() {
			CompoundTag t = new CompoundTag();
			t.putDouble("Ax", ax);
			t.putDouble("Ay", ay);
			t.putDouble("Az", az);
			t.putDouble("Dps", degPerSec);
			t.putLong("Start", startTick);
			t.putLong("Pivot", pivot.asLong());
			return t;
		}

		public static Params load(CompoundTag t) {
			return new Params(t.getDouble("Ax"), t.getDouble("Ay"), t.getDouble("Az"), t.getDouble("Dps"), t.getLong("Start"),
					BlockPos.of(t.getLong("Pivot")));
		}
	}

	// ---- command ----------------------------------------------------------------------------------------------------------

	@SubscribeEvent
	public static void onRegisterCommands(RegisterCommandsEvent event) {
		register(event.getDispatcher());
	}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("radar_crane_rig").requires(s -> s.hasPermission(2))
				.then(Commands.literal("spike")
						.then(Commands.argument("x1", IntegerArgumentType.integer())
						.then(Commands.argument("y1", IntegerArgumentType.integer())
						.then(Commands.argument("z1", IntegerArgumentType.integer())
						.then(Commands.argument("x2", IntegerArgumentType.integer())
						.then(Commands.argument("y2", IntegerArgumentType.integer())
						.then(Commands.argument("z2", IntegerArgumentType.integer())
						.then(Commands.argument("ax", DoubleArgumentType.doubleArg())
						.then(Commands.argument("ay", DoubleArgumentType.doubleArg())
						.then(Commands.argument("az", DoubleArgumentType.doubleArg())
						.then(Commands.argument("dps", DoubleArgumentType.doubleArg(-720.0, 720.0))
								.executes(CraneRigSpike::spike))))))))))))
				.then(Commands.literal("stop").executes(CraneRigSpike::stop))
				.then(CraneRigCommands.jointsNode())
				.then(CraneRigCommands.jointNode())
				.then(CraneRigCommands.probeNode()));
	}

	private static int spike(CommandContext<CommandSourceStack> c) {
		ServerLevel level = c.getSource().getLevel();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return 0;
		}
		BlockPos a = new BlockPos(IntegerArgumentType.getInteger(c, "x1"), IntegerArgumentType.getInteger(c, "y1"),
				IntegerArgumentType.getInteger(c, "z1"));
		BlockPos b = new BlockPos(IntegerArgumentType.getInteger(c, "x2"), IntegerArgumentType.getInteger(c, "y2"),
				IntegerArgumentType.getInteger(c, "z2"));
		BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
		BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
		long volume = (long) (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
		if (volume > MAX_BOX) {
			c.getSource().sendFailure(Component.literal("[crane-rig] box too big: " + volume + " > " + MAX_BOX));
			return 0;
		}
		BlockPos pivot = new BlockPos((min.getX() + max.getX()) / 2, (min.getY() + max.getY()) / 2, (min.getZ() + max.getZ()) / 2);
		CranePartContraption part = new CranePartContraption();
		if (!part.fillBox(level, pivot, min, max)) {
			c.getSource().sendFailure(Component.literal("[crane-rig] nothing to take in the box"));
			return 0;
		}
		part.removeBlocksFromWorld(level, BlockPos.ZERO);
		Params p = new Params(DoubleArgumentType.getDouble(c, "ax"), DoubleArgumentType.getDouble(c, "ay"),
				DoubleArgumentType.getDouble(c, "az"), DoubleArgumentType.getDouble(c, "dps"), level.getGameTime(), pivot);
		CranePartEntity e = CranePartEntity.create(level, part, p.anchor());
		e.spike = p;
		e.setPose(p.anchor(), p.rotationAt(level.getGameTime()));
		level.addFreshEntity(e);
		PARTS.computeIfAbsent(level, k -> Collections.newSetFromMap(new WeakHashMap<>())).add(e);
		c.getSource().sendSuccess(() -> Component.literal("[crane-rig] spike part " + e.getId() + ": "
				+ part.getBlocks().size() + " blocks, pivot " + pivot.toShortString()), true);
		return 1;
	}

	private static int stop(CommandContext<CommandSourceStack> c) {
		ServerLevel level = c.getSource().getLevel();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return 0;
		}
		int n = 0;
		for (CranePartEntity e : partsOf(level)) {
			if (!e.isAlive() || e.spike == null) {
				continue;
			}
			e.setPose(e.spike.anchor(), CraneRigMath.IDENTITY);
			e.spike = null;
			e.disassemble();
			n++;
		}
		PARTS.remove(level);
		final int done = n;
		c.getSource().sendSuccess(() -> Component.literal("[crane-rig] stopped " + done + " spike part(s)"), true);
		return n;
	}

	// ---- owner: every server tick, after the entities ---------------------------------------------------------------------

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END || event.level.isClientSide()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(event.level)) {
			return;
		}
		Level level = event.level;
		List<CranePartEntity> parts = partsOf(level);
		if (parts.isEmpty()) {
			return;
		}
		long t0 = System.nanoTime();
		long tick = level.getGameTime();
		double worstOwn = 0.0, worstCreate = 0.0;
		int live = 0;
		for (CranePartEntity e : parts) {
			if (!e.isAlive() || e.spike == null) {
				continue;
			}
			live++;
			e.setPose(e.spike.anchor(), e.spike.rotationAt(tick));
			if (tick % PROBE_TICKS == 0L) {
				double[] q = e.rotation();
				double[] rt = CraneRigMath.transpose(CraneRigMath.matrix(q));
				worstOwn = Math.max(worstOwn, CraneRigMath.maxDiff(CraneRigMath.createMatrix(CraneRigMath.createAngles(q)), rt));
				worstCreate = Math.max(worstCreate, createDeviation(e.getRotationState(), rt));
			}
		}
		long us = (System.nanoTime() - t0) / 1000L;
		if (tick % PROBE_TICKS == 0L && live > 0) {
			// devCreate goes through Create's own matrix (Mth's sine table: about 1e-4); dev must be ~1e-12
			LOG.info("[crane-rig] spike parts {} tick {} us dev {} devCreate {}", live, us, String.format("%.2e", worstOwn),
					String.format("%.2e", worstCreate));
		}
	}

	/** Largest difference between Create's collision matrix (applied to the unit axes) and Rᵀ. */
	static double createDeviation(ContraptionRotationState s, double[] rt) {
		var m = s.asMatrix();
		double worst = 0.0;
		for (int col = 0; col < 3; col++) {
			Vec3 v = m.transform(new Vec3(col == 0 ? 1 : 0, col == 1 ? 1 : 0, col == 2 ? 1 : 0));
			worst = Math.max(worst, Math.abs(v.x - rt[col]));
			worst = Math.max(worst, Math.abs(v.y - rt[3 + col]));
			worst = Math.max(worst, Math.abs(v.z - rt[6 + col]));
		}
		return worst;
	}

	private static List<CranePartEntity> partsOf(Level level) {
		Set<CranePartEntity> set = PARTS.get(level);
		return set == null ? List.of() : new ArrayList<>(set);
	}

	/** Server: a spike part loaded from the save (or spawned) joins its level's table. */
	static void track(CranePartEntity e) {
		if (e.spike != null && e.level() != null && !e.level().isClientSide()) {
			PARTS.computeIfAbsent(e.level(), k -> Collections.newSetFromMap(new WeakHashMap<>())).add(e);
		}
	}

	@SubscribeEvent
	public static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
		if (event.getEntity() instanceof CranePartEntity e && !event.getLevel().isClientSide()) {
			track(e);
		}
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof Level level && !level.isClientSide()) {
			PARTS.remove(level);
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		CraneRigProbeLog.reset();
		PARTS.clear();
		WARNED.clear();
	}

	static void warnOnce(String what) {
		if (WARNED.add(what)) {
			LOG.warn("[crane-rig] {}", what);
		}
	}

}
