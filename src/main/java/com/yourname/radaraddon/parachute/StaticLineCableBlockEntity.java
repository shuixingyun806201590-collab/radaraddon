package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PC-6: a static line cable block's watch - who is hooked on it ({@link StaticLineHook}) and the used static lines
 * hanging out of the door from it ({@link StaticLineTrail}). Both live only while loaded: synced to clients in the update
 * tag ({@code Hooks}, {@code Trails}) when they change - hooking, unhooking, a jump, reeling in, a line gone - never saved
 * (a rejoin or a reload means hooking up again) and never marking the chunk dirty. The jumper's deck and the commands are
 * the server's own (StaticLineHooks). Clients note who is hooked in StaticLineClient (for the pack and the pose).
 * Top-level class.
 */
public class StaticLineCableBlockEntity extends BlockEntity {

	/** How far along its axis a cable run is followed from the hooked block (loaded blocks only). */
	public static final int RUN_MAX = 32;

	private final Map<UUID, StaticLineHook> hooks = new LinkedHashMap<>();
	private final List<StaticLineTrail> trails = new ArrayList<>();

	public StaticLineCableBlockEntity(BlockPos pos, BlockState state) {
		super(ParachuteRegistry.STATIC_LINE_CABLE_BE.get(), pos, state);
	}

	public Direction.Axis axis() {
		BlockState s = getBlockState();
		return s.hasProperty(StaticLineCableBlock.AXIS) ? s.getValue(StaticLineCableBlock.AXIS) : Direction.Axis.Z;
	}

	public boolean hasHook(UUID id) {
		return hooks.containsKey(id);
	}

	public StaticLineHook hook(UUID id) {
		return hooks.get(id);
	}

	public Collection<StaticLineHook> hooks() {
		return hooks.values();
	}

	public List<StaticLineTrail> trails() {
		return trails;
	}

	/** The coordinate along the cable's axis of a point in its frame. */
	public double along(Vec3 p) {
		return axis() == Direction.Axis.X ? p.x : p.z;
	}

	/** Where the snap rides for a point {@code p} (the cable's frame): on the cable, slid along it to p, within the run. */
	public Vec3 snapPoint(StaticLineHook h, Vec3 p) {
		double a = StaticLineMath.snap(h.lo + 0.1, h.hi + 0.9, along(p));
		return at(a);
	}

	/** The point on this cable at axis coordinate {@code a} (the cable's frame). */
	public Vec3 at(double a) {
		BlockPos b = worldPosition;
		double y = b.getY() + StaticLineCableBlock.CABLE_Y;
		return axis() == Direction.Axis.X ? new Vec3(a, y, b.getZ() + 0.5) : new Vec3(b.getX() + 0.5, y, a);
	}

	// ---- server ------------------------------------------------------------------------------------------------------

	/** The cable run through this block along its axis: its end blocks' axis coordinates, loaded blocks only. */
	int[] run() {
		Direction.Axis ax = axis();
		Direction pos = ax == Direction.Axis.X ? Direction.EAST : Direction.SOUTH, neg = pos.getOpposite();
		int self = ax == Direction.Axis.X ? worldPosition.getX() : worldPosition.getZ();
		return new int[] {self - reach(neg, ax), self + reach(pos, ax)};
	}

	private int reach(Direction d, Direction.Axis ax) {
		int n = 0;
		BlockPos at = worldPosition;
		while (n < RUN_MAX && level != null) {
			at = at.relative(d);
			if (!level.isLoaded(at)) {
				break;
			}
			BlockState s = level.getBlockState(at);
			if (!(s.getBlock() instanceof StaticLineCableBlock) || s.getValue(StaticLineCableBlock.AXIS) != ax) {
				break;
			}
			n++;
		}
		return n;
	}

	void addHook(UUID id) {
		addHook(id, -1);
	}

	/** PC-7: the hook {@code id} would get on this cable's run now, without hooking him (a jumper read back measured against it). */
	StaticLineHook runFor(UUID id) {
		int[] r = run();
		return new StaticLineHook(id, r[0], r[1]);
	}

	/** PC-7: hook {@code id} on; {@code entity}: a non-player jumper's entity id for clients to draw his line to (-1: a player). */
	void addHook(UUID id, int entity) {
		int[] r = run();
		hooks.put(id, new StaticLineHook(id, r[0], r[1], entity));
		sync();
	}

	void removeHook(UUID id) {
		if (hooks.remove(id) != null) {
			sync();
		}
	}

