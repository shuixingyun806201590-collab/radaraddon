package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * GT-1 巨型主动轮（轴线两头各一个；c 0 那个是主块）：
 * <ul>
 *   <li>Create：两头各接一面轴，互相传动比 1；整条履带的应力 = 各负重轮报的应力之和（只记在主块）；</li>
 *   <li>主块每秒看一次有没有部件放下 / 拆掉（{@link GiantParts#EPOCH}，另外每 10 s 兜底重扫），重新识别整条履带（{@link GiantScan}），
 *       变了就同步客户端、把负重轮挂上 / 摘下（负重轮的驱动转速取主块）；</li>
 *   <li>客户端：成形后由主块画整条（部件 + 履带板，{@code client.GiantTrackRenderer}），行驶距离按负重轮的滚动速度积分。</li>
 * </ul>
 */
public class GiantSprocketBlockEntity extends KineticBlockEntity {
	private static final int SCAN_TICKS = 20, FORCE_SCANS = 10, STRESS_TICKS = 20;

	@Nullable
	private GiantLayout layout;
	private int reason = GiantScan.NO_IDLER;
	private long seenEpoch = -1;
	private int scanCd, idleScans, stressCd;
	private float stress;
	private final List<BlockPos> assigned = new ArrayList<>();
	/** 客户端：履带行驶距离 px（上一 tick / 本 tick，画面插值）。 */
	private double beltPx, lastBeltPx;
	private boolean indexed;

	public GiantSprocketBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public boolean isMaster() {
		BlockState s = getBlockState();
		return s.hasProperty(GiantParts.PART) && GiantKind.SPROCKET.c(s.getValue(GiantParts.PART)) == 0;
	}

	/** 轴线另一头那格。 */
	public BlockPos otherEnd() {
		BlockState s = getBlockState();
		Direction l = GiantParts.lateral(s.getValue(GiantParts.FACING));
		int c = GiantKind.SPROCKET.c(s.getValue(GiantParts.PART));
		return worldPosition.relative(l, c == 0 ? GiantKind.WIDTH - 1 : -(GiantKind.WIDTH - 1));
	}

	@Nullable
	public GiantLayout layout() {
		return layout;
	}

	public int reason() {
		return reason;
	}

	public double beltPx(float partial) {
		return lastBeltPx + (beltPx - lastBeltPx) * partial;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null || !isMaster()) return;
		if (level.isClientSide) {
			clientTick();
			return;
		}
		if (--scanCd <= 0) {
			scanCd = SCAN_TICKS;
			long ep = GiantParts.EPOCH.get();
			if (ep != seenEpoch || ++idleScans >= FORCE_SCANS) {
				seenEpoch = ep;
				idleScans = 0;
				rescan();
			}
		}
		if (--stressCd <= 0) {
			stressCd = STRESS_TICKS;
			refreshStress();
		}
	}

	private void rescan() {
		GiantScanResult r = GiantScan.scan(level, worldPosition, getBlockState());
		boolean changed = !Objects.equals(r.layout, layout) || r.reason != reason;
		layout = r.layout;
		reason = r.reason;
		assignRoads();
		if (changed) {
			sendData();
			setChanged();
		}
	}

	/** 把这条履带的负重轮挂到本主块（前向 = 朝诱导轮），不再属于本条的摘下。 */
	private void assignRoads() {
		List<BlockPos> now = new ArrayList<>();
		if (layout != null) {
			for (int i = 0; i < layout.size(); i++) {
				if (layout.kinds[i] != GiantKind.ROAD) continue;
				BlockPos r = layout.roots[i];
				now.add(r);
				if (level.isLoaded(r) && level.getBlockEntity(r) instanceof GiantRoadBlockEntity rb) rb.assign(worldPosition, layout.dir.getOpposite());
			}
		}
		for (BlockPos r : assigned) {
			if (now.contains(r) || !level.isLoaded(r)) continue;
			if (level.getBlockEntity(r) instanceof GiantRoadBlockEntity rb && worldPosition.equals(rb.sprocketPos())) rb.assign(null, null);
		}
		assigned.clear();
		assigned.addAll(now);
	}

	/** 应力 = 本条各负重轮按分到的质量 × 设定加速度算的应力之和（负重轮自己不接 Create 网络）。 */
	private void refreshStress() {
		float sum = 0f;
		for (BlockPos r : assigned) {
			if (level.isLoaded(r) && level.getBlockEntity(r) instanceof GiantRoadBlockEntity rb) sum += rb.stressNow();
		}
		if (Math.abs(sum - stress) <= 0.05f * Math.max(stress, 1e-3f)) return;
		stress = sum;
		if (hasNetwork()) getOrCreateNetwork().updateStressFor(this, stress);
	}

	@Override
	public float calculateStressApplied() {
		float s = isMaster() ? stress : 0f;
		lastStressApplied = s;
		return s;
	}

	// ---- Create：两头互相传动 ----

	@Override
	public List<BlockPos> addPropagationLocations(IRotate block, BlockState state, List<BlockPos> neighbours) {
		List<BlockPos> list = super.addPropagationLocations(block, state, neighbours);
		BlockPos o = otherEnd();
		if (!list.contains(o)) list.add(o);
		return list;
	}

	@Override
	public float propagateRotationTo(KineticBlockEntity target, BlockState stateFrom, BlockState stateTo, BlockPos diff,
			boolean connectedViaAxes, boolean connectedViaCogs) {
		if (target instanceof GiantSprocketBlockEntity && worldPosition.offset(diff).equals(otherEnd())) return 1.0f;
		return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
	}

	@Override
	public boolean isCustomConnection(KineticBlockEntity other, BlockState state, BlockState otherState) {
		return other instanceof GiantSprocketBlockEntity && other.getBlockPos().equals(otherEnd()) || super.isCustomConnection(other, state, otherState);
	}

	// ---- 客户端 ----

	private void clientTick() {
		if (!indexed && layout != null) {
			GiantClientIndex.register(worldPosition, layout);
			indexed = true;
		}
		lastBeltPx = beltPx;
		if (layout == null) return;
		// 履带相对车身的速度 = 负重轮的滚动线速度（m/s，前进为正：下段往主动轮那头走 = 环带弧长增加）
		double v = 0;
		int n = 0;
		for (int i = 0; i < layout.size(); i++) {
			if (layout.kinds[i] != GiantKind.ROAD || !level.isLoaded(layout.roots[i])) continue;
			if (level.getBlockEntity(layout.roots[i]) instanceof GiantRoadBlockEntity rb) {
				v += rb.rollNow();
				n++;
			}
		}
		if (n > 0) beltPx += v / n * 16.0 / 20.0;
	}

	/** 卸载 / 拆掉（SmartBlockEntity.setRemoved 是 final，走 invalidate）：客户端注销整条画的登记。 */
	@Override
	public void invalidate() {
		super.invalidate();
		if (level != null && level.isClientSide) GiantClientIndex.unregister(worldPosition);
		indexed = false;
	}

	@Override
	public AABB getRenderBoundingBox() {
		return layout != null ? layout.bounds() : new AABB(worldPosition).inflate(3.0);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		if (layout != null) tag.put("Giant", layout.save());
		tag.putByte("GiantWhy", (byte) reason);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		GiantLayout next = tag.contains("Giant") ? GiantLayout.load(tag.getCompound("Giant")) : null;
		reason = tag.getByte("GiantWhy");
		if (!Objects.equals(next, layout)) {
			layout = next;
			if (level != null && level.isClientSide) {
				GiantClientIndex.unregister(worldPosition);
				indexed = false;
			}
		}
	}
}
