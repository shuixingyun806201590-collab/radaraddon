package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.yourname.radaraddon.crane.TelescopicBoomMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;

/**
 * 被一级转台吃进去的二级 {@code ordinance_tel} 伺服。不是方块实体。
 * <p>
 * 平移级（PL-011 伸缩臂，{@link #boom()}）：实体旋转轴为 null，"角度"是沿 {@link #travel()} 的伸出量（格），
 * 限位在 [0, reach] 内，速度单位格/秒；伸出时不越过服务端探测到的 {@link #setForwardLimit 前方空闲量}。
 */
public final class OrdinanceTelNestControl implements IControlContraption {

	static final String NBT_DRIVEN = "TelNestDriven";

	private final BlockPos controllerPos;
	private boolean yawAxis;
	/** Luffing level (PL-011 boom luff hinge): turns about a horizontal axis like a nested TEL, never an aim axis. */
	private boolean luff;
	/** Luff defaults: limits (deg) and slew (deg/s), used while the hinge carries no saved values. */
	public static final float LUFF_LIMIT = 80.0F, LUFF_SLEW = 15.0F;
	/** Fresh hinge: how far below level the boom may go (the up side gets LUFF_LIMIT). */
	public static final float LUFF_DOWN = 10.0F;
	/** Linear level (telescopic boom): direction of positive offset in the host frame; null for a turning level. */
	@Nullable
	private Direction travel;
	/** Linear level: full extension (boom sections N). */
	private float reach;
	/** Linear level, server: last free offset ahead (obstruction probe), +inf when not extending. Not saved. */
	private float forwardLimit = Float.POSITIVE_INFINITY;
	/** Linear level: redstone 0-15 maps to the extension (edge-triggered); last seen signal, -1 = none yet. */
	private boolean redstone = true;
	private int lastSignal = -1;
	/**
	 * Hoist level (BOOM-3 crane hook): a linear level like the boom, in blocks of rope, but the entity's own turn is the
	 * plumb angle (OrdinanceTelNestOps sets it every tick from the host's pose), so the servo never writes the entity.
	 */
	private boolean hoist;
	static final String NBT_HOIST_LEN = "TelHoistLen";
	/** Crane cargo level (BOOM-3 C2): held at a fixed angle (limits pinned there); never aimed, never driven. */
	private boolean cargo;
	static final String NBT_CARGO = "TelCargo";
	private float target;
	private float angle;
	/** Value before the last servo step: a hoist's rope length is interpolated with it for rendering. */
	private float prevAngle;
	/** Saved rope length read before the controller knew it is a hoist (NaN: none); applied by makeHoist. */
	private float savedLength = Float.NaN;
	/** LIFT: sling ropes from this hook to VS craft (up to CraneRopeOps.MAX_LEGS), saved as TelHookLegs. */
	private final java.util.List<com.yourname.radaraddon.crane.CraneRopeLeg> ropes = new java.util.ArrayList<>();
	static final String NBT_HOOK_LEGS = "TelHookLegs";
	/** LIFT: a haul-in command (seat key / drive block) holds this many ticks unless renewed. */
	static final long HAUL_HOLD_TICKS = 20L;
	/** LIFT: hauling in until this game tick; at the top the hook then takes up its slings (CraneLiftOps). Not saved. */
	private long haulUntil = Long.MIN_VALUE;
	/**
	 * Linear level stopped by an obstruction while growing (boom out / rope paid out): commands that way are held off
	 * until the server's probe sees the way clear again, so a drive or held key does not make the client lurch out and
	 * snap back every tick (user 11-03: "伸缩会原地来回鬼畜"). Not saved.
	 */
	private boolean stalled;
	private long stalledAt;
	private float slew = OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS;
	private float min = -180.0F;
	private float max = 180.0F;
	private boolean driven;
	/** Weak: this controller is the value of a WeakHashMap keyed by the entity; a strong link would pin dead children. */
	private WeakReference<ControlledContraptionEntity> entity = new WeakReference<>(null);

