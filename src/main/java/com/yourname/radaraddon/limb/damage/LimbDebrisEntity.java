package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbRegistry;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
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
 * way on both sides from the spawn data; the position is the server's. Top-level class.
 */
public class LimbDebrisEntity extends Entity implements IEntityAdditionalSpawnData {
	public static final int LIFE = 600;
	static final double GRAVITY = 0.04;

	final List<BlockState> states = new ArrayList<>();
	/** Block centres relative to the entity, in the debris' own (unturned) frame. */
	final List<Vec3> offsets = new ArrayList<>();
	final Quaternionf rot = new Quaternionf(), prevRot = new Quaternionf();
	final Vector3f spin = new Vector3f();
	private int age;

	public LimbDebrisEntity(EntityType<?> type, Level level) {
		super(type, level);
		noPhysics = false;
	}

	/** Server: the debris of {@code part} (on {@code ship} or not), thrown with {@code kick} (blocks/tick). */
	static void spawn(ServerLevel sl, CranePartEntity part, @Nullable Object ship, Vec3 kick) {
		if (part.getContraption() == null) {
			return;
		}
		Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = part.getContraption().getBlocks();
		if (blocks.isEmpty()) {
			return;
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
			return;
		}
		Vec3 x = ex.subtract(origin).normalize(), y = ey.subtract(origin).normalize(), z = ez.subtract(origin).normalize();
		Matrix3f m = new Matrix3f((float) x.x, (float) x.y, (float) x.z, (float) y.x, (float) y.y, (float) y.z, (float) z.x, (float) z.y, (float) z.z);
		e.rot.setFromNormalized(m);
		e.prevRot.set(e.rot);
		for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> b : blocks.entrySet()) {
			e.states.add(b.getValue().state());
			e.offsets.add(Vec3.atCenterOf(b.getKey()).subtract(mean));
		}
		e.setPos(origin.x, origin.y, origin.z);
		e.setDeltaMovement(kick.add((sl.random.nextDouble() - 0.5) * 0.1, 0.15, (sl.random.nextDouble() - 0.5) * 0.1));
		e.spin.set((sl.random.nextFloat() - 0.5F) * 0.2F, (sl.random.nextFloat() - 0.5F) * 0.1F, (sl.random.nextFloat() - 0.5F) * 0.2F);
		sl.addFreshEntity(e);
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
		if (!level().isClientSide() && ++age > LIFE) {
			discard();
			return;
		}
		Vec3 v = getDeltaMovement().add(0.0, -GRAVITY, 0.0);
		move(MoverType.SELF, v);
		v = getDeltaMovement();
		if (onGround()) {
			setDeltaMovement(v.x * 0.6, Math.max(0.0, v.y), v.z * 0.6);
			spin.mul(0.7F);
		} else {
			setDeltaMovement(v.scale(0.98));
			spin.mul(0.98F);
		}
		rot.rotateXYZ(spin.x, spin.y, spin.z);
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
	}
}
