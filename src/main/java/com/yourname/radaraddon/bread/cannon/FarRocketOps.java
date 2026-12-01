package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity;
import com.yourname.radaraddon.bread.entity.FarrocketclustertansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketexplosiontansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketfiretansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketwptansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketlaserguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeInteract;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;

/**
 * 面包远程火箭炮：头+后方尾管。世界红石开火；CBC 火炮底座组装后跟俯仰偏航，用法同挂架。
 */
public final class FarRocketOps {

	public static final int MAX_AMMO = 4;
	public static final int MAX_TAILS = 8;
	public static final int WORLD_COOLDOWN = 8;
	/** 真空包线 v²/g ≈ 5208m（12.5²/0.03），高抛寿命 50s。 */
	public static final int LIFE_TICKS = 1000;
	public static final double GRAVITY = -0.03;
	/** 激光锁住无重力时也按这条包线自毁，不等下落。APS 只用寿命。 */
	public static final double ENVELOPE_M = 12.5 * 12.5 / 0.03;
	/**
	 * 出膛角散布 1σ（度）。先偏转再归一化，初速仍是 {@link Kind#speed}。
	 * 不用 {@code shoot(..., inaccuracy)}：原版不加归一化会把速度打高。
	 */
	public static final double SPREAD_SIGMA_DEG = 0.15;
	private static final double ALONG = 2.6;
	private static final int FUSE_ARM_TICKS = 25;
	private static final String NBT_FUSED = "radaraddon_fused";

	public enum Kind {
		HE("he", "高爆", "高爆弹头", 12.5F),
		FIRE("fire", "火焰", "火焰弹头", 12.5F),
		WP("wp", "白磷", "白磷弹头", 12.5F),
		CLUSTER("cluster", "集束", "集束弹头", 12.5F),
		GUIDED("guided", "制导", "制导弹头", 12.5F),
		APS("aps", "反导", "反导导弹", 2.0F);

		public final String ascii;
		public final String cn;
		public final String label;
		public final float speed;

		Kind(String ascii, String cn, String label, float speed) {
			this.ascii = ascii;
			this.cn = cn;
			this.label = label;
			this.speed = speed;
		}
	}

	private FarRocketOps() {}

	public static boolean isHead(Block block) {
		if (block == null) {
			return false;
		}
		if (block == MianbaosModernwarfareModBlocks.FARROCKETSLAUNCHERHEAD.get()) {
			return true;
		}
		var id = ForgeRegistries.BLOCKS.getKey(block);
		return id != null && "farrocketslauncherhead".equals(id.getPath());
	}

	public static boolean isHead(BlockState state) {
		return state != null && isHead(state.getBlock());
	}

	public static boolean isTail(Block block) {
		if (block == null) {
			return false;
		}
		if (block == MianbaosModernwarfareModBlocks.FARROCKETSLAUNCHERTAIL.get()) {
			return true;
		}
		var id = ForgeRegistries.BLOCKS.getKey(block);
		return id != null && "farrocketslaunchertail".equals(id.getPath());
	}

	public static boolean isTail(BlockState state) {
		return state != null && isTail(state.getBlock());
	}

	/** 头或尾都能作为火炮底座起点（对齐 CBC 炮闩/炮腔）。 */
	public static boolean canAssemble(BlockState state) {
		return isHead(state) || isTail(state);
	}

