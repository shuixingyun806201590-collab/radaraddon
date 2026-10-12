package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.island.AiIslandOps;
import com.yourname.radaraddon.island.AiIslandSnapshot;
import com.yourname.radaraddon.network.AiIslandActionPacket;
import com.yourname.radaraddon.network.AiIslandApplyPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** OP 编辑 TAOV AI 岛屿 SavedData。专用服不加载此类。 */
public class AiIslandEditorScreen extends Screen {

	private enum Tab { OVERVIEW, ECON, ATTR, BUILD, OUTPUT, QUICK }

	private AiIslandSnapshot snap;
	private Tab tab = Tab.OVERVIEW;
	private int W = 520, H = 320, left, top;
	private int selected = 0;
	private int listScroll;
	private boolean skipHarvest;

	private final Map<String, EditBox> boxes = new LinkedHashMap<>();
	private final java.util.List<Button> quickBtns = new java.util.ArrayList<>();
	private final java.util.List<Button> fillBtns = new java.util.ArrayList<>();
	private Button btnStatus, btnIndustry, btnDockEmpty, btnDockOrder, btnRestore, btnMineFill;

	public AiIslandEditorScreen(AiIslandSnapshot snapshot) {
		super(Component.literal("AI 岛屿编辑器"));
		this.snap = snapshot == null ? new AiIslandSnapshot() : snapshot;
	}

	public void applySnapshot(AiIslandSnapshot snapshot) {
		if (snapshot == null) return;
		harvest();
		long keepKey = selectedKey();
		this.snap = snapshot;
		selected = 0;
		for (int i = 0; i < snap.buildings.size(); i++) {
			if (snap.buildings.get(i).key == keepKey) {
				selected = i;
				break;
			}
		}
		skipHarvest = true;
		rebuildGui();
		skipHarvest = false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		rebuildGui();
	}