	public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt) {
		this.controllerPos = controllerPos == null ? BlockPos.ZERO : controllerPos.immutable();
		this.cargo = nbt != null && nbt.getBoolean(NBT_CARGO);
		this.yawAxis = yawAxis && !cargo;
		if (nbt != null) {
			if (nbt.contains("TelSlew")) {
				slew = Mth.clamp(nbt.getFloat("TelSlew"), OrdinanceTelBlockEntity.MIN_SLEW_DPS,
						OrdinanceTelBlockEntity.MAX_SLEW_DPS);
			}
			if (nbt.contains("TelMin") || nbt.contains("TelMax")) {
				min = nbt.contains("TelMin") ? nbt.getFloat("TelMin") : -180.0F;
				max = nbt.contains("TelMax") ? nbt.getFloat("TelMax") : 180.0F;
			}
			if (nbt.contains("Angle")) {
				angle = nbt.getFloat("Angle");
				target = angle;
			}
			if (nbt.contains(NBT_DRIVEN)) {
				target = clamp(nbt.getFloat("TelTarget"));
				driven = nbt.getBoolean(NBT_DRIVEN);
			}
			if (nbt.contains(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE)) {
				// a boom's saved flag survives a controller made before the boom link was known (late makeBoom)
				redstone = nbt.getBoolean(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE);
			}
			if (nbt.contains(NBT_HOIST_LEN)) {
				// same for a hoist's rope (late makeHoist)
				savedLength = nbt.getFloat(NBT_HOIST_LEN);
			}
			if (nbt.contains(NBT_HOOK_LEGS)) {
				ropes.addAll(com.yourname.radaraddon.crane.CraneRopeLeg.loadAll(
						nbt.getList(NBT_HOOK_LEGS, net.minecraft.nbt.Tag.TAG_COMPOUND)));
			}
		}
	}

	/**
	 * {@code travel} null: a turning level (same as the 3-argument form). Non-null: a boom level (PL-011) of
	 * {@code sections} sections; the same keys are read in blocks and clamped to [0, sections].
	 */
	public OrdinanceTelNestControl(BlockPos controllerPos, boolean yawAxis, CompoundTag nbt, @Nullable Direction travel,
			int sections) {
		this(controllerPos, travel == null && yawAxis, travel == null ? nbt : null);
		if (travel == null) {
			return;
		}
		makeBoom(travel, sections);
		if (nbt == null) {
			return;
		}
		if (nbt.contains("TelSlew")) {
			setSlew(nbt.getFloat("TelSlew"));
		}
		if (nbt.contains("TelMin") || nbt.contains("TelMax")) {
			setLimits(nbt.contains("TelMin") ? nbt.getFloat("TelMin") : 0.0F,
					nbt.contains("TelMax") ? nbt.getFloat("TelMax") : reach);
		}
		if (nbt.contains(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE)) {
			redstone = nbt.getBoolean(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE);
		}
		if (nbt.contains("Angle")) {
			angle = clamp(nbt.getFloat("Angle"));
			target = angle;
		}
		if (nbt.contains(NBT_DRIVEN)) {
			target = clamp(nbt.getFloat("TelTarget"));
			driven = nbt.getBoolean(NBT_DRIVEN);
		}
	}

	/** Saved with the child entity (writeSeatNbt), so a reload keeps this child's own target / slew / limits. */
	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putFloat("TelTarget", target);
		t.putFloat("TelSlew", slew);
		t.putFloat("TelMin", min);
		t.putFloat("TelMax", max);
		t.putBoolean(NBT_DRIVEN, driven);
		if (boom()) {
			t.putBoolean(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE, redstone);
		}
		if (hoist) {
			// the entity's saved Angle is the plumb turn, so the rope length is kept here
			t.putFloat(NBT_HOIST_LEN, angle);
		}
		if (cargo) {
			t.putBoolean(NBT_CARGO, true);
		}
		if (!ropes.isEmpty()) {
			t.put(NBT_HOOK_LEGS, com.yourname.radaraddon.crane.CraneRopeLeg.saveAll(ropes));
		}
		return t;
	}

	/**
	 * Turn this into a linear level (telescopic boom): offset along {@code dir} in [0, sections] blocks. Also used when the
	 * client only learns that a child is linear after its controller exists (child spawned before its host).
	 */
	public void makeBoom(Direction dir, int sections) {
		boolean fresh = travel == null;
		travel = dir;
		yawAxis = false;
		reach = TelescopicBoomMath.reach(sections);
		if (fresh) {
			// still the turret defaults (a controller made before the client knew): switch to the boom's; saved values stay
			if (slew == OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS) {
				slew = TelescopicBoomMath.DEFAULT_SLEW;
			}
			if (min == -180.0F && max == 180.0F) {
				min = 0.0F;
				max = reach;
			}
		}
		setLimits(min, max);
		setSlew(slew);
	}

	/**
	 * Turn this into a luffing level (boom luff hinge): a turning level that the aim never drives, only the GUI, CC and
	 * the seat's luff keys. Also used when the client learns it late. Saved / synced values stay.
	 */
	public void makeLuff() {
		if (luff) {
			return;
		}
		luff = true;
		yawAxis = false;
		if (slew == OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS) {
			slew = LUFF_SLEW;
		}
		if (min == -180.0F && max == 180.0F) {
			setLimits(-LUFF_LIMIT, LUFF_LIMIT);
		}
	}

	public boolean luff() {
		return luff;
	}

	/**
	 * Turn this into a hoist level (crane hook under a boom head): rope length in blocks, [0, REACH], default limits
	 * [0, DEFAULT_MAX]. Also used when the client learns it late. Saved / synced values stay; a fresh controller (still on
	 * turret defaults) starts with the rope fully up.
	 */
	public void makeHoist() {
		if (hoist) {
			return;
		}
		hoist = true;
		yawAxis = false;
		reach = com.yourname.radaraddon.crane.CraneHoistMath.REACH;
		if (slew == OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS) {
			slew = com.yourname.radaraddon.crane.CraneHoistMath.DEFAULT_SLEW;
		}
		if (min == -180.0F && max == 180.0F) {
			min = 0.0F;
			max = com.yourname.radaraddon.crane.CraneHoistMath.DEFAULT_MAX;
		}
		// the rope, not the entity's (plumb) angle: the saved length, else fully up
		angle = clamp(Float.isNaN(savedLength) ? 0.0F : savedLength);
		setLimits(min, max);
		setSlew(slew);
		prevAngle = angle;
		if (!driven) {
			target = angle;
		}
	}

	public boolean hoist() {
		return hoist;
	}

	/**
	 * Controller of a crane cargo level held at {@code angle} (limits pinned there, so a reload or a sync keeps it). Only
	 * OrdinanceTelCargoOps makes one, for an entity it builds itself (nothing saved to restore yet); reloads go through
	 * controlFor, which reads the saved TelCargo flag.
	 */
	public static OrdinanceTelNestControl cargo(BlockPos controllerPos, float angle) {
		CompoundTag t = new CompoundTag();
		float a = Mth.wrapDegrees(angle);
		t.putBoolean(NBT_CARGO, true);
		t.putFloat("TelMin", a);
		t.putFloat("TelMax", a);
		t.putFloat("Angle", a);
		return new OrdinanceTelNestControl(controllerPos, false, t);
	}

	public boolean cargo() {
		return cargo;
	}

	/** LIFT: this hook's sling ropes (mutable; the server's CraneRopeOps edits it, then the turret packet syncs it). */
	public java.util.List<com.yourname.radaraddon.crane.CraneRopeLeg> ropes() {
		return ropes;
	}

	/** LIFT: a hoist is told to haul in ({@code on}) or not, at {@code gameTime}; the command lapses after HAUL_HOLD_TICKS. */
	public void setHaul(boolean on, long gameTime) {
		haulUntil = on ? gameTime + HAUL_HOLD_TICKS : Long.MIN_VALUE;
	}

	/** LIFT: a haul-in command is live at {@code gameTime}. */
	public boolean hauling(long gameTime) {
		return hoist && gameTime <= haulUntil;
	}

	/** Server: the level was stopped by an obstruction while growing, at {@code gameTime}. */
	public void stall(long gameTime) {
		stalled = true;
		stalledAt = gameTime;
	}

	public void clearStall() {
		stalled = false;
	}

	public boolean stalled() {
		return stalled;
	}

	public long stalledAt() {
		return stalledAt;
	}

	/** Boom or hoist: values in blocks, linear servo. */
	public boolean linear() {
		return boom() || hoist;
	}

	/** Hoist rope length (blocks) between the last two servo steps, for rendering. */
	public float lengthAt(float partialTicks) {
		return Mth.lerp(partialTicks, prevAngle, angle);
	}

	@Nullable
	public Direction travel() {
		return travel;
	}

	public boolean boom() {
		return travel != null;
	}

	public float reach() {
		return reach;
	}

	public boolean redstone() {
		return redstone;
	}

	public void setRedstone(boolean on) {
		redstone = on;
	}

	/** Server, linear: edge-triggered redstone; returns true when the target was changed. */
	public boolean redstoneSignal(int signal) {
		if (!boom() || !redstone) {
			return false;
		}
		int prev = lastSignal;
		lastSignal = signal;
		if (prev < 0 || prev == signal) {
			// the first reading after spawn / load only records the level: a reload must not override the GUI
			return false;
		}
		setTarget(TelescopicBoomMath.redstoneTarget(signal, min, max));
		return true;
	}

	/** Server, linear: the farthest offset the obstruction probe found free this tick (+inf: no limit). */
	public void setForwardLimit(float offset) {
		forwardLimit = offset;
	}

	/** Server, linear: stopped by an obstruction - drop the rest of the travel (the client stops on the next packet). */
	public void stopHere() {
		target = angle;
	}

	public void load(CompoundTag t) {
		if (t == null) {
			return;
		}
		if (t.contains("TelSlew")) {
			setSlew(t.getFloat("TelSlew"));
		}
		if (t.contains("TelMin") && t.contains("TelMax")) {
			setLimits(t.getFloat("TelMin"), t.getFloat("TelMax"));
		}
		if (t.contains(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE)) {
			redstone = t.getBoolean(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE);
		}
		if (t.getBoolean(NBT_CARGO)) {
			cargo = true;
			yawAxis = false;
		}
		if (t.contains(NBT_HOOK_LEGS)) {
			ropes.clear();
			ropes.addAll(com.yourname.radaraddon.crane.CraneRopeLeg.loadAll(t.getList(NBT_HOOK_LEGS, net.minecraft.nbt.Tag.TAG_COMPOUND)));
		}
		if (t.contains(NBT_HOIST_LEN)) {
			savedLength = t.getFloat(NBT_HOIST_LEN);
			if (hoist) {
				angle = clamp(savedLength);
				prevAngle = angle;
			}
		}
		target = clamp(t.getFloat("TelTarget"));
		driven = t.getBoolean(NBT_DRIVEN);
	}

	/** Server servo state as the client sees it: target, angle, slew, min, max (OrdinanceTelBlockEntity nest sync). */
	public void applySync(float[] s, float resnap) {
		setSlew(s[2]);
		setLimits(s[3], s[4]);
		target = clamp(s[0]);
		float off = linear() ? Math.abs(angle - s[1]) : Math.abs(Mth.wrapDegrees(angle - s[1]));
		if (off > (linear() ? TelescopicBoomMath.RESNAP : resnap)) {
			angle = clamp(s[1]);
			prevAngle = angle;
		}
	}

	/** Follow the entity's angle without dropping the target (restored children keep slewing to it). */
	public void adoptAngle(float deg) {
		this.angle = clamp(deg);
	}

	public boolean yawAxis() {
		return yawAxis;
	}

	public float angle() {
		return angle;
	}

	public boolean driven() {
		return driven;
	}

	public float target() {
		return target;
	}

	public float slew() {
		return slew;
	}

	public float min() {
		return min;
	}

	public float max() {
		return max;
	}

	public void setSlew(float dps) {
		if (linear()) {
			this.slew = TelescopicBoomMath.clampSlew(dps);
			return;
		}
		this.slew = Mth.clamp(dps, OrdinanceTelBlockEntity.MIN_SLEW_DPS, OrdinanceTelBlockEntity.MAX_SLEW_DPS);
	}

	public void setLimits(float minDeg, float maxDeg) {
		if (linear()) {
			float[] lim = TelescopicBoomMath.clampLimits(minDeg, maxDeg, reach);
			this.min = lim[0];
			this.max = lim[1];
			this.target = clamp(this.target);
			this.angle = clamp(this.angle);
			return;
		}
		this.min = Mth.clamp(minDeg, -180.0F, 180.0F);
		this.max = Mth.clamp(maxDeg, -180.0F, 180.0F);
		if (this.max < this.min) {
			float t = this.min;
			this.min = this.max;
			this.max = t;
		}
		this.target = clamp(this.target);
		this.angle = clamp(this.angle);
	}

	public void setTarget(float deg) {
		this.target = clamp(deg);
		this.driven = true;
	}

	public void snapTo(float deg) {
		this.angle = clamp(deg);
		this.target = this.angle;
		this.prevAngle = this.angle;
	}

	public void holdFrozen() {
		prevAngle = angle;
		if (hoist) {
			// the entity's turn is the plumb angle, set by the tree tick
			return;
		}
		ControlledContraptionEntity e = entity.get();
		if (e != null && e.isAlive()) {
			e.setAngle(angle);
		}
	}

	public void tickServo() {
		prevAngle = angle;
		if (linear()) {
			angle = TelescopicBoomMath.step(angle, target, slew, min, max, forwardLimit);
			forwardLimit = Float.POSITIVE_INFINITY;
			ControlledContraptionEntity e = hoist ? null : entity.get();
			if (e != null && e.isAlive()) {
				e.setAngle(angle);
			}
			return;
		}
		float dest = clamp(target);
		float diff;
		if ((max - min) < 359.0F) {
			diff = dest - angle;
		} else {
			diff = AngleHelper.getShortestAngleDiff(angle, dest);
		}
		float step = slew / 20.0F;
		angle += Mth.clamp(diff, -step, step);
		if ((max - min) < 359.0F) {
			angle = Mth.clamp(angle, min, max);
		} else {
			angle = Mth.wrapDegrees(angle);
		}
		ControlledContraptionEntity e = entity.get();
		if (e != null && e.isAlive()) {
			e.setAngle(angle);
		}
	}

	private float clamp(float deg) {
		if (linear()) {
			return Mth.clamp(deg, min, max);
		}
		if ((max - min) < 359.0F) {
			return Mth.clamp(deg, min, max);
		}
		return Mth.wrapDegrees(deg);
	}

	@Override
	public boolean isAttachedTo(AbstractContraptionEntity contraption) {
		return contraption != null && entity.get() == contraption;
	}

	@Override
	public void attach(ControlledContraptionEntity contraption) {
		this.entity = new WeakReference<>(contraption);
	}

	@Override
	public void onStall() {
	}

	@Override
	public boolean isValid() {
		ControlledContraptionEntity e = entity.get();
		return e != null && e.isAlive();
	}

	@Override
	public BlockPos getBlockPosition() {
		return controllerPos;
	}
}
