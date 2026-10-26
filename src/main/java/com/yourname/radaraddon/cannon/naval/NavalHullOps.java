package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 巨炮真多方块（NG-P0/N4）的服务端逻辑。顶层类，禁止内部类型。
 * <ul>
 * <li>放置：截面 8 格必须是空气/可替换（CBC 炮座等 createbigcannons 方块豁免，不铺也不拒），否则拒绝放置并提示。</li>
 * <li>炮段落地（非移动）自动铺占位；炮段被拆（非移动）连带清掉自己的占位。</li>
 * <li>组装进炮座：CBC 只收炮轴上一条线的炮方块；{@link #addHulls} 在 {@code assemble} 返回后把每段的占位格补进
 * contraption（缺的就地补铺；被别的方块占着的记"细杆兼容"，提示一次），随俯仰/回转一起转，拆炮座时 Create 原样放回。</li>
 * <li>占位被炸：按比例给主人炮段 CBC 累伤（{@link NavalHullGeometry#ownerDamage}）。</li>
 * </ul>
 */
public final class NavalHullOps {

	private static final Set<Long> THIN_NOTIFIED = Collections.synchronizedSet(new HashSet<>());
	private static final Map<MountedBigCannonContraption, Boolean> LEGACY_CHECKED =
			Collections.synchronizedMap(new WeakHashMap<>());
	private static final double NOTIFY_RANGE = 32.0;
	private static volatile Field boundsField;
	private static volatile boolean boundsLooked;
	/** 我们自己清环时置位，避免把清理当成"被打坏"。仅服务端主线程。 */
	private static boolean cleaning;

	private NavalHullOps() {}

	public static Block hull() {
		return RadarAddonMod.NAVAL_CANNON_HULL_BLOCK.get();
	}

	public static int axisIndex(Direction.Axis axis) {
		return axis == Direction.Axis.X ? 0 : axis == Direction.Axis.Y ? 1 : 2;
	}

	@Nullable
	public static Direction.Axis axisOf(BlockState state) {
		if (state != null && state.getBlock() instanceof BigCannonBlock cannon && NavalCannonIds.isNavalBlock(state)) {
			Direction facing = cannon.getFacing(state);
			return facing == null ? null : facing.getAxis();
		}
		return null;
	}

	public static List<BlockPos> ring(BlockPos center, Direction.Axis axis) {
		List<BlockPos> out = new ArrayList<>(NavalHullGeometry.RING);
		for (int[] o : NavalHullGeometry.ring(axisIndex(axis))) {
			out.add(center.offset(o[0], o[1], o[2]));
		}
		return out;
	}

	/** CBC 炮座、回转台等：截面里允许有它们，既不铺占位也不拒绝。 */
	static boolean exempt(BlockState state) {
		return "createbigcannons".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
	}

	static boolean free(BlockGetter level, BlockPos pos, BlockState state) {
		return state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
	}

	/** 放置前检查：截面里有挡路的方块就返回第一个挡路格，空间够返回 null。 */
	@Nullable
	public static BlockPos blocked(BlockGetter level, BlockPos center, Direction.Axis axis) {
		for (BlockPos p : ring(center, axis)) {
			BlockState s = level.getBlockState(p);
			if (free(level, p, s) || exempt(s)) {
				continue;
			}
			if (s.getBlock() instanceof NavalCannonHullBlock && center.equals(ownerOf(level, p))) {
				continue;
			}
			return p;
		}
		return null;
	}

	public static void tellBlocked(@Nullable Player player, BlockPos at) {
		if (player instanceof ServerPlayer sp) {
			sp.displayClientMessage(Component.translatable("message.radaraddon.naval_hull.blocked",
					at.getX(), at.getY(), at.getZ()), true);
		}
	}

	/** 炮段落地后铺占位（只铺空位，挡路的跳过）。 */
	public static void placeRing(Level level, BlockPos center, BlockState state) {
		Direction.Axis axis = axisOf(state);
		if (axis == null || level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		BlockState hull = hull().defaultBlockState();
		for (BlockPos p : ring(center, axis)) {
			BlockState s = level.getBlockState(p);
			if (free(level, p, s) && !(s.getBlock() instanceof NavalCannonHullBlock)) {
				level.setBlock(p, hull, Block.UPDATE_ALL);
			}
		}
	}

	/** 炮段被拆后清掉自己的占位（别的炮段的不动）。 */
	public static void clearRing(Level level, BlockPos center, BlockState oldState) {
		Direction.Axis axis = axisOf(oldState);
		if (axis == null || level.isClientSide()) {
			return;
		}
		cleaning = true;
		try {
			for (BlockPos p : ring(center, axis)) {
				if (level.getBlockState(p).getBlock() instanceof NavalCannonHullBlock && ownerOf(level, p) == null) {
					level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		} finally {
			cleaning = false;
		}
	}

	/** 占位格的主人：截面内相邻、炮轴与偏移垂直的巨炮炮段。 */
	@Nullable
	public static BlockPos ownerOf(BlockGetter level, BlockPos hull) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) {
						continue;
					}
					BlockPos c = hull.offset(dx, dy, dz);
					Direction.Axis axis = axisOf(level.getBlockState(c));
					if (axis != null && NavalHullGeometry.inRing(-dx, -dy, -dz, axisIndex(axis))) {
						return c;
					}
				}
			}
		}
		return null;
	}

	/** 占位被打掉：按比例给主人炮段 CBC 累伤。 */
	public static void onHullBroken(ServerLevel level, BlockPos hull) {
		if (cleaning || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		BlockPos owner = ownerOf(level, hull);
		if (owner == null) {
			return;
		}
		BlockState os = level.getBlockState(owner);
		double toughness = BlockArmorPropertiesHandler.getProperties(os).toughness(level, os, owner, true);
		CreateBigCannons.BLOCK_DAMAGE.damageBlock(owner, NavalHullGeometry.ownerDamage(toughness), os, level);
	}

	/**
	 * CBC {@code MountedBigCannonContraption.assemble} 成功后（经 {@code NavalCbcBridge.addHulls}）：把每个巨炮炮段的占位
	 * 补进 contraption。老存档没有占位的炮在这里补铺；补不了的进细杆兼容模式并提示一次。
	 */
	public static void addHulls(MountedBigCannonContraption cannon, Level level, BlockPos anchor) {
		if (cannon == null || level == null || anchor == null || level.isClientSide()
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = cannon.getBlocks();
		if (blocks == null || blocks.isEmpty()) {
			return;
		}
		List<BlockPos> segments = new ArrayList<>();
		for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> e : blocks.entrySet()) {
			if (e.getValue() != null && axisOf(e.getValue().state()) != null) {
				segments.add(e.getKey());
			}
		}
		if (segments.isEmpty()) {
			return;
		}
		BlockState hull = hull().defaultBlockState();
		int added = 0;
		boolean thin = false;
		for (BlockPos local : segments) {
			Direction.Axis axis = axisOf(blocks.get(local).state());
			BlockPos world = anchor.offset(local);
			for (BlockPos cell : ring(world, axis)) {
				BlockPos l = cell.subtract(anchor);
				if (blocks.containsKey(l)) {
					continue;
				}
				BlockState s = level.getBlockState(cell);
				if (s.getBlock() instanceof NavalCannonHullBlock) {
					if (!world.equals(ownerOf(level, cell))) {
						thin = true;
						continue;
					}
				} else if (free(level, cell, s)) {
					level.setBlock(cell, hull, Block.UPDATE_ALL);
					s = hull;
				} else {
					thin |= !exempt(s);
					continue;
				}
				blocks.put(l, new StructureTemplate.StructureBlockInfo(l, s, null));
				added++;
			}
		}
		if (added > 0) {
			inflateBounds(cannon);
		}
		LEGACY_CHECKED.put(cannon, thin || added == 0);
		if (thin && level instanceof ServerLevel sl) {
			noteThin(sl, anchor);
		}
	}

	/** 开火时：读档前就装在炮座上的老炮没有占位 → 细杆兼容模式，提示一次（重新拆装炮座即补全）。 */
	public static void checkLegacy(ServerLevel level, @Nullable MountedBigCannonContraption cannon, BlockPos near) {
		if (cannon == null || LEGACY_CHECKED.containsKey(cannon)) {
			return;
		}
		boolean any = false;
		for (StructureTemplate.StructureBlockInfo info : cannon.getBlocks().values()) {
			if (info != null && info.state() != null && info.state().getBlock() instanceof NavalCannonHullBlock) {
				any = true;
				break;
			}
		}
		LEGACY_CHECKED.put(cannon, !any);
		if (!any) {
			noteThin(level, near);
		}
	}

	private static void noteThin(ServerLevel level, BlockPos at) {
		if (!THIN_NOTIFIED.add(at.asLong())) {
			return;
		}
		RadarAddonMod.LOGGER.info("[naval-hull] cannon at {} runs in thin-barrel compatibility mode", at.toShortString());
		double r2 = NOTIFY_RANGE * NOTIFY_RANGE;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5) <= r2) {
				p.displayClientMessage(Component.translatable("message.radaraddon.naval_hull.thin"), false);
			}
		}
	}

	/** Create {@code Contraption.bounds} 外扩 1 格（CBC 按炮长建的盒子只有 1 格粗）。 */
	private static void inflateBounds(MountedBigCannonContraption cannon) {
		try {
			Field f = boundsField;
			if (f == null && !boundsLooked) {
				boundsLooked = true;
				f = com.simibubi.create.content.contraptions.Contraption.class.getDeclaredField("bounds");
				f.setAccessible(true);
				boundsField = f;
			}
			if (f == null) {
				return;
			}
			Object b = f.get(cannon);
			if (b instanceof AABB box) {
				f.set(cannon, box.inflate(1.0));
			}
		} catch (Throwable ignored) {
		}
	}
}
