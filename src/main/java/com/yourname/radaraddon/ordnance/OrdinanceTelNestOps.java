package com.yourname.radaraddon.ordnance;

import com.simibubi.create.AllInteractionBehaviours;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.foundation.collision.Matrix3d;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.FlameLauncherOps;
import com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedFarRocketContraption;
import com.yourname.radaraddon.bread.cannon.MountedFlameLauncherContraption;
import com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption;
import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import com.yourname.radaraddon.bread.cannon.MountedTargetPointerContraption;
import com.yourname.radaraddon.bread.cannon.MountableAaLauncher;
import com.yourname.radaraddon.bread.cannon.OrdinanceRailAssembly;
import com.yourname.radaraddon.block.TargetPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlock;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 一级 {@code ordinance_tel} 组装时把二级转台 / CBC 炮座的朝向面结构剥开，
 * 再挂成骑乘子 Contraption（方位+俯仰）。
 */
public final class OrdinanceTelNestOps {

	private static final int MAX_HUBS = 8;
	private static final int MAX_PEEL = 4096;
	private static final int MAX_WALK = 100000;
	private static final String NBT_SEAT = "TelNestSeat";
	private static final WeakHashMap<Entity, OrdinanceTelNestControl> TEL = new WeakHashMap<>();
	private static final WeakHashMap<Entity, OrdinanceTelCbcControl> CBC = new WeakHashMap<>();
	private static final WeakHashMap<Entity, BlockPos> SEAT = new WeakHashMap<>();
	/** Child servo settings read from entity NBT before its controller exists (consumed by controlFor). */
	private static final WeakHashMap<Entity, CompoundTag> RESTORED = new WeakHashMap<>();
	private static final String NBT_SERVO = "TelNestServo";
	/** Client: re-snap a child only when a fresh packet says it is this far off (otherwise both sides run the same servo). */
	private static final float RESNAP_DEG = 12.0F;
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static final Set<String> WARNED = new HashSet<>();
	@Nullable
	private static java.lang.reflect.Field crsMatrix;
	private static boolean crsMatrixTried;
	/** Child contraptions whose bounds were already widened to a sphere (never widen twice). */
	private static final WeakHashMap<Contraption, Boolean> SPHERED = new WeakHashMap<>();
	private static boolean checks;

	private OrdinanceTelNestOps() {}

	public static void boot() {
		if (checks) {
			return;
		}
		checks = true;
		BlockMovementChecks.registerNotSupportiveCheck((state, facing) -> {
			Direction cut = cutFace(state);
			if (cut == null) {
				return BlockMovementChecks.CheckResult.PASS;
			}
			return BlockMovementChecks.CheckResult.of(cut == facing);
		});
		try {
			AllInteractionBehaviours.registerBehaviour(RadarAddonMod.ORDINANCE_TEL.get(),
					new OrdinanceTelMovingInteraction());
		} catch (Throwable ignored) {
		}
	}

	public static void prepareParent(OrdinanceTelContraption parent, Level world, BlockPos primary) {
		if (parent == null || world == null || primary == null) {
			return;
		}
		parent.skipWorld.clear();
		parent.keptNests.clear();
		parent.primaryPos = primary.immutable();
		Direction face = parent.getFacing();
		if (face == null) {
			return;
		}
		List<OrdinanceTelNestHub> hubs = discoverHubs(world, primary, face);
		discoverLiveHubs(world, primary, hubs);
		parkHubs(world, primary, parent, hubs);
		for (OrdinanceTelNestHub hub : hubs) {
			if (liveKept(parent, hub)) {
				floodReserved(world, parent, hub);
			}
		}
	}

	@Nullable
	public static Direction cutFace(BlockState state) {
		if (state == null) {
			return null;
		}
		if (state.getBlock() instanceof OrdinanceTelBlock) {
			return OrdinanceTelBlock.axisOf(state);
		}
		if (state.getBlock() instanceof CannonMountBlock && state.hasProperty(CannonMountBlock.VERTICAL_DIRECTION)) {
			return state.getValue(CannonMountBlock.VERTICAL_DIRECTION).getOpposite();
		}
		if (state.getBlock() instanceof FixedCannonMountBlock && state.hasProperty(BlockStateProperties.FACING)) {
			return state.getValue(BlockStateProperties.FACING);
		}
		return null;
	}

	public static int kindOf(BlockState state) {
		if (state == null) {
			return 0;
		}
		if (state.getBlock() instanceof OrdinanceTelBlock) {
			return OrdinanceTelNestHub.KIND_TEL;
		}
		if (state.getBlock() instanceof CannonMountBlock) {
			return OrdinanceTelNestHub.KIND_CBC_MOUNT;
		}
		if (state.getBlock() instanceof FixedCannonMountBlock) {
			return OrdinanceTelNestHub.KIND_CBC_FIXED;
		}
		return 0;
	}

