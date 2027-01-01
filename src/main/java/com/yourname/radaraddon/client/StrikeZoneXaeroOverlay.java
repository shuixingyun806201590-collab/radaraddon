package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.client.CampaignClient;
import com.yourname.radaraddon.campaign.client.XaeroLegend;
import com.yourname.radaraddon.campaign.client.XaeroLabels;
import com.yourname.radaraddon.client.worldmap.RadioCopChrome;
import com.yourname.radaraddon.strike.BomberRaidSnap;
import com.yourname.radaraddon.strike.StrikeZoneSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Xaero 1.38.8 / Minimap 24.2.0：世界地图只读小地图 {@code WaypointSet.getList()}，
 * 没有 Set.add。航点走官方 getList().add + requestWaypointsRefresh；
 * 同时在 {@code xaero.map.gui.GuiMap} 上按 camera/scale 画红圈（半径可见）。
 * 客户端顶层类，禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class StrikeZoneXaeroOverlay {

	private static final String PREFIX = "§c战区#";
	private static final String PREFIX_RAID = "§6编队#";
	/** 用户 11-10：轰炸合同目标的临时航点（id 3000 起）。 */
	private static final String PREFIX_STRIKE = "§c▼";   // user 11-10: no words on the map, an arrow only
	private static final int STRIKE_ID0 = 3000;
	private static final int RAID_ID0 = 1001;
	private static final String GUI_MAP = "xaero.map.gui.GuiMap";
	private static final Map<Integer, Object> OURS = new HashMap<>();
	private static List<StrikeZoneSnap> LIVE = List.of();
	private static BomberRaidSnap RAID = BomberRaidSnap.inactive();
	private static boolean tried;
	private static boolean ok;
	private static Constructor<?> wpCtor;
	private static Method nameM;
	private static Method setNameM;
	private static Method setXM;
	private static Method setYM;
	private static Method setZM;
	private static Method setTmpM;
	private static Method refreshM;
	private static Object refreshTarget;
	private static Field camXF;
	private static Field camZF;
	private static Field scaleF;
	private static Field screenScaleF;
	private static MethodHandle dimDivM;
	private static final class DimensionGetter extends ClassValue<java.util.Optional<MethodHandle>> {
		private final String name;
		DimensionGetter(String name){this.name=name;}
		@Override protected java.util.Optional<MethodHandle> computeValue(Class<?> type) {
			try {
				return java.util.Optional.of(MethodHandles.publicLookup().unreflect(type.getMethod(name))
						.asType(MethodType.methodType(Object.class,Object.class)));
			} catch (ReflectiveOperationException | RuntimeException unavailable) {return java.util.Optional.empty();}
		}
		Object read(Object receiver) throws Throwable {
			MethodHandle getter=get(receiver.getClass()).orElse(null);
			return getter==null?null:(Object)getter.invokeExact(receiver);
		}
	}
	private static final DimensionGetter FUTURE_DIM=new DimensionGetter("getFutureDimension");
	private static final DimensionGetter DIM_KEY=new DimensionGetter("getDimId");
	private static boolean guiTried;
	private static Field rightMenuF, waypointMenuF, playersMenuF;
	private static Screen legendScreen, captured;
	private static XaeroLegend legend;
	private static boolean warned;

	private StrikeZoneXaeroOverlay() {}

	public static void sync(List<StrikeZoneSnap> snaps) {
		LIVE = snaps == null ? List.of() : snaps;
		if (!ensure()) return;
		try {
			injectWaypoints(LIVE);
		} catch (Throwable ignored) {}
	}

	public static void syncRaid(BomberRaidSnap raid) {
		RAID = raid == null ? BomberRaidSnap.inactive() : raid;
		if (!ensure()) return;
		try {
			injectWaypoints(LIVE);
		} catch (Throwable ignored) {}
	}

	public static void clear() {
		captured = legendScreen = null;
		legend = null;
		LIVE = List.of();
		RAID = BomberRaidSnap.inactive();
		if (!ok) {
			OURS.clear();
			return;
		}
		try {
			injectWaypoints(List.of());
		} catch (Throwable ignored) {}
		OURS.clear();
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		boolean strike = StrikeTargetClient.any() || OURS.keySet().stream().anyMatch(k -> k >= STRIKE_ID0);
		if (LIVE.isEmpty() && (RAID == null || !RAID.active || RAID.count <= 0) && !strike) return;
		if ((mc.level.getGameTime() & 31L) != 0L) return;
		if (!ensure()) return;
		try {
			injectWaypoints(LIVE);
		} catch (Throwable ignored) {}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onXaeroMap(ScreenEvent.Render.Post event) {
		Screen screen = event.getScreen();
		if (screen == null || !GUI_MAP.equals(screen.getClass().getName())) return;
		legend = null;
		legendScreen = null;
		if ((LIVE == null || LIVE.isEmpty()) && (RAID == null || !RAID.active || RAID.count <= 0) && !CampaignClient.available()
				&& !CampaignClient.hasVenue() && DailyMissionHudCue.current()==null && !StrikeTargetClient.any() && !com.yourname.radaraddon.eventplatform.air.client.AirClient.visible()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		try {
			paintGuiMap(screen, event.getGuiGraphics(), mc, event.getMouseX(), event.getMouseY());
		} catch (Throwable error) {
			if (!warned) {
				warned = true;
				RadarAddonMod.LOGGER.warn("Xaero map overlay could not be drawn", error);
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void pressLegend(ScreenEvent.MouseButtonPressed.Pre event) {
		if (event.getButton() != 0) return;
		captured = null;
		Screen screen = event.getScreen();
		if (screen != legendScreen || legend == null || !CampaignClient.onCurrentMap(Minecraft.getInstance())
				|| !mapIsOverworld(screen) || menuOpen(screen)) return;
		if (legend.toggle(event.getMouseX(), event.getMouseY())) {
			captured = screen;
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void dragLegend(ScreenEvent.MouseDragged.Pre event) {
		if (event.getMouseButton() == 0 && event.getScreen() == captured) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void releaseLegend(ScreenEvent.MouseButtonReleased.Pre event) {
		if (event.getButton() == 0 && event.getScreen() == captured) {
			captured = null;
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void closeLegend(ScreenEvent.Closing event) {
		if (event.getScreen() == captured) captured = null;
		if (event.getScreen() == legendScreen) {
			legendScreen = null;
			legend = null;
		}
	}

	private static boolean menuOpen(Screen screen) {
		try {
			return rightMenuF != null && rightMenuF.get(screen) != null
					|| waypointMenuF != null && waypointMenuF.getBoolean(screen)
					|| playersMenuF != null && playersMenuF.getBoolean(screen);
		} catch (IllegalAccessException | IllegalArgumentException ignored) {
			return true;
		}
	}

	private static boolean ensure() {
		if (tried) return ok;
		tried = true;
		try {
			if (ModList.get() == null) {
				tried = false;
				return false;
			}
			if (!ModList.get().isLoaded("xaerominimap") && !ModList.get().isLoaded("xaeroworldmap")) {
				return false;
			}
			Class<?> wpClz = classOrNull("xaero.common.minimap.waypoints.Waypoint");
			if (wpClz == null) wpClz = classOrNull("xaero.hud.minimap.waypoint.Waypoint");
			if (wpClz == null) return false;
			wpCtor = wpClz.getConstructor(int.class, int.class, int.class, String.class, String.class, int.class, int.class, boolean.class);
			nameM = firstMethod(wpClz, "getName");
			setNameM = firstMethod(wpClz, "setName");
			setXM = firstMethod(wpClz, "setX");
			setYM = firstMethod(wpClz, "setY");
			setZM = firstMethod(wpClz, "setZ");
			setTmpM = firstMethod(wpClz, "setTemporary");
			ok = true;
			return true;
		} catch (Throwable t) {
			ok = false;
			return false;
		}
	}

	private static void injectWaypoints(List<StrikeZoneSnap> snaps) throws Exception {
		Object list = currentList();
		if (list == null) return;
		if (!(list instanceof List<?> raw)) return;
		@SuppressWarnings("unchecked")
		List<Object> wps = (List<Object>) raw;
		HashSet<Integer> keep = new HashSet<>();
		List<StrikeZoneSnap> live = snaps == null ? List.of() : snaps;
		for (StrikeZoneSnap s : live) {
			if (s == null || !s.active) continue;
			keep.add(s.id);
			upsert(wps, s);
		}
		if (RAID != null && RAID.active && RAID.count > 0) {
			keep.add(RAID_ID0);
			upsertRaidCenter(wps);
		}
		List<com.yourname.radaraddon.company.strike.StrikeTarget> strikes = StrikeTargetClient.targets();
		for (int i = 0; i < strikes.size(); i++) {
			keep.add(STRIKE_ID0 + i);
			upsertStrike(wps, STRIKE_ID0 + i, strikes.get(i));
		}
		List<Integer> drop = new ArrayList<>();
		for (Integer id : OURS.keySet()) {
			if (!keep.contains(id)) drop.add(id);
		}
		for (Integer id : drop) {
			Object wp = OURS.remove(id);
			if (wp != null) wps.remove(wp);
		}
		scrubOrphans(wps);
		requestRefresh();
	}

	private static Object currentList() {
		try {
			Object session = session();
			if (session == null) return null;
			Object mgr = firstInvoke(session, "getWaypointsManager");
			if (mgr == null) return null;
			Object world = firstInvoke(mgr, "getCurrentWorld");
			if (world == null) return null;
			Object set = firstInvoke(world, "getCurrentSet");
			if (set == null) set = firstInvoke(mgr, "getWaypoints");
			if (set == null) return null;
			Object list = firstInvoke(set, "getList");
			if (list != null) return list;
			if (set instanceof List<?>) return set;
		} catch (Throwable ignored) {}
		return null;
	}

	private static Object session() {
		try {
			Class<?> core = classOrNull("xaero.common.core.XaeroMinimapCore");
			if (core != null) {
				Object s = core.getField("currentSession").get(null);
				if (s != null) return s;
			}
		} catch (Throwable ignored) {}
		try {
			Class<?> clz = classOrNull("xaero.common.XaeroMinimapSession");
			if (clz != null) {
				Object s = clz.getMethod("getCurrentSession").invoke(null);
				if (s != null) return s;
			}
		} catch (Throwable ignored) {}
		return null;
	}

	private static void upsert(List<Object> wps, StrikeZoneSnap s) throws Exception {
		int ix = (int) Math.round(s.x);
		int iy = (int) Math.round(s.y);
		int iz = (int) Math.round(s.z);
		String label = PREFIX + s.id + " " + Math.round(s.hp) + "/" + Math.round(s.maxHp);
		Object wp = OURS.get(s.id);
		if (wp != null && !wps.contains(wp)) {
			wps.remove(wp);
			OURS.remove(s.id);
			wp = null;
		}
		if (wp != null) {
			try {
				if (setNameM != null) setNameM.invoke(wp, label);
				if (setXM != null) setXM.invoke(wp, ix);
				if (setYM != null) setYM.invoke(wp, iy);
				if (setZM != null) setZM.invoke(wp, iz);
				if (setTmpM != null) setTmpM.invoke(wp, true);
				return;
			} catch (Throwable ignored) {
				wps.remove(wp);
				OURS.remove(s.id);
			}
		}
		wp = wpCtor.newInstance(ix, iy, iz, label, "战", 14, 0, true);
		if (setTmpM != null) {
			try { setTmpM.invoke(wp, true); } catch (Throwable ignored) {}
		}
		wps.add(0, wp);
		OURS.put(s.id, wp);
	}

	private static void upsertRaidCenter(List<Object> wps) throws Exception {
		int n = Math.max(1, Math.min(BomberRaidSnap.MAX, RAID.count));
		double sx = 0.0;
		double sy = 0.0;
		double sz = 0.0;
		for (int i = 0; i < n; i++) {
			sx += RAID.x[i];
			sy += RAID.y[i];
			sz += RAID.z[i];
		}
		int ix = (int) Math.round(sx / n);
		int iy = (int) Math.round(sy / n);
		int iz = (int) Math.round(sz / n);
		String label = "轰炸机编队";
		Object wp = OURS.get(RAID_ID0);
		if (wp != null && !wps.contains(wp)) {
			wps.remove(wp);
			OURS.remove(RAID_ID0);
			wp = null;
		}
		if (wp != null) {
			try {
				if (setNameM != null) setNameM.invoke(wp, label);
				if (setXM != null) setXM.invoke(wp, ix);
				if (setYM != null) setYM.invoke(wp, iy);
				if (setZM != null) setZM.invoke(wp, iz);
				if (setTmpM != null) setTmpM.invoke(wp, true);
				return;
			} catch (Throwable ignored) {
				wps.remove(wp);
				OURS.remove(RAID_ID0);
			}
		}
		wp = wpCtor.newInstance(ix, iy, iz, label, "▲", 12, 0, true);
		if (setTmpM != null) {
			try { setTmpM.invoke(wp, true); } catch (Throwable ignored) {}
		}
		wps.add(0, wp);
		OURS.put(RAID_ID0, wp);
	}

	/** 轰炸目标航点：在框心（Y 取 64，Xaero 只用它显示高度差）。 */
	private static void upsertStrike(List<Object> wps, int id, com.yourname.radaraddon.company.strike.StrikeTarget t) throws Exception {
		int ix = (int) Math.round(t.cx), iy = 64, iz = (int) Math.round(t.cz);
		String label = PREFIX_STRIKE;
		Object wp = OURS.get(id);
		if (wp != null && !wps.contains(wp)) {
			OURS.remove(id);
			wp = null;
		}
		if (wp != null) {
			try {
				if (setNameM != null) setNameM.invoke(wp, label);
				if (setXM != null) setXM.invoke(wp, ix);
				if (setYM != null) setYM.invoke(wp, iy);
				if (setZM != null) setZM.invoke(wp, iz);
				if (setTmpM != null) setTmpM.invoke(wp, true);
				return;
			} catch (Throwable ignored) {
				wps.remove(wp);
				OURS.remove(id);
			}
		}
		wp = wpCtor.newInstance(ix, iy, iz, label, "▼", 12, 0, true);
		if (setTmpM != null) {
			try { setTmpM.invoke(wp, true); } catch (Throwable ignored) {}
		}
		wps.add(0, wp);
		OURS.put(id, wp);
	}

	private static void scrubOrphans(List<Object> wps) {
		if (nameM == null || wps == null) return;
		try {
			List<Object> kill = new ArrayList<>();
			for (Object wp : wps) {
				if (wp == null) continue;
				Object n = nameM.invoke(wp);
				String name = n == null ? "" : n.toString();
				if (!name.startsWith(PREFIX) && !name.startsWith(PREFIX_RAID) && !name.startsWith(PREFIX_STRIKE)
						&& !"轰炸机编队".equals(name)) continue;
				if (!OURS.containsValue(wp)) kill.add(wp);
			}
			for (Object wp : kill) wps.remove(wp);
		} catch (Throwable ignored) {}
	}

	private static void requestRefresh() {
		try {
			if (refreshM == null || refreshTarget == null) {
				Class<?> mods = classOrNull("xaero.map.mods.SupportMods");
				if (mods == null) return;
				Object mini = mods.getField("xaeroMinimap").get(null);
				if (mini == null) return;
				refreshM = mini.getClass().getMethod("requestWaypointsRefresh");
				refreshTarget = mini;
			}
			refreshM.invoke(refreshTarget);
		} catch (Throwable ignored) {}
	}

	private static void paintGuiMap(Screen screen, GuiGraphics g, Minecraft mc, int mouseX, int mouseY) throws Exception {
		if (g == null) return;
		if (!bindGui(screen.getClass())) return;
		boolean primary=mapIsOverworld(screen);
		boolean event=com.yourname.radaraddon.eventplatform.air.client.AirClient.visible()
				&& mapMatches(screen,mc.level.dimension());
		if (!primary && !event) return;
		double camX = camXF.getDouble(screen);
		double camZ = camZF.getDouble(screen);
		double scale = scaleF.getDouble(screen);
		if (!(scale > 1.0e-6 && Double.isFinite(scale))) return;
		// GuiMap.scale is window-pixels/block (mouse: world = (mousePx - win/2)/scale + camera).
		// GuiGraphics is GUI pixels; Xaero waypoints divide by screenScale (= Window.getGuiScale()).
		double guiScale = readGuiScale(screen, mc);
		double px = scale / guiScale;
		if (!(px > 1.0e-9 && Double.isFinite(px))) return;
		int w = screen.width;
		int h = screen.height;
		if (w < 8 || h < 8) return;
		double dimDiv = readDimDiv();
		if (!primary) {
            com.yourname.radaraddon.eventplatform.air.client.AirClient.map(g,w,h,camX,camZ,px,1);
            return;
        }
		boolean menu = menuOpen(screen);
		XaeroLegend bar = !menu && CampaignClient.onCurrentMap(mc) ? XaeroLegend.place(screen, mc.font) : null;
		boolean hover = !menu && (bar == null || !bar.contains(mouseX, mouseY));
		XaeroLabels.overlay(bar,LIVE);
		try {
			CampaignClient.paint(g, w, h, camX, camZ, px, dimDiv, hover ? mouseX : Double.NaN,
					hover ? mouseY : Double.NaN, XaeroLegend.sam(), XaeroLegend.asm());
		} finally {
			XaeroLabels.overlay(null,null);
		}
        boolean venue = CampaignClient.hasVenue();
        if (!venue) {
            com.yourname.radaraddon.campaign.client.SiegeXaeroLayer.paint(g,w,h,camX,camZ,px,dimDiv); // PL-016 S2: siege sectors, Xaero map only
            DailyMissionXaeroLayer.paint(g,w,h,camX,camZ,px,dimDiv);
            StrikeTargetXaeroLayer.paint(g,w,h,camX,camZ,px,dimDiv); // user 11-10: the bombing contract's town and box
        }
        if (event) com.yourname.radaraddon.eventplatform.air.client.AirClient.map(g,w,h,camX,camZ,px,dimDiv);
        if (venue) return;
		Font font = mc.font;
		g.enableScissor(0, 0, w, h);
		try {
			for (StrikeZoneSnap s : LIVE) {
				if (s == null || !s.active) continue;
				double mx = mapCoord(s.x, dimDiv);
				double mz = mapCoord(s.z, dimDiv);
				int sx = (int) Math.round(w * 0.5 + (mx - camX) * px);
				int sy = (int) Math.round(h * 0.5 + (mz - camZ) * px);
				int r = Math.max(8, (int) Math.round(Math.max(8.0, s.radius) * px));
				if (sx + r < 0 || sy + r < 0 || sx - r > w || sy - r > h) continue;
				final int radius = Math.min(1800,r);
				r=radius;
				// Thousands of scanline fills share one GUI batch. Flush before labels.
				g.drawManaged(() -> {
					int fillR = Math.min(radius - 2, 240);
					if (fillR >= 4) RadioCopChrome.fillDisc(g, sx, sy, fillR, 0x28E02020);
					int ring = Math.max(2, Math.min(8, radius / 16));
					RadioCopChrome.fillAnnulus(g, sx, sy, Math.max(1, radius - ring), radius, 0xE0E02020);
					RadioCopChrome.fillDisc(g, sx, sy, Math.max(3, Math.min(10, radius / 8)), 0xFFE04030);
				});
				String t = String.format("战区#%d  %.0f/%.0f", s.id, s.hp, s.maxHp);
				if (CampaignClient.onCurrentMap(mc) && sx>=0 && sx<w && sy>=0 && sy<h) {
					XaeroLabels.current().priority(g,font,t,sx,sy,Math.min(40,r+10));
					continue;
				}
				int tw = font.width(t);
				int tx = sx - tw / 2;
				int ty = sy - r - 12;
				g.fill(tx - 3, ty - 2, tx + tw + 3, ty + 10, 0xC0180808);
				g.drawString(font, t, tx, ty, 0xFFFFE8E0, false);
			}
			if (RAID != null && RAID.active && RAID.count > 0) {
				int n = Math.min(BomberRaidSnap.MAX, RAID.count);
				int[] sx = new int[n];
				int[] sy = new int[n];
				for (int i = 0; i < n; i++) {
					double mx = mapCoord(RAID.x[i], dimDiv);
					double mz = mapCoord(RAID.z[i], dimDiv);
					sx[i] = (int) Math.round(w * 0.5 + (mx - camX) * px);
					sy[i] = (int) Math.round(h * 0.5 + (mz - camZ) * px);
				}
				BomberRaidMapPaint.paint(g, font, sx, sy, n, RAID.heading, RAID.live);
			}
		} finally {
			g.disableScissor();
		}
		if (bar != null && bar.drawIfNear(g, mc.font, mouseX, mouseY, (float) (1 / guiScale))) {
			legendScreen = screen;
			legend = bar;
		}
	}

	private static boolean bindGui(Class<?> clz) {
		if (guiTried) return camXF != null && camZF != null && scaleF != null;
		guiTried = true;
		try {
			camXF = field(clz, "cameraX");
			camZF = field(clz, "cameraZ");
			scaleF = field(clz, "scale");
			screenScaleF = field(clz, "screenScale");
			rightMenuF = field(clz, "rightClickMenu");
			waypointMenuF = field(clz, "waypointMenu");
			playersMenuF = field(clz, "playersMenu");
			bindDimDiv();
			return camXF != null && camZF != null && scaleF != null;
		} catch (Throwable t) {
			return false;
		}
	}

	private static void bindDimDiv() {
		try {
			Class<?> mods = classOrNull("xaero.map.mods.SupportMods");
			if (mods == null) return;
			Object mini = mods.getField("xaeroMinimap").get(null);
			if (mini == null) return;
			dimDivM = MethodHandles.publicLookup().unreflect(mini.getClass().getMethod("getDimDiv"))
					.bindTo(mini).asType(MethodType.methodType(double.class));
		} catch (Throwable ignored) {}
	}

	private static double readGuiScale(Screen screen, Minecraft mc) {
		try {
			if (screenScaleF != null) {
				double v = screenScaleF.getDouble(screen);
				if (v > 1.0e-6 && Double.isFinite(v)) return v;
			}
		} catch (Throwable ignored) {}
		try {
			double v = mc.getWindow().getGuiScale();
			if (v > 1.0e-6 && Double.isFinite(v)) return v;
		} catch (Throwable ignored) {}
		return 1.0;
	}

	private static double readDimDiv() {
		try {
			if (dimDivM != null) {
				double d = (double)dimDivM.invokeExact();
				if (d > 1.0e-6 && Double.isFinite(d)) return d;
			}
		} catch (Throwable ignored) {}
		return 1.0;
	}

	/** Same as Xaero Waypoint.getRenderX/Z: overworld dimDiv=1 keeps world blocks; else floor(x/dimDiv)+0.5. */
	private static double mapCoord(double world, double dimDiv) {
		if (!(Double.isFinite(world))) return 0.0;
		if (Math.abs(dimDiv - 1.0) < 1.0e-6) return world;
		return Math.floor(world / dimDiv) + 0.5;
	}

	private static boolean mapIsOverworld(Screen screen) {
		return mapMatches(screen,Level.OVERWORLD);
	}

	private static boolean mapMatches(Screen screen,ResourceKey<Level> expected) {
		try {
			Object dim = FUTURE_DIM.read(screen);
			if (dim == null) return expected==Level.OVERWORLD;
			Object key = DIM_KEY.read(dim);
			if (key instanceof ResourceKey<?> rk) {
				ResourceLocation loc = rk.location();
				return loc != null && loc.equals(expected.location());
			}
		} catch (Throwable ignored) {}
		return expected==Level.OVERWORLD;
	}

	private static Field field(Class<?> clz, String name) {
		Class<?> c = clz;
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (Throwable ignored) {}
			c = c.getSuperclass();
		}
		return null;
	}

	private static Class<?> classOrNull(String name) {
		try {
			return Class.forName(name);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Method firstMethod(Class<?> clz, String... names) {
		if (clz == null) return null;
		for (String n : names) {
			for (Method m : clz.getMethods()) {
				if (n.equals(m.getName()) && m.getParameterCount() <= 1) return m;
			}
		}
		return null;
	}

	private static Object firstInvoke(Object target, String... names) {
		if (target == null) return null;
		for (String n : names) {
			try {
				Method m = target.getClass().getMethod(n);
				return m.invoke(target);
			} catch (Throwable ignored) {}
		}
		return null;
	}
}
