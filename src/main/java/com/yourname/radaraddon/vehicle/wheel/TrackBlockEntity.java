package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * TR-1 履带方块实体（新 ID {@code radaraddon:track}，轻 / 重共用）。顶层类。
 * <p>
 * 每格是一只轮子（{@link WheelBlockEntityBase}：挂点、地形条带、悬挂、驱动都按格算），区别：
 * <ul>
 *   <li>Create 动能沿排传：覆盖 {@link #addPropagationLocations} / {@link #propagateRotationTo}，前后相连的履带格转速比 1
 *       （同轴同向，像 Create 链条传动），一根轴带整条履带；</li>
 *   <li>挂点 / 驱动符号同汽车轮胎（{@link CarTireMount}，直驱在主动轮 {@link WheelKind#driveRadius}）；</li>
 *   <li>红石：顶面或内侧面 = 刹车；不收、不转向（两侧转速差转弯）。</li>
 * </ul>
 * 画面：整排履带板用排尾那一格的行驶距离（{@link #renderDistance}），相邻格下段同相；格的种类（中间 / 车头诱导轮 / 车尾主动轮）看方块状态 front / back。
 */
public class TrackBlockEntity extends WheelBlockEntityBase implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final WheelKind kind;
	@Nullable
	private BlockPos leaderPos;
	private long leaderCheck = Long.MIN_VALUE;

	public TrackBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TRACK_BE.get(), pos, state);
		this.kind = state.getBlock() instanceof TrackBlock track ? track.kind() : WheelKind.TRACK_LIGHT;
	}

	@Override
	public WheelKind kind() {
		return kind;
	}

	/** 履带在车的右侧（渲染：左侧模型绕 Y 转 180°）。 */
	public boolean rightSide() {
		BlockState s = getBlockState();
		return !s.hasProperty(CarTireBlock.SIDE) || s.getValue(CarTireBlock.SIDE) == TireSide.RIGHT;
	}

	@Override
	protected WheelVec anchorShip(WheelKind kind, WheelVec forward) {
		Direction out = CarTireBlock.outboard(getBlockState());
		return CarTireMount.anchor(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
				new WheelVec(out.getStepX(), 0, out.getStepZ()), kind);
	}

	@Override
	protected double driveSign() {
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		Direction axisPositive = Direction.get(Direction.AxisDirection.POSITIVE, f.getClockWise().getAxis());
		return CarTireMount.driveSign(new WheelVec(axisPositive.getStepX(), 0, axisPositive.getStepZ()),
				new WheelVec(f.getStepX(), 0, f.getStepZ()));
	}

	/** 顶面或内侧面 = 刹车；不收、不转向。 */
	@Override
	protected void postControls(WheelControlBus bus, long key, long gameTime, Direction facing) {
		int brake = Math.max(signal(Direction.UP), signal(CarTireBlock.inboard(getBlockState())));
		bus.post(key, gameTime, 0, brake, 0, 0);
	}

	@Override
	protected String facesKey() {
		return "radaraddon.track.goggle.faces";
	}

	// ---- Create 动能沿排传播 ----

	/** Create 默认已列出 6 个相邻格（前 / 后一格就在里面）；这里只在缺的时候补上，不重复（传动比由 {@link #propagateRotationTo} 给）。 */
	@Override
	public List<BlockPos> addPropagationLocations(IRotate block, BlockState state, List<BlockPos> neighbours) {
		List<BlockPos> list = super.addPropagationLocations(block, state, neighbours);
		if (state.getBlock() instanceof TrackBlock) {
			Direction f = state.getValue(TrackBlock.FACING);
			BlockPos front = worldPosition.relative(f), back = worldPosition.relative(f.getOpposite());
			if (state.getValue(TrackBlock.FRONT) && !list.contains(front)) list.add(front);
			if (state.getValue(TrackBlock.BACK) && !list.contains(back)) list.add(back);
		}
		return list;
	}

	@Override
	public float propagateRotationTo(KineticBlockEntity target, BlockState stateFrom, BlockState stateTo, BlockPos diff,
			boolean connectedViaAxes, boolean connectedViaCogs) {
		if (TrackBlock.rowNeighbours(stateFrom, stateTo, diff)) return 1.0f;
		return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
	}

	@Override
	public boolean isCustomConnection(KineticBlockEntity other, BlockState state, BlockState otherState) {
		return TrackBlock.rowNeighbours(state, otherState, other.getBlockPos().subtract(worldPosition))
				|| super.isCustomConnection(other, state, otherState);
	}

	// ---- 客户端：整排同相 ----

	/** 渲染用：行驶距离 m（排尾那一格的；整排履带板同相）。 */
	public double renderDistance(float partial) {
		TrackBlockEntity lead = leader();
		return lead.renderSpin(partial) * lead.kind().radius;
	}

	private TrackBlockEntity leader() {
		if (level == null) return this;
		long now = level.getGameTime();
		if (leaderPos == null || now - leaderCheck >= 20 || now < leaderCheck) {
			leaderCheck = now;
			leaderPos = findLeader();
		}
		BlockEntity be = level.getBlockEntity(leaderPos);
		return be instanceof TrackBlockEntity t ? t : this;
	}

	/** 沿 back 一路走到排尾（最多 64 格）。 */
	private BlockPos findLeader() {
		BlockPos p = worldPosition;
		BlockState s = getBlockState();
		for (int i = 0; i < 64 && s.getBlock() instanceof TrackBlock && s.getValue(TrackBlock.BACK); i++) {
			BlockPos q = p.relative(s.getValue(TrackBlock.FACING).getOpposite());
			BlockState t = level.getBlockState(q);
			if (!(t.getBlock() instanceof TrackBlock)) break;
			p = q;
			s = t;
		}
		return p;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// 无关键帧动画：骨骼由渲染器按实时状态驱动
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	/** 渲染剔除框：履带在本格下方最多 0.65 格，诱导轮 / 主动轮外包的履带伸出前后最多 0.7 格。 */
	@Override
	public AABB getRenderBoundingBox() {
		BlockPos p = getBlockPos();
		return new AABB(p.getX() - 1, p.getY() - 1, p.getZ() - 1, p.getX() + 2, p.getY() + 2, p.getZ() + 2);
	}
}
