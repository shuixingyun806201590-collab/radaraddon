package com.yourname.radaraddon.vehicle.tree;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/**
 * TC-1 一棵正在倒的树：一个实体带整棵树的方块快照（不是每格一个下落方块实体）。顶层类。
 * <p>
 * 服务端：{@link TreeFellService#start} 同一 tick 里把树从世界里拿掉、生成本实体（位置 = 支点）。每 tick 按 {@link TreeFallSim} 的角度表走，
 * 用采样格查 {@link TreeWorld#ground} 判落地（只读已加载区块）；落地写同步数据（{@link #LAND_TICK} / {@link #LAND_ANGLE}）、放砸地声；
 * 落地后 {@link #SETTLE_TICKS} tick 结算：原木 / 树叶照原版战利品表掉落（倒的过程中分摊算好、合并成几堆，遵守 doTileDrops），沿倒下的树干放破碎粒子，然后
 * {@code discard}。结算与 discard 在同一 tick，存档里要么还是整棵快照、要么已经是掉落物，不会两份都有。
 * <p>
 * 存档（只新增本实体自己的键）：{@code Palette}（方块状态列表）、{@code Cells}（每格 4 个 int：相对原点格 x / y / z、调色板下标）、
 * {@code Part}（每格类别）、{@code Origin}（原点格）、{@code Pivot}（支点相对原点格）、{@code Dir}（倒向）、{@code Push}（初角速度）、
 * {@code Age}、{@code LandTick}、{@code LandAngle}。区块存档 / 重进世界时接着倒（角度表由同一份输入重新算出）。
 * <p>
 * 客户端：快照随实体生成包发一次（{@link IEntityAdditionalSpawnData}，中途进视距的玩家也拿到当前 {@code Age}）；渲染与特效在
 * {@code client.FallingTreeRenderer} / {@code client.FallingTreeFx}（客户端类不在这里引用：{@link #clientTick} 由客户端初始化挂上）。
 */
public class FallingTreeEntity extends Entity implements IEntityAdditionalSpawnData {
	public static final EntityDataAccessor<Integer> LAND_TICK = SynchedEntityData.defineId(FallingTreeEntity.class, EntityDataSerializers.INT);
	public static final EntityDataAccessor<Float> LAND_ANGLE = SynchedEntityData.defineId(FallingTreeEntity.class, EntityDataSerializers.FLOAT);
	/** 落地后多少 tick 结算掉落。 */
	public static final int SETTLE_TICKS = 30;
	/** 掉落物实体上限（同种物品合并成堆，再多的并进已有的堆）。 */
	public static final int DROP_ENTITIES_MAX = 24;
	/** 结算时沿树干放破碎粒子 / 声音的格数上限。 */
	public static final int BREAK_FX_MAX = 12;
	/** 客户端每 tick 回调（特效），客户端初始化挂上；服务端为 null。 */
	public static Consumer<FallingTreeEntity> clientTick;

	private int[] rel = new int[0];
	private int[] idx = new int[0];
	private BlockState[] palette = new BlockState[0];
	private BlockPos origin = BlockPos.ZERO;
	private double pivotX, pivotY, pivotZ, dirX = 1.0, dirZ, push;
	private int age;
	private TreeFallSim sim;
	private double cullRadius = -1;
	/** 分摊算好的战利品堆（只在内存）、算到第几格。 */
	private List<ItemStack> loot;
	private int lootCursor;
	/** 战利品在倒下后多少 tick 里分摊算完。 */
	public static final int LOOT_TICKS = 20;
	/** 客户端缓存（网格 / 碎片 / 特效状态），客户端类自己管；服务端不用。 */
	public Object clientMesh, clientFx;

