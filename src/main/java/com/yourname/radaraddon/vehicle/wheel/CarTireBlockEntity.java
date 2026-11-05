package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * CT-1 汽车轮胎方块实体（新 ID {@code radaraddon:car_tire}，三种尺寸共用）。顶层类。
 * <p>
 * 物理与控制同 {@link WheelBlockEntityBase}，区别只有三处：挂点在外侧轮心上方（{@link CarTireMount#anchor}）；
 * Create 转速按真实滚动方向折成目标地速（{@link CarTireMount#driveSign}，直驱）；红石后面 = 刹车、前面 = 往本侧转
 * （两侧面被传动杆和轮胎占了）。外观：静态机壳是方块模型，活动件（托架、弹簧、转向立柱、轮子）是 GeckoLib，
 * 加 Create 原版半截轴，见 {@code client.CarTireRenderer}。
 */
public class CarTireBlockEntity extends WheelBlockEntityBase implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final WheelKind kind;

	public CarTireBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.CAR_TIRE_BE.get(), pos, state);
		this.kind = state.getBlock() instanceof CarTireBlock tire ? tire.kind() : WheelKind.TIRE_MEDIUM;
	}

	@Override
	public WheelKind kind() {
		return kind;
	}

	/** TU-1 数值框"高度"：轮子整组下移 px（0..50，物理 extension 与画面同一个数）。 */
	public double dropPx() {
		return tune().dropPx(kind);
	}

	/** 支柱再往下伸多少 m：TU-1 下移（汽车胎原来没有加长，基类 = 0）。 */
	@Override
	protected double extensionNow() {
		return super.extensionNow() + dropPx() / 16.0;
	}

	/** TU-1 调校数值框：顶面、前后面正中（外侧是轮子、内侧是传动轴）；只拿扳手时出框（顶面要放车体方块，空手 / 拿方块右键照常）。 */
	@Override
	protected ValueBoxTransform tuneSlot() {
		return new CenteredSideValueBoxTransform((state, dir) -> dir == Direction.UP
				|| state.getBlock() instanceof CarTireBlock && dir.getAxis().isHorizontal()
						&& dir != CarTireBlock.outboard(state) && dir != CarTireBlock.inboard(state));
	}

	/** 轮胎在车的右侧（渲染：左侧模型绕 Y 转 180°）。 */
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
		BlockState s = getBlockState();
		Direction f = s.getValue(CarTireBlock.FACING);
		Direction axisPositive = Direction.get(Direction.AxisDirection.POSITIVE, f.getClockWise().getAxis());
		return CarTireMount.driveSign(new WheelVec(axisPositive.getStepX(), 0, axisPositive.getStepZ()),
				new WheelVec(f.getStepX(), 0, f.getStepZ()));
	}

	/** 后面 = 刹车；前面 = 往本侧转（左侧轮胎 → 左转，右侧 → 右转）；不收放。 */
	@Override
	protected void postControls(WheelControlBus bus, long key, long gameTime, Direction facing) {
		int turn = signal(facing);
		boolean right = rightSide();
		bus.post(key, gameTime, 0, signal(facing.getOpposite()), right ? 0 : turn, right ? turn : 0);
	}

	@Override
	protected String facesKey() {
		return "radaraddon.car_tire.goggle.faces";
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// 无关键帧动画：骨骼由渲染器按实时状态驱动
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	/** 渲染剔除框：轮胎在外侧 1.6 格内、上下前后各 1.5 格。 */
	@Override
	public AABB getRenderBoundingBox() {
		BlockPos p = getBlockPos();
		return new AABB(p.getX() - 2, p.getY() - 2, p.getZ() - 2, p.getX() + 3, p.getY() + 3, p.getZ() + 3);
	}
}
