package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity;
import com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Scan / fire radaraddon pylons that live inside Create contraptions
 * (CBC mounted rack, TAOV {@code cannon_companion} bearing, etc.).
 */
public final class ContraptionRackAccess {

	private static final ThreadLocal<Vec3> LAST_SPAWN_WORLD = new ThreadLocal<>();
	private static final ThreadLocal<BlockPos> LAST_SPAWN_RACK = new ThreadLocal<>();
	private static final ThreadLocal<net.minecraft.resources.ResourceKey<Level>> LAST_SPAWN_DIM = new ThreadLocal<>();
	private static final ThreadLocal<Long> LAST_SPAWN_TICK = new ThreadLocal<>();
	private static final double FIND_RANGE = 192.0;
	private static final Map<Long, ContraptionRackAceMemo> ACE_MEMO = new ConcurrentHashMap<>();
	private static final int ACE_MEMO_TTL = 40;
	private static final int ACE_MEMO_CAP = 2048;
	/** Recent "no structure rack here" answers: Create arms poll the same points every tick, and each miss scanned
	 *  every contraption entity around (0.5% of the server thread, spark 10-21). A new rack is seen within MISS_TTL. */
	private static final Map<Long, Long> MISS = new ConcurrentHashMap<>();
	private static final int MISS_TTL = 10;

	static {
		try {
			Class.forName("com.yourname.radaraddon.bread.cannon.RackLoadMap", true,
					ContraptionRackAccess.class.getClassLoader());
		} catch (Throwable ignored) {
		}
	}

	private ContraptionRackAccess() {}

	@Nullable
	public static Vec3 spawnWorldFor(Level level, BlockPos rackPos) {
		if (level == null || rackPos == null || !rackPos.equals(LAST_SPAWN_RACK.get())
				|| !level.dimension().equals(LAST_SPAWN_DIM.get())) {
			return null;
		}
		Long tick = LAST_SPAWN_TICK.get();
		if (tick == null) return null;
		long age = level.getGameTime() - tick;
		if (age < 0L || age > 2L) {
			clearSpawnHint();
			return null;
		}
		return LAST_SPAWN_WORLD.get();
	}

	/** 供专用组装弹体发射链登记同样受维度、挂架与两 tick 时效约束的出生点。 */
	public static void recordSpawnWorld(ServerLevel level, BlockPos rackPos, Vec3 worldPos) {
		setSpawnHint(level, rackPos, worldPos);
	}

	public static void collect(Level level, AABB box, long shipId, boolean requireShip, List<LaserPodRackScan.Slot> out) {
		if (level == null || box == null || out == null) {
			return;
		}
		Set<Long> seen = new HashSet<>();
		for (LaserPodRackScan.Slot s : out) {
			if (s != null && s.pos() != null) {
				seen.add(s.pos().asLong());
			}
		}
        List<AbstractContraptionEntity> entities = level.getEntitiesOfClass(
				AbstractContraptionEntity.class, box, Entity::isAlive);
		Set<Integer> walked = new HashSet<>();
		for (AbstractContraptionEntity ace : entities) {
			collectAce(level, ace, shipId, requireShip, seen, walked, out);
		}
	}