	private void rebuildGui() {
		if (!skipHarvest) harvest();
		int[] fit = RadarGuiTheme.fitWindow(width, height, 0.94f, 500, 300);
		W = fit[0];
		H = fit[1];
		left = (width - W) / 2;
		top = (height - H) / 2;
		clearWidgets();
		boxes.clear();
		btnStatus = btnIndustry = btnDockEmpty = btnDockOrder = btnRestore = btnMineFill = null;

		int tx = left + 8;
		int ty = top + RadarGuiTheme.HEADER_H + 4;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(tx, ty, 48, 16, Component.literal("概况"),
				b -> setTab(Tab.OVERVIEW), () -> tab == Tab.OVERVIEW));
		tx += 52;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(tx, ty, 48, 16, Component.literal("经济"),
				b -> setTab(Tab.ECON), () -> tab == Tab.ECON));
		tx += 52;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(tx, ty, 48, 16, Component.literal("属性"),
				b -> setTab(Tab.ATTR), () -> tab == Tab.ATTR));
		tx += 52;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(tx, ty, 48, 16, Component.literal("建筑"),
				b -> setTab(Tab.BUILD), () -> tab == Tab.BUILD));
		tx += 52;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(tx, ty, 48, 16, Component.literal("产出"),
				b -> setTab(Tab.OUTPUT), () -> tab == Tab.OUTPUT));
		tx += 52;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(tx, ty, 48, 16, Component.literal("快捷"),
				b -> setTab(Tab.QUICK), () -> tab == Tab.QUICK));

		addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + W - 200, top + H - 24, 56, 16,
				Component.literal("保存"), b -> save()));
		addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 138, top + H - 24, 56, 16,
				Component.literal("刷新"), b -> act(AiIslandOps.Action.REFRESH)));
		addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 76, top + H - 24, 64, 16,
				Component.literal("关闭"), b -> onClose()));

		int fy = top + RadarGuiTheme.HEADER_H + 26;
		int lx = left + 12;
		int rx = left + W / 2 + 8;
		int colW = Math.min(140, W / 2 - 28);

		box("name", lx, fy, colW, snap.name, 48);
		box("secondName", lx, fy + 28, colW, snap.secondName, 48);
		box("structure", lx, fy + 56, Math.min(200, W - 40), snap.structure, 64);
		box("timeLeft", rx, fy, 70, itoa(snap.timeLeft), 8);
		box("range", rx, fy + 28, 70, itoa(snap.range), 8);
		box("affectRange", rx, fy + 56, 70, itoa(snap.affectRange), 8);
		btnStatus = addRenderableWidget(new RadarGuiTheme.StyledButton(rx, fy + 84, 90, 16,
				Component.literal("状态 " + snap.status), b -> cycleStatus()));
		btnRestore = addRenderableWidget(new RadarGuiTheme.StyledButton(lx, fy + 84, 110, 16,
				Component.literal("从蓝图复原"), b -> act(AiIslandOps.Action.RESTORE_STRUCTURE)));
		if (btnRestore != null) btnRestore.active = snap.structureTemplateReady;

		box("islandLevel", lx, fy, 70, itoa(snap.islandLevel), 4);
		box("vault", lx, fy + 28, 90, itoa(snap.vault), 10);
		box("food", lx, fy + 56, 90, ftoa(snap.food), 12);
		box("friendliness", rx, fy, 90, ftoa(snap.friendliness), 12);
		box("productivity", rx, fy + 28, 90, ftoa(snap.productivity), 12);
		box("development", rx, fy + 56, 90, ftoa(snap.development), 12);
		box("progress", lx, fy + 84, 90, ftoa(snap.progress), 12);
		box("buildingMaterial", lx, fy + 112, 90, ftoa(snap.buildingMaterial), 12);
		box("luxury", rx, fy + 84, 90, ftoa(snap.luxury), 12);
		box("mechanicalParts", rx, fy + 112, 90, ftoa(snap.mechanicalParts), 12);
		box("shipSteel", lx, fy + 140, 90, ftoa(snap.shipSteel), 12);

		int ox = left + 12;
		int onbt = Math.max(160, W - 200);
		box("outBmName", ox + 44, fy, 90, snap.outBmName, 80);
		box("outBmNbt", ox + 44, fy + 16, onbt, snap.outBmNbt, 8192);
		box("outLuxName", ox + 44, fy + 48, 90, snap.outLuxName, 80);
		box("outLuxNbt", ox + 44, fy + 64, onbt, snap.outLuxNbt, 8192);
		box("outMpName", ox + 44, fy + 96, 90, snap.outMpName, 80);
		box("outMpNbt", ox + 44, fy + 112, onbt, snap.outMpNbt, 8192);
		box("outSsName", ox + 44, fy + 144, 90, snap.outSsName, 80);
		box("outSsNbt", ox + 44, fy + 160, onbt, snap.outSsNbt, 8192);
		for (String nid : new String[] {"outBmNbt", "outLuxNbt", "outMpNbt", "outSsNbt"}) {
			EditBox nb = boxes.get(nid);
			if (nb != null) nb.setFilter(s -> true);
		}
		for (String nid : new String[] {"outBmNbt", "outLuxNbt", "outMpNbt", "outSsNbt"}) {
			EditBox nb = boxes.get(nid);
			if (nb != null) nb.setFilter(s -> true);
		}

		fillBtns.clear();
		fillBtns.add(addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 88, fy, 76, 14,
				Component.literal("手持填入"), b -> fillFromHand("outBmName", "outBmNbt"))));
		fillBtns.add(addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 88, fy + 48, 76, 14,
				Component.literal("手持填入"), b -> fillFromHand("outLuxName", "outLuxNbt"))));
		fillBtns.add(addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 88, fy + 96, 76, 14,
				Component.literal("手持填入"), b -> fillFromHand("outMpName", "outMpNbt"))));
		fillBtns.add(addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 88, fy + 144, 76, 14,
				Component.literal("手持填入"), b -> fillFromHand("outSsName", "outSsNbt"))));

		box("aggressiveness", lx, fy, 90, ftoa(snap.aggressiveness), 12);
		box("attractiveness", lx, fy + 28, 90, ftoa(snap.attractiveness), 12);
		box("foodResource", rx, fy, 90, ftoa(snap.foodResource), 12);
		box("oreResource", rx, fy + 28, 90, ftoa(snap.oreResource), 12);
		box("maxLevel", lx, fy + 56, 70, itoa(snap.maxLevel), 4);

		AiIslandSnapshot.Building b = selectedBuilding();
		box("bLevel", rx, fy, 50, itoa(b == null ? 0 : b.level), 4);
		box("bProgress", rx, fy + 28, 70, ftoa(b == null ? 0 : b.progress), 12);
		box("harborSize", rx, fy + 56, 50, itoa(b == null ? 0 : b.harborSize), 4);
		box("fighters", rx, fy + 56, 50, ftoa(b == null ? 0 : b.fighters), 10);
		box("attackers", rx, fy + 84, 50, ftoa(b == null ? 0 : b.attackers), 10);
		box("bombers", rx, fy + 112, 50, ftoa(b == null ? 0 : b.bombers), 10);
		box("fighterSize", rx + 70, fy + 56, 50, ftoa(b == null ? 0 : b.fighterSize), 10);
		box("attackerSize", rx + 70, fy + 84, 50, ftoa(b == null ? 0 : b.attackerSize), 10);
		box("bomberSize", rx + 70, fy + 112, 50, ftoa(b == null ? 0 : b.bomberSize), 10);
		box("dockComplete", rx, fy + 56, 70, ftoa(b == null ? 0 : b.dockComplete), 12);
		btnIndustry = addRenderableWidget(new RadarGuiTheme.StyledButton(rx, fy + 56, 110, 16,
				Component.literal(b == null || b.industry.isEmpty() ? "产业 —" : b.industry),
				btn -> cycleIndustry()));
		btnDockEmpty = addRenderableWidget(new RadarGuiTheme.StyledButton(rx, fy + 84, 70, 16,
				Component.literal(b != null && b.dockEmpty ? "空坞 ON" : "空坞 OFF"),
				btn -> toggleDockEmpty()));
		btnDockOrder = addRenderableWidget(new RadarGuiTheme.StyledButton(rx + 76, fy + 84, 70, 16,
				Component.literal(b != null && b.dockOrder ? "订单 ON" : "订单 OFF"),
				btn -> toggleDockOrder()));
		box("mineName", rx, fy + 56, 90, b == null ? "" : b.mineName, 80);
		box("mineNbt", rx, fy + 80, Math.min(160, W / 2 - 24), b == null ? "" : b.mineNbt, 8192);
		EditBox mineNbt = boxes.get("mineNbt");
		if (mineNbt != null) mineNbt.setFilter(s -> true);
		btnMineFill = addRenderableWidget(new RadarGuiTheme.StyledButton(rx + 94, fy + 56, 76, 14,
				Component.literal("手持填入"), btn -> fillFromHand("mineName", "mineNbt")));

		quickBtns.clear();
		int qx = left + 10;
		int qy = fy;
		for (Quick q : Quick.values()) {
			final Quick qq = q;
			Button qb = addRenderableWidget(new RadarGuiTheme.StyledButton(qx, qy, 96, 16,
					Component.literal(q.label), btn -> act(qq.action)));
			quickBtns.add(qb);
			qx += 100;
			if (qx + 96 > left + W - 8) {
				qx = left + 10;
				qy += 20;
			}
		}

		applyTabVisibility();
	}

	private void setTab(Tab t) {
		harvest();
		tab = t;
		applyTabVisibility();
	}

	private void applyTabVisibility() {
		setVis("name", tab == Tab.OVERVIEW);
		setVis("secondName", tab == Tab.OVERVIEW);
		setVis("structure", tab == Tab.OVERVIEW);
		setVis("timeLeft", tab == Tab.OVERVIEW);
		setVis("range", tab == Tab.OVERVIEW);
		setVis("affectRange", tab == Tab.OVERVIEW);
		if (btnStatus != null) {
			btnStatus.visible = tab == Tab.OVERVIEW;
			btnStatus.active = tab == Tab.OVERVIEW;
		}
		if (btnRestore != null) {
			btnRestore.visible = tab == Tab.OVERVIEW;
			btnRestore.active = tab == Tab.OVERVIEW && snap.structureTemplateReady;
		}

		setVis("islandLevel", tab == Tab.ECON);
		setVis("vault", tab == Tab.ECON);
		setVis("food", tab == Tab.ECON);
		setVis("friendliness", tab == Tab.ECON);
		setVis("productivity", tab == Tab.ECON);
		setVis("development", tab == Tab.ECON);
		setVis("progress", tab == Tab.ECON);
		setVis("buildingMaterial", tab == Tab.ECON);
		setVis("luxury", tab == Tab.ECON);
		setVis("mechanicalParts", tab == Tab.ECON);
		setVis("shipSteel", tab == Tab.ECON);

		boolean out = tab == Tab.OUTPUT;
		setVis("outBmName", out);
		setVis("outBmNbt", out);
		setVis("outLuxName", out);
		setVis("outLuxNbt", out);
		setVis("outMpName", out);
		setVis("outMpNbt", out);
		setVis("outSsName", out);
		setVis("outSsNbt", out);
		for (Button fb : fillBtns) fb.visible = out;

		setVis("aggressiveness", tab == Tab.ATTR);
		setVis("attractiveness", tab == Tab.ATTR);
		setVis("foodResource", tab == Tab.ATTR);
		setVis("oreResource", tab == Tab.ATTR);
		setVis("maxLevel", tab == Tab.ATTR);

		AiIslandSnapshot.Building b = selectedBuilding();
		boolean build = tab == Tab.BUILD && b != null;
		String type = b == null ? "" : b.type;
		setVis("bLevel", build);
		setVis("bProgress", build);
		setVis("harborSize", build && "HARBOR".equals(type));
		boolean air = build && "AIRPORT".equals(type);
		setVis("fighters", air);
		setVis("attackers", air);
		setVis("bombers", air);
		setVis("fighterSize", air);
		setVis("attackerSize", air);
		setVis("bomberSize", air);
		boolean dock = build && "SHIPYARD".equals(type);
		setVis("dockComplete", dock);
		if (btnIndustry != null) btnIndustry.visible = build && "FACTORY".equals(type);
		if (btnDockEmpty != null) btnDockEmpty.visible = dock;
		if (btnDockOrder != null) btnDockOrder.visible = dock;
		boolean miner = build && "MINER".equals(type);
		setVis("mineName", miner);
		setVis("mineNbt", miner);
		if (btnMineFill != null) {
			btnMineFill.visible = miner;
			btnMineFill.active = miner;
		}
		for (Button qb : quickBtns) qb.visible = tab == Tab.QUICK;
	}

	private void box(String id, int x, int y, int w, String v, int max) {
		EditBox e = new EditBox(font, x, y, w, 12, Component.literal(id));
		e.setMaxLength(max);
		e.setValue(v == null ? "" : v);
		e.setTextColor(RadarGuiTheme.C_TEXT);
		e.setBordered(true);
		addRenderableWidget(e);
		boxes.put(id, e);
	}

	private void setVis(String id, boolean v) {
		EditBox e = boxes.get(id);
		if (e != null) {
			e.setVisible(v);
			e.active = v;
			e.setEditable(v);
		}
	}

	private void harvest() {
		if (boxes.isEmpty() || snap == null) return;
		snap.name = val("name", snap.name);
		snap.secondName = val("secondName", snap.secondName);
		snap.structure = val("structure", snap.structure);
		snap.timeLeft = ival("timeLeft", snap.timeLeft);
		snap.range = ival("range", snap.range);
		snap.affectRange = ival("affectRange", snap.affectRange);
		snap.islandLevel = ival("islandLevel", snap.islandLevel);
		snap.vault = ival("vault", snap.vault);
		snap.food = dval("food", snap.food);
		snap.friendliness = dval("friendliness", snap.friendliness);
		snap.productivity = dval("productivity", snap.productivity);
		snap.development = dval("development", snap.development);
		snap.progress = dval("progress", snap.progress);
		snap.buildingMaterial = dval("buildingMaterial", snap.buildingMaterial);
		snap.luxury = dval("luxury", snap.luxury);
		snap.mechanicalParts = dval("mechanicalParts", snap.mechanicalParts);
		snap.shipSteel = dval("shipSteel", snap.shipSteel);
		snap.outBmName = val("outBmName", snap.outBmName);
		snap.outBmNbt = valRaw("outBmNbt", snap.outBmNbt);
		snap.outLuxName = val("outLuxName", snap.outLuxName);
		snap.outLuxNbt = valRaw("outLuxNbt", snap.outLuxNbt);
		snap.outMpName = val("outMpName", snap.outMpName);
		snap.outMpNbt = valRaw("outMpNbt", snap.outMpNbt);
		snap.outSsName = val("outSsName", snap.outSsName);
		snap.outSsNbt = valRaw("outSsNbt", snap.outSsNbt);
		snap.aggressiveness = dval("aggressiveness", snap.aggressiveness);
		snap.attractiveness = dval("attractiveness", snap.attractiveness);
		snap.foodResource = dval("foodResource", snap.foodResource);
		snap.oreResource = dval("oreResource", snap.oreResource);
		snap.maxLevel = ival("maxLevel", snap.maxLevel);
		AiIslandSnapshot.Building b = selectedBuilding();
		if (b != null) {
			b.level = ival("bLevel", b.level);
			b.progress = dval("bProgress", b.progress);
			b.harborSize = ival("harborSize", b.harborSize);
			b.fighters = dval("fighters", b.fighters);
			b.attackers = dval("attackers", b.attackers);
			b.bombers = dval("bombers", b.bombers);
			b.fighterSize = dval("fighterSize", b.fighterSize);
			b.attackerSize = dval("attackerSize", b.attackerSize);
			b.bomberSize = dval("bomberSize", b.bomberSize);
			b.dockComplete = dval("dockComplete", b.dockComplete);
			b.mineName = val("mineName", b.mineName);
			b.mineNbt = valRaw("mineNbt", b.mineNbt);
		}
	}

	private void save() {
		harvest();
		RadarAddonNetwork.sendToServer(new AiIslandApplyPacket(snap.key, snap));
	}

	private void act(AiIslandOps.Action a) {
		harvest();
		RadarAddonNetwork.sendToServer(new AiIslandActionPacket(snap.key, a));
	}

	private void cycleStatus() {
		String[] all = {"NORMAL", "CONFLICT", "RECONCILING", "CONDEMN", "RECOVERING", "COLLAPSING"};
		int i = 0;
		for (int k = 0; k < all.length; k++) {
			if (all[k].equalsIgnoreCase(snap.status)) {
				i = k;
				break;
			}
		}
		snap.status = all[(i + 1) % all.length];
		if (btnStatus != null) btnStatus.setMessage(Component.literal("状态 " + snap.status));
	}

	private void cycleIndustry() {
		AiIslandSnapshot.Building b = selectedBuilding();
		if (b == null) return;
		String[] all = {"LUXURY", "BUILDING_MATERIAL", "MECHANICAL_PARTS", "SHIP_STEEL"};
		int i = 0;
		for (int k = 0; k < all.length; k++) {
			if (all[k].equalsIgnoreCase(b.industry)) {
				i = k;
				break;
			}
		}
		b.industry = all[(i + 1) % all.length];
		if (btnIndustry != null) btnIndustry.setMessage(Component.literal(b.industry));
	}

	private void toggleDockEmpty() {
		AiIslandSnapshot.Building b = selectedBuilding();
		if (b == null) return;
		b.dockEmpty = !b.dockEmpty;
		if (btnDockEmpty != null) btnDockEmpty.setMessage(Component.literal(b.dockEmpty ? "空坞 ON" : "空坞 OFF"));
	}

	private void toggleDockOrder() {
		AiIslandSnapshot.Building b = selectedBuilding();
		if (b == null) return;
		b.dockOrder = !b.dockOrder;
		if (btnDockOrder != null) btnDockOrder.setMessage(Component.literal(b.dockOrder ? "订单 ON" : "订单 OFF"));
	}

	private AiIslandSnapshot.Building selectedBuilding() {
		if (snap == null || selected < 0 || selected >= snap.buildings.size()) return null;
		return snap.buildings.get(selected);
	}

	private long selectedKey() {
		AiIslandSnapshot.Building b = selectedBuilding();
		return b == null ? 0L : b.key;
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		renderBackground(g);
		RadarGuiTheme.drawWindow(g, left, top, W, H);
		int chipX = left + 8;
		chipX += RadarGuiTheme.drawChip(g, font, "AI ISLAND OP", chipX, top + 4, RadarGuiTheme.C_AMBER) + 4;
		String title = snap.displayName == null || snap.displayName.isBlank()
				? (snap.name + " " + snap.secondName)
				: snap.displayName;
		chipX += RadarGuiTheme.drawChip(g, font, trim(title, 22), chipX, top + 4, RadarGuiTheme.C_ACCENT) + 4;
		g.drawString(font, snap.inCore ? "CORE" : "NEAR", left + W - 8 - font.width(snap.inCore ? "CORE" : "NEAR"),
				top + 6, snap.inCore ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, false);

		int fy = top + RadarGuiTheme.HEADER_H + 26;
		if (tab == Tab.OVERVIEW) {
			lab(g, "名", left + 12, fy - 10);
			lab(g, "第二名", left + 12, fy + 18);
			lab(g, "结构 id", left + 12, fy + 46);
			lab(g, "timeLeft", left + W / 2 + 8, fy - 10);
			lab(g, "核心半径", left + W / 2 + 8, fy + 18);
			lab(g, "影响半径", left + W / 2 + 8, fy + 46);
			g.drawString(font, String.format(Locale.ROOT, "坐标 %d %d %d   距离 %d", snap.x, snap.y, snap.z, snap.dist),
					left + 12, fy + 122, RadarGuiTheme.C_MUTED, false);
			g.drawString(font, "建筑 " + snap.buildingCount + "  港舰 " + snap.harborShips + "  机场 " + snap.airportCraft,
					left + 12, fy + 134, RadarGuiTheme.C_TEXT, false);
			String structLine;
			if (snap.naturalStructure && snap.structureId != null && !snap.structureId.isBlank()) {
				structLine = "自然结构  " + snap.structureId;
			} else if (snap.structureTemplateReady && snap.structureId != null && !snap.structureId.isBlank()) {
				structLine = "有蓝图  " + snap.structureId;
			} else {
				structLine = "非自然 / 无蓝图 NBT";
			}
			g.drawString(font, structLine, left + 12, fy + 146,
					snap.structureTemplateReady ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
			g.drawString(font, snap.structureTemplateReady
							? "从蓝图复原：只补缺失/不一致方块，不删玩家多放的；船上跳过"
							: "写入 SavedData；IslandWorker 约 6000t 后按新值结算",
					left + 12, fy + 158, RadarGuiTheme.C_MUTED, false);
		} else if (tab == Tab.ECON) {
			lab(g, "等级", left + 12, fy - 10);
			lab(g, "金库", left + 12, fy + 18);
			lab(g, "粮食", left + 12, fy + 46);
			lab(g, "友好", left + W / 2 + 8, fy - 10);
			lab(g, "生产力", left + W / 2 + 8, fy + 18);
			lab(g, "发展", left + W / 2 + 8, fy + 46);
			lab(g, "进度", left + 12, fy + 74);
			lab(g, "建材", left + 12, fy + 102);
			lab(g, "奢侈", left + W / 2 + 8, fy + 74);
			lab(g, "零件", left + W / 2 + 8, fy + 102);
			lab(g, "船钢", left + 12, fy + 130);
		} else if (tab == Tab.OUTPUT) {
			lab(g, "建材", left + 12, fy - 10);
			lab(g, "NBT", left + 12, fy + 6);
			lab(g, "奢侈", left + 12, fy + 38);
			lab(g, "NBT", left + 12, fy + 54);
			lab(g, "零件", left + 12, fy + 86);
			lab(g, "NBT", left + 12, fy + 102);
			lab(g, "船钢", left + 12, fy + 134);
			lab(g, "NBT", left + 12, fy + 150);
			g.drawString(font, preview("建材", val("outBmName", snap.outBmName), valRaw("outBmNbt", snap.outBmNbt)), left + 140, fy - 10, RadarGuiTheme.C_MUTED, false);
			g.drawString(font, preview("奢侈", val("outLuxName", snap.outLuxName), valRaw("outLuxNbt", snap.outLuxNbt)), left + 140, fy + 38, RadarGuiTheme.C_MUTED, false);
			g.drawString(font, preview("零件", val("outMpName", snap.outMpName), valRaw("outMpNbt", snap.outMpNbt)), left + 140, fy + 86, RadarGuiTheme.C_MUTED, false);
			g.drawString(font, preview("船钢", val("outSsName", snap.outSsName), valRaw("outSsNbt", snap.outSsNbt)), left + 140, fy + 134, RadarGuiTheme.C_MUTED, false);
			g.drawString(font, "留空=原版贸易券。填写后贸易中心卖出对应 NBT 物品（打开商店或次日刷新货单）。",
					left + 12, fy + 184, RadarGuiTheme.C_MUTED, false);
		} else if (tab == Tab.ATTR) {
			lab(g, "侵略", left + 12, fy - 10);
			lab(g, "吸引力", left + 12, fy + 18);
			lab(g, "食物资源", left + W / 2 + 8, fy - 10);
			lab(g, "矿石资源", left + W / 2 + 8, fy + 18);
			lab(g, "最大等级", left + 12, fy + 46);
			g.drawString(font, "0~1 的成长系数；maxLevel 限制岛屿能升到几级",
					left + 12, fy + 90, RadarGuiTheme.C_MUTED, false);
		} else if (tab == Tab.BUILD) {
			renderBuildList(g, mx, my, fy);
		}

		super.render(g, mx, my, pt);
	}

	private void renderBuildList(GuiGraphics g, int mx, int my, int fy) {
		int lx = left + 10;
		int lw = Math.min(220, W / 2 - 16);
		int lh = H - 90;
		RadarGuiTheme.drawInsetPanel(g, lx, fy, lw, lh);
		if (snap.buildings.isEmpty()) {
			g.drawString(font, "无建筑", lx + 8, fy + 8, RadarGuiTheme.C_MUTED, false);
			return;
		}
		int rowH = 16;
		int vis = Math.max(1, (lh - 6) / rowH);
		listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.buildings.size() - vis));
		for (int i = 0; i < vis; i++) {
			int idx = listScroll + i;
			if (idx >= snap.buildings.size()) break;
			AiIslandSnapshot.Building b = snap.buildings.get(idx);
			int y = fy + 3 + i * rowH;
			boolean sel = idx == selected;
			boolean hover = mx >= lx && mx <= lx + lw && my >= y && my < y + rowH;
			RadarGuiTheme.drawListRow(g, lx + 2, y, lw - 10, rowH, sel, hover, RadarGuiTheme.C_ACCENT);
			g.drawString(font, trim(b.type + " lv" + b.level, 26), lx + 6, y + 4,
					sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
		}
		RadarGuiTheme.drawScrollbar(g, lx + lw - 6, fy + 4, lh - 8, listScroll, snap.buildings.size(), vis);

		AiIslandSnapshot.Building b = selectedBuilding();
		int rx = left + W / 2 + 8;
		if (b == null) return;
		g.drawString(font, b.type + "  @" + b.x + "," + b.y + "," + b.z, rx, fy - 10, RadarGuiTheme.C_TEXT, false);
		lab(g, "等级", rx, fy - 10);
		lab(g, "进度", rx, fy + 18);
		if ("HARBOR".equals(b.type)) {
			lab(g, "泊位", rx, fy + 46);
			g.drawString(font, "舰 " + b.harborShips + "  " + trim(b.note, 28), rx, fy + 80, RadarGuiTheme.C_MUTED, false);
		} else if ("AIRPORT".equals(b.type)) {
			lab(g, "战/攻/轰", rx, fy + 46);
		} else if ("SHIPYARD".equals(b.type)) {
			lab(g, "完工", rx, fy + 46);
			g.drawString(font, "在建 " + trim(b.dockName, 20), rx, fy + 108, RadarGuiTheme.C_MUTED, false);
		} else if ("FACTORY".equals(b.type)) {
			lab(g, "产业", rx, fy + 46);
		} else if ("MINER".equals(b.type)) {
			lab(g, "矿物名", rx, fy + 46);
			lab(g, "产物NBT", rx, fy + 70);
			g.drawString(font, preview("矿物", val("mineName", b.mineName), valRaw("mineNbt", b.mineNbt)),
					rx + 80, fy + 46, RadarGuiTheme.C_MUTED, false);
		}
	}

	private void lab(GuiGraphics g, String s, int x, int y) {
		g.drawString(font, s, x, y, RadarGuiTheme.C_MUTED, false);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (tab == Tab.BUILD && button == 0) {
			int fy = top + RadarGuiTheme.HEADER_H + 26;
			int lx = left + 10;
			int lw = Math.min(220, W / 2 - 16);
			int lh = H - 90;
			int rowH = 16;
			int vis = Math.max(1, (lh - 6) / rowH);
			if (mx >= lx && mx <= lx + lw && my >= fy && my <= fy + lh) {
				int i = (int) ((my - fy - 3) / rowH);
				int idx = listScroll + i;
				if (idx >= 0 && idx < snap.buildings.size()) {
					harvest();
					selected = idx;
					skipHarvest = true;
					rebuildGui();
					skipHarvest = false;
					return true;
				}
			}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double delta) {
		if (tab == Tab.BUILD) {
			listScroll -= delta > 0 ? 1 : -1;
			return true;
		}
		return super.mouseScrolled(mx, my, delta);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (getFocused() instanceof EditBox) return super.keyPressed(key, scan, mods);
		return super.keyPressed(key, scan, mods);
	}

	private String valRaw(String id, String fallback) {
		EditBox e = boxes.get(id);
		if (e == null) return fallback == null ? "" : fallback;
		String v = e.getValue();
		return v == null ? "" : v;
	}

	private void fillFromHand(String nameId, String nbtId) {
		if (minecraft == null || minecraft.player == null) return;
		net.minecraft.world.item.ItemStack hand = minecraft.player.getMainHandItem();
		if (hand.isEmpty()) return;
		net.minecraft.nbt.CompoundTag tag = hand.save(new net.minecraft.nbt.CompoundTag());
		EditBox nameBox = boxes.get(nameId);
		EditBox nbtBox = boxes.get(nbtId);
		if (nameBox != null) {
			String n = hand.hasCustomHoverName() ? hand.getHoverName().getString() : hand.getHoverName().getString();
			nameBox.setValue(n == null ? "" : n);
		}
		if (nbtBox != null) nbtBox.setValue(tag.toString());
	}

	private String preview(String kind, String name, String snbt) {
		if ((name == null || name.isBlank()) && (snbt == null || snbt.isBlank())) return kind + " · 原版";
		net.minecraft.world.item.ItemStack st = com.yourname.radaraddon.island.IslandOutputOverrides.parse(snbt, name);
		if (st.isEmpty()) return "NBT 无效";
		return st.getHoverName().getString();
	}

	private String val(String id, String fallback) {
		EditBox e = boxes.get(id);
		if (e == null) return fallback == null ? "" : fallback;
		String v = e.getValue();
		return v == null ? "" : v.trim();
	}

	private int ival(String id, int fallback) {
		try {
			return Integer.parseInt(val(id, Integer.toString(fallback)));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private double dval(String id, double fallback) {
		try {
			return Double.parseDouble(val(id, Double.toString(fallback)));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String itoa(int v) {
		return Integer.toString(v);
	}

	private static String ftoa(double v) {
		if (Math.abs(v - Math.rint(v)) < 1e-6) return Integer.toString((int) Math.rint(v));
		return String.format(Locale.ROOT, "%.3f", v);
	}

	private static String trim(String s, int n) {
		if (s == null) return "";
		return s.length() <= n ? s : s.substring(0, n);
	}

	private enum Quick {
		FILL_CARGO("满货物", AiIslandOps.Action.FILL_CARGO),
		CLIP_CARGO("裁货物", AiIslandOps.Action.CLIP_CARGO),
		MAX_FRIEND("满友好", AiIslandOps.Action.MAX_FRIEND),
		HOSTILE("变敌对", AiIslandOps.Action.HOSTILE),
		FILL_VAULT("灌金库", AiIslandOps.Action.FILL_VAULT),
		MAX_FOOD("满粮食", AiIslandOps.Action.MAX_FOOD),
		MAX_ECON("拉经济", AiIslandOps.Action.MAX_ECON),
		LEVEL_UP("升一级", AiIslandOps.Action.LEVEL_UP),
		LEVEL_DOWN("降一级", AiIslandOps.Action.LEVEL_DOWN),
		PEACE("和平", AiIslandOps.Action.PEACE),
		CONFLICT("冲突", AiIslandOps.Action.CONFLICT),
		RECONCILE("和解中", AiIslandOps.Action.RECONCILE),
		START_WAR("开战", AiIslandOps.Action.START_WAR),
		MAX_BUILDINGS("建筑满级", AiIslandOps.Action.MAX_BUILDINGS),
		STEP_UPGRADE("建筑+1级", AiIslandOps.Action.STEP_UPGRADE),
		FILL_AIRPORT("满机场", AiIslandOps.Action.FILL_AIRPORT),
		RESTOCK_HARBOR("补港舰", AiIslandOps.Action.RESTOCK_HARBOR),
		CLEAR_HARBOR("清空港口", AiIslandOps.Action.CLEAR_HARBOR),
		FINISH_DOCK("船坞完工", AiIslandOps.Action.FINISH_DOCK),
		ORDER_DOCK("船坞下单", AiIslandOps.Action.ORDER_DOCK),
		RANDOM_ATTR("重随属性", AiIslandOps.Action.RANDOM_ATTR),
		DEFAULT_PROPS("重置经济", AiIslandOps.Action.DEFAULT_PROPS),
		REROLL_NAME("重随岛名", AiIslandOps.Action.REROLL_NAME),
		TELEPORT("传送中心", AiIslandOps.Action.TELEPORT);

		final String label;
		final AiIslandOps.Action action;

		Quick(String label, AiIslandOps.Action action) {
			this.label = label;
			this.action = action;
		}
	}
}