	/**
	 * The jumper is out of the door: his hook becomes a line hanging out of it over {@code sill} - with the pack's cover
	 * on its end if the line opened the pack, without if it only armed it (PC-6 r3).
	 */
	void hookToTrail(UUID id, double snap, Vec3 sill, long now, boolean cover) {
		hooks.remove(id);
		trails.add(new StaticLineTrail(now, snap, sill, cover, id));
		sync();
	}

	/** User 11-18: each used line not yet reeling starts once its jumper is under his canopy (or long after the jump). */
	private boolean startReeling(Level level, long now) {
		boolean any = false;
		for (StaticLineTrail t : trails) {
			if (t.reelFrom != Long.MIN_VALUE) {
				continue;
			}
			net.minecraft.world.entity.Entity e = t.who != null && level instanceof net.minecraft.server.level.ServerLevel sl ? sl.getEntity(t.who) : null;
			boolean under = e != null && e.getVehicle() instanceof ParachuteEntity;
			if (StaticLineMath.reelNow(t.start, now, under)) {
				t.reelFrom = now;
				any = true;
			}
		}
		return any;
	}

	/** Reel in every used line hanging from this block. */
	boolean reelIn() {
		if (trails.isEmpty()) {
			return false;
		}
		trails.clear();
		sync();
		return true;
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, StaticLineCableBlockEntity be) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || be.hooks.isEmpty() && be.trails.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		boolean changed = be.trails.removeIf(t -> now - t.start > StaticLineMath.TRAIL_TICKS
				|| t.reelFrom != Long.MIN_VALUE && now - t.reelFrom >= StaticLineMath.REEL_TICKS);
		changed |= be.startReeling(level, now);
		// a hook the server no longer holds (its jumper let go while this chunk was not loaded): drop it (Fable code r1 #5)
		if (now % 20 == 0) {
			changed |= be.hooks.keySet().removeIf(id -> !StaticLineHooks.hookedTo(id, level.dimension(), pos));
		}
		if (changed) {
			be.sync();
		}
	}

	/** Push the hooks and lines to clients (no setChanged: nothing here is saved). */
	private void sync() {
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	// ---- sync (the update tag only; saveAdditional writes nothing of this) -------------------------------------------

	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag n = new CompoundTag();
		ListTag hl = new ListTag();
		for (StaticLineHook h : hooks.values()) {
			CompoundTag t = new CompoundTag();
			t.putUUID("Id", h.player);
			t.putInt("Lo", h.lo);
			t.putInt("Hi", h.hi);
			if (h.entity >= 0) {
				t.putInt("E", h.entity);
			}
			hl.add(t);
		}
		n.put("Hooks", hl);
		ListTag tl = new ListTag();
		for (StaticLineTrail tr : trails) {
			CompoundTag t = new CompoundTag();
			t.putLong("T", tr.start);
			t.putDouble("S", tr.snap);
			t.putDouble("X", tr.sill.x);
			t.putDouble("Y", tr.sill.y);
			t.putDouble("Z", tr.sill.z);
			t.putBoolean("C", tr.cover);
			if (tr.reelFrom != Long.MIN_VALUE) {
				t.putLong("R", tr.reelFrom);
			}
			tl.add(t);
		}
		n.put("Trails", tl);
		return n;
	}

	@Override
	public void handleUpdateTag(CompoundTag n) {
		hooks.clear();
		for (Tag e : n.getList("Hooks", Tag.TAG_COMPOUND)) {
			CompoundTag t = (CompoundTag) e;
			if (t.hasUUID("Id")) {
				UUID id = t.getUUID("Id");
				hooks.put(id, new StaticLineHook(id, t.getInt("Lo"), t.getInt("Hi"), t.contains("E") ? t.getInt("E") : -1));
			}
		}
		trails.clear();
		for (Tag e : n.getList("Trails", Tag.TAG_COMPOUND)) {
			CompoundTag t = (CompoundTag) e;
			StaticLineTrail tr = new StaticLineTrail(t.getLong("T"), t.getDouble("S"), new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")),
					!t.contains("C") || t.getBoolean("C"));
			if (t.contains("R")) {
				tr.reelFrom = t.getLong("R");
			}
			trails.add(tr);
		}
		if (level != null && level.isClientSide()) {
			List<UUID> ids = new ArrayList<>(hooks.keySet());
			long key = worldPosition.asLong();
			DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.StaticLineClient.hooks(key, ids));
		}
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
		if (pkt.getTag() != null) {
			handleUpdateTag(pkt.getTag());
		}
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		if (level != null && level.isClientSide()) {
			long key = worldPosition.asLong();
			DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.StaticLineClient.forget(key));
		}
	}

	/** The lines reach the jumpers and out of the door, far past the block. */
	@Override
	public AABB getRenderBoundingBox() {
		return INFINITE_EXTENT_AABB;
	}
}
