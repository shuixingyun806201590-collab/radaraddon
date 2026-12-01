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
import com.simibubi.create.foundation.utility.BlockFace;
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
import com.yourname.radaraddon.crane.TelescopicBoomBlock;
import com.yourname.radaraddon.crane.TelescopicBoomLink;
import com.yourname.radaraddon.crane.TelescopicBoomMath;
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
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 一级 {@code ordinance_tel} 组装时把二级转台 / CBC 炮座的朝向面结构剥开，
 * 再挂成骑乘子 Contraption（方位+俯仰）。
 */
public final class OrdinanceTelNestOps {

	private static final int MAX_HUBS = 8;
	/** Structure levels counted from the primary TEL (user 10-21: turret on turret, up to five). */
	public static final int MAX_LEVELS = 7;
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
			if (cut == null || gluesAcross(state)) {
				return BlockMovementChecks.CheckResult.PASS;
			}
			return BlockMovementChecks.CheckResult.of(cut == facing);
		});
		try {
			AllInteractionBehaviours.registerBehaviour(RadarAddonMod.ORDINANCE_TEL.get(),
					new OrdinanceTelMovingInteraction());
		} catch (Throwable ignored) {
		}
		try {
			// a boom tip inside a structure: right click assembles its level, sneak (or once assembled) opens its GUI
			AllInteractionBehaviours.registerBehaviour(RadarAddonMod.TELESCOPIC_BOOM.get(),
					new OrdinanceTelMovingInteraction());
			AllInteractionBehaviours.registerBehaviour(RadarAddonMod.BOOM_LUFF_HINGE.get(),
					new OrdinanceTelMovingInteraction());
			// BOOM-3 C2: right click on a crane hook in a structure grabs / releases the cargo below it
			AllInteractionBehaviours.registerBehaviour(RadarAddonMod.CRANE_HOOK.get(),
					new com.yourname.radaraddon.crane.CraneHookInteraction());
		} catch (Throwable t) {
			warnOnce("register boom interaction", t);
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
		if (TelescopicBoomBlock.isTip(state)) {
			// only the tip: the sections behind it are plain blocks of the host
			return state.getValue(TelescopicBoomBlock.FACING);
		}
		if (com.yourname.radaraddon.crane.BoomLuffHingeBlock.isHinge(state)) {
			// the boom is glued to this side and luffs about this (horizontal) axis
			return state.getValue(com.yourname.radaraddon.crane.BoomLuffHingeBlock.FACING);
		}
		if (com.yourname.radaraddon.crane.CraneBoomHeadBlock.hoists(state)) {
			// BOOM-3: the hook below the head hangs on the hoist rope as the next level
			return Direction.DOWN;
		}
		return null;
	}

	/**
	 * Crane hubs (boom tip, luff hinge, boom head over a hook) take glue across their cut face (user 11-03: "强力胶怎么粘
	 * 都粘不上 一直在提示我选择的方块必须是相连的" - one glue box over a whole crane always spans one of them). Create links
	 * glued blocks at assembly whatever the face says, so the "not supportive" face only ever refused the glue box; the
	 * level split comes from peelAll, which drops what lies beyond each hub (and any deeper hub) from the parent. The
	 * turret and the gun mounts keep the bearing rule (no glue across their face), as players know it from Create.
	 */
	static boolean gluesAcross(BlockState state) {
		return TelescopicBoomBlock.isTip(state) || com.yourname.radaraddon.crane.BoomLuffHingeBlock.isHinge(state)
				|| com.yourname.radaraddon.crane.CraneBoomHeadBlock.hoists(state);
	}

	/**
	 * Peel every hub of a freshly assembled level (root: also its world front). Structural hubs first, nearest the
	 * level's anchor first, then gun mounts. A hub whose block was already peeled into another hub's front - glue across
	 * a crane hub pulls the deeper parts into this level too, deeper hubs included - belongs to a deeper level: it is
	 * skipped and dropped from {@code nests}, so it is not spawned on this one. Without glue across a hub nothing is
	 * peeled into another hub's front, so the order changes nothing for such builds.
	 */
	private static void peelAll(Contraption c, List<OrdinanceTelNestHub> nests, @Nullable Level world) {
		List<OrdinanceTelNestHub> order = new ArrayList<>(nests);
		order.sort(java.util.Comparator.comparingInt((OrdinanceTelNestHub h) -> structural(h.kind) ? 0 : 1)
				.thenComparingDouble(h -> h.localPos.distSqr(BlockPos.ZERO)));
		List<OrdinanceTelNestHub> gone = new ArrayList<>();
		for (OrdinanceTelNestHub hub : order) {
			if (c.getBlocks() == null || !c.getBlocks().containsKey(hub.localPos)) {
				gone.add(hub);
				continue;
			}
			if (structural(hub.kind)) {
				peelInFront(c, hub);
				if (world != null && c instanceof OrdinanceTelContraption root) {
					peelWorldFront(world, root, hub);
				}
			} else {
				prepareCbc(c, world, hub);
			}
		}
		nests.removeAll(gone);
	}

	/** Hubs whose next level is a bearing-style structure in front of the cut face: a turret or a boom tip. */
	static boolean structural(int kind) {
		return kind == OrdinanceTelNestHub.KIND_TEL || kind == OrdinanceTelNestHub.KIND_BOOM
				|| kind == OrdinanceTelNestHub.KIND_LUFF || kind == OrdinanceTelNestHub.KIND_HOIST;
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
		if (TelescopicBoomBlock.isTip(state)) {
			return OrdinanceTelNestHub.KIND_BOOM;
		}
		if (com.yourname.radaraddon.crane.BoomLuffHingeBlock.isHinge(state)) {
			return OrdinanceTelNestHub.KIND_LUFF;
		}
		if (com.yourname.radaraddon.crane.CraneBoomHeadBlock.hoists(state)) {
			return OrdinanceTelNestHub.KIND_HOIST;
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
				if (kind == 0 || structural(kind)) {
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
				if (!structural(hub.kind) && e.blockPosition().closerThan(hub.worldPos, 6)) {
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
		if (!structural(hub.kind)) {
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
		turnReversedBooms(parent, parent.getFacing());
		List<OrdinanceTelNestHub> hubs = listHubs(parent);
		parent.nests.clear();
		parent.nests.addAll(hubs);
		if (hubs.isEmpty()) {
			parent.rebuildBounds();
			return;
		}
		peelAll(parent, parent.nests, world);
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
				if (hub == null || hub.yawAxis() || hub.kind == OrdinanceTelNestHub.KIND_BOOM
						|| hub.kind == OrdinanceTelNestHub.KIND_LUFF || hub.kind == OrdinanceTelNestHub.KIND_HOIST) {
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
				for (Entity p : tree(parent)) {
					if (!(p instanceof ControlledContraptionEntity nested) || nested.getContraption() == null
							|| nested.getContraption().getBlocks() == null || childYawAxis(nested)
							|| boomLevel(nested) || luffLevel(nested) || hoistLevel(nested)) {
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

	private static void peelInFront(Contraption parent, OrdinanceTelNestHub hub) {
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

	private static void prepareCbc(Contraption parent, Level world, OrdinanceTelNestHub hub) {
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

	private static void drop(Contraption parent, Set<BlockPos> peel) {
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
				if (alreadyRiding(parent, hub.localPos)) {
					continue;
				}
				if (structural(hub.kind)) {
					spawnTel(tel, parent, hub, world, 2);
				} else {
					spawnCbc(tel, parent, hub, world);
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

	private static boolean alreadyRiding(AbstractContraptionEntity parent, BlockPos localPos) {
		if (parent == null || localPos == null) {
			return false;
		}
		for (Entity p : parent.getPassengers()) {
			if (p instanceof AbstractContraptionEntity && localPos.equals(hubOf(parent.getContraption(), p.getUUID()))) {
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

	/** Assemble the turret on {@code hub} as structure level {@code level}, riding {@code parent} (any level). */
	private static void spawnTel(OrdinanceTelBlockEntity tel, AbstractContraptionEntity parent,
			OrdinanceTelNestHub hub, Level world, int level) throws AssemblyException {
		if (level > MAX_LEVELS) {
			return;
		}
		Contraption oc = parent.getContraption();
		BearingContraption sub = assembleTelSub(parent, hub, world, level);
		if (sub == null || sub.getBlocks() == null || sub.getBlocks().isEmpty()) {
			if (hub.kind != OrdinanceTelNestHub.KIND_TEL && WARNED.add("empty level " + hub.worldPos)) {
				LOG.info("[tel-nest] no level built on the {} hub at {} facing {}: nothing in front of it", hub.kind,
						hub.worldPos, hub.face);
			}
			return;
		}
		boolean boom = hub.kind == OrdinanceTelNestHub.KIND_BOOM;
		OrdinanceTelNestControl ctrl = new OrdinanceTelNestControl(tel.getBlockPos(), hub.yawAxis(), hub.nbt,
				boom ? hub.face : null, boom ? boomSections(oc, hub.localPos) : 0);
		if (hub.kind == OrdinanceTelNestHub.KIND_LUFF) {
			ctrl.makeLuff();
		}
		boolean hoist = hub.kind == OrdinanceTelNestHub.KIND_HOIST;
		if (hoist) {
			ctrl.makeHoist();
		}
		ControlledContraptionEntity child = ControlledContraptionEntity.create(world, ctrl, sub);
		BlockPos anchor = hub.worldPos.relative(hub.face);
		child.setPos(anchor.getX(), anchor.getY(), anchor.getZ());
		if (!boom) {
			// a boom's level keeps a null axis: it never turns, its "angle" is the extension in blocks (PL-011).
			// A luff hinge's level turns about the horizontal axis across the boom (the hinge pin), not the face axis.
			// A hoist (crane hook) level turns about the axis across the boom head: its turn keeps it plumb.
			child.setRotationAxis(hub.kind == OrdinanceTelNestHub.KIND_LUFF ? luffAxis(hub.face)
					: hoist ? hoistAxis(oc, hub.localPos) : hub.face.getAxis());
		}
		ctrl.attach(child);
		// a hoist's value is the rope length, which starts fully up (the entity angle is its plumb turn)
		ctrl.snapTo(hoist ? 0.0F : child.getAngle(1.0F));
		TEL.put(child, ctrl);
		bindNest(oc, child, hub);
		followSeat(parent, child);
		world.addFreshEntity(child);
		child.startRiding(parent, true);
		followSeat(parent, child);
		if (ctrl.luff() && ctrl.min() == -OrdinanceTelNestControl.LUFF_LIMIT && ctrl.max() == OrdinanceTelNestControl.LUFF_LIMIT) {
			// fresh hinge: up to 80 deg up, 10 deg down, whichever sign "up" is for this build
			int up = luffUpSign(child);
			ctrl.setLimits(up > 0 ? -OrdinanceTelNestControl.LUFF_DOWN : -OrdinanceTelNestControl.LUFF_LIMIT,
					up > 0 ? OrdinanceTelNestControl.LUFF_LIMIT : OrdinanceTelNestControl.LUFF_DOWN);
		}
		AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(world, (Vec3i) hub.worldPos);
		spawnInside(tel, child, world, level);
		bakeRestPose(tel, oc instanceof OrdinanceTelContraption root ? root : null);
	}

	/** A level that was just assembled brings up its own turrets / gun mounts as the next level (up to MAX_LEVELS). */
	private static void spawnInside(OrdinanceTelBlockEntity tel, AbstractContraptionEntity host, Level world, int level) {
		if (level >= MAX_LEVELS || !(host.getContraption() instanceof OrdinanceTelNestContraption nc)) {
			return;
		}
		for (OrdinanceTelNestHub hub : new ArrayList<>(nc.nests)) {
			if (alreadyRiding(host, hub.localPos)) {
				continue;
			}
			try {
				if (structural(hub.kind)) {
					spawnTel(tel, host, hub, world, level + 1);
				} else {
					spawnCbc(tel, host, hub, world);
				}
			} catch (Throwable t) {
				warnOnce("spawn level " + (level + 1), t);
			}
		}
	}

	/**
	 * A level assembled from the world: list its own turrets / gun mounts and leave what sits in front of them in the world
	 * (Create's search may reach it around the cut face), so the next level can be assembled from there.
	 */
	private static void peelHost(OrdinanceTelNestContraption c, Level world) {
		c.nests.clear();
		if (c.getBlocks() == null || c.anchor == null) {
			return;
		}
		turnReversedBooms(c, c.getFacing());
		for (Map.Entry<BlockPos, StructureBlockInfo> e : new ArrayList<>(c.getBlocks().entrySet())) {
			if (c.nests.size() >= MAX_HUBS) {
				break;
			}
			StructureBlockInfo info = e.getValue();
			int kind = info == null ? 0 : kindOf(info.state());
			Direction face = kind == 0 ? null : cutFace(info.state());
			if (face == null || e.getKey() == null) {
				continue;
			}
			c.nests.add(new OrdinanceTelNestHub(kind, c.anchor.offset(e.getKey()), e.getKey(), face,
					info.nbt() != null ? info.nbt() : new CompoundTag()));
		}
		peelAll(c, c.nests, world);
	}

	/** Longest boom section chain walked when turning one round. */
	private static final int MAX_BOOM_CHAIN = 64;

	/**
	 * A telescopic boom whose tip points straight back into the hub that carries this level - built out from a luff
	 * hinge before the placement fix (0a03f46c), so the tip sat against the hinge and its level could never be built
	 * (user 11-03: the boom GUI always "未组装", the drive found no boom) - is turned round in the captured blocks: every
	 * section faces the other way and the far end becomes the tip. The captured states are what goes back into the world,
	 * so the build stays fixed after disassembly. Only that case: a tip pointing anywhere else is the builder's choice.
	 * Returns how many sections were turned.
	 */
	static int turnReversedBooms(@Nullable Contraption c, @Nullable Direction facing) {
		Map<BlockPos, StructureBlockInfo> blocks = c == null ? null : c.getBlocks();
		if (blocks == null || facing == null) {
			return 0;
		}
		BlockPos mount = BlockPos.ZERO.relative(facing.getOpposite());
		int turned = 0;
		for (Map.Entry<BlockPos, StructureBlockInfo> e : new ArrayList<>(blocks.entrySet())) {
			StructureBlockInfo info = e.getValue();
			Direction f = info == null ? null : TelescopicBoomBlock.facingOf(info.state());
			if (f == null || !TelescopicBoomBlock.isTip(info.state()) || !e.getKey().relative(f).equals(mount)) {
				continue;
			}
			List<BlockPos> chain = new ArrayList<>();
			for (BlockPos at = e.getKey(); chain.size() < MAX_BOOM_CHAIN; at = at.relative(f.getOpposite())) {
				StructureBlockInfo i = blocks.get(at);
				if (i == null || TelescopicBoomBlock.facingOf(i.state()) != f) {
					break;
				}
				chain.add(at);
			}
			BlockPos newTip = chain.get(chain.size() - 1);
			for (BlockPos at : chain) {
				StructureBlockInfo i = blocks.get(at);
				BlockState st = i.state().setValue(TelescopicBoomBlock.FACING, f.getOpposite())
						.setValue(TelescopicBoomBlock.TIP, at.equals(newTip));
				blocks.put(at, new StructureBlockInfo(i.pos(), st, i.nbt()));
				BlockEntity be = c.presentBlockEntities == null ? null : c.presentBlockEntities.get(at);
				if (be != null) {
					be.setBlockState(st);
				}
				turned++;
			}
			LOG.info("[tel-nest] turned a reversed telescopic boom round ({} sections, tip now at {})", chain.size(),
					c.anchor == null ? newTip : c.anchor.offset(newTip));
		}
		return turned;
	}

	/**
	 * True while the host still shows {@code local} where it was assembled (every level at angle 0, nothing moved). Hub
	 * world positions are assembly-frame positions; once the structure has turned, the blocks at those positions are
	 * whatever stands there now (deck, ground, another battery), and assembling or removing them would eat the world.
	 */
	static boolean atAssemblyPose(@Nullable AbstractContraptionEntity host, @Nullable BlockPos local) {
		Contraption c = host == null ? null : host.getContraption();
		if (c == null || c.anchor == null || local == null) {
			return false;
		}
		Vec3 now = host.toGlobalVector(VecHelper.getCenterOf(local), 1.0F);
		Vec3 then = VecHelper.getCenterOf(c.anchor.offset(local));
		// at rest every level sits at angle 0 and the seats are integer + 0.5, so this is exact up to float noise
		return now.distanceToSqr(then) < 1.0E-4;
	}

	@Nullable
	private static BearingContraption assembleTelSub(AbstractContraptionEntity parent, OrdinanceTelNestHub hub, Level world,
			int level) throws AssemblyException {
		if (hub == null || world == null || hub.face == null || parent == null) {
			return null;
		}
		Contraption oc = parent.getContraption();
		if (!atAssemblyPose(parent, hub.localPos)) {
			// the world search below and ingest's removeBlocksFromWorld both address assembly-frame positions
			return null;
		}
		BlockPos front = hub.worldPos.relative(hub.face);
		if (!world.getBlockState(front).isAir()) {
			OrdinanceTelNestContraption live = new OrdinanceTelNestContraption(hub.face);
			try {
				if (live.assemble(world, hub.worldPos) && live.getBlocks() != null && !live.getBlocks().isEmpty()
						&& live.getBlocks().size() >= hub.peeled.size()) {
					if (level < MAX_LEVELS) {
						peelHost(live, world);
					}
					live.removeBlocksFromWorld(world, BlockPos.ZERO);
					return live;
				}
			} catch (AssemblyException ignored) {
			}
		}
		if (!hub.peeled.isEmpty() && oc != null && oc.anchor != null) {
			OrdinanceTelNestContraption nest = new OrdinanceTelNestContraption(hub.face);
			if (nest.ingest(world, hub.worldPos, hub.face, hub.peeled, hub.peeledBE, oc.anchor)) {
				// the world search came back short (one glue box over the whole crane: the level above already took and
				// discarded that glue) - this level is what was peeled for it, and it gets its own hubs like any other
				if (level < MAX_LEVELS) {
					peelHost(nest, world);
				}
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

	private static void spawnCbc(OrdinanceTelBlockEntity tel, AbstractContraptionEntity parent,
			OrdinanceTelNestHub hub, Level world) {
		Contraption oc = parent.getContraption();
		if (!atAssemblyPose(parent, hub.localPos)) {
			// resolveMounted / assemble / removeBlocksFromWorld all address assembly-frame world positions
			return;
		}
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
		TelescopicBoomLink link = boomLink(nested);
		c = new OrdinanceTelNestControl(controllerPos, childYawAxis(nested), saved, link == null ? null : link.travel,
				link == null ? 0 : link.sections);
		if (link == null && luffHub(nested) != null) {
			c.makeLuff();
		}
		boolean hoist = link == null && hoistHub(nested) != null;
		if (hoist) {
			c.makeHoist();
		}
		c.attach(nested);
		if (hoist) {
			// the entity angle is the plumb turn, not the rope: makeHoist took the saved rope length (or 0; then the sync)
		} else if (saved != null) {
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

	// ---- tree of nested structures (levels 2..MAX_LEVELS riding the primary TEL's contraption) ----

	/** Nested structures under {@code top}, parents before children (breadth-first), never deeper than MAX_LEVELS. */
	public static List<AbstractContraptionEntity> tree(@Nullable AbstractContraptionEntity top) {
		List<AbstractContraptionEntity> out = new ArrayList<>();
		if (top == null) {
			return out;
		}
		List<AbstractContraptionEntity> hosts = new ArrayList<>();
		List<Integer> levels = new ArrayList<>();
		hosts.add(top);
		levels.add(levelOf(top));
		for (int i = 0; i < hosts.size(); i++) {
			int level = levels.get(i);
			if (level >= MAX_LEVELS) {
				continue;
			}
			for (Entity p : hosts.get(i).getPassengers()) {
				if (p instanceof AbstractContraptionEntity child && child.isAlive() && ridingTel(child)) {
					hosts.add(child);
					levels.add(level + 1);
					out.add(child);
				}
			}
		}
		return out;
	}

	/** 1 for the primary TEL's own contraption, 2 for what rides it, ... */
	public static int levelOf(@Nullable Entity e) {
		int level = 1;
		for (Entity at = e; at != null && level <= MAX_LEVELS + 2 && ridingTel(at)
				&& at.getVehicle() instanceof AbstractContraptionEntity; at = at.getVehicle()) {
			level++;
		}
		return level;
	}

	/** The primary TEL's contraption a nested structure (or the root itself) belongs to. */
	@Nullable
	public static AbstractContraptionEntity rootOf(@Nullable Entity e) {
		Entity at = e;
		for (int n = 0; at != null && n <= MAX_LEVELS + 2 && ridingTel(at)
				&& at.getVehicle() instanceof AbstractContraptionEntity up; n++) {
			at = up;
		}
		return at instanceof AbstractContraptionEntity ace ? ace : null;
	}

	/**
	 * A hub's address for GUI / CC: its block in the root's assembly frame (host anchor + local - root anchor). Unique
	 * across levels; for a hub on the root it is just the root-local position, as before.
	 */
	public static BlockPos address(AbstractContraptionEntity root, AbstractContraptionEntity host, BlockPos local) {
		Contraption rc = root.getContraption(), hc = host.getContraption();
		if (root == host || rc == null || hc == null || rc.anchor == null || hc.anchor == null) {
			return local;
		}
		return hc.anchor.offset(local).subtract(rc.anchor);
	}

	@Nullable
	private static java.lang.reflect.Field subField;
	private static boolean subTried;

	/** Contraption.stabilizedSubContraptions (protected): the hub each nested structure is mounted on; saved by Create. */
	@SuppressWarnings("unchecked")
	@Nullable
	private static Map<UUID, BlockFace> subs(@Nullable Contraption c) {
		if (c == null) {
			return null;
		}
		if (!subTried) {
			subTried = true;
			try {
				java.lang.reflect.Field f = Contraption.class.getDeclaredField("stabilizedSubContraptions");
				f.setAccessible(true);
				subField = f;
			} catch (Throwable t) {
				warnOnce("Contraption.stabilizedSubContraptions lookup (levels 3+ cannot bind)", t);
			}
		}
		try {
			return subField == null ? null : (Map<UUID, BlockFace>) subField.get(c);
		} catch (Throwable t) {
			warnOnce("Contraption.stabilizedSubContraptions read", t);
			return null;
		}
	}

	static void rememberNest(Contraption c, UUID id, BlockPos hubLocal, Direction face) {
		if (c instanceof OrdinanceTelContraption oc) {
			oc.rememberNest(id, hubLocal, face);
			return;
		}
		Map<UUID, BlockFace> m = subs(c);
		if (m != null && id != null && hubLocal != null && face != null) {
			m.put(id, new BlockFace(hubLocal, face));
		}
	}

	/** Hub block (in the host's local frame) a nested structure is mounted on. */
	@Nullable
	static BlockPos hubOf(@Nullable Contraption c, UUID id) {
		if (c instanceof OrdinanceTelContraption oc) {
			return oc.nestHubOf(id);
		}
		Map<UUID, BlockFace> m = subs(c);
		BlockFace f = m == null || id == null ? null : m.get(id);
		return f == null ? null : f.getPos();
	}

	// ---- telescopic boom levels (PL-011) ------------------------------------------------------------------------------

	/**
	 * A boom level: a nested structure riding a turret tree with no rotation axis (its "angle" is the extension). The axis
	 * comes with Create's spawn data, so this holds on both sides from the first tick.
	 */
	public static boolean boomLevel(@Nullable Entity e) {
		if (!(e instanceof ControlledContraptionEntity c)) {
			return false;
		}
		OrdinanceTelNestControl ctrl = TEL.get(c);
		if (ctrl != null && ctrl.boom()) {
			return true;
		}
		return c.getRotationAxis() == null && (ridingTel(c) || hasSeat(c));
	}

	/** Extension direction of a boom level in its host's frame; null for a turning level or while the host is unknown. */
	@Nullable
	public static Direction boomTravel(@Nullable ControlledContraptionEntity child) {
		OrdinanceTelNestControl ctrl = child == null ? null : TEL.get(child);
		if (ctrl != null && ctrl.boom()) {
			return ctrl.travel();
		}
		TelescopicBoomLink link = boomLevel(child) ? boomLink(child) : null;
		return link == null ? null : link.travel;
	}

	/**
	 * Tip block, direction and sections of a boom level, from its host's blocks (server: Create's hub record; client: the
	 * tip next to the seat pointing at it). Null when the host or its blocks are not known yet.
	 */
	@Nullable
	public static TelescopicBoomLink boomLink(@Nullable Entity child) {
		if (child == null || !(child.getVehicle() instanceof AbstractContraptionEntity host) || host.getContraption() == null
				|| host.getContraption().getBlocks() == null) {
			return null;
		}
		Contraption hc = host.getContraption();
		BlockPos seat = seatOf(host, child);
		BlockPos hub = hubOf(hc, child.getUUID());
		if (hub != null) {
			StructureBlockInfo info = hc.getBlocks().get(hub);
			Direction f = info == null ? null : TelescopicBoomBlock.facingOf(info.state());
			if (f != null && TelescopicBoomBlock.isTip(info.state()) && (seat == null || hub.relative(f).equals(seat))) {
				return new TelescopicBoomLink(hub, f, boomSections(hc, hub));
			}
		}
		if (seat == null) {
			return null;
		}
		for (Direction d : Direction.values()) {
			BlockPos tip = seat.relative(d.getOpposite());
			StructureBlockInfo info = hc.getBlocks().get(tip);
			if (info != null && TelescopicBoomBlock.isTip(info.state()) && TelescopicBoomBlock.facingOf(info.state()) == d) {
				return new TelescopicBoomLink(tip, d, boomSections(hc, tip));
			}
		}
		return null;
	}

	/**
	 * Gunner boom keys (OrdinanceTelGunner, server): every boom level of the turret tree extends to its far limit
	 * ({@code dir} &gt; 0), retracts to its near one (&lt; 0) or stops where it is (0).
	 */
	public static void driveBooms(@Nullable AbstractContraptionEntity root, int dir) {
		for (AbstractContraptionEntity p : tree(root)) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl == null || !ctrl.boom()) {
				continue;
			}
			if (dir > 0 && ctrl.stalled()) {
				// blocked going out: wait for the server probe to see the way clear (no lurch-and-snap)
				continue;
			}
			ctrl.clearStall();
			ctrl.setTarget(dir > 0 ? ctrl.max() : dir < 0 ? ctrl.min() : ctrl.angle());
		}
	}

	// ---- boom luff hinge (PL-011 变幅铰座) ------------------------------------------------------------------------------

	/** A luffing level: a nested turning structure mounted on a boom luff hinge. Both sides. */
	public static boolean luffLevel(@Nullable Entity e) {
		if (!(e instanceof ControlledContraptionEntity c)) {
			return false;
		}
		OrdinanceTelNestControl ctrl = TEL.get(c);
		return ctrl != null && ctrl.luff() || luffHub(c) != null;
	}

	/**
	 * Luff pin to the seat centre, host frame: the pin runs through the hinge block's centre, so the seat (the boom root,
	 * one block in front) is one block forward of it. The hinge's middle is a boom foot section that turns with the boom
	 * (drawn by the renderers), so the boom and its foot turn together and never cut into each other; the hinge's fixed
	 * brackets sit outside the boom's width (user 11-03: "the hinge needs a boom block in it, linked on both sides").
	 */
	public static Vec3 luffArm(Direction face) {
		return Vec3.atLowerCornerOf(face.getNormal());
	}

	/** Luff axis for a hinge facing: the horizontal axis across the boom (the hinge pin). */
	public static Direction.Axis luffAxis(Direction face) {
		return face.getAxis() == Direction.Axis.Y ? Direction.Axis.X : face.getClockWise().getAxis();
	}

	/** The hinge facing (= the boom side) of a luff level, from its hinge block in the host; null if not a luff level. */
	@Nullable
	public static Direction luffFace(@Nullable ControlledContraptionEntity child) {
		BlockPos hub = luffHub(child);
		if (hub == null || !(child.getVehicle() instanceof AbstractContraptionEntity host) || host.getContraption() == null) {
			return null;
		}
		StructureBlockInfo info = host.getContraption().getBlocks().get(hub);
		return info == null ? null : com.yourname.radaraddon.crane.BoomLuffHingeBlock.facingOf(info.state());
	}

	/** Hinge block (host-local) a nested structure hangs on, if it is a boom luff hinge; null otherwise / host unknown. */
	@Nullable
	static BlockPos luffHub(@Nullable Entity child) {
		if (child == null || !(child.getVehicle() instanceof AbstractContraptionEntity host) || host.getContraption() == null
				|| host.getContraption().getBlocks() == null) {
			return null;
		}
		Contraption hc = host.getContraption();
		BlockPos hub = hubOf(hc, child.getUUID());
		if (hub != null) {
			StructureBlockInfo info = hc.getBlocks().get(hub);
			return info != null && com.yourname.radaraddon.crane.BoomLuffHingeBlock.isHinge(info.state()) ? hub : null;
		}
		BlockPos seat = seatOf(host, child);
		for (Direction d : seat == null ? new Direction[0] : Direction.values()) {
			BlockPos at = seat.relative(d.getOpposite());
			StructureBlockInfo info = hc.getBlocks().get(at);
			if (info != null && com.yourname.radaraddon.crane.BoomLuffHingeBlock.facingOf(info.state()) == d) {
				return at;
			}
		}
		return null;
	}

	/**
	 * Seat luff keys (OrdinanceTelGunner, server): every luffing level of the turret tree raises ({@code dir} &gt; 0),
	 * lowers (&lt; 0) or stops (0). Which limit is "up" depends on how the boom hangs on the hinge: the world velocity of
	 * the structure's centre for a positive turn (axis × arm, both through the host's rotation chain) tells.
	 */
	public static void driveLuffs(@Nullable AbstractContraptionEntity root, int dir) {
		for (AbstractContraptionEntity p : tree(root)) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl == null || !ctrl.luff() || !(p instanceof ControlledContraptionEntity c)) {
				continue;
			}
			if (dir == 0) {
				ctrl.setTarget(ctrl.angle());
				continue;
			}
			int up = luffUpSign(c);
			ctrl.setTarget((dir > 0) == (up > 0) ? ctrl.max() : ctrl.min());
		}
	}

	/** +1 when a positive turn raises the luffing structure, -1 when it lowers it (0 when the arm is vertical). */
	static int luffUpSign(ControlledContraptionEntity c) {
		if (c.getRotationAxis() == null || !(c.getVehicle() instanceof AbstractContraptionEntity host)
				|| c.getContraption() == null || c.getContraption().getBlocks() == null
				|| c.getContraption().getBlocks().isEmpty()) {
			return 1;
		}
		Vec3 sum = Vec3.ZERO;
		for (BlockPos l : c.getContraption().getBlocks().keySet()) {
			sum = sum.add(VecHelper.getCenterOf(l));
		}
		Vec3 centroid = sum.scale(1.0 / c.getContraption().getBlocks().size());
		BlockPos pin = luffHub(c);
		Vec3 pivot = pin != null ? host.toGlobalVector(VecHelper.getCenterOf(pin), 1.0F)
				: c.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO), 1.0F);
		Vec3 arm = c.toGlobalVector(centroid, 1.0F).subtract(pivot);
		Direction.Axis ax = c.getRotationAxis();
		Vec3 axis = host.applyRotation(new Vec3(ax == Direction.Axis.X ? 1 : 0, ax == Direction.Axis.Y ? 1 : 0,
				ax == Direction.Axis.Z ? 1 : 0), 1.0F);
		double vy = axis.cross(arm).y;
		return vy > 1.0E-4 ? 1 : vy < -1.0E-4 ? -1 : 1;
	}

	// ---- crane hook hoist (BOOM-3) ---------------------------------------------------------------------------------

	/** A hoist level: a crane hook hung under a boom head on the hoist rope. Both sides. */
	public static boolean hoistLevel(@Nullable Entity e) {
		if (!(e instanceof ControlledContraptionEntity c)) {
			return false;
		}
		OrdinanceTelNestControl ctrl = TEL.get(c);
		return ctrl != null && ctrl.hoist() || hoistHub(c) != null;
	}

	/** Boom head (host-local) a hook level hangs from; null if not a hoist level / host unknown. */
	@Nullable
	public static BlockPos hoistHub(@Nullable Entity child) {
		if (child == null || !(child.getVehicle() instanceof AbstractContraptionEntity host) || host.getContraption() == null
				|| host.getContraption().getBlocks() == null) {
			return null;
		}
		Contraption hc = host.getContraption();
		BlockPos hub = hubOf(hc, child.getUUID());
		if (hub != null) {
			StructureBlockInfo info = hc.getBlocks().get(hub);
			return info != null && com.yourname.radaraddon.crane.CraneBoomHeadBlock.hoists(info.state()) ? hub : null;
		}
		BlockPos seat = seatOf(host, child);
		BlockPos head = seat == null ? null : seat.above();
		StructureBlockInfo info = head == null ? null : hc.getBlocks().get(head);
		return info != null && com.yourname.radaraddon.crane.CraneBoomHeadBlock.hoists(info.state()) ? head : null;
	}

	/** Turn axis of a hoist level, host frame: across the boom head (its FACING turned a quarter), the luff axis. */
	static Direction.Axis hoistAxis(@Nullable Contraption host, @Nullable BlockPos head) {
		StructureBlockInfo info = host == null || host.getBlocks() == null || head == null ? null : host.getBlocks().get(head);
		Direction f = info != null && info.state() != null
				&& info.state().hasProperty(com.yourname.radaraddon.crane.CraneCableSheaveBlock.FACING)
						? info.state().getValue(com.yourname.radaraddon.crane.CraneCableSheaveBlock.FACING)
						: Direction.NORTH;
		return f.getClockWise().getAxis();
	}

	/**
	 * Plumb turn of a hoist level: the turn about its axis that brings its own up onto the world's up seen from its
	 * host, so the hook hangs upright whatever the boom's luff (CraneHoistMath.plumbAngle). Checked against Create's own
	 * VecHelper.rotate, which render, collision and reverseRotation all use.
	 */
	static float hoistPlumb(AbstractContraptionEntity host, ControlledContraptionEntity c, float partialTicks) {
		Direction.Axis ax = c.getRotationAxis();
		if (ax == null || ax == Direction.Axis.Y) {
			return 0.0F;
		}
		Vec3 u = host.reverseRotation(new Vec3(0, 1, 0), partialTicks);
		double a = com.yourname.radaraddon.crane.CraneHoistMath.plumbAngle(ax == Direction.Axis.X ? 0 : 2, u.x, u.y, u.z);
		Vec3 p = ax == Direction.Axis.X ? new Vec3(0, u.y, u.z) : new Vec3(u.x, u.y, 0);
		if (p.lengthSqr() > 1.0E-12 && VecHelper.rotate(new Vec3(0, 1, 0), a, ax).dot(p.normalize()) < 0.999) {
			a = -a;
		}
		return (float) a;
	}

	/**
	 * Server, every tick of a hoist level: before the servo pays out rope, probe below the hook (and what hangs on it)
	 * along the world's down; ground, blocks, unloaded chunks or another structure stop it where it is.
	 */
	private static void hoistServer(@Nullable Level world, AbstractContraptionEntity host, ControlledContraptionEntity child,
			OrdinanceTelNestControl ctrl) {
		if (world == null) {
			return;
		}
		try {
			float len = ctrl.angle();
			long gt = world.getGameTime();
			float step = TelescopicBoomMath.clampSlew(ctrl.slew()) / 20.0F;
			if (ctrl.stalled() && gt - ctrl.stalledAt() >= STALL_RETRY_TICKS) {
				// stalled paying out: is the way clear now? (only then do drive / keys lower it again)
				if (len >= ctrl.max() || hoistBlockedWhy(world, host, child, ctrl, step) == null) {
					ctrl.clearStall();
				} else {
					ctrl.stall(gt);
				}
			}
			if (!ctrl.driven() || Math.min(ctrl.target(), ctrl.max()) <= len + 1.0E-4F) {
				return;
			}
			float next = Math.min(Math.min(ctrl.target(), ctrl.max()), len + step);
			String why = hoistBlockedWhy(world, host, child, ctrl, next - len);
			if (why != null) {
				ctrl.setForwardLimit(len);
				ctrl.stopHere();
				ctrl.stall(gt);
				probeStop("hoist", child, len, next, why, gt);
			}
		} catch (Throwable t) {
			warnOnce("hoist tick", t);
		}
	}

	/**
	 * What stops the hook paying out {@code delta} more rope (null: nothing): the turret frame's own probe along its down
	 * (on a VS ship: the ship's down), then what that frame cannot see (world ground, VS craft), then a craft it holds
	 * that is set down (LIFT-2: every sling slack).
	 */
	@Nullable
	private static String hoistBlockedWhy(Level world, AbstractContraptionEntity host, ControlledContraptionEntity child,
			OrdinanceTelNestControl ctrl, float delta) {
		String why = blockedWhy(world, host, child, new Vec3(0, -1, 0), delta);
		if (why != null) {
			return why;
		}
		if (hoistShipBlocked(world, host, child, ctrl, delta)) {
			return "world / VS craft below the hook";
		}
		OrdinanceTelBlockEntity tel = primaryOf(rootOf(host));
		if (tel != null && com.yourname.radaraddon.crane.CraneLiftOps.loadResting(world, tel.getBlockPos(), child, ctrl)) {
			return "load set down (every sling slack)";
		}
		return null;
	}

	/** Most bottom samples rayed per lowering step (LIFT-1). */
	private static final int HOIST_RAYS = 64;

	/**
	 * LIFT-1: what the turret-frame probe cannot see - VS craft under any hook, and the ground / water under a crane that
	 * stands on a VS ship (its frame is that ship's shipyard, where only the ship itself exists). Bottom samples of the
	 * hook level and what hangs on it go to the world (the crane ship's transform) and are rayed along the turret's down
	 * with WorldShipRayClip, skipping the crane's own ship; a hit on a craft this hook's ropes hold does not count (it is
	 * being set down), only the world under it. Server, reads only.
	 */
	static boolean hoistShipBlocked(Level world, AbstractContraptionEntity host, ControlledContraptionEntity child,
			OrdinanceTelNestControl ctrl, float delta) {
		OrdinanceTelBlockEntity tel = primaryOf(rootOf(host));
		if (tel == null) {
			return false;
		}
		Object crane = VsPhysics.shipAt(world, tel.getBlockPos());
		long skip = crane == null ? -1L : VsPhysics.shipId(crane);
		Vec3 down = crane == null ? new Vec3(0, -1, 0) : VsPhysics.directionToWorld(crane, new Vec3(0, -1, 0), false);
		if (down == null || down.lengthSqr() < 1.0E-6) {
			return false;
		}
		down = down.normalize();
		Set<Long> held = new HashSet<>();
		for (com.yourname.radaraddon.crane.CraneRopeLeg leg : ctrl.ropes()) {
			held.add(leg.shipId);
		}
		List<AbstractContraptionEntity> movers = new ArrayList<>();
		movers.add(child);
		movers.addAll(tree(child));
		int rays = 0;
		for (AbstractContraptionEntity n : movers) {
			Contraption c = n.getContraption();
			if (c == null || c.getBlocks() == null) {
				continue;
			}
			for (BlockPos local : c.getBlocks().keySet()) {
				if (rays >= HOIST_RAYS) {
					return false;
				}
				if (c.getBlocks().containsKey(local.below())) {
					continue;
				}
				rays++;
				Vec3 p = n.toGlobalVector(VecHelper.getCenterOf(local).add(0.0, -0.45, 0.0), 1.0F);
				if (crane != null) {
					p = VsPhysics.pointToWorld(crane, p, false);
				}
				if (p == null) {
					continue;
				}
				Vec3 to = p.add(down.scale(delta + TelescopicBoomMath.PROBE));
				com.yourname.radaraddon.vs2.WorldShipRayHit hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clip(world, p, to, skip);
				if (hit == null || hit.miss()) {
					continue;
				}
				if (hit.kind() == com.yourname.radaraddon.vs2.WorldShipRayKind.SHIP && held.contains(hit.shipId())) {
					com.yourname.radaraddon.vs2.WorldShipRayHit w = com.yourname.radaraddon.vs2.WorldShipRayClip.clipWorld(world, p, to);
					if (w == null || w.miss()) {
						continue;
					}
				}
				return true;
			}
		}
		return false;
	}

	/**
	 * Seat hoist keys (OrdinanceTelGunner, server): every hook of the turret tree pays out rope ({@code dir} &lt; 0,
	 * lowers), hauls in ({@code dir} &gt; 0, raises) or stops (0).
	 */
	public static void driveHoists(@Nullable AbstractContraptionEntity root, int dir) {
		for (AbstractContraptionEntity p : tree(root)) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl == null || !ctrl.hoist()) {
				continue;
			}
			// LIFT: hauling in at the top goes on into the slings (CraneLiftOps.takeUp)
			ctrl.setHaul(dir > 0, p.level().getGameTime());
			if (dir < 0 && ctrl.stalled()) {
				// blocked paying out: wait for the server probe to see the way clear (no lurch-and-snap)
				continue;
			}
			ctrl.clearStall();
			ctrl.setTarget(dir > 0 ? ctrl.min() : dir < 0 ? ctrl.max() : ctrl.angle());
		}
	}

	/**
	 * Hang a freshly built cargo level under {@code hook} (a crane hook block of {@code host}, the hook level), seat =
	 * the cell below the hook (OrdinanceTelCargoOps, server). Recorded like any level (hub record + seat NBT), so a
	 * reload re-rides it and controlFor restores its pinned angle from the saved TelCargo servo.
	 */
	static void adoptCargo(AbstractContraptionEntity host, ControlledContraptionEntity cargo, OrdinanceTelNestControl ctrl,
			BlockPos hook, BlockPos hookWorld, Level world) {
		TEL.put(cargo, ctrl);
		bindNest(host.getContraption(), cargo, new OrdinanceTelNestHub(0, hookWorld, hook, Direction.DOWN, null));
		followSeat(host, cargo);
		world.addFreshEntity(cargo);
		cargo.startRiding(host, true);
		followSeat(host, cargo);
	}

	/**
	 * Put one cargo level down (OrdinanceTelCargoOps): bake {@code r} into its blocks, place it at {@code anchor} at
	 * angle 0 and disassemble, with the flatten guard so our own disassembly hooks leave it alone.
	 */
	static void dropLevel(ControlledContraptionEntity n, int[] r, BlockPos anchor) {
		FLATTENING.add(n);
		try {
			park(n, r, anchor);
			n.disassemble();
		} catch (Throwable t) {
			warnOnce("release cargo", t);
		} finally {
			FLATTENING.remove(n);
			TEL.remove(n);
			SEAT.remove(n);
		}
	}

	// ---- kinetic drive (KD-1 传动控制座) --------------------------------------------------------------------------

	/**
	 * A turret drive block's command (server, every tick while its shaft turns, once when it stops): every level of
	 * {@code channel} heads for its limit on the shaft's side - positive raises a luffing boom (whichever limit is up for
	 * it, luffUpSign), extends a boom, hauls a hook in, turns an upper turret toward its upper limit - at the Create
	 * bearing / piston rate for that RPM (within each level's slew range); 0 holds them where they are.
	 */
	public static void driveChannel(@Nullable AbstractContraptionEntity root, com.yourname.radaraddon.crane.CraneDriveChannel channel,
			float rpm) {
		int dir = KineticDriveMath.direction(rpm);
		for (AbstractContraptionEntity p : tree(root)) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl == null || !(p instanceof ControlledContraptionEntity c)) {
				continue;
			}
			if (!driveMatches(channel, ctrl)) {
				continue;
			}
			if (ctrl.hoist()) {
				// LIFT: hauling in at the top goes on into the slings (CraneLiftOps.takeUp)
				ctrl.setHaul(dir > 0, p.level().getGameTime());
			}
			if (dir == 0) {
				ctrl.clearStall();
				ctrl.setTarget(ctrl.angle());
				continue;
			}
			boolean toMax = switch (channel) {
				case LUFF -> (dir > 0) == (luffUpSign(c) > 0);
				case HOIST -> dir < 0;   // positive hauls in: rope toward its minimum
				default -> dir > 0;
			};
			if ((ctrl.boom() || ctrl.hoist()) && toMax && ctrl.stalled()) {
				// blocked growing: no new command until the server probe sees the way clear (no lurch-and-snap each tick)
				continue;
			}
			ctrl.clearStall();
			ctrl.setSlew(ctrl.boom() || ctrl.hoist() ? KineticDriveMath.blocksPerSecond(rpm, TelescopicBoomMath.MAX_SLEW)
					: KineticDriveMath.degPerSecond(rpm, OrdinanceTelBlockEntity.MAX_SLEW_DPS));
			ctrl.setTarget(toMax ? ctrl.max() : ctrl.min());
		}
	}

	/** Which levels a drive channel works: luff hinges, booms, hooks, or the other (turret) levels; cargo never. */
	public static boolean driveMatches(com.yourname.radaraddon.crane.CraneDriveChannel channel, OrdinanceTelNestControl ctrl) {
		return switch (channel) {
			case LUFF -> ctrl.luff();
			case BOOM -> ctrl.boom();
			case HOIST -> ctrl.hoist();
			case TURRET -> !ctrl.boom() && !ctrl.hoist() && !ctrl.luff() && !ctrl.cargo();
		};
	}

	/** LIFT: the controller of a nested level (null if none yet). */
	@Nullable
	public static OrdinanceTelNestControl controlOf(@Nullable Entity e) {
		return e == null ? null : TEL.get(e);
	}

	/** LIFT: the hook levels of a turret tree (server and client). */
	public static List<ControlledContraptionEntity> hookLevels(@Nullable AbstractContraptionEntity root) {
		List<ControlledContraptionEntity> out = new ArrayList<>();
		for (AbstractContraptionEntity p : tree(root)) {
			OrdinanceTelNestControl ctrl = TEL.get(p);
			if (p instanceof ControlledContraptionEntity c && (ctrl != null && ctrl.hoist() || hoistLevel(c))) {
				out.add(c);
			}
		}
		return out;
	}

	/** LIFT rope failures: logged once. */
	public static void warnLift(Throwable t) {
		warnOnce("crane rope", t);
	}

	/** Drive block failures: logged once (the block keeps trying next tick). */
	public static void warnDrive(Throwable t) {
		warnOnce("kinetic drive", t);
	}

	/** GUI: the hub at a GUI address is a boom luff hinge. */
	public static boolean nestLuff(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.luff();
		}
		OrdinanceTelNestHub hub = nestHub(tel, local);
		return hub != null && hub.kind == OrdinanceTelNestHub.KIND_LUFF;
	}

	/** GUI: the hub at a GUI address is a boom tip (values in blocks, not degrees). */
	public static boolean nestBoom(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.boom();
		}
		OrdinanceTelNestHub hub = nestHub(tel, local);
		return hub != null && hub.kind == OrdinanceTelNestHub.KIND_BOOM;
	}

	/** The block at a structure-local position is a hub (turret, gun mount, boom tip). */
	public static boolean hubBlockAt(@Nullable AbstractContraptionEntity e, @Nullable BlockPos local) {
		Contraption c = e == null ? null : e.getContraption();
		StructureBlockInfo info = c == null || c.getBlocks() == null || local == null ? null : c.getBlocks().get(local);
		return info != null && kindOf(info.state()) != 0;
	}

	/** Sections of the boom ending at {@code tip} in a structure's block map (1..16). */
	static int boomSections(@Nullable Contraption c, @Nullable BlockPos tip) {
		Map<BlockPos, StructureBlockInfo> blocks = c == null ? null : c.getBlocks();
		StructureBlockInfo at = blocks == null || tip == null ? null : blocks.get(tip);
		Direction f = at == null ? null : TelescopicBoomBlock.facingOf(at.state());
		if (f == null) {
			return 1;
		}
		return TelescopicBoomMath.chainLength(k -> {
			StructureBlockInfo info = blocks.get(tip.relative(f, -k));
			return info != null && TelescopicBoomBlock.continues(f, info.state());
		});
	}

	/**
	 * Server, every tick of a boom level: redstone (edge-triggered, only while the host sits at its assembly pose so a
	 * turning boom never sweeps a wire into a command) and the obstruction probe before the servo extends it.
	 */
	private static void boomServer(@Nullable Level world, AbstractContraptionEntity host, ControlledContraptionEntity child,
			OrdinanceTelNestControl ctrl) {
		Direction travel = ctrl.travel();
		BlockPos seat = seatOf(host, child);
		if (world == null || travel == null || seat == null) {
			return;
		}
		try {
			BlockPos tip = seat.relative(travel.getOpposite());
			if (ctrl.redstone() && (world.getGameTime() + child.getId()) % 4L == 0L && atAssemblyPose(host, tip)) {
				int best = 0;
				for (int k = 0; k < Math.round(ctrl.reach()); k++) {
					Vec3 w = host.toGlobalVector(VecHelper.getCenterOf(tip.relative(travel, -k)), 1.0F);
					BlockPos at = BlockPos.containing(w.x, w.y, w.z);
					if (world.isLoaded(at)) {
						best = Math.max(best, world.getBestNeighborSignal(at));
					}
				}
				ctrl.redstoneSignal(best);
			}
			float angle = ctrl.angle();
			long gt = world.getGameTime();
			float step = TelescopicBoomMath.clampSlew(ctrl.slew()) / 20.0F;
			if (ctrl.stalled() && gt - ctrl.stalledAt() >= STALL_RETRY_TICKS) {
				// stalled going out: is the way clear now? (only then do drive / keys command it out again)
				String why = angle >= ctrl.max() ? null : boomBlockedWhy(world, host, child, travel, step);
				if (why == null) {
					ctrl.clearStall();
				} else {
					ctrl.stall(gt);
				}
			}
			if (!ctrl.driven() || Math.min(ctrl.target(), ctrl.max()) <= angle + 1.0E-4F) {
				return;
			}
			float next = Math.min(Math.min(ctrl.target(), ctrl.max()), angle + step);
			String why = boomBlockedWhy(world, host, child, travel, next - angle);
			if (why != null) {
				// stop where it is (both sides: the target change goes out with the next TEL packet)
				ctrl.setForwardLimit(angle);
				ctrl.stopHere();
				ctrl.stall(gt);
				probeStop("boom", child, angle, next, why, gt);
			}
		} catch (Throwable t) {
			warnOnce("boom tick", t);
		}
	}

	/** Most leading blocks per step; a bigger load only checks its first blocks (Create caps structures far lower anyway). */
	private static final int BOOM_PROBES = 1024;

	/**
	 * Would moving the boom level (and everything riding it) {@code delta} blocks further out hit something? Each block
	 * whose next cell along the boom is not its own structure's is a leading block; its front face is sampled on a 3x3
	 * grid ({@link TelescopicBoomMath#FACE_SAMPLES}) just inside where it would be, so a structure turned against the
	 * world grid still finds the cells its face corners enter. Blocked by world blocks with a collision shape, unloaded
	 * chunks, and blocks of any other Create structure outside this turret tree. Nothing is removed or moved.
	 */
	static boolean boomBlocked(Level world, AbstractContraptionEntity host, ControlledContraptionEntity child, Direction travel,
			float delta) {
		return boomBlockedWhy(world, host, child, travel, delta) != null;
	}

	/** What stops the boom level going {@code delta} further out (null: nothing). */
	@Nullable
	static String boomBlockedWhy(Level world, AbstractContraptionEntity host, ControlledContraptionEntity child, Direction travel,
			float delta) {
		return blockedWhy(world, host, child, host.applyRotation(Vec3.atLowerCornerOf(travel.getNormal()), 1.0F).normalize(),
				delta);
	}

	/** A stalled boom / hoist re-probes its way this often (ticks). */
	static final long STALL_RETRY_TICKS = 20L;
	private static final Map<Entity, Long> STOP_LOGGED = new java.util.WeakHashMap<>();

	/** Probe line when a boom / hoist stops on something (user 11-03: "你打了探针没有"), at most every 2 s per level. */
	private static void probeStop(String what, Entity child, float angle, float next, String why, long gt) {
		Long last = STOP_LOGGED.get(child);
		if (last != null && gt - last < 40L) {
			return;
		}
		STOP_LOGGED.put(child, gt);
		LOG.info("[crane-probe] {} level {} stopped at {} (wanted {}): {}", what, child.getId(),
				String.format(java.util.Locale.ROOT, "%.3f", angle), String.format(java.util.Locale.ROOT, "%.3f", next), why);
	}

	/**
	 * Would moving {@code child} (and everything riding it) {@code delta} blocks along the world unit vector {@code u}
	 * hit something? Shared by the boom (along the boom) and the hoist (straight down). See {@link #boomBlocked}.
	 */
	static boolean blockedAlong(Level world, AbstractContraptionEntity host, ControlledContraptionEntity child, Vec3 u,
			float delta) {
		return blockedWhy(world, host, child, u, delta) != null;
	}

	/** {@link #blockedAlong} with the reason (null: clear): the probed cell and what is there. */
	@Nullable
	static String blockedWhy(Level world, AbstractContraptionEntity host, ControlledContraptionEntity child, Vec3 u,
			float delta) {
		List<AbstractContraptionEntity> movers = new ArrayList<>();
		movers.add(child);
		movers.addAll(tree(child));
		List<Vec3> probes = new ArrayList<>();
		int leading = 0;
		for (AbstractContraptionEntity n : movers) {
			Contraption c = n.getContraption();
			if (c == null || c.getBlocks() == null) {
				continue;
			}
			Vec3[] ab = faceAxes(n, u);
			for (BlockPos local : c.getBlocks().keySet()) {
				if (leading >= BOOM_PROBES) {
					break;
				}
				Vec3 w = n.toGlobalVector(VecHelper.getCenterOf(local), 1.0F);
				Vec3 ahead = n.toLocalVector(w.add(u), 1.0F);
				if (c.getBlocks().containsKey(BlockPos.containing(ahead.x, ahead.y, ahead.z))) {
					continue;
				}
				leading++;
				Vec3 front = w.add(u.scale(delta + TelescopicBoomMath.PROBE));
				for (double[] s : TelescopicBoomMath.FACE_SAMPLES) {
					probes.add(front.add(ab[0].scale(s[0])).add(ab[1].scale(s[1])));
				}
			}
		}
		if (probes.isEmpty()) {
			return null;
		}
		AABB box = null;
		for (Vec3 p : probes) {
			BlockPos at = BlockPos.containing(p.x, p.y, p.z);
			box = box == null ? new AABB(p, p) : box.minmax(new AABB(p, p));
			if (!world.isLoaded(at)) {
				if (VS2ReflectionHelper.isShipyardClaimChunk(world, at.getX() >> 4, at.getZ() >> 4)) {
					// a crane on a VS ship probes in the shipyard: a chunk the ship has no blocks in is empty space, not
					// an obstacle (it stopped the boom as soon as it reached past the ship's own chunks)
					continue;
				}
				return "unloaded chunk at " + at.toShortString();
			}
			BlockState st = world.getBlockState(at);
			if (!st.isAir() && !st.getCollisionShape(world, at).isEmpty()) {
				return st.getBlock().getDescriptionId() + " at " + at.toShortString();
			}
		}
		AbstractContraptionEntity root = rootOf(host);
		Set<Entity> ours = new HashSet<>(tree(root));
		ours.add(root);
		for (AbstractContraptionEntity other : world.getEntitiesOfClass(AbstractContraptionEntity.class, box.inflate(1.0),
				e -> e.isAlive() && !ours.contains(e))) {
			Contraption oc = other.getContraption();
			if (oc == null || oc.getBlocks() == null) {
				continue;
			}
			for (Vec3 p : probes) {
				Vec3 l = other.toLocalVector(p, 1.0F);
				if (oc.getBlocks().containsKey(BlockPos.containing(l.x, l.y, l.z))) {
					return "structure " + other.getId() + " at " + BlockPos.containing(p.x, p.y, p.z).toShortString();
				}
			}
		}
		return null;
	}

	/**
	 * World-space unit vectors spanning a mover's block faces that look along {@code u} (world travel direction): the
	 * mover's own block axis least aligned with the travel, and the third axis. For the boom's payload (grid aligned with
	 * the boom) these are exactly the face edges, so the samples stay inside the face.
	 */
	private static Vec3[] faceAxes(AbstractContraptionEntity n, Vec3 u) {
		Vec3 uL = n.reverseRotation(u, 1.0F);
		double ax = Math.abs(uL.x), ay = Math.abs(uL.y), az = Math.abs(uL.z);
		Vec3 e = ax <= ay && ax <= az ? new Vec3(1, 0, 0) : ay <= az ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1);
		Vec3 aL = e.subtract(uL.scale(e.dot(uL)));
		aL = aL.lengthSqr() < 1.0E-6 ? e : aL.normalize();
		Vec3 bL = uL.cross(aL);
		bL = bL.lengthSqr() < 1.0E-6 ? e.cross(aL) : bL.normalize();
		return new Vec3[] {n.applyRotation(aL, 1.0F), n.applyRotation(bL, 1.0F)};
	}

	/** Client render failure of the boom sleeves: logged once (the frame goes on without them). */
	public static void warnRender(Throwable t) {
		warnOnce("boom sleeve render", t);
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
		// every level, parents before children (a child follows its host's seat after the host moved)
		for (AbstractContraptionEntity p : tree(parent)) {
			if (!(p.getVehicle() instanceof AbstractContraptionEntity host)) {
				continue;
			}
			if (p instanceof ControlledContraptionEntity nested) {
				sphereBounds(nested);
				if (retainedController(nested) != null) {
					// Its real BE already advanced this angle. Never run a second servo on the retained child.
					followSeat(host, nested);
					continue;
				}
				OrdinanceTelNestControl ctrl = controlFor(nested, tel.getBlockPos());
				if (!ctrl.boom() && boomLevel(nested)) {
					// made before its host was known (client spawn order): it is a boom level after all
					TelescopicBoomLink link = boomLink(nested);
					if (link != null) {
						ctrl.makeBoom(link.travel, link.sections);
					}
				}
				if (!ctrl.luff() && !ctrl.boom() && luffHub(nested) != null) {
					// same late binding for a luffing level
					ctrl.makeLuff();
				}
				if (!ctrl.hoist() && !ctrl.boom() && !ctrl.luff() && hoistHub(nested) != null) {
					// and for a crane hook (its rope length comes with the next sync)
					ctrl.makeHoist();
				}
				if (!client && ctrl.boom()) {
					boomServer(world, host, nested, ctrl);
				}
				if (!client && ctrl.hoist()) {
					hoistServer(world, host, nested, ctrl);
				}
				// Every child, any axis: the server servo is the authority; the client runs the same servo toward the
				// synced target and only re-snaps on a fresh packet that disagrees by more than RESNAP_DEG.
				if (client) {
					float[] synced = fresh ? tel.nestSync().get(nested.getUUID()) : null;
					if (synced != null) {
						ctrl.applySync(synced, RESNAP_DEG);
					}
					ctrl.tickServo();
				} else if (ctrl.driven()) {
					ctrl.tickServo();
				} else {
					ctrl.holdFrozen();
				}
				if (ctrl.hoist()) {
					// both sides, after the host moved this tick: the hook's turn cancels the host's tilt (plumb)
					nested.setAngle(hoistPlumb(host, nested, 1.0F));
				}
				followSeat(host, nested);
			} else if (p instanceof PitchOrientedContraptionEntity poce) {
				CBC.computeIfAbsent(poce, e -> new OrdinanceTelCbcControl(tel.getBlockPos())).bind(poce);
				// Same pose function on both sides (yaw()/pitch() are synced in the TEL packet). A CBC mount keeps its
				// own world yaw, so it counter-turns by every yawing level above it.
				float parentYaw = yawAbove(poce);
				if (tel.yawAxis()) {
					poce.yaw = poce.getInitialYaw() - parentYaw;
					poce.prevYaw = poce.yaw;
				} else {
					poce.yaw = tel.fromCreateYaw(tel.yaw());
				}
				poce.pitch = tel.fromCreatePitch(tel.pitch());
				followSeat(host, poce);
			}
		}
	}

	/** Sum of the Y-axis turns of the levels a structure rides on. */
	private static float yawAbove(Entity e) {
		float sum = 0.0F;
		Entity at = e;
		for (int n = 0; n <= MAX_LEVELS && ridingTel(at) && at.getVehicle() instanceof AbstractContraptionEntity up; n++) {
			if (up instanceof ControlledContraptionEntity c && c.getRotationAxis() == Direction.Axis.Y) {
				sum += c.getAngle(1.0F);
			}
			at = up;
		}
		return sum;
	}

	/** Server: servo state of every level for the TEL packet, keyed by the structure's entity UUID (same on the client). */
	public static ListTag writeServos(OrdinanceTelBlockEntity tel) {
		ListTag out = new ListTag();
		AbstractContraptionEntity parent = tel == null ? null : tel.moved();
		if (parent == null) {
			return out;
		}
		for (AbstractContraptionEntity p : tree(parent)) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl == null) {
				continue;
			}
			CompoundTag t = new CompoundTag();
			t.putUUID("Id", p.getUUID());
			t.putFloat("T", ctrl.target());
			t.putFloat("A", ctrl.angle());
			t.putFloat("S", ctrl.slew());
			t.putFloat("Lo", ctrl.min());
			t.putFloat("Hi", ctrl.max());
			out.add(t);
		}
		return out;
	}

	/** Client: packet list -> structure UUID -> {target, angle, slew, min, max}. */
	public static void readServos(Map<UUID, float[]> into, ListTag list) {
		into.clear();
		for (int i = 0; i < list.size(); i++) {
			CompoundTag t = list.getCompound(i);
			if (!t.hasUUID("Id")) {
				continue;
			}
			into.put(t.getUUID("Id"), new float[] {t.getFloat("T"), t.getFloat("A"), t.getFloat("S"),
					t.getFloat("Lo"), t.getFloat("Hi")});
		}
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
		for (AbstractContraptionEntity p : tree(parent)) {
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
		for (AbstractContraptionEntity p : tree(parent)) {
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
			if (hub == null || alreadyRiding(parent, hub.localPos)) {
				continue;
			}
			try {
				if (structural(hub.kind)) {
					spawnTel(tel, cce, hub, world, 2);
				} else {
					spawnCbc(tel, cce, hub, world);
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
		for (ControlledContraptionEntity nested : aimNodes(parent, false)) {
			OrdinanceTelNestControl ctrl = TEL.get(nested);
			ctrl.setSlew(tel.slewDegPerSec());
			ctrl.setTarget(value);
		}
		for (AbstractContraptionEntity p : tree(parent)) {
			if (p instanceof PitchOrientedContraptionEntity poce) {
				poce.pitch = tel.fromCreatePitch(value);
			}
		}
	}

	/**
	 * Levels the turret aim drives on one axis: every nested servo of that axis at the shallowest level that has one
	 * (level 2 elevation on a level 1 slew, as before). Deeper levels of the same axis keep their own GUI / CC targets.
	 */
	private static List<ControlledContraptionEntity> aimNodes(AbstractContraptionEntity root, boolean yaw) {
		List<ControlledContraptionEntity> out = new ArrayList<>();
		int best = Integer.MAX_VALUE;
		for (AbstractContraptionEntity p : tree(root)) {
			OrdinanceTelNestControl ctrl = p instanceof ControlledContraptionEntity ? TEL.get(p) : null;
			if (ctrl == null || ctrl.boom() || boomLevel(p) || ctrl.luff() || luffLevel(p) || ctrl.hoist() || hoistLevel(p)
					|| ctrl.cargo() || ctrl.yawAxis() != yaw) {
				// a boom level is never an aim axis (GUI / CC / gunner extend keys only)
				continue;
			}
			int level = levelOf(p);
			if (level < best) {
				out.clear();
				best = level;
			}
			if (level == best) {
				out.add((ControlledContraptionEntity) p);
			}
		}
		return out;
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
		for (ControlledContraptionEntity nested : aimNodes(parent, true)) {
			TEL.get(nested).setTarget(value);
		}
		if (!tel.yawAxis()) {
			for (AbstractContraptionEntity p : tree(parent)) {
				if (p instanceof PitchOrientedContraptionEntity poce) {
					poce.yaw = value;
				}
			}
		}
	}

	public static void fireRiders(ServerLevel sl, AbstractContraptionEntity parent) {
		if (sl == null || parent == null) {
			return;
		}
		for (AbstractContraptionEntity ace : tree(parent)) {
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

	/** Right click on a turret / gun mount block inside any level: assemble it as the next level riding that structure. */
	public static boolean assembleNestAt(AbstractContraptionEntity parent, BlockPos localPos) {
		if (parent == null || localPos == null || !(parent instanceof ControlledContraptionEntity)
				|| parent.getContraption() == null) {
			return false;
		}
		Contraption oc = parent.getContraption();
		Level world = parent.level();
		if (world == null || world.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(world)) {
			return false;
		}
		if (alreadyRiding(parent, localPos)) {
			return true;
		}
		AbstractContraptionEntity root = rootOf(parent);
		OrdinanceTelBlockEntity tel = findPrimary(root);
		int level = levelOf(parent) + 1;
		if (tel == null || level > MAX_LEVELS) {
			return false;
		}
		OrdinanceTelNestHub hub = knownHub(oc, localPos);
		if (hub == null) {
			hub = hubFromParent(oc, parent, localPos);
		}
		if (hub == null) {
			return false;
		}
		try {
			if (structural(hub.kind)) {
				spawnTel(tel, parent, hub, world, level);
			} else {
				spawnCbc(tel, parent, hub, world);
			}
			bakeRestPose(tel, null);
			return true;
		} catch (Throwable t) {
			warnOnce("assemble nest", t);
			return false;
		}
	}

	@Nullable
	private static OrdinanceTelNestHub knownHub(Contraption c, BlockPos local) {
		List<OrdinanceTelNestHub> list = c instanceof OrdinanceTelContraption oc ? oc.nests
				: c instanceof OrdinanceTelNestContraption nc ? nc.nests : null;
		if (list != null) {
			for (OrdinanceTelNestHub n : list) {
				if (local.equals(n.localPos)) {
					return n;
				}
			}
		}
		return null;
	}

	public static boolean openNestGui(Player player, AbstractContraptionEntity parent, BlockPos localPos) {
		if (!(player instanceof ServerPlayer sp) || parent == null || localPos == null) {
			return false;
		}
		AbstractContraptionEntity root = rootOf(parent);
		OrdinanceTelBlockEntity tel = findPrimary(root);
		if (tel == null) {
			return false;
		}
		// any level: the GUI addresses the hub in the root's assembly frame (address())
		BlockPos addr = address(root, parent, localPos);
		NetworkHooks.openScreen(sp, new com.yourname.radaraddon.menu.OrdinanceTelMenuProvider(tel.getBlockPos(), addr),
				buf -> {
					buf.writeBlockPos(tel.getBlockPos());
					buf.writeBoolean(true);
					buf.writeBlockPos(addr);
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
		if (nbt != null && nbt.contains("TelSlew")) {
			return nbt.getFloat("TelSlew");
		}
		return nestBoom(tel, local) ? TelescopicBoomMath.DEFAULT_SLEW : OrdinanceTelBlockEntity.DEFAULT_SLEW_DPS;
	}

	public static float nestMin(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.min();
		}
		CompoundTag nbt = nestNbt(tel, local);
		if (nbt != null && nbt.contains("TelMin")) {
			return nbt.getFloat("TelMin");
		}
		return nestBoom(tel, local) ? 0.0F : -180.0F;
	}

	public static float nestMax(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestControl ctrl = nestCtrl(tel, local);
		if (ctrl != null) {
			return ctrl.max();
		}
		CompoundTag nbt = nestNbt(tel, local);
		if (nbt != null && nbt.contains("TelMax")) {
			return nbt.getFloat("TelMax");
		}
		return nestBoom(tel, local) ? nestBoomReach(tel, local) : 180.0F;
	}

	/** GUI, boom tip not assembled yet: its reach (sections) from the host's block map, in blocks. */
	private static float nestBoomReach(OrdinanceTelBlockEntity tel, BlockPos local) {
		AbstractContraptionEntity root = tel == null ? null : tel.moved();
		AbstractContraptionEntity host = hostAt(root, local);
		if (host == null || host.getContraption() == null) {
			return TelescopicBoomMath.reach(1);
		}
		return TelescopicBoomMath.reach(boomSections(host.getContraption(), toHostLocal(root, host, local)));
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
		AbstractContraptionEntity root = tel == null ? null : tel.moved();
		AbstractContraptionEntity host = hostAt(root, local);
		return host != null && assembleNestAt(host, toHostLocal(root, host, local));
	}

	/** Structure (root or any level) holding the hub block at a GUI address. */
	@Nullable
	private static AbstractContraptionEntity hostAt(@Nullable AbstractContraptionEntity root, BlockPos addr) {
		if (root == null || addr == null) {
			return null;
		}
		List<AbstractContraptionEntity> hosts = tree(root);
		hosts.add(0, root);
		for (AbstractContraptionEntity h : hosts) {
			Contraption c = h.getContraption();
			StructureBlockInfo info = c == null || c.getBlocks() == null ? null : c.getBlocks().get(toHostLocal(root, h, addr));
			if (info != null && kindOf(info.state()) != 0) {
				return h;
			}
		}
		return null;
	}

	private static BlockPos toHostLocal(AbstractContraptionEntity root, AbstractContraptionEntity host, BlockPos addr) {
		Contraption rc = root.getContraption(), hc = host.getContraption();
		if (root == host || rc == null || hc == null || rc.anchor == null || hc.anchor == null) {
			return addr;
		}
		return addr.offset(rc.anchor).subtract(hc.anchor);
	}

	/** Nested structure mounted on the hub at a GUI address, any level. */
	@Nullable
	private static AbstractContraptionEntity nodeAt(@Nullable AbstractContraptionEntity root, BlockPos addr) {
		if (root == null || addr == null) {
			return null;
		}
		for (AbstractContraptionEntity n : tree(root)) {
			if (n.getVehicle() instanceof AbstractContraptionEntity host) {
				BlockPos hub = hubOf(host.getContraption(), n.getUUID());
				if (hub != null && addr.equals(address(root, host, hub))) {
					return n;
				}
			}
		}
		return null;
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
		List<ControlledContraptionEntity> nodes = aimNodes(parent, yaw);
		return nodes.isEmpty() ? Float.NaN : TEL.get(nodes.get(0)).angle();
	}

	@Nullable
	private static OrdinanceTelNestControl nestCtrl(OrdinanceTelBlockEntity tel, BlockPos local) {
		AbstractContraptionEntity node = nodeAt(tel == null ? null : tel.moved(), local);
		return node instanceof ControlledContraptionEntity ? TEL.get(node) : null;
	}

	@Nullable
	private static OrdinanceTelNestHub nestHub(OrdinanceTelBlockEntity tel, BlockPos local) {
		AbstractContraptionEntity root = tel == null ? null : tel.moved();
		AbstractContraptionEntity host = hostAt(root, local);
		if (host == null || host.getContraption() == null) {
			return null;
		}
		BlockPos hl = toHostLocal(root, host, local);
		OrdinanceTelNestHub hub = knownHub(host.getContraption(), hl);
		return hub != null ? hub : hubFromParent(host.getContraption(), host, hl);
	}

	@Nullable
	private static CompoundTag nestNbt(OrdinanceTelBlockEntity tel, BlockPos local) {
		OrdinanceTelNestHub hub = nestHub(tel, local);
		return hub == null ? null : hub.nbt;
	}

	public static boolean nestPassengerAssembled(AbstractContraptionEntity parent, BlockPos localPos) {
		return parent != null && parent.getContraption() != null && alreadyRiding(parent, localPos);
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
	private static OrdinanceTelNestHub hubFromParent(Contraption oc, AbstractContraptionEntity parent,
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

    /** Retained turret bearings use their real controller; only their spatial frame is nested. */
    public static final String LIVE_BEARING = "TurretLiveBearing";
    public static void carryLiveBearing(AbstractContraptionEntity parent, ControlledContraptionEntity child, BlockPos controller, Direction face) {
        if (parent == null || child == null || parent.getContraption() == null) return;
        child.getPersistentData().putLong(LIVE_BEARING, controller.asLong());
        BlockPos connected=controller.relative(face).subtract(parent.getContraption().anchor);
        SEAT.put(child,connected);
        child.getPersistentData().putLong(NBT_SEAT,connected.asLong());
        rememberNest(parent.getContraption(), child.getUUID(), controller.subtract(parent.getContraption().anchor), face);
        followSeat(parent, child);
        if (child.getVehicle() != parent) child.startRiding(parent, true);
        followSeat(parent, child);
    }
    public static void releaseLiveBearing(ControlledContraptionEntity child) {
        if (child == null) return;
        if (child.getVehicle() instanceof AbstractContraptionEntity parent) {
            var m = subs(parent.getContraption());
            if (m != null) m.remove(child.getUUID());
        }
        child.stopRiding();
        SEAT.remove(child); TEL.remove(child); RESTORED.remove(child);
        child.getPersistentData().remove(NBT_SEAT);
        child.getPersistentData().remove(LIVE_BEARING);
    }

    /** Also recovers on clients whose initial spawn preceded the parent's assembly packet. */
    @Nullable
    private static IControlContraption retainedController(ControlledContraptionEntity child) {
        BlockPos at=null;
        if(child.getPersistentData().contains(LIVE_BEARING)) at=BlockPos.of(child.getPersistentData().getLong(LIVE_BEARING));
        else if(child.getContraption() instanceof BearingContraption bc && bc.getFacing()!=null)
            at=bc.anchor.relative(bc.getFacing().getOpposite());
        if(at==null) return null;
        var be=ExistingBlockEntities.get(child.level(),at);
        if(!com.yourname.radaraddon.turret.TurretBearings.supported(be) || !(be instanceof IControlContraption ctrl)) return null;
        var state=be.getBlockState();
        if(!child.getPersistentData().contains(LIVE_BEARING) && (!state.hasProperty(com.yourname.radaraddon.turret.TurretRegistry.CARRIED)
                || !state.getValue(com.yourname.radaraddon.turret.TurretRegistry.CARRIED))) return null;
        child.getPersistentData().putLong(LIVE_BEARING,at.asLong());
        if(child.getVehicle() instanceof AbstractContraptionEntity parent && parent.getContraption()!=null) {
            BlockPos seat=child.getContraption().anchor.subtract(parent.getContraption().anchor);
            SEAT.put(child,seat);
            child.getPersistentData().putLong(NBT_SEAT,seat.asLong());
        }
        TEL.remove(child);
        return ctrl;
    }

	@Nullable
	public static IControlContraption telController(Object entity) {
		if (!(entity instanceof ControlledContraptionEntity cce)) {
			return null;
		}
        IControlContraption retained=retainedController(cce);
        if(retained!=null) return retained;
        if (cce.getPersistentData().contains(LIVE_BEARING)) {
            BlockPos at = BlockPos.of(cce.getPersistentData().getLong(LIVE_BEARING));
            var be = com.yourname.radaraddon.world.ExistingBlockEntities.get(cce.level(), at);
            if (be instanceof IControlContraption ctrl) return ctrl;
            return controlFor(cce, at); // parked until its retained controller's chunk is available
        }
		OrdinanceTelNestControl mapped = TEL.get(cce);
		if (mapped != null) {
			return mapped;
		}
		// A seat-marked child whose vehicle is not known yet (client spawn order, chunk reload) must still get its own
		// controller here: Create's fallback would resolve controllerPos to the primary TEL block entity and attach to it.
		if (!ridingTel(cce) && !hasSeat(cce)) {
			return null;
		}
		return controlFor(cce, cce.blockPosition());
	}

	/** A nested level (any depth): never the primary TEL's own contraption. Both sides. */
	public static boolean isNestedChild(@Nullable Entity e) {
		return e != null && (TEL.containsKey(e) || hasSeat(e));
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
        if(passenger instanceof ControlledContraptionEntity child && retainedController(child)!=null) return true;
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
        if(e instanceof ControlledContraptionEntity child && retainedController(child)!=null) return true;
		if (hasSeat(e)) {
			return true;
		}
		if (parent.getContraption() != null && parent.getContraption().getBearingPosOf(e.getUUID()) != null) {
			return true;
		}
		return telHost(parent);
	}

	private static boolean childYawAxis(ControlledContraptionEntity nested) {
		if (nested == null || boomLevel(nested) || hoistLevel(nested)) {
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
		Vec3 inHost = VecHelper.getCenterOf(local);
		Direction travel = passenger instanceof ControlledContraptionEntity lin ? boomTravel(lin) : null;
		if (travel != null) {
			// boom level: the seat slides along the boom in the host's frame (its own frame is the host's, null axis)
			inHost = inHost.add(Vec3.atLowerCornerOf(travel.getNormal())
					.scale(((ControlledContraptionEntity) passenger).getAngle(partialTicks)));
		}
		Direction luff = passenger instanceof ControlledContraptionEntity lc ? luffFace(lc) : null;
		if (luff != null && ((ControlledContraptionEntity) passenger).getRotationAxis() != null) {
			// luff level: it turns about its own seat centre, so the seat itself swings round the hinge pin - together
			// that is a turn about the pin through the hinge centre, where the boom's foot section turns with it
			ControlledContraptionEntity lc = (ControlledContraptionEntity) passenger;
			Vec3 d = luffArm(luff);
			inHost = inHost.subtract(d).add(VecHelper.rotate(d, lc.getAngle(partialTicks), lc.getRotationAxis()));
		}
		BlockPos head = luff == null && travel == null && passenger instanceof ControlledContraptionEntity hc
				? hoistHub(hc) : null;
		if (head != null && ((ControlledContraptionEntity) passenger).getRotationAxis() != null) {
			// hoist level (crane hook): plumb below the head's guide sheave by the rope length, along the world's down
			// seen in the host frame - the hook's own turn (plumb angle) keeps it upright about its seat centre
			OrdinanceTelNestControl hctrl = TEL.get(passenger);
			float len = hctrl != null && hctrl.hoist() ? hctrl.lengthAt(partialTicks) : 0.0F;
			Vec3 down = parent.reverseRotation(new Vec3(0, -1, 0), partialTicks);
			double[] h = com.yourname.radaraddon.crane.CraneHoistMath.hang(len, down.x, down.y, down.z);
			inHost = VecHelper.getCenterOf(head).add(h[0], h[1], h[2]);
		}
		Vec3 center = parent.toGlobalVector(inHost, partialTicks);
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
        if (passenger.getPersistentData().contains(LIVE_BEARING)) compound.putLong(LIVE_BEARING, passenger.getPersistentData().getLong(LIVE_BEARING));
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
        if (compound.contains(LIVE_BEARING)) passenger.getPersistentData().putLong(LIVE_BEARING, compound.getLong(LIVE_BEARING));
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

	private static void bindNest(Contraption oc, Entity e, OrdinanceTelNestHub hub) {
		if (oc == null || e == null || hub == null || hub.localPos == null || hub.face == null) {
			return;
		}
		rememberNest(oc, e.getUUID(), hub.localPos, hub.face);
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

	/** Structures whose subtree an outer disassembly is flattening (their own disassemble hook must not redo it). */
	private static final Set<Entity> FLATTENING = java.util.Collections.newSetFromMap(new WeakHashMap<>());
	private static final int[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};

	/**
	 * Disassembly of a structure that carries nested levels (any depth). Every level is placed from the pose before
	 * anything moves: its snapped (90°) world rotation is the product of all levels above it and its own, its anchor is
	 * where its seat block lands under its host's snapped rotation. Each nested level then has that whole rotation baked
	 * into its blocks and is disassembled at angle 0, deepest first, so nothing below is ever placed with a host's
	 * already-baked data. The top level itself is left to Create (or, if it is nested, flattened the same way).
	 * CBC mounts are not disassembled here (unchanged behaviour); they only get their position and yaw.
	 */
	public static void disassembleRiders(AbstractContraptionEntity top) {
		if (top == null || top.level().isClientSide() || top.getContraption() == null || FLATTENING.contains(top)) {
			return;
		}
		List<AbstractContraptionEntity> nodes = tree(top);
		boolean nestedTop = ridingTel(top) && top.getVehicle() instanceof AbstractContraptionEntity;
		if (nodes.isEmpty() && !nestedTop) {
			return;
		}
		Map<Entity, int[]> rot = new HashMap<>();
		Map<Entity, BlockPos> at = new HashMap<>();
		if (nestedTop) {
			place(top, rot, at);
		}
		for (AbstractContraptionEntity n : nodes) {
			place(n, rot, at);
		}
		FLATTENING.add(top);
		FLATTENING.addAll(nodes);
		try {
			for (int i = nodes.size() - 1; i >= 0; i--) {
				AbstractContraptionEntity n = nodes.get(i);
				if (n instanceof ControlledContraptionEntity c) {
					stashServo(c);
				}
				park(n, rot.get(n), at.get(n));
				if (n instanceof ControlledContraptionEntity) {
					try {
						n.disassemble();
					} catch (Throwable t) {
						warnOnce("disassemble nested child", t);
					}
				}
				// CBC mounts are disassembled by their host (Create's sub-contraption loop); drop every node's entries
				TEL.remove(n);
				CBC.remove(n);
				SEAT.remove(n);
			}
			if (nestedTop) {
				park(top, rot.get(top), at.get(top));
			}
		} finally {
			FLATTENING.remove(top);
			nodes.forEach(FLATTENING::remove);
		}
	}

	/**
	 * Before a level is parked: its servo settings (slew / limits / target) go into the hub block it is mounted on, in
	 * its host's block map, so the block entity placed by the host carries them and the next assembly (listHubs ->
	 * hub.nbt -> controller) starts from the same limits instead of the ones captured when the host was assembled.
	 * Existing TEL keys only; the host's own flatten (bakeFacing) and Create's placement keep the info's nbt.
	 */
	private static void stashServo(ControlledContraptionEntity n) {
		OrdinanceTelNestControl ctrl = TEL.get(n);
		if (ctrl == null || !(n.getVehicle() instanceof AbstractContraptionEntity host) || host.getContraption() == null) {
			return;
		}
		Contraption hc = host.getContraption();
		BlockPos hub = hubOf(hc, n.getUUID());
		StructureBlockInfo info = hub == null || hc.getBlocks() == null ? null : hc.getBlocks().get(hub);
		if (info == null || info.state() == null || !structural(kindOf(info.state()))) {
			return;
		}
		CompoundTag nbt = info.nbt() != null ? info.nbt().copy() : new CompoundTag();
		nbt.putFloat("TelTarget", ctrl.target());
		nbt.putFloat("TelSlew", ctrl.slew());
		nbt.putFloat("TelMin", ctrl.min());
		nbt.putFloat("TelMax", ctrl.max());
		if (ctrl.boom()) {
			nbt.putBoolean(com.yourname.radaraddon.crane.TelescopicBoomBlockEntity.NBT_REDSTONE, ctrl.redstone());
		}
		hc.getBlocks().put(hub, new StructureBlockInfo(info.pos(), info.state(), nbt));
	}

	/** Snapped world placement of a structure: rotation (row-major 3x3 ints, VecHelper sense) and anchor block. */
	private static void place(AbstractContraptionEntity n, Map<Entity, int[]> rot, Map<Entity, BlockPos> at) {
		if (rot.containsKey(n)) {
			return;
		}
		int[] own = n instanceof ControlledContraptionEntity c ? quarter(c.getRotationAxis(), snap90(c.getAngle(1.0F)))
				: IDENTITY;
		if (ridingTel(n) && n.getVehicle() instanceof AbstractContraptionEntity host) {
			place(host, rot, at);
			BlockPos seat = seatOf(host, n);
			Direction luff = n instanceof ControlledContraptionEntity lc ? luffFace(lc) : null;
			if (seat != null && luff != null) {
				// luff level: its seat swung round the hinge pin by its own (snapped) turn (whole-block arm: on the grid)
				Vec3 d = luffArm(luff);
				Vec3 rd = new Vec3(own[0] * d.x + own[1] * d.y + own[2] * d.z, own[3] * d.x + own[4] * d.y + own[5] * d.z,
						own[6] * d.x + own[7] * d.y + own[8] * d.z);
				seat = seat.offset((int) Math.round(rd.x - d.x), (int) Math.round(rd.y - d.y), (int) Math.round(rd.z - d.z));
			}
			int[] hr = rot.get(host);
			at.put(n, at.get(host).offset(apply(hr, seat == null ? BlockPos.ZERO : seat)));
			rot.put(n, mul(hr, own));
		} else {
			at.put(n, BlockPos.containing(n.getAnchorVec().add(0.5, 0.5, 0.5)));
			rot.put(n, own);
		}
	}

	private static void park(AbstractContraptionEntity n, int[] r, BlockPos anchor) {
		if (r == null || anchor == null) {
			return;
		}
		if (n instanceof ControlledContraptionEntity c) {
			for (StructureTransform t : quarterTurns(r)) {
				bakeFacing(c, t);
			}
			c.setAngle(0.0F);
			c.setPos(anchor.getX(), anchor.getY(), anchor.getZ());
		} else if (n instanceof OrientedContraptionEntity o) {
			o.setPos(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5);
			if (r[4] == 1) {
				// pure turn about Y: keep the mount's world heading
				o.yaw = o.getInitialYaw() - (float) Math.toDegrees(Math.atan2(r[2], r[8]));
				o.prevYaw = o.yaw;
			}
		}
	}

	/** Quarter turn about an axis, same sense as VecHelper.rotate / StructureTransform. */
	static int[] quarter(@Nullable Direction.Axis axis, int deg) {
		int k = Math.floorMod(Math.round(deg / 90.0F), 4);
		if (axis == null || k == 0) {
			return IDENTITY;
		}
		int c = k == 2 ? -1 : 0, s = k == 1 ? 1 : k == 3 ? -1 : 0;
		if (axis == Direction.Axis.X) {
			return new int[] {1, 0, 0, 0, c, -s, 0, s, c};
		}
		if (axis == Direction.Axis.Y) {
			return new int[] {c, 0, s, 0, 1, 0, -s, 0, c};
		}
		return new int[] {c, -s, 0, s, c, 0, 0, 0, 1};
	}

	static int[] mul(int[] a, int[] b) {
		int[] o = new int[9];
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
			}
		}
		return o;
	}

	static BlockPos apply(int[] m, BlockPos v) {
		return new BlockPos(m[0] * v.getX() + m[1] * v.getY() + m[2] * v.getZ(),
				m[3] * v.getX() + m[4] * v.getY() + m[5] * v.getZ(),
				m[6] * v.getX() + m[7] * v.getY() + m[8] * v.getZ());
	}

	/** Up to three single-axis quarter turns whose application in order (first element first) equals {@code r}. */
	static List<StructureTransform> quarterTurns(int[] r) {
		List<StructureTransform> out = new ArrayList<>();
		if (java.util.Arrays.equals(r, IDENTITY)) {
			return out;
		}
		Direction.Axis[] axes = Direction.Axis.values();
		int[] degs = {90, 180, -90};
		for (int len = 1; len <= 3; len++) {
			int combos = (int) Math.pow(9, len);
			for (int code = 0; code < combos; code++) {
				int[] m = IDENTITY;
				int rest = code;
				int[] picks = new int[len];
				for (int i = 0; i < len; i++) {
					picks[i] = rest % 9;
					rest /= 9;
					// applied first = rightmost factor
					m = mul(quarter(axes[picks[i] / 3], degs[picks[i] % 3]), m);
				}
				if (java.util.Arrays.equals(m, r)) {
					for (int i = 0; i < len; i++) {
						Direction.Axis ax = axes[picks[i] / 3];
						float d = degs[picks[i] % 3];
						out.add(new StructureTransform(BlockPos.ZERO, ax == Direction.Axis.X ? d : 0.0F,
								ax == Direction.Axis.Y ? d : 0.0F, ax == Direction.Axis.Z ? d : 0.0F));
					}
					return out;
				}
			}
		}
		warnOnce("quarter-turn decomposition", new IllegalStateException(java.util.Arrays.toString(r)));
		return out;
	}

	static int snap90(float deg) {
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
		// Create places a riding CBC mount at transform.apply(getConnectedPos()) of this map when the host disassembles:
		// the hub faces must turn with the blocks, or the mount lands at the unbaked seat, away from its mount block.
		Map<UUID, BlockFace> subs = subs(child.getContraption());
		if (subs != null && !subs.isEmpty()) {
			Map<UUID, BlockFace> turned = new HashMap<>();
			for (Map.Entry<UUID, BlockFace> e : subs.entrySet()) {
				BlockFace f = e.getValue();
				if (f == null || f.getPos() == null || f.getFace() == null) {
					continue;
				}
				BlockPos pos = tx.applyWithoutOffset(f.getPos());
				BlockPos conn = tx.applyWithoutOffset(f.getConnectedPos());
				Direction face = Direction.fromDelta(conn.getX() - pos.getX(), conn.getY() - pos.getY(),
						conn.getZ() - pos.getZ());
				turned.put(e.getKey(), new BlockFace(pos, face == null ? f.getFace() : face));
			}
			subs.clear();
			subs.putAll(turned);
		}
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
