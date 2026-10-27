package com.yourname.radaraddon.vehicle.catapult;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 弹射控制台方块实体（EM-1 P2，新 ID {@code radaraddon:emals_controller}）：弹射器的**遥控面板**。顶层类，主线程。
 * <p>
 * 弹射器本体在轨道起点段（{@link EmalsTrackBlockEntity}）。控制台绑定一条轨道后就能远程挂钩 / 弹射 / 脱钩 / 换末速
 * （界面按钮、红石上升沿 = 弹射）。绑定：界面点"绑定轨道"，30 s 内空手右键任一轨道段（母舰已组装也行，点到的是船坞坐标）；
 * 没绑定时自动用贴着的那条轨道。绑定同时记绝对坐标和相对控制台的偏移：控制台和轨道一起组装上船后，绝对坐标失效就用偏移找回。
 * 新 NBT 键：{@code EmalsBound}、{@code EmalsTrack}（起点段绝对坐标）、{@code EmalsTrackRel}（相对偏移）；
 * 客户端同步 {@code ResolvedStart} / {@code BindState} 给界面。
 */
public class EmalsControllerBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
	/** 控制台到绑定轨道的最大距离（世界系，m）：超了算失效（防止跨半个世界遥控）。 */
	public static final double MAX_BIND_DISTANCE = 512.0;
	public static final int BIND_NONE = 0, BIND_OK = 1, BIND_LOST = 2, BIND_ADJACENT = 3;

	private boolean bound;
	@Nullable
	private BlockPos boundAbs;
	@Nullable
	private BlockPos boundRel;
	// ---- 同步给客户端 ----
	@Nullable
	private BlockPos resolvedStart;
	private int bindState = BIND_NONE;

	public EmalsControllerBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.EMALS_CONTROLLER_BE.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

	@Override
	public void tick() {
		super.tick();
		if (level == null || level.isClientSide || level.getGameTime() % 20 != 0) return;
		resolve();  // 1 s 一次核对绑定（轨道拆了 / 出了范围），变了才同步
	}

	// ---- 绑定 ----

	/** 绑定（服务端，轨道段点击时调用）：记绝对坐标与相对偏移，提示玩家。 */
	public void bindTo(BlockPos start, Player player) {
		if (level == null) return;
		if (worldDistance(start) > MAX_BIND_DISTANCE) {
			player.displayClientMessage(Component.translatable("radaraddon.emals.bind_far", (int) MAX_BIND_DISTANCE), true);
			return;
		}
		bound = true;
		boundAbs = start.immutable();
		boundRel = start.subtract(worldPosition);
		setChanged();
		resolve();
		EmalsTrackGeom g = EmalsTrackGeom.fromStart(level, start);
		long ship = VsPhysics.shipId(VsPhysics.shipAt(level, start));
		player.displayClientMessage(Component.translatable(ship > 0 ? "radaraddon.emals.bound_ship" : "radaraddon.emals.bound_world",
				g == null ? 0 : g.length(), ship), true);
	}

	public void unbind(Player player) {
		bound = false;
		boundAbs = null;
		boundRel = null;
		setChanged();
		resolve();
		player.displayClientMessage(Component.translatable("radaraddon.emals.unbound"), true);
	}

	/** 服务端：当前控制的弹射器本体（绑定的 → 偏移找回的 → 贴着的）；没有返回 null。只读已加载的格子。 */
	@Nullable
	public EmalsTrackBlockEntity track() {
		if (level == null) return null;
		BlockPos start = null;
		int state;
		if (bound) {
			start = startIfLoaded(boundAbs);
			if (start == null && boundRel != null) start = startIfLoaded(worldPosition.offset(boundRel));
			if (start != null && worldDistance(start) > MAX_BIND_DISTANCE) start = null;
			state = start == null ? BIND_LOST : BIND_OK;
		} else {
			start = EmalsTrackGeom.adjacentStart(level, worldPosition);
			state = start == null ? BIND_NONE : BIND_ADJACENT;
		}
		if (state != bindState || !java.util.Objects.equals(start, resolvedStart)) {
			bindState = state;
			resolvedStart = start;
			sendData();
		}
		BlockEntity be = start == null ? null : level.getBlockEntity(start);
		return be instanceof EmalsTrackBlockEntity t ? t : null;
	}

	private void resolve() { track(); }

	@Nullable
	private BlockPos startIfLoaded(@Nullable BlockPos p) {
		if (p == null || !level.isLoaded(p)) return null;
		BlockPos s = EmalsTrackGeom.startOf(level, p);
		return s != null && level.isLoaded(s) ? s : null;
	}

	/** 控制台与某个方块的世界系距离（两者可能在不同的船上 / 世界里）。 */
	private double worldDistance(BlockPos other) {
		Vec3 a = worldPoint(level, worldPosition), b = worldPoint(level, other);
		return a.distanceTo(b);
	}

	static Vec3 worldPoint(Level level, BlockPos pos) {
		Vec3 c = Vec3.atCenterOf(pos);
		Object ship = VsPhysics.shipAt(level, pos);
		if (ship == null) return c;
		Vec3 w = VsPhysics.pointToWorld(ship, c, false);
		return w != null ? w : c;
	}

	// ---- 操作（服务端：界面按钮经 CatapultActionPacket，红石上升沿） ----

	public static final int ACT_HOOK = 1, ACT_FIRE = 2, ACT_UNHOOK = 3, ACT_SPEED_UP = 4, ACT_SPEED_DOWN = 5,
			ACT_BIND = 6, ACT_UNBIND = 7;

	/** 执行一个面板操作；轨道无效 / 没绑定时提示操作者。 */
	public void act(int action, @Nullable Player player) {
		if (level == null) return;
		if (action == ACT_BIND) {
			if (player != null) {
				EmalsBindMode.start(player.getUUID(), level.dimension(), worldPosition, level.getGameTime());
				player.displayClientMessage(Component.translatable("radaraddon.emals.bind_hint", EmalsBindMode.WINDOW_TICKS / 20), true);
			}
			return;
		}
		if (action == ACT_UNBIND) {
			if (player != null) unbind(player);
			return;
		}
		EmalsTrackBlockEntity t = track();
		CatapultLink l = t == null ? null : t.link();
		if (l == null) {
			if (player != null) player.displayClientMessage(Component.translatable(bindState == BIND_LOST
					? "radaraddon.emals.bind_lost" : t == null ? "radaraddon.emals.no_track" : "radaraddon.emals.bad_track",
					CatapultTuning.MIN_TRACK, CatapultTuning.MAX_TRACK), true);
			return;
		}
		if (player != null) t.addListener(player);
		if (action == ACT_HOOK) l.requestHook(0);
		else if (action == ACT_FIRE) l.requestFire();
		else if (action == ACT_UNHOOK) l.requestUnhook();
		else if (action == ACT_SPEED_UP) l.requestSpeedStep(1);
		else if (action == ACT_SPEED_DOWN) l.requestSpeedStep(-1);
	}

	/** 红石上升沿（主线程）：弹射。 */
	public void redstoneFire() { act(ACT_FIRE, null); }

	// ---- 同步 / 存取 ----

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putBoolean("EmalsBound", bound);
		if (boundAbs != null) tag.putLong("EmalsTrack", boundAbs.asLong());
		if (boundRel != null) tag.putLong("EmalsTrackRel", boundRel.asLong());
		if (!clientPacket) return;
		if (resolvedStart != null) tag.putLong("ResolvedStart", resolvedStart.asLong());
		tag.putInt("BindState", bindState);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		bound = tag.getBoolean("EmalsBound");
		boundAbs = tag.contains("EmalsTrack") ? BlockPos.of(tag.getLong("EmalsTrack")) : null;
		boundRel = tag.contains("EmalsTrackRel") ? BlockPos.of(tag.getLong("EmalsTrackRel")) : null;
		if (!clientPacket) return;
		resolvedStart = tag.contains("ResolvedStart") ? BlockPos.of(tag.getLong("ResolvedStart")) : null;
		bindState = tag.getInt("BindState");
	}

	// ---- 客户端（界面 / 护目镜） ----

	@Nullable
	public BlockPos resolvedStart() { return resolvedStart; }

	public int bindState() { return bindState; }

	/** 客户端：控制的弹射器本体（轨道所在区块在客户端加载着才有）。 */
	@Nullable
	public EmalsTrackBlockEntity clientTrack() {
		if (level == null || resolvedStart == null || !level.isLoaded(resolvedStart)) return null;
		BlockEntity be = level.getBlockEntity(resolvedStart);
		return be instanceof EmalsTrackBlockEntity t ? t : null;
	}

	/** 绑定状态一行（界面 / 护目镜）。 */
	public Component bindLine() {
		EmalsTrackBlockEntity t = clientTrack();
		long ship = t == null ? 0 : t.deckShip();
		if (bindState == BIND_OK) {
			return ship > 0 ? Component.translatable("radaraddon.emals.bind.ship", ship) : Component.translatable("radaraddon.emals.bind.world");
		}
		if (bindState == BIND_ADJACENT) return Component.translatable("radaraddon.emals.bind.adjacent");
		if (bindState == BIND_LOST) return Component.translatable("radaraddon.emals.bind.lost");
		return Component.translatable("radaraddon.emals.bind.none");
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.emals.goggle.console")));
		List<Component> lines = new ArrayList<>();
		lines.add(bindLine());
		EmalsTrackBlockEntity t = clientTrack();
		if (t != null) t.appendStatus(lines);
		lines.add(Component.translatable("radaraddon.emals.goggle.console_help"));
		for (Component c : lines) tooltip.add(Component.literal("    ").append(c));
		return true;
	}
}
