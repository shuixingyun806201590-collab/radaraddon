package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.client.display.DroneStationChrome;
import com.yourname.radaraddon.client.display.DroneStationTgpKeys;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;
import com.yourname.radaraddon.client.display.WingmanEoHud;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.client.worldmap.WorldMapWingmanOrders;
import com.yourname.radaraddon.client.worldmap.WorldMapWingmanTool;
import com.yourname.radaraddon.client.worldmap.WorldMapWingmanWeapons;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.AirborneRackFirePacket;
import com.yourname.radaraddon.network.DroneStationActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetGpsAimPacket;
import com.yourname.radaraddon.network.SetIffCodePacket;
import com.yourname.radaraddon.network.WingmanTacticalClickPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.WingmanFormation;
import com.yourname.radaraddon.wingman.WingmanMode;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import com.yourname.radaraddon.wingman.WingmanPower;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * 无人机站 GCS：三模式 + 巡航高 + 光电大窗。禁止内部 record。
 */
public class DroneStationScreen extends AbstractContainerScreen<DroneStationMenu> {

	private static final int STRIP_H = 26;
	private static final int LEFT_W = 176;
	private static final int STORE_H = 38;
	private static final int PIP_W = 240;
	private static final int PIP_H = 135;
	private static final int MINI_MAP_W = 200;
	private static final int MINI_MAP_H = 128;

	private final WorldMapView mapView = new WorldMapView();
	private boolean viewReady;
	private boolean dragging;
	private int dragPx;
	private int mapX;
	private int mapY;
	private int mapW;
	private int mapH;
	private int storeX;
	private int storeY;
	private int storeW;
	private int storeH;
	private int pipX;
	private int pipY;
	private int pipW;
	private int pipH;
	private int selectedStore;
	private IffXpdrPanel iff;
	private int cruiseTick;
	private long lastPipClickMs;
	private boolean eoFocus;
	private boolean eoDragging;
	private int eoDragPx;
	private boolean eoDefaulted;
	private int cmdBoxX;
	private int cmdBoxY;
	private int cmdBoxW;
	private int cmdBoxH;
	private int battBoxX;
	private int battBoxY;
	private int battBoxW;
	private int battBoxH;

	public DroneStationScreen(DroneStationMenu menu, Inventory inv, Component title) {
		super(menu, inv, title);
		this.imageWidth = 420;
		this.imageHeight = 292;
		this.inventoryLabelY = 10000;
		this.titleLabelY = 10000;
	}