	public FallingTreeEntity(EntityType<? extends FallingTreeEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	/** 服务端生成：{@code rel} 每 4 个 int（相对原点格 x, y, z, part），{@code states} 同序。 */
	public static FallingTreeEntity create(Level level, BlockPos origin, int[] rel, BlockState[] states, double px, double py, double pz,
			double dirX, double dirZ, double push) {
		FallingTreeEntity e = new FallingTreeEntity(TreeFallRegistry.FALLING_TREE.get(), level);
		e.origin = origin.immutable();
		e.rel = rel;
		List<BlockState> pal = new ArrayList<>();
		e.idx = new int[states.length];
		for (int i = 0; i < states.length; i++) {
			int k = pal.indexOf(states[i]);
			if (k < 0) {
				k = pal.size();
				pal.add(states[i]);
			}
			e.idx[i] = k;
		}
		e.palette = pal.toArray(new BlockState[0]);
		e.pivotX = px;
		e.pivotY = py;
		e.pivotZ = pz;
		e.dirX = dirX;
		e.dirZ = dirZ;
		e.push = push;
		e.setPos(origin.getX() + px, origin.getY() + py, origin.getZ() + pz);
		return e;
	}

	@Override
	protected void defineSynchedData() {
		this.entityData.define(LAND_TICK, -1);
		this.entityData.define(LAND_ANGLE, 0f);
	}

	public TreeFallSim sim() {
		if (sim == null) sim = new TreeFallSim(rel, pivotX, pivotY, pivotZ, dirX, dirZ, push);
		return sim;
	}

	public int age() { return age; }

	public int landTick() { return entityData.get(LAND_TICK); }

	public float landAngle() { return entityData.get(LAND_ANGLE); }

	public BlockPos origin() { return origin; }

	public int cellCount() { return idx.length; }

	public int relX(int i) { return rel[i * 4]; }

	public int relY(int i) { return rel[i * 4 + 1]; }

	public int relZ(int i) { return rel[i * 4 + 2]; }

	public int part(int i) { return rel[i * 4 + 3]; }

	public BlockState state(int i) { return palette[idx[i]]; }

	public double pivotX() { return pivotX; }

	public double pivotY() { return pivotY; }

	public double pivotZ() { return pivotZ; }

	public double dirX() { return dirX; }

	public double dirZ() { return dirZ; }

	/** 画面角度（带 partialTick）：落地前按角度表（不超过已知落地角），落地后落地角减回弹。 */
	public double renderTheta(float partial) {
		double t = age + partial;
		int land = landTick();
		TreeFallSim s = sim();
		if (land >= 0 && t >= land) return landAngle() - TreeFallSim.bounce(s.omegaAt(land), t - land);
		double th = s.thetaAt(t);
		return land >= 0 ? Math.min(th, landAngle()) : th;
	}

	@Override
	public void tick() {
		super.tick();
		age++;
		if (level().isClientSide) {
			if (clientTick != null) clientTick.accept(this);
			return;
		}
		if (rel.length == 0) {
			discard();
			return;
		}
		TreeFallSim s = sim();
		int land = landTick();
		if (land < 0) {
			long t0 = System.nanoTime();
			double th = s.thetaAt(age), prev = s.thetaAt(age - 1);
			TreeLevel w = new TreeLevel(level(), null);
			boolean top = age >= s.fallTicks();
			if (s.hits(w, origin.getX(), origin.getY(), origin.getZ(), th) || top) {
				double a = top && !s.hits(w, origin.getX(), origin.getY(), origin.getZ(), th) ? th
						: s.landAngle(w, origin.getX(), origin.getY(), origin.getZ(), prev, th);
				entityData.set(LAND_ANGLE, (float) a);
				entityData.set(LAND_TICK, age);
				impactSound(s.omegaAt(age));
			}
			TreeFellService.noteLand(System.nanoTime() - t0);
		} else if (age >= land + SETTLE_TICKS) {
			settle();
		}
		if (!isRemoved() && level() instanceof ServerLevel sl && (loot == null || lootCursor < idx.length)) {
			long t0 = System.nanoTime();
			lootStep(sl, Math.max(1, (idx.length + LOOT_TICKS - 1) / LOOT_TICKS));
			TreeFellService.noteLoot(System.nanoTime() - t0);
		}
		if (age > TreeFallSim.MAX_TICKS + SETTLE_TICKS + 40) settle();  // 兜底：怎么也该结算了
	}

	private void impactSound(double omega) {
		BlockState log = firstLog();
		float vol = (float) Math.min(3.0, 0.8 + 0.08 * cellCount() / 8.0);
		double[] p = landedPoint(0.6);
		level().playSound(null, p[0], p[1], p[2], log.getSoundType().getBreakSound(), SoundSource.BLOCKS, vol, 0.5f);
		level().playSound(null, p[0], p[1], p[2], SoundEvents.GENERIC_BIG_FALL, SoundSource.BLOCKS, vol, 0.6f + (float) Math.min(0.3, omega * 0.05));
		BlockState leaf = firstLeaf();
		if (leaf != null) level().playSound(null, p[0], p[1], p[2], leaf.getSoundType().getBreakSound(), SoundSource.BLOCKS, vol, 0.8f);
	}

	BlockState firstLog() {
		for (int i = 0; i < idx.length; i++) if (part(i) == TreePart.LOG) return state(i);
		return Blocks.OAK_LOG.defaultBlockState();
	}

	BlockState firstLeaf() {
		for (int i = 0; i < idx.length; i++) if (part(i) == TreePart.LEAF) return state(i);
		return null;
	}

	/** 落地后树干上某处（沿树高的比例 f）的世界坐标（以最高一格树干为 1）。 */
	double[] landedPoint(double f) {
		TreeFallSim s = sim();
		int best = 0, top = Integer.MIN_VALUE;
		for (int i = 0; i < idx.length; i++) if (part(i) == TreePart.LOG && relY(i) > top) {
			top = relY(i);
			best = i;
		}
		double th = landTick() >= 0 ? landAngle() : s.thetaAt(age);
		double[] p = s.at(best, th, new double[3]);
		double x = pivotX + (p[0] - pivotX) * f, y = pivotY + (p[1] - pivotY) * f, z = pivotZ + (p[2] - pivotZ) * f;
		return new double[]{origin.getX() + x, origin.getY() + y, origin.getZ() + z};
	}

	/**
	 * 战利品分摊算（性能：原来结算那一 tick 逐格查战利品表，一棵 74 格的树 2.5 ms、几棵同 tick 结算就是 20–50 ms 的尖峰）：倒的过程中每 tick
	 * 算 {@link #LOOT_TICKS} 分之一，结算时只生成掉落物。算好的堆只在内存里（不存档）：存档读回来从头再算——掉落物只在结算那一 tick 生成，
	 * 不会重复。
	 */
	private void lootStep(ServerLevel sl, int max) {
		if (loot == null) {
			loot = new ArrayList<>();
			lootCursor = 0;
		}
		for (int k = 0; k < max && lootCursor < idx.length; k++, lootCursor++) {
			int i = lootCursor;
			BlockPos was = origin.offset(relX(i), relY(i), relZ(i));
			for (ItemStack st : Block.getDrops(state(i), sl, was, null)) merge(loot, st);
		}
	}

	/** 结算：掉落物 + 沿树干的破碎粒子，然后 discard（同一 tick）。 */
	private void settle() {
		if (isRemoved()) return;
		long t0 = System.nanoTime();
		if (!(level() instanceof ServerLevel sl)) {
			discard();
			return;
		}
		TreeFallSim s = sim();
		double th = landTick() >= 0 ? landAngle() : s.thetaAt(age);
		double[] p = new double[3];
		// 破碎粒子 + 声音（原版 levelEvent 2001）：沿树干等距取 BREAK_FX_MAX 格
		int logs = 0;
		for (int i = 0; i < idx.length; i++) if (part(i) == TreePart.LOG) logs++;
		int stride = Math.max(1, logs / BREAK_FX_MAX), seen = 0, done = 0;
		for (int i = 0; i < idx.length && done < BREAK_FX_MAX; i++) {
			if (part(i) != TreePart.LOG || (seen++ % stride) != 0) continue;
			s.at(i, th, p);
			BlockPos bp = BlockPos.containing(origin.getX() + p[0], origin.getY() + p[1], origin.getZ() + p[2]);
			if (!sl.isLoaded(bp)) continue;
			sl.levelEvent(2001, bp, Block.getId(state(i)));
			done++;
		}
		if (sl.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
			lootStep(sl, idx.length);   // 倒的过程中没算完的（刚从存档读回来）这里补完
			List<ItemStack> piles = loot;
			// 每堆落在倒下的树上的一处（沿树干从根到梢等距）
			int n = piles.size();
			for (int k = 0; k < n; k++) {
				double[] at = landedPoint((k + 0.5) / Math.max(1, n));
				BlockPos bp = BlockPos.containing(at[0], at[1], at[2]);
				if (!sl.isLoaded(bp)) at = new double[]{getX(), getY() + 0.5, getZ()};
				ItemEntity it = new ItemEntity(sl, at[0], at[1] + 0.25, at[2], piles.get(k));
				it.setDefaultPickUpDelay();
				sl.addFreshEntity(it);
			}
		}
		TreeFellService.noteSettled(this, System.nanoTime() - t0);
		discard();
	}

	/** 合并成堆：同物品同标签的叠到满堆；堆数到上限后多的并进已有的同种堆（可超满堆，不丢），没有同种堆才再开一堆。 */
	static void merge(List<ItemStack> piles, ItemStack st) {
		if (st.isEmpty()) return;
		int left = st.getCount();
		for (ItemStack p : piles) {
			if (left <= 0) return;
			if (!ItemStack.isSameItemSameTags(p, st)) continue;
			int add = Math.min(Math.max(0, p.getMaxStackSize() - p.getCount()), left);
			p.grow(add);
			left -= add;
		}
		while (left > 0) {
			if (piles.size() >= DROP_ENTITIES_MAX) {
				for (ItemStack p : piles) if (ItemStack.isSameItemSameTags(p, st)) {
					p.grow(left);
					return;
				}
			}
			ItemStack c = st.copy();
			int add = piles.size() >= DROP_ENTITIES_MAX ? left : Math.min(left, st.getMaxStackSize());
			c.setCount(add);
			piles.add(c);
			left -= add;
		}
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		ListTag pal = tag.getList("Palette", Tag.TAG_COMPOUND);
		palette = new BlockState[pal.size()];
		for (int i = 0; i < pal.size(); i++) palette[i] = NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), pal.getCompound(i));
		int[] cells = tag.getIntArray("Cells");
		int[] parts = tag.getIntArray("Part");
		int n = Math.min(cells.length / 4, parts.length);
		rel = new int[n * 4];
		idx = new int[n];
		for (int i = 0; i < n; i++) {
			rel[i * 4] = cells[i * 4];
			rel[i * 4 + 1] = cells[i * 4 + 1];
			rel[i * 4 + 2] = cells[i * 4 + 2];
			rel[i * 4 + 3] = parts[i];
			idx[i] = Math.max(0, Math.min(palette.length - 1, cells[i * 4 + 3]));
		}
		int[] o = tag.getIntArray("Origin");
		if (o.length == 3) origin = new BlockPos(o[0], o[1], o[2]);
		pivotX = tag.getDouble("PivotX");
		pivotY = tag.getDouble("PivotY");
		pivotZ = tag.getDouble("PivotZ");
		dirX = tag.getDouble("DirX");
		dirZ = tag.getDouble("DirZ");
		push = tag.getDouble("Push");
		age = tag.getInt("Age");
		entityData.set(LAND_TICK, tag.contains("LandTick") ? tag.getInt("LandTick") : -1);
		entityData.set(LAND_ANGLE, tag.getFloat("LandAngle"));
		sim = null;
		cullRadius = -1;
		loot = null;
		if (palette.length == 0) rel = new int[0];
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		ListTag pal = new ListTag();
		for (BlockState st : palette) pal.add(NbtUtils.writeBlockState(st));
		tag.put("Palette", pal);
		int n = idx.length;
		int[] cells = new int[n * 4], parts = new int[n];
		for (int i = 0; i < n; i++) {
			cells[i * 4] = rel[i * 4];
			cells[i * 4 + 1] = rel[i * 4 + 1];
			cells[i * 4 + 2] = rel[i * 4 + 2];
			cells[i * 4 + 3] = idx[i];
			parts[i] = rel[i * 4 + 3];
		}
		tag.putIntArray("Cells", cells);
		tag.putIntArray("Part", parts);
		tag.putIntArray("Origin", new int[]{origin.getX(), origin.getY(), origin.getZ()});
		tag.putDouble("PivotX", pivotX);
		tag.putDouble("PivotY", pivotY);
		tag.putDouble("PivotZ", pivotZ);
		tag.putDouble("DirX", dirX);
		tag.putDouble("DirZ", dirZ);
		tag.putDouble("Push", push);
		tag.putInt("Age", age);
		tag.putInt("LandTick", landTick());
		tag.putFloat("LandAngle", landAngle());
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf buf) {
		buf.writeVarInt(palette.length);
		for (BlockState st : palette) buf.writeVarInt(Block.getId(st));
		buf.writeVarInt(idx.length);
		for (int i = 0; i < idx.length; i++) {
			buf.writeVarInt(rel[i * 4]);
			buf.writeVarInt(rel[i * 4 + 1]);
			buf.writeVarInt(rel[i * 4 + 2]);
			buf.writeByte(rel[i * 4 + 3]);
			buf.writeVarInt(idx[i]);
		}
		buf.writeBlockPos(origin);
		buf.writeDouble(pivotX);
		buf.writeDouble(pivotY);
		buf.writeDouble(pivotZ);
		buf.writeDouble(dirX);
		buf.writeDouble(dirZ);
		buf.writeDouble(push);
		buf.writeVarInt(age);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf buf) {
		int np = buf.readVarInt();
		palette = new BlockState[np];
		for (int i = 0; i < np; i++) palette[i] = Block.stateById(buf.readVarInt());
		int n = buf.readVarInt();
		rel = new int[n * 4];
		idx = new int[n];
		for (int i = 0; i < n; i++) {
			rel[i * 4] = buf.readVarInt();
			rel[i * 4 + 1] = buf.readVarInt();
			rel[i * 4 + 2] = buf.readVarInt();
			rel[i * 4 + 3] = buf.readByte();
			idx[i] = Math.max(0, Math.min(np - 1, buf.readVarInt()));
		}
		origin = buf.readBlockPos();
		pivotX = buf.readDouble();
		pivotY = buf.readDouble();
		pivotZ = buf.readDouble();
		dirX = buf.readDouble();
		dirZ = buf.readDouble();
		push = buf.readDouble();
		age = buf.readVarInt();
		sim = null;
		cullRadius = -1;
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	/** 整棵树（立着到躺下）可能扫到的范围：支点为心、半径 = 最远一格离支点的距离。 */
	@Override
	public AABB getBoundingBoxForCulling() {
		double r = cullRadius;
		if (r > 0) return new AABB(getX() - r, getY() - 2.0, getZ() - r, getX() + r, getY() + r, getZ() + r);
		r = 2.0;
		for (int i = 0; i < idx.length; i++) {
			double dx = rel[i * 4] + 0.5 - pivotX, dy = rel[i * 4 + 1] + 0.5 - pivotY, dz = rel[i * 4 + 2] + 0.5 - pivotZ;
			r = Math.max(r, Math.sqrt(dx * dx + dy * dy + dz * dz) + 1.0);
		}
		if (idx.length > 0) cullRadius = r;
		return new AABB(getX() - r, getY() - 2.0, getZ() - r, getX() + r, getY() + r, getZ() + r);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d2) {
		double r = 160.0 * getViewScale();
		return d2 < r * r;
	}

	@Override
	public boolean isPickable() { return false; }

	@Override
	public boolean isPushable() { return false; }

	@Override
	public boolean isAttackable() { return false; }
}
