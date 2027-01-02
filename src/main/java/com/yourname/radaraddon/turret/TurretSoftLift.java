package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.crane.CraneRopeOps;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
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
	private static final double GRAVITY = 0.042;
	private static final double AIR_DRAG = 0.88;
	private static final double ROPE_STIFFNESS = 0.32;
	private static final double ROPE_DAMPING = 0.68;
	private static final int DETACH_COOLDOWN_TICKS = 45;

	private static final List<WeakReference<CranePartEntity>> ACTIVE = new ArrayList<>();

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

		Object ship = VsPhysics.shipAt(sl, rotorPos);
		Vec3 anchorWorld;
		if (spawnCenter != null) {
			double[] off = TurretRingSpec.centerOffset(size, facing);
			anchorWorld = new Vec3(spawnCenter.x - off[0], spawnCenter.y, spawnCenter.z - off[1]);
		} else if (ship != null) {
			Vec3 w = VsPhysics.pointToWorld(ship, Vec3.atLowerCornerOf(rotorPos), false);
			anchorWorld = w != null ? w.add(0, 0.2, 0) : Vec3.atLowerCornerOf(rotorPos).add(0, 0.2, 0);
		} else {
			anchorWorld = Vec3.atLowerCornerOf(rotorPos).add(0, 0.15, 0);
		}

		double[] rot = TurretRingBlockEntity.rotation(initialYaw);
		CranePartEntity part = CranePartEntity.create(sl, contraption, anchorWorld);
		part.setOwner(null);
		part.setSoftLift(true);
		part.snapPose(anchorWorld, rot);

		CompoundTag tag = new CompoundTag();
		tag.putInt("Size", size);
		tag.putInt("Facing", facing.get2DDataValue());
		tag.putDouble("Yaw", initialYaw);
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

	/** Same local suspension point for the rope solver and the client cable. */
	public static Vec3 slingOffset(CompoundTag t) {
		double[] off = TurretRingSpec.centerOffset(t.getInt("Size"), Direction.from2DDataValue(t.getInt("Facing")));
		return new Vec3(off[0], 1.4, off[1]);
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
		if (placed > 0) {
			if (sl.getBlockEntity(base) instanceof TurretRotorBlockEntity rotor && t.contains("PitchGroups", Tag.TAG_LIST)) {
				rotor.groups = PitchGroup.read(t, Rotation.NONE);
				rotor.setChanged();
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
			player.displayClientMessage(Component.literal("已将炮塔方块化（保持原朝向 " + origFacing.getName().toUpperCase() + "，共 " + placed + " 格）"), true);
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
		Map<UUID, Vec3> targets = TurretLiftGrip.targets(e.getServer(), batch);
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

	private static void step(ServerLevel sl, CranePartEntity part, @Nullable Vec3 grip) {
		CompoundTag t = marker(part);
		if (t == null) return;
		int size = Math.max(2, t.getInt("Size"));
		Direction fac = Direction.from2DDataValue(t.getInt("Facing"));
		double yaw = t.getDouble("Yaw");
		double vx = t.getDouble("Vx"), vy = t.getDouble("Vy"), vz = t.getDouble("Vz");
		double lastX = t.getDouble("LastX"), lastY = t.getDouble("LastY"), lastZ = t.getDouble("LastZ");

		// Detect external movement (e.g. the_vmod:physgun moving the entity directly)
		double curX = part.getX(), curY = part.getY(), curZ = part.getZ();
		boolean externallyMoved = (curX - lastX) * (curX - lastX) + (curY - lastY) * (curY - lastY) + (curZ - lastZ) * (curZ - lastZ) > 0.0025;
		boolean lifting = false;
		if (grip != null) {
			Vec3 delta = grip.subtract(part.position());
			Vec3 motion = delta.scale(Math.min(0.45, 0.65 / Math.max(0.01, delta.length())));
			curX += motion.x;
			curY += motion.y;
			curZ += motion.z;
			vx = vy = vz = 0;
		} else if (externallyMoved) {
			vx = (curX - lastX) * 0.5;
			vy = (curY - lastY) * 0.5;
			vz = (curZ - lastZ) * 0.5;
		} else if (t.hasUUID("HookId")) {
			// Crane hook steel cable soft-physics pendulum pull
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
				Vec3 turretTop = part.position().add(slingOffset(t));
				Vec3 target = new Vec3(hookW.x, hookW.y - ropeLen, hookW.z);
				Vec3 err = target.subtract(turretTop);
				lifting = err.y > .02;
				vx = (vx + err.x * ROPE_STIFFNESS) * ROPE_DAMPING;
				vy = (vy + err.y * ROPE_STIFFNESS) * ROPE_DAMPING;
				vz = (vz + err.z * ROPE_STIFFNESS) * ROPE_DAMPING;
				curX += vx;
				curY += vy;
				curZ += vz;
			}
		} else {
			// Gentle gravity & surface rest (non-VS soft physics)
			vy -= GRAVITY;
			vx *= AIR_DRAG;
			vy *= AIR_DRAG;
			vz *= AIR_DRAG;
			double nextX = curX + vx;
			double nextY = curY + vy;
			double nextZ = curZ + vz;
			double[] off = TurretRingSpec.centerOffset(size, fac);
			BlockPos under = BlockPos.containing(nextX + off[0], Math.floor(nextY - 0.05), nextZ + off[1]);
			if (sl.isLoaded(under) && !sl.getBlockState(under).getCollisionShape(sl, under).isEmpty()) {
				double topY = under.getY() + sl.getBlockState(under).getCollisionShape(sl, under).max(Direction.Axis.Y);
				if (nextY < topY) {
					nextY = topY;
					vy = 0.0;
					vx *= 0.65;
					vz *= 0.65;
				}
			}
			curX = nextX;
			curY = nextY;
			curZ = nextZ;
		}

		double[] q = TurretRingBlockEntity.rotation(yaw);
		part.setPose(new Vec3(curX, curY, curZ), q);
		if (Math.abs(curX - lastX) + Math.abs(curY - lastY) + Math.abs(curZ - lastZ) > 1.0e-4) {
			sl.getChunkSource().broadcast(part, new ClientboundTeleportEntityPacket(part));
		}
		t.putDouble("Vx", vx);
		t.putDouble("Vy", vy);
		t.putDouble("Vz", vz);
		t.putDouble("LastX", curX);
		t.putDouble("LastY", curY);
		t.putDouble("LastZ", curZ);

		// Auto-dock when within ~2.0m of a matching unoccupied outer ring (after detach cooldown)
		boolean blocked = false;
		if (t.hasUUID("HookId")) {
			double[] off = TurretRingSpec.centerOffset(size, fac);
			blocked = blockedOrigin(sl, t, part.position().add(off[0], .5, off[1]));
			if (ascending(lifting, vy, curY - lastY)) return;
		}
		if (sl.getGameTime() >= t.getLong("NoDockUntil") && (sl.getGameTime() & 3L) == 0L) {
			tryAutoDock(sl, part, t, size, fac, blocked);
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

	private static void tryAutoDock(ServerLevel sl, CranePartEntity part, CompoundTag t, int size, Direction fac, boolean blocked) {
		double[] off = TurretRingSpec.centerOffset(size, fac);
		Vec3 turretCenter = new Vec3(part.getX() + off[0], part.getY() + 0.5, part.getZ() + off[1]);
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