	@Override
	protected void init() {
		int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.96f, 560, 340);
		this.imageWidth = wh[0];
		this.imageHeight = wh[1];
		super.init();
		if (!eoDefaulted && airborneMask() != 0) {
			eoFocus = true;
			eoDefaulted = true;
		}
		int x = this.leftPos + 8;
		int stripBot = this.topPos + 22 + WingmanFormation.MAX_SLOTS * STRIP_H + 4;
		int mw = 52;
		int mh = 16;
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x, stripBot, mw, mh,
				Component.literal("静默"),
				b -> setProfile(WingmanPodProfile.CRUISE),
				() -> menu.profileOrd == WingmanPodProfile.CRUISE.ordinal()));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x + 56, stripBot, mw, mh,
				Component.literal("打击"),
				b -> setProfile(WingmanPodProfile.STRIKE),
				() -> menu.profileOrd == WingmanPodProfile.STRIKE.ordinal()));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x + 112, stripBot, mw, mh,
				Component.literal("僚机"),
				b -> setProfile(WingmanPodProfile.LOYAL),
				() -> menu.profileOrd == WingmanPodProfile.LOYAL.ordinal()));
		cmdBoxX = x + 24;
		cmdBoxY = stripBot + 20;
		cmdBoxW = LEFT_W - 8 - 48;
		cmdBoxH = 28;
		battBoxX = x;
		battBoxY = cmdBoxY + 30;
		battBoxW = LEFT_W - 8;
		battBoxH = 22;
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x, cmdBoxY + 6, 22, 16,
				Component.literal("-"),
				b -> nudgeCruise(hasShiftDown() ? -16 : -4)));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x + LEFT_W - 8 - 22, cmdBoxY + 6, 22, 16,
				Component.literal("+"),
				b -> nudgeCruise(hasShiftDown() ? 16 : 4)));
		int y = battBoxY + battBoxH + 4;
		int w = 76;
		int h = 16;
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x, y, w, h,
				Component.literal("认领"),
				b -> RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.CLAIM))));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x + 80, y, w, h,
				Component.literal("返航"),
				b -> RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.MODE,
								WingmanMode.RTB.ordinal())),
				() -> menu.mode == WingmanMode.RTB));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x, y + 18, w, h,
				Component.literal("降落"),
				b -> RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.LAND))));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x + 80, y + 18, w, h,
				Component.literal("补弹"),
				b -> RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.REARM))));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x, y + 36, w, h,
				Component.literal("全选"),
				b -> RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.SELECT_MASK,
								airborneMask()))));
		this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x + 80, y + 36, w, h,
				Component.literal("起飞"),
				b -> RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.LAUNCH))));
		iff = new IffXpdrPanel().create(this.font, this::commitIff);
		this.addRenderableWidget(iff.box);
		this.addRenderableWidget(iff.setBtn);
		this.addRenderableWidget(iff.clrBtn);
		iff.layout(this.leftPos + 8, this.topPos + this.imageHeight - 22);
		mapView.pxPerBlock = 1.0;
	}

	private void setProfile(WingmanPodProfile profile) {
		RadarAddonNetwork.INSTANCE.sendToServer(new DroneStationActionPacket(
				menu.getBlockPos(), DroneStationActionPacket.Action.POD_PROFILE, profile.ordinal()));
	}

	private void commitIff() {
		if (iff == null) return;
		RadarAddonNetwork.sendToServer(new SetIffCodePacket(menu.getBlockPos(), iff.parseCode()));
	}

	private int airborneMask() {
		int mask = 0;
		for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
			WingmanStripSnap snap = i < menu.strips.size() ? menu.strips.get(i) : WingmanStripSnap.EMPTY;
			if (snap != null && snap.airborne()) mask |= 1 << i;
		}
		return mask;
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		if (!eoDefaulted && airborneMask() != 0) {
			eoFocus = true;
			eoDefaulted = true;
		}
		tickCruiseKeys();
		DroneStationTgpKeys.tickAim(menu.getBlockPos());
	}

	private void tickCruiseKeys() {
		if (this.minecraft == null || this.minecraft.getWindow() == null) return;
		if (iff != null && iff.box != null && iff.box.isFocused()) return;
		cruiseTick++;
		if (cruiseTick % 3 != 0) return;
		long win = this.minecraft.getWindow().getWindow();
		int delta = 0;
		if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_Q)) delta -= 4;
		if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_E)) delta += 4;
		if (delta == 0) return;
		nudgeCruise(delta);
	}

	private void nudgeCruise(int delta) {
		RadarAddonNetwork.INSTANCE.sendToServer(
				new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.CRUISE_ALT, delta));
	}

	public boolean isEoFocus() {
		return eoFocus;
	}

	public boolean eoSlewing() {
		return eoDragging;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (iff != null && iff.box != null && iff.box.isFocused()) {
			return super.keyPressed(key, scan, mods);
		}
        layoutMap();
        if(DroneStationTgpKeys.keyPressed(menu,key,scan,pipX,pipY,pipW,pipH,v->selectedStore=v))return true;
		if (key == GLFW.GLFW_KEY_TAB) {
			eoFocus = !eoFocus;
			return true;
		}
		if (key == GLFW.GLFW_KEY_C) {
			WingmanPodProfile n = WingmanPodProfile.byOrdinal(menu.profileOrd).next();
			setProfile(n);
			hint(n.labelZh);
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public void removed() {
		DroneStationTgpKeys.onClosed(menu.getBlockPos());
		WingmanEoFeedCapture.clear();
		super.removed();
	}

	@Override
	protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
		DroneStationChrome.drawWindow(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
		DroneStationChrome.drawRail(g, this.leftPos + 6, this.topPos + 20, LEFT_W - 4, this.imageHeight - 44);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float partial) {
		this.renderBackground(g);
		super.render(g, mx, my, partial);
		g.drawString(this.font, Component.translatable("container.radaraddon.drone_station"),
				this.leftPos + 12, this.topPos + 6, RadarGuiTheme.C_ACCENT, false);
		if (iff != null) {
			iff.syncFrom(menu.iffCode);
			iff.draw(g, this.font, menu.iffCode);
		}
		int stripX = this.leftPos + 8;
		int stripY = this.topPos + 22;
		int stripW = LEFT_W - 8;
		for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
			int y = stripY + i * STRIP_H;
			WingmanStripSnap snap = i < menu.strips.size() ? menu.strips.get(i) : WingmanStripSnap.EMPTY;
			boolean inMask = (menu.selectedMask & (1 << i)) != 0;
			int bg = stripBg(snap, inMask);
			int fg = stripFg(snap, inMask);
			g.fill(stripX, y, stripX + stripW, y + STRIP_H - 1, bg);
			int bar = switch (snap == null ? WingmanStripSnap.PHASE_EMPTY : snap.phase) {
				case WingmanStripSnap.PHASE_AIR -> 0xFF40C060;
				case WingmanStripSnap.PHASE_DECK, WingmanStripSnap.PHASE_RTB -> 0xFFFFC040;
				case WingmanStripSnap.PHASE_LOST -> 0xFFFF5050;
				default -> 0xFF445566;
			};
			g.fill(stripX, y, stripX + 4, y + STRIP_H - 1, bar);
			if (inMask) {
				g.fill(stripX + 4, y, stripX + 6, y + STRIP_H - 1, 0xFFFFD060);
			}
			g.drawString(this.font, cardLine1(snap, i), stripX + 8, y + 2, fg, false);
			g.drawString(this.font, cardLine2(snap), stripX + 8, y + 11, fg, false);
			drawStripBatt(g, snap, stripX + 8, y + STRIP_H - 6, stripW - 12);
		}
		double cmd = cmdAlt();
		DroneStationChrome.drawCmdBox(g, this.font, cmdBoxX, cmdBoxY, cmdBoxW, cmdBoxH, cmd);
		WingmanStripSnap sel = selectedAirSnap();
		DroneStationChrome.drawBattBox(g, this.font, battBoxX, battBoxY, battBoxW, battBoxH,
				sel == null ? 0 : sel.energyPct, sel == null ? 0 : sel.powerFlags,
				sel != null && sel.alive);
		layoutMap();
		centerOnStrips();
		if (eoFocus) {
			paintEo(g);
			paintMap(g, mx, my);
			WorldMapWingmanWeapons.drawStores(g, this.font, storeX, storeY, storeW, storeH,
					menu.getBlockPos(), selectedStore);
		} else {
			paintMap(g, mx, my);
			WorldMapWingmanWeapons.drawStores(g, this.font, storeX, storeY, storeW, storeH,
					menu.getBlockPos(), selectedStore);
			paintEo(g);
		}
		g.drawString(this.font, "F锁/前往  G解锁  L照射  N热像  T稳像  1-6挂架  滚轮变焦",
				this.leftPos + LEFT_W, this.topPos + this.imageHeight - 12, RadarGuiTheme.C_MUTED, false);
		this.renderTooltip(g, mx, my);
	}

	private void paintEo(GuiGraphics g) {
		WingmanEoFeedCapture.draw(g, pipX, pipY, pipW, pipH);
		g.fill(pipX, pipY, pipX + pipW, pipY + pipH, DroneStationChrome.profileTint(menu.profileOrd));
		RadarGuiTheme.drawScanlines(g, pipX, pipY, pipW, pipH);
		WingmanEoHud.draw(g, this.font, pipX, pipY, pipW, pipH, menu);
		DroneStationChrome.drawTgpFrame(g, pipX, pipY, pipW, pipH, menu.profileOrd);
	}

	private double cmdAlt() {
		if (Double.isFinite(menu.cruiseAlt)) return menu.cruiseAlt;
		for (int i = 0; i < menu.strips.size(); i++) {
			if ((menu.selectedMask & (1 << i)) == 0) continue;
			WingmanStripSnap s = menu.strips.get(i);
			if (s != null && s.alive) return s.alt;
		}
		return Double.NaN;
	}

	private void paintMap(GuiGraphics g, int mx, int my) {
		boolean aesa = selectedHasAesa();
		Set<Long> ids = new HashSet<>();
		long own = WorldMapShips.ownId();
		if (own > 0L) ids.add(own);
		if (aesa) {
			SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
			if (feed != null && feed.targets != null) {
				for (var t : feed.targets) {
					if (t != null && t.shipId() != 0L) ids.add(t.shipId());
				}
			}
		}
		WorldMapApi.paint(g, mapX, mapY, mapW, mapH, mapView, mx, my, ids::contains);
		WorldMapWingmanOrders.draw(g, this.font, mapX, mapY, mapW, mapH, mapView, mx, my, WorldMapWingmanTool.GOTO);
		WorldMapWingmanWeapons.drawContacts(g, this.font, mapView, mapX, mapY, mapW, mapH, menu.getBlockPos());
		long lock = WorldMapWingmanWeapons.lockId(menu.getBlockPos());
		WorldMapWingmanWeapons.drawLock(g, mapView, mapX, mapY, mapW, mapH, lock);
		if (!aesa) {
			g.drawString(this.font, "NO AESA  需 radaraddon:aesa_array", mapX + 6, mapY + 6,
					RadarGuiTheme.C_MUTED, false);
		}
		Vec3 mapHit = mapView.screenToWorld(mx, my, mapX, mapY, mapW, mapH);
		if (mapHit != null && mapH > 48) {
			String elevation = WorldMapApi.elevationAt(Mth.floor(mapHit.x), Mth.floor(mapHit.z));
			g.fill(mapX + 3, mapY + mapH - 15, mapX + mapW - 3, mapY + mapH - 2, 0xCF101B26);
			g.drawString(font, font.plainSubstrByWidth(elevation, Math.max(0, mapW - 12)),
					mapX + 6, mapY + mapH - 12, RadarGuiTheme.C_MUTED, false);
		}
	}

	@Override
	public boolean mouseClicked(double mx, double my, int btn) {
		if (btn == 0 && iff != null && iff.clickDigits(this, mx, my)) {
			return true;
		}
		layoutMap();
		int imx = (int) mx;
		int imy = (int) my;
		if (btn == 0) {
			int altDelta = WingmanEoHud.hitAltDelta(imx, imy);
			if (altDelta != 0) {
				blurIff();
				nudgeCruise(altDelta);
				return true;
			}
		}
		boolean mapHit = inMap(mx, my);
		boolean pipHit = inPip(mx, my);
        if(pipHit && DroneStationTgpKeys.mousePressed(menu,btn))return true;
		if (btn == 0 && pipHit && (!eoFocus || !mapHit)) {
			blurIff();
			eoFocus = true;
			long now = System.currentTimeMillis();
			if (now - lastPipClickMs < 350L) {
				RadarAddonNetwork.INSTANCE.sendToServer(
						new DroneStationActionPacket(menu.getBlockPos(), DroneStationActionPacket.Action.OPEN_EO));
				lastPipClickMs = now;
				return true;
			}
			lastPipClickMs = now;
			eoDragging = true;
			eoDragPx = 0;
			return true;
		}
		int stripX = this.leftPos + 8;
		int stripY = this.topPos + 22;
		int stripW = LEFT_W - 8;
		if (btn == 0 && mx >= stripX && mx <= stripX + stripW) {
			int idx = (int) ((my - stripY) / STRIP_H);
			if (idx >= 0 && idx < WingmanFormation.MAX_SLOTS) {
				blurIff();
				if (hasShiftDown()) {
					int mask = menu.selectedMask ^ (1 << idx);
					if (mask == 0) mask = 1 << idx;
					RadarAddonNetwork.INSTANCE.sendToServer(
							new DroneStationActionPacket(menu.getBlockPos(),
									DroneStationActionPacket.Action.SELECT_MASK, mask));
				} else {
					RadarAddonNetwork.INSTANCE.sendToServer(
							new DroneStationActionPacket(menu.getBlockPos(),
									DroneStationActionPacket.Action.SELECT, idx));
				}
				return true;
			}
		}
		if (btn == 0) {
			if (WorldMapWingmanWeapons.hitFire(imx, imy, storeX, storeY, storeW, storeH)) {
				fireSelectedStore();
				return true;
			}
			int hit = WorldMapWingmanWeapons.hitStore(imx, imy, storeX, storeY, storeW, storeH, menu.getBlockPos());
			if (hit >= 0) {
				selectedStore = hit;
				return true;
			}
		}
		if (mapHit) {
			blurIff();
			dragging = true;
			dragPx = 0;
			return true;
		}
		return super.mouseClicked(mx, my, btn);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (eoDragging) {
            DroneStationTgpKeys.control(menu);
			WingmanEoFeedCapture.slewPixels(dx, dy, pipW, pipH);
			eoDragPx += (int) Math.abs(dx) + (int) Math.abs(dy);
			return true;
		}
		if (dragging) {
			mapView.panPixels(dx, dy);
			dragPx += (int) Math.abs(dx) + (int) Math.abs(dy);
			if (dragPx >= 8) eoFocus = false;
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (eoDragging) {
			int dragged = eoDragPx;
			eoDragging = false;
			eoDragPx = 0;
			if (button == 0 && dragged < 8) clickSpi(mx, my);
			return true;
		}
		boolean was = dragging;
		int dragged = dragPx;
		dragging = false;
		dragPx = 0;
		if (!was) return super.mouseReleased(mx, my, button);
		if (dragged >= 8) return true;
		layoutMap();
		if (mx < mapX || my < mapY || mx >= mapX + mapW || my >= mapY + mapH) {
			return super.mouseReleased(mx, my, button);
		}
		if (inPip(mx, my) && !inMap(mx, my)) {
			return true;
		}
		if (button == 1) {
			Vec3 hit = mapView.screenToWorld(mx, my, mapX, mapY, mapW, mapH);
			Vec3 at = orderPoint(hit);
			if (at == null) return true;
			eoFocus = false;
			hint(orderHint(String.format("盘旋 %.0f,%.0f", at.x, at.z), at));
			RadarAddonNetwork.INSTANCE.sendToServer(
					new WingmanTacticalClickPacket(menu.getBlockPos(), at.x, at.y, at.z, false));
			return true;
		}
		if (button != 0) return true;
		boolean aesa = selectedHasAesa();
		if (!aesa) {
			long ghost = WorldMapShips.pick(mapView, mapX, mapY, mapW, mapH, mx, my, 10, 16);
			if (ghost != 0L) {
				hint("需要机载 AESA 阵列才能探测舰船");
				return true;
			}
		}
		long ship = WorldMapWingmanWeapons.pickShip(
				menu.getBlockPos(), mapView, mapX, mapY, mapW, mapH, mx, my, true);
		if (ship != 0L) {
			eoFocus = true;
			WingmanEoFeedCapture.armFollowLock();
			hint("锁舰 #" + ship);
			RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.ship(menu.getBlockPos(), ship));
			return true;
		}
		Vec3 hit = mapView.screenToWorld(mx, my, mapX, mapY, mapW, mapH);
		Vec3 at = orderPoint(hit);
		if (at == null) return true;
		if (hasShiftDown()) {
			eoFocus = false;
			hint(orderHint(String.format("前出 %.0f,%.0f", at.x, at.z), at));
			RadarAddonNetwork.INSTANCE.sendToServer(
					new WingmanTacticalClickPacket(menu.getBlockPos(), at.x, at.y, at.z, true));
			return true;
		}
		eoFocus = false;
		hint(orderHint(String.format("前往 %.0f,%.0f", at.x, at.z), at));
		RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.point(menu.getBlockPos(), at));
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double delta) {
		layoutMap();
        if(inPip(mx,my)||WorldMapWingmanWeapons.inBar((int)mx,(int)my,storeX,storeY,storeW,storeH)){
            if(hasShiftDown()){
                selectedStore=WorldMapWingmanWeapons.cycle(menu.getBlockPos(),selectedStore,delta>0?-1:1);
                DroneStationTgpKeys.select(menu,selectedStore);
            }else{
                DroneStationTgpKeys.control(menu);WingmanEoFeedCapture.zoom(delta);
            }
            return true;
        }
        if(inMap(mx,my)){
            mapView.zoomAt(mx,my,mapX,mapY,mapW,mapH,delta>0?1.15:1.0/1.15);return true;
        }
		return super.mouseScrolled(mx, my, delta);
	}

	private void clickSpi(double mx, double my) {
        Vec3 dir=WingmanEoFeedCapture.pixelDir(mx,my,pipX,pipY,pipW,pipH);
        if(WingmanEoFeedCapture.tip()==null||dir.lengthSqr()<1e-8)return;
        WingmanEoFeedCapture.lookDirAsGimbal(dir);
        DroneStationTgpKeys.track(menu);eoFocus=true;hint("光电捕获请求");
    }

	private void fireSelectedStore() {
		BlockPos station = menu.getBlockPos();
		AirbornePylonSnap pylon = WorldMapWingmanWeapons.selectedPylon(station, selectedStore);
		if (pylon == null || pylon.pos() == null) {
			RadarAddonNetwork.INSTANCE.sendToServer(
					new DroneStationActionPacket(station, DroneStationActionPacket.Action.CONFIRM_FIRE));
			return;
		}
        if(com.yourname.radaraddon.LaserPodRackScan.isOpticalSeekerKind(pylon.kind())
                ||com.yourname.radaraddon.LaserPodRackScan.isOpticalMitlKind(pylon.kind())||pylon.kind()==9){
            DroneStationTgpKeys.fire(menu,selectedStore);hint("光电发射请求");return;
        }
		long lock = WorldMapWingmanWeapons.lockId(station);
		RadarAddonNetwork.INSTANCE.sendToServer(new AirborneRackFirePacket(station, pylon.pos(), lock, pylon.rail, pylon.kind()));
		hint("发射指令");
	}

	private Vec3 orderPoint(Vec3 hit) {
		if (hit == null) return null;
		double y = cmdAlt();
		if (Double.isNaN(y)) {
			int wx = Mth.floor(hit.x), wz = Mth.floor(hit.z);
			if (!WorldMapApi.heightKnownAt(wx, wz)) {
				hint("地高未知，请填写飞行高度");
				return null;
			}
			y = WorldMapApi.heightAt(wx, wz) + 12.0;
		}
		return new Vec3(hit.x, y, hit.z);
	}

	private String orderHint(String message, Vec3 point) {
		if (!Double.isNaN(cmdAlt())) return message;
		int quality = WorldMapApi.qualityAt(Mth.floor(point.x), Mth.floor(point.z));
		return quality == 2 ? message + " · 预测地高，请留足余量"
				: quality < 4 ? message + " · 参考地高" : message;
	}

	private void layoutMap() {
		int bodyX = this.leftPos + LEFT_W;
		int bodyY = this.topPos + 22;
		int bodyW = this.imageWidth - LEFT_W - 10;
		int bodyH = this.imageHeight - 36;
		storeH = STORE_H;
		storeX = bodyX;
		storeY = bodyY + Math.max(0, bodyH - storeH);
		storeW = bodyW;
		int visH = Math.max(8, storeY - bodyY - 4);
		if (eoFocus) {
			pipX = bodyX;
			pipY = bodyY;
			pipW = bodyW;
			pipH = visH;
			mapW = Math.min(MINI_MAP_W, Math.max(96, bodyW / 3));
			mapH = Math.min(MINI_MAP_H, Math.max(64, visH / 3));
			mapX = pipX + Math.max(0, pipW - mapW - 6);
			mapY = pipY + 6;
		} else {
			mapX = bodyX;
			mapY = bodyY;
			mapW = bodyW;
			mapH = visH;
			pipW = Math.max(PIP_W, Math.min(280, Math.max(240, bodyW / 2)));
			pipH = Math.max(PIP_H, Math.min(158, Math.max(135, visH / 2)));
			pipX = mapX + Math.max(0, mapW - pipW - 6);
			pipY = mapY + Math.max(6, mapH - pipH - 6);
		}
	}

	private void blurIff() {
		if (iff != null && iff.box != null) iff.box.setFocused(false);
		this.setFocused(null);
	}

	private boolean inPip(double mx, double my) {
		return mx >= pipX && my >= pipY && mx < pipX + pipW && my < pipY + pipH;
	}

	private boolean inMap(double mx, double my) {
		return mx >= mapX && my >= mapY && mx < mapX + mapW && my < mapY + mapH;
	}

	private void centerOnStrips() {
		if (viewReady) return;
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < menu.strips.size(); i++) {
				boolean prefer = (menu.selectedMask & (1 << i)) != 0;
				if (pass == 0 && !prefer) continue;
				WingmanStripSnap s = menu.strips.get(i);
				if (s == null || s.phase == WingmanStripSnap.PHASE_EMPTY) continue;
				if (s.alive || s.phase == WingmanStripSnap.PHASE_DECK || s.phase == WingmanStripSnap.PHASE_LOST) {
					mapView.center(s.x, s.z);
					mapView.pxPerBlock = 1.0;
					viewReady = true;
					return;
				}
			}
		}
	}

	private boolean selectedHasAesa() {
		for (int i = 0; i < menu.strips.size(); i++) {
			if ((menu.selectedMask & (1 << i)) == 0) continue;
			WingmanStripSnap s = menu.strips.get(i);
			if (s != null && s.hasAesa()) return true;
		}
		int sel = menu.selected;
		if (sel >= 0 && sel < menu.strips.size()) {
			WingmanStripSnap s = menu.strips.get(sel);
			if (s != null && s.hasAesa()) return true;
		}
		return false;
	}

	private void hint(String msg) {
		if (this.minecraft != null && this.minecraft.player != null) {
			this.minecraft.player.displayClientMessage(Component.literal("§a" + msg), true);
		}
	}

	private WingmanStripSnap selectedAirSnap() {
		for (int i = 0; i < menu.strips.size(); i++) {
			if ((menu.selectedMask & (1 << i)) == 0) continue;
			WingmanStripSnap s = menu.strips.get(i);
			if (s != null && s.alive) return s;
		}
		int sel = menu.selected;
		if (sel >= 0 && sel < menu.strips.size()) {
			WingmanStripSnap s = menu.strips.get(sel);
			if (s != null && s.alive) return s;
		}
		return WingmanStripSnap.EMPTY;
	}

	private static void drawStripBatt(GuiGraphics g, WingmanStripSnap snap, int x, int y, int w) {
		if (snap == null || !snap.alive || w < 8) return;
		g.fill(x, y, x + w, y + 3, 0xFF102018);
		int fill = Mth.clamp(snap.energyPct, 0, 100) * w / 100;
		if ((snap.powerFlags & WingmanPower.FLAG_BATT) == 0) {
			g.fill(x, y, x + w, y + 3, 0xFF442020);
			return;
		}
		if (fill > 0) {
			g.fill(x, y, x + fill, y + 3, DroneStationChrome.battBarCol(snap.energyPct, snap.powerFlags));
		}
	}

	private static String cardLine1(WingmanStripSnap snap, int slot) {
		if (snap == null || snap.phase == WingmanStripSnap.PHASE_EMPTY) {
			return "WM-" + (slot + 1) + "  ——";
		}
		return "WM-" + (slot + 1) + "  " + snap.phaseZh();
	}

	private String cardLine2(WingmanStripSnap snap) {
		if (snap == null || !snap.alive) return "CMD —  HDG —";
		double cmd = Double.isFinite(menu.cruiseAlt) ? menu.cruiseAlt : snap.alt;
		return String.format("CMD %3.0f  HDG %03.0f  %s", cmd, (double) snap.hdg, battLine(snap));
	}

	private static String battLine(WingmanStripSnap snap) {
		if ((snap.powerFlags & WingmanPower.FLAG_BATT) == 0) return "无蓄电池";
		if ((snap.powerFlags & WingmanPower.FLAG_DRIVE) == 0) return "无动力";
		return "BAT " + snap.energyPct + "%";
	}

	private static int stripBg(WingmanStripSnap snap, boolean inMask) {
		int base = switch (snap == null ? WingmanStripSnap.PHASE_EMPTY : snap.phase) {
			case WingmanStripSnap.PHASE_AIR -> 0x66081C10;
			case WingmanStripSnap.PHASE_DECK, WingmanStripSnap.PHASE_RTB -> 0xAA3A2A08;
			case WingmanStripSnap.PHASE_LOST -> 0xAA2A0808;
			default -> 0x44080808;
		};
		return inMask ? (base | 0x33000000) : base;
	}

	private static int stripFg(WingmanStripSnap snap, boolean inMask) {
		if (inMask) return 0xFFFFD060;
		return switch (snap == null ? WingmanStripSnap.PHASE_EMPTY : snap.phase) {
			case WingmanStripSnap.PHASE_AIR -> 0xFF60E080;
			case WingmanStripSnap.PHASE_DECK, WingmanStripSnap.PHASE_RTB -> 0xFFFFC040;
			case WingmanStripSnap.PHASE_LOST -> 0xFFFF6060;
			default -> RadarGuiTheme.C_MUTED;
		};
	}
}