	private static List<OrdinanceTelNestHub> discoverHubs(Level world, BlockPos primary, Direction primaryFace) {
		List<OrdinanceTelNestHub> out = new ArrayList<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> visited = new HashSet<>();
		Set<SuperGlueEntity> glue = new HashSet<>();
		BlockPos start = primary.relative(primaryFace);
		q.add(start);
		visited.add(start);
		visited.add(primary);
		while (!q.isEmpty() && visited.size() < MAX_WALK && out.size() < MAX_HUBS) {
			BlockPos cur = q.removeFirst();
			BlockState st = world.getBlockState(cur);
			int kind = kindOf(st);
			Direction cut = cutFace(st);
			if (kind != 0 && !cur.equals(primary)) {
				out.add(new OrdinanceTelNestHub(kind, cur, BlockPos.ZERO, cut == null ? Direction.UP : cut,
						new CompoundTag()));
				for (Direction d : Direction.values()) {
					if (cut != null && d == cut) {
						continue;
					}
					BlockPos n = cur.relative(d);
					if (visited.add(n)) {
						q.add(n);
					}
				}
				continue;
			}
			if (!BlockMovementChecks.isMovementNecessary(st, world, cur)) {
				continue;
			}
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (visited.contains(n) || n.equals(primary)) {
					continue;
				}
				if (!linked(world, cur, st, d, n, glue)) {
					continue;
				}
				visited.add(n);
				q.add(n);
			}
		}
		return out;
	}

	private static boolean liveKept(OrdinanceTelContraption parent, OrdinanceTelNestHub hub) {
		if (parent == null || hub == null || parent.keptNests.isEmpty()) {
			return false;
		}
		for (AbstractContraptionEntity e : parent.keptNests) {
			if (e != null && e.isAlive() && e.blockPosition().closerThan(hub.worldPos, 6)) {
				return true;
			}
		}
		return false;
	}

	private static void discoverLiveHubs(Level world, BlockPos primary, List<OrdinanceTelNestHub> out) {
		if (world == null || primary == null || out == null || out.size() >= MAX_HUBS) {
			return;
		}
		Set<BlockPos> have = new HashSet<>();
		for (OrdinanceTelNestHub h : out) {
			have.add(h.worldPos);
		}
		AABB box = new AABB(primary).inflate(96.0);
		for (ControlledContraptionEntity e : world.getEntitiesOfClass(ControlledContraptionEntity.class, box)) {
			if (out.size() >= MAX_HUBS || e == null || !e.isAlive() || e.isPassenger()) {
				continue;
			}
			if (!(e.getContraption() instanceof BearingContraption bc) || bc.getFacing() == null) {
				continue;
			}
			BlockPos hubPos = BlockPos.containing(e.getX(), e.getY(), e.getZ()).relative(bc.getFacing().getOpposite());
			if (hubPos.equals(primary) || !have.add(hubPos)) {
				continue;
			}
			BlockState st = world.getBlockState(hubPos);
			if (kindOf(st) != OrdinanceTelNestHub.KIND_TEL) {
				continue;
			}
			Direction cut = cutFace(st);
			out.add(new OrdinanceTelNestHub(OrdinanceTelNestHub.KIND_TEL, hubPos, BlockPos.ZERO,
					cut == null ? Direction.UP : cut, new CompoundTag()));
		}
		for (PitchOrientedContraptionEntity e : world.getEntitiesOfClass(PitchOrientedContraptionEntity.class, box)) {
			if (out.size() >= MAX_HUBS || e == null || !e.isAlive() || e.isPassenger()) {
				continue;
			}
			ExistingBlockEntities.forEach(world, e.blockPosition(), 4, 4, 4, be -> {
				if (out.size() >= MAX_HUBS || be == null) {
					return;
				}
				BlockPos at = be.getBlockPos();
				if (at.equals(primary) || have.contains(at)) {
					return;
				}
				int kind = kindOf(world.getBlockState(at));
				if (kind == 0 || kind == OrdinanceTelNestHub.KIND_TEL) {
					return;
				}
				have.add(at);
				Direction cut = cutFace(world.getBlockState(at));
				out.add(new OrdinanceTelNestHub(kind, at, BlockPos.ZERO, cut == null ? Direction.UP : cut,
						new CompoundTag()));
			});
		}
	}

	private static void parkHubs(Level world, BlockPos primary, OrdinanceTelContraption parent,
			List<OrdinanceTelNestHub> hubs) {
		if (hubs == null || hubs.isEmpty() || parent == null) {
			return;
		}
		for (OrdinanceTelNestHub hub : hubs) {
			BlockEntity be = ExistingBlockEntities.get(world, hub.worldPos);
			if (be instanceof OrdinanceTelBlockEntity tel && !tel.getBlockPos().equals(primary)) {
				keepAlive(parent, tel.releaseMoved(), hub, primary, tel.saveWithoutMetadata());
			} else if (be instanceof CannonMountBlockEntity mount) {
				keepAlive(parent, releaseCbc(mount), hub, primary, null);
			} else if (be instanceof FixedCannonMountBlockEntity fixed) {
				keepAlive(parent, releaseCbc(fixed), hub, primary, null);
			}
		}
		AABB box = new AABB(primary).inflate(96.0);
		for (ControlledContraptionEntity e : world.getEntitiesOfClass(ControlledContraptionEntity.class, box)) {
			if (e.isPassenger() || !e.isAlive() || parent.keptNests.contains(e)) {
				continue;
			}
			for (OrdinanceTelNestHub hub : hubs) {
				if (hub.kind == OrdinanceTelNestHub.KIND_TEL && e.blockPosition().closerThan(hub.worldPos, 4)) {
					keepAlive(parent, e, hub, primary, null);
					break;
				}
			}
		}
		for (PitchOrientedContraptionEntity e : world.getEntitiesOfClass(PitchOrientedContraptionEntity.class, box)) {
			if (e.isPassenger() || !e.isAlive() || parent.keptNests.contains(e)) {
				continue;
			}
			for (OrdinanceTelNestHub hub : hubs) {
				if (hub.kind != OrdinanceTelNestHub.KIND_TEL && e.blockPosition().closerThan(hub.worldPos, 6)) {
					keepAlive(parent, e, hub, primary, null);
					break;
				}
			}
		}
	}

	private static void keepAlive(OrdinanceTelContraption parent, AbstractContraptionEntity e,
			OrdinanceTelNestHub hub, BlockPos primary, @Nullable CompoundTag nbt) {
		if (parent == null || e == null || !e.isAlive() || e.isPassenger()) {
			return;
		}
		reserveMoved(parent, e);
		if (!parent.keptNests.contains(e)) {
			parent.keptNests.add(e);
		}
		if (e instanceof ControlledContraptionEntity cce) {
			boolean yaw = hub != null ? hub.yawAxis() : childYawAxis(cce);
			OrdinanceTelNestControl ctrl = new OrdinanceTelNestControl(primary, yaw, nbt);
			ctrl.attach(cce);
			ctrl.snapTo(cce.getAngle(1.0F));
			TEL.put(cce, ctrl);
		} else if (e instanceof PitchOrientedContraptionEntity poce) {
			OrdinanceTelCbcControl ctrl = new OrdinanceTelCbcControl(primary);
			ctrl.bind(poce);
			CBC.put(poce, ctrl);
		}
	}

	private static void reserveMoved(OrdinanceTelContraption parent, AbstractContraptionEntity e) {
		if (parent == null || e == null || e.getContraption() == null) {
			return;
		}
		Contraption c = e.getContraption();
		if (c.getBlocks() == null) {
			return;
		}
		for (BlockPos local : c.getBlocks().keySet()) {
			if (local == null) {
				continue;
			}
			Vec3 at = e.toGlobalVector(VecHelper.getCenterOf(local), 1.0F);
			parent.skipWorld.add(BlockPos.containing(at.x, at.y, at.z));
		}
	}

	@Nullable
	private static AbstractContraptionEntity releaseCbc(BlockEntity be) {
		if (be == null) {
			return null;
		}
		AbstractContraptionEntity e = null;
		if (be instanceof CannonMountBlockEntity mount) {
			e = mount.getContraption();
		} else if (be instanceof FixedCannonMountBlockEntity fixed) {
			e = fixed.getContraption();
		}
		if (e == null || !e.isAlive()) {
			return null;
		}
		clearCbcMount(be);
		return e;
	}

	private static void clearCbcMount(Object be) {
		if (be == null) {
			return;
		}
		for (Class<?> c = be.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			for (String name : new String[] {"mountedContraption", "running"}) {
				try {
					Field f = c.getDeclaredField(name);
					f.setAccessible(true);
					if (f.getType() == boolean.class) {
						f.setBoolean(be, false);
					} else {
						f.set(be, null);
					}
				} catch (Throwable ignored) {
				}
			}
		}
	}

	private static void floodReserved(Level world, OrdinanceTelContraption parent, OrdinanceTelNestHub hub) {
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		Set<SuperGlueEntity> glue = new HashSet<>();
		BlockPos front = hub.worldPos.relative(hub.face);
		if (hub.kind != OrdinanceTelNestHub.KIND_TEL) {
			BlockPos assembly = assemblyPos(world, hub);
			if (assembly != null && !world.getBlockState(assembly).isAir() && seen.add(assembly)) {
				q.add(assembly);
			}
		}
		if (front != null && !world.getBlockState(front).isAir() && seen.add(front)) {
			q.add(front);
		}
		for (BlockPos p : new ArrayList<>(parent.skipWorld)) {
			if (p != null && !p.equals(hub.worldPos) && !world.getBlockState(p).isAir() && seen.add(p)) {
				q.add(p);
			}
		}
		for (Direction d : Direction.values()) {
			BlockPos n = hub.worldPos.relative(d);
			if (dot(n.subtract(hub.worldPos), hub.face) > 0 && !world.getBlockState(n).isAir() && seen.add(n)) {
				q.add(n);
			}
		}
		if (q.isEmpty()) {
			return;
		}
		while (!q.isEmpty() && seen.size() < MAX_PEEL) {
			BlockPos cur = q.removeFirst();
			if (cur.equals(hub.worldPos) || dot(cur.subtract(hub.worldPos), hub.face) <= 0) {
				continue;
			}
			parent.skipWorld.add(cur.immutable());
			BlockState st = world.getBlockState(cur);
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (n.equals(hub.worldPos) || seen.contains(n)) {
					continue;
				}
				if (dot(n.subtract(hub.worldPos), hub.face) <= 0) {
					continue;
				}
				if (!linked(world, cur, st, d, n, glue)) {
					continue;
				}
				seen.add(n);
				q.add(n);
			}
		}
	}

	private static boolean linked(Level world, BlockPos from, BlockState fromState, Direction dir, BlockPos to,
			Set<SuperGlueEntity> glue) {
		BlockState toState = world.getBlockState(to);
		if (toState == null || toState.isAir()) {
			return false;
		}
		if (!BlockMovementChecks.isMovementNecessary(toState, world, to)) {
			return false;
		}
		if (SuperGlueEntity.isGlued(world, from, dir, glue)) {
			return true;
		}
		if (BlockMovementChecks.isBlockAttachedTowards(toState, world, to, dir.getOpposite())) {
			return true;
		}
		boolean canStick = !BlockMovementChecks.isBrittle(toState) && fromState.canStickTo(toState)
				&& toState.canStickTo(fromState);
		if (!canStick) {
			return false;
		}
		if (BlockMovementChecks.isNotSupportive(fromState, dir)) {
			return false;
		}
		if (BlockMovementChecks.isNotSupportive(toState, dir.getOpposite())) {
			return false;
		}
		return true;
	}

	public static void peelAndPrepare(OrdinanceTelContraption parent, Level world) {
		if (parent == null || world == null || parent.getBlocks() == null || parent.anchor == null) {
			return;
		}
		dropSkip(parent);
		List<OrdinanceTelNestHub> hubs = listHubs(parent);
		parent.nests.clear();
		parent.nests.addAll(hubs);
		if (hubs.isEmpty()) {
			parent.rebuildBounds();
			return;
		}
		for (OrdinanceTelNestHub hub : hubs) {
			if (hub.kind == OrdinanceTelNestHub.KIND_TEL) {
				peelInFront(parent, hub);
				peelWorldFront(world, parent, hub);
			} else {
				prepareCbc(parent, world, hub);
			}
		}
		parent.rebuildBounds();
	}

	public static void bakeRestPose(OrdinanceTelBlockEntity tel, @Nullable OrdinanceTelContraption oc) {
		if (tel == null) {
			return;
		}
		if (oc == null && tel.moved() != null && tel.moved().getContraption() instanceof OrdinanceTelContraption c) {
			oc = c;
		}
		float rest = 0.0F;
		boolean haveRest = false;
		Direction pitchFace = null;
		if (oc != null && oc.nests != null) {
			for (OrdinanceTelNestHub hub : oc.nests) {
				if (hub == null || hub.yawAxis()) {
					continue;
				}
				pitchFace = hub.face;
				Direction voted = voteBarrel(hub);
				if (voted != null) {
					rest = voted.toYRot();
					haveRest = true;
					break;
				}
				Vec3 far = furthestFromBlocks(hub.peeled, hub.face == null ? Direction.Axis.Y : hub.face.getAxis());
				if (far != null && far.horizontalDistanceSqr() > 0.25) {
					rest = (float) Math.toDegrees(Math.atan2(-far.x, far.z));
					haveRest = true;
					break;
				}
			}
		}
		if (!haveRest) {
			AbstractContraptionEntity parent = tel.moved();
			if (parent != null) {
				for (Entity p : parent.getPassengers()) {
					if (!(p instanceof ControlledContraptionEntity nested) || nested.getContraption() == null
							|| nested.getContraption().getBlocks() == null || childYawAxis(nested)) {
						continue;
					}
					if (nested.getContraption() instanceof BearingContraption bc && bc.getFacing() != null) {
						pitchFace = bc.getFacing();
					}
					Direction voted = voteBarrelBlocks(nested.getContraption().getBlocks());
					if (voted != null) {
						rest = voted.toYRot();
						haveRest = true;
						break;
					}
					Vec3 far = furthestFromBlocks(nested.getContraption().getBlocks(), nested.getRotationAxis());
					if (far != null && far.horizontalDistanceSqr() > 0.25) {
						rest = (float) Math.toDegrees(Math.atan2(-far.x, far.z));
						haveRest = true;
						break;
					}
				}
			}
		}
		if (!haveRest && oc != null && oc.getBlocks() != null) {
			Direction voted = voteBarrelBlocks(oc.getBlocks());
			if (voted != null) {
				rest = voted.toYRot();
				haveRest = true;
			}
		}
		float sign = -1.0F;
		if (pitchFace != null && pitchFace.getAxis().isHorizontal()) {
			float rad = rest * ((float) Math.PI / 180.0F);
			Vec3 barrel = new Vec3(-Mth.sin(rad), 0.0, Mth.cos(rad));
			Vec3 axis = new Vec3(pitchFace.getStepX(), pitchFace.getStepY(), pitchFace.getStepZ());
			double cy = axis.cross(barrel).y;
			if (cy > 1.0E-4) {
				sign = 1.0F;
			} else if (cy < -1.0E-4) {
				sign = -1.0F;
			}
		}
		tel.setRestPose(rest, sign);
	}

	@Nullable
	private static Direction voteBarrel(OrdinanceTelNestHub hub) {
		if (hub != null && hub.cbc != null) {
			try {
				Direction ori = hub.cbc.initialOrientation();
				if (ori != null && ori.getAxis().isHorizontal()) {
					return ori;
				}
			} catch (Throwable ignored) {
			}
		}
		return hub == null ? null : voteBarrelBlocks(hub.peeled);
	}

	@Nullable
	private static Direction voteBarrelBlocks(Map<BlockPos, StructureBlockInfo> blocks) {
		if (blocks == null || blocks.isEmpty()) {
			return null;
		}
		int[] n = new int[4];
		int max = 0;
		Direction best = null;
		for (StructureBlockInfo info : blocks.values()) {
			if (info == null || info.state() == null) {
				continue;
			}
			Direction f = horizFace(info.state());
			if (f == null) {
				continue;
			}
			int i = f.get2DDataValue();
			n[i]++;
			if (n[i] > max) {
				max = n[i];
				best = f;
			}
		}
		return max >= 1 ? best : null;
	}

	@Nullable
	private static Vec3 furthestFromBlocks(Map<BlockPos, StructureBlockInfo> blocks, Direction.Axis axis) {
		if (blocks == null || blocks.isEmpty()) {
			return null;
		}
		Vec3 best = null;
		double bestD = 0.0;
		for (BlockPos p : blocks.keySet()) {
			if (p == null) {
				continue;
			}
			double x = p.getX();
			double y = p.getY();
			double z = p.getZ();
			if (axis == Direction.Axis.X) {
				x = 0.0;
			} else if (axis == Direction.Axis.Y) {
				y = 0.0;
			} else if (axis == Direction.Axis.Z) {
				z = 0.0;
			}
			double h = x * x + z * z;
			if (h > bestD) {
				bestD = h;
				best = new Vec3(x, y, z);
			}
		}
		return best;
	}

	@Nullable
	private static Direction horizFace(BlockState st) {
		if (st == null) {
			return null;
		}
		if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			Direction d = st.getValue(BlockStateProperties.HORIZONTAL_FACING);
			return d.getAxis().isHorizontal() ? d : null;
		}
		if (st.hasProperty(BlockStateProperties.FACING)) {
			Direction d = st.getValue(BlockStateProperties.FACING);
			return d.getAxis().isHorizontal() ? d : null;
		}
		return null;
	}

	private static List<OrdinanceTelNestHub> listHubs(OrdinanceTelContraption parent) {
		List<OrdinanceTelNestHub> out = new ArrayList<>();
		for (Map.Entry<BlockPos, StructureBlockInfo> e : parent.getBlocks().entrySet()) {
			if (out.size() >= MAX_HUBS) {
				break;
			}
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			int kind = kindOf(info.state());
			if (kind == 0) {
				continue;
			}
			Direction face = cutFace(info.state());
			if (face == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			BlockPos worldPos = parent.anchor.offset(local);
			CompoundTag nbt = info.nbt() != null ? info.nbt() : new CompoundTag();
			out.add(new OrdinanceTelNestHub(kind, worldPos, local, face, nbt));
		}
		return out;
	}

	private static void peelInFront(OrdinanceTelContraption parent, OrdinanceTelNestHub hub) {
		Map<BlockPos, StructureBlockInfo> blocks = parent.getBlocks();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> peel = new HashSet<>();
		for (Direction d : Direction.values()) {
			BlockPos n = hub.localPos.relative(d);
			if (!blocks.containsKey(n) || n.equals(hub.localPos)) {
				continue;
			}
			if (d != hub.face && dot(n.subtract(hub.localPos), hub.face) <= 0) {
				continue;
			}
			q.add(n);
			peel.add(n);
		}
		while (!q.isEmpty() && peel.size() < MAX_PEEL) {
			BlockPos cur = q.removeFirst();
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (n.equals(hub.localPos) || peel.contains(n) || !blocks.containsKey(n)) {
					continue;
				}
				if (dot(n.subtract(hub.localPos), hub.face) <= 0) {
					continue;
				}
				peel.add(n);
				q.add(n);
			}
		}
		for (BlockPos p : peel) {
			StructureBlockInfo info = blocks.get(p);
			if (info != null) {
				hub.peeled.put(p.immutable(), info);
			}
			if (parent.presentBlockEntities != null) {
				BlockEntity be = parent.presentBlockEntities.get(p);
				if (be != null) {
					hub.peeledBE.put(p.immutable(), be);
				}
			}
		}
		drop(parent, peel);
	}

	private static void peelWorldFront(Level world, OrdinanceTelContraption parent, OrdinanceTelNestHub hub) {
		if (world == null || parent == null || parent.anchor == null || hub == null || hub.face == null) {
			return;
		}
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		BlockPos front = hub.worldPos.relative(hub.face);
		if (!world.getBlockState(front).isAir() && seen.add(front)) {
			q.add(front);
		}
		for (BlockPos local : new ArrayList<>(hub.peeled.keySet())) {
			BlockPos w = parent.anchor.offset(local);
			if (w != null && !world.getBlockState(w).isAir() && seen.add(w)) {
				q.add(w);
			}
		}
		Set<SuperGlueEntity> glue = new HashSet<>();
		while (!q.isEmpty() && seen.size() < MAX_PEEL) {
			BlockPos cur = q.removeFirst();
			if (cur.equals(hub.worldPos) || dot(cur.subtract(hub.worldPos), hub.face) <= 0) {
				continue;
			}
			BlockPos local = cur.subtract(parent.anchor);
			boolean inParent = parent.getBlocks() != null && parent.getBlocks().containsKey(local);
			if (inParent && !hub.peeled.containsKey(local)) {
				continue;
			}
			if (!hub.peeled.containsKey(local) && !world.getBlockState(cur).isAir()) {
				BlockState st = world.getBlockState(cur);
				BlockEntity be = ExistingBlockEntities.get(world, cur);
				CompoundTag nbt = be != null ? be.saveWithFullMetadata() : null;
				hub.peeled.put(local.immutable(), new StructureBlockInfo(cur, st, nbt));
				if (be != null) {
					hub.peeledBE.put(local.immutable(), be);
				}
			}
			BlockState st = world.getBlockState(cur);
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (n.equals(hub.worldPos) || seen.contains(n)) {
					continue;
				}
				if (dot(n.subtract(hub.worldPos), hub.face) <= 0) {
					continue;
				}
				BlockPos nLocal = n.subtract(parent.anchor);
				boolean nParent = parent.getBlocks() != null && parent.getBlocks().containsKey(nLocal);
				if (nParent && !hub.peeled.containsKey(nLocal)) {
					continue;
				}
				if (!linked(world, cur, st, d, n, glue)) {
					continue;
				}
				seen.add(n);
				q.add(n);
			}
		}
	}

	private static void prepareCbc(OrdinanceTelContraption parent, Level world, OrdinanceTelNestHub hub) {
		BlockPos assembly = assemblyPos(world, hub);
		if (assembly == null || world.isEmptyBlock(assembly)) {
			return;
		}
		try {
			AbstractMountedCannonContraption mounted = resolveMounted(world, assembly);
			if (mounted == null || !mounted.assemble(world, assembly)) {
				return;
			}
			hub.cbc = mounted;
			Set<BlockPos> peel = new HashSet<>();
			if (mounted.getBlocks() != null) {
				for (BlockPos local : mounted.getBlocks().keySet()) {
					if (local != null && mounted.anchor != null) {
						peel.add(local.offset(mounted.anchor).subtract(parent.anchor));
					}
				}
			}
			drop(parent, peel);
		} catch (AssemblyException ignored) {
		} catch (Throwable t) {
			warnOnce("peel nested hubs", t);
		}
	}

	private static void drop(OrdinanceTelContraption parent, Set<BlockPos> peel) {
		if (peel == null || peel.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<BlockPos, StructureBlockInfo>> it = parent.getBlocks().entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<BlockPos, StructureBlockInfo> e = it.next();
			if (e.getKey() != null && peel.contains(e.getKey())) {
				it.remove();
			}
		}
		if (parent.presentBlockEntities != null) {
			parent.presentBlockEntities.keySet().removeIf(peel::contains);
		}
	}

	private static void dropSkip(OrdinanceTelContraption parent) {
		if (parent.skipWorld.isEmpty() || parent.anchor == null) {
			return;
		}
		Set<BlockPos> peel = new HashSet<>();
		for (BlockPos worldPos : parent.skipWorld) {
			if (worldPos != null) {
				peel.add(worldPos.subtract(parent.anchor));
			}
		}
		drop(parent, peel);
	}

	private static int dot(Vec3i rel, Direction face) {
		if (rel == null || face == null) {
			return 0;
		}
		return rel.getX() * face.getStepX() + rel.getY() * face.getStepY() + rel.getZ() * face.getStepZ();
	}

	@Nullable
	private static BlockPos assemblyPos(Level world, OrdinanceTelNestHub hub) {
		if (hub.kind == OrdinanceTelNestHub.KIND_CBC_MOUNT) {
			BlockPos two = hub.worldPos.relative(hub.face, 2);
			if (world != null && !world.isEmptyBlock(two)) {
				return two;
			}
			return hub.worldPos.relative(hub.face);
		}
		if (hub.kind == OrdinanceTelNestHub.KIND_CBC_FIXED) {
			return hub.worldPos.relative(hub.face);
		}
		return hub.worldPos.relative(hub.face);
	}

	public static void prebindKept(OrdinanceTelBlockEntity tel, ControlledContraptionEntity parent) {
		if (tel == null || parent == null || !(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return;
		}
		if (oc.keptNests.isEmpty()) {
			return;
		}
		for (AbstractContraptionEntity e : oc.keptNests) {
			if (e == null || !e.isAlive()) {
				continue;
			}
			OrdinanceTelNestHub hub = nearestHub(oc, e);
			if (hub == null) {
				hub = hubFromKept(oc, parent, e);
			}
			if (hub != null) {
				bindNest(oc, e, hub);
			}
		}
	}

	public static void spawnOn(OrdinanceTelBlockEntity tel, ControlledContraptionEntity parent) {
		if (tel == null || parent == null || !(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return;
		}
		Level world = tel.getLevel();
		if (world == null || world.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(world)) {
			return;
		}
		remountKept(tel, parent, oc);
		List<OrdinanceTelNestHub> hubs = oc.nests;
		if (hubs == null || hubs.isEmpty()) {
			return;
		}
		for (OrdinanceTelNestHub hub : hubs) {
			try {
				if (alreadyRiding(parent, oc, hub.localPos)) {
					continue;
				}
				if (hub.kind == OrdinanceTelNestHub.KIND_TEL) {
					spawnTel(tel, parent, oc, hub, world);
				} else {
					spawnCbc(tel, parent, oc, hub, world);
				}
			} catch (Throwable t) {
				warnOnce("remount saved nest", t);
			}
		}
	}

	private static void remountKept(OrdinanceTelBlockEntity tel, ControlledContraptionEntity parent,
			OrdinanceTelContraption oc) {
		if (oc.keptNests.isEmpty()) {
			return;
		}
		for (AbstractContraptionEntity e : new ArrayList<>(oc.keptNests)) {
			if (e == null || !e.isAlive()) {
				continue;
			}
			OrdinanceTelNestHub hub = nearestHub(oc, e);
			if (hub == null) {
				hub = hubFromKept(oc, parent, e);
			}
			if (hub == null) {
				continue;
			}
			final OrdinanceTelNestHub bind = hub;
			if (e instanceof ControlledContraptionEntity cce) {
				OrdinanceTelNestControl ctrl = TEL.computeIfAbsent(cce,
						x -> new OrdinanceTelNestControl(tel.getBlockPos(), bind.yawAxis(), bind.nbt));
				ctrl.attach(cce);
				ctrl.snapTo(cce.getAngle(1.0F));
			} else if (e instanceof PitchOrientedContraptionEntity poce) {
				CBC.computeIfAbsent(poce, x -> {
					OrdinanceTelCbcControl c = new OrdinanceTelCbcControl(tel.getBlockPos());
					c.bind(poce);
					return c;
				}).bind(poce);
			}
			bindNest(oc, e, bind);
			followSeat(parent, e);
			if (!e.isPassenger()) {
				e.startRiding(parent, true);
			}
			followSeat(parent, e);
		}
		oc.keptNests.clear();
	}

	@Nullable
	private static OrdinanceTelNestHub hubFromKept(OrdinanceTelContraption oc, AbstractContraptionEntity parent,
			AbstractContraptionEntity e) {
		Direction face = Direction.UP;
		int kind = OrdinanceTelNestHub.KIND_TEL;
		if (e.getContraption() instanceof BearingContraption bc && bc.getFacing() != null) {
			face = bc.getFacing();
		} else if (e instanceof PitchOrientedContraptionEntity) {
			kind = OrdinanceTelNestHub.KIND_CBC_MOUNT;
		}
		BlockPos worldHub = BlockPos.containing(e.getX(), e.getY(), e.getZ()).relative(face.getOpposite());
		BlockPos local = oc.anchor != null ? worldHub.subtract(oc.anchor) : BlockPos.ZERO;
		OrdinanceTelNestHub hub = new OrdinanceTelNestHub(kind, worldHub, local, face, new CompoundTag());
		oc.nests.add(hub);
		return hub;
	}

	private static boolean alreadyRiding(AbstractContraptionEntity parent, OrdinanceTelContraption oc,
			BlockPos localPos) {
		if (parent == null || localPos == null) {
			return false;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof AbstractContraptionEntity && localPos.equals(oc.nestHubOf(p.getUUID()))) {
				return true;
			}
		}
		return false;
	}

	@Nullable
	private static OrdinanceTelNestHub nearestHub(OrdinanceTelContraption oc, AbstractContraptionEntity e) {
		if (oc.nests == null || oc.nests.isEmpty() || e == null) {
			return null;
		}
		OrdinanceTelNestHub best = null;
		double bestD = Double.MAX_VALUE;
		Vec3 at = e.position();
		for (OrdinanceTelNestHub hub : oc.nests) {
			BlockPos face = hub.worldPos.relative(hub.face);
			double d = at.distanceToSqr(face.getX() + 0.5, face.getY() + 0.5, face.getZ() + 0.5);
			double dHub = at.distanceToSqr(hub.worldPos.getX() + 0.5, hub.worldPos.getY() + 0.5,
					hub.worldPos.getZ() + 0.5);
			double use = Math.min(d, dHub);
			if (best == null || use < bestD) {
				best = hub;
				bestD = use;
			}
		}
		return bestD > 256.0 ? null : best;
	}

	private static void spawnTel(OrdinanceTelBlockEntity tel, ControlledContraptionEntity parent,
			OrdinanceTelContraption oc, OrdinanceTelNestHub hub, Level world) throws AssemblyException {
		BearingContraption sub = assembleTelSub(oc, hub, world);
		if (sub == null || sub.getBlocks() == null || sub.getBlocks().isEmpty()) {
			return;
		}
		OrdinanceTelNestControl ctrl = new OrdinanceTelNestControl(tel.getBlockPos(), hub.yawAxis(), hub.nbt);
		ControlledContraptionEntity child = ControlledContraptionEntity.create(world, ctrl, sub);
		BlockPos anchor = hub.worldPos.relative(hub.face);
		child.setPos(anchor.getX(), anchor.getY(), anchor.getZ());
		child.setRotationAxis(hub.face.getAxis());
		ctrl.attach(child);
		ctrl.snapTo(child.getAngle(1.0F));
		TEL.put(child, ctrl);
		bindNest(oc, child, hub);
		followSeat(parent, child);
		world.addFreshEntity(child);
		child.startRiding(parent, true);
		followSeat(parent, child);
		AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(world, (Vec3i) hub.worldPos);
		bakeRestPose(tel, oc);
	}

	@Nullable
	private static BearingContraption assembleTelSub(OrdinanceTelContraption oc, OrdinanceTelNestHub hub, Level world)
			throws AssemblyException {
		if (hub == null || world == null || hub.face == null) {
			return null;
		}
		BlockPos front = hub.worldPos.relative(hub.face);
		if (!world.getBlockState(front).isAir()) {
			OrdinanceTelNestContraption live = new OrdinanceTelNestContraption(hub.face);
			try {
				if (live.assemble(world, hub.worldPos) && live.getBlocks() != null && !live.getBlocks().isEmpty()) {
					live.removeBlocksFromWorld(world, BlockPos.ZERO);
					return live;
				}
			} catch (AssemblyException ignored) {
			}
		}
		if (!hub.peeled.isEmpty() && oc != null && oc.anchor != null) {
			OrdinanceTelNestContraption nest = new OrdinanceTelNestContraption(hub.face);
			if (nest.ingest(world, hub.worldPos, hub.face, hub.peeled, hub.peeledBE, oc.anchor)) {
				nest.removeBlocksFromWorld(world, BlockPos.ZERO);
				return nest;
			}
		}
		if (!world.getBlockState(hub.worldPos).isAir()
				&& kindOf(world.getBlockState(hub.worldPos)) == OrdinanceTelNestHub.KIND_TEL) {
			BearingContraption fromHub = new BearingContraption(false, hub.face);
			if (fromHub.assemble(world, hub.worldPos) && fromHub.getBlocks() != null && !fromHub.getBlocks().isEmpty()) {
				fromHub.removeBlocksFromWorld(world, BlockPos.ZERO);
				return fromHub;
			}
		}
		return null;
	}

	private static void spawnCbc(OrdinanceTelBlockEntity tel, ControlledContraptionEntity parent,
			OrdinanceTelContraption oc, OrdinanceTelNestHub hub, Level world) {
		AbstractMountedCannonContraption mounted = hub.cbc;
		BlockPos assembly = assemblyPos(world, hub);
		if (mounted == null) {
			try {
				mounted = resolveMounted(world, assembly);
				if (mounted == null || !mounted.assemble(world, assembly)) {
					return;
				}
			} catch (Throwable t) {
				return;
			}
		}
		if (mounted.getBlocks() == null || mounted.getBlocks().isEmpty()) {
			return;
		}
		try {
			mounted.removeBlocksFromWorld(world, BlockPos.ZERO);
		} catch (Throwable t) {
			warnOnce("remove mounted blocks", t);
		}
		Direction ori = mounted.initialOrientation();
		PitchOrientedContraptionEntity poce = PitchOrientedContraptionEntity.create(world, mounted, ori, false);
		OrdinanceTelCbcControl ctrl = new OrdinanceTelCbcControl(tel.getBlockPos());
		ctrl.bind(poce);
		CBC.put(poce, ctrl);
		bindNest(oc, poce, hub);
		followSeat(parent, poce);
		world.addFreshEntity(poce);
		poce.startRiding(parent, true);
		followSeat(parent, poce);
		AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(world, (Vec3i) hub.worldPos);
	}

	@Nullable
	private static AbstractMountedCannonContraption resolveMounted(Level world, BlockPos pos) {
		if (world == null || pos == null) {
			return null;
		}
		BlockState state = world.getBlockState(pos);
		if (state.getBlock() instanceof CannonContraptionProviderBlock prov) {
			return prov.getCannonContraption();
		}
		if (MountedRackContraption.canAssemble(state)) {
			return new MountedRackContraption();
		}
		if (state.getBlock() instanceof MountableAaLauncher) {
			return new MountedAntiairLauncherContraption();
		}
		if (FlameLauncherOps.isLauncher(state.getBlock())) {
			return new MountedFlameLauncherContraption();
		}
		if (FarRocketOps.canAssemble(state)) {
			return new MountedFarRocketContraption();
		}
		if (OrdinanceRailAssembly.canAssemble(state)) {
			return new MountedOrdinanceContraption();
		}
		if (TargetPointerOps.canAssemble(state)) {
			return new MountedTargetPointerContraption();
		}
		return null;
	}

	/** One controller per nested child, on both sides; saved settings (RESTORED) win over the bare entity angle. */
	private static OrdinanceTelNestControl controlFor(ControlledContraptionEntity nested, BlockPos controllerPos) {
		OrdinanceTelNestControl c = TEL.get(nested);
		if (c != null) {
			return c;
		}
		CompoundTag saved = RESTORED.remove(nested);
		c = new OrdinanceTelNestControl(controllerPos, childYawAxis(nested), saved);
		c.attach(nested);
		if (saved != null) {
			c.adoptAngle(nested.getAngle(1.0F));
		} else {
			c.snapTo(nested.getAngle(1.0F));
		}
		TEL.put(nested, c);
		return c;
	}

	/**
	 * A child's bounds are widened by Create only around its own axis; once the parent turns, its blocks leave that box
	 * and Create's click raytrace, entity collision and render culling (all keyed on the entity box) miss them. A sphere
	 * around the rotation centre (local block 0 centre) holds under any parent∘child rotation.
	 */
	static void sphereBounds(AbstractContraptionEntity child) {
		Contraption c = child == null ? null : child.getContraption();
		if (c == null || c.bounds == null || SPHERED.containsKey(c)) {
			return;
		}
		SPHERED.put(c, Boolean.TRUE);
		AABB b = c.bounds;
		// Create saves bounds with the contraption: a reloaded child already holds the cube - widening it again would grow
		// it by √3 per reload.
		double hx = b.maxX - 0.5;
		if (Math.abs(b.minX + b.maxX - 1.0) < 1.0E-6 && Math.abs(b.minY + b.maxY - 1.0) < 1.0E-6
				&& Math.abs(b.minZ + b.maxZ - 1.0) < 1.0E-6 && Math.abs(b.maxY - 0.5 - hx) < 1.0E-6
				&& Math.abs(b.maxZ - 0.5 - hx) < 1.0E-6) {
			return;
		}
		double r = 0.0;
		for (double x : new double[] {b.minX, b.maxX}) {
			for (double y : new double[] {b.minY, b.maxY}) {
				for (double z : new double[] {b.minZ, b.maxZ}) {
					r = Math.max(r, Math.sqrt((x - 0.5) * (x - 0.5) + (y - 0.5) * (y - 0.5) + (z - 0.5) * (z - 0.5)));
				}
			}
		}
		c.bounds = new AABB(0.5 - r, 0.5 - r, 0.5 - r, 0.5 + r, 0.5 + r, 0.5 + r);
		child.setPos(child.getX(), child.getY(), child.getZ());
	}

	static void warnOnce(String where, Throwable t) {
		if (WARNED.add(where)) {
			LOG.warn("[tel-nest] {} failed: {}", where, t.toString(), t);
		}
	}

	public static void tick(OrdinanceTelBlockEntity tel) {
		if (tel == null) {
			return;
		}
		if (!tel.restPoseReady()) {
			bakeRestPose(tel, null);
		}
		AbstractContraptionEntity parent = tel.moved();
		if (parent == null || !parent.isAlive()) {
			return;
		}
		Level world = tel.getLevel();
		boolean client = world != null && world.isClientSide();
		boolean fresh = client && tel.takeNestSyncFresh();
		for (Entity p : parent.getPassengers()) {
			if (p instanceof ControlledContraptionEntity nested) {
				sphereBounds(nested);
				OrdinanceTelNestControl ctrl = controlFor(nested, tel.getBlockPos());
				// Every child, any axis: the server servo is the authority; the client runs the same servo toward the
				// synced target and only re-snaps on a fresh packet that disagrees by more than RESNAP_DEG.
				if (client) {
					float[] synced = fresh ? syncedServo(tel, parent, nested) : null;
					if (synced != null) {
						ctrl.applySync(synced, RESNAP_DEG);
					}
					ctrl.tickServo();
				} else if (ctrl.driven()) {
					ctrl.tickServo();
				} else {
					ctrl.holdFrozen();
				}
				followSeat(parent, nested);
			} else if (p instanceof PitchOrientedContraptionEntity poce) {
				CBC.computeIfAbsent(poce, e -> new OrdinanceTelCbcControl(tel.getBlockPos())).bind(poce);
				// Same pose function on both sides (yaw()/pitch() are synced in the TEL packet).
				float parentYaw = 0.0F;
				if (parent instanceof ControlledContraptionEntity pce && pce.getRotationAxis() == Direction.Axis.Y) {
					parentYaw = pce.getAngle(1.0F);
				}
				if (tel.yawAxis()) {
					poce.yaw = poce.getInitialYaw() - parentYaw;
					poce.prevYaw = poce.yaw;
				} else {
					poce.yaw = tel.fromCreateYaw(tel.yaw());
				}
				poce.pitch = tel.fromCreatePitch(tel.pitch());
				followSeat(parent, poce);
			}
		}
	}

	/** Server: per-child servo state for the TEL packet, keyed by seat (the child's connected block in the parent). */
	public static ListTag writeServos(OrdinanceTelBlockEntity tel) {
		ListTag out = new ListTag();
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		if (parent == null) {
			return out;
		}
		for (Entity p : parent.getPassengers()) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			BlockPos seat = ctrl == null ? null : seatOf(parent, p);
			if (seat == null) {
				continue;
			}
			CompoundTag t = new CompoundTag();
			t.putLong("Seat", seat.asLong());
			t.putFloat("T", ctrl.target());
			t.putFloat("A", ctrl.angle());
			t.putFloat("S", ctrl.slew());
			t.putFloat("Lo", ctrl.min());
			t.putFloat("Hi", ctrl.max());
			out.add(t);
		}
		return out;
	}

	/** Client: packet list -> seat -> {target, angle, slew, min, max}. */
	public static void readServos(Map<Long, float[]> into, ListTag list) {
		into.clear();
		for (int i = 0; i < list.size(); i++) {
			CompoundTag t = list.getCompound(i);
			into.put(t.getLong("Seat"), new float[] {t.getFloat("T"), t.getFloat("A"), t.getFloat("S"),
					t.getFloat("Lo"), t.getFloat("Hi")});
		}
	}

	@Nullable
	private static float[] syncedServo(OrdinanceTelBlockEntity tel, AbstractContraptionEntity parent, Entity child) {
		BlockPos seat = seatOf(parent, child);
		return seat == null ? null : tel.nestSync().get(seat.asLong());
	}

	/**
	 * Server: changes whenever a child's commanded state (target / slew / limits) or a CBC child's command changes, so the
	 * TEL only sends a packet on change instead of every other tick.
	 */
	public static int servoSignature(OrdinanceTelBlockEntity tel) {
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		if (parent == null) {
			return 0;
		}
		int h = 1;
		for (Entity p : parent.getPassengers()) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl != null) {
				h = 31 * h + Float.floatToIntBits(ctrl.target());
				h = 31 * h + Float.floatToIntBits(ctrl.slew());
				h = 31 * h + Float.floatToIntBits(ctrl.min());
				h = 31 * h + Float.floatToIntBits(ctrl.max());
			} else if (p instanceof PitchOrientedContraptionEntity) {
				// only the commanded axis: the other one follows the parent angle, which the client already has
				h = 31 * h + Float.floatToIntBits(tel.yawAxis() ? tel.pitch() : tel.yaw());
			}
		}
		return h;
	}

	/** Server: some child is still slewing (a slow resync covers lost packets meanwhile). */
	public static boolean nestMoving(OrdinanceTelBlockEntity tel) {
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		if (parent == null) {
			return false;
		}
		for (Entity p : parent.getPassengers()) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl != null && Math.abs(Mth.wrapDegrees(ctrl.target() - ctrl.angle())) > 0.01F) {
				return true;
			}
		}
		return false;
	}

	private static void ensureNestedDriven(OrdinanceTelBlockEntity tel) {
		if (tel == null || tel.getLevel() == null || tel.getLevel().isClientSide()) {
			return;
		}
		AbstractContraptionEntity parent = tel.moved();
		if (!(parent instanceof ControlledContraptionEntity cce)
				|| !(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return;
		}
		if (oc.nests == null || oc.nests.isEmpty()) {
			return;
		}
		Level world = tel.getLevel();
		for (OrdinanceTelNestHub hub : oc.nests) {
			if (hub == null || alreadyRiding(parent, oc, hub.localPos)) {
				continue;
			}
			try {
				if (hub.kind == OrdinanceTelNestHub.KIND_TEL) {
					spawnTel(tel, cce, oc, hub, world);
				} else {
					spawnCbc(tel, cce, oc, hub, world);
				}
			} catch (Throwable t) {
				warnOnce("spawn nested child", t);
			}
		}
	}

	public static void drivePitch(OrdinanceTelBlockEntity tel, float value) {
		if (tel == null) {
			return;
		}
		ensureNestedDriven(tel);
		AbstractContraptionEntity parent = tel.moved();
		if (parent == null) {
			return;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof ControlledContraptionEntity nested) {
				OrdinanceTelNestControl ctrl = TEL.get(nested);
				if (ctrl != null && !ctrl.yawAxis()) {
					ctrl.setSlew(tel.slewDegPerSec());
					ctrl.setTarget(value);
				}
			} else if (p instanceof PitchOrientedContraptionEntity poce) {
				poce.pitch = tel.fromCreatePitch(value);
			}
		}
	}

	public static void driveYaw(OrdinanceTelBlockEntity tel, float value) {
		if (tel == null) {
			return;
		}
		ensureNestedDriven(tel);
		AbstractContraptionEntity parent = tel.moved();
		if (parent == null) {
			return;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof ControlledContraptionEntity nested) {
				OrdinanceTelNestControl ctrl = TEL.get(nested);
				if (ctrl != null && ctrl.yawAxis()) {
					ctrl.setTarget(value);
				}
			} else if (p instanceof PitchOrientedContraptionEntity poce) {
				if (!tel.yawAxis()) {
					poce.yaw = value;
				}
			}
		}
	}

	public static void fireRiders(ServerLevel sl, AbstractContraptionEntity parent) {
		if (sl == null || parent == null) {
			return;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof AbstractContraptionEntity ace && ace.isAlive()) {
				ContraptionRackAccess.fireAllOn(sl, ace);
				if (ace instanceof PitchOrientedContraptionEntity poce
						&& poce.getContraption() instanceof AbstractMountedCannonContraption mounted) {
					try {
						mounted.fireShot(sl, poce);
					} catch (Throwable t) {
						warnOnce("fire CBC rider", t);
					}
				}
			}
		}
	}

	public static boolean assembleNestAt(AbstractContraptionEntity parent, BlockPos localPos) {
		if (parent == null || localPos == null || !(parent instanceof ControlledContraptionEntity cce)) {
			return false;
		}
		if (!(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return false;
		}
		Level world = parent.level();
		if (world == null || world.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(world)) {
			return false;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof AbstractContraptionEntity && localPos.equals(oc.nestHubOf(p.getUUID()))) {
				return true;
			}
		}
		OrdinanceTelBlockEntity tel = findPrimary(parent);
		if (tel == null) {
			return false;
		}
		OrdinanceTelNestHub hub = null;
		if (oc.nests != null) {
			for (OrdinanceTelNestHub n : oc.nests) {
				if (localPos.equals(n.localPos)) {
					hub = n;
					break;
				}
			}
		}
		if (hub == null) {
			hub = hubFromParent(oc, parent, localPos);
		}
		if (hub == null) {
			return false;
		}
		try {
			if (hub.kind == OrdinanceTelNestHub.KIND_TEL) {
				spawnTel(tel, cce, oc, hub, world);
			} else {
				spawnCbc(tel, cce, oc, hub, world);
			}
			bakeRestPose(tel, oc);
			return true;
		} catch (Throwable t) {
			warnOnce("assemble nest", t);
			return false;
		}
	}

	public static boolean openNestGui(Player player, AbstractContraptionEntity parent, BlockPos localPos) {
		if (!(player instanceof ServerPlayer sp) || parent == null || localPos == null) {
			return false;
		}
		OrdinanceTelBlockEntity tel = findPrimary(parent);
		if (tel == null) {
			return false;
		}
		NetworkHooks.openScreen(sp, new com.yourname.radaraddon.menu.OrdinanceTelMenuProvider(tel.getBlockPos(), localPos),
				buf -> {
					buf.writeBlockPos(tel.getBlockPos());
					buf.writeBoolean(true);
					buf.writeBlockPos(localPos);
				});
		return true;
	}

	public static float nestCurrent(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		return ctrl == null ? 0.0F : ctrl.angle();
	}

	public static float nestTarget(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.target();
		}
		CompoundTag nbt = nestNbt(tel, local);
		return nbt != null && nbt.contains("Angle") ? nbt.getFloat("Angle") : 0.0F;
	}

	public static float nestSlew(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.slew();
		}
		CompoundTag nbt = nestNbt(tel, local);
		return nbt != null && nbt.contains("TelSlew") ? nbt.getFloat("TelSlew") : OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS;
	}

	public static float nestMin(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.min();
		}
		CompoundTag nbt = nestNbt(tel, local);
		return nbt != null && nbt.contains("TelMin") ? nbt.getFloat("TelMin") : -180.0F;
	}

	public static float nestMax(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.max();
		}
		CompoundTag nbt = nestNbt(tel, local);
		return nbt != null && nbt.contains("TelMax") ? nbt.getFloat("TelMax") : 180.0F;
	}

	public static boolean nestAssembled(OrdinanceTelBlockEntity tel, BlockPos local) {
		return nestCtrl(tel, local) != null;
	}

	public static boolean nestYawAxis(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.yawAxis();
		}
		OrdinanceTelNestHub hub = nestHub(tel, local);
		return hub != null && hub.yawAxis();
	}

	public static void nestSetTarget(OrdinanceTelBlockEntity tel, BlockPos local, float deg) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl == null) {
			nestAssemble(tel, local);
			ctrl = nestCtrl(tel, local);
		}
		if (ctrl != null) {
			ctrl.setTarget(deg);
			return;
		}
		CompoundTag nbt = nestNbt(tel, local);
		if (nbt != null) {
			nbt.putFloat("Angle", deg);
			nbt.putFloat("TelTarget", deg);
		}
	}

	public static void nestSetSlew(OrdinanceTelBlockEntity tel, BlockPos local, float dps) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			ctrl.setSlew(dps);
			return;
		}
		CompoundTag nbt = nestNbt(tel, local);
		if (nbt != null) {
			nbt.putFloat("TelSlew", dps);
		}
	}

	public static void nestSetLimits(OrdinanceTelBlockEntity tel, BlockPos local, float min, float max) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			ctrl.setLimits(min, max);
			return;
		}
		CompoundTag nbt = nestNbt(tel, local);
		if (nbt != null) {
			nbt.putFloat("TelMin", min);
			nbt.putFloat("TelMax", max);
		}
	}

	public static boolean nestAssemble(OrdinanceTelBlockEntity tel, BlockPos local) {
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		return assembleNestAt(parent, local);
	}

	public static boolean nestDisassemble(OrdinanceTelBlockEntity tel, BlockPos local) {
		return false;
	}

	public static float readNested(OrdinanceTelBlockEntity tel, boolean yaw) {
		if (tel == null) {
			return Float.NaN;
		}
		AbstractContraptionEntity parent = tel.moved();
		if (parent == null) {
			return Float.NaN;
		}
		for (Entity p : parent.getPassengers()) {
			if (!(p instanceof ControlledContraptionEntity nested)) {
				continue;
			}
			OrdinanceTelNestControl ctrl = TEL.get(nested);
			if (ctrl != null && ctrl.yawAxis() == yaw) {
				return ctrl.angle();
			}
		}
		return Float.NaN;
	}

	@Nullable
	private static OrdinanceTelNestControl nestCtrl(OrdinanceTelBlockEntity tel, BlockPos local) {
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		if (parent == null || local == null || !(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return null;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof ControlledContraptionEntity nested && local.equals(oc.nestHubOf(p.getUUID()))) {
				return TEL.get(nested);
			}
		}
		return null;
	}

	@Nullable
	private static OrdinanceTelNestHub nestHub(OrdinanceTelBlockEntity tel, BlockPos local) {
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		if (parent == null || local == null || !(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return null;
		}
		if (oc.nests != null) {
			for (OrdinanceTelNestHub hub : oc.nests) {
				if (local.equals(hub.localPos)) {
					return hub;
				}
			}
		}
		return hubFromParent(oc, parent, local);
	}

	@Nullable
	private static CompoundTag nestNbt(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestHub hub = nestHub(tel, local);
		return hub == null ? null : hub.nbt;
	}

	public static boolean nestPassengerAssembled(AbstractContraptionEntity parent, BlockPos localPos) {
		if (parent == null || localPos == null || !(parent.getContraption() instanceof OrdinanceTelContraption oc)) {
			return false;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof AbstractContraptionEntity && localPos.equals(oc.nestHubOf(p.getUUID()))) {
				return true;
			}
		}
		return false;
	}

	@Nullable
	public static OrdinanceTelBlockEntity primaryOf(AbstractContraptionEntity parent) {
		return findPrimary(parent);
	}

	@Nullable
	private static OrdinanceTelBlockEntity findPrimary(AbstractContraptionEntity parent) {
		if (parent == null || parent.level() == null) {
			return null;
		}
		if (parent.getContraption() instanceof OrdinanceTelContraption oc && oc.primaryPos != null) {
			BlockEntity be = ExistingBlockEntities.get(parent.level(), oc.primaryPos);
			if (be instanceof OrdinanceTelBlockEntity tel && tel.moved() == parent) {
				return tel;
			}
		}
		OrdinanceTelBlockEntity[] found = new OrdinanceTelBlockEntity[1];
		ExistingBlockEntities.forEach(parent.level(), parent.blockPosition(), 8, 8, 8, be -> {
			if (found[0] == null && be instanceof OrdinanceTelBlockEntity tel && tel.moved() == parent) {
				found[0] = tel;
			}
		});
		return found[0];
	}

	public static BlockPos bindPos(Level world, BlockPos clicked) {
		if (world == null || clicked == null) {
			return clicked;
		}
		BlockState st = world.getBlockState(clicked);
		if (kindOf(st) != OrdinanceTelNestHub.KIND_TEL) {
			return clicked;
		}
		Direction face = cutFace(st);
		if (face != null && face.getAxis() == Direction.Axis.Y) {
			return clicked;
		}
		BlockPos[] found = new BlockPos[1];
		ExistingBlockEntities.forEach(world, clicked, 24, 24, 24, be -> {
			if (found[0] != null || !(be instanceof OrdinanceTelBlockEntity tel)) {
				return;
			}
			BlockPos p = tel.getBlockPos();
			if (p.equals(clicked)) {
				return;
			}
			Direction pf = tel.facing();
			if (pf == null || pf.getAxis() != Direction.Axis.Y) {
				return;
			}
			List<OrdinanceTelNestHub> hubs = discoverHubs(world, p, pf);
			for (OrdinanceTelNestHub h : hubs) {
				if (h != null && clicked.equals(h.worldPos)) {
					found[0] = p.immutable();
					return;
				}
			}
		});
		return found[0] != null ? found[0] : clicked;
	}

	public static boolean isSecondaryTel(Level world, BlockPos pos) {
		if (world == null || pos == null) {
			return false;
		}
		BlockState st = world.getBlockState(pos);
		if (kindOf(st) != OrdinanceTelNestHub.KIND_TEL) {
			return false;
		}
		Direction face = cutFace(st);
		if (face != null && face.getAxis() == Direction.Axis.Y) {
			return false;
		}
		boolean[] hit = new boolean[1];
		ExistingBlockEntities.forEach(world, pos, 16, 16, 16, be -> {
			if (hit[0] || !(be instanceof OrdinanceTelBlockEntity tel)) {
				return;
			}
			BlockPos p = tel.getBlockPos();
			if (p.equals(pos)) {
				return;
			}
			Direction pf = tel.facing();
			if (pf == null || pf.getAxis() != Direction.Axis.Y) {
				return;
			}
			if (dot(pos.subtract(p), pf) > 0) {
				hit[0] = true;
			}
		});
		return hit[0];
	}

	@Nullable
	private static OrdinanceTelNestHub hubFromParent(OrdinanceTelContraption oc, AbstractContraptionEntity parent,
			BlockPos localPos) {
		if (oc.getBlocks() == null) {
			return null;
		}
		StructureBlockInfo info = oc.getBlocks().get(localPos);
		if (info == null || info.state() == null) {
			return null;
		}
		int kind = kindOf(info.state());
		Direction face = cutFace(info.state());
		if (kind == 0 || face == null) {
			return null;
		}
		Vec3 at = parent.toGlobalVector(VecHelper.getCenterOf(localPos), 1.0F);
		BlockPos worldPos = oc.anchor != null ? oc.anchor.offset(localPos)
				: BlockPos.containing(at.x, at.y, at.z);
		CompoundTag nbt = info.nbt() != null ? info.nbt() : new CompoundTag();
		return new OrdinanceTelNestHub(kind, worldPos, localPos, face, nbt);
	}

	@Nullable
	public static IControlContraption telController(Object entity) {
		if (!(entity instanceof ControlledContraptionEntity cce)) {
			return null;
		}
		OrdinanceTelNestControl mapped = TEL.get(cce);
		if (mapped != null) {
			return mapped;
		}
		if (!ridingTel(cce)) {
			return null;
		}
		return controlFor(cce, cce.blockPosition());
	}

	@Nullable
	public static Object cbcController(Object entity) {
		if (!(entity instanceof PitchOrientedContraptionEntity poce)) {
			return null;
		}
		OrdinanceTelCbcControl mapped = CBC.get(poce);
		if (mapped != null) {
			return mapped;
		}
		if (!poce.isPassenger() || !(poce.getVehicle() instanceof AbstractContraptionEntity)) {
			return null;
		}
		return CBC.computeIfAbsent(poce, e -> {
			OrdinanceTelCbcControl c = new OrdinanceTelCbcControl(poce.blockPosition());
			c.bind(poce);
			return c;
		});
	}

	public static boolean nestPassenger(Object parent, Object passenger) {
		if (!(parent instanceof AbstractContraptionEntity ace) || ace.getContraption() == null) {
			return false;
		}
		if (passenger instanceof Entity e && ace.getContraption().getBearingPosOf(e.getUUID()) != null) {
			return true;
		}
		if (passenger instanceof Entity e && hasSeat(e)) {
			return true;
		}
		return telHost(ace)
				&& (passenger instanceof ControlledContraptionEntity || passenger instanceof PitchOrientedContraptionEntity);
	}

	public static boolean ridingTel(Object entity) {
		if (!(entity instanceof Entity e) || !(e.getVehicle() instanceof AbstractContraptionEntity parent)) {
			return false;
		}
		if (hasSeat(e)) {
			return true;
		}
		if (parent.getContraption() != null && parent.getContraption().getBearingPosOf(e.getUUID()) != null) {
			return true;
		}
		return telHost(parent);
	}

	private static boolean childYawAxis(ControlledContraptionEntity nested) {
		if (nested == null) {
			return false;
		}
		if (nested.getRotationAxis() == Direction.Axis.Y) {
			return true;
		}
		if (nested.getContraption() instanceof BearingContraption bc && bc.getFacing() != null) {
			return bc.getFacing().getAxis() == Direction.Axis.Y;
		}
		return false;
	}

	private static boolean hasSeat(Entity e) {
		if (e == null) {
			return false;
		}
		if (SEAT.containsKey(e)) {
			return true;
		}
		return e.getPersistentData().contains(NBT_SEAT);
	}

	public static boolean telHost(Object parent) {
		if (!(parent instanceof AbstractContraptionEntity ace) || ace.getContraption() == null) {
			return false;
		}
		if (ace.getContraption() instanceof OrdinanceTelContraption) {
			return true;
		}
		for (Entity p : ace.getPassengers()) {
			if (p != null && (hasSeat(p) || ace.getContraption().getBearingPosOf(p.getUUID()) != null)) {
				return true;
			}
		}
		return false;
	}

	@Nullable
	public static Vec3 nestApplyRotation(ControlledContraptionEntity self, Vec3 local, float partialTicks) {
		if (self == null || local == null || !(self.getVehicle() instanceof AbstractContraptionEntity parent)) {
			return null;
		}
		if (!ridingTel(self)) {
			return null;
		}
		if (self.getRotationAxis() == null) {
			return parent.applyRotation(local, partialTicks);
		}
		Vec3 spun = VecHelper.rotate(local, self.getAngle(partialTicks), self.getRotationAxis());
		return parent.applyRotation(spun, partialTicks);
	}

	@Nullable
	public static Vec3 nestReverseRotation(ControlledContraptionEntity self, Vec3 local, float partialTicks) {
		if (self == null || local == null || !(self.getVehicle() instanceof AbstractContraptionEntity parent)) {
			return null;
		}
		if (!ridingTel(self)) {
			return null;
		}
		Vec3 unparent = parent.reverseRotation(local, partialTicks);
		if (self.getRotationAxis() == null) {
			return unparent;
		}
		return VecHelper.rotate(unparent, -self.getAngle(partialTicks), self.getRotationAxis());
	}

	@Nullable
	public static Vec3 nestSeat(AbstractContraptionEntity parent, Entity passenger, float partialTicks) {
		if (parent == null || passenger == null || parent.getContraption() == null) {
			return null;
		}
		BlockPos local = seatOf(parent, passenger);
		if (local == null) {
			return null;
		}
		Vec3 center = parent.toGlobalVector(VecHelper.getCenterOf(local), partialTicks);
		if (passenger instanceof ControlledContraptionEntity) {
			return center.subtract(0.5, 0.5, 0.5);
		}
		if (passenger instanceof OrientedContraptionEntity) {
			return center.add(VecHelper.getCenterOf(BlockPos.ZERO)).subtract(0.5, 1.0, 0.5);
		}
		return null;
	}

	@Nullable
	public static Vec3 nestRenderOffset(ControlledContraptionEntity self, float partialTicks) {
		if (self == null || !(self.getVehicle() instanceof AbstractContraptionEntity parent)) {
			return null;
		}
		if (!ridingTel(self)) {
			return null;
		}
		Vec3 seat = nestSeat(parent, self, partialTicks);
		if (seat == null) {
			return Vec3.ZERO;
		}
		return new Vec3(seat.x - Mth.lerp(partialTicks, self.xo, self.getX()),
				seat.y - Mth.lerp(partialTicks, self.yo, self.getY()),
				seat.z - Mth.lerp(partialTicks, self.zo, self.getZ()));
	}

	/**
	 * Collision frame of a nested child. Create's collider maps world -> local with {@code asMatrix()}, which it builds as
	 * Rx(-x)·Ry(-y)·Rz(-z) from per-axis sums - wrong whenever the child axis follows the parent's in x-y-z order
	 * (a Z-axis pitch child on a yaw base, any Y/Z child on an X base).
	 * The child's local->world is parent∘child (see nestApplyRotation), so world->local = M(child)·M(parent); that
	 * product is put in the state's cached matrix. The Euler fields stay filled for hasVerticalRotation().
	 */
	@Nullable
	public static AbstractContraptionEntity.ContraptionRotationState nestRotationState(ControlledContraptionEntity self) {
		if (self == null || !(self.getVehicle() instanceof AbstractContraptionEntity parent)) {
			return null;
		}
		if (!ridingTel(self)) {
			return null;
		}
		AbstractContraptionEntity.ContraptionRotationState up = parent.getRotationState();
		AbstractContraptionEntity.ContraptionRotationState crs = new AbstractContraptionEntity.ContraptionRotationState();
		float a = self.getAngle(1.0F);
		addAxis(crs, self.getRotationAxis(), a);
		crs.xRotation += up.xRotation;
		crs.yRotation += up.yRotation + up.secondYRotation;
		crs.zRotation += up.zRotation;
		Matrix3d world = up.asMatrix().copy();
		if (up.secondYRotation != 0.0F) {
			// the collider turns by -yawOffset before the matrix: parent world->local = M·Ry(-yawOffset)
			world.multiply(new Matrix3d().asYRotation(AngleHelper.rad(-up.secondYRotation)));
		}
		Matrix3d own = axisMatrix(self.getRotationAxis(), a);
		setMatrix(crs, own.multiply(world));
		return crs;
	}

	/** Create's single-axis world->local: inverse of VecHelper.rotate(v, deg, axis). */
	static Matrix3d axisMatrix(@Nullable Direction.Axis axis, float deg) {
		Matrix3d m = new Matrix3d();
		float r = AngleHelper.rad(-deg);
		if (axis == Direction.Axis.X) {
			return m.asXRotation(r);
		}
		if (axis == Direction.Axis.Y) {
			return m.asYRotation(r);
		}
		if (axis == Direction.Axis.Z) {
			return m.asZRotation(r);
		}
		return m.asIdentity();
	}

	/** ContraptionRotationState.matrix is package-private; asMatrix() returns it as is when set. */
	private static void setMatrix(AbstractContraptionEntity.ContraptionRotationState crs, Matrix3d m) {
		if (!crsMatrixTried) {
			crsMatrixTried = true;
			try {
				java.lang.reflect.Field f = AbstractContraptionEntity.ContraptionRotationState.class.getDeclaredField("matrix");
				f.setAccessible(true);
				crsMatrix = f;
			} catch (Throwable t) {
				warnOnce("ContraptionRotationState.matrix lookup (nested collision falls back to Euler sums)", t);
			}
		}
		if (crsMatrix == null) {
			return;
		}
		try {
			crsMatrix.set(crs, m);
		} catch (Throwable t) {
			warnOnce("ContraptionRotationState.matrix set", t);
		}
	}

	public static void writeSeatNbt(Entity passenger, CompoundTag compound) {
		if (passenger == null || compound == null) {
			return;
		}
		BlockPos local = SEAT.get(passenger);
		if (local == null && passenger.getPersistentData().contains(NBT_SEAT)) {
			local = BlockPos.of(passenger.getPersistentData().getLong(NBT_SEAT));
		}
		if (local != null) {
			compound.putLong(NBT_SEAT, local.asLong());
		}
		OrdinanceTelNestControl ctrl = TEL.get(passenger);
		if (ctrl != null) {
			compound.put(NBT_SERVO, ctrl.save());
		}
	}

	public static void readSeatNbt(Entity passenger, CompoundTag compound) {
		if (passenger == null || compound == null) {
			return;
		}
		if (compound.contains(NBT_SERVO)) {
			CompoundTag servo = compound.getCompound(NBT_SERVO);
			OrdinanceTelNestControl ctrl = TEL.get(passenger);
			if (ctrl != null) {
				ctrl.load(servo);
			} else {
				RESTORED.put(passenger, servo);
			}
		}
		if (!compound.contains(NBT_SEAT)) {
			return;
		}
		BlockPos local = BlockPos.of(compound.getLong(NBT_SEAT));
		SEAT.put(passenger, local);
		passenger.getPersistentData().putLong(NBT_SEAT, local.asLong());
	}

	private static void bindNest(OrdinanceTelContraption oc, Entity e, OrdinanceTelNestHub hub) {
		if (oc == null || e == null || hub == null || hub.localPos == null || hub.face == null) {
			return;
		}
		oc.rememberNest(e.getUUID(), hub.localPos, hub.face);
		BlockPos connected = hub.localPos.relative(hub.face);
		SEAT.put(e, connected);
		e.getPersistentData().putLong(NBT_SEAT, connected.asLong());
	}

	private static void followSeat(AbstractContraptionEntity parent, Entity passenger) {
		Vec3 at = nestSeat(parent, passenger, 1.0F);
		if (at != null) {
			passenger.setPos(at.x, at.y, at.z);
		}
	}

	@Nullable
	private static BlockPos seatOf(AbstractContraptionEntity parent, Entity passenger) {
		if (parent == null || passenger == null || parent.getContraption() == null) {
			return null;
		}
		BlockPos local = parent.getContraption().getBearingPosOf(passenger.getUUID());
		if (local != null) {
			return local;
		}
		local = SEAT.get(passenger);
		if (local != null) {
			return local;
		}
		if (passenger.getPersistentData().contains(NBT_SEAT)) {
			local = BlockPos.of(passenger.getPersistentData().getLong(NBT_SEAT));
			SEAT.put(passenger, local);
			return local;
		}
		return null;
	}

	private static void addAxis(AbstractContraptionEntity.ContraptionRotationState crs, Direction.Axis axis, float a) {
		if (crs == null || axis == null || a == 0.0F) {
			return;
		}
		if (axis == Direction.Axis.X) {
			crs.xRotation += a;
		} else if (axis == Direction.Axis.Y) {
			crs.yRotation += a;
		} else if (axis == Direction.Axis.Z) {
			crs.zRotation += a;
		}
	}

	public static void disassembleRiders(AbstractContraptionEntity parent) {
		if (parent == null || parent.level().isClientSide() || parent.getContraption() == null) {
			return;
		}
		StructureTransform parentTx = parentTransform(parent);
		List<Entity> copy = new ArrayList<>(parent.getPassengers());
		for (Entity p : copy) {
			if (!(p instanceof AbstractContraptionEntity ace) || !ace.isAlive()) {
				continue;
			}
			if (p instanceof OrientedContraptionEntity) {
				if (TEL.get(p) != null) {
					parkOriented(parent, parentTx, (OrientedContraptionEntity) p);
				}
				continue;
			}
			if (!(p instanceof ControlledContraptionEntity cce)) {
				continue;
			}
			parkControlled(parent, parentTx, cce);
			try {
				ace.disassemble();
			} catch (Throwable t) {
				warnOnce("disassemble nested child", t);
			}
			TEL.remove(p);
			CBC.remove(p);
			SEAT.remove(p);
		}
	}

	private static void parkOriented(AbstractContraptionEntity parent, @Nullable StructureTransform parentTx,
			OrientedContraptionEntity child) {
		if (parent == null || child == null) {
			return;
		}
		BlockPos connected = parent.getContraption().getBearingPosOf(child.getUUID());
		if (connected != null && parentTx != null) {
			BlockPos at = parentTx.apply(connected);
			child.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		}
		if (parent instanceof ControlledContraptionEntity pce && pce.getRotationAxis() == Direction.Axis.Y) {
			child.yaw = child.getInitialYaw() - pce.getAngle(1.0F);
			child.prevYaw = child.yaw;
		}
	}

	private static void parkControlled(AbstractContraptionEntity parent, @Nullable StructureTransform parentTx,
			ControlledContraptionEntity child) {
		BlockPos connected = parent.getContraption() == null ? null
				: parent.getContraption().getBearingPosOf(child.getUUID());
		if (connected != null && parentTx != null) {
			BlockPos at = parentTx.apply(connected);
			child.setPos(at.getX(), at.getY(), at.getZ());
		} else {
			Vec3 at = nestSeat(parent, child, 1.0F);
			if (at != null) {
				child.setPos(at.x, at.y, at.z);
			}
		}
		if (!(parent instanceof ControlledContraptionEntity pce) || pce.getRotationAxis() == null) {
			return;
		}
		float parentA = pce.getAngle(1.0F);
		float childA = child.getAngle(1.0F);
		Direction.Axis parentAxis = pce.getRotationAxis();
		Direction.Axis childAxis = child.getRotationAxis();
		int parentSnap = snap90(parentA);
		int childSnap = snap90(childA);
		if (childAxis == null || childAxis == parentAxis) {
			int combined = snap90(parentA + childA);
			if (combined == 0) {
				child.setAngle(0.0F);
				return;
			}
			child.setRotationAxis(parentAxis);
			child.setAngle(combined);
			return;
		}
		if (parentSnap == 0) {
			if (childSnap == 0) {
				child.setAngle(0.0F);
			}
			return;
		}
		float x = parentAxis == Direction.Axis.X ? parentSnap : 0.0F;
		float y = parentAxis == Direction.Axis.Y ? parentSnap : 0.0F;
		float z = parentAxis == Direction.Axis.Z ? parentSnap : 0.0F;
		StructureTransform turn = new StructureTransform(BlockPos.ZERO, x, y, z);
		bakeFacing(child, turn);
		// world = Rp·Rc·p = (Rp·Rc·Rp⁻¹)·(Rp·p): with Rp baked into the blocks, the child must spin about Rp·axis.
		Vec3 along = turn.applyWithoutOffsetUncentered(Vec3.atLowerCornerOf(
				Direction.get(Direction.AxisDirection.POSITIVE, childAxis).getNormal()));
		Direction turned = Direction.getNearest(along.x, along.y, along.z);
		child.setRotationAxis(turned.getAxis());
		child.setAngle(turned.getAxisDirection() == Direction.AxisDirection.POSITIVE ? childA : -childA);
	}

	private static int snap90(float deg) {
		int a = Math.round(deg / 90.0F) * 90;
		a %= 360;
		if (a < 0) {
			a += 360;
		}
		if (a == 270) {
			return -90;
		}
		return a == 360 ? 0 : a;
	}

	private static void bakeFacing(ControlledContraptionEntity child, StructureTransform tx) {
		if (child == null || tx == null || child.getContraption() == null || child.getContraption().getBlocks() == null) {
			return;
		}
		if (tx.rotation == null || tx.rotation == Rotation.NONE) {
			return;
		}
		Map<BlockPos, StructureBlockInfo> blocks = child.getContraption().getBlocks();
		Map<BlockPos, StructureBlockInfo> next = new HashMap<>();
		for (Map.Entry<BlockPos, StructureBlockInfo> e : blocks.entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				next.put(e.getKey(), info);
				continue;
			}
			BlockPos local = e.getKey() == null ? info.pos() : e.getKey();
			BlockPos rotated = tx.applyWithoutOffset(local);
			next.put(rotated, new StructureBlockInfo(rotated, tx.apply(info.state()), info.nbt()));
		}
		blocks.clear();
		blocks.putAll(next);
		if (child.getContraption().presentBlockEntities != null && !child.getContraption().presentBlockEntities.isEmpty()) {
			Map<BlockPos, BlockEntity> bes = new HashMap<>();
			for (Map.Entry<BlockPos, BlockEntity> e : child.getContraption().presentBlockEntities.entrySet()) {
				if (e.getKey() == null) {
					continue;
				}
				BlockPos rotated = tx.applyWithoutOffset(e.getKey());
				BlockEntity be = e.getValue();
				if (be != null) {
					tx.apply(be);
				}
				bes.put(rotated, be);
			}
			child.getContraption().presentBlockEntities.clear();
			child.getContraption().presentBlockEntities.putAll(bes);
		}
	}

	private static StructureTransform parentTransform(AbstractContraptionEntity parent) {
		BlockPos offset = BlockPos.containing(parent.getAnchorVec().add(0.5, 0.5, 0.5));
		if (parent instanceof ControlledContraptionEntity cce && cce.getRotationAxis() != null) {
			float a = cce.getAngle(1.0F);
			float x = cce.getRotationAxis() == Direction.Axis.X ? a : 0.0F;
			float y = cce.getRotationAxis() == Direction.Axis.Y ? a : 0.0F;
			float z = cce.getRotationAxis() == Direction.Axis.Z ? a : 0.0F;
			return new StructureTransform(offset, x, y, z);
		}
		return new StructureTransform(offset, 0.0F, 0.0F, 0.0F);
	}

	public static void remountSaved(AbstractContraptionEntity parent, Level world) {
		if (parent == null || world == null || world.isClientSide() || parent.getContraption() == null) {
			return;
		}
		for (ControlledContraptionEntity cce : world.getEntitiesOfClass(ControlledContraptionEntity.class,
				parent.getBoundingBox().inflate(2.0))) {
			if (parent.getContraption().getBearingPosOf(cce.getUUID()) != null && !cce.isPassenger()) {
				cce.startRiding(parent, true);
				followSeat(parent, cce);
			}
		}
		for (PitchOrientedContraptionEntity poce : world.getEntitiesOfClass(PitchOrientedContraptionEntity.class,
				parent.getBoundingBox().inflate(2.0))) {
			if (parent.getContraption().getBearingPosOf(poce.getUUID()) != null && !poce.isPassenger()) {
				poce.startRiding(parent, true);
				followSeat(parent, poce);
			}
		}
	}
}
