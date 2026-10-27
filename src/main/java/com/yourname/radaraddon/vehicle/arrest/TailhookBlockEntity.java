package com.yourname.radaraddon.vehicle.arrest;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.CatapultHookIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 尾钩方块实体（AG-1，新 ID {@code radaraddon:tailhook}）。顶层类。
 * <p>
 * 服务端每 tick：把尾钩（铰点 / 朝后 / 朝下 / 臂长 / 放下与否）放进飞机的车轮 inducer（{@link VsWheelInducer#putHook}，没有车轮的飞机也挂），
 * 读回物理线程的臂角、钩住与否、事件（BOLTER 提示飞行员；CLEAR = 阻拦机判定脱钩、钢索掉出 → 自动收钩：HUD 手柄由 inducer 清掉，
 * 红石放下在这里锁住直到红石断开一次），同步给客户端画钩臂与 HUD。钩住、放下、收回途中飞机保持唤醒；物理线程不推进时
 * （飞机被冻结）收钩动画由主线程按液压速度接着走。
 * 新 NBT：{@code HookArm}（臂长 m）；其余为客户端同步字段。
 */
public class TailhookBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
	private static final double PILOT_RADIUS = 32.0;
	/** 物理线程这么久没更新臂角就算停了（飞机被冻结 / 静态），收钩动画由主线程接着走。 */
	private static final long PHYS_STALE_NANOS = 300_000_000L;

	private int armLen = ArrestTuning.DEFAULT_ARM;
	// ---- 服务端 ----
	@Nullable
	private VsWheelInducer bound;
	private float sentTheta = -1;
	/** 自动收钩后红石仍是高电平：锁住不放下，红石断开一次再接通才放下。 */
	private boolean redstoneHeldUp;
	// ---- 同步 ----
	private boolean lowered, engaged;
	private float theta, tipHeight = Float.NaN;
	private String lastEvent = "";
	private long eventTick;
	// ---- 客户端插值 ----
	private float dispTheta, prevTheta;

	public TailhookBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TAILHOOK_BE.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

	public Direction facing() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof TailhookBlock ? st.getValue(TailhookBlock.FACING) : Direction.NORTH;
	}

	public int armLen() { return armLen; }

	/** 飞机船坞系的铰点 / 朝后 / 朝下（服务端物理与客户端画面同一套，{@link TailhookGeom}）。 */
	public WheelVec pivotShip() {
		Direction f = facing();
		return TailhookGeom.pivot(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), new WheelVec(f.getStepX(), 0, f.getStepZ()));
	}

	public WheelVec aftShip() {
		Direction f = facing();
		return new WheelVec(-f.getStepX(), 0, -f.getStepZ());
	}

	public static WheelVec downShip() { return new WheelVec(0, -1, 0); }

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			prevTheta = dispTheta;
			dispTheta += (theta - dispTheta) * 0.6f;
			TailhookClientIndex.add(this);
			return;
		}
		if (!VsPhysics.isLiveLevel(level)) return;
		Object ship = VsPhysics.shipAt(level, worldPosition);
		boolean signal = level.hasNeighborSignal(worldPosition);
		if (!signal) redstoneHeldUp = false;
		if (ship == null) {
			unbind();
			syncIf(signal, signal ? (float) Math.toRadians(ArrestTuning.HOOK_MAX_DEG) : 0f, false, Float.NaN);
			return;
		}
		VsWheelInducer ind = VsPhysics.wheelController(ship);
		if (ind == null) return;
		if (ind != bound) unbind();
		bound = ind;
		long key = worldPosition.asLong();
		boolean low = (signal && !redstoneHeldUp) || ind.hudHookDown();
		ind.putHook(new TailhookSpec(key, pivotShip(), aftShip(), downShip(), armLen, low, CatapultHookIndex.worldKey(level)));
		double[] st = ind.hookState(key);
		boolean eng = st != null && st[2] > 0;
		boolean fresh = st != null && st.length > 3 && System.nanoTime() - (long) st[3] < PHYS_STALE_NANOS;
		// 物理线程停了：收钩照液压速度走（放下不动——没有物理就不知道甲板在哪，免得钩子穿进甲板）
		float th = fresh ? (float) st[0] : low ? theta : Math.max(0f, theta - (float) (ArrestTuning.HOOK_RETRACT_RATE / 20.0));
		float tipH = st == null ? Float.NaN : (float) st[1];
		String ev = ind.pollHookEvent(key);
		if (ev != null) {
			lastEvent = ev;
			eventTick = level.getGameTime();
			if (ev.startsWith("BOLTER")) notifyPilot(boltMessage(ev));
			if ("CLEAR".equals(ev)) {
				if (signal) redstoneHeldUp = true;
				notifyPilot(Component.translatable("radaraddon.arrest.clear"));
			}
			sentTheta = -1;
		}
		if (eng || low || th > 1e-3f) VsPhysics.wake(ship);
		syncIf(low, th, eng, tipH);
	}

	private void syncIf(boolean low, float th, boolean eng, float tipH) {
		boolean changed = low != lowered || eng != engaged || Math.abs(th - sentTheta) > 0.02f;
		lowered = low;
		engaged = eng;
		theta = th;
		tipHeight = tipH;
		if (!changed) return;
		sentTheta = th;
		sendData();
	}

	private static Component boltMessage(String ev) {
		String reason = ev.length() > 7 ? ev.substring(7).toLowerCase(Locale.ROOT) : "";
		return Component.translatable("radaraddon.arrest.bolter",
				Component.translatable("radaraddon.arrest.reason." + (reason.isEmpty() ? "high" : reason)));
	}

	private void notifyPilot(Component msg) {
		Vec3 c = Vec3.atCenterOf(worldPosition);
		Object ship = VsPhysics.shipAt(level, worldPosition);
		if (ship != null) {
			Vec3 w = VsPhysics.pointToWorld(ship, c, false);
			if (w != null) c = w;
		}
		for (Player p : level.players()) {
			if (p.distanceToSqr(c) <= PILOT_RADIUS * PILOT_RADIUS) p.displayClientMessage(msg, true);
		}
	}

	public void cycleArm(Player player) {
		armLen = armLen >= ArrestTuning.MAX_ARM ? ArrestTuning.MIN_ARM : armLen + 1;
		setChanged();
		sentTheta = -1;
		sendData();
		player.displayClientMessage(Component.translatable("radaraddon.arrest.arm_set", armLen, fmt(reach())), true);
	}

	/** 放下到最大角时钩尖在机腹（铰座安装面 = 方块顶面）下多深 m（铰座 + 臂垂直分量 + 钩头）。 */
	public double reach() {
		double m = Math.toRadians(ArrestTuning.HOOK_MAX_DEG);
		return (1.0 - ArrestTuning.PIVOT_Y) + (armLen + ArrestTuning.HEAD_EXT) * Math.sin(m) + ArrestTuning.HEAD_DROP * Math.cos(m);
	}

	private void unbind() {
		if (bound != null) bound.removeHook(worldPosition.asLong());
		bound = null;
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("HookArm", armLen);
		if (!clientPacket) return;
		tag.putBoolean("Lowered", lowered);
		tag.putBoolean("Engaged", engaged);
		tag.putFloat("Theta", theta);
		tag.putFloat("TipHeight", tipHeight);
		tag.putString("LastEvent", lastEvent);
		tag.putLong("EventTick", eventTick);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		armLen = tag.contains("HookArm") ? Math.max(ArrestTuning.MIN_ARM, Math.min(ArrestTuning.MAX_ARM, tag.getInt("HookArm"))) : ArrestTuning.DEFAULT_ARM;
		if (!clientPacket) return;
		lowered = tag.getBoolean("Lowered");
		engaged = tag.getBoolean("Engaged");
		theta = tag.getFloat("Theta");
		tipHeight = tag.getFloat("TipHeight");
		lastEvent = tag.getString("LastEvent");
		eventTick = tag.getLong("EventTick");
	}

	// ---- 客户端 ----

	public boolean lowered() { return lowered; }
	public boolean engaged() { return engaged; }
	public String lastEvent() { return lastEvent; }
	public long eventTick() { return eventTick; }

	/** 渲染用：臂角 rad（插值）。 */
	public double renderTheta(float partial) { return prevTheta + (dispTheta - prevTheta) * partial; }

	/** 渲染用：钩尖（飞机船坞坐标）。 */
	public WheelVec renderTip(float partial) {
		return TailhookGeom.tip(pivotShip(), aftShip(), downShip(), armLen, renderTheta(partial));
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(ArrestTuning.MAX_ARM + 2);
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.hook.title")));
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.hook.arm", armLen, fmt(reach()))));
		tooltip.add(Component.literal("    ").append(Component.translatable(engaged ? "radaraddon.arrest.hook.engaged"
				: lowered ? "radaraddon.arrest.hook.down" : "radaraddon.arrest.hook.up")));
		if (Float.isFinite(tipHeight)) {
			tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.hook.tip", fmt(tipHeight))));
		}
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.arrest.hook.help")));
		return true;
	}

	static String fmt(double v) {
		return ArrestSheaveBlockEntity.fmt(v);
	}

	@Override
	public void invalidate() {
		if (level != null && !level.isClientSide) unbind();
		if (level != null && level.isClientSide) TailhookClientIndex.remove(this);
		super.invalidate();
	}
}
