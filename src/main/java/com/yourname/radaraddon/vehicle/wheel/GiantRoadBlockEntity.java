package com.yourname.radaraddon.vehicle.wheel;

import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * GT-1 巨型负重轮（根格）：一个物理车轮（{@link WheelKind#TRACK_GIANT}，履带类：两侧转速差转弯、侧向抓地 0.6、变速箱牵引），
 * 挂点在部件中心（4 格宽中线、2 格长中点），地形条带两侧各采到 1.9 格（履带板 62 px 宽）。成形后（主动轮主块 {@link GiantSprocketBlockEntity}
 * 挂上）驱动转速取主块、车头朝诱导轮；没成形 = 只承重不驱动。不接 Create 网络（应力由主块汇总上报）。
 * GT-1 R1：履带损伤标志由主块按整条的损伤推下来（{@link #trackFlags}：断带 / 主动轮坏 = 不驱动不刹车，甩掉 = 光负重轮，本轮打坏 = 不承重），
 * 不存盘（主块头一次识别时重推）。
 */
public class GiantRoadBlockEntity extends WheelBlockEntityBase {
	@Nullable
	private BlockPos sprocket;
	@Nullable
	private Direction front;
	private int checkCd;
	/** GT-1 R1 主块推下来的 {@link TrackDamage#flags}（摘下 = 0）。 */
	private int giantFlags;

	public GiantRoadBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public WheelKind kind() {
		return WheelKind.TRACK_GIANT;
	}

	@Nullable
	public BlockPos sprocketPos() {
		return sprocket;
	}

	/** 主块挂上 / 摘下（服务端）。 */
	void assign(@Nullable BlockPos master, @Nullable Direction front) {
		if (Objects.equals(master, sprocket) && front == this.front) return;
		sprocket = master == null ? null : master.immutable();
		this.front = front;
		if (master == null) giantFlags = 0;
		sendData();
		setChanged();
	}

	@Nullable
	public GiantSprocketBlockEntity sprocketBe() {
		if (sprocket == null || level == null || !level.isLoaded(sprocket)) return null;
		return level.getBlockEntity(sprocket) instanceof GiantSprocketBlockEntity sp ? sp : null;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null || level.isClientSide || sprocket == null || --checkCd > 0) return;
		checkCd = 40;
		GiantSprocketBlockEntity sp = sprocketBe();
		GiantLayout l = sp == null ? null : sp.layout();
		if (l == null || !l.contains(worldPosition)) assign(null, null);   // 主块没了 / 这条履带不再算本轮
	}

	/** GT-1 R1 主块推损伤标志（服务端；变了才唤醒船，好让物理马上按新的标志走）。 */
	void setGiantFlags(int f) {
		if (f == giantFlags) return;
		giantFlags = f;
		long ship = boundShipId();
		if (ship > 0) com.yourname.radaraddon.vs2.VsPhysics.wakeById(ship);
	}

	@Override
	protected int trackFlags() {
		return giantFlags;
	}

	@Override
	protected double driveRpm() {
		GiantSprocketBlockEntity sp = sprocketBe();
		if (sp == null || front == null || sp.isOverStressed()) return 0.0;
		return sp.getSpeed();
	}

	@Override
	protected Direction wheelFacing(BlockState state) {
		return front != null ? front : super.wheelFacing(state);
	}

	/** 挂点 = 部件中心（世界 / 船坞坐标）：横向 4 格中线、沿履带 2 格中点、高度 = 根格底 + {@link WheelKind#anchorY}。 */
	@Override
	protected WheelVec anchorShip(WheelKind kind, WheelVec forward) {
		BlockState s = getBlockState();
		Direction f = s.getValue(GiantParts.FACING);
		BlockPos far = worldPosition.relative(f, GiantKind.ROAD.along - 1).relative(GiantParts.lateral(f), GiantKind.WIDTH - 1);
		double cx = (Math.min(worldPosition.getX(), far.getX()) + Math.max(worldPosition.getX(), far.getX()) + 1) / 2.0;
		double cz = (Math.min(worldPosition.getZ(), far.getZ()) + Math.max(worldPosition.getZ(), far.getZ()) + 1) / 2.0;
		return new WheelVec(cx, worldPosition.getY() + kind.anchorY, cz);
	}

	@Override
	protected double sampleHalfWidth() {
		return 1.9;
	}

	// ---- GT-1 R2 接地外形 / 越障（用户 11-14「爬坡能力很差」「履带还能穿模，完全没有碰撞」） ----
	// 原来每只负重轮只是一个半径 1 格的圆：诱导轮 / 主动轮不进物理，车头一碰台阶 / 树叶就是竖直的墙、顶不上去，前头的轮子直接插进去。
	// 照普通履带（TrackPose.shoe）：最前那只负重轮的接地外形连上诱导轮圆、最后那只连上主动轮圆（中间按圆心 / 半径线性插值 = 履带前后斜段），
	// 中间的负重轮是 ±0.5 m 两个圆的平段；端轮圆只能压到静载（再压是硬顶：车身被抬上去 / 墙变成碾压候选）。越障高度按端轮离地。

	/** 端轮离负重轮中心最远多少 m 还连进外形（再远的摆法不连：地形条带太长）。 */
	private static final double SHOE_REACH_MAX = 6.0;
	/** 中间负重轮平段半长 m。 */
	private static final double SHOE_FLAT = 0.5;
	/** 越障高度上限（格）：端轮中心离地 × {@link TrackPose#CLIMB_GAIN}。 */
	public static final double CLIMB_MAX = 2.5;

	@Nullable
	private GiantLayout shoeFor;
	private int shoeKey = Integer.MIN_VALUE;
	@Nullable
	private double[] shoe, shoeCaps;
	private double shoeReach = WheelKind.TRACK_GIANT.radius, climbFwd = WheelTuning.STEP_ASSIST_MAX, climbBack = WheelTuning.STEP_ASSIST_MAX;

	/** 按主块的摆法 / 损伤重算（没变就不算）：甩掉履带 / 没成形 = 圆轮；端轮打坏 = 那头不连。 */
	private void refreshShoe() {
		GiantSprocketBlockEntity sp = sprocketBe();
		GiantLayout l = sp == null ? null : sp.layout();
		GiantDamage d = sp == null ? null : sp.damage();
		int key = 0;
		if (l != null && d != null) {
			key = d.state() * 4;
			for (int i = 0; i < l.size(); i++) {
				if (l.kinds[i] == GiantKind.IDLER && d.wheelGone(i)) key |= 1;
				if (l.kinds[i] == GiantKind.SPROCKET && d.wheelGone(i)) key |= 2;
			}
		}
		if (l == shoeFor && key == shoeKey) return;
		shoeFor = l;
		shoeKey = key;
		shoe = shoeCaps = null;
		shoeReach = kind().radius;
		climbFwd = climbBack = WheelTuning.STEP_ASSIST_MAX;
		if (l == null || d == null || d.state() == TrackDamage.OFF) return;
		int me = -1;
		for (int i = 0; i < l.size(); i++) if (l.kinds[i] == GiantKind.ROAD && l.roots[i].equals(worldPosition)) me = i;
		if (me < 0) return;
		boolean first = true, last = true;
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] != GiantKind.ROAD || i == me) continue;
			if (l.along[i] < l.along[me]) first = false;
			if (l.along[i] > l.along[me]) last = false;
		}
		WheelKind k = kind();
		double cz = (l.along[me] + GiantKind.ROAD.along / 2.0) * 16.0, cy = (l.y[me] + GiantKind.ROAD.up / 2.0) * 16.0;
		double sc = k.sag * k.travel, r = k.radius;
		double[] idler = null, spr = null;   // {s, y, r} m，相对本轮中心；s 正 = 车头（朝诱导轮 = 画面 −z）
		for (int i = 0; i < l.size(); i++) {
			GiantKind ki = l.kinds[i];
			if ((ki != GiantKind.IDLER && ki != GiantKind.SPROCKET) || d.wheelGone(i)) continue;
			double ez = (l.along[i] + ki.along / 2.0) * 16.0, ey = (l.y[i] + ki.up / 2.0) * 16.0;
			double[] c = {(cz - ez) / 16.0, (ey - cy) / 16.0, (ki.beltR() + GiantGeom.T / 2.0) / 16.0};
			if (Math.abs(c[0]) + c[2] > SHOE_REACH_MAX) continue;
			if (ki == GiantKind.IDLER) idler = c;
			else spr = c;
		}
		java.util.List<double[]> cs = new java.util.ArrayList<>();   // {s, y, r, cap}
		if (last && spr != null) cs.add(new double[]{spr[0], spr[1], spr[2], sc});
		if (first || last) {
			if (!last || spr == null) cs.add(new double[]{-SHOE_FLAT, 0.0, r, k.travel});
			cs.add(new double[]{0.0, 0.0, r, k.travel});
			if (!first || idler == null) cs.add(new double[]{SHOE_FLAT, 0.0, r, k.travel});
		} else {
			cs.add(new double[]{-SHOE_FLAT, 0.0, r, k.travel});
			cs.add(new double[]{SHOE_FLAT, 0.0, r, k.travel});
		}
		if (first && idler != null) cs.add(new double[]{idler[0], idler[1], idler[2], sc});
		shoe = new double[cs.size() * 3];
		shoeCaps = new double[cs.size()];
		for (int j = 0; j < cs.size(); j++) {
			double[] c = cs.get(j);
			shoe[3 * j] = c[0];
			shoe[3 * j + 1] = c[1];
			shoe[3 * j + 2] = c[2];
			shoeCaps[j] = c[3];
			shoeReach = Math.max(shoeReach, Math.abs(c[0]) + c[2]);
		}
		// 越障高度：整条都按诱导轮（前进）/ 主动轮（倒车）中心离负重轮底多高（同 TrackPose.climbBlocks）
		double bottom = cy - r * 16.0;
		for (int i = 0; i < l.size(); i++) {
			GiantKind ki = l.kinds[i];
			if ((ki != GiantKind.IDLER && ki != GiantKind.SPROCKET) || d.wheelGone(i)) continue;
			double h = ((l.y[i] + ki.up / 2.0) * 16.0 - bottom) / 16.0;
			double climb = Math.max(WheelTuning.STEP_ASSIST_MAX, Math.min(CLIMB_MAX, TrackPose.CLIMB_GAIN * h));
			if (ki == GiantKind.IDLER) climbFwd = climb;
			else climbBack = climb;
		}
	}

	@Override
	protected WheelGround withShoe(WheelGround g) {
		refreshShoe();
		return shoe == null ? g : g.withShoe(shoe, shoeCaps);
	}

	@Override
	protected double groundReach() {
		refreshShoe();
		return shoeReach;
	}

	@Override
	protected double stepAssistMax(double speedAlong) {
		refreshShoe();
		return speedAlong >= 0.0 ? climbFwd : climbBack;
	}

	/**
	 * 客户端画面：减震压缩 m（没接地 / 不在船上 = 按静载画，不然地上放着的部件会垂到方块底下）。GT-1 R2（用户 11-14「悬挂动画帧数很低」）：
	 * 原来直接用同步来的 visComp（只在收到同步包那一 tick 跳一下）→ 改用基类客户端平滑 + 帧间插值的 {@link #renderCompression}（同普通车轮）。
	 */
	public double compNow(float partial) {
		return visContact ? renderCompression(partial) : GiantGeom.STATIC_COMP;
	}

	public double rollNow() {
		return visRoll;
	}

	@Override
	public AABB getRenderBoundingBox() {
		return new AABB(worldPosition).inflate(3.0);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		if (sprocket != null) tag.putLong("GiantSprocket", sprocket.asLong());
		if (front != null) tag.putByte("GiantFront", (byte) front.get2DDataValue());
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		sprocket = tag.contains("GiantSprocket") ? BlockPos.of(tag.getLong("GiantSprocket")) : null;
		front = tag.contains("GiantFront") ? Direction.from2DDataValue(tag.getByte("GiantFront")) : null;
	}
}
