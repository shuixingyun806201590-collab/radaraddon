package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbRegistry;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * LIMB-4 (§3.1): a broken-off leg part falling to the ground ({@code radaraddon:limb_debris}). It only shows the part's blocks
 * (turned as the part was, in world coordinates even when the walker is a ship), falls, tumbles, settles and goes after
 * {@link #LIFE} ticks. No item drops, not saved (the leg keeps the real part for its repair). Rotation is simulated the same
 * way on both sides from the spawn data; the position is the server's.
 * <p>
 * 11-17 (user 「怎么感觉奇奇怪怪的」, real game: the debris lay half in the ground): the entity's position is the bottom of its
 * box and the box is the turned shape's own extent ({@link #getDimensions}), so it rests on the ground; once down it settles
 * to the nearest square orientation (blocks lie flat, as a fallen leg would), and it tumbles off with the hit. Top-level class.
 */
public class LimbDebrisEntity extends Entity implements IEntityAdditionalSpawnData {
	public static final int LIFE = 600;
	static final double GRAVITY = 0.04;
	/** Ticks a landed piece takes to settle flat (slerp share per tick). */
	static final float SETTLE = 0.25F;
	/** The 24 square orientations (built once). */
	private static final Quaternionf[] SQUARE = squareTurns();

	final List<BlockState> states = new ArrayList<>();
	/** Block centres relative to the entity, in the debris' own (unturned) frame. */
	final List<Vec3> offsets = new ArrayList<>();
	final Quaternionf rot = new Quaternionf(), prevRot = new Quaternionf();
	final Vector3f spin = new Vector3f();
	private int age;
	/** The turned shape's half extents (x, y, z) - the box ({@link #getDimensions}) and where the blocks are drawn. */
	private float hx = 0.5F, hy = 0.5F, hz = 0.5F;

	public LimbDebrisEntity(EntityType<?> type, Level level) {
		super(type, level);
		noPhysics = false;
	}

	/** Server: the debris of {@code part} (on {@code ship} or not), thrown with {@code kick} (blocks/tick). */
	@Nullable
	static LimbDebrisEntity spawn(ServerLevel sl, CranePartEntity part, @Nullable Object ship, Vec3 kick) {
		if (part.getContraption() == null) {
			return null;
		}
		Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = part.getContraption().getBlocks();
		if (blocks.isEmpty()) {
			return null;
		}
		LimbDebrisEntity e = new LimbDebrisEntity(LimbRegistry.DEBRIS.get(), sl);
		Vec3 mean = Vec3.ZERO;
		for (BlockPos lp : blocks.keySet()) {
			mean = mean.add(Vec3.atCenterOf(lp));
		}
		mean = mean.scale(1.0 / blocks.size());
		Vec3 origin = world(part, mean, ship);
		Vec3 ex = world(part, mean.add(1, 0, 0), ship), ey = world(part, mean.add(0, 1, 0), ship), ez = world(part, mean.add(0, 0, 1), ship);
		if (origin == null || ex == null || ey == null || ez == null) {
			return null;
		}
		Vec3 x = ex.subtract(origin).normalize(), y = ey.subtract(origin).normalize(), z = ez.subtract(origin).normalize();
		Matrix3f m = new Matrix3f((float) x.x, (float) x.y, (float) x.z, (float) y.x, (float) y.y, (float) y.z, (float) z.x, (float) z.y, (float) z.z);
		e.rot.setFromNormalized(m);
		e.prevRot.set(e.rot);
		for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> b : blocks.entrySet()) {
			e.states.add(b.getValue().state());
			e.offsets.add(Vec3.atCenterOf(b.getKey()).subtract(mean));
		}
		e.extent();
		e.setPos(origin.x, origin.y - e.hy, origin.z);   // the box's bottom: the blocks stay where they were
		e.setDeltaMovement(kick.add((sl.random.nextDouble() - 0.5) * 0.12, 0.18 + sl.random.nextDouble() * 0.08, (sl.random.nextDouble() - 0.5) * 0.12));
		// tumbling over the way it was pushed: about the horizontal axis across the kick, plus a little of everything
		Vec3 across = kick.lengthSqr() < 1.0e-9 ? new Vec3(1, 0, 0) : new Vec3(kick.z, 0, -kick.x).normalize();
		float roll = 0.18F + sl.random.nextFloat() * 0.12F;
		e.spin.set((float) across.x * roll + (sl.random.nextFloat() - 0.5F) * 0.08F, (sl.random.nextFloat() - 0.5F) * 0.1F,
				(float) across.z * roll + (sl.random.nextFloat() - 0.5F) * 0.08F);
		return sl.addFreshEntity(e) && !e.isRemoved() ? e : null;
	}

	@Nullable
	private static Vec3 world(CranePartEntity part, Vec3 local, @Nullable Object ship) {
		Vec3 p = part.toGlobalVector(local, 1.0F);
		return ship == null ? p : VsPhysics.pointToWorld(ship, p, false);
	}

	@Override
	public void tick() {
		super.tick();
		prevRot.set(rot);
		if (++age > LIFE && !level().isClientSide()) {
			discard();
			return;
		}
		// gravity into the velocity first (move() only takes the step: it never kept the gravity, so the pieces floated up
		// with their kick and sank at 0.04 a tick - real game 11-17)
		setDeltaMovement(getDeltaMovement().add(0.0, -GRAVITY, 0.0));
		move(MoverType.SELF, getDeltaMovement());
		Vec3 v = getDeltaMovement();
		if (onGround()) {
			setDeltaMovement(v.x * 0.5, Math.max(0.0, v.y), v.z * 0.5);
			spin.mul(0.5F);
			rot.slerp(nearestSquare(rot), SETTLE);   // lie down flat
		} else {
			setDeltaMovement(v.scale(0.98));
			spin.mul(0.99F);
			rot.rotateLocalX(spin.x).rotateLocalY(spin.y).rotateLocalZ(spin.z);
		}
		rot.normalize();
		float ox = hx, oy = hy, oz = hz;
		extent();
		if (Math.abs(ox - hx) + Math.abs(oy - hy) + Math.abs(oz - hz) > 0.02F) {
			refreshDimensions();
		}
		if (level().isClientSide()) smoke(age);
	}

	private void smoke(int elapsed) {
		if (elapsed < 80 && random.nextInt(elapsed < 20 ? 2 : 5) == 0) {
			// a little smoke off the torn end while it falls and just after
			level().addParticle(ParticleTypes.SMOKE, getX() + (random.nextDouble() - 0.5) * hx, getY() + hy * 2 * random.nextDouble(),
					getZ() + (random.nextDouble() - 0.5) * hz, 0.0, 0.03, 0.0);
		}
	}

	/** The turned shape's half extents (the block cubes' corners, turned). */
	private void extent() {
		float ax = 0.0F, ay = 0.0F, az = 0.0F;
		Vector3f c = new Vector3f();
		for (Vec3 o : offsets) {
			for (int k = 0; k < 8; k++) {
				c.set((float) o.x + ((k & 1) == 0 ? -0.5F : 0.5F), (float) o.y + ((k & 2) == 0 ? -0.5F : 0.5F), (float) o.z + ((k & 4) == 0 ? -0.5F : 0.5F));
				rot.transform(c);
				ax = Math.max(ax, Math.abs(c.x));
				ay = Math.max(ay, Math.abs(c.y));
				az = Math.max(az, Math.abs(c.z));
			}
		}
		hx = Math.max(0.25F, ax);
		hy = Math.max(0.25F, ay);
		hz = Math.max(0.25F, az);
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		return EntityDimensions.scalable(2.0F * Math.max(hx, hz), 2.0F * hy);
	}

	/** Half the turned shape's height: the blocks are drawn this far over the entity's position (its box's bottom). */
	public float halfHeight() {
		return hy;
	}

	/** The square orientation nearest to {@code q}. */
	static Quaternionf nearestSquare(Quaternionf q) {
		Quaternionf best = SQUARE[0];
		float bd = -1.0F;
		for (Quaternionf s : SQUARE) {
			float d = Math.abs(s.dot(q));
			if (d > bd) {
				bd = d;
				best = s;
			}
		}
		return new Quaternionf(best);   // slerp takes the short way whatever the sign
	}

	private static Quaternionf[] squareTurns() {
		List<Quaternionf> out = new ArrayList<>();
		for (int a = 0; a < 4; a++) {
			for (int b = 0; b < 4; b++) {
				for (int c = 0; c < 4; c++) {
					Quaternionf q = new Quaternionf().rotateXYZ(a * (float) Math.PI / 2, b * (float) Math.PI / 2, c * (float) Math.PI / 2);
					boolean seen = false;
					for (Quaternionf s : out) {
						seen |= Math.abs(Math.abs(s.dot(q)) - 1.0F) < 1.0e-4F;
					}
					if (!seen) {
						out.add(q);
					}
				}
			}
		}
		return out.toArray(new Quaternionf[0]);
	}

	public List<BlockState> states() {
		return states;
	}

	public List<Vec3> offsets() {
		return offsets;
	}

	/** Turn between the last two ticks. */
	public Quaternionf rotation(float partialTicks) {
		return new Quaternionf(prevRot).slerp(rot, partialTicks);
	}

	private boolean replayProxy() {
		return level().isClientSide() && !isAddedToWorld() && !isRemoved() && !states.isEmpty();
	}

	/** Restore the native renderer's pose on an unregistered double, without simulating a second fall. */
	public void setReplayRotation(float x, float y, float z, float w) {
		if (!replayProxy()) return;
		float n = x*x + y*y + z*z + w*w;
		if (!Float.isFinite(n) || n < 1e-8f) return;
		rot.set(x, y, z, w).normalize();
		prevRot.set(rot);
		extent();
	}

	/** Called once per recorded source tick, never per rendered frame. Uses the live torn-end emitter. */
	public void emitReplaySmoke(int elapsed) {
		if (replayProxy() && elapsed > 0) smoke(elapsed);
	}

	@Override
	protected void defineSynchedData() {
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeVarInt(states.size());
		for (int i = 0; i < states.size(); i++) {
			buf.writeVarInt(Block.getId(states.get(i)));
			Vec3 o = offsets.get(i);
			buf.writeFloat((float) o.x);
			buf.writeFloat((float) o.y);
			buf.writeFloat((float) o.z);
		}
		buf.writeFloat(rot.x);
		buf.writeFloat(rot.y);
		buf.writeFloat(rot.z);
		buf.writeFloat(rot.w);
		buf.writeFloat(spin.x);
		buf.writeFloat(spin.y);
		buf.writeFloat(spin.z);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		int n = Math.min(4096, buf.readVarInt());
		states.clear();
		offsets.clear();
		for (int i = 0; i < n; i++) {
			states.add(Block.stateById(buf.readVarInt()));
			offsets.add(new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()));
		}
		rot.set(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
		prevRot.set(rot);
		spin.set(buf.readFloat(), buf.readFloat(), buf.readFloat());
		extent();
		refreshDimensions();
	}
}
