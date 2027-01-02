package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.crane.CraneRopeOps;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Soft-physics (non-VS) liftable prefabricated turret system.
 * <ul>
 *   <li>Right-clicking a ground {@link TurretRotorBlock} (or hooking a ground/docked turret with {@code radaraddon:crane_hook})
 *       turns the glued turret into a soft-physics {@link CranePartEntity} that can be lifted by {@code radaraddon:crane_hook}
 *       steel cables or {@code the_vmod:physgun}.</li>
 *   <li>When brought within ~2.0m of a matching-size unoccupied outer {@link TurretRingBlockEntity} (world or VS ship),
 *       it automatically snaps and docks onto the ring.</li>
 *   <li>Right-clicking the inner {@link TurretRotorBlock} on a floating soft-physics turret converts it back into world blocks
 *       preserving its pre-dynamic facing for easy transport.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TurretSoftLift {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	public static final String NBT = "TurretSoftLift";
	public static final double AUTO_DOCK_DIST = 2.15;
	static final double GRAVITY = 0.042;
	private static final double AIR_DRAG = 0.90;
	private static final double ROPE_STIFFNESS = 0.34;
	private static final double ROPE_RADIAL_DAMP = 0.85;
	private static final double ROPE_TANGENT_DAMP = 0.92;
	static final double MAX_TILT_DEG = 14.0;
	private static final double TILT_STIFFNESS = 0.18;
	private static final double TILT_DAMPING = 0.72;
	private static final int DETACH_COOLDOWN_TICKS = 45;

	private static final List<WeakReference<CranePartEntity>> ACTIVE = new ArrayList<>();

	record RopeStep(Vec3 velocity, boolean taut, boolean lifting, double targetTiltX, double targetTiltZ) {}

	private TurretSoftLift() {}

	@Nullable
	public static CompoundTag marker(@Nullable CranePartEntity part) {
		if (part == null) {
			return null;
		}
		CompoundTag d = part.getPersistentData();
		return d.contains(NBT, Tag.TAG_COMPOUND) ? d.getCompound(NBT) : null;
	}

	public static boolean isSoftLift(@Nullable CranePartEntity part) {
		return part != null && (part.softLift() || marker(part) != null);
	}

	private static void track(CranePartEntity part) {
		synchronized (ACTIVE) {
			for (WeakReference<CranePartEntity> ref : ACTIVE) {
				if (ref.get() == part) {
					return;
				}
			}
			ACTIVE.add(new WeakReference<>(part));
		}
	}

	static double[] poseQuat(double yawDeg, double tiltXDeg, double tiltZDeg) {
		double[] yawQ = TurretRingBlockEntity.rotation(yawDeg);
		if (Math.abs(tiltXDeg) < 1.0e-4 && Math.abs(tiltZDeg) < 1.0e-4) {
			return yawQ;
		}
		double[] tx = CraneRigMath.axisAngle(1.0, 0.0, 0.0, tiltXDeg);
		double[] tz = CraneRigMath.axisAngle(0.0, 0.0, 1.0, tiltZDeg);
		return CraneRigMath.normalize(CraneRigMath.mul(CraneRigMath.mul(tx, tz), yawQ));
	}

	static double[] poseQuat(@Nullable CompoundTag t) {
		if (t == null) {
			return CraneRigMath.IDENTITY;
		}
		return poseQuat(t.getDouble("Yaw"), t.getDouble("TiltX"), t.getDouble("TiltZ"));
	}

	/** Transform a ring-center-aligned local point into entity-anchor-relative world offset using {@code rot}. */
	static Vec3 rotatedOffset(int size, Direction facing, double[] rot, double localY) {
		double[] off = TurretRingSpec.centerOffset(size, facing);
		double[] r = CraneRigMath.rotate(rot, off[0] - 0.5, localY - 0.5, off[1] - 0.5);
		return new Vec3(0.5 + r[0], 0.5 + r[1], 0.5 + r[2]);
	}

	static Vec3 anchorForCenter(Vec3 worldCenter, int size, Direction facing, double[] rot) {
		Vec3 centerOff = rotatedOffset(size, facing, rot, 0.0);
		return new Vec3(worldCenter.x - centerOff.x, worldCenter.y, worldCenter.z - centerOff.z);
	}

	/** Convert a glued prefabricated turret sitting on a {@link TurretRotorBlock} into a soft-physics {@link CranePartEntity}. */
	@Nullable
	public static CranePartEntity liftFromWorld(ServerLevel sl, BlockPos rotorPos, int size, Direction facing,
			@Nullable Vec3 spawnCenter, double initialYaw, List<AABB> extraGlue) {
		var groups = sl.getBlockEntity(rotorPos) instanceof TurretRotorBlockEntity rotor
				? PitchGroup.save(rotor.groups, false) : new ListTag();
		return liftFromWorld(sl, rotorPos, size, facing, spawnCenter, initialYaw, extraGlue, groups);
	}

	@Nullable
	static CranePartEntity liftFromWorld(ServerLevel sl, BlockPos rotorPos, int size, Direction facing,
			@Nullable Vec3 spawnCenter, double initialYaw, List<AABB> extraGlue, ListTag groups) {
		List<BlockPos> rotorFp = TurretRingSpec.footprint(rotorPos, size, facing);
		boolean hasRotor = sl.getBlockState(rotorPos).getBlock() instanceof TurretRotorBlock;
		TurretSearchContraption search = hasRotor ? new TurretSearchContraption(rotorPos, rotorFp, true)
				: new TurretSearchContraption(rotorPos.below(), TurretRingSpec.footprint(rotorPos.below(), size, facing));
		try {
			if (!search.search(sl)) {
				return null;
			}
		} catch (AssemblyException e) {
			return null;
		}
		Set<BlockPos> all = new HashSet<>(search.worldPositions());
		all.addAll(search.cannonCells());
		if (hasRotor) all.addAll(rotorFp);
		if (all.isEmpty() || hasRotor && all.size() <= 1) {
			return null;
		}

		// Collect glue boxes relative to rotorPos
		Set<SuperGlueEntity> srcGlue = new HashSet<>();
		for (BlockPos p : all) {
			for (Direction d : Direction.values()) {
				if (all.contains(p.relative(d))) {
					SuperGlueEntity.isGlued(sl, p, d, srcGlue);
				}
			}
		}
		List<AABB> glueBoxes = new ArrayList<>();
		for (SuperGlueEntity g : srcGlue) {
			glueBoxes.add(g.getBoundingBox().move(-rotorPos.getX(), -rotorPos.getY(), -rotorPos.getZ()));
		}
		if (extraGlue != null && !extraGlue.isEmpty()) {
			glueBoxes.clear();
			glueBoxes.addAll(extraGlue);
		}

		// Build TurretContraption containing all blocks (including cannons and rotor master, excluding companion dummy parts)
		List<BlockPos> taken = new ArrayList<>();
		for (BlockPos p : all) {
			BlockState st = sl.getBlockState(p);
			if (st.isAir() || st.getBlock() instanceof TurretRingPartBlock) {
				continue;
			}
			taken.add(p.immutable());
		}
		TurretContraption contraption = new TurretContraption();
		if (!contraption.fillFromWorld(sl, rotorPos, taken)) {
			return null;
		}
		contraption.removeBlocksFromWorld(sl, BlockPos.ZERO);
		if (hasRotor) TurretRotorBlock.clearCompanions(sl, rotorPos, size, facing);
		for (SuperGlueEntity g : srcGlue) {
			g.discard();
		}

		double[] rot = poseQuat(initialYaw, 0.0, 0.0);
		Object ship = VsPhysics.shipAt(sl, rotorPos);
		Vec3 anchorWorld;
		if (spawnCenter != null) {
			anchorWorld = anchorForCenter(spawnCenter, size, facing, rot);
		} else if (ship != null) {
			Vec3 w = VsPhysics.pointToWorld(ship, Vec3.atLowerCornerOf(rotorPos), false);
			anchorWorld = w != null ? w.add(0, 0.2, 0) : Vec3.atLowerCornerOf(rotorPos).add(0, 0.2, 0);
		} else {
			anchorWorld = Vec3.atLowerCornerOf(rotorPos).add(0, 0.15, 0);
		}

		CranePartEntity part = CranePartEntity.create(sl, contraption, anchorWorld);
		part.setOwner(null);
		part.setSoftLift(true);
		part.snapPose(anchorWorld, rot);

		CompoundTag tag = new CompoundTag();
		tag.putInt("Size", size);
		tag.putInt("Facing", facing.get2DDataValue());
		tag.putDouble("Yaw", initialYaw);
		tag.putDouble("TiltX", 0.0);
		tag.putDouble("TiltZ", 0.0);
		tag.putDouble("TiltVx", 0.0);
		tag.putDouble("TiltVz", 0.0);
		tag.putDouble("Vx", 0.0);
		tag.putDouble("Vy", 0.0);
		tag.putDouble("Vz", 0.0);
		tag.putDouble("LastX", anchorWorld.x);
		tag.putDouble("LastY", anchorWorld.y);
		tag.putDouble("LastZ", anchorWorld.z);
		tag.putLong("NoDockUntil", sl.getGameTime() + DETACH_COOLDOWN_TICKS);
		ListTag gList = new ListTag();
		for (AABB b : glueBoxes) {
			CompoundTag c = new CompoundTag();
			c.putDouble("x0", b.minX); c.putDouble("y0", b.minY); c.putDouble("z0", b.minZ);
			c.putDouble("x1", b.maxX); c.putDouble("y1", b.maxY); c.putDouble("z1", b.maxZ);
			gList.add(c);
		}
		tag.put("Glue", gList);
		tag.put("PitchGroups", groups);
		part.getPersistentData().put(NBT, tag);

		sl.addFreshEntity(part);
		track(part);
		sl.playSound(null, anchorWorld.x, anchorWorld.y, anchorWorld.z,
				SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.7F, 0.85F);
		LOG.info("[turret] lifted {}x{} prefab turret into soft-physics entity {} at {}", size, size, part.getUUID(), anchorWorld);
		return part;
	}

	/** Same local suspension point for the rope solver and the client cable (rotated with current yaw/tilt). */
	public static Vec3 slingOffset(CompoundTag t) {
		int size = Math.max(2, t.getInt("Size"));
		Direction fac = Direction.from2DDataValue(t.getInt("Facing"));
		return rotatedOffset(size, fac, poseQuat(t), 1.4);
	}

	/** Interpolated world suspension point on the client matching the rendered turret pose. */
	public static Vec3 slingWorld(CranePartEntity part, CompoundTag link, float partialTicks) {
		double[] off = TurretRingSpec.centerOffset(Math.max(2, link.getInt("Size")), Direction.from2DDataValue(link.getInt("Facing")));
		return part.renderPoint(new Vec3(off[0], 1.4, off[1]), partialTicks);
	}

	public static ListTag slings(UUID hook) {
		ListTag out = new ListTag();
		synchronized (ACTIVE) {
			for (var ref : ACTIVE) {
				var part = ref.get();
				if (part == null || !part.isAlive()) continue;
				var t = marker(part);
				if (t == null || !t.hasUUID("HookId") || !hook.equals(t.getUUID("HookId"))) continue;
				var s = new CompoundTag();
				s.putInt("Id", part.getId());
				s.putUUID("Part", part.getUUID());
				s.putInt("Size", t.getInt("Size"));
				s.putInt("Facing", t.getInt("Facing"));
				s.putDouble("Yaw", t.getDouble("Yaw"));
				s.putDouble("TiltX", t.getDouble("TiltX"));
				s.putDouble("TiltZ", t.getDouble("TiltZ"));
				s.putDouble("Length", t.getDouble("RopeLen"));
				out.add(s);
			}
		}
		return out;
	}

	public static void attachHook(CranePartEntity part, BlockPos telPos, UUID hookId, double ropeLen) {
		CompoundTag t = marker(part);
		if (t == null) {
			return;
		}
		t.putUUID("HookId", hookId);
		t.putLong("HookTel", telPos.asLong());
		t.putDouble("RopeLen", Math.max(0.8, Math.min(24.0, ropeLen)));
		track(part);
	}

	/** Release any soft-physics turrets currently attached to {@code hookId}. */
	public static boolean releaseHook(UUID hookId) {
		boolean any = false;
		synchronized (ACTIVE) {
			for (WeakReference<CranePartEntity> ref : ACTIVE) {
				CranePartEntity p = ref.get();
				if (p == null || !p.isAlive()) continue;
				CompoundTag t = marker(p);
				if (t != null && t.hasUUID("HookId") && hookId.equals(t.getUUID("HookId"))) {
					t.remove("HookId");
					t.remove("HookTel");
					t.remove("RopeLen");
					any = true;
				}
			}
		}
		return any;
	}

	/** Convert a floating soft-physics turret back into world blocks preserving its pre-dynamic facing. */
	public static boolean blockify(ServerLevel sl, CranePartEntity part, @Nullable ServerPlayer player) {
		CompoundTag t = marker(part);
		if (t == null || !part.isAlive() || part.getContraption() == null) {
			return false;
		}
		int size = Math.max(2, t.getInt("Size"));
		Direction origFacing = Direction.from2DDataValue(t.getInt("Facing"));
		BlockPos base = BlockPos.containing(part.getX() + 0.5, Math.floor(part.getY() + 0.35), part.getZ() + 0.5);

		Map<BlockPos, StructureBlockInfo> blocks = part.getContraption().getBlocks();
		if (!clearFootprint(sl, base, size, origFacing)) return false;
		// Check obstruction
		for (Map.Entry<BlockPos, StructureBlockInfo> en : blocks.entrySet()) {
			if (en.getValue().state().isAir()) continue;
			BlockPos dst = base.offset(en.getKey());
			if (sl.isOutsideBuildHeight(dst) || !sl.isLoaded(dst)) {
				if (player != null) {
					player.displayClientMessage(Component.literal("无法方块化：目标区域超出范围或未加载"), true);
				}
				return false;
			}
			BlockState existing = sl.getBlockState(dst);
			if (!existing.isAir() && !existing.canBeReplaced()) {
				if (player != null) {
					player.displayClientMessage(Component.literal("无法方块化：目标位置有方块阻挡"), true);
				}
				return false;
			}
		}

		int placed = 0;
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (Map.Entry<BlockPos, StructureBlockInfo> en : blocks.entrySet()) {
			StructureBlockInfo info = en.getValue();
			if (info.state().isAir()) continue;
			BlockPos dst = base.offset(en.getKey());
			sl.setBlock(dst, info.state(), 2 | 16);
			if (info.nbt() != null) {
				CompoundTag nbt = info.nbt().copy();
				nbt.putInt("x", dst.getX());
				nbt.putInt("y", dst.getY());
				nbt.putInt("z", dst.getZ());
				BlockEntity be = sl.getBlockEntity(dst);
				if (be != null) {
					be.load(nbt);
					be.setChanged();
				}
			}
			minX = Math.min(minX, dst.getX()); minY = Math.min(minY, dst.getY()); minZ = Math.min(minZ, dst.getZ());
			maxX = Math.max(maxX, dst.getX()); maxY = Math.max(maxY, dst.getY()); maxZ = Math.max(maxZ, dst.getZ());
			placed++;
		}
		BlockState atBase = sl.getBlockState(base);
		if (atBase.getBlock() instanceof TurretRotorBlock rb) {
			rb.spawnCompanions(sl, base, atBase);
		}
		boolean droppedPitchGroups = false;
		if (placed > 0) {
			if (t.contains("PitchGroups", Tag.TAG_LIST)) {
				List<PitchGroup> restored = PitchGroup.read(t, Rotation.NONE);
				if (sl.getBlockEntity(base) instanceof TurretRotorBlockEntity rotor) {
					rotor.groups = restored;
					rotor.setChanged();
				} else if (sl.getBlockEntity(base.below()) instanceof TurretRingBlockEntity ring && !ring.active()) {
					ring.groups = restored;
					ring.setChanged();
				} else if (!restored.isEmpty()) {
					droppedPitchGroups = true;
				}
			}
			restoreGlue(sl, base, readGlue(t), new TurretTransfer(size, origFacing, origFacing),
					new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1));
		}
		part.setSoftLift(false);
		var lift = marker(part);
		part.getPersistentData().remove(NBT);
		if (lift != null && lift.hasUUID("HookId"))
			CraneRopeOps.syncHook(sl, BlockPos.of(lift.getLong("HookTel")));
		part.discard();
		sl.playSound(null, base, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.75F, 1.0F);
		if (player != null) {
			String suffix = droppedPitchGroups ? "；无内环，高低机编组未保留" : "";
			player.displayClientMessage(Component.literal("已将炮塔方块化（保持原朝向 " + origFacing.getName().toUpperCase() + "，共 " + placed + " 格" + suffix + "）"), true);
		}
		return true;
	}

	/** Place a soft-physics turret's blocks cleanly onto {@code ring.above()} rotated to match {@code ringFacing}. */
	@Nullable
	public static BlockPos placeOntoRing(ServerLevel sl, CranePartEntity part, BlockPos ring, int size,
			Direction ringFacing, Direction rotorFacing, List<AABB> savedGlue) {
		if (part.getContraption() == null) {
			return null;
		}
		if (!clearFootprint(sl, ring.above(), size, ringFacing)) return null;
		var frame = new TurretTransfer(size, rotorFacing, ringFacing);
		BlockPos base = ring.above();
		CompoundTag snapshot = marker(part);
		var groups = snapshot != null && snapshot.contains("PitchGroups", Tag.TAG_LIST) ? PitchGroup.read(snapshot, frame) : null;
		Map<BlockPos, StructureBlockInfo> blocks = part.getContraption().getBlocks();
		List<Map.Entry<BlockPos, StructureBlockInfo>> entries = new ArrayList<>();
		List<BlockPos> targets = new ArrayList<>();
		for (Map.Entry<BlockPos, StructureBlockInfo> en : blocks.entrySet()) {
			if (en.getValue().state().isAir()) continue;
			BlockPos dst = base.offset(frame.cell(en.getKey()));
			if (sl.isOutsideBuildHeight(dst) || !sl.isLoaded(dst)) {
				return null;
			}
			BlockState existing = sl.getBlockState(dst);
			if (!existing.isAir() && !existing.canBeReplaced()) {
				return null;
			}
			entries.add(en);
			targets.add(dst);
		}
		if (entries.isEmpty()) {
			return null;
		}
		BlockPos newRotor = ring.above();
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (int i = 0; i < entries.size(); i++) {
			StructureBlockInfo info = entries.get(i).getValue();
			BlockPos dst = targets.get(i);
			BlockState placedState = info.state().rotate(frame.rotation);
			sl.setBlock(dst, placedState, 2 | 16);
			if (info.nbt() != null) {
				CompoundTag nbt = info.nbt().copy();
				nbt.putInt("x", dst.getX());
				nbt.putInt("y", dst.getY());
				nbt.putInt("z", dst.getZ());
				BlockEntity be = sl.getBlockEntity(dst);
				if (be != null) {
					frame.rotateNbt(nbt);
					be.load(nbt);
					if (groups == null && be instanceof TurretRotorBlockEntity) groups = PitchGroup.read(nbt, frame);
					be.setChanged();
				}
			}
			if (placedState.getBlock() instanceof TurretRotorBlock) {
				newRotor = dst;
			}
			minX = Math.min(minX, dst.getX()); minY = Math.min(minY, dst.getY()); minZ = Math.min(minZ, dst.getZ());
			maxX = Math.max(maxX, dst.getX()); maxY = Math.max(maxY, dst.getY()); maxZ = Math.max(maxZ, dst.getZ());
		}
		BlockState rs = sl.getBlockState(newRotor);
		if (rs.getBlock() instanceof TurretRotorBlock rb) {
			rb.spawnCompanions(sl, newRotor, rs);
		}
		if (groups != null) {
			if (sl.getBlockEntity(newRotor) instanceof TurretRotorBlockEntity rotor) {
				rotor.groups = groups;
				rotor.setChanged();
			}
			if (sl.getBlockEntity(ring) instanceof TurretRingBlockEntity host) {
				host.groups = groups;
				host.setChanged();
			}
		}
		restoreGlue(sl, base, savedGlue, frame, new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1));
		part.setSoftLift(false);
		var lift = marker(part);
		part.getPersistentData().remove(NBT);
		if (lift != null && lift.hasUUID("HookId"))
			CraneRopeOps.syncHook(sl, BlockPos.of(lift.getLong("HookTel")));
		part.discard();
		return newRotor;
	}

	@SubscribeEvent
	public static void onEntityJoin(EntityJoinLevelEvent e) {
		if (!e.getLevel().isClientSide() && e.getEntity() instanceof CranePartEntity p && marker(p) != null) {
			p.setSoftLift(true);
			track(p);
		}
	}

	@SubscribeEvent
	public static void onServerStop(ServerStoppedEvent e) {
		synchronized (ACTIVE) {
			ACTIVE.clear();
			TurretLiftGrip.clear();
		}
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		List<CranePartEntity> batch;
		synchronized (ACTIVE) {
			if (ACTIVE.isEmpty()) { TurretLiftGrip.clear(); return; }
			batch = new ArrayList<>(ACTIVE.size());
			Iterator<WeakReference<CranePartEntity>> it = ACTIVE.iterator();
			while (it.hasNext()) {
				CranePartEntity p = it.next().get();
				if (p == null || !p.isAlive() || marker(p) == null) {
					it.remove();
				} else {
					batch.add(p);
				}
			}
		}
		Map<UUID, TurretLiftGrip.GripTarget> targets = TurretLiftGrip.targets(e.getServer(), batch);
		for (CranePartEntity part : batch) {
			if (part.level() instanceof ServerLevel sl) {
				step(sl, part, targets.get(part.getUUID()));
			}
		}
	}

	private static boolean clearFootprint(ServerLevel sl, BlockPos origin, int size, Direction facing) {
		for (BlockPos at : TurretRingSpec.footprint(origin, size, facing)) {
			if (!sl.isLoaded(at) || sl.isOutsideBuildHeight(at) || !sl.getWorldBorder().isWithinBounds(at)
					|| !sl.getBlockState(at).canBeReplaced()) return false;
		}
		return true;
	}

	static RopeStep solveRope(Vec3 hookW, Vec3 turretTop, Vec3 vel, double ropeLen) {
		double vx = vel.x * ROPE_TANGENT_DAMP;
		double vy = (vel.y - GRAVITY) * ROPE_TANGENT_DAMP;
		double vz = vel.z * ROPE_TANGENT_DAMP;
		Vec3 predicted = turretTop.add(vx, vy, vz);
		Vec3 fromHook = predicted.subtract(hookW);
		double dist = fromHook.length();
		if (dist <= ropeLen || dist <= 1.0e-5) {
			// Cable is slack: let gravity and surface support act naturally without pushing down.
			return new RopeStep(new Vec3(vx, vy, vz), false, false, 0.0, 0.0);
		}
		Vec3 n = fromHook.scale(1.0 / dist);
		double stretch = dist - ropeLen;
		double pull = Math.min(stretch, 1.5) * ROPE_STIFFNESS;
		double vRad = vx * n.x + vy * n.y + vz * n.z;
		if (vRad > 0.0) {
			double damp = vRad * ROPE_RADIAL_DAMP;
			vx -= n.x * damp;
			vy -= n.y * damp;
			vz -= n.z * damp;
		}
		vx -= n.x * pull;
		vy -= n.y * pull;
		vz -= n.z * pull;

		double drop = Math.max(0.5, -fromHook.y);
		double targetTiltX = clampTilt(Math.toDegrees(Math.atan2(fromHook.z, drop)) * 0.55);
		double targetTiltZ = clampTilt(Math.toDegrees(Math.atan2(-fromHook.x, drop)) * 0.55);
		boolean lifting = (-n.y > 0.25) && (stretch > 0.04 || vy > 0.02);
		return new RopeStep(new Vec3(vx, vy, vz), true, lifting, targetTiltX, targetTiltZ);
	}

	static double clampTilt(double deg) {
		return Math.max(-MAX_TILT_DEG, Math.min(MAX_TILT_DEG, deg));
	}

	static double[] stepTilt(double cur, double vel, double target) {
		double nextVel = (vel + (target - cur) * TILT_STIFFNESS) * TILT_DAMPING;
		double nextVal = clampTilt(cur + nextVel);
		if (Math.abs(nextVal) < 0.02 && Math.abs(nextVel) < 0.02 && Math.abs(target) < 0.02) {
			return new double[] {0.0, 0.0};
		}
		return new double[] {nextVal, nextVel};
	}

	private static double supportTopY(ServerLevel sl, double anchorX, double anchorY, double anchorZ,
			int size, Direction fac, double[] rot) {
		double[] off = TurretRingSpec.centerOffset(size, fac);
		double r = Math.max(0.45, size * 0.38);
		double[][] samples = {
			{off[0], off[1]},
			{off[0] - r, off[1] - r},
			{off[0] + r, off[1] - r},
			{off[0] - r, off[1] + r},
			{off[0] + r, off[1] + r}
		};
		Vec3 centerW = new Vec3(anchorX, anchorY, anchorZ).add(rotatedOffset(size, fac, rot, 0.0));
		List<Object> ships = VsPhysics.rayShips(sl, centerW, centerW, size + 2.0);
		double maxTop = Double.NEGATIVE_INFINITY;
		for (double[] s : samples) {
			double[] rv = CraneRigMath.rotate(rot, s[0] - 0.5, -0.5, s[1] - 0.5);
			double wx = anchorX + 0.5 + rv[0];
			double wy = anchorY + 0.5 + rv[1];
			double wz = anchorZ + 0.5 + rv[2];
			BlockPos under = BlockPos.containing(wx, Math.floor(wy - 0.05), wz);
			if (sl.isLoaded(under)) {
				VoxelShape shape = sl.getBlockState(under).getCollisionShape(sl, under);
				if (!shape.isEmpty()) {
					double topY = under.getY() + shape.max(Direction.Axis.Y);
					if (topY <= anchorY + 0.55) {
						maxTop = Math.max(maxTop, topY);
					}
				}
			}
			Vec3 wp = new Vec3(wx, wy, wz);
			for (Object ship : ships) {
				Vec3 lp = VsPhysics.pointToLocal(ship, wp, false);
				if (lp == null) continue;
				BlockPos sUnder = BlockPos.containing(lp.x, Math.floor(lp.y - 0.05), lp.z);
				if (!sl.isLoaded(sUnder)) continue;
				VoxelShape shape = sl.getBlockState(sUnder).getCollisionShape(sl, sUnder);
				if (shape.isEmpty()) continue;
				double localTop = sUnder.getY() + shape.max(Direction.Axis.Y);
				Vec3 wTop = VsPhysics.pointToWorld(ship, new Vec3(lp.x, localTop, lp.z), false);
				if (wTop != null && wTop.y <= anchorY + 0.55) {
					maxTop = Math.max(maxTop, wTop.y);
				}
			}
		}
		return maxTop;
	}

	private static void step(ServerLevel sl, CranePartEntity part, @Nullable TurretLiftGrip.GripTarget grip) {
		CompoundTag t = marker(part);
		if (t == null) return;
		int size = Math.max(2, t.getInt("Size"));
		Direction fac = Direction.from2DDataValue(t.getInt("Facing"));
		double yaw = t.getDouble("Yaw");
		double tiltX = t.getDouble("TiltX"), tiltZ = t.getDouble("TiltZ");
		double tiltVx = t.getDouble("TiltVx"), tiltVz = t.getDouble("TiltVz");
		double vx = t.getDouble("Vx"), vy = t.getDouble("Vy"), vz = t.getDouble("Vz");
		double lastX = t.getDouble("LastX"), lastY = t.getDouble("LastY"), lastZ = t.getDouble("LastZ");

		// Detect external movement (e.g. direct teleport/motion by external tools)
		double curX = part.getX(), curY = part.getY(), curZ = part.getZ();
		boolean externallyMoved = (curX - lastX) * (curX - lastX) + (curY - lastY) * (curY - lastY) + (curZ - lastZ) * (curZ - lastZ) > 0.0025;
		boolean lifting = false;
		double targetTiltX = 0.0, targetTiltZ = 0.0;
		double[] prevPose = poseQuat(yaw, tiltX, tiltZ);

		if (grip != null) {
			Vec3 delta = grip.position().subtract(part.position());
			Vec3 motion = delta.scale(Math.min(0.45, 0.65 / Math.max(0.01, delta.length())));
			curX += motion.x;
			curY += motion.y;
			curZ += motion.z;
			double yawDiff = CraneRigMath.wrap(grip.targetYaw() - yaw);
			yaw = CraneRigMath.wrap(yaw + yawDiff * 0.35);
			targetTiltX = clampTilt(motion.z * 14.0);
			targetTiltZ = clampTilt(-motion.x * 14.0);
			vx = motion.x * 0.4;
			vy = motion.y * 0.4;
			vz = motion.z * 0.4;
		} else if (externallyMoved) {
			vx = (curX - lastX) * 0.5;
			vy = (curY - lastY) * 0.5;
			vz = (curZ - lastZ) * 0.5;
			targetTiltX = clampTilt(vz * 12.0);
			targetTiltZ = clampTilt(-vx * 12.0);
		} else if (t.hasUUID("HookId")) {
			// Crane hook steel cable soft-physics pendulum (taut pulls, slack falls naturally)
			Entity hook = sl.getEntity(t.getUUID("HookId"));
			BlockPos telPos = BlockPos.of(t.getLong("HookTel"));
			Vec3 hookW = hook == null ? null : CraneRopeOps.hookWorld(sl, telPos, hook);
			if (hookW == null || !hook.isAlive()) {
				t.remove("HookId");
				t.remove("HookTel");
				t.remove("RopeLen");
				CraneRopeOps.syncHook(sl, telPos);
			} else {
				double ropeLen = Math.max(0.8, t.getDouble("RopeLen"));
				Vec3 turretTop = part.position().add(rotatedOffset(size, fac, prevPose, 1.4));
				RopeStep rs = solveRope(hookW, turretTop, new Vec3(vx, vy, vz), ropeLen);
				vx = rs.velocity().x;
				vy = rs.velocity().y;
				vz = rs.velocity().z;
				lifting = rs.lifting();
				targetTiltX = rs.targetTiltX();
				targetTiltZ = rs.targetTiltZ();
				double nextX = curX + vx;
				double nextY = curY + vy;
				double nextZ = curZ + vz;
				double topY = supportTopY(sl, nextX, nextY, nextZ, size, fac, prevPose);
				if (topY > Double.NEGATIVE_INFINITY && nextY < topY) {
					nextY = topY;
					if (vy < 0.0) vy = 0.0;
					vx *= 0.65;
					vz *= 0.65;
					if (!rs.taut()) {
						targetTiltX = 0.0;
						targetTiltZ = 0.0;
					}
				}
				curX = nextX;
				curY = nextY;
				curZ = nextZ;
			}
		} else {
			// Gentle gravity & multi-point world/VS-deck surface rest
			vy -= GRAVITY;
			vx *= AIR_DRAG;
			vy *= AIR_DRAG;
			vz *= AIR_DRAG;
			double nextX = curX + vx;
			double nextY = curY + vy;
			double nextZ = curZ + vz;
			double topY = supportTopY(sl, nextX, nextY, nextZ, size, fac, prevPose);
			if (topY > Double.NEGATIVE_INFINITY && nextY < topY) {
				nextY = topY;
				vy = 0.0;
				vx *= 0.65;
				vz *= 0.65;
			}
			curX = nextX;
			curY = nextY;
			curZ = nextZ;
		}

		double[] txStep = stepTilt(tiltX, tiltVx, targetTiltX);
		double[] tzStep = stepTilt(tiltZ, tiltVz, targetTiltZ);
		tiltX = txStep[0]; tiltVx = txStep[1];
		tiltZ = tzStep[0]; tiltVz = tzStep[1];

		double[] q = poseQuat(yaw, tiltX, tiltZ);
		part.setPose(new Vec3(curX, curY, curZ), q);
		if (Math.abs(curX - lastX) + Math.abs(curY - lastY) + Math.abs(curZ - lastZ) > 1.0e-4) {
			sl.getChunkSource().broadcast(part, new ClientboundTeleportEntityPacket(part));
		}
		t.putDouble("Yaw", yaw);
		t.putDouble("TiltX", tiltX);
		t.putDouble("TiltZ", tiltZ);
		t.putDouble("TiltVx", tiltVx);
		t.putDouble("TiltVz", tiltVz);
		t.putDouble("Vx", vx);
		t.putDouble("Vy", vy);
		t.putDouble("Vz", vz);
		t.putDouble("LastX", curX);
		t.putDouble("LastY", curY);
		t.putDouble("LastZ", curZ);

		// Auto-dock when within ~2.0m of a matching unoccupied outer ring (after detach cooldown)
		boolean blocked = false;
		if (t.hasUUID("HookId")) {
			blocked = blockedOrigin(sl, t, part.position().add(rotatedOffset(size, fac, q, 0.5)));
			if (ascending(lifting, vy, curY - lastY)) return;
		}
		if (sl.getGameTime() >= t.getLong("NoDockUntil") && (sl.getGameTime() & 3L) == 0L) {
			tryAutoDock(sl, part, t, size, fac, q, blocked);
		}
	}

	static boolean ascending(boolean taut, double vy, double moved) {
		return taut || vy > .02 || moved > .02;
	}

	static boolean blockedOrigin(ServerLevel sl, CompoundTag t, Vec3 center) {
		if (t.getBoolean("LeftOriginRing") || !t.contains("DetachedRingPos") || !t.hasUUID("HookId")) return false;
		BlockPos origin = BlockPos.of(t.getLong("DetachedRingPos"));
		if (!sl.isLoaded(origin)) return true;
		if (!(sl.getBlockEntity(origin) instanceof TurretRingBlockEntity ring)) return false;
		var ship = VsPhysics.shipAt(sl, origin);
		if (VsPhysics.shipId(ship) != t.getLong("DetachedRingShipId")) return false;
		Vec3 socket = ring.pivotCentre().add(0, ring.isHalfHeight() ? -1.5 : -1.0, 0);
		Vec3 world = ship == null ? socket : VsPhysics.pointToWorld(ship, socket, false);
		if (world == null || center.distanceToSqr(world) <= 3.5 * 3.5) return true;
		t.putBoolean("LeftOriginRing", true);
		return false;
	}

	static List<AABB> readGlue(CompoundTag snapshot) {
		ListTag tags = snapshot.getList("Glue", Tag.TAG_COMPOUND);
		List<AABB> boxes = new ArrayList<>(tags.size());
		for (int i = 0; i < tags.size(); i++) {
			var b = tags.getCompound(i);
			boxes.add(new AABB(b.getDouble("x0"), b.getDouble("y0"), b.getDouble("z0"),
					b.getDouble("x1"), b.getDouble("y1"), b.getDouble("z1")));
		}
		return boxes;
	}

	static void restoreGlue(ServerLevel level, BlockPos base, List<AABB> boxes, TurretTransfer frame, AABB fallback) {
		if (boxes.isEmpty()) {
			level.addFreshEntity(new SuperGlueEntity(level, fallback));
			return;
		}
		for (AABB box : boxes) {
			level.addFreshEntity(new SuperGlueEntity(level, frame.box(box).move(base)));
		}
	}

	private static void tryAutoDock(ServerLevel sl, CranePartEntity part, CompoundTag t, int size, Direction fac, double[] pose, boolean blocked) {
		Vec3 turretCenter = part.position().add(rotatedOffset(size, fac, pose, 0.5));
		double bestDistSq = AUTO_DOCK_DIST * AUTO_DOCK_DIST;
		TurretRingBlockEntity bestRing = null;

		List<Object> frames = new ArrayList<>(VsPhysics.rayShips(sl, turretCenter, turretCenter, 10));
		frames.add(null);
		for (Object ship : frames) {
			Vec3 local = ship == null ? turretCenter : VsPhysics.pointToLocal(ship, turretCenter, false);
			if (local == null) continue;
			BlockPos bp = BlockPos.containing(local);
			for (BlockPos p : BlockPos.betweenClosed(bp.offset(-4, -3, -4), bp.offset(4, 3, 4))) {
				if (!sl.isLoaded(p) || !(sl.getBlockEntity(p) instanceof TurretRingBlockEntity ring)
						|| ring.active() || ring.stowing() || ring.ringSize() != size) continue;
				// Measure against the seated rotor, not the assembly anchor above the frame.
				if (blocked && p.asLong() == t.getLong("DetachedRingPos")) continue;
				Vec3 socket = ring.pivotCentre().add(0, ring.isHalfHeight() ? -1.5 : -1.0, 0);
				Vec3 at = ship == null ? socket : VsPhysics.pointToWorld(ship, socket, false);
				if (at != null && at.distanceToSqr(turretCenter) < bestDistSq) {
					bestDistSq = at.distanceToSqr(turretCenter);
					bestRing = ring;
				}
			}
		}
		if (bestRing != null) {
			if (bestRing.dockFromSoftLift(sl, part, size, fac, readGlue(t))) {
				for (ServerPlayer sp : sl.getPlayers(pl -> pl.position().distanceToSqr(turretCenter) < 256.0)) {
					sp.displayClientMessage(Component.literal("炮塔已自动吸附安装至 " + size + "×" + size + " 座圈"), true);
				}
			}
		}
	}
}
