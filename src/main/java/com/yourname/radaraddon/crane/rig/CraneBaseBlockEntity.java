package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.CraneRopeLeg;
import com.yourname.radaraddon.ordnance.KineticDriveMath;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * RIG-1/2/3 crane base (吊机回转座): the one tick source of a flat crane. Holds the part table and the joint servos
 * ({@link CraneRigServo}, part-table order); the parts claim themselves here every tick ({@link CranePartEntity}), and
 * this block entity - ticking after the entities on both sides - steps the servos, solves the kinematics
 * ({@link CraneRigKinematics}) and poses them. The server is the authority: the joint table rides in this block entity's
 * own update packet (Create sendData, no channel packet) on a command, every {@link #SYNC_TICKS} while a joint moves, when
 * the joints stop, and on assembly / disassembly; the client runs the same servos, re-snaps only past the threshold and
 * holds still when the base has gone quiet ({@link #HEARTBEAT_TICKS}). RIG-3: Create drives it - its own shaft turns
 * the slew like a bearing, linked drive blocks report their channel's speed ({@link #reportDrive}); 4 SU per RPM like a
 * bearing. RIG-6: the crane stands on the top face; the bottom shaft slews, the shafts touching the back / left / right
 * faces luff / extend / hoist ({@link CraneBaseFaces}); a redstone signal at the front assembles, losing it puts the crane
 * back ({@link #requestAssembly}). Broken (not unloaded): the parts go back into the world. Top-level class.
 */
public class CraneBaseBlockEntity extends KineticBlockEntity implements com.simibubi.create.content.contraptions.IDisplayAssemblyExceptions {

	static final String NBT_PARTS = "CraneRigParts", NBT_ASSEMBLED = "CraneRigAssembled", NBT_JOINTS = "CraneRigJoints";
	/** RIG-5: saved ropes per hook row; client packet ropes + holders (TelHookRopes format). */
	static final String NBT_LEGS = "CraneRigLegs", NBT_ROPES = "CraneRigRopes";
	/** 11-04 glue fix: the crane's glue boxes as built (relative to this block's corner), put back on disassembly. */
	static final String NBT_GLUE = "CraneRigGlue";
	/** Server: while a joint moves, the joint table is sent this often (ticks). */
	static final int SYNC_TICKS = 40;
	/**
	 * Client: a moving joint holds still after this many ticks without a packet from this base (RIG-2 review 3: the server
	 * sends at least every SYNC_TICKS while a joint moves, so silence means its base is not ticking there).
	 */
	static final int HEARTBEAT_TICKS = 3 * SYNC_TICKS;
	/** RIG-4: a stalled joint re-probes its way this often (ticks), as the old boom / hoist (STALL_RETRY_TICKS). */
	static final long STALL_RETRY_TICKS = 20L;

	private final List<CraneRigPart> parts = new ArrayList<>();
	private final Map<UUID, WeakReference<CranePartEntity>> bound = new HashMap<>();
	private boolean assembled;
	/** Joint servos, part-table order (null: not assembled / not synced yet). */
	@Nullable
	private CraneRigServo servo;
	private CraneRigKinematics.Row[] rows = new CraneRigKinematics.Row[0];
	private int syncAge;
	/** RIG-S2, client: this crane's prediction of the server (null on the server). */
	private CraneRigFollow follow;
	/** RIG-S2: the server's game time in the client packet (the client measures the server's pace from it). */
	static final String NBT_SERVER_TIME = "Gt";
	private boolean wasMoving;
	/** Client: ticks since the last packet of this base. */
	private int quietTicks;
	/** Server: assemble / put back on the next tick, for this player (Create bearing's assembleNextTick). Not saved. */
	private boolean toggleNextTick;
	@Nullable
	private UUID toggleBy;
	/** RIG-6, server: the redstone front changed - assembled (true) or put back (false) on the next tick. Not saved. */
	@Nullable
	private Boolean assemblyWant;
	/** Why the last assembly failed (Create's goggles show it, as on a bearing); synced, not saved. */
	@Nullable
	private com.simibubi.create.content.contraptions.AssemblyException lastException;
	/** RIG-P probe limits and counters (fields, not static): last joints line (server), last re-snap line and the
	 * re-snaps since (client), whether the client is holding for a packet. */
	private long jointsLogTick = Long.MIN_VALUE / 2, resyncLogTick = Long.MIN_VALUE / 2;
	private int resyncSkipped;
	private boolean holding;
	/** RIG-3, server: shaft speed per drive source reported this tick (4 slots, merged with CraneRigDrive.pick). */
	private final float[] driveSlot = new float[CraneRigDrive.SOURCES];
	/** RIG-3, server: the speed per source last turned into commands (not saved: re-applied on the first tick). */
	private final float[] driveApplied = new float[CraneRigDrive.SOURCES];
	/** RIG-4, server: game time each joint stalled (for the clear line) and of its last stall line (2 s limit). */
	private final long[] stallSince = new long[CraneRigLayout.MAX_PARTS];
	private final long[] stallLogTick = new long[CraneRigLayout.MAX_PARTS];
	/** RIG-5, server: sling ropes of each row's hook (only HOIST rows get any); saved as CraneRigLegs. */
	private final List<List<CraneRopeLeg>> ropes = new ArrayList<>();
	/** Server: the crane's glue as built (relative to this block's corner) while assembled; saved as CraneRigGlue. */
	private final List<net.minecraft.world.phys.AABB> glue = new ArrayList<>();
	/** RIG-5, server: this crane's lifting state (no static tables). */
	private final CraneRigLift lift = new CraneRigLift();
	/** RIG-5, client: the ropes and their holders per hook ({Hook, Legs, Holders}), for drawing. */
	@Nullable
	private ListTag ropeSync;

	public CraneBaseBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public CraneBaseBlockEntity(BlockPos pos, BlockState state) {
		this(RadarAddonMod.CRANE_BASE_BE.get(), pos, state);
	}

	/** RIG-3: a Create stress consumer like a mechanical bearing (SU per RPM of the back shaft). */
	@Override
	public float calculateStressApplied() {
		this.lastStressApplied = KineticDriveMath.STRESS_IMPACT;
		return KineticDriveMath.STRESS_IMPACT;
	}

	/**
	 * RIG-6: the crane always stands on the top face (kinematics, assembly, putting back, probes). GAN-2: a gantry base's
	 * crane is built on its front and travels that way.
	 */
	public Direction facing() {
		if (gantry()) {
			return front();
		}
		return Direction.UP;
	}

	/** GAN-2: this is a gantry base (its root travels along {@link #facing}), not a crane base. */
	public boolean gantry() {
		return getBlockState().getBlock() instanceof CraneGantryBaseBlock;
	}

	/** RIG-6 / GAN-2: the face driving this source (crane base or gantry base table); null if none. */
	@Nullable
	public Direction driveFace(int source) {
		return gantry() ? CraneBaseFaces.gantryFace(source, front()) : CraneBaseFaces.face(source, front());
	}

	/** RIG-6: the redstone front (horizontal); back, left and right are taken from it (CraneBaseFaceMath). */
	public Direction front() {
		BlockState st = getBlockState();
		return st.hasProperty(CraneBaseBlock.HORIZONTAL_FACING) ? st.getValue(CraneBaseBlock.HORIZONTAL_FACING) : Direction.NORTH;
	}

	public boolean assembled() {
		return assembled;
	}

	public List<CraneRigPart> parts() {
		return List.copyOf(parts);
	}

	/** A part of this crane claims its row (both sides, from the part's tick). False: not one of ours. */
	public boolean bind(CranePartEntity e) {
		if (!assembled || e.level()!=level || !worldPosition.equals(e.owner())) {
			return false;
		}
		UUID id = e.getUUID();
		for (CraneRigPart p : parts) {
			if (p.id.equals(id)) {
				bound.put(id, new WeakReference<>(e));
				return true;
			}
		}
		return false;
	}

	/** Client render: the claimed part entity of row i, or null. */
	@Nullable
	public CranePartEntity boundPart(int i) {
		if (i < 0 || i >= parts.size()) {
			return null;
		}
		WeakReference<CranePartEntity> ref = bound.get(parts.get(i).id);
		CranePartEntity e = ref == null ? null : ref.get();
		return e != null && e.isAlive() ? e : null;
	}

	/** Row of a part entity in the table, -1 if not one of ours. */
	public int rowOf(UUID id) {
		for (int i = 0; i < parts.size(); i++) {
			if (parts.get(i).id.equals(id)) {
				return i;
			}
		}
		return -1;
	}

	// ---- joints ----------------------------------------------------------------------------------------------------------

	/** Joint value of row i (degrees / blocks); 0 when there is none. */
	public double jointValue(int i) {
		CraneRigServo s = servo;
		return s != null && i >= 0 && i < s.size() ? s.value(i) : 0.0;
	}

	/** Joint value between the last two ticks (client render). */
	public double jointValue(int i, float partialTicks) {
		CraneRigServo s = servo;
		return s != null && i >= 0 && i < s.size() ? s.value(i, partialTicks) : 0.0;
	}

	/** Server: the joint servos (read only for callers; commands go through the setters). */
	@Nullable
	public CraneRigServo servo() {
		return servo;
	}

	/**
	 * RIG-3, server: a drive block linked to this base reports its shaft speed for one source (joint kind) this tick;
	 * several reports for one source keep the larger |RPM|. Turned into commands in this base's own tick.
	 */
	public void reportDrive(int kind, float rpm) {
		if (kind >= 0 && kind < CraneRigDrive.SOURCES && Float.isFinite(rpm)) {
			if (kind == CraneRigLayout.ROOT && gantry() && facing().getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
				// GAN-2 review suggestion 2: a drive block's turret channel set positive drives a gantry forward, whichever
				// way it faces (the travel's own shaft is signed by the facing, as a motor behind the base)
				rpm = -rpm;
			}
			driveSlot[kind] = CraneRigDrive.pick(driveSlot[kind], rpm);
		}
	}

	/**
	 * RIG-3, server, before the servos step: this tick's speed per source into joint commands - only when a speed changed,
	 * or a running unlimited slew needs its target carried on (CraneRigDrive.apply is idempotent); synced through
	 * {@link #commanded} only when something changed. RIG-6: each source from its face (the slew from this base's own
	 * bottom shaft, the others from the shaft touching the back / left / right) and from linked drive blocks, the larger
	 * |RPM| (CraneRigDrive.pick).
	 */
	private void drive(CraneRigServo s) {
		int axisSign = facing().getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
		Direction front = front();
		boolean changed = false;
		for (int k = 0; k < CraneRigDrive.SOURCES; k++) {
			float shaft = k == CraneRigLayout.ROOT ? getSpeed() : faceRpm(k, front);
			float rpm = CraneRigDrive.pick(shaft, driveSlot[k]);
			driveSlot[k] = 0.0F;
			if (rpm != driveApplied[k] || rpm != 0.0F) {
				changed |= CraneRigDrive.apply(s, k, rpm, axisSign);
			}
			if (rpm != driveApplied[k] && CraneRigProbeLog.on()) {
				CraneRigProbeLog.drive(worldPosition, k, driveApplied[k], rpm, shaft, axisSign);
			}
			driveApplied[k] = rpm;
		}
		if (changed) {
			commanded("drive");
		}
	}

	/** RIG-6: the speed of the shaft touching the face that drives this source (0 without one). */
	private float faceRpm(int source, Direction front) {
		Direction face = gantry() ? CraneBaseFaces.gantryFace(source, front) : CraneBaseFaces.face(source, front);
		return face == null ? 0.0F : CraneBaseFaces.rpm(level, worldPosition, face);
	}

	/**
	 * RIG-4: the direction a joint grows in, which is probed (slide out, rope paid out, luff down); 0: never probed;
	 * CraneRigProbeMath.BOTH (GAN-1 trolley): the way it moves this step.
	 */
	static int growDir(int kind) {
		return kind == CraneRigLayout.TROLLEY || kind == CraneRigLayout.TRAVEL ? CraneRigProbeMath.BOTH
				: kind == CraneRigLayout.SLIDE || kind == CraneRigLayout.HOIST ? 1 : kind == CraneRigLayout.LUFF ? -1 : 0;
	}

	/**
	 * RIG-4, server, after drive() and before the servos step: the joints about to grow this step are probed together
	 * (CraneRigProbeMath.plan: parents first, each from the values let through so far); a blocked joint stalls in the
	 * servo (the target stays, so the drive does not re-command it into a lurch). A stalled joint re-checks one step from
	 * where it stopped every STALL_RETRY_TICKS (by game time) and is cleared when the way is free, or at once when its
	 * stall lies on its limit. Changes are synced through {@link #commanded}.
	 */
	private void probe(CraneRigServo s) {
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		long gt = sl.getGameTime();
		int n = s.size();
		double[] v = s.values(), next = new double[n];
		int[] dirs = new int[n];
		CraneRigProbe.Result[] seen = new CraneRigProbe.Result[n];
		boolean changed = false;
		for (int i = 0; i < n; i++) {
			next[i] = s.peek(i);
			// GAN-1: a trolley is probed the way it moves; a stalled one re-checks the way it was stopped
			int dir = CraneRigProbeMath.probeDir(growDir(s.kind(i)), s.stalled(i), s.stallDir(i), v[i], next[i]);
			if (dir == 0) {
				continue;
			}
			if (!s.stalled(i) || dir != s.stallDir(i)) {
				// GAN-1 review 3: a stalled trolley moving the other way is probed as any move
				dirs[i] = dir;
				continue;
			}
			if ((gt + i) % STALL_RETRY_TICKS != 0L) {
				continue;
			}
			double at = s.stallAt(i), limit = dir > 0 ? s.max(i) : s.min(i);
			double step = at + dir * s.speed(i) / 20.0;
			step = dir > 0 ? Math.min(step, limit) : Math.max(step, limit);
			String why;
			if ((step - at) * dir <= 0.0) {
				why = "stall on its limit";
			} else {
				double[] from = v.clone();
				from[i] = at;
				CraneRigProbe.Result r = probeStep(sl, i, from, step);
				why = r.why() == null ? "way clear" : null;
			}
			if (why != null) {
				s.clearStall(i);
				changed = true;
				if (CraneRigProbeLog.on()) {
					CraneRigProbeLog.clear(worldPosition, i, s.kind(i), at, gt - stallSince[i], why);
				}
			}
		}
		boolean[] stall = CraneRigProbeMath.plan(v, next, dirs, (i, from, to) -> {
			seen[i] = probeStep(sl, i, from, to[i]);
			return seen[i].why() != null;
		});
		for (int i = 0; i < n; i++) {
			if (!stall[i]) {
				continue;
			}
			s.stall(i, v[i], dirs[i]);
			stallSince[i] = gt;
			changed = true;
			if (CraneRigProbeLog.on() && gt - stallLogTick[i] >= CraneRigProbeLog.JOINT_TICKS) {
				stallLogTick[i] = gt;
				CraneRigProbeLog.stall(worldPosition, i, s.kind(i), v[i], next[i], seen[i]);
			}
		}
		if (changed) {
			commanded("probe");
		}
	}

	/** One probe of joint i from joint values {@code from} to the same with v[i] = next (subtree of i). */
	private CraneRigProbe.Result probeStep(ServerLevel sl, int i, double[] from, double next) {
		int dir = (int) Math.signum(next - from[i]);
		// (code review 3: the rail is only counted for a step forward - back toward the base it is never needed)
		if (parts.get(i).kind == CraneRigLayout.TRAVEL && dir > 0
				&& !CraneRigProbeMath.railAllows(dir, next, railRun(parts.get(i).back), parts.get(i).back)) {
			// GAN-2: forward only while the heavy rail in front of the base reaches under the near foot's front cell
			return new CraneRigProbe.Result("end of the gantry rail", 0, 0, 0, false, 0L);
		}
		int facing = facing().get3DDataValue();
		CraneRigKinematics.Pose[] now = CraneRigKinematics.solve(facing, rows, from);
		double[] to = from.clone();
		to[i] = next;
		CraneRigKinematics.Pose[] then = CraneRigKinematics.solve(facing, rows, to);
		int[] parents = new int[parts.size()];
		for (int j = 0; j < parents.length; j++) {
			parents[j] = parts.get(j).parent;
		}
		if (parts.get(i).kind == CraneRigLayout.HOIST) {
			// RIG-5 review 2: the one HOIST "why blocked" - a load set down stops the rope first, at the first probe and at
			// every retry alike (else it would let out a step every retry and settle the hook onto the craft)
			CranePartEntity hook = boundPart(i);
			List<CraneRopeLeg> legs = ropes(i);
			if (hook != null && !legs.isEmpty() && CraneRigLift.loadResting(sl, worldPosition, hook, legs)) {
				return new CraneRigProbe.Result("load set down (every sling slack)", 0, 0, 0, false, 0L);
			}
		}
		java.util.Set<Integer> sub = CraneRigProbeMath.subtree(parents, i);
		// RIG-7: the hook is stopped by the craft it holds too (user 11-05: it sank into it); the boom is not stopped by a
		// craft hanging from it (the pseudo-contact pushes it away) but by one set down (it cannot be pushed: RIG-7 review 2)
		java.util.Set<Long> ignore = parts.get(i).kind == CraneRigLayout.HOIST ? java.util.Set.of() : hangingShips(sl, sub);
		return CraneRigProbe.probe(sl, this, sub, now, then, ignore);
	}

	/**
	 * GAN-2: heavy rail cells in a row along the front, one block below this base, from the cell under the seed on (as
	 * many as the travel can use: MAX_TRAVEL + the near foot; an unloaded chunk ends the row).
	 */
	int railRun(int foot) {
		if (level == null) {
			return 0;
		}
		Direction t = front();
		BlockPos under = worldPosition.below();
		int max = CraneRigLayout.MAX_TRAVEL + Math.max(1, foot);
		int n = 0;
		while (n < max && CraneRailBlock.railAt(level, under.relative(t, n + 1), t.getAxis())) {
			n++;
		}
		return n;
	}

	/** RIG-7: crafts held by the hooks among {@code rows} that hang (some sling taut), not the ones set down. */
	java.util.Set<Long> hangingShips(ServerLevel sl, java.util.Set<Integer> rows) {
		java.util.Set<Long> out = new java.util.HashSet<>();
		for (int r : rows) {
			if (r < 0 || r >= parts.size() || parts.get(r).kind != CraneRigLayout.HOIST) {
				continue;
			}
			CranePartEntity hook = boundPart(r);
			List<CraneRopeLeg> legs = ropes(r);
			if (hook != null && !legs.isEmpty() && !CraneRigLift.loadResting(sl, worldPosition, hook, legs)) {
				out.addAll(heldShips(r));
			}
		}
		return out;
	}

	/** RIG-4 / RIG-5: VS craft the hook of row i holds (RIG-7: ignored by the boom's probes while they hang). */
	java.util.Set<Long> heldShips(int i) {
		java.util.Set<Long> out = new java.util.HashSet<>();
		for (CraneRopeLeg leg : ropes(i)) {
			out.add(leg.shipId);
		}
		return out;
	}

	// ---- RIG-5 ropes -------------------------------------------------------------------------------------------------------

	/** Server: the sling ropes of row i's hook (mutable; an empty list for a row without any). */
	public List<CraneRopeLeg> ropes(int row) {
		while (ropes.size() <= row) {
			ropes.add(new ArrayList<>());
		}
		return ropes.get(row);
	}

	/** Server: every rope of row i lets go (the next lift tick withdraws what it published for it). */
	public void releaseRopes(int row) {
		ropes(row).clear();
	}

	/** Server: ropes or holders changed - synced through {@link #commanded} only (RIG-5 review 4), one rope probe line. */
	public void ropesChanged(String what) {
		if (level == null || level.isClientSide()) {
			return;
		}
		commanded("rope");
		if (CraneRigProbeLog.on()) {
			StringBuilder sb = new StringBuilder(what).append(" |");
			for (int i = 0; i < ropes.size(); i++) {
				for (CraneRopeLeg leg : ropes.get(i)) {
					sb.append(" hook ").append(i).append(" craft ").append(leg.shipId).append(" len ")
							.append(String.format(java.util.Locale.ROOT, "%.2f", leg.length));
				}
			}
			CraneRigProbeLog.line("rope", worldPosition, sb.toString());
		}
	}

	/** Client: the ropes and holders per hook from the last packet (null: none). */
	@Nullable
	public ListTag ropeSync() {
		return ropeSync;
	}

	private void releaseAllRopes() {
		lift.release();
		ropes.clear();
	}

	/** Server command: new target of joint i; returns where it will go (NaN: no such joint). */
	public double setJointTarget(int i, double target) {
		CraneRigServo s = commandServo(i);
		if (s == null) {
			return Double.NaN;
		}
		double d = s.setTarget(i, target);
		commanded("command");
		return d;
	}

	/** Server command: new speed of joint i (per second); returns the clamped speed (NaN: no such joint). */
	public double setJointSpeed(int i, double speed) {
		CraneRigServo s = commandServo(i);
		if (s == null) {
			return Double.NaN;
		}
		double v = s.setSpeed(i, speed);
		commanded("command");
		return v;
	}

	/** Server command: new limits of joint i (clamped to its hard range; a root with two infinities is unlimited). */
	public void setJointLimits(int i, double lo, double hi) {
		CraneRigServo s = commandServo(i);
		if (s != null) {
			s.setLimits(i, lo, hi);
			commanded("command");
		}
	}

	@Nullable
	private CraneRigServo commandServo(int i) {
		if (level == null || level.isClientSide() || !assembled || servo == null || i < 0 || i >= servo.size()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		return servo;
	}

	/**
	 * Server: the joint table changed - saved, sent (one packet per tick at most), and one joints probe line naming the
	 * cause (RIG-P; the lift's take-up sync every few ticks is periodic, so its line is limited like the moving line).
	 */
	private void commanded(String source) {
		syncAge = 0;
		setChanged();
		sendData();
		CraneRigServo s = servo;
		if (s != null && CraneRigProbeLog.on() && level != null) {
			long gt = level.getGameTime();
			if (!"lift".equals(source) || gt - jointsLogTick >= CraneRigProbeLog.PERIOD_TICKS) {
				jointsLogTick = gt;
				CraneRigProbeLog.joints(worldPosition, source, s);
			}
		}
	}

	private static CraneRigServo freshServo(List<CraneRigPart> table) {
		int[] kinds = new int[table.size()], reach = new int[table.size()], back = new int[table.size()];
		for (int i = 0; i < kinds.length; i++) {
			kinds[i] = table.get(i).kind;
			reach[i] = table.get(i).maxSlide;
			back[i] = table.get(i).back;
		}
		return new CraneRigServo(kinds, reach, back);
	}

	// ---- assemble / disassemble ----------------------------------------------------------------------------------------

	/** Server, empty-hand right click: assemble or put back on the next tick of this block entity (Create's bearing does). */
	public void requestToggle(ServerPlayer player) {
		toggleNextTick = true;
		toggleBy = player.getUUID();
	}

	/**
	 * RIG-6, server: the redstone front changed (CraneBaseBlock.tick) - assembled when on, put back when off, in this
	 * block entity's own tick (later in the same server tick). Only noted here; nothing is sent.
	 */
	public void requestAssembly(boolean want) {
		assemblyWant = want;
	}

	@Override
	@Nullable
	public com.simibubi.create.content.contraptions.AssemblyException getLastAssemblyException() {
		return lastException;
	}

	@Override
	public boolean addToGoggleTooltip(List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
		boolean kinetic = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return addExceptionToTooltip(tooltip) || kinetic;
	}

	/** Server: assemble, or put the crane back; {@code player} (may be null) is told in the chat. */
	public void toggle(@Nullable ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		CraneRigAssembler.Outcome o;
		try {
			o = assembled
					? CraneRigAssembler.disassemble(sl, worldPosition, facing(), parts, jointValue(0), boundNow(), false, glue)
					: CraneRigAssembler.assemble(sl, worldPosition, facing());
		} catch (RuntimeException e) {
			// a bug in the assembler must not take the whole server down from this tick (11-04 crash); logged in full
			// (ERROR, with the stack) and reported as a failure - the bug itself is fixed where it is
			CraneRigProbeLog.error(worldPosition, assembled ? "putting back" : "assembly", e);
			o = new CraneRigAssembler.Outcome(null, CraneRigAssembler.msg("internal_error"));
		}
		// the failure stays on the block for Create's goggles, as on a bearing (cleared by the next success)
		lastException = o.ok() ? null : new com.simibubi.create.content.contraptions.AssemblyException(o.message());
		if (o.ok()) {
			// RIG-5: withdraw what the hooks published, then let the ropes go (assembly starts without any)
			releaseAllRopes();
			// the glue as built while assembled; none once put back (it is in the world again)
			glue.clear();
			glue.addAll(o.glue());
			setTable(o.parts());
			servo = assembled ? freshServo(parts) : null;
			bound.clear();
			java.util.Arrays.fill(driveApplied, 0.0F);
			syncAge = 0;
			setChanged();
		}
		sendData();
		// in the chat, not only above the hotbar (11-04 user: "右键没反应" - the action bar line was easy to miss)
		if (player != null) {
			player.displayClientMessage(o.message(), false);
		}
	}

	private final CranePartMotion partMotion=new CranePartMotion();
    private double partReach;
    double partReach() {return partReach;}

    private void setTable(List<CraneRigPart> table) {
		parts.clear();
		parts.addAll(table);
		assembled = !parts.isEmpty();
		rows = CraneRigPart.rows(parts);
        double[] lengths=new double[parts.size()];
        partReach=0;
        for (int i=0;i<parts.size();i++) {
            CraneRigPart p=parts.get(i);
            boolean parent=p.parent>=0 && p.parent<i;
            BlockPos origin=parent ? parts.get(p.parent).pivotRel : BlockPos.ZERO;
            boolean hook=p.kind==CraneRigLayout.HOIST;
            double slide=hook ? 1+com.yourname.radaraddon.crane.CraneHoistMath.REACH : Math.max(p.back,p.maxSlide);
            lengths[i]=(parent ? lengths[p.parent]:0)+slide+Math.sqrt(origin.distSqr(hook ? p.jointRel:p.pivotRel));
            partReach=Math.max(partReach,lengths[i]);
        }
		unloadedLogged = 0L;
	}

	// ---- tick ------------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (toggleNextTick && level instanceof ServerLevel sl) {
			toggleNextTick = false;
			toggle(toggleBy == null ? null : sl.getServer().getPlayerList().getPlayer(toggleBy));
			toggleBy = null;
		}
		if (assemblyWant != null && level instanceof ServerLevel) {
			// RIG-6: the redstone front, after a player's click of the same tick; only when it differs (no player to
			// tell: a failure stays on the block for the goggles)
			boolean want = assemblyWant;
			assemblyWant = null;
			if (CraneRigProbeLog.on()) {
				CraneRigProbeLog.line("assemble", worldPosition, "redstone " + (want ? "on" : "off")
						+ (want == assembled ? ": already " + (assembled ? "assembled" : "put back") : ""));
			}
			if (want != assembled) {
				toggle(null);
			}
		}
		CraneRigServo s = servo;
		if (level == null || !assembled || s == null || s.size() != parts.size()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		// RIG-9: this side's climbable ropes come from the cranes seen here
		com.yourname.radaraddon.crane.CraneRopeClimb.track(this);
		// after the entities ticked (both sides): servos, then the kinematics, then every claimed part
		boolean client = level.isClientSide();
		if (!client) {
			drive(s);
			probe(s);
		}
		boolean hold = client && ++quietTicks > HEARTBEAT_TICKS && s.moving();
		if (client && hold != holding) {
			holding = hold;
			if (CraneRigProbeLog.on()) {
				CraneRigProbeLog.heartbeat(worldPosition, hold, quietTicks);
			}
		}
		CraneRigFollow f = follow;
		if (client && f != null) {
			// RIG-S2 (user 11-10): the client follows the server's progress, it does not run ahead of a slow server
			if (!hold) {
				f.tick(s);
			}
		} else if (!hold) {
			s.step();
		}
		CraneRigKinematics.Pose[] pose = CraneRigKinematics.solve(facing().get3DDataValue(), rows, s.values());
		boolean resync=partMotion.resync(level,worldPosition);
        rebind(pose,resync);
		for (int i = 0; i < parts.size(); i++) {
			WeakReference<CranePartEntity> ref = bound.get(parts.get(i).id);
			CranePartEntity e = ref == null ? null : ref.get();
			if (e != null && e.isAlive()) {
				double[] a = pose[i].anchor;
				if (worldPosition.equals(e.owner()) && e.level()==level)
                    e.followPose(new Vec3(worldPosition.getX()+a[0],worldPosition.getY()+a[1],worldPosition.getZ()+a[2]),
                            pose[i].q,resync);
			}
		}
		// RIG-9 review 1: a player holding one of our ropes is carried right after the parts moved (client)
		com.yourname.radaraddon.crane.CraneRopeClimb.posed(this);
		if (!client && level instanceof ServerLevel sl) {
			// RIG-5, after the parts were posed: hooks publish to the rope physics; slings taken up when hauling at the top
			try {
				if (lift.tick(sl, this, driveApplied[CraneRigLayout.HOIST] > 0.0F)) {
					commanded("lift");
				}
				if (sl.getGameTime() % 10L == 0L) {
					com.yourname.radaraddon.crane.CraneRopeOps.tickHeld(sl, this, () -> ropesChanged("rope dropped"));
				}
			} catch (Throwable t) {
				CraneRigProbeLog.warnOnce("crane rig lift", t);
			}
		}
		if (!client) {
			boolean moving = s.moving();
			if (moving && ++syncAge >= SYNC_TICKS) {
				syncAge = 0;
				setChanged();
				sendData();
				if (CraneRigProbeLog.on()) {
					jointsLogTick = level.getGameTime();
					CraneRigProbeLog.joints(worldPosition, "moving", s);
				}
			} else if (!moving && wasMoving) {
				// stopped: saved where it stopped, and the client told once more (review 5)
				syncAge = 0;
				setChanged();
				sendData();
				if (CraneRigProbeLog.on()) {
					CraneRigProbeLog.joints(worldPosition, "stopped", s);
				}
			}
			wasMoving = moving;
		}
	}

	/** RIG-S1: unbound rows are looked up this often (ticks), the client within this far of where the part should be. */
	static final int REBIND_TICKS = 10;
	static final double REBIND_REACH = 16.0;
	/** RIG-S1, server: rows whose part was seen in a chunk not loaded here (logged once per row and assembly). */
	private long unloadedLogged;

	/**
	 * RIG-S1 (user 11-06, crane on a VS ship: boom head adrift and twitching, the rope not climbable after rejoining): a
	 * part only claims its row from its own tick, and a part entity in a chunk this side has not loaded does not tick -
	 * a client gets only the ship chunks VS sends (the ones with blocks), so a boom run out past the hull lost its tip
	 * and hook there (the client log after rejoining claimed rows 0 and 1 only). The base looks such a row's entity up
	 * itself: the server by UUID, the client near where the part should be. Server: a part in a chunk not loaded here is
	 * not ticked or sent to players - logged once per row (evidence; this does not load chunks).
	 */
	private void rebind(CraneRigKinematics.Pose[] pose,boolean force) {
		if (level == null || !force && level.getGameTime() % REBIND_TICKS != 0L) {
			return;
		}
		boolean client = level.isClientSide();
		for (int i = 0; i < parts.size() && i < pose.length; i++) {
			UUID id = parts.get(i).id;
			WeakReference<CranePartEntity> ref = bound.get(id);
			CranePartEntity have = ref == null ? null : ref.get();
			if (have!=null && have.isAlive() && have.level()==level && worldPosition.equals(have.owner())) {
				if (!client && i < 64 && (unloadedLogged & (1L << i)) == 0L
						&& !level.isLoaded(BlockPos.containing(have.getX() + 0.5, have.getY() + 0.5, have.getZ() + 0.5))) {
					unloadedLogged |= 1L << i;
					if (CraneRigProbeLog.on()) {
						CraneRigProbeLog.line("chunk", worldPosition, String.format(java.util.Locale.ROOT,
								"part row %d entity %d at %s is in a chunk not loaded on the server (no ship blocks there?): it is"
										+ " not ticked or sent to players while there", i, have.getId(),
								BlockPos.containing(have.getX(), have.getY(), have.getZ()).toShortString()));
					}
				}
				continue;
			}
			CranePartEntity found = null;
			if (level instanceof ServerLevel sl) {
				if (sl.getEntity(id) instanceof CranePartEntity e && e.isAlive()) {
					found = e;
				}
			} else {
				double[] a = pose[i].anchor;
				net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(worldPosition.getX() + a[0],
						worldPosition.getY() + a[1], worldPosition.getZ() + a[2], worldPosition.getX() + a[0] + 1.0,
						worldPosition.getY() + a[1] + 1.0, worldPosition.getZ() + a[2] + 1.0).inflate(REBIND_REACH);
				for (CranePartEntity e : level.getEntitiesOfClass(CranePartEntity.class, box,
						c -> c.isAlive() && id.equals(c.getUUID()))) {
					found = e;
					break;
				}
			}
			if (found!=null && bind(found)) {
				if (CraneRigProbeLog.on()) {
					CraneRigProbeLog.line("claim", worldPosition, String.format(java.util.Locale.ROOT,
							"row %d part %s entity %d bound by the base (%s): it had not claimed itself - not ticking here", i, id,
							found.getId(), client ? "client" : "server"));
				}
			}
		}
	}

	/** Broken (Create calls this only when not unloading the chunk): the parts go back into the world. */
	@Override
	public void remove() {
		super.remove();
		if (level instanceof ServerLevel sl && assembled && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			releaseAllRopes();
			try {
				CraneRigAssembler.disassemble(sl, worldPosition, facing(), parts, jointValue(0), boundNow(), true, glue);
			} catch (RuntimeException e) {
				// as toggle (11-04 review): a throw here must not take the server down with the broken block; logged in full
				CraneRigProbeLog.error(worldPosition, "putting back (base broken)", e);
			}
			glue.clear();
			setTable(List.of());
			servo = null;
			bound.clear();
			java.util.Arrays.fill(driveApplied, 0.0F);
		}
	}

	private Map<UUID, CranePartEntity> boundNow() {
		Map<UUID, CranePartEntity> out = new HashMap<>();
		for (Map.Entry<UUID, WeakReference<CranePartEntity>> e : bound.entrySet()) {
			CranePartEntity p = e.getValue().get();
			if (p != null) {
				out.put(e.getKey(), p);
			}
		}
		return out;
	}

	// ---- save / sync -----------------------------------------------------------------------------------------------------

	@Override
	protected void write(CompoundTag compound, boolean clientPacket) {
		super.write(compound, clientPacket);
		if (clientPacket) {
			com.simibubi.create.content.contraptions.AssemblyException.write(compound, lastException);
		}
		if (clientPacket && level != null) {
			compound.putLong(NBT_SERVER_TIME, level.getGameTime());
		}
		compound.putBoolean(NBT_ASSEMBLED, assembled);
		compound.put(NBT_PARTS, CraneRigPart.saveAll(parts));
		CraneRigServo s = servo;
		if (s != null) {
			ListTag l = new ListTag();
			for (int i = 0; i < s.size(); i++) {
				CompoundTag t = new CompoundTag();
				t.putDouble("V", s.value(i));
				t.putDouble("T", s.target(i));
				t.putDouble("S", s.speed(i));
				if (Double.isFinite(s.min(i)) || Double.isFinite(s.max(i))) {
					t.putDouble("Lo", s.min(i));
					t.putDouble("Hi", s.max(i));
				}
				if (s.stalled(i)) {
					t.putDouble("Sa", s.stallAt(i));
					t.putDouble("Sd", s.stallDir(i));
				}
				l.add(t);
			}
			compound.put(NBT_JOINTS, l);
		}
		if (clientPacket) {
			// RIG-5: same format as the turret's TelHookRopes (CraneRopeHolding, CraneCableRenderer)
			List<UUID> hooks = new ArrayList<>();
			List<List<CraneRopeLeg>> legs = new ArrayList<>();
			for (int i = 0; i < parts.size(); i++) {
				if (parts.get(i).kind == CraneRigLayout.HOIST) {
					hooks.add(parts.get(i).id);
					legs.add(i < ropes.size() ? ropes.get(i) : List.of());
				}
			}
			compound.put(NBT_ROPES, com.yourname.radaraddon.crane.CraneRopeOps.writeSync(hooks, legs));
		} else {
			ListTag saved = new ListTag();
			for (int i = 0; i < ropes.size(); i++) {
				if (!ropes.get(i).isEmpty()) {
					CompoundTag t = new CompoundTag();
					t.putInt("Row", i);
					t.put("Legs", CraneRopeLeg.saveAll(ropes.get(i)));
					saved.add(t);
				}
			}
			compound.put(NBT_LEGS, saved);
			ListTag g = new ListTag();
			for (net.minecraft.world.phys.AABB b : glue) {
				CompoundTag t = new CompoundTag();
				t.putDouble("X0", b.minX);
				t.putDouble("Y0", b.minY);
				t.putDouble("Z0", b.minZ);
				t.putDouble("X1", b.maxX);
				t.putDouble("Y1", b.maxY);
				t.putDouble("Z1", b.maxZ);
				g.add(t);
			}
			compound.put(NBT_GLUE, g);
		}
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		super.read(compound, clientPacket);
		if (clientPacket) {
			lastException = com.simibubi.create.content.contraptions.AssemblyException.read(compound);
		}
		List<UUID> before = parts.stream().map(p -> p.id).toList();
		List<CraneRigPart> loaded = compound.contains(NBT_PARTS, Tag.TAG_LIST)
				? CraneRigPart.loadAll(compound.getList(NBT_PARTS, Tag.TAG_COMPOUND)) : List.of();
		setTable(loaded);
		assembled = compound.getBoolean(NBT_ASSEMBLED) && !parts.isEmpty();
		bound.keySet().removeIf(id -> parts.stream().noneMatch(p -> p.id.equals(id)));
		if (clientPacket) {
			ropeSync = compound.contains(NBT_ROPES, Tag.TAG_LIST) ? compound.getList(NBT_ROPES, Tag.TAG_COMPOUND) : null;
			// RIG-5 review 1: the client cancels a rope holder's local placing / screens (as the turret's read does)
			com.yourname.radaraddon.crane.CraneRopeHolding.noteSync(worldPosition, ropeSync == null ? new ListTag() : ropeSync);
		} else {
			ropes.clear();
			ListTag saved = compound.contains(NBT_LEGS, Tag.TAG_LIST) ? compound.getList(NBT_LEGS, Tag.TAG_COMPOUND) : new ListTag();
			for (int k = 0; k < saved.size(); k++) {
				CompoundTag t = saved.getCompound(k);
				int row = t.getInt("Row");
				if (row >= 0 && row < parts.size() && parts.get(row).kind == CraneRigLayout.HOIST) {
					ropes(row).addAll(CraneRopeLeg.loadAll(t.getList("Legs", Tag.TAG_COMPOUND)));
				}
			}
			glue.clear();
			ListTag g = compound.contains(NBT_GLUE, Tag.TAG_LIST) ? compound.getList(NBT_GLUE, Tag.TAG_COMPOUND) : new ListTag();
			for (int k = 0; k < g.size(); k++) {
				CompoundTag t = g.getCompound(k);
				glue.add(new net.minecraft.world.phys.AABB(t.getDouble("X0"), t.getDouble("Y0"), t.getDouble("Z0"),
						t.getDouble("X1"), t.getDouble("Y1"), t.getDouble("Z1")));
			}
		}
		if (!assembled) {
			servo = null;
			follow = null;
			return;
		}
		CraneRigServo got = freshServo(parts);
		ListTag l = compound.contains(NBT_JOINTS, Tag.TAG_LIST) ? compound.getList(NBT_JOINTS, Tag.TAG_COMPOUND) : new ListTag();
		for (int i = 0; i < got.size() && i < l.size(); i++) {
			CompoundTag t = l.getCompound(i);
			got.load(i, num(t, "V"), num(t, "T"), num(t, "S"), num(t, "Lo"), num(t, "Hi"));
			got.loadStall(i, num(t, "Sa"), num(t, "Sd"));
		}
		long serverTime = compound.contains(NBT_SERVER_TIME, Tag.TAG_LONG) ? compound.getLong(NBT_SERVER_TIME) : CraneRigFollow.NO_TIME;
		if (clientPacket) {
			quietTicks = 0;
		}
		CraneRigServo mine = servo;
		boolean first = mine == null || mine.size() != got.size() || !before.equals(parts.stream().map(p -> p.id).toList());
		if (clientPacket && !first) {
			// client: targets / speeds / limits from the server, values only past the threshold (TK-005)
			double[] clientWas = mine.values();
			int mask = mine.resync(got, false);
			if (mask != 0 && CraneRigProbeLog.on() && level != null) {
				long gt = level.getGameTime();
				if (gt - resyncLogTick >= CraneRigProbeLog.RESYNC_TICKS) {
					resyncLogTick = gt;
					CraneRigProbeLog.resync(worldPosition, mask, clientWas, mine, resyncSkipped);
					resyncSkipped = 0;
				} else {
					resyncSkipped++;
				}
			}
			// RIG-S2: the packet as sent becomes this crane's prediction of the server
			if (follow == null) {
				follow = new CraneRigFollow();
			}
			follow.onPacket(got, serverTime, System.nanoTime());
		} else {
			servo = got;
			if (clientPacket) {
				follow = new CraneRigFollow();
				follow.onPacket(got.copy(), serverTime, System.nanoTime());
			}
		}
	}

	private static double num(CompoundTag t, String key) {
		return t.contains(key, Tag.TAG_DOUBLE) ? t.getDouble(key) : Double.NaN;
	}
}