	@Nullable
	public static BlockPos findHead(Level level, BlockPos origin) {
		if (level == null || origin == null) {
			return null;
		}
		BlockState start = level.getBlockState(origin);
		if (isHead(start)) {
			return origin;
		}
		if (!isTail(start)) {
			return null;
		}
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		q.add(origin);
		seen.add(origin);
		int steps = 0;
		while (!q.isEmpty() && steps++ < MAX_TAILS * 6) {
			BlockPos cur = q.poll();
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (!seen.add(n)) {
					continue;
				}
				BlockState st = level.getBlockState(n);
				if (isHead(st)) {
					return n;
				}
				if (isTail(st)) {
					q.add(n);
				}
			}
		}
		return null;
	}

	public static Direction facing(BlockState state) {
		return MountableWeaponRack.facing(state);
	}

	@Nullable
	public static Kind kindOf(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		Item item = stack.getItem();
		if (item == MianbaosModernwarfareModItems.FARROCKETSEXPLOSION.get()) {
			return Kind.HE;
		}
		if (item == MianbaosModernwarfareModItems.FARROCKETSFIRE.get()) {
			return Kind.FIRE;
		}
		if (item == MianbaosModernwarfareModItems.FARROCKETSWP.get()) {
			return Kind.WP;
		}
		if (item == MianbaosModernwarfareModItems.FARROCKETSCLUSTER.get()) {
			return Kind.CLUSTER;
		}
		if (item == MianbaosModernwarfareModItems.FARROCKETLASERGUIDED.get()) {
			return Kind.GUIDED;
		}
		if (item == MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get()) {
			return Kind.APS;
		}
		var id = ForgeRegistries.ITEMS.getKey(item);
		if (id == null) {
			return null;
		}
		return switch (id.getPath()) {
			case "farrocketsexplosion" -> Kind.HE;
			case "farrocketsfire" -> Kind.FIRE;
			case "farrocketswp" -> Kind.WP;
			case "farrocketscluster" -> Kind.CLUSTER;
			case "farrocketlaserguided" -> Kind.GUIDED;
			case "portableantimissilemissile" -> Kind.APS;
			default -> null;
		};
	}

	public static boolean isAmmo(ItemStack stack) {
		return kindOf(stack) != null;
	}

	public static ItemStack stackOf(Kind kind, int count) {
		if (kind == null || count <= 0) {
			return ItemStack.EMPTY;
		}
		Item item = switch (kind) {
			case HE -> MianbaosModernwarfareModItems.FARROCKETSEXPLOSION.get();
			case FIRE -> MianbaosModernwarfareModItems.FARROCKETSFIRE.get();
			case WP -> MianbaosModernwarfareModItems.FARROCKETSWP.get();
			case CLUSTER -> MianbaosModernwarfareModItems.FARROCKETSCLUSTER.get();
			case GUIDED -> MianbaosModernwarfareModItems.FARROCKETLASERGUIDED.get();
			case APS -> MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get();
		};
		return new ItemStack(item, count);
	}

	public static ItemStack insert(FarrocketslauncherheadBlockEntity be, ItemStack stack, boolean simulate) {
		if (be == null || stack == null || stack.isEmpty()) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		Kind kind = kindOf(stack);
		if (kind == null || !be.canAccept(kind)) {
			return stack;
		}
		int room = MAX_AMMO - be.get(kind);
		int take = Math.min(room, stack.getCount());
		if (take <= 0) {
			return stack;
		}
		if (!simulate) {
			be.add(kind, take);
		}
		ItemStack left = stack.copy();
		left.shrink(take);
		return left.isEmpty() ? ItemStack.EMPTY : left;
	}

	public static void reload(Level level, BlockPos pos, Player player) {
		if (level == null || pos == null || player == null || level.isClientSide) {
			return;
		}
		BlockEntity raw = level.getBlockEntity(pos);
		if (!(raw instanceof FarrocketslauncherheadBlockEntity be)) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (held.isEmpty()) {
			Kind loaded = be.loaded();
			if (loaded != null) {
				player.displayClientMessage(Component.literal("已装填" + loaded.label + be.get(loaded) + "发"), true);
			}
			return;
		}
		Kind kind = kindOf(held);
		if (kind == null) {
			return;
		}
		if (!be.canAccept(kind)) {
			if (be.total() >= MAX_AMMO) {
				player.displayClientMessage(Component.literal("装填完成"), true);
			}
			return;
		}
		ItemStack one = held.copy();
		one.setCount(1);
		ItemStack left = insert(be, one, false);
		if (left.getCount() == 1) {
			return;
		}
		level.playSound(null, pos, SoundEvents.CANDLE_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		boolean creative = player.isCreative()
				|| (player instanceof net.minecraft.server.level.ServerPlayer sp
				&& sp.gameMode.getGameModeForPlayer() == GameType.CREATIVE);
		if (!creative) {
			held.shrink(1);
		}
		player.displayClientMessage(Component.literal("已装填" + kind.label + be.get(kind) + "发"), true);
		if (be.total() >= MAX_AMMO) {
			player.displayClientMessage(Component.literal("装填完成"), true);
		}
		level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
	}

	public static void dropAmmo(Level level, BlockPos pos, FarrocketslauncherheadBlockEntity be) {
		if (level == null || pos == null || be == null || level.isClientSide) {
			return;
		}
		for (Kind kind : Kind.values()) {
			int n = be.get(kind);
			if (n <= 0) {
				continue;
			}
			ItemStack stack = stackOf(kind, n);
			if (!stack.isEmpty()) {
				level.addFreshEntity(new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack));
			}
			be.set(kind, 0);
		}
	}

	public static boolean fillMounted(Contraption contraption, Level level, BlockPos origin,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		BlockPos headPos = findHead(level, origin);
		if (headPos == null) {
			return false;
		}
		List<BlockPos> world = new ArrayList<>(MAX_TAILS + 1);
		world.add(headPos);
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		q.add(headPos);
		seen.add(headPos);
		while (!q.isEmpty() && world.size() < MAX_TAILS + 1) {
			BlockPos cur = q.poll();
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (!seen.add(n)) {
					continue;
				}
				if (!isTail(level.getBlockState(n))) {
					continue;
				}
				world.add(n);
				q.add(n);
			}
		}
		if (world.size() < 2) {
			return false;
		}
		contraption.getBlocks().clear();
		contraption.presentBlockEntities.clear();
		for (BlockPos worldPos : world) {
			BlockState state = level.getBlockState(worldPos);
			CompoundTag nbt = nbtGetter.apply(level, worldPos);
			BlockPos local = worldPos.subtract(origin);
			contraption.getBlocks().put(local, new StructureBlockInfo(local, state, nbt));
			if (nbt != null) {
				BlockEntity be = BlockEntity.loadStatic(local, state, nbt);
				if (be != null) {
					be.setLevel(level);
					contraption.presentBlockEntities.put(local, be);
				}
			}
		}
		return true;
	}

	public static AABB boundsOf(Contraption contraption) {
		AABB bb = new AABB(BlockPos.ZERO);
		for (BlockPos p : contraption.getBlocks().keySet()) {
			bb = bb.minmax(new AABB(p));
		}
		return bb;
	}

	/** 装在炮座上时世界方块已拆掉，发射头 ticker 不跑；冷却必须在 contraption tick 里减。 */
	public static void tickMounted(Contraption c) {
		if (c == null || c.presentBlockEntities == null || c.presentBlockEntities.isEmpty()) {
			return;
		}
		for (Map.Entry<BlockPos, BlockEntity> e : c.presentBlockEntities.entrySet()) {
			BlockEntity raw = e.getValue();
			if (!(raw instanceof FarrocketslauncherheadBlockEntity head) || head.getCooldown() <= 0) {
				continue;
			}
			head.setCooldown(head.getCooldown() - 1);
			if (c.getBlocks() == null) {
				continue;
			}
			StructureBlockInfo info = c.getBlocks().get(e.getKey());
			if (info != null) {
				c.getBlocks().put(e.getKey(),
						new StructureBlockInfo(info.pos(), info.state(), head.saveWithFullMetadata()));
			}
		}
	}

	public static boolean hasWorldTail(Level level, BlockPos head, Direction facing) {
		return level != null && head != null && facing != null
				&& level.hasChunkAt(head.relative(facing.getOpposite()))
				&& isTail(level.getBlockState(head.relative(facing.getOpposite())));
	}

	public static boolean tryFireWorld(Level level, BlockPos pos) {
		return fireWorld(level,pos,true);
	}
	public static boolean fireCommanded(Level level,BlockPos pos) { return fireWorld(level,pos,false); }
	private static boolean fireWorld(Level level,BlockPos pos,boolean needRedstone) {
		if (RackNativeFire.blocked(level,pos)) return false;
		if (!(level instanceof ServerLevel sl) || pos == null) {
			return false;
		}
		BlockState state = sl.getBlockState(pos);
		if (!isHead(state)) {
			return false;
		}
		BlockEntity raw = sl.getBlockEntity(pos);
		if (!(raw instanceof FarrocketslauncherheadBlockEntity be)) {
			return false;
		}
		if (be.getCooldown() > 0 || needRedstone && !sl.hasNeighborSignal(pos)) {
			return false;
		}
		Direction facing = facing(state);
		if (!hasWorldTail(sl, pos, facing)) {
			return false;
		}
		Kind kind = be.consumeOne();
		if (kind == null) {
			return false;
		}
		RackLaunchSpawn launch = RackVsLaunch.resolve(sl, pos.getX(), pos.getY(), pos.getZ(), ALONG, 0.5, 0.01);
		if (!spawn(sl, launch, pos, kind)) { be.add(kind,1);return false; }
		be.setCooldown(WORLD_COOLDOWN);
		sl.sendBlockUpdated(pos, state, state, 3);
		return true;
	}

	@Nullable
	public static FarrocketslauncherheadBlockEntity headOf(Contraption c) {
		if (c == null || c.getBlocks() == null) {
			return null;
		}
		for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null || !isHead(info.state())) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			BlockEntity be = c.presentBlockEntities.get(local);
			if (be instanceof FarrocketslauncherheadBlockEntity head) {
				return head;
			}
		}
		return null;
	}

	/** @return true 当一发火箭确实离管 */
	public static boolean fireMounted(ServerLevel sl, PitchOrientedContraptionEntity poce, Contraption c) {
		if (sl == null || poce == null || c == null || c.getBlocks() == null) {
			return false;
		}
		Direction facing = null;
		BlockPos headLocal = BlockPos.ZERO;
		FarrocketslauncherheadBlockEntity head = null;
		StructureBlockInfo headInfo = null;
		int tails = 0;
		for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			if (isHead(info.state())) {
				facing = facing(info.state());
				headLocal = local;
				headInfo = info;
				BlockEntity be = c.presentBlockEntities.get(local);
				if (be instanceof FarrocketslauncherheadBlockEntity found) {
					head = found;
				}
			}
			if (isTail(info.state())) {
				tails++;
			}
		}
		if (facing == null || head == null || headInfo == null || tails <= 0) {
			return false;
		}
		if (!head.canFireAt(sl.getGameTime())) {
			com.yourname.radaraddon.firecontrol.FireControlDiagLog.info("FARROCKET",
					"skip fire cooldown=" + head.getCooldown()
							+ " last=" + head.getLastFireGameTime()
							+ " now=" + sl.getGameTime()
							+ " ammo=" + head.total());
			return false;
		}
		Kind kind = head.consumeOne();
		if (kind == null) {
			return false;
		}
		BlockPos mountHint = CannonScopeInteract.mountFromPoce(poce);
		Vec3 localBase = Vec3.atCenterOf(headLocal);
		Vec3 localAlong = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()).scale(ALONG);
		Vec3 localTip = localBase.add(localAlong);
		Vec3 base = CannonScopeAttachments.ensureWorldCoords(sl, mountHint, poce.toGlobalVector(localBase, 0.0F));
		Vec3 tip = CannonScopeAttachments.ensureWorldCoords(sl, mountHint, poce.toGlobalVector(localTip, 0.0F));
		Vec3 look = tip.subtract(base);
		if (look.lengthSqr() < 1.0E-8) {
			look = localAlong;
		} else {
			look = look.normalize();
		}
		BlockPos tag = c.anchor != null ? c.anchor.offset(headLocal) : poce.blockPosition();
		if (!spawn(sl, new RackLaunchSpawn(tip.x, tip.y, tip.z, look.x, look.y, look.z), tag, kind)) { head.add(kind,1);return false; }
		head.markFired(sl.getGameTime());
		CompoundTag nbt = head.saveWithFullMetadata();
		poce.setBlock(headLocal, new StructureBlockInfo(headLocal, headInfo.state(), nbt));
		return true;
	}

	/** Aircraft pylon: one rocket, then empty {@code rack}. */
	public static boolean fireFromPylon(LevelAccessor world, BlockPos pos, Kind kind) {
		if (RackNativeFire.blocked(world,pos)) return false;
		if (!(world instanceof ServerLevel sl) || pos == null || kind == null || kind == Kind.APS) {
			return false;
		}
		BlockState state = sl.getBlockState(pos);
		if (state == null || state.isAir()) {
			return false;
		}
		RackLaunchSpawn launch = RackVsLaunch.resolve(sl, pos.getX(), pos.getY(), pos.getZ(), ALONG, 0.5,
				RackVsLaunch.pitchBiasAt(sl, pos.getX(), pos.getY(), pos.getZ()));
		if (!spawn(sl, launch, pos, kind)) return false;
		sl.setBlock(pos, MountableWeaponRack.copyFacing(state, MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState()), 3);
		return true;
	}

	private static boolean spawn(ServerLevel sl, RackLaunchSpawn launch, BlockPos tagPos, Kind kind) {
		sl.sendParticles(MianbaosModernwarfareModParticleTypes.SPARK.get(),
				launch.x(), launch.y(), launch.z(), 3, 0.5, 0.5, 0.5, 0.1);
		sl.sendParticles(ParticleTypes.POOF, launch.x(), launch.y(), launch.z(), 3, 0.5, 0.5, 0.5, 0.1);
		float pitch = (float) Mth.nextDouble(sl.random, 0.7, 1.0);
		sl.playSound(null, BlockPos.containing(launch.x(), launch.y(), launch.z()),
				MianbaosModernwarfareModSounds.FAR_ROCKETS_LAUNCH.get(), SoundSource.NEUTRAL, 6.0F, pitch);
		AbstractArrow rocket = create(sl, kind);
		if (rocket == null) {
			return false;
		}
		rocket.setBaseDamage(20);
		rocket.setKnockback(5);
		rocket.setSilent(true);
		rocket.setNoGravity(true);
		rocket.setPos(launch.x(), launch.y(), launch.z());
		Vec3 dir = new Vec3(launch.dx(), launch.dy(), launch.dz());
		if (dir.lengthSqr() < 1.0E-8) {
			dir = new Vec3(0.0, 0.0, 1.0);
		} else {
			dir = dir.normalize();
		}
		if (kind != Kind.APS) {
			dir = scatterDir(dir, sl.random, SPREAD_SIGMA_DEG);
		}
		rocket.shoot(dir.x, dir.y, dir.z, kind.speed, 0.0F);
		if (launch.dir().lengthSqr() > 1.0E-8) {
			AamDropSafe.setLaunchDir(rocket, dir);
		}
		BreadMissileVsSafety.alignLookToDir(rocket, dir, true);
		BreadMissileVsSafety.snapOldTransform(rocket);
		// APS 仍要 +0.32 管口余量以免擦发射舰；弹道火箭不能加，高抛 40s 会偏约 80m。
		RackVsLaunch.stampShipVelocityBeforeSpawn(rocket, sl, tagPos, kind == Kind.APS);
		lockBallistic(rocket);
		if (!RackNativeFire.add(sl,tagPos,rocket)) return false;
		com.yourname.radaraddon.WeaponFlightChunkSupport.pulse(sl, rocket);
		com.yourname.radaraddon.firecontrol.FireControlDiagLog.ensureOpen(sl.getServer());
		com.yourname.radaraddon.firecontrol.FireControlDiagLog.event(sl, "SPAWN",
				"farrocket " + kind.ascii
						+ " speed=" + kind.speed
						+ " pos=" + String.format("%.1f,%.1f,%.1f", launch.x(), launch.y(), launch.z())
						+ " dir=" + String.format("%.3f,%.3f,%.3f", dir.x, dir.y, dir.z)
						+ " life=" + LIFE_TICKS);
		return true;
	}

	/**
	 * 战役火箭炮（CampaignMlrs，BM-30 龙卷风）出管一发：本模组远程火箭（高爆弹头），给定管口与出膛速度（格/tick，已解好弹道）。
	 * 发射火光、烟和声音都用面包军火库自己的（SPARK / MORTARFIRESMOKE / FAR_ROCKETS_LAUNCH）；noGrief 时爆炸不破坏方块（同据点轰炸机编队）。
	 * 不挂舰载、不加角散布（落点散布由调用方给）。返回是否进了世界。
	 */
	public static boolean fireCampaign(ServerLevel sl, Vec3 muzzle, Vec3 velocity, boolean noGrief) {
		if (sl == null || muzzle == null || velocity == null || velocity.lengthSqr() < 1.0E-8) {
			return false;
		}
		Vec3 dir = velocity.normalize();
		sl.sendParticles(MianbaosModernwarfareModParticleTypes.SPARK.get(), muzzle.x, muzzle.y, muzzle.z, 4, 0.4, 0.4, 0.4, 0.1);
		sl.sendParticles(MianbaosModernwarfareModParticleTypes.MORTARFIRESMOKE.get(), muzzle.x, muzzle.y, muzzle.z, 3, 0.6, 0.6, 0.6, 0.02);
		Vec3 back = muzzle.subtract(dir.scale(8.0));
		sl.sendParticles(MianbaosModernwarfareModParticleTypes.FIRESURPPORTSMOKE_1.get(), back.x, back.y, back.z, 4, 1.2, 0.6, 1.2, 0.03);
		sl.playSound(null, BlockPos.containing(muzzle.x, muzzle.y, muzzle.z), MianbaosModernwarfareModSounds.FAR_ROCKETS_LAUNCH.get(),
				SoundSource.NEUTRAL, 8.0F, (float) Mth.nextDouble(sl.random, 0.7, 0.95));
		AbstractArrow rocket = create(sl, Kind.HE);
		if (rocket == null) {
			return false;
		}
		rocket.setBaseDamage(20);
		rocket.setKnockback(5);
		rocket.setSilent(true);
		rocket.setNoGravity(true);
		rocket.setPos(muzzle.x, muzzle.y, muzzle.z);
		rocket.shoot(dir.x, dir.y, dir.z, (float) velocity.length(), 0.0F);
		AamDropSafe.setLaunchDir(rocket, dir);
		BreadMissileVsSafety.alignLookToDir(rocket, dir, true);
		BreadMissileVsSafety.snapOldTransform(rocket);
		if (noGrief) {
			rocket.getPersistentData().putBoolean(com.yourname.radaraddon.radionet.MiluStrikeOps.NBT_NOGRIEF, true);
		}
		lockBallistic(rocket);
		if (!sl.addFreshEntity(rocket)) {
			return false;
		}
		com.yourname.radaraddon.WeaponFlightChunkSupport.pulse(sl, rocket);
		return true;
	}

	/** 绕瞄准轴高斯偏转后再归一化，保证 |v| 不变。 */
	static Vec3 scatterDir(Vec3 dir, RandomSource rng, double sigmaDeg) {
		if (dir == null || rng == null || !(sigmaDeg > 0.0)) {
			return dir == null ? new Vec3(0.0, 0.0, 1.0) : dir;
		}
		Vec3 n = dir.normalize();
		Vec3 helper = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
		Vec3 right = n.cross(helper);
		if (right.lengthSqr() < 1.0E-12) {
			return n;
		}
		right = right.normalize();
		Vec3 up = right.cross(n).normalize();
		double s = Math.toRadians(sigmaDeg);
		Vec3 out = n.add(right.scale(rng.nextGaussian() * s)).add(up.scale(rng.nextGaussian() * s));
		double len = out.length();
		return len < 1.0E-8 ? n : out.scale(1.0 / len);
	}

	/** 锁存出膛速度（已含角散布），第一 tick 不再被原版箭重力改写。 */
	public static void lockBallistic(Entity rocket) {
		if (rocket == null) {
			return;
		}
		rocket.setNoGravity(true);
		Vec3 vel = rocket.getDeltaMovement();
		var data = rocket.getPersistentData();
		data.putBoolean("rkLock", true);
		data.putDouble("Vx", vel.x);
		data.putDouble("Vy", vel.y);
		data.putDouble("Vz", vel.z);
		com.yourname.radaraddon.combat.MunitionFlightBudget.resetLaunch(rocket);
	}

	public static void tickBallistic(Entity rocket) {
		tickBallistic(rocket, false);
	}

	/** {@code suppressGravity}：激光锁住后不再叠 {@link #GRAVITY}，由制导把速度对准光斑。 */
	public static void tickBallistic(Entity rocket, boolean suppressGravity) {
		if (rocket == null) {
			return;
		}
		rocket.setNoGravity(true);
		var data = rocket.getPersistentData();
		data.putDouble("shijian", data.getDouble("shijian") + 1);
		if (!data.getBoolean("rkLock")) {
			Vec3 v = rocket.getDeltaMovement();
			data.putDouble("Vx", v.x);
			data.putDouble("Vy", v.y);
			data.putDouble("Vz", v.z);
			data.putBoolean("rkLock", true);
		}
		if (!suppressGravity) {
			data.putDouble("Vy", data.getDouble("Vy") + GRAVITY);
		}
		Vec3 flown = rocket.getDeltaMovement();
		rocket.setDeltaMovement(new Vec3(data.getDouble("Vx"), data.getDouble("Vy"), data.getDouble("Vz")));
		sweepFuse(rocket, flown);
	}

	/** 尾烟只在客户端画，且不每 tick 新建 RandomSource。 */
	public static void trailFx(LevelAccessor world, Entity rocket, double x, double y, double z) {
		if (world == null || rocket == null || !world.isClientSide()) {
			return;
		}
		if ((rocket.tickCount & 1) != 0) {
			return;
		}
		world.addParticle(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(), x, y, z, 0, 0, 0);
		if ((rocket.tickCount & 3) == 0) {
			var rng = rocket.level().random;
			world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(), x, y, z,
					rng.nextGaussian() * 0.15, rng.nextGaussian() * 0.15, rng.nextGaussian() * 0.15);
		}
	}

	public static boolean expired(Entity rocket) {
		if (rocket == null) {
			return true;
		}
		if (rocket.getPersistentData().getDouble("shijian") >= LIFE_TICKS) {
			return true;
		}
		if (rocket instanceof PortableantimissilemissiletansheEntity) {
			return false;
		}
		com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(rocket);
		return com.yourname.radaraddon.combat.MunitionFlightBudget.overEnvelope(rocket, ENVELOPE_M);
	}

	/** 超寿命或超包线：空中自毁。APS 只 discard。 */
	public static boolean consumeIfSpent(Entity rocket) {
		if (rocket == null || rocket.level().isClientSide() || rocket.isRemoved()) {
			return false;
		}
		if (!expired(rocket)) {
			return false;
		}
		if (rocket instanceof PortableantimissilemissiletansheEntity) {
			rocket.discard();
			return true;
		}
		Vec3 p = rocket.position();
		detonate(rocket, p.x, p.y, p.z);
		return true;
	}

	/**
	 * 高抛落速约 12 格/tick，原版箭 Fluid.NONE 会穿过水面。
	 * 沿本 tick 已飞位移做一次 COLLIDER + 流体 clip；MISS 不再逐步 getCollisionShape。
	 */
	static void sweepFuse(Entity rocket, Vec3 flown) {
		if (rocket == null || rocket.level().isClientSide() || rocket.isRemoved() || !rocket.isAlive()) {
			return;
		}
		if (rocket instanceof PortableantimissilemissiletansheEntity) {
			return;
		}
		if (!(rocket.level() instanceof ServerLevel sl)) {
			return;
		}
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		var data = rocket.getPersistentData();
		if (data.getBoolean(NBT_FUSED)) {
			return;
		}
		if (data.getDouble("shijian") < FUSE_ARM_TICKS) {
			return;
		}
		if (rocket instanceof AbstractArrow arrow && com.yourname.radaraddon.BreadMissileVsSafety.isInGround(arrow)) {
			return;
		}
		Vec3 next = rocket.getDeltaMovement();
		Vec3 here = rocket.position();
		Vec3 traveled = flown != null ? flown : next;
		Vec3 from = here.subtract(traveled);
		int minY = sl.getMinBuildHeight();
		if (here.y < minY + 0.5 || from.y < minY + 0.5) {
			detonate(rocket, here.x, Math.max(minY + 1.0, here.y), here.z);
			return;
		}
		if (clipFuse(sl, rocket, from, here)) {
			return;
		}
		if (fluidAt(sl, here) || rocket.isInWater()) {
			detonate(rocket, here.x, here.y, here.z);
		}
	}

	private static boolean clipFuse(ServerLevel sl, Entity rocket, Vec3 from, Vec3 to) {
		if (from.distanceToSqr(to) < 1.0E-8) {
			return false;
		}
		var hit = sl.clip(new net.minecraft.world.level.ClipContext(
				from, to,
				net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.ANY,
				rocket));
		if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
			return false;
		}
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(rocket, hit)) {
			return false;
		}
		Vec3 p = hit.getLocation();
		detonate(rocket, p.x, p.y, p.z);
		return true;
	}

	private static boolean fluidAt(ServerLevel sl, Vec3 p) {
		BlockPos bp = BlockPos.containing(p);
		if (!sl.hasChunk(bp.getX() >> 4, bp.getZ() >> 4)) {
			return false;
		}
		return !sl.getFluidState(bp).isEmpty();
	}

	private static void detonate(Entity rocket, double x, double y, double z) {
		if (rocket == null || rocket.isRemoved()) {
			return;
		}
		var data = rocket.getPersistentData();
		if (data.getBoolean(NBT_FUSED)) {
			return;
		}
		data.putBoolean(NBT_FUSED, true);
		if (rocket instanceof FarrocketfiretansheEntity) {
			com.yourname.radaraddon.bread.procedures.FarRocketFireExplode.execute(
					rocket.level(), x, y, z, rocket);
		} else if (rocket instanceof FarrocketwptansheEntity) {
			com.yourname.radaraddon.bread.procedures.FarRocketWpExplode.execute(
					rocket.level(), x, y, z, rocket);
		} else {
			com.yourname.radaraddon.bread.procedures.FarRocketexplodeProcedure.execute(
					rocket.level(), x, y, z, rocket);
		}
	}

	/**
	 * 射击计算机弹道：无阻力、每 tick Vy-=0.03、寿命 {@link #LIFE_TICKS}、初速 {@link Kind#speed}。
	 */
	@Nullable
	public static MunitionLoadout probeLoadout(
			Contraption c, PitchOrientedContraptionEntity poce, BlockPos mountPos) {
		if (c == null || poce == null) {
			return null;
		}
		Kind kind = null;
		BlockPos headLocal = null;
		Direction facing = null;
		int tails = 0;
		for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
			StructureBlockInfo info = e.getValue();
			if (info == null || info.state() == null) {
				continue;
			}
			BlockPos local = e.getKey() != null ? e.getKey() : info.pos();
			if (isHead(info.state())) {
				headLocal = local;
				facing = facing(info.state());
				BlockEntity be = c.presentBlockEntities.get(local);
				if (be instanceof FarrocketslauncherheadBlockEntity head) {
					kind = head.loaded();
				}
			}
			if (isTail(info.state())) {
				tails++;
			}
		}
		if (tails <= 0 && kind == null) {
			return null;
		}
		double speed = kind != null ? kind.speed : Kind.GUIDED.speed;
		String name = kind != null ? kind.label : "空膛火箭";
		Vec3 muzzle = poce.position();
		if (headLocal != null && facing != null) {
			try {
				Vec3 localTip = Vec3.atCenterOf(headLocal)
						.add(facing.getStepX() * ALONG, facing.getStepY() * ALONG, facing.getStepZ() * ALONG);
				muzzle = poce.toGlobalVector(localTip, 1.0F);
				if (poce.level() instanceof ServerLevel sl) {
					BlockPos hint = CannonScopeInteract.mountFromPoce(poce);
					muzzle = CannonScopeAttachments.ensureWorldCoords(sl, hint, muzzle);
				}
			} catch (Throwable ignored) {
			}
		}
		String label = String.format("1× %s g=-0.030", name);
		return new MunitionLoadout(
				speed, GRAVITY, 1.0e-6, false, label, true,
				mountPos != null ? mountPos.immutable() : poce.blockPosition(),
				muzzle, LIFE_TICKS);
	}

	@Nullable
	private static AbstractArrow create(ServerLevel sl, Kind kind) {
		return switch (kind) {
			case HE -> new FarrocketexplosiontansheEntity(MianbaosModernwarfareModEntities.FARROCKETEXPLOSIONTANSHE.get(), sl);
			case FIRE -> new FarrocketfiretansheEntity(MianbaosModernwarfareModEntities.FARROCKETFIRETANSHE.get(), sl);
			case WP -> new FarrocketwptansheEntity(MianbaosModernwarfareModEntities.FARROCKETWPTANSHE.get(), sl);
			case CLUSTER -> new FarrocketclustertansheEntity(MianbaosModernwarfareModEntities.FARROCKETCLUSTERTANSHE.get(), sl);
			case GUIDED -> new FarrocketlaserguidedtansheEntity(MianbaosModernwarfareModEntities.FARROCKETLASERGUIDEDTANSHE.get(), sl);
			case APS -> new PortableantimissilemissiletansheEntity(
					MianbaosModernwarfareModEntities.PORTABLEANTIMISSILEMISSILETANSHE.get(), sl);
		};
	}
}
