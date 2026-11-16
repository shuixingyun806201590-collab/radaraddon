package com.yourname.radaraddon.limb;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CranePartOwner;
import com.yourname.radaraddon.crane.rig.CraneRigFollow;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * LIMB-1 limb base block entity: the one tick source of a limb (as the flat crane's base, TK-013). Holds the part table
 * (one {@link CranePartEntity} per moving segment, owned through {@link CranePartOwner}), each hinge ({k0, a0, b0, n},
 * LimbChain#hinges; NBT row keys K / A / B / N, a LIMB-1 row has only K: a 1x1 on the line) and the joint table ({@link LimbJoints}: pitch / yaw rows in the crane's servo). Every tick, after the entities
 * ticked, on both sides: servo step (the client follows the server's progress, {@link CraneRigFollow}) → forward
 * kinematics ({@link LimbKinematics}) → every part posed. Server-authoritative; synced with this block entity's own
 * update packet (no channel, no new packet) on a command / redstone change, every {@link #SYNC_TICKS} while moving and
 * once when it stops. Works the same in a ship's shipyard (everything here is in this level's block coordinates).
 * Top-level class.
 */
public class LimbBaseBlockEntity extends SmartBlockEntity implements CranePartOwner {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final String NBT_ASSEMBLED = "LimbAssembled", NBT_PARTS = "LimbParts", NBT_JOINTS = "LimbJoints", NBT_TIME = "LimbGt",
			NBT_REDSTONE = "LimbRedstone";
	/** The server sends the joints at least this often (ticks) while one moves (CraneRigFollow assumes ≤ its CAP_TICKS). */
	static final int SYNC_TICKS = 20;
	/** Unclaimed parts are looked up this often (ticks), the client within this far of where the part should be (RIG-S1). */
	static final int REBIND_TICKS = 10;
	static final double REBIND_REACH = 16.0;

	private final List<UUID> parts = new ArrayList<>();
	private int[][] hinges = new int[0][];
	private boolean assembled;
	@Nullable
	private CraneRigServo servo;
	@Nullable
	private CraneRigFollow follow;
	private final Map<UUID, WeakReference<CranePartEntity>> bound = new HashMap<>();
	private boolean toggleNextTick;
	@Nullable
	private UUID toggleBy;
	/** Redstone in: up (top), down (back / bottom), left, right. */
	private final int[] redstone = new int[4];
	private int syncAge;
	private boolean wasMoving;

	public LimbBaseBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
	}

	public Direction facing() {
		BlockState st = getBlockState();
		return st.hasProperty(LimbBaseBlock.FACING) ? st.getValue(LimbBaseBlock.FACING) : Direction.NORTH;
	}

	public boolean assembled() {
		return assembled;
	}

	public int jointCount() {
		return hinges.length;
	}

	@Nullable
	public CraneRigServo servo() {
		return servo;
	}

	// ---- parts ----------------------------------------------------------------------------------------------------------

	@Override
	public boolean bindPart(CranePartEntity part) {
		if (!assembled || !parts.contains(part.getUUID())) {
			return false;
		}
		bound.put(part.getUUID(), new WeakReference<>(part));
		return true;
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

	// ---- assembly ---------------------------------------------------------------------------------------------------------

	/** A player's click: assembled / put back in this block entity's next tick (as Create's bearing). */
	public void requestToggle(ServerPlayer player) {
		toggleNextTick = true;
		toggleBy = player.getUUID();
	}

	private void toggle(@Nullable ServerPlayer player) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		LimbAssembly o;
		try {
			o = assembled ? LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), false)
					: LimbAssembler.assemble(sl, worldPosition, facing());
		} catch (RuntimeException e) {
			// a throw here must not take the server down with the click; logged in full
			LOG.error("[limb] {} at {} failed", assembled ? "putting back" : "assembling", worldPosition.toShortString(), e);
			o = LimbAssembly.failed(LimbAssembler.msg("internal_error"));
		}
		if (o.ok()) {
			if (assembled) {
				clearTable();
			} else {
				parts.clear();
				parts.addAll(o.parts);
				hinges = o.hinges.clone();
				assembled = !parts.isEmpty();
				servo = LimbJoints.fresh(hinges.length);
				bound.clear();
				applyRedstone();
			}
		}
		if (player != null) {
			player.displayClientMessage(o.message, true);
		}
		syncAge = 0;
		setChanged();
		sendData();
	}

	private void clearTable() {
		parts.clear();
		hinges = new int[0][];
		assembled = false;
		servo = null;
		follow = null;
		bound.clear();
	}

	/** Broken (Create calls this only when not unloading the chunk): the parts go back into the world. */
	@Override
	public void remove() {
		super.remove();
		if (level instanceof ServerLevel sl && assembled && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			try {
				LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), true);
			} catch (RuntimeException e) {
				LOG.error("[limb] putting back (base broken) at {} failed", worldPosition.toShortString(), e);
			}
			clearTable();
		}
	}

	// ---- controls ---------------------------------------------------------------------------------------------------------

	/** Redstone into the faces (block tick): on a change, every joint's targets follow it. */
	public void setRedstone(int up, int down, int left, int right) {
		int[] now = {up, down, left, right};
		if (Arrays.equals(now, redstone)) {
			return;
		}
		System.arraycopy(now, 0, redstone, 0, 4);
		setChanged();
		if (assembled && servo != null) {
			applyRedstone();
			commanded();
		}
	}

	private void applyRedstone() {
		CraneRigServo s = servo;
		if (s != null) {
			LimbJoints.all(s, LimbJoints.pitchFromRedstone(redstone[0], redstone[1]), LimbJoints.yawFromRedstone(redstone[3], redstone[2]));
		}
	}

	/** Command: joint {@code j}'s targets (NaN yaw: unchanged). Returns false if there is no such joint. */
	public boolean setJoint(int j, double pitch, double yaw) {
		CraneRigServo s = servo;
		if (!assembled || s == null || j < 0 || 2 * j + 1 >= s.size()) {
			return false;
		}
		s.setTarget(2 * j, pitch);
		if (Double.isFinite(yaw)) {
			s.setTarget(2 * j + 1, yaw);
		}
		commanded();
		return true;
	}

	/** Command: every joint's targets (NaN yaw: unchanged). */
	public boolean setAll(double pitch, double yaw) {
		CraneRigServo s = servo;
		if (!assembled || s == null) {
			return false;
		}
		for (int j = 0; 2 * j + 1 < s.size(); j++) {
			s.setTarget(2 * j, pitch);
			if (Double.isFinite(yaw)) {
				s.setTarget(2 * j + 1, yaw);
			}
		}
		commanded();
		return true;
	}

	/** Command: every joint's speed (degrees per second, clamped by the servo). Returns the speed set, NaN if not assembled. */
	public double setSpeed(double degPerSecond) {
		CraneRigServo s = servo;
		if (!assembled || s == null) {
			return Double.NaN;
		}
		double v = Double.NaN;
		for (int i = 0; i < s.size(); i++) {
			v = s.setSpeed(i, degPerSecond);
		}
		commanded();
		return v;
	}

	private void commanded() {
		syncAge = 0;
		setChanged();
		sendData();
	}

	// ---- tick -------------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (toggleNextTick && level instanceof ServerLevel sl) {
			toggleNextTick = false;
			toggle(toggleBy == null ? null : sl.getServer().getPlayerList().getPlayer(toggleBy));
			toggleBy = null;
		}
		CraneRigServo s = servo;
		if (!assembled || s == null || s.size() != 2 * hinges.length) {
			return;
		}
		// after the entities ticked (both sides): servo, then the kinematics, then every claimed part
		boolean client = level.isClientSide();
		CraneRigFollow f = follow;
		if (client && f != null) {
			f.tick(s);
		} else {
			s.step();
		}
		double[][] pose = LimbKinematics.solve(facing().get2DDataValue(), hinges, s.values());
		rebind(pose);
		for (int i = 0; i < parts.size() && i < pose.length; i++) {
			WeakReference<CranePartEntity> ref = bound.get(parts.get(i));
			CranePartEntity e = ref == null ? null : ref.get();
			if (e != null && e.isAlive()) {
				double[] p = pose[i];
				e.beforePose();
				e.setPose(new Vec3(worldPosition.getX() + p[0], worldPosition.getY() + p[1], worldPosition.getZ() + p[2]),
						new double[] {p[3], p[4], p[5], p[6]});
			}
		}
		if (!client) {
			boolean moving = s.moving();
			if (moving && ++syncAge >= SYNC_TICKS || !moving && wasMoving) {
				// moving: the client's follower is told at least every SYNC_TICKS; stopped: saved where it stopped, told once
				syncAge = 0;
				setChanged();
				sendData();
			}
			wasMoving = moving;
		}
	}

	/**
	 * RIG-S1 (as the crane base): a part only claims its owner from its own tick, and a part entity in a chunk this side
	 * has not loaded does not tick (a client gets only the ship chunks VS sends) - the base looks such a part up itself:
	 * the server by UUID, the client near where the part should be.
	 */
	private void rebind(double[][] pose) {
		if (level == null || level.getGameTime() % REBIND_TICKS != 0L) {
			return;
		}
		for (int i = 0; i < parts.size() && i < pose.length; i++) {
			UUID id = parts.get(i);
			WeakReference<CranePartEntity> ref = bound.get(id);
			CranePartEntity have = ref == null ? null : ref.get();
			if (have != null && have.isAlive()) {
				continue;
			}
			CranePartEntity found = null;
			if (level instanceof ServerLevel sl) {
				if (sl.getEntity(id) instanceof CranePartEntity e && e.isAlive()) {
					found = e;
				}
			} else {
				double[] a = pose[i];
				AABB box = new AABB(worldPosition.getX() + a[0], worldPosition.getY() + a[1], worldPosition.getZ() + a[2],
						worldPosition.getX() + a[0] + 1.0, worldPosition.getY() + a[1] + 1.0, worldPosition.getZ() + a[2] + 1.0)
						.inflate(REBIND_REACH);
				for (CranePartEntity e : level.getEntitiesOfClass(CranePartEntity.class, box, c -> c.isAlive() && id.equals(c.getUUID()))) {
					found = e;
					break;
				}
			}
			if (found != null) {
				bound.put(id, new WeakReference<>(found));
			}
		}
	}

	// ---- save / sync ------------------------------------------------------------------------------------------------------

	@Override
	protected void write(CompoundTag compound, boolean clientPacket) {
		super.write(compound, clientPacket);
		if (clientPacket && level != null) {
			compound.putLong(NBT_TIME, level.getGameTime());
		}
		compound.putBoolean(NBT_ASSEMBLED, assembled);
		ListTag rows = new ListTag();
		for (int i = 0; i < parts.size() && i < hinges.length; i++) {
			CompoundTag t = new CompoundTag();
			t.putUUID("Id", parts.get(i));
			t.putInt("K", hinges[i][0]);
			t.putInt("A", hinges[i][1]);
			t.putInt("B", hinges[i][2]);
			t.putInt("N", hinges[i][3]);
			rows.add(t);
		}
		compound.put(NBT_PARTS, rows);
		CraneRigServo s = servo;
		if (s != null) {
			ListTag l = new ListTag();
			for (int i = 0; i < s.size(); i++) {
				CompoundTag t = new CompoundTag();
				t.putDouble("V", s.value(i));
				t.putDouble("T", s.target(i));
				t.putDouble("S", s.speed(i));
				l.add(t);
			}
			compound.put(NBT_JOINTS, l);
		}
		if (!clientPacket) {
			compound.putIntArray(NBT_REDSTONE, redstone);
		}
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		super.read(compound, clientPacket);
		List<UUID> before = new ArrayList<>(parts);
		parts.clear();
		ListTag rows = compound.contains(NBT_PARTS, Tag.TAG_LIST) ? compound.getList(NBT_PARTS, Tag.TAG_COMPOUND) : new ListTag();
		List<int[]> hs = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			CompoundTag t = rows.getCompound(i);
			int size = t.contains("N", Tag.TAG_INT) ? t.getInt("N") : 1;
			if (t.hasUUID("Id") && t.getInt("K") > 0 && LimbHingeShape.isSize(size)) {
				parts.add(t.getUUID("Id"));
				hs.add(new int[] {t.getInt("K"), t.getInt("A"), t.getInt("B"), size});
			}
		}
		hinges = hs.toArray(new int[0][]);
		assembled = compound.getBoolean(NBT_ASSEMBLED) && !parts.isEmpty();
		bound.keySet().removeIf(id -> !parts.contains(id));
		if (!clientPacket && compound.contains(NBT_REDSTONE, Tag.TAG_INT_ARRAY)) {
			int[] r = compound.getIntArray(NBT_REDSTONE);
			System.arraycopy(r, 0, redstone, 0, Math.min(4, r.length));
		}
		if (!assembled) {
			servo = null;
			follow = null;
			return;
		}
		CraneRigServo got = LimbJoints.fresh(hinges.length);
		ListTag l = compound.contains(NBT_JOINTS, Tag.TAG_LIST) ? compound.getList(NBT_JOINTS, Tag.TAG_COMPOUND) : new ListTag();
		for (int i = 0; i < got.size() && i < l.size(); i++) {
			CompoundTag t = l.getCompound(i);
			got.load(i, num(t, "V"), num(t, "T"), num(t, "S"), Double.NaN, Double.NaN);
		}
		LimbJoints.limit(got);
		long serverTime = compound.contains(NBT_TIME, Tag.TAG_LONG) ? compound.getLong(NBT_TIME) : CraneRigFollow.NO_TIME;
		CraneRigServo mine = servo;
		boolean first = mine == null || mine.size() != got.size() || !before.equals(parts);
		if (clientPacket && !first) {
			// client (as the crane, RIG-S2): targets / speeds / limits from the server, values only past the threshold;
			// the packet as sent becomes the prediction the shown joints follow
			mine.resync(got, false);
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
