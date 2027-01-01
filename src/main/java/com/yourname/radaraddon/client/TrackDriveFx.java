package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.client.vehcam.VehicleCamRules;
import com.yourname.radaraddon.client.vehcam.VehicleChaseCam;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vehicle.wheel.GiantDamage;
import com.yourname.radaraddon.vehicle.wheel.GiantKind;
import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import com.yourname.radaraddon.vehicle.wheel.GiantRoadBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackBeltSpeed;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackGearbox;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsCarried;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-4 履带车动态反馈（客户端）：
 * <ul>
 *   <li>状态：各排排尾格每 tick 报到（{@link #tick}），按船汇成 {@link TrackDriveState}；</li>
 *   <li>声音（TR-5 R1 全换成用户 10-29 给的录音，重型 / 轻型各一套）：发动机启动一声，再按转速 / 负荷混怠速、高转两条循环；
 *       履带哗啦声（车外按距离衰减、坐在车上听车内的；地速 → 音量 / 音调）；升 / 降档各一声；</li>
 *   <li>TR-5 R1 排气烟去掉（用户 10-29 截图"这团白的不要"）；</li>
 *   <li>驾驶 HUD：坐在这辆车上时左下角显示档位、转速条、车速、左右履带状态；</li>
 *   <li>镜头抖动（只动镜头，不动准星）：颠簸（减震变化）、换档一晃、中弹（同步来的耐久掉了）。</li>
 *   <li>GT-1 R6 巨型履带（用户 11-16「巨型履带好像没加音效」）：主动轮主块每 tick 报到（{@link #tickGiant}），同一套声音 / HUD / 镜头抖动，
 *       用重型录音、音调整体 × {@link #GIANT_PITCH}（更大更沉）。</li>
 * </ul>
 * 独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class TrackDriveFx {
	private static final Map<Long, TrackDriveState> SHIPS = new HashMap<>();
	private static final double[] ROAD = new double[3];
	private static final double SOUND_RANGE = 96.0, GIANT_SOUND_RANGE = 160.0;
	/** GT-1 R6 巨型履带的声音音调倍数（发动机 / 履带 / 换档都乘）。 */
	public static final float GIANT_PITCH = 0.8f;
	private TrackDriveFx() {}

	/** 排尾格每个客户端 tick。 */
	public static void tick(TrackBlockEntity lead) {
		Level level = lead.getLevel();
		Minecraft mc = Minecraft.getInstance();
		if (level == null || mc.player == null || mc.level != level || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (!(lead.getBlockState().getBlock() instanceof TrackBlock)) return;
		BlockPos pos = lead.getBlockPos();
		Object ship = VsPhysics.shipAt(level, pos);
		long id = VsPhysics.shipId(ship);
		long key = id > 0 ? id : -1 - pos.asLong();
		Vec3 world = toWorld(ship, Vec3.atCenterOf(pos));
		if (world == null) return;
		TrackDriveState st = SHIPS.computeIfAbsent(key, TrackDriveState::new);
		int before = st.gear;
		double rough = 0;
		int n = Math.max(1, lead.rowCells());
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? lead : lead.rowCell(i);
			if (c != null) rough += Math.abs(c.renderCompression(1f) - c.renderCompression(0f));
		}
		st.localAnchor = ship == null ? null : Vec3.atCenterOf(pos);
		st.report(lead, level.getGameTime(), world, rough / n * 20.0);
		reported(mc, level, st, world, before);
	}

	/**
	 * GT-1 R6 巨型履带主动轮主块（成形了才有）每个客户端 tick：变速箱快照取本条领头负重轮（{@link GiantRoadBlockEntity#gearboxLead}，
	 * 服务端从车轮控制器同步来，同普通履带排尾格），地速 = 本条负重轮平均滚动线速度，颠簸 = 各负重轮减震变化；声音位置 = 本条中心。
	 */
	public static void tickGiant(GiantSprocketBlockEntity master) {
		Level level = master.getLevel();
		Minecraft mc = Minecraft.getInstance();
		GiantLayout l = master.layout();
		if (level == null || l == null || mc.player == null || mc.level != level || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		BlockPos pos = master.getBlockPos();
		Object ship = VsPhysics.shipAt(level, pos);
		long id = VsPhysics.shipId(ship);
		long key = id > 0 ? id : -1 - pos.asLong();
		Vec3 centre = l.bounds().getCenter();
		Vec3 world = toWorld(ship, centre);
		if (world == null) return;
		GiantRoadBlockEntity lead = null;
		double rough = 0, roll = 0;
		int roads = 0;
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] != GiantKind.ROAD || !level.isLoaded(l.roots[i])) continue;
			if (!(level.getBlockEntity(l.roots[i]) instanceof GiantRoadBlockEntity rb)) continue;
			if (lead == null) lead = rb;   // 领头负重轮 = 摆法里第一只（同服务端 gearboxLead）
			rough += Math.abs(rb.renderCompression(1f) - rb.renderCompression(0f));
			roll += rb.rollNow();
			roads++;
		}
		if (lead == null) return;
		// 同普通履带：最差 = 板 / 轮子（悬挂不算）里最差的，甩掉 = 0；任一主动轮坏了 = 不驱动
		GiantDamage d = master.damage();
		boolean drive = true;
		double worst = d.state() == TrackDamage.OFF ? 0.0 : d.worstPlate();
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i].wheel()) worst = Math.min(worst, d.wheelHp(i));
			if (l.kinds[i] == GiantKind.SPROCKET && d.wheelGone(i)) drive = false;
		}
		TrackDriveState st = SHIPS.computeIfAbsent(key, TrackDriveState::new);
		int before = st.gear;
		st.localAnchor = ship == null ? null : centre;
		st.reportGiant(level.getGameTime(), world, rough / roads * 20.0, lead.gear(), lead.shifting(), lead.engine(), lead.load(), roll / roads,
				rightOfCentre(ship, l, centre), d.state(), drive, Math.max(0.0, worst) / TrackDamage.FULL);
		reported(mc, level, st, world, before);
	}

	/** 巨型履带在车身中线右边（船坞包围盒中心；车头 = 朝诱导轮）；不在船上 = 左。 */
	private static boolean rightOfCentre(@Nullable Object ship, GiantLayout l, Vec3 centre) {
		net.minecraft.world.phys.AABB box = ship == null ? null : VsPhysics.localBounds(ship);
		if (box == null) return false;
		Vec3 mid = box.getCenter();
		Direction right = l.dir.getOpposite().getClockWise();
		return (centre.x - mid.x) * right.getStepX() + (centre.z - mid.z) * right.getStepZ() > 0;
	}

	/** 报到之后（普通履带排尾格 / 巨型履带主块共用）：近处放循环声、换档那一 tick 放升 / 降档声。 */
	private static void reported(Minecraft mc, Level level, TrackDriveState st, Vec3 world, int before) {
		boolean near = inRange(mc, st);
		// TR-6 R1 不放启动声（用户 10-30：空车动一下就响一遍太假）：发动机循环直接按转速 / 负荷淡入（TrackLoopSound 自己约 0.5 s 淡入）
		if (near) sounds(mc, st);
		if (st.gear != before && st.gearChangedAt == level.getGameTime()) {
			// TR-5 R1 换档声换成用户给的升 / 降档录音（换向 / 掉档都算降）
			boolean up = Math.abs(st.gear) > Math.abs(before) && Integer.signum(st.gear) == Integer.signum(before);
			if (near) play(mc, new SimpleSoundInstance((up ? ModSounds.TRACK_GEAR_UP : ModSounds.TRACK_GEAR_DOWN).get(), SoundSource.BLOCKS,
					0.8f, (st.heavy ? 0.9f : 1.0f) * (st.giant ? GIANT_PITCH : 1.0f),
					SoundInstance.createUnseededRandom(), world.x, world.y, world.z));
		}
	}

	/** 同步来的耐久掉了：这辆车中弹（镜头重抖一下）。 */
	public static void hit(TrackBlockEntity be) {
		hit(be.getLevel(), be.getBlockPos());
	}

	/** 同上，按方块位置（GT-1 R6 巨型履带主块用）。 */
	public static void hit(@Nullable Level level, BlockPos pos) {
		if (level == null) return;
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, pos));
		TrackDriveState st = SHIPS.get(id > 0 ? id : -1 - pos.asLong());
		if (st != null) st.hitPulse = 1.0;
	}

	/**
	 * 循环声该不该响：发动机 = 最近 15 s 有人开过（或本机玩家正坐在这辆车上，怠速也响），停着没人管的车不一直怠速；
	 * 履带声 = 最近 2 s 这一车哪一排的带速过了门（S1：{@link TrackBeltSpeed#clatterOn}，带速按整排，{@link TrackBlockEntity#rowBelt}）。
	 */
	static boolean audible(TrackDriveState st, long now, int mode) {
		if (mode == TrackLoopSound.CLATTER) return TrackBeltSpeed.clatterOn(now, st.movingAt);
		return (st.activeAt != Long.MIN_VALUE && now - st.activeAt <= 300) || riding(Minecraft.getInstance()) == st;
	}

	static boolean inRange(Minecraft mc, TrackDriveState st) {
		double range = st.giant ? GIANT_SOUND_RANGE : SOUND_RANGE;
		return mc.player != null && st.anchor.distanceToSqr(mc.player.position()) <= range * range;
	}

	private static void play(Minecraft mc, SoundInstance sound) {
		if (!RadarAudioClient.play(sound, 0, false)) mc.getSoundManager().play(sound);
	}

	private static void sounds(Minecraft mc, TrackDriveState st) {
		long now = mc.level == null ? 0 : mc.level.getGameTime();
		// 怠速与高转两层按转速和负荷混合。
		st.engineSound = loop(mc, st, st.engineSound, (st.heavy ? ModSounds.TRACK_ENGINE_IDLE_HEAVY : ModSounds.TRACK_ENGINE_IDLE_LIGHT).get(),
				TrackLoopSound.ENGINE, false, now);
		st.throttleSound = loop(mc, st, st.throttleSound,
				(st.heavy ? ModSounds.TRACK_ENGINE_THROTTLE_HEAVY : ModSounds.TRACK_ENGINE_THROTTLE_LIGHT).get(), TrackLoopSound.THROTTLE, false, now);
		// TR-5 R1 履带声换成用户给的录音：重型 / 轻型各一套，坐在这辆车上听车内的；上下车 / 车型变了就换一份
		boolean inside = riding(mc) == st;
		SoundEvent clatter = (st.heavy ? inside ? ModSounds.TRACK_CLATTER_HEAVY_INT : ModSounds.TRACK_CLATTER_HEAVY_EXT
				: inside ? ModSounds.TRACK_CLATTER_LIGHT_INT : ModSounds.TRACK_CLATTER_LIGHT_EXT).get();
		st.clatterSound = loop(mc, st, st.clatterSound, clatter, TrackLoopSound.CLATTER, inside, now);
	}

	/** 一条循环声：放着的不是 {@code sound}（上下车 / 车型变了）就停掉；没在放且该响 → 新放一份。返回现在这份（可能已停）。 */
	@Nullable
	private static TrackLoopSound loop(Minecraft mc, TrackDriveState st, @Nullable TrackLoopSound cur, SoundEvent sound, int mode,
			boolean interior, long now) {
		if (cur != null && !cur.isStopped() && !cur.getLocation().equals(sound.getLocation())) cur.requestStop();
		// S1 声音引擎没接（没空声道 / 设备重置）或已经丢掉的那份不会再 tick、自己的 stopped 永远不置：不在放了就换一份
		if (cur != null && !cur.isStopped() && !RadarAudioClient.active(cur) && !mc.getSoundManager().isActive(cur)) cur.requestStop();
		if ((cur == null || cur.isStopped()) && audible(st, now, mode)) {
			cur = new TrackLoopSound(sound, st, mode, interior);
			play(mc, cur);
		}
		return cur;
	}

	@Nullable
	private static Vec3 toWorld(@Nullable Object ship, Vec3 local) {
		return ship == null ? local : VsPhysics.pointToWorld(ship, local, true);
	}

	private static void stop(TrackDriveState st) {
		if (st.engineSound != null) st.engineSound.requestStop();
		if (st.throttleSound != null) st.throttleSound.requestStop();
		if (st.clatterSound != null) st.clatterSound.requestStop();
	}

	static void clear() {
		SHIPS.values().forEach(TrackDriveFx::stop);
		SHIPS.clear();
	}

	@SubscribeEvent
	public static void clientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			clear();
			return;
		}
		long now = mc.level.getGameTime();
		// Each active row reports once a tick. Removing one of several rows must not mute its siblings.
		var states = SHIPS.values().iterator();
		while (states.hasNext()) {
			TrackDriveState st = states.next();
			if (now < st.seen || now - st.seen > 3) {
				stop(st);
				states.remove();
				continue;
			}
			st.shiftKick *= 0.82;
			st.hitPulse *= 0.86;
		}
	}

	/** 玩家坐着的那辆履带车（没有 → null）。 */
	@Nullable
	private static TrackDriveState riding(Minecraft mc) {
		if (mc.player == null || mc.level == null) return null;
		Entity v = mc.player.getVehicle();
		if (v == null) return null;
		long id = VsPhysics.shipId(VsPhysics.seatedShip(mc.player));
		if (id <= 0) id = VsPhysics.shipId(VsPhysics.shipAt(mc.level, v.blockPosition()));
		return id > 0 ? SHIPS.get(id) : null;
	}

	/** CAM-1：这条船是不是客户端已知的履带车（{@code GroundVehicles} 判地面载具用）。 */
	public static boolean isTrackShip(long id) {
		return SHIPS.containsKey(id);
	}

	/** Apply after the chase camera sets its absolute angles. */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void camera(ViewportEvent.ComputeCameraAngles e) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || SHIPS.isEmpty() || mc.options.getCameraType().isMirrored()) return;
		TrackDriveState st = riding(mc);
		long now = mc.level.getGameTime();
		boolean chase = VehicleChaseCam.active();
		double t = (now + e.getPartialTick()) * 0.05;
		double road = 0, ground = 0, kick = 0, hit = 0;
		boolean giant = st != null && st.giant;
		if (st != null) {
			road = VehicleCamRules.driveBump(giant, chase, st.speed, st.rough, st.engine);
			kick = st.shiftKick * 0.7 * Math.signum(st.gear - st.prevGear) * VehicleCamRules.KICK_SCALE;
			hit = st.hitPulse * 2.5 * VehicleCamRules.HIT_SCALE;
		}
		if (mc.player.onGround() && !mc.player.isSpectator() && st == null) {
			long deck = -1;
			for (TrackDriveState other : SHIPS.values()) {
				if (other.speed <= 0.4 || now - other.seen > 2) continue;
				double d2 = mc.player.distanceToSqr(other.anchor);
				if (d2 > 36 * 36) continue;
				double pulse = VehicleCamRules.groundBump(other.giant, other.speed, Math.sqrt(d2));
				if (other.giant) {
					// Resolve current deck contact once. A hull's bounding box can also contain bystanders.
					if (deck < 0) deck = VsCarried.deckId(mc.player);
					ground = Math.min(0.90, ground + VehicleCamRules.giantBump(pulse, chase, other.id, deck));
				} else road = Math.min(0.18, road + pulse);
			}
		}
		if (st == null && road + ground <= 0) return;
		double bump = Math.min(0.90, road + ground);
		VehicleCamRules.roadShake(bump, t, ROAD);
		double limit = st == null ? 0.90 : VehicleCamRules.roadLimit(giant, chase);
		e.setPitch((float) (e.getPitch() + Math.max(-limit, Math.min(limit, ROAD[0] - kick)) + hit * Math.sin(t * 31.0)));
		e.setYaw((float) (e.getYaw() + ROAD[1] + hit * 0.7 * Math.sin(t * 27.0)));
		e.setRoll((float) (e.getRoll() + ROAD[2] + hit * 0.8 * Math.sin(t * 23.0)));
	}

	/** 驾驶 HUD：左下角，档位 / 转速条 / 车速 / 左右履带状态。 */
	@SubscribeEvent
	public static void overlay(RenderGuiOverlayEvent.Post e) {
		if (!"hotbar".equals(e.getOverlay().id().getPath())) return;
		Minecraft mc = Minecraft.getInstance();
		TrackDriveState st = riding(mc);
		if (st == null || mc.options.hideGui) return;
		GuiGraphics g = e.getGuiGraphics();
		int x = 8, y = e.getWindow().getGuiScaledHeight() - 58;
		g.fill(x - 3, y - 3, x + 128, y + 40, 0x90081008);
		String gear = st.gear > 0 ? "D" + st.gear : st.gear < 0 ? "R" + (-st.gear) : "N";
		if (st.shifting && (mc.level.getGameTime() / 3) % 2 == 0) gear = gear + (Math.abs(st.gear) > Math.abs(st.prevGear) ? "↑" : "↓");
		g.drawString(mc.font, gear, x, y, RadarWorkstationUi.MIL_PHOS, false);
		int rpm = (int) Math.round(TrackGearbox.RATED_RPM * Math.max(0.0, Math.min(1.0, st.engine)) / 10.0) * 10;
		int bw = 70, bx = x + 22;
		g.fill(bx, y + 1, bx + bw, y + 7, 0x60203828);
		g.fill(bx, y + 1, bx + (int) Math.round(bw * Math.min(1.0, st.engine)), y + 7, st.engine > 0.95 ? 0xFFE0A030 : RadarWorkstationUi.MIL_PHOS);
		g.drawString(mc.font, rpm + "", bx + bw + 4, y, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(mc.font, Component.translatable("radaraddon.track.hud.speed", (int) Math.round(st.speed * 3.6)), x, y + 12,
				RadarWorkstationUi.MIL_TEXT, false);
		side(g, mc, x, y + 24, "L", st.hasLeft, st.leftState, st.leftDrive, st.leftHp);
		side(g, mc, x + 62, y + 24, "R", st.hasRight, st.rightState, st.rightDrive, st.rightHp);
	}

	private static void side(GuiGraphics g, Minecraft mc, int x, int y, String name, boolean has, int state, boolean drive, double hp) {
		if (!has) return;
		String key = state == TrackDamage.OFF ? "radaraddon.track.hud.off" : state == TrackDamage.BROKEN ? "radaraddon.track.hud.broken"
				: !drive ? "radaraddon.track.hud.nodrive" : hp < 1.0 ? "radaraddon.track.hud.damaged" : "radaraddon.track.hud.ok";
		int col = state == TrackDamage.OFF ? 0xFFFF4040 : state == TrackDamage.BROKEN || !drive ? 0xFFFFB030
				: hp < 1.0 ? 0xFFE0E060 : RadarWorkstationUi.MIL_PHOS;
		g.drawString(mc.font, Component.literal(name + " ").append(Component.translatable(key, (int) Math.round(hp * 100))), x, y, col, false);
	}
}
