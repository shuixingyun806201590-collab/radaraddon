package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackGearbox;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-4 履带车动态反馈（客户端）：
 * <ul>
 *   <li>状态：各排排尾格每 tick 报到（{@link #tick}），按船汇成 {@link TrackDriveState}；</li>
 *   <li>声音：每辆车一份发动机循环声（本模组 engine_loop，转速 → 音调、负荷 → 音量）和履带哗啦声（TR-5 R1 用户给的录音：重型 /
 *       轻型各一套，车外按距离衰减、坐在车上听车内的；地速 → 音量 / 音调）；换档"咔"一声；</li>
 *   <li>排气烟：起步吃满力、升档时从车尾格上方冒面包烟（不用原版粒子）；</li>
 *   <li>驾驶 HUD：坐在这辆车上时左下角显示档位、转速条、车速、左右履带状态；</li>
 *   <li>镜头抖动（只动镜头，不动准星）：颠簸（减震变化）、换档一晃、中弹（同步来的耐久掉了）。</li>
 * </ul>
 * 独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class TrackDriveFx {
	private static final Map<Long, TrackDriveState> SHIPS = new HashMap<>();
	private static final double SOUND_RANGE = 64.0;
	/**
	 * TR-5 R1 启动声：车第一次报到后这么多 tick 内发动机就已经在响 = 本来就在跑（刚加载 / 刚进视野），不放启动声；启动声里点着火的时刻
	 * （重型 Pershing 1.3 s、轻型 Vickers 0.8 s），到了再起怠速 / 高转循环（循环自己约 0.5 s 淡入，压在启动声尾巴下面）。
	 */
	private static final long START_SETTLE_TICKS = 40, START_CATCH_HEAVY = 26, START_CATCH_LIGHT = 16;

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
		st.report(lead, level.getGameTime(), world, rough / n * 20.0);
		boolean near = world.distanceToSqr(mc.player.position()) < SOUND_RANGE * SOUND_RANGE;
		long now = level.getGameTime();
		boolean on = audible(st, now, TrackLoopSound.ENGINE);
		if (on != st.engineOn) {
			st.engineOn = on;
			// TR-5 R1 发动机从停着到响（有人坐上 / 开始开）：先放启动声，点着火（START_CATCH_*）再起怠速 / 高转循环；
			// 刚加载 / 刚进视野、本来就在跑的车不放（每 tick 各排都来，只有发生变化的那一下进这里）
			if (on && near && now - st.firstSeen > START_SETTLE_TICKS) {
				SoundEvent start = (st.heavy ? ModSounds.TRACK_ENGINE_START_HEAVY : ModSounds.TRACK_ENGINE_START_LIGHT).get();
				level.playLocalSound(world.x, world.y, world.z, start, SoundSource.BLOCKS, 1.0f, 1.0f, false);
				st.engineStartAt = now;
			}
		}
		if (near) sounds(mc, st);
		if (st.gear != before && st.gearChangedAt == level.getGameTime()) {
			// TR-5 R1 换档声换成用户给的升 / 降档录音（换向 / 掉档都算降）
			boolean up = Math.abs(st.gear) > Math.abs(before) && Integer.signum(st.gear) == Integer.signum(before);
			if (near) level.playLocalSound(world.x, world.y, world.z, (up ? ModSounds.TRACK_GEAR_UP : ModSounds.TRACK_GEAR_DOWN).get(), SoundSource.BLOCKS,
					0.8f, st.heavy ? 0.9f : 1.0f, false);
			if (up) exhaust(level, lead, ship, 5);
		}
		if (st.load > 0.85 && st.engine > 0.5 && level.random.nextFloat() < 0.12f) exhaust(level, lead, ship, 1);
	}

	/** 同步来的耐久掉了：这辆车中弹（镜头重抖一下）。 */
	public static void hit(TrackBlockEntity be) {
		Level level = be.getLevel();
		if (level == null) return;
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, be.getBlockPos()));
		TrackDriveState st = SHIPS.get(id > 0 ? id : -1 - be.getBlockPos().asLong());
		if (st != null) st.hitPulse = 1.0;
	}

	/**
	 * 循环声该不该响：发动机 = 最近 15 s 有人开过（或本机玩家正坐在这辆车上，怠速也响），停着没人管的车不一直怠速；
	 * 履带声 = 最近 2 s 在走。
	 */
	static boolean audible(TrackDriveState st, long now, int mode) {
		if (mode == TrackLoopSound.CLATTER) return now - st.movingAt <= 40;
		return now - st.activeAt <= 300 || riding(Minecraft.getInstance()) == st;
	}

	private static void sounds(Minecraft mc, TrackDriveState st) {
		long now = mc.level == null ? 0 : mc.level.getGameTime();
		// TR-5 R1 发动机换成用户给的录音（重型 Pershing / 轻型 Vickers）：怠速、高转两条一起放，TrackLoopSound 按转速 / 负荷混；
		// 刚放了启动声的，等点着火再起
		boolean cranking = st.engineStartAt != Long.MIN_VALUE && now - st.engineStartAt < (st.heavy ? START_CATCH_HEAVY : START_CATCH_LIGHT);
		if (!cranking) {
			st.engineSound = loop(mc, st, st.engineSound, (st.heavy ? ModSounds.TRACK_ENGINE_IDLE_HEAVY : ModSounds.TRACK_ENGINE_IDLE_LIGHT).get(),
					TrackLoopSound.ENGINE, false, now);
			st.throttleSound = loop(mc, st, st.throttleSound,
					(st.heavy ? ModSounds.TRACK_ENGINE_THROTTLE_HEAVY : ModSounds.TRACK_ENGINE_THROTTLE_LIGHT).get(), TrackLoopSound.THROTTLE, false, now);
		}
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
		if ((cur == null || cur.isStopped()) && audible(st, now, mode)) {
			cur = new TrackLoopSound(sound, st, mode, interior);
			mc.getSoundManager().play(cur);
		}
		return cur;
	}

	/** 车尾格上方往后冒面包烟（升档 / 吃满力）。 */
	private static void exhaust(Level level, TrackBlockEntity lead, @Nullable Object ship, int count) {
		Direction f = lead.getBlockState().getValue(TrackBlock.FACING);
		BlockPos p = lead.getBlockPos();
		Vec3 local = new Vec3(p.getX() + 0.5 - f.getStepX() * 0.4, p.getY() + 1.15, p.getZ() + 0.5 - f.getStepZ() * 0.4);
		Vec3 w = toWorld(ship, local);
		Vec3 back = ship == null ? new Vec3(-f.getStepX(), 0, -f.getStepZ()) : VsPhysics.directionToWorld(ship, new Vec3(-f.getStepX(), 0, -f.getStepZ()), true);
		if (w == null || back == null) return;
		RandomSource r = level.random;
		for (int i = 0; i < count; i++) {
			level.addParticle(i % 2 == 0 ? MianbaosModernwarfareModParticleTypes.SSMOKE_6SMALL.get() : MianbaosModernwarfareModParticleTypes.MORTARFIRESMOKE.get(),
					w.x + (r.nextDouble() - 0.5) * 0.3, w.y, w.z + (r.nextDouble() - 0.5) * 0.3,
					back.x * 0.05 + (r.nextDouble() - 0.5) * 0.02, 0.06 + r.nextDouble() * 0.04, back.z * 0.05 + (r.nextDouble() - 0.5) * 0.02);
		}
	}

	@Nullable
	private static Vec3 toWorld(@Nullable Object ship, Vec3 local) {
		return ship == null ? local : VsPhysics.pointToWorld(ship, local, true);
	}

	@SubscribeEvent
	public static void clientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			SHIPS.clear();
			return;
		}
		long now = mc.level.getGameTime();
		SHIPS.values().removeIf(st -> now - st.seen > 60 || now < st.seen);
		for (TrackDriveState st : SHIPS.values()) {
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
		long id = VsPhysics.shipId(VsPhysics.shipAt(mc.level, v.blockPosition()));
		return id > 0 ? SHIPS.get(id) : null;
	}

	/** 镜头抖动（只动镜头）：颠簸 + 换档一晃 + 中弹。 */
	@SubscribeEvent
	public static void camera(ViewportEvent.ComputeCameraAngles e) {
		Minecraft mc = Minecraft.getInstance();
		TrackDriveState st = riding(mc);
		if (st == null || mc.options.getCameraType().isMirrored()) return;
		double t = (mc.level.getGameTime() + e.getPartialTick()) * 0.05;
		double bump = Math.min(1.2, st.rough * 0.6) + 0.04 * st.engine;
		double kick = st.shiftKick * 0.7 * Math.signum(st.gear - st.prevGear);
		double hit = st.hitPulse * 2.5;
		e.setPitch((float) (e.getPitch() + bump * Math.sin(t * 47.0) - kick + hit * Math.sin(t * 31.0)));
		e.setYaw((float) (e.getYaw() + 0.5 * bump * Math.sin(t * 39.0) + hit * 0.7 * Math.sin(t * 27.0)));
		e.setRoll((float) (e.getRoll() + 0.6 * bump * Math.sin(t * 33.0) + hit * 0.8 * Math.sin(t * 23.0)));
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