	private static void collectAce(Level level, AbstractContraptionEntity ace, long shipId, boolean requireShip,
			Set<Long> seen, Set<Integer> walked, List<LaserPodRackScan.Slot> out) {
		if (ace == null || !ace.isAlive() || walked == null || !walked.add(ace.getId())) {
			return;
		}
		Contraption c = ace.getContraption();
		boolean dedicated = c instanceof MountedAntiairLauncherContraption
				|| c instanceof MountedFlameLauncherContraption
				|| c instanceof MountedFarRocketContraption
				|| c instanceof MountedOrdinanceContraption;
		if (!dedicated && c != null && c.getBlocks() != null && !c.getBlocks().isEmpty() && c.anchor != null
				&& sameShip(level, ace, c.anchor, shipId, requireShip)) {
			for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
				StructureBlockInfo info = e.getValue();
				if (info == null || info.state() == null) {
					continue;
				}
				BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
				BlockPos original = c.anchor.offset(local);
				if (!seen.add(original.asLong())) {
					continue;
				}
				BlockEntity be = c.presentBlockEntities.get(local);
				LaserPodRackScan.Slot slot = LaserPodRackScan.classify(info.state(), original, be);
				if (slot == null) {
					seen.remove(original.asLong());
					continue;
				}
				out.add(new LaserPodRackScan.Slot(original.immutable(), slot.loaded(), slot.count(), slot.kind(), slot.rails()));
			}
		}
		for (Entity p : ace.getPassengers()) {
			if (p instanceof AbstractContraptionEntity nested) {
				collectAce(level, nested, shipId, requireShip, seen, walked, out);
			}
		}
		if (c instanceof com.yourname.radaraddon.ordnance.OrdinanceTelContraption oc) {
			for (AbstractContraptionEntity nested : oc.keptNests) {
				collectAce(level, nested, shipId, requireShip, seen, walked, out);
			}
		}
	}

	public static void collectOn(AbstractContraptionEntity ace, List<LaserPodRackScan.Slot> out) {
		collectOn(ace,out,false);
	}

	/** Crew elevation drives can also trigger the assembled AA launcher through fireAaHit. */
	public static void collectOn(AbstractContraptionEntity ace, List<LaserPodRackScan.Slot> out, boolean includeAa) {
		if (ace == null || out == null || !ace.isAlive()) {
			return;
		}
		Contraption c = ace.getContraption();
		if (c == null || c.getBlocks() == null || c.getBlocks().isEmpty() || c.anchor == null) {
			return;
		}
		Set<Long> seen = new HashSet<>();
		for (LaserPodRackScan.Slot s : out) {
			if (s != null && s.pos() != null) {
				seen.add(s.pos().asLong());
			}
		}
		for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			BlockPos original = c.anchor.offset(local);
			if (!seen.add(original.asLong())) {
				continue;
			}
			BlockEntity be = c.presentBlockEntities.get(local);
			LaserPodRackScan.Slot slot = LaserPodRackScan.classify(info.state(), original, be);
			if (slot == null || slot.kind() == 21 && !includeAa) {
				seen.remove(original.asLong());
				continue;
			}
			out.add(new LaserPodRackScan.Slot(original.immutable(), slot.loaded(), slot.count(), slot.kind(), slot.rails()));
		}
	}

	public static boolean tryFireOn(ServerLevel sl, AbstractContraptionEntity ace, BlockPos originalPos) {
		return tryFireOn(sl, ace, originalPos, 0, (byte) 0);
	}

	public static boolean tryFireOn(ServerLevel sl, AbstractContraptionEntity ace, BlockPos originalPos, int rail, byte expected) {
		ContraptionRackHit hit = matchAce(ace, originalPos, false);
		if (hit == null) {
			return false;
		}
		return fireHit(sl, hit, rail, expected);
	}

	public static boolean tryFire(ServerLevel sl, BlockPos originalPos) {
		return tryFire(sl, originalPos, 0, (byte) 0);
	}

	public static boolean tryFire(ServerLevel sl, BlockPos originalPos, int rail, byte expected) {
		ContraptionRackHit hit = find(sl, originalPos);
		if (hit == null) {
			return false;
		}
		return fireHit(sl, hit, rail, expected);
	}

	/**
	 * 已组装到 CBC 炮座的挂架：世界格是空气，只能从 POCE {@code StructureBlockInfo} 读弹种。
	 * 无 BlockEntity 的混挂（mixed JDAM / LGB 等）也必须走 info.state，不能只查 presentBlockEntities。
	 */
	/** Block state of the structure rack at this original position, or null. */
	@Nullable
	public static BlockState stateAt(Level level, BlockPos originalPos) {
		if (level == null || originalPos == null) {
			return null;
		}
		ContraptionRackHit hit = findAny(level, originalPos);
		return hit == null ? null : hit.info().state();
	}

    /** A regular CBC mount vacates the original world block. Do not override a live world rack. */
    @Nullable
    private static ContraptionRackHit mountedLmur(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos) || !level.getBlockState(pos).isAir()) return null;
        var hit = findAny(level, pos);
        return hit != null && hit.info().state().getBlock() instanceof Lmur305RackBlock ? hit : null;
    }

    @Nullable
    public static BlockState lmurState(ServerLevel level, BlockPos pos) {
        var hit = mountedLmur(level, pos);
        return hit == null ? null : hit.info().state();
    }

    @Nullable
    public static BlockEntity lmurEntity(ServerLevel level, BlockPos pos) {
        var hit = mountedLmur(level, pos);
        return hit == null ? null : hit.contraption().presentBlockEntities.get(hit.local());
    }

    @Nullable
    public static Vec3 lmurOptics(ServerLevel level, BlockPos pos, boolean direction) {
        var hit = mountedLmur(level, pos);
        if (hit == null) return null;
        var state = hit.info().state();
        if (direction) return spawnOf(level, hit, LaserPodRackScan.kindOf(state)).dir();
        int shift = RackVisualShift.readForge(hit.contraption().presentBlockEntities.get(hit.local()));
        Vec3 local = RackVsLaunch.localOpticalOrigin(hit.local(), state, MountableWeaponRack.facing(state), shift);
        return CannonScopeAttachments.ensureWorldCoords(level, hit.original(), hit.ace().toGlobalVector(local, 0));
    }

	@Nullable
	public static LaserPodRackScan.Slot classifyAt(Level level, BlockPos originalPos) {
		if (level == null || originalPos == null) {
			return null;
		}
		ContraptionRackHit hit = findAny(level, originalPos);
		if (hit == null) {
			return null;
		}
		BlockEntity be = hit.contraption().presentBlockEntities.get(hit.local());
		return LaserPodRackScan.classify(hit.info().state(), hit.original(), be);
	}

	/**
	 * Insert into the assembled pylon / AA at this original (shipyard) pos.
	 * @return remainder, or {@code null} if no matching assembly
	 */
	@Nullable
	public static ItemStack tryInsertAt(Level level, BlockPos originalPos, ItemStack stack, boolean simulate) {
		try {
			ContraptionRackHit hit = findAny(level, originalPos);
			if (hit == null) {
				return null;
			}
			return insertCell(hit, stack, simulate);
		} catch (Throwable ignored) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
	}

	/**
	 * 在炮座邻格用 O(1) 查表装填，避免扫整座炮的 StructureBlockInfo。
	 * @return remainder if a cell was found (possibly unchanged); {@code null} if no rack cell near {@code around}
	 */
	@Nullable
	public static ItemStack tryInsertNear(AbstractContraptionEntity ace, BlockPos around, ItemStack stack,
			boolean simulate) {
		try {
			if (ace == null || around == null || stack == null || stack.isEmpty()) {
				return stack;
			}
			boolean saw = false;
			for (BlockPos p : aroundMount(around)) {
				ContraptionRackHit hit = matchTree(ace, p, false);
				if (hit == null) {
					continue;
				}
				saw = true;
				ItemStack left = insertCell(hit, stack, simulate);
				if (left != null && left.getCount() < stack.getCount()) {
					return left;
				}
			}
			return saw ? stack : null;
		} catch (Throwable ignored) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
	}

	/**
	 * Right click with a munition on a rack cell of a contraption (Create registers no interaction for our racks, so a
	 * rack that is part of a turret / crane structure could not be loaded by hand). Client: true for a rack cell so
	 * Create sends the interaction packet; server: inserts into that cell. Works on nested children (the clicked entity).
	 */
	public static boolean clickInsert(AbstractContraptionEntity ace, net.minecraft.world.entity.player.Player player,
			BlockPos local, net.minecraft.world.InteractionHand hand) {
		if (ace == null || player == null || local == null || hand == null) {
			return false;
		}
		ItemStack held = player.getItemInHand(hand);
		Contraption c = ace.getContraption();
		if (held.isEmpty() || c == null || c.anchor == null) {
			return false;
		}
		if ((held.getItem() instanceof com.yourname.radaraddon.cannon.CannonSupplyItem
				|| com.yourname.radaraddon.block.SensorDisplayWrench.isWrench(held))
				&& net.minecraftforge.fml.ModList.get().isLoaded("createbigcannons")
				&& c instanceof com.yourname.radaraddon.cannon.MountedAircraftCannonContraption gun) {
			return ace.isAlive() && ace.level() == player.level() && BlockPos.ZERO.equals(local)
					&& (gun.openShift(player, hand) || gun.loadByHand(player, hand));
		}
		ContraptionRackHit hit = matchAce(ace, c.anchor.offset(local), true);
		if (hit == null) {
			return false;
		}
		if (player.level().isClientSide()) {
			return true;
		}
		ItemStack left = insertCell(hit, held.copy(), false);
		if (left != null && left.getCount() < held.getCount() && !player.getAbilities().instabuild) {
			player.setItemInHand(hand, left);
		}
		return true;
	}

	/**
	 * Insert one munition into the first matching pylon / AA cell on this contraption.
	 * @return remainder, or {@code null} if this entity is not our rack/AA assembly
	 */
	@Nullable
	public static ItemStack tryInsert(AbstractContraptionEntity ace, ItemStack stack, boolean simulate) {
		try {
			return tryInsertImpl(ace, stack, simulate);
		} catch (Throwable ignored) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
	}

	@Nullable
	private static ItemStack tryInsertImpl(AbstractContraptionEntity ace, ItemStack stack, boolean simulate) {
		if (ace == null || stack == null || stack.isEmpty()) {
			return stack;
		}
		Contraption c = ace.getContraption();
		if (c == null || c.getBlocks() == null || c.getBlocks().isEmpty()) {
			return null;
		}
		boolean dedicated = c instanceof MountedRackContraption || c instanceof MountedAntiairLauncherContraption
				|| c instanceof MountedFarRocketContraption;
		boolean saw = dedicated;
		for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			if (!looksLikeAmmoCell(info, c.presentBlockEntities.get(local))) {
				continue;
			}
			saw = true;
			ItemStack left = insertCell(new ContraptionRackHit(ace, c, local, info,
					c.anchor != null ? c.anchor.offset(local) : ace.blockPosition().offset(local)), stack, simulate);
			if (left != null && left.getCount() < stack.getCount()) {
				return left;
			}
		}
		return saw ? stack : null;
	}

	private static boolean looksLikeAmmoCell(StructureBlockInfo info, @Nullable BlockEntity be) {
		if (be instanceof FarrocketslauncherheadBlockEntity
				|| be instanceof CountermeasurelauncherBlockEntity
				|| be instanceof SmokeLauncherBlockEntity) {
			return true;
		}
		if (info == null || info.state() == null) {
			return false;
		}
		BlockState st = info.state();
		return MountableWeaponRack.isFamily(st)
				|| st.getBlock() instanceof MountableAaLauncher
				|| CountermeasureLauncherOps.isLauncher(st.getBlock())
				|| FarRocketOps.isHead(st);
	}

	@Nullable
	private static ItemStack insertCell(ContraptionRackHit hit, ItemStack stack, boolean simulate) {
		if (hit == null || stack == null || stack.isEmpty()) {
			return stack;
		}
		AbstractContraptionEntity ace = hit.ace();
		Contraption c = hit.contraption();
		BlockPos local = hit.local();
		StructureBlockInfo info = hit.info();
		if (ace == null || c == null || local == null || info == null || info.state() == null) {
			return stack;
		}
		BlockEntity be = c.presentBlockEntities.get(local);
        if (be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleet && fleet.busy()) return stack;
		if (be instanceof FarrocketslauncherheadBlockEntity head && FarRocketOps.isAmmo(stack)) {
			ItemStack left = FarRocketOps.insert(head, stack, simulate);
			if (left.getCount() < stack.getCount()) {
				if (!simulate) {
					CompoundTag nbt = head.saveWithFullMetadata();
					ace.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
				}
				return left;
			}
		}
		if (AaLauncherAmmo.isAaAmmo(stack) && MountReload.tryAaBe(be, stack, simulate)) {
			if (!simulate && be != null) {
				CompoundTag nbt = be.saveWithFullMetadata();
				ace.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
				com.yourname.radaraddon.munition.MunitionLoad.onInserted(ace.level(), hit.original());
			}
			return shrinkOne(stack);
		}
		if (MountReload.tryMixedAgm(be, info.state(), stack, simulate)) {
			if (!simulate && be != null) {
				CompoundTag nbt = be.saveWithFullMetadata();
				ace.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
				com.yourname.radaraddon.munition.MunitionLoad.onInserted(ace.level(), hit.original());
			}
			return shrinkOne(stack);
		}
		if (RocketpodOps.tryInsertMedium(be, stack, simulate)) {
			if (!simulate && be != null) {
				CompoundTag nbt = be.saveWithFullMetadata();
				ace.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
				com.yourname.radaraddon.munition.MunitionLoad.onInserted(ace.level(), hit.original());
			}
			return shrinkOne(stack);
		}
		if (be instanceof CountermeasurelauncherBlockEntity cm && CountermeasureLauncherOps.isAmmo(stack)) {
			long now = ace.level() != null ? ace.level().getGameTime() : 0L;
			ItemStack left = CountermeasureLauncherOps.insertInto(cm, stack, simulate, now);
			if (left.getCount() < stack.getCount()) {
				if (!simulate) {
					CompoundTag nbt = cm.saveWithFullMetadata();
					ace.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
				}
				return left;
			}
		}
		if (be instanceof SmokeLauncherBlockEntity smoke && SmokeLauncherOps.isAmmo(stack)) {
			int room = smoke.maxAmmo() - smoke.getAmmo();
			if (room > 0) {
				int take = Math.min(room, stack.getCount());
				if (!simulate) {
					smoke.setAmmo(smoke.getAmmo() + take);
					CompoundTag nbt = smoke.saveWithFullMetadata();
					ace.setBlock(local, new StructureBlockInfo(local, info.state(), nbt));
				}
				ItemStack left = stack.copy();
				left.setCount(stack.getCount() - take);
				return left;
			}
		}
		BlockState next = RackLoadMap.nextLoaded(info.state(), stack);
		if (next == null) {
			return stack;
		}
		if (!simulate) {
			CompoundTag nbt = info.nbt();
			if (nbt != null) {
				nbt = nbt.copy();
			}
            if (next.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock
                    && !(info.state().getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock)) {
                CompoundTag fresh = new com.yourname.radaraddon.fleet.FleetLauncherBlockEntity(local,next).saveWithFullMetadata();
                if (nbt != null && nbt.contains("ForgeData")) fresh.put("ForgeData",nbt.getCompound("ForgeData").copy());
                nbt = fresh;
            }
			nbt = com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.fit(local, next, nbt);   // never another block's entity NBT (KH38 crash 10-25)
			ace.setBlock(local, new StructureBlockInfo(local, next, nbt));
			// Create keeps the old block entity on setBlock: swap it, or a fleet round stays a bread rack (user 10-21).
			com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(ace.getContraption(), ace.level(), local, next, nbt);
			com.yourname.radaraddon.munition.MunitionLoad.onInserted(ace.level(), hit.original());
		}
		return shrinkOne(stack);
	}

	private static BlockPos[] aroundMount(BlockPos mountPos) {
		return new BlockPos[]{
				mountPos,
				mountPos.above(), mountPos.above(2),
				mountPos.relative(Direction.NORTH), mountPos.relative(Direction.SOUTH),
				mountPos.relative(Direction.EAST), mountPos.relative(Direction.WEST),
				mountPos.relative(Direction.NORTH).above(), mountPos.relative(Direction.SOUTH).above(),
				mountPos.relative(Direction.EAST).above(), mountPos.relative(Direction.WEST).above()
		};
	}

	private static ItemStack shrinkOne(ItemStack stack) {
		ItemStack left = stack.copy();
		left.shrink(1);
		return left.isEmpty() ? ItemStack.EMPTY : left;
	}

	public static void fireAllOn(ServerLevel sl, AbstractContraptionEntity ace) {
		if (sl == null || ace == null) {
			return;
		}
		Contraption c = ace.getContraption();
		// CBC riders receive their own fireShot from TEL. Other Create structures use this bus.
		if (!(c instanceof com.yourname.radaraddon.quad.MountedQuadContraption))
			com.yourname.radaraddon.quad.QuadSalvo.trigger(sl, ace);
		if (c == null || c.getBlocks() == null || c.anchor == null) {
			return;
		}
		for (Map.Entry<BlockPos, StructureBlockInfo> e : List.copyOf(c.getBlocks().entrySet())) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			LaserPodRackScan.Slot slot = LaserPodRackScan.classify(info.state(), c.anchor.offset(local),
					c.presentBlockEntities.get(local));
			if (slot == null || !slot.loaded() || slot.kind() == 21) {
				continue;
			}
			fireHit(sl, new ContraptionRackHit(ace, c, local, info, c.anchor.offset(local)));
		}
	}

	private static boolean fireHit(ServerLevel sl, ContraptionRackHit hit) {
		return fireHit(sl, hit, 0, (byte) 0);
	}

	private static boolean fireHit(ServerLevel sl, ContraptionRackHit hit, int rail, byte expected) {
		// 发射提示只属于本次调用；先清掉同一服务端线程上一次成功发射留下的坐标。
		clearSpawnHint();
		com.yourname.radaraddon.wingman.LoyalWingmanEntity wingman =
				hit != null && hit.ace() instanceof com.yourname.radaraddon.wingman.LoyalWingmanEntity wm
						? wm : null;
		if (wingman != null) {
			com.yourname.radaraddon.wingman.WingmanContactRegistry.beginLaunch(wingman);
		}
		boolean success = false;
		try {
			success = fireHitNow(sl, hit, rail, expected);
			return success;
		} finally {
			if (!success) {
				clearSpawnHint();
			}
			if (wingman != null) {
				com.yourname.radaraddon.wingman.WingmanContactRegistry.endLaunch();
			}
		}
	}

	private static boolean fireHitNow(ServerLevel sl, ContraptionRackHit hit, int rail, byte expected) {
        BlockState state = hit.info().state();
        if (state.getBlock() instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack) {
            if (rail == 0) {
                for (rail = 1; rail <= rack.capacity() && rack.round(state, rail).kind == 2; rail++) { }
                expected = rack.round(state, rail).kind;
            }
            if (expected == 2 || rack.round(state, rail).kind != expected ||
                    !com.yourname.radaraddon.munition.MunitionLoad.hud(sl, hit.original(), expected, 1).fireReady(expected, true)) return false;
            var mounted = hit.contraption().presentBlockEntities.get(hit.local());
            int shift = com.yourname.radaraddon.aam.RackVisualShift.readForge(mounted);
            Vec3 local = rack.railCenter(state, hit.local(), rail, shift);
            Vec3 center = CannonScopeAttachments.ensureWorldCoords(sl, hit.original(), hit.ace().toGlobalVector(local, 0));
            var launch = spawnOf(sl, hit, expected);
            setSpawnHint(sl, hit.original(), center);
            var arrow = RackMunitionLaunch.spawnCombined(sl, state, hit.original(), expected, center, launch.dir(), launch.dir());
            if (arrow == null) return false;
            var live = hit.contraption().getBlocks().get(hit.local());
            if (live == null || live.state() != state) {
                arrow.discard();
                com.yourname.radaraddon.airborne.PendingPgBind.reject();
                return false;
            }
            BlockState next = rack.remove(state, rail);
            hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), next, live.nbt()));
            RackMunitionLaunch.finishCombined(sl, hit.original(), arrow, expected);
            var be = hit.contraption().presentBlockEntities.get(hit.local());
            if (be != null) be.setBlockState(next);
            com.yourname.radaraddon.munition.MunitionLoad.onFired(sl, hit.original());
            LaserPodRackScan.invalidateCacheNear(hit.original());
            return true;
        }
        if (rail != 0) return false;
        if (hit.info().state().getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) {
            // Racks loaded before the block-entity swap still hold the bread RackBlockEntity: rebuild it from the
            // block info. A fleet launcher never falls through to the bread spawn (it fired a bread cruise missile).
            if (!(hit.contraption().presentBlockEntities.get(hit.local()) instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity)) {
                com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(hit.contraption(), sl, hit.local(),
                        hit.info().state(), hit.info().nbt());
            }
            if (!(hit.contraption().presentBlockEntities.get(hit.local()) instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleet)) {
                return false;
            }
            fleet.setBlockState(hit.info().state());
            return fleet.request(hit.ace(), hit.local(), hit.original());
        }
		LaserPodRackScan.Slot slot = LaserPodRackScan.classify(hit.info().state(), hit.original(),
				hit.contraption().presentBlockEntities.get(hit.local()));
		if (slot == null || !slot.loaded()) {
			return false;
		}
		if (slot.kind() == 21) {
			return fireAaHit(sl, hit);
		}
		// 不要走世界格 canFire：组装后 original 已是空气，会当成挂架为空。
		if (!com.yourname.radaraddon.munition.MunitionLoad.hud(sl, hit.original(), slot.kind(), slot.count())
				.fireReady(slot.kind(), true)) {
			return false;
		}
		if (RocketpodOps.isRocketKind(slot.kind())) {
			RackLaunchSpawn rocketLaunch = spawnOf(sl, hit, slot.kind());
			setSpawnHint(sl, hit.original(), rocketLaunch.pos());
			BlockEntity rocketBe = hit.contraption().presentBlockEntities.get(hit.local());
			if (!RocketpodOps.fireAssembled(sl, hit.info().state(), rocketBe, rocketLaunch, hit.original())) {
				clearSpawnHint();
				return false;
			}
			BlockState rocketNext = RocketpodOps.afterAssembledFire(hit.info().state());
			CompoundTag rocketNbt = rocketBe != null ? rocketBe.saveWithFullMetadata()
					: (hit.info().nbt() != null ? hit.info().nbt().copy() : null);
			hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), rocketNext, rocketNbt));
			com.yourname.radaraddon.munition.MunitionLoad.onRocketFired(sl, hit.original(),
					RocketpodOps.remainingAfterAssembledFire(rocketNext, rocketBe));
			return true;
		}
		if (LaserPodRackScan.isAtgmDualKind(slot.kind())) {
			RackLaunchSpawn atgmLaunch = spawnOf(sl, hit, slot.kind());
			setSpawnHint(sl, hit.original(), atgmLaunch.pos());
			BlockEntity atgmBe = hit.contraption().presentBlockEntities.get(hit.local());
			boolean top = false;
			if (atgmBe != null) {
				CompoundTag d = atgmBe.getPersistentData();
				double m1 = d.getDouble("missile1ammo");
				double m2 = d.getDouble("missile2ammo");
				if (m2 >= 1 && m1 == 0) {
					top = true;
				} else if (!(m1 >= 1 && m2 == 0)) {
					clearSpawnHint();
					return false;
				}
			}
			if (!RackMunitionLaunch.spawnAtgm(sl, hit.info().state(), atgmLaunch, hit.original(), top)) {
				clearSpawnHint();
				return false;
			}
			if (atgmBe != null) {
				CompoundTag d = atgmBe.getPersistentData();
				if (top) {
					d.putDouble("missile2ammo", Math.max(0, d.getDouble("missile2ammo") - 1));
				} else {
					d.putDouble("missile1ammo", Math.max(0, d.getDouble("missile1ammo") - 1));
				}
			}
			CompoundTag atgmNbt = atgmBe != null ? atgmBe.saveWithFullMetadata()
					: (hit.info().nbt() != null ? hit.info().nbt().copy() : null);
			hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), hit.info().state(), atgmNbt));
			com.yourname.radaraddon.munition.MunitionLoad.onFired(sl, hit.original());
			return true;
		}
		RackLaunchSpawn launch = spawnOf(sl, hit, slot.kind());
		setSpawnHint(sl, hit.original(), launch.pos());
        if (LaserPodRackScan.isLmurKind(slot.kind())) {
            return RackMunitionLaunch.spawn(sl, state, launch, hit.original(), () -> {
                var live = hit.contraption().getBlocks().get(hit.local());
                if (live == null || live.state() != state) return false;
                BlockState next = MountableWeaponRack.nextAfterFire(state);
                var be = hit.contraption().presentBlockEntities.get(hit.local());
                var data = be == null ? live.nbt() : be.saveWithFullMetadata();
                var nbt = com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.fit(hit.local(), next, data);
                hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), next, nbt));
                var actual = hit.contraption().getBlocks().get(hit.local());
                if (actual == null || actual.state() != next) return false;
                // Empty mixedrack has no BE. Create does not invoke RackBlock.onRemove on a mounted swap.
                if (!next.hasBlockEntity()) {
                    var old = be == null && data != null ? BlockEntity.loadStatic(hit.local(), state, data) : be;
                    if (old instanceof net.minecraft.world.Container inventory && !inventory.isEmpty()) {
                        net.minecraft.world.Containers.dropContents(sl, BlockPos.containing(launch.pos()), inventory);
                    }
                }
                com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(
                        hit.contraption(), sl, hit.local(), next, nbt);
                return true;
            });
        }
		boolean ok = RackMunitionLaunch.spawn(sl, hit.info().state(), launch, hit.original());
		if (!ok) {
			clearSpawnHint();
			return false;
		}
		BlockState next = MountableWeaponRack.nextAfterFire(hit.info().state());
		CompoundTag nbt = hit.info().nbt();
		if (nbt != null) {
			nbt = nbt.copy();
		}
		if (next.getBlock() != hit.info().state().getBlock()) nbt = com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.fit(hit.local(), next, nbt);
		hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), next, nbt));
		com.yourname.radaraddon.munition.MunitionLoad.onFired(sl, hit.original());
		return true;
	}

	private static boolean fireAaHit(ServerLevel sl, ContraptionRackHit hit) {
		BlockEntity launcher = hit.contraption().presentBlockEntities.get(hit.local());
		if (!AntiairLauncherTriad.isLauncherBe(launcher)
				|| !com.yourname.radaraddon.munition.MunitionLoad.aaReadyToFire(launcher)) {
			return false;
		}
		Direction face = launcherFacing(hit.info().state());
		Vec3 localBase = Vec3.atCenterOf(hit.local());
		Vec3 localAlong = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ())
				.scale(AntiairLauncherTriad.MUZZLE_ALONG);
		Vec3 from = CannonScopeAttachments.ensureWorldCoords(sl, hit.original(),
				hit.ace().toGlobalVector(localBase, 0.0F));
		Vec3 tip = CannonScopeAttachments.ensureWorldCoords(sl, hit.original(),
				hit.ace().toGlobalVector(localBase.add(localAlong), 0.0F));
		Vec3 look = tip.subtract(from);
		if (look.lengthSqr() < 1.0E-8) {
			look = localAlong;
		} else {
			look = look.normalize();
		}
		setSpawnHint(sl, hit.original(), tip);
		if (!AntiairLauncherMountFire.tryFire(sl, launcher, tip, look, hit.original())) {
			clearSpawnHint();
			return false;
		}
		CompoundTag nbt = launcher.saveWithFullMetadata();
		hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), hit.info().state(), nbt));
		return true;
	}

	private static void setSpawnHint(ServerLevel level, BlockPos rackPos, Vec3 worldPos) {
		if (level == null || rackPos == null || worldPos == null) {
			clearSpawnHint();
			return;
		}
		LAST_SPAWN_WORLD.set(worldPos);
		LAST_SPAWN_RACK.set(rackPos.immutable());
		LAST_SPAWN_DIM.set(level.dimension());
		LAST_SPAWN_TICK.set(level.getGameTime());
	}

	private static void clearSpawnHint() {
		LAST_SPAWN_WORLD.remove();
		LAST_SPAWN_RACK.remove();
		LAST_SPAWN_DIM.remove();
		LAST_SPAWN_TICK.remove();
	}

	private static Direction launcherFacing(BlockState state) {
		if (state != null && state.getBlock() instanceof MountableAaLauncher aa) {
			return aa.getFacing(state);
		}
		return MountableWeaponRack.facing(state);
	}

	@Nullable
	private static ContraptionRackHit find(ServerLevel sl, BlockPos originalPos) {
		ContraptionRackHit cached = fromMemo(sl, originalPos, true);
		if (cached != null) {
			return cached;
		}
		ContraptionRackHit viaMount = findViaMount(sl, originalPos, true);
		if (viaMount != null) {
			rememberAce(sl, originalPos, viaMount.ace());
			return viaMount;
		}
		ContraptionRackHit inAces = findInAces(sl, originalPos, true);
		if (inAces != null) {
			rememberAce(sl, originalPos, inAces.ace());
		}
		return inAces;
	}

	private static RackLaunchSpawn spawnOf(ServerLevel sl, ContraptionRackHit hit, byte kind) {
		Direction face = MountableWeaponRack.facing(hit.info().state());
		boolean bomb = LaserPodRackScan.isBombKind(kind) || kind == 5 || kind == 28;
		boolean vls = kind == 10 || kind == 11 || kind == 12;
		double along = bomb ? RackVsLaunch.BOMB_ALONG : 2.6;
		double dropY = bomb ? RackVsLaunch.BOMB_DROP_Y : -1.0;
		if (hit.info().state().getBlock() instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock heavy) {
			along = heavy.type.rackMid;
			dropY = 9.0 / 16.0 - heavy.type.rackHeight;
		}
		Vec3 localSpawn;
		Vec3 localAlong;
        if (hit.info().state().getBlock() instanceof Lmur305RackBlock) {
            int shift = RackVisualShift.readForge(hit.contraption().presentBlockEntities.get(hit.local()));
            localSpawn = Lmur305RackBlock.railCenter(hit.info().state(), hit.local(), shift);
            localAlong = Vec3.atLowerCornerOf(face.getNormal());
        } else if (vls) {
			localSpawn = new Vec3(hit.local().getX() + 0.5, hit.local().getY() + 1.15, hit.local().getZ() + 0.5);
			localAlong = new Vec3(0.0, 1.0, 0.0);
		} else {
			localSpawn = new Vec3(
					hit.local().getX() + 0.5 + face.getStepX() * along,
					hit.local().getY() + dropY + face.getStepY() * along,
					hit.local().getZ() + 0.5 + face.getStepZ() * along);
			localAlong = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
		}
		Vec3 from = CannonScopeAttachments.ensureWorldCoords(sl, hit.original(),
				hit.ace().toGlobalVector(localSpawn, 0.0F));
		Vec3 tip = CannonScopeAttachments.ensureWorldCoords(sl, hit.original(),
				hit.ace().toGlobalVector(localSpawn.add(localAlong), 0.0F));
		Vec3 look = tip.subtract(from);
		if (look.lengthSqr() < 1.0E-8) {
			look = localAlong;
		} else {
			look = look.normalize();
		}
		if (bomb) {
			look = new Vec3(look.x, look.y - 0.05, look.z);
			if (look.lengthSqr() > 1.0E-8) {
				look = look.normalize();
			}
		}
		return new RackLaunchSpawn(from.x, from.y, from.z, look.x, look.y, look.z);
	}

	@Nullable
	public static BlockEntity blockEntityAt(Level level, BlockPos originalPos) {
		if (level == null || originalPos == null) {
			return null;
		}
		boolean yard = Math.abs(originalPos.getX()) > 100_000 || Math.abs(originalPos.getZ()) > 100_000;
		if (!yard) {
			BlockEntity world = ExistingBlockEntities.get(level, originalPos);
			if (world != null) {
				return world;
			}
		}
		ContraptionRackHit hit = findAny(level, originalPos);
		if (hit == null) {
			return null;
		}
		BlockEntity be = hit.contraption().presentBlockEntities.get(hit.local());
		if (be != null && !be.getType().isValid(hit.info().state()) && !level.isClientSide) {
			// Another block's entity under this block (a launcher's NBT carried onto a bread rack, player crash 10-25 KH38): rebuild it
			// for the block there, and store the fitted NBT so the contraption does not rebuild the wrong one on reload.
			CompoundTag nbt = com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.fit(hit.local(), hit.info().state(), hit.info().nbt());
			hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), hit.info().state(), nbt));
			com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(hit.contraption(), level, hit.local(), hit.info().state(), nbt);
			be = hit.contraption().presentBlockEntities.get(hit.local());
		}
		return be;
	}

	public static void flushBe(ServerLevel sl, BlockPos originalPos) {
		if (sl == null || originalPos == null) {
			return;
		}
		ContraptionRackHit hit = findAny(sl, originalPos);
		if (hit == null) {
			return;
		}
		BlockEntity be = hit.contraption().presentBlockEntities.get(hit.local());
		if (be == null) {
			return;
		}
		CompoundTag nbt = be.saveWithFullMetadata();
		hit.ace().setBlock(hit.local(), new StructureBlockInfo(hit.local(), hit.info().state(), nbt));
	}

	@Nullable
	private static ContraptionRackHit findAny(Level level, BlockPos originalPos) {
		ContraptionRackHit cached = fromMemo(level, originalPos, false);
		if (cached != null) {
			return cached;
		}
		Long missKey = level instanceof ServerLevel sl && originalPos != null ? memoKey(sl, originalPos) : null;
		long now = level != null ? level.getGameTime() : 0L;
		if (missKey != null) {
			Long at = MISS.get(missKey);
			if (at != null && now >= at && now - at < MISS_TTL) {
				return null;
			}
		}
		ContraptionRackHit viaMount = findViaMount(level, originalPos, false);
		if (viaMount != null) {
			rememberAce(level, originalPos, viaMount.ace());
			return viaMount;
		}
		ContraptionRackHit inAces = findInAces(level, originalPos, false);
		if (inAces != null) {
			rememberAce(level, originalPos, inAces.ace());
		} else if (missKey != null) {
			if (MISS.size() > ACE_MEMO_CAP) MISS.clear();
			MISS.put(missKey, now);
		}
		return inAces;
	}

	/** CBC 炮座 BE 仍在船坞格，不依赖 POCE 世界坐标。 */
	@Nullable
	private static ContraptionRackHit findViaMount(Level level, BlockPos originalPos, boolean familyOnly) {
		if (level == null || originalPos == null) {
			return null;
		}
		BlockPos.MutableBlockPos cur = originalPos.mutable();
		for (int i = -1; i < Direction.values().length; i++) {
			if (i < 0) {
				cur.set(originalPos);
			} else {
				cur.setWithOffset(originalPos, Direction.values()[i]);
			}
			BlockEntity be = ExistingBlockEntities.get(level, cur);
			if (be == null) {
				continue;
			}
			var poce = CannonScopeAim.contraptionOf(be);
			if (poce == null || !poce.isAlive()) {
				continue;
			}
			ContraptionRackHit hit = matchAce(poce, originalPos, familyOnly);
			if (hit != null) {
				return hit;
			}
		}
		return null;
	}

	@Nullable
	private static ContraptionRackHit findInAces(Level level, BlockPos originalPos, boolean familyOnly) {
		if (level == null || originalPos == null) {
			return null;
		}
		Set<Integer> seen = new HashSet<>();
		for (AABB box : searchBoxes(level, originalPos)) {
			for (AbstractContraptionEntity ace : VS2ReflectionHelper.getEntitiesOfClassSafe(
					level, AbstractContraptionEntity.class, box, Entity::isAlive)) {
				if (!seen.add(ace.getId())) {
					continue;
				}
				ContraptionRackHit hit = matchTree(ace, originalPos, familyOnly);
				if (hit != null) {
					return hit;
				}
			}
		}
		return null;
	}

	@Nullable
	private static ContraptionRackHit matchTree(AbstractContraptionEntity ace, BlockPos originalPos, boolean familyOnly) {
		ContraptionRackHit hit = matchAce(ace, originalPos, familyOnly);
		if (hit != null) {
			return hit;
		}
		if (ace == null) {
			return null;
		}
		for (Entity p : ace.getPassengers()) {
			if (!(p instanceof AbstractContraptionEntity nested) || !nested.isAlive()) {
				continue;
			}
			hit = matchTree(nested, originalPos, familyOnly);
			if (hit != null) {
				return hit;
			}
		}
		return null;
	}

	@Nullable
	private static ContraptionRackHit matchAce(AbstractContraptionEntity ace, BlockPos originalPos, boolean familyOnly) {
		if (ace == null || originalPos == null) {
			return null;
		}
		Contraption c = ace.getContraption();
		if (c instanceof MountedFlameLauncherContraption
				|| c instanceof MountedOrdinanceContraption
				|| (familyOnly && c instanceof MountedAntiairLauncherContraption)) {
			return null;
		}
		if (c == null || c.getBlocks() == null || c.anchor == null) {
			return null;
		}
		BlockPos local = originalPos.subtract(c.anchor);
		StructureBlockInfo info = c.getBlocks().get(local);
		if (info == null) {
			info = c.getBlocks().get(originalPos);
			if (info != null) {
				local = originalPos;
			}
		}
		if (info == null || info.state() == null) {
			return null;
		}
		if (familyOnly && !MountableWeaponRack.isFamily(info.state())
				&& LaserPodRackScan.kindOf(info.state()) != 21) {
			return null;
		}
		return new ContraptionRackHit(ace, c, local, info, originalPos);
	}

	@Nullable
	private static ContraptionRackHit fromMemo(Level level, BlockPos originalPos, boolean familyOnly) {
		if (!(level instanceof ServerLevel sl) || originalPos == null) {
			return null;
		}
		ContraptionRackAceMemo memo = ACE_MEMO.get(memoKey(sl, originalPos));
		if (memo == null) {
			return null;
		}
		long now = sl.getGameTime();
		if (now - memo.tick() > ACE_MEMO_TTL || now < memo.tick()) {
			return null;
		}
		if (memo.dimHash() != sl.dimension().hashCode()) {
			return null;
		}
		Entity e = sl.getEntity(memo.entityId());
		if (!(e instanceof AbstractContraptionEntity ace) || !ace.isAlive()) {
			return null;
		}
		return matchTree(ace, originalPos, familyOnly);
	}

	private static void rememberAce(Level level, BlockPos originalPos, AbstractContraptionEntity ace) {
		if (!(level instanceof ServerLevel sl) || originalPos == null || ace == null) {
			return;
		}
		if (ACE_MEMO.size() > ACE_MEMO_CAP) {
			ACE_MEMO.clear();
		}
		ACE_MEMO.put(memoKey(sl, originalPos),
				new ContraptionRackAceMemo(ace.getId(), sl.dimension().hashCode(), sl.getGameTime()));
	}

	private static long memoKey(ServerLevel sl, BlockPos pos) {
		return pos.asLong() ^ ((long) sl.dimension().hashCode() * 0x9E3779B97F4A7C15L);
	}

	private static List<AABB> searchBoxes(Level level, BlockPos originalPos) {
		List<AABB> out = new ArrayList<>(2);
		boolean yard = Math.abs(originalPos.getX()) > 100_000 || Math.abs(originalPos.getZ()) > 100_000;
		if (yard) {
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, originalPos);
			if (ship == null) {
				return out;
			}
			Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
					ship, originalPos.getX() + 0.5, originalPos.getY() + 0.5, originalPos.getZ() + 0.5);
			if (w == null) {
				return out;
			}
			out.add(new AABB(w, w).inflate(FIND_RANGE));
			return out;
		}
		AABB local = new AABB(originalPos).inflate(FIND_RANGE);
		out.add(local);
		Vec3 world = Vec3.atCenterOf(originalPos);
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, originalPos);
		if (ship != null) {
			Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
					ship, originalPos.getX() + 0.5, originalPos.getY() + 0.5, originalPos.getZ() + 0.5);
			if (w != null) {
				world = w;
			}
		}
		AABB worldBox = new AABB(world, world).inflate(FIND_RANGE);
		if (!worldBox.equals(local)) {
			out.add(worldBox);
		}
		return out;
	}

	private static boolean sameShip(Level level, AbstractContraptionEntity ace, BlockPos hint,
									long shipId, boolean requireShip) {
		if (!requireShip) {
			return VS2ReflectionHelper.getShipManagingPos(level, ace.blockPosition()) == null
					&& VS2ReflectionHelper.getShipManagingPos(level, hint) == null;
		}
		if (shipId == 0L) {
			return true;
		}
		Object at = VS2ReflectionHelper.getShipManagingPos(level, ace.blockPosition());
		if (at == null) {
			at = VS2ReflectionHelper.getShipManagingPos(level, hint);
		}
		return at != null && VS2ReflectionHelper.getShipId(at) == shipId;
	}

}
