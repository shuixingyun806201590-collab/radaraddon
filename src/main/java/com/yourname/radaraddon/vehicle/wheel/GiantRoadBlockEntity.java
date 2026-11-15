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
 * GT-1 R1：履带损伤标志由主块按整条的损伤推下来（{@link #trackFlags}：断带 / 主动轮坏 = 不驱动不刹车，甩掉 = 光负重轮，本轮打坏 = 不承重；
 * GT-1 R3 起本轮打坏 = 不驱动、减震压到静载就硬顶（部件方块底托着）），
 * 不存盘（主块头一次识别时重推）。
 */
public class GiantRoadBlockEntity extends WheelBlockEntityBase {
	@Nullable
	private BlockPos sprocket;
	@Nullable
	private Direction front;
	private int checkCd;
	/** GT-1 R1 主块推下来的 {@link TrackDamage#flags}（摘下 = 0；GT-1 R3 起本轮打坏换成不驱动，见 {@link #setGiantFlags}）。 */
	private int giantFlags;
	/**
	 * GT-1 R3：本轮打坏。不再是"不接地"——R3 起负重轮格不进 VS 碰撞，不接地的话一侧 / 一头大片打坏时车身在那边一直沉到悬挂碰地。
	 * 改成不驱动、减震只能压到静载、再压是硬顶（{@link GiantShoe#skid}：静载时圆底 = 部件方块底），同 R3 前方块底贴地托着。
	 */
	private boolean destroyed;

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
		if (master == null) {
			giantFlags = 0;
			destroyed = false;
		}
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

	/**
	 * GT-1 R1 主块推损伤标志（服务端；变了才唤醒船，好让物理马上按新的标志走）。GT-1 R3：本轮打坏（{@link WheelCommand#TRACK_LOST}）
	 * 换成不驱动（{@link WheelCommand#TRACK_NO_DRIVE}）、仍接地，外形换成方块底托着（{@link #destroyed}）。
	 */
	void setGiantFlags(int f) {
		boolean gone = (f & WheelCommand.TRACK_LOST) != 0;
		if (gone) f = (f & ~WheelCommand.TRACK_LOST) | WheelCommand.TRACK_NO_DRIVE;
		if (f == giantFlags && gone == destroyed) return;
		giantFlags = f;
		destroyed = gone;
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

	// ---- GT-1 R2 接地外形 / 越障（用户 11-14「爬坡能力很差」「履带还能穿模，完全没有碰撞」；外形本身在纯类 GiantShoe，离线仿真同一份） ----

	/** 越障高度上限（格）：同 {@link GiantShoe#CLIMB_MAX}。 */
	public static final double CLIMB_MAX = GiantShoe.CLIMB_MAX;

	@Nullable
	private GiantLayout shoeFor;
	private int shoeKey = Integer.MIN_VALUE;
	private GiantShoe shoe = GiantShoe.round(WheelKind.TRACK_GIANT);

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
		if (l == null || d == null || d.state() == TrackDamage.OFF) {
			shoe = GiantShoe.round(kind());
			return;
		}
		int me = -1;
		boolean[] gone = new boolean[l.size()];
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] == GiantKind.ROAD && l.roots[i].equals(worldPosition)) me = i;
			gone[i] = (l.kinds[i] == GiantKind.IDLER || l.kinds[i] == GiantKind.SPROCKET) && d.wheelGone(i);   // 同原式：只问端轮
		}
		shoe = GiantShoe.of(l.kinds, l.along, l.y, gone, me, kind());
	}

	@Override
	protected WheelGround withShoe(WheelGround g) {
		GiantShoe s = current();
		return s.shoe == null ? g : g.withShoe(s.shoe, s.caps);
	}

	@Override
	protected double groundReach() {
		return current().reach;
	}

	@Override
	protected double stepAssistMax(double speedAlong) {
		GiantShoe s = current();
		return speedAlong >= 0.0 ? s.climbFwd : s.climbBack;
	}

	/** 本轮此刻的接地外形：打坏 = 硬底，否则按摆法。 */
	private GiantShoe current() {
		if (destroyed) return SKID;
		refreshShoe();
		return shoe;
	}

	private static final GiantShoe SKID = GiantShoe.skid(WheelKind.TRACK_GIANT);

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
