package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.deadlystrike.DsEngagePolicy;
import com.yourname.radaraddon.deadlystrike.DsExpr;
import com.yourname.radaraddon.deadlystrike.DsGraphNode;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsGraphReadout;
import com.yourname.radaraddon.deadlystrike.DsIfCmp;
import com.yourname.radaraddon.deadlystrike.DsIfCond;
import com.yourname.radaraddon.deadlystrike.DsNodeKind;
import com.yourname.radaraddon.deadlystrike.DsNoteText;
import com.yourname.radaraddon.deadlystrike.DsWepClass;
import com.yourname.radaraddon.deadlystrike.DsLibraryActionPacket;
import com.yourname.radaraddon.deadlystrike.DsPolicyChannel;
import com.yourname.radaraddon.deadlystrike.DsPolicySavePacket;
import com.yourname.radaraddon.deadlystrike.DsPolicySyncPacket;
import com.yourname.radaraddon.deadlystrike.DsTuneSheet;
import com.yourname.radaraddon.client.DsEditorDoc;
import com.yourname.radaraddon.client.DsGroupFiles;
import com.yourname.radaraddon.client.DsProgramFiles;
import com.yourname.radaraddon.deadlystrike.DsLibraryEntry;
import com.yourname.radaraddon.deadlystrike.DsLibraryOps;
import com.yourname.radaraddon.deadlystrike.DsWeaponBrief;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 空战总控 / 致命打击指挥台。顶层 Screen，无内部类。
 */
@OnlyIn(Dist.CLIENT)
public class DsConsoleScreen extends Screen {

	private static final int PAL_W = 128;
	private static final int INS_W = 108;
	private static final int GRID = 8;
	private static final float ZOOM_MIN = 0.4f;
	private static final float ZOOM_MAX = 2.5f;

	private int pw = 720;
	private int ph = 420;
	private final BlockPos pos;
	private final boolean airConsole;
	private long shipId;
	private boolean customProgram;
	private int difficulty = 2;
	private int lockTicks = 40;
	private int cooldownTicks = 40;
	private int salvo = 1;
	private double minRange = 80.0;
	private double maxRange = 1600.0;
	private boolean allowRack = true;
	private boolean allowOrdinance = true;
	private boolean allowAam = true;
	private boolean allowSam = true;
	private boolean allowAgm = true;
	private boolean noseOn = true;
	private final List<DsWeaponBrief> weapons = new ArrayList<>();
	private final List<DsGraphNode> nodes = new ArrayList<>();
	private final List<AbstractWidget> policyWidgets = new ArrayList<>();
	private final List<AbstractWidget> graphWidgets = new ArrayList<>();
	private final List<AbstractWidget> inspectWidgets = new ArrayList<>();
	private final List<DsNodeKind> palKinds = new ArrayList<>();
	private final List<DsExpr> palExprs = new ArrayList<>();
	private final List<String> palLabels = new ArrayList<>();
	private final List<Integer> palCol = new ArrayList<>();
	private final List<Integer> palBaseY = new ArrayList<>();
	private int palScroll;
	private int palMaxScroll;
	private int palHeadSense;
	private int palHeadVal;
	private int palHeadFly;
	private int palHeadFight;
	private int palHeadBody;
	private int palHeadGroup;
	private int editSlot;
	private final List<String> palGroupNames = new ArrayList<>();
	private String palDragGroup;
	private final Set<Integer> boxed = new HashSet<>();
	private boolean boxing;
	private int boxX0;
	private int boxY0;
	private int boxX1;
	private int boxY1;
	private EditBox groupBox;
	private DsNodeKind palDragKind;
	private DsExpr palDragExpr;
	private boolean palDragging;
	private int palPressX;
	private int palPressY;
	private int palGhostX;
	private int palGhostY;
	private int hoverX;
	private int hoverY;
	private int tab = 1;
	private float panX;
	private float panY;
	private float zoom = 1.0f;
	private boolean panning;
	private int panGrabX;
	private int panGrabY;
	private float panOriginX;
	private float panOriginY;
	private int weaponScroll;
	private int selected = -1;
	private int wireMode;
	private int dragId = -1;
	private int dragDx;
	private int dragDy;
	private boolean commit;
	private boolean saved;
	private boolean bomberAirframe;
	private boolean agmAirframe;
	private boolean fox2Airframe;
	private boolean bvrAirframe;
	private boolean heliAirframe;
	private boolean heliAgmAirframe;
	private String docName = "";
	private boolean docGroup;
	private int left;
	private int top;

	public DsConsoleScreen(DsPolicySyncPacket pkt) {
		super(Component.literal(pkt != null && pkt.airConsole ? "空战总控" : "致命打击指挥台"));
		this.pos = pkt.pos == null ? BlockPos.ZERO : pkt.pos.immutable();
		this.airConsole = pkt.airConsole;
		this.docName = DsEditorDoc.name == null ? "" : DsEditorDoc.name;
		this.docGroup = DsEditorDoc.group;
		copyLive(pkt);
		copyEditor(pkt);
	}

	public boolean samePos(BlockPos other) {
		return other != null && pos.equals(other);
	}

	public void refreshLive(DsPolicySyncPacket pkt) {
		if (pkt == null) {
			return;
		}
		copyLive(pkt);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		pw = Mth.clamp((int) (width * 0.8), 640, Math.max(640, width - 24));
		ph = Mth.clamp((int) (height * 0.8), 360, Math.max(360, height - 24));
		left = Math.max(0, (width - pw) / 2);
		top = Math.max(0, (height - ph) / 2);
		clampNodesToCanvas();
		policyWidgets.clear();
		graphWidgets.clear();
		inspectWidgets.clear();
		palKinds.clear();
		palLabels.clear();
		palCol.clear();
		palBaseY.clear();
		palGroupNames.clear();
		palScroll = 0;
		palDragging = false;
		palDragKind = null;
		palDragGroup = null;

		int gx = left + 8;
		int ty = top + 16;
		addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx, ty, 52, 14,
				Component.literal("返回库"), b -> DsPolicyChannel.sendToServer(
						DsLibraryActionPacket.of(pos, DsLibraryActionPacket.LIST, ""))));
		graphWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx + 54, ty, 40, 14,
				Component.literal("断线"), b -> unlinkSelected())));
		graphWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx + 96, ty, 40, 14,
				Component.literal("删除"), b -> deleteSelected())));
		graphWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx + 138, ty, 52, 14,
				Component.literal(airConsole ? "默认图" : "最近目标"), b -> useNearest())));
		var writeBtn = addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx + 192, ty, 40, 14,
				Component.literal("写入"), b -> {
					commit = true;
					onClose();
				}));
		writeBtn.setTooltip(Tooltip.create(Component.literal("写入上船")));
		var saveBtn = addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx + 234, ty, 40, 14,
				Component.literal("保存"), b -> persistDocument()));
		saveBtn.setTooltip(Tooltip.create(Component.literal("保存程序（Ctrl+S）")));
		addRenderableWidget(new RadarGuiTheme.PrimaryButton(gx + 276, ty, 48, 14,
				Component.literal("热改动"), b -> hotPush()));
		groupBox = new EditBox(font, gx + 326, ty, 78, 14, Component.literal("群名"));
		groupBox.setMaxLength(24);
		groupBox.setValue(docGroup && !docName.isBlank() ? docName : "AGM攻击");
		groupBox.setTextColor(RadarWorkstationUi.MIL_TEXT);
		addRenderableWidget(groupBox);

		int gy = top + 36;
		palHeadSense = gy;
		gy += 12;
		palAdd(0, gy, "如果", DsNodeKind.IF);
		palAdd(1, gy, "进入雷达距", DsNodeKind.IF_RADAR);
		gy += 17;
		palAdd(0, gy, "火控雷达锁定", DsNodeKind.IF_FC_LOCK);
		palAdd(1, gy, "来袭导弹", DsNodeKind.IF_INBOUND);
		gy += 17;
		palAdd(0, gy, "探测率 ≥", DsNodeKind.IF_DETECT);
		palAdd(1, gy, "如果AGM锁定", DsNodeKind.IF_AGM_LOCK);
		gy += 17;
		palAdd(0, gy, "设变量", DsNodeKind.SET_VAR);
		gy += 18;
		palHeadVal = gy;
		gy += 12;
		palAddVal(0, gy, "机头对准%", DsExpr.sensor(DsIfCond.NOSE));
		palAddVal(1, gy, "距敌", DsExpr.sensor(DsIfCond.RANGE));
		gy += 17;
		palAddVal(0, gy, "速度", DsExpr.sensor(DsIfCond.SPEED));
		palAddVal(1, gy, "高度", DsExpr.sensor(DsIfCond.ALT));
		gy += 17;
		palAddVal(0, gy, "弹数", DsExpr.sensor(DsIfCond.ROUNDS));
		palAddVal(1, gy, "探测率", DsExpr.sensor(DsIfCond.DETECT));
		gy += 17;
		palAddVal(0, gy, "雷达距", DsExpr.sensor(DsIfCond.RADAR));
		palAddVal(1, gy, "武器大类", DsExpr.sensor(DsIfCond.WEPCLASS));
		gy += 17;
		palAddVal(0, gy, "有弹药", DsExpr.bool(DsIfCond.AMMO));
		palAddVal(1, gy, "有目标", DsExpr.bool(DsIfCond.TARGET));
		gy += 17;
		palAddVal(0, gy, "来袭导弹", DsExpr.bool(DsIfCond.INBOUND));
		palAddVal(1, gy, "火控锁定", DsExpr.bool(DsIfCond.FC_LOCK));
		gy += 17;
		palAddVal(0, gy, "正在接近", DsExpr.bool(DsIfCond.CLOSING));
		gy += 17;
		palAddVal(0, gy, "数字", DsExpr.lit(0.0f));
		palAddVal(1, gy, "随机0~5", DsExpr.rand(0.0f, 5.0f));
		gy += 17;
		palAddVal(0, gy, "比较", DsExpr.cmp(DsExpr.sensor(DsIfCond.NOSE), DsIfCmp.GT, DsExpr.lit(20.0f)));
		palAddVal(1, gy, "相加", DsExpr.add(DsExpr.lit(0.0f), DsExpr.lit(0.0f)));
		gy += 17;
		palAddVal(0, gy, "相减", DsExpr.sub(DsExpr.lit(0.0f), DsExpr.lit(0.0f)));
		palAddVal(1, gy, "读A", DsExpr.var(0));
		gy += 17;
		palAddVal(0, gy, "读B", DsExpr.var(1));
		palAddVal(1, gy, "读C", DsExpr.var(2));
		gy += 18;
		palHeadFly = gy;
		gy += 12;
		palAdd(0, gy, "向左转", DsNodeKind.TURN_LEFT);
		palAdd(1, gy, "向右转", DsNodeKind.TURN_RIGHT);
		gy += 17;
		palAdd(0, gy, "匀加速", DsNodeKind.SPEED_UP);
		palAdd(1, gy, "匀减速", DsNodeKind.SPEED_DOWN);
		gy += 17;
		palAdd(0, gy, "爬升", DsNodeKind.CLIMB);
		palAdd(1, gy, "下滑", DsNodeKind.DIVE);
		gy += 17;
		palAdd(0, gy, "爬升格", DsNodeKind.CLIMB_BY);
		palAdd(1, gy, "下滑格", DsNodeKind.DIVE_BY);
		gy += 17;
		palAdd(0, gy, "机头对准目标", DsNodeKind.FACE);
		palAdd(1, gy, "拉开", DsNodeKind.SEPARATE);
		gy += 17;
		palAdd(0, gy, "垂直来袭", DsNodeKind.TURN_BEAM);
		palAdd(1, gy, "预备39线", DsNodeKind.TURN_CRANK);
		gy += 18;
		palHeadFight = gy;
		gy += 12;
		palAdd(0, gy, "待命", DsNodeKind.HOLD);
		palAdd(1, gy, "返航", DsNodeKind.RTB);
		gy += 17;
		palAdd(0, gy, "近距开火", DsNodeKind.FIRE_CLOSE);
		palAdd(1, gy, "远距开火", DsNodeKind.FIRE_FAR);
		gy += 17;
		palAdd(0, gy, "机炮", DsNodeKind.FIRE_GUN);
		palAdd(1, gy, "诱饵", DsNodeKind.CHAFF);
		gy += 17;
		palAdd(0, gy, "等待秒", DsNodeKind.WAIT);
		palAdd(1, gy, "冷却秒", DsNodeKind.COOLDOWN);
		gy += 17;
		palAdd(0, gy, "回跳", DsNodeKind.GOTO);
		palAdd(1, gy, "注释", DsNodeKind.NOTE);
		gy += 17;
		palAdd(0, gy, "尾炮", DsNodeKind.TAIL_GUN);
		gy += 18;
		palHeadBody = gy;
		gy += 12;
		palAdd(0, gy, "最大速度", DsNodeKind.CFG_SPEED);
		palAdd(1, gy, "备弹", DsNodeKind.CFG_AMMO);
		gy += 17;
		palAdd(0, gy, "武器大类", DsNodeKind.CFG_WEPCLASS);
		palAdd(1, gy, "武器小类", DsNodeKind.CFG_WEPKIND);
		gy += 17;
		palAdd(0, gy, "每拍转向", DsNodeKind.CFG_YAW_RATE);
		palAdd(1, gy, "每拍俯仰", DsNodeKind.CFG_PITCH_RATE);
		gy += 17;
		palAdd(0, gy, "飞控全表", DsNodeKind.CFG_FLIGHT);
		palAdd(1, gy, "空战", DsNodeKind.CFG_AIR);
		gy += 17;
		palAdd(0, gy, "生存", DsNodeKind.CFG_SURVIVE);
		palAdd(1, gy, "交战策略", DsNodeKind.CFG_POLICY);
		gy += 17;
		palAdd(0, gy, "武器细项", DsNodeKind.CFG_WEAPON);
		gy += 17;
		palAdd(0, gy, "锁定锥角", DsNodeKind.CFG_LOCK_CONE);
		palAdd(1, gy, "锁定秒", DsNodeKind.CFG_LOCK_SEC);
		gy += 17;
		palAdd(0, gy, "跟踪锥角", DsNodeKind.CFG_TRACK_CONE);
		gy += 18;
		palHeadGroup = gy;
		gy += 12;
		DsGroupFiles.ensurePreset();
		for (DsLibraryEntry group : DsGroupFiles.list()) {
			if (group == null || group.name == null || group.name.isBlank()) {
				continue;
			}
			palAddGroup(0, gy, group.name);
			gy += 17;
		}
		int palView = Math.max(40, (top + ph - 4) - (top + 36));
		palMaxScroll = Math.max(0, gy + 20 - (top + 36) - palView);

		int ix = inspectX();
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix, top + 118, 100, 14,
				Component.literal("换条件"), b -> cycleCond())));
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix, top + 134, 100, 14,
				Component.literal("换符号"), b -> cycleCmp())));
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix, top + 166, 28, 14,
				Component.literal("-"), b -> nudgeArg(-1))));
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix + 72, top + 166, 28, 14,
				Component.literal("+"), b -> nudgeArg(1))));
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix, top + 118, 100, 14,
				Component.literal("换档"), b -> cyclePreset())));
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix, top + 134, 100, 14,
				Component.literal("下一项"), b -> cycleTuneField())));
		inspectWidgets.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(ix, top + 184, 100, 14,
				Component.literal("热改动"), b -> hotPush())));
		applyTab();
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		hoverX = mx;
		hoverY = my;
		g.fill(0, 0, width, height, 0xC0020404);
		RadarGuiTheme.drawWindow(g, left, top, pw, ph);
		String title = airConsole ? "空战总控" : "致命打击指挥台";
		String ship = shipId > 0L ? ("船 #" + shipId) : "不在船上，上船后生效";
		String doc = docName == null || docName.isBlank()
				? "未命名"
				: ((docGroup ? "积木群「" : "程序「") + docName + "」");
		g.drawString(font, title + "  " + ship + "  " + doc, left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);

		renderGraph(g);
		super.render(g, mx, my, pt);
		if (palDragging && palDragExpr != null) {
			drawOvalGhost(g, palGhostX, palGhostY, palDragExpr.face());
		} else if (palDragging && palDragKind != null) {
			drawGhost(g, palGhostX, palGhostY, palDragKind);
		}
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button == 0 && beginPalDrag(mx, my)) {
			return true;
		}
		if (super.mouseClicked(mx, my, button)) {
			return true;
		}
		if (inCanvas(mx, my) && button == 2) {
			panning = true;
			panGrabX = (int) mx;
			panGrabY = (int) my;
			panOriginX = panX;
			panOriginY = panY;
			return true;
		}
		if (inCanvas(mx, my) && button == 0 && hitNode(mx, my) < 0) {
			int wireDest = hitStartWire(mx, my);
			if (wireDest >= 0) {
				unlinkStartTo(wireDest);
				return true;
			}
			boxing = true;
			boxX0 = boxX1 = (int) mx;
			boxY0 = boxY1 = (int) my;
			if (!Screen.hasShiftDown()) {
				boxed.clear();
				selected = -1;
				applyTab();
			}
			wireMode = 0;
			dragId = -1;
			return true;
		}
		if (button != 0) {
			return false;
		}
		int hit = hitNode(mx, my);
		if (hit < 0) {
			wireMode = 0;
			dragId = -1;
			selected = -1;
			applyTab();
			return false;
		}
		if (wireMode != 0 && hit != selected) {
			linkTo(hit);
			dragId = -1;
			return true;
		}
		DsGraphNode node = find(hit);
		selected = hit;
		if (!Screen.hasShiftDown()) {
			boxed.clear();
		}
		boxed.add(hit);
		if (node != null) {
			int slot = hitSlot(node, mx, my);
			if (slot >= 0) {
				editSlot = slot;
				if (node.kind == DsNodeKind.CFG_WEAPON) {
					node.arg1 = slot;
				}
			}
		}
		applyTab();
		int port = node == null ? 0 : portOf(node, mx, my);
		if (port != 0) {
			wireMode = port;
			dragId = -1;
			return true;
		}
		wireMode = 0;
		if (node != null) {
			dragId = hit;
			dragDx = Math.round(graphX(mx) - node.x);
			dragDy = Math.round(graphY(my) - node.y);
		}
		return true;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (boxing) {
			boxX1 = (int) mx;
			boxY1 = (int) my;
			return true;
		}
		if (panning) {
			panX = panOriginX - ((int) mx - panGrabX) / zoom;
			panY = panOriginY - ((int) my - panGrabY) / zoom;
			return true;
		}
		if (palDragging) {
			palGhostX = (int) mx;
			palGhostY = (int) my;
			return true;
		}
		if (dragId >= 0) {
			DsGraphNode node = find(dragId);
			if (node != null) {
				int nx = snap(Mth.clamp(Math.round(graphX(mx) - dragDx), 0, 8000));
				int ny = snap(Mth.clamp(Math.round(graphY(my) - dragDy), 0, 8000));
				int moveX = nx - node.x;
				int moveY = ny - node.y;
				node.x = nx;
				node.y = ny;
				if (boxed.contains(dragId) && boxed.size() > 1) {
					for (int id : boxed) {
						if (id == dragId) {
							continue;
						}
						DsGraphNode other = find(id);
						if (other != null) {
							other.x = snap(Mth.clamp(other.x + moveX, 0, 8000));
							other.y = snap(Mth.clamp(other.y + moveY, 0, 8000));
						}
					}
				}
				customProgram = true;
			}
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (boxing) {
			finishBox();
			boxing = false;
			return true;
		}
		if (panning) {
			panning = false;
			return true;
		}
		if (palDragging) {
			finishPalDrag(mx, my);
			return true;
		}
		if (dragId >= 0) {
			DsGraphNode node = find(dragId);
			if (node != null) {
				node.x = snap(node.x);
				node.y = snap(node.y);
			}
		}
		dragId = -1;
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double delta) {
		if (mx >= left && mx < canvasX() && my >= top + 34 && my < top + ph - 4) {
			palScroll = Mth.clamp(palScroll - (int) Math.signum(delta) * 18, 0, palMaxScroll);
			return true;
		}
		if (inCanvas(mx, my)) {
			if (Screen.hasControlDown()) {
				zoomCanvas(mx, my, delta);
			} else {
				float step = (float) Math.signum(delta) * 48.0f / zoom;
				if (Screen.hasShiftDown()) {
					panY -= step;
				} else {
					panX -= step;
				}
			}
			return true;
		}
		return super.mouseScrolled(mx, my, delta);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (Screen.hasControlDown() && (key == 83 || key == 115)) {
			if (Screen.hasShiftDown()) {
				saveBoxedGroup();
			} else {
				persistDocument();
			}
			return true;
		}
		if (key == 261 || key == 259) {
			deleteSelected();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public void onClose() {
		if (commit) {
			save();
		}
		super.onClose();
	}

	private void renderPolicy(GuiGraphics g) {
		g.drawString(font, "难度", left + 8, top + 44, RadarWorkstationUi.MIL_TEXT, false);
		int y = top + 62;
		g.drawString(font, "锁定", left + 8, y, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, lockTicks + "t", left + 54, y, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, "冷却", left + 140, y, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, cooldownTicks + "t", left + 186, y, RadarWorkstationUi.MIL_TEXT, false);
		y += 18;
		g.drawString(font, "齐射", left + 8, y, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, Integer.toString(salvo), left + 54, y, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, "近界", left + 140, y, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, Integer.toString((int) minRange), left + 186, y, RadarWorkstationUi.MIL_TEXT, false);
		y += 18;
		g.drawString(font, "远界", left + 8, y, RadarWorkstationUi.MIL_MUTED, false);
		g.drawString(font, Integer.toString((int) maxRange), left + 54, y, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, "20t = 1秒", left + 160, y, RadarWorkstationUi.MIL_MUTED, false);

		int boxY = top + 134;
		int boxH = Math.max(90, ph - 168);
		RadarWorkstationUi.drawGroupBox(g, font, left + 8, boxY, pw - 16, boxH, "武备");
		if (shipId <= 0L) {
			g.drawString(font, "指挥台不在船上", left + 16, boxY + 16, RadarWorkstationUi.MIL_WARN, false);
			return;
		}
		if (weapons.isEmpty()) {
			g.drawString(font, "没有挂架或药心", left + 16, boxY + 16, RadarWorkstationUi.MIL_MUTED, false);
			return;
		}
		int line = boxY + 14;
		int shown = 0;
		int start = Mth.clamp(weaponScroll, 0, maxScroll());
		int maxShown = Math.max(6, (boxH - 20) / 11);
		for (int i = start; i < weapons.size() && shown < maxShown; i++) {
			DsWeaponBrief brief = weapons.get(i);
			int color = brief.label().startsWith("AAM")
					? RadarWorkstationUi.MIL_PHOS
					: brief.label().startsWith("SAM")
							? RadarWorkstationUi.MIL_FRIEND
							: brief.channel == 1
									? RadarWorkstationUi.MIL_AMBER
									: RadarWorkstationUi.MIL_TEXT;
			g.drawString(font, brief.label(), left + 16, line, color, false);
			line += 11;
			shown++;
		}
	}

	private void renderGraph(GuiGraphics g) {
		int cx = canvasX();
		int cw = canvasW();
		String stats = DsGraphReadout.statusLine(nodes, weapons);
		if (cw > 16 && font.width(stats) > cw) {
			stats = font.plainSubstrByWidth(stats, cw - 8) + "…";
		}
		g.drawString(font, stats, cx, top + 34, RadarWorkstationUi.MIL_PHOS, false);
		String logic = "当前逻辑  " + DsGraphReadout.spineJoined(nodes);
		if (cw > 16 && font.width(logic) > cw) {
			logic = font.plainSubstrByWidth(logic, cw - 8) + "…";
		}
		g.drawString(font, logic, cx, top + 44, RadarWorkstationUi.MIL_TEXT, false);
		drawPalette(g);
		int x = canvasX();
		int y = canvasY();
		int w = canvasW();
		int h = canvasH();
		g.fill(x, y, x + w, y + h, 0xFF04100C);
		g.fill(x, y, x + w, y + 1, RadarWorkstationUi.MIL_PHOS_DIM);
		g.fill(x, y + h - 1, x + w, y + h, RadarWorkstationUi.MIL_PHOS_DIM);
		g.enableScissor(x, y, x + w, y + h);
		int grid = Math.max(1, Math.round(GRID * 2 * zoom));
		int ox = Math.floorMod(Math.round(-panX * zoom), grid);
		int oy = Math.floorMod(Math.round(-panY * zoom), grid);
		for (int gx = x + ox; gx < x + w; gx += grid) {
			g.fill(gx, y, gx + 1, y + h, 0x1808A070);
		}
		for (int gy = y + oy; gy < y + h; gy += grid) {
			g.fill(x, gy, x + w, gy + 1, 0x1808A070);
		}
		for (DsGraphNode node : nodes) {
			drawWires(g, node);
		}
		if (wireMode != 0) {
			DsGraphNode from = find(selected);
			if (from != null) {
				boolean yes = wireMode == 1;
				manhattan(g, pinX(from, yes), pinY(from, yes), hoverX, hoverY,
						yes ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER);
			}
		}
		for (DsGraphNode node : nodes) {
			drawNode(g, node, node.id == selected || boxed.contains(node.id));
		}
		if (boxing) {
			int x0 = Math.min(boxX0, boxX1);
			int y0 = Math.min(boxY0, boxY1);
			int x1 = Math.max(boxX0, boxX1);
			int y1 = Math.max(boxY0, boxY1);
			g.fill(x0, y0, x1, y1, 0x333CFF6A);
			RadarGuiTheme.drawBorder(g, x0, y0, x1 - x0, y1 - y0, 0xFF3CFF6A);
		}
		g.disableScissor();
		g.drawString(font, "Ctrl+滚轮 " + Math.round(zoom * 100) + "%  保存程序（Ctrl+S）  写入上船",
				x + 4, y + h - 11, RadarWorkstationUi.MIL_MUTED, false);
		drawInspector(g);
	}

	private void drawPalette(GuiGraphics g) {
		int palTop = top + 34;
		int palBot = top + ph - 4;
		g.enableScissor(left + 4, palTop, canvasX() - 2, palBot);
		drawPalHead(g, "判断", palHeadSense, 0xFF0A4A58, palTop, palBot);
		drawPalHead(g, "值", palHeadVal, 0xFF4A2058, palTop, palBot);
		drawPalHead(g, "飞行", palHeadFly, 0xFF143A68, palTop, palBot);
		drawPalHead(g, "作战", palHeadFight, 0xFF0E3A22, palTop, palBot);
		drawPalHead(g, "机体", palHeadBody, 0xFF3A4A10, palTop, palBot);
		drawPalHead(g, "积木群", palHeadGroup, 0xFF4A3A10, palTop, palBot);
		for (int i = 0; i < palKinds.size(); i++) {
			int y = palBaseY.get(i) - palScroll;
			if (y + 15 < palTop || y > palBot) {
				continue;
			}
			int x = palX(palCol.get(i));
			DsNodeKind kind = palKinds.get(i);
			if (i < palExprs.size() && palExprs.get(i) != null) {
				drawMiniOval(g, x, y, 58, 15, palLabels.get(i));
			} else if (i < palGroupNames.size() && !palGroupNames.get(i).isBlank()) {
				drawMiniBrick(g, x, y, 58, 15, DsNodeKind.GOTO, palLabels.get(i));
			} else {
				drawMiniBrick(g, x, y, 58, 15, kind, palLabels.get(i));
			}
		}
		if (palMaxScroll > 0) {
			int track = Math.max(1, palBot - palTop);
			int thumb = Math.max(12, track * track / (track + palMaxScroll));
			int ty = palTop + palScroll * (track - thumb) / palMaxScroll;
			g.fill(left + PAL_W - 4, palTop, left + PAL_W - 2, palBot, 0x66000000);
			g.fill(left + PAL_W - 4, ty, left + PAL_W - 2, ty + thumb, RadarWorkstationUi.MIL_PHOS_DIM);
		}
		g.disableScissor();
		int hi = palHit(hoverX, hoverY);
		if (hi >= 0 && hi < palKinds.size()) {
			if (hi < palExprs.size() && palExprs.get(hi) != null) {
				g.drawString(font, "拖进槽  " + palExprs.get(hi).face(), left + 6, top + ph - 14,
						RadarWorkstationUi.MIL_PHOS, false);
			} else if (hi < palGroupNames.size() && !palGroupNames.get(hi).isBlank()) {
				g.drawString(font, "积木群 " + palGroupNames.get(hi), left + 6, top + ph - 14,
						RadarWorkstationUi.MIL_PHOS, false);
			} else if (palKinds.get(hi) != null) {
				DsGraphNode probe = new DsGraphNode(0, palKinds.get(hi), 0, 0, -1, -1);
				probe.seedDefaults();
				g.drawString(font, probe.face(), left + 6, top + ph - 14, RadarWorkstationUi.MIL_PHOS, false);
			}
		}
	}

	private void drawPalHead(GuiGraphics g, String title, int baseY, int fill, int palTop, int palBot) {
		int y = baseY - palScroll;
		if (y + 10 < palTop || y > palBot) {
			return;
		}
		g.fill(left + 6, y, left + PAL_W - 4, y + 10, fill);
		g.drawString(font, title, left + 10, y + 1, 0xFFE8FFE0, false);
	}

	private void drawMiniBrick(GuiGraphics g, int x, int y, int w, int h, DsNodeKind kind, String label) {
		int fill = fillOf(kind);
		if (kind != null && kind.branch()) {
			fillHex(g, x, y, w, h, fill, 0xFF3A8A88);
		} else {
			fillRound(g, x, y, w, h, fill, 0xFF3A7A62);
		}
		g.drawString(font, label, x + 6, y + 3, 0xFFE8FFE0, false);
	}

	private void drawInspector(GuiGraphics g) {
		DsGraphNode node = find(selected);
		int ix = inspectX();
		int iy = top + 36;
		if (node == null) {
			g.drawString(font, "当前逻辑", ix, iy, RadarWorkstationUi.MIL_PHOS, false);
			g.drawString(font, "最大速度 " + DsGraphReadout.speedText(nodes), ix, iy + 12,
					RadarWorkstationUi.MIL_PHOS, false);
			g.drawString(font, "弹药 " + DsGraphReadout.ammoText(nodes, weapons), ix, iy + 24,
					RadarWorkstationUi.MIL_TEXT, false);
			g.drawString(font, "武器 " + DsGraphReadout.weaponKind(nodes, weapons), ix, iy + 36,
					RadarWorkstationUi.MIL_TEXT, false);
			iy += 50;
			List<String> spine = DsGraphReadout.spine(nodes);
			if (spine.isEmpty()) {
				g.drawString(font, "从左边拖一块", ix, iy, RadarWorkstationUi.MIL_MUTED, false);
				return;
			}
			int n = 1;
			int floor = top + ph - 56;
			for (String line : spine) {
				if (iy >= floor) {
					break;
				}
				String item = n + "  " + line;
				wrap(g, item, ix, iy, INS_W - 4, RadarWorkstationUi.MIL_TEXT);
				iy += font.width(item) > INS_W - 4 ? 22 : 12;
				n++;
			}
			return;
		}
		g.drawString(font, "这句话", ix, iy, RadarWorkstationUi.MIL_PHOS, false);
		wrap(g, node.kind == DsNodeKind.NOTE ? DsNoteText.of(node.arg0) : node.face(),
				ix, iy + 12, INS_W - 4, RadarWorkstationUi.MIL_TEXT);
		int ty = iy + 36;
		if (node.kind == DsNodeKind.NOTE) {
			wrap(g, "注释不飞、不开火。中途插一段：点绿线断开；新段接到上块绿口；新段末尾再接到原来的下一块。是/否口同样先断再接。",
					ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind.branch()) {
			g.drawString(font, "绿口 → 是", ix, ty, RadarWorkstationUi.MIL_PHOS, false);
			g.drawString(font, "黄口 → 否", ix, ty + 12, RadarWorkstationUi.MIL_AMBER, false);
		} else if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY) {
			wrap(g, "左格数、中秒数、右最低离地。秒数越大越慢。下滑不会低于最低离地。", ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind == DsNodeKind.TAIL_GUN) {
			wrap(g, "图上有这块再写入就开尾炮，删掉再写入就关。左射程、中点射秒、右冷却秒。不挡 AGM/39。",
					ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind == DsNodeKind.TURN_BEAM) {
			wrap(g, "机头转到与来袭导弹方位差 90°，取更近的一侧。", ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind == DsNodeKind.TURN_CRANK) {
			wrap(g, "预备39线：机头偏开目标 1–2 点或 10–11 点靠近，锁定无来弹时走这条，脱锁则回转目标。",
					ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind.motion()) {
			wrap(g, "按住飞，直到走到另一块。", ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind == DsNodeKind.START) {
			wrap(g, "每拍从这里开始。绿口可接多条，点线断一条。保存程序（Ctrl+S），写入上船。",
					ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		} else if (node.kind.tune()) {
			String tip = node.kind == DsNodeKind.CFG_YAW_RATE || node.kind == DsNodeKind.CFG_PITCH_RATE
					? "本模航向按 度/拍 转；写入 TAOV 飞控时 ÷5 = rad/s 上限，低于理想速度 3/4 时按速度平方降，静止为 0。俯仰 0 = 关，不写飞控。"
					: "写入或热改动会改船上对应方块。本模弹种不改 TAOV 弹种。";
			wrap(g, tip, ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
			node.ensureTune();
			int i = DsTuneSheet.clampIndex(node.kind, node.arg1);
			g.drawString(font, DsTuneSheet.name(node.kind, i), ix, top + 152, RadarWorkstationUi.MIL_PHOS, false);
			if (node.tune != null && i < node.tune.length) {
				g.drawString(font, DsTuneSheet.format(node.kind, i, node.tune[i]), ix + 34, top + 170,
						RadarWorkstationUi.MIL_TEXT, false);
			}
		} else if (node.kind.combat()) {
			wrap(g, "走到这里就做，这一拍结束。", ix, ty, INS_W - 4, RadarWorkstationUi.MIL_MUTED);
		}
		if (node.kind.hasArg() && !node.kind.tune()) {
			String arg = node.argText();
			if (node.kind == DsNodeKind.FIRE_CLOSE || node.kind == DsNodeKind.FIRE_FAR) {
				arg = editSlot == 1 ? "间隔 " + (node.arg1 > 0 ? node.arg1 / 20.0f : 0.5f) + "秒"
						: "发数 " + Math.round(node.argVal);
			} else if (node.kind == DsNodeKind.FIRE_GUN) {
				arg = "间隔 " + (node.arg1 > 0 ? node.arg1 / 20.0f : 0.5f) + "秒";
			} else if (node.kind == DsNodeKind.TAIL_GUN) {
				if (editSlot == 2) {
					float sec = (node.arg1 > 0 ? node.arg1 : 100) / 20.0f;
					arg = "冷却 " + (Math.round(sec * 10.0f) / 10.0f) + "秒";
				} else if (editSlot == 1) {
					float sec = (node.arg0 > 0 ? node.arg0 : 60) / 20.0f;
					arg = "点射 " + (Math.round(sec * 10.0f) / 10.0f) + "秒";
				} else {
					arg = "射程 " + Math.round(node.argVal <= 0.0f ? 200.0f : node.argVal) + "格";
				}
			} else if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY) {
				if (editSlot == 2) {
					arg = "最低离地 " + (node.arg0 > 0 ? node.arg0 : 20);
				} else if (editSlot == 1) {
					float sec = node.arg1 > 0 ? node.arg1 / 20.0f : 4.0f;
					arg = "用时 " + (Math.round(sec * 10.0f) / 10.0f) + "秒";
				} else {
					arg = "格数 " + Math.round(node.argVal <= 0.0f ? 20.0f : node.argVal);
				}
			} else if (node.kind == DsNodeKind.IF && node.expr != null) {
				arg = node.expr.face();
			}
			if (arg != null && !arg.isEmpty()) {
				g.drawString(font, arg, ix + 34, top + 170, RadarWorkstationUi.MIL_TEXT, false);
			}
		}
	}

	private void wrap(GuiGraphics g, String text, int x, int y, int maxW, int color) {
		if (text == null || text.isEmpty()) {
			return;
		}
		int line = y;
		String rest = text;
		int guard = 0;
		while (!rest.isEmpty() && guard++ < 4) {
			int cut = rest.length();
			while (cut > 1 && font.width(rest.substring(0, cut)) > maxW) {
				cut--;
			}
			g.drawString(font, rest.substring(0, cut), x, line, color, false);
			rest = rest.substring(cut);
			line += 10;
		}
	}

	private void drawWires(GuiGraphics g, DsGraphNode node) {
		if (node.kind == DsNodeKind.START) {
			for (int id : node.nexts()) {
				drawLink(g, node, find(id), true);
			}
		} else if (node.next >= 0) {
			drawLink(g, node, find(node.next), true);
		}
		if (node.kind != null && node.kind.branch() && node.alt >= 0) {
			drawLink(g, node, find(node.alt), false);
		}
	}

	private void drawLink(GuiGraphics g, DsGraphNode from, DsGraphNode to, boolean yes) {
		if (to == null) {
			return;
		}
		int color = yes ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER;
		int x1 = pinX(from, yes);
		int y1 = pinY(from, yes);
		int x2 = inX(to);
		int y2 = inY(to);
		manhattan(g, x1, y1, x2, y2, color);
	}

	private void manhattan(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
		int stub = Math.max(4, Math.round(12 * zoom));
		int mid = x1 + stub;
		if (x2 > mid + 8) {
			mid = x1 + Math.max(stub, (x2 - x1) / 3);
		}
		hline(g, x1, mid, y1, color);
		vline(g, mid, y1, y2, color);
		hline(g, mid, x2, y2, color);
	}

	private void drawNode(GuiGraphics g, DsGraphNode node, boolean on) {
		int x = nx(node);
		int y = ny(node);
		int nw = node.boxW();
		int nh = node.boxH();
		var pose = g.pose();
		pose.pushPose();
		pose.translate(x, y, 0.0);
		pose.scale(zoom, zoom, 1.0f);
		pose.translate(-x, -y, 0.0);
		int fill = fillOf(node.kind);
		int border = on ? 0xFFE8FFE0 : (node.kind == DsNodeKind.NOTE ? 0xFFC8B060 : 0xFF3A7A62);
		if (node.kind == DsNodeKind.START) {
			fillHat(g, x, y, nw, nh, fill, border);
		} else if (node.kind.branch()) {
			fillHex(g, x, y, nw, nh, fill, border);
		} else {
			fillRound(g, x, y, nw, nh, fill, border);
		}
		g.fill(x + 2, y + 1, x + nw - 2, y + 2, node.kind == DsNodeKind.NOTE ? 0x66C8B060 : 0x553CFF6A);
		if (node.kind == DsNodeKind.NOTE) {
			drawNoteBody(g, node, x, y, nw);
		} else if (node.kind == DsNodeKind.CFG_WEAPON) {
			drawTuneSlots(g, node, x, y, nw, on);
		} else if (node.slotCount() > 0 && (node.kind == DsNodeKind.FIRE_CLOSE || node.kind == DsNodeKind.FIRE_FAR
				|| node.kind == DsNodeKind.FIRE_GUN || node.kind == DsNodeKind.IF
				|| node.kind == DsNodeKind.SET_VAR || node.kind == DsNodeKind.SPEED_UP
				|| node.kind == DsNodeKind.SPEED_DOWN || node.kind == DsNodeKind.WAIT
				|| node.kind == DsNodeKind.COOLDOWN || node.kind == DsNodeKind.RTB
				|| node.kind == DsNodeKind.TURN_LEFT || node.kind == DsNodeKind.TURN_RIGHT
				|| node.kind == DsNodeKind.CLIMB || node.kind == DsNodeKind.DIVE
				|| node.kind == DsNodeKind.CFG_WEPCLASS || node.kind == DsNodeKind.TURN_BEAM
				|| node.kind == DsNodeKind.TURN_CRANK
				|| node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY
				|| node.kind == DsNodeKind.TAIL_GUN)) {
			drawValueSlots(g, node, x, y, nw, nh, on);
		} else {
			String face = node.face();
			int tx = x + (node.kind.branch() ? 10 : 8);
			int maxText = node.kind.branch() ? nw - 36 : nw - 12;
			if (maxText < 24) {
				maxText = 24;
			}
			if (nh >= 34 && font.width(face) > maxText) {
				int cut = face.length();
				while (cut > 1 && font.width(face.substring(0, cut)) > maxText) {
					cut--;
				}
				g.drawString(font, face.substring(0, cut), tx, y + 4, 0xFFE8FFE0, false);
				g.drawString(font, face.substring(cut), tx, y + 16, 0xFFE8FFE0, false);
			} else {
				int ty = y + Math.max(4, (nh - 8) / 2);
				g.drawString(font, face, tx, ty, 0xFFE8FFE0, false);
			}
		}
		if (node.kind != DsNodeKind.START && node.kind != DsNodeKind.NOTE) {
			g.fill(x - 3, y + nh / 2 - 2, x, y + nh / 2 + 3, 0xFF3A7A62);
		}
		if (node.kind.branch()) {
			g.drawString(font, "是", x + nw - 22, y + 2, RadarWorkstationUi.MIL_PHOS, false);
			g.drawString(font, "否", x + nw - 22, y + nh - 11, RadarWorkstationUi.MIL_AMBER, false);
			drawPin(g, x + nw, y + 6, RadarWorkstationUi.MIL_PHOS);
			drawPin(g, x + nw, y + nh - 8, RadarWorkstationUi.MIL_AMBER);
		} else if (node.kind != DsNodeKind.NOTE) {
			drawPin(g, x + nw, y + nh / 2 - 2, RadarWorkstationUi.MIL_PHOS);
		}
		pose.popPose();
	}

	private static void drawPin(GuiGraphics g, int x, int y, int color) {
		g.fill(x, y - 2, x + 6, y + 3, color);
	}

	private void drawNoteBody(GuiGraphics g, DsGraphNode node, int x, int y, int nw) {
		String text = DsNoteText.of(node.arg0);
		if (text == null || text.isEmpty()) {
			return;
		}
		int max = nw - 12;
		int lineY = y + 5;
		String rest = text;
		int lines = 0;
		while (!rest.isEmpty() && lines < 5) {
			int cut = rest.length();
			while (cut > 1 && font.width(rest.substring(0, cut)) > max) {
				cut--;
			}
			if (cut < rest.length()) {
				int sp = rest.lastIndexOf('；', cut - 1);
				if (sp < 8) {
					sp = rest.lastIndexOf('，', cut - 1);
				}
				if (sp >= 8) {
					cut = sp + 1;
				}
			}
			g.drawString(font, rest.substring(0, cut), x + 6, lineY, 0xFFEDE4B0, false);
			rest = rest.substring(cut);
			lineY += 11;
			lines++;
		}
	}

	private void drawArgPill(GuiGraphics g, int x, int y, int h, String arg) {
		int tw = font.width(arg) + 8;
		int py = y + 4;
		int ph = Math.max(12, h - 8);
		g.fill(x + 3, py, x + tw - 3, py + ph, 0xFF081410);
		g.fill(x, py + 3, x + tw, py + ph - 3, 0xFF081410);
		g.fill(x + 3, py, x + tw - 3, py + 1, 0xFF3A8A68);
		g.drawString(font, arg, x + 4, py + Math.max(1, (ph - 8) / 2), 0xFFE8FFE0, false);
	}

	private static void fillHex(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
		int n = Math.min(8, Math.max(6, h / 3));
		g.fill(x + n, y, x + w - n, y + h, fill);
		for (int i = 0; i < n; i++) {
			int t = (i * (h / 2)) / n;
			g.fill(x + n - 1 - i, y + t, x + n - i, y + h - t, fill);
			g.fill(x + w - n + i, y + t, x + w - n + 1 + i, y + h - t, fill);
		}
		g.fill(x + n, y, x + w - n, y + 1, border);
		g.fill(x + n, y + h - 1, x + w - n, y + h, border);
		g.fill(x, y + h / 2 - 1, x + 2, y + h / 2 + 1, border);
		g.fill(x + w - 2, y + h / 2 - 1, x + w, y + h / 2 + 1, border);
	}

	private static void fillRound(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
		int r = 5;
		g.fill(x + r, y, x + w - r, y + h, fill);
		g.fill(x, y + r, x + w, y + h - r, fill);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
		g.fill(x + r, y, x + w - r, y + 1, border);
		g.fill(x + r, y + h - 1, x + w - r, y + h, border);
		g.fill(x, y + r, x + 1, y + h - r, border);
		g.fill(x + w - 1, y + r, x + w, y + h - r, border);
	}

	private static void fillHat(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
		g.fill(x + 10, y - 3, x + 30, y + 2, fill);
		g.fill(x + 12, y - 4, x + 28, y - 1, fill);
		fillRound(g, x, y, w, h, fill, border);
		g.fill(x + 10, y - 3, x + 30, y - 2, border);
	}

	private static int fillOf(DsNodeKind kind) {
		if (kind == DsNodeKind.START) {
			return 0xFF6A4A08;
		}
		if (kind != null && kind.branch()) {
			return 0xFF0A4A58;
		}
		if (kind != null && kind.motion()) {
			return 0xFF143A68;
		}
		if (kind == DsNodeKind.ENGAGE || kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR
				|| kind == DsNodeKind.FIRE_GUN) {
			return 0xFF0E3A22;
		}
		if (kind == DsNodeKind.TURN_BEAM) {
			return 0xFF143A68;
		}
		if (kind == DsNodeKind.WAIT || kind == DsNodeKind.COOLDOWN || kind == DsNodeKind.GOTO
				|| kind == DsNodeKind.SET_VAR) {
			return 0xFF3A2A08;
		}
		if (kind == DsNodeKind.DEFEND || kind == DsNodeKind.CHAFF || kind == DsNodeKind.TAIL_GUN) {
			return 0xFF102848;
		}
		if (kind == DsNodeKind.RTB) {
			return 0xFF3A2410;
		}
		if (kind == DsNodeKind.NOTE) {
			return 0xFF4A3A10;
		}
		if (kind != null && kind.tune()) {
			return 0xFF3A4A10;
		}
		return 0xFF1A2420;
	}

	private void hline(GuiGraphics g, int x1, int x2, int y, int color) {
		g.fill(Math.min(x1, x2), y, Math.max(x1, x2) + 1, y + 1, color);
	}

	private void vline(GuiGraphics g, int x, int y1, int y2, int color) {
		g.fill(x, Math.min(y1, y2), x + 1, Math.max(y1, y2) + 1, color);
	}

	private DsEngagePolicy editorPolicy() {
		DsEngagePolicy policy = new DsEngagePolicy();
		policy.difficulty = Mth.clamp(difficulty, 1, 5);
		policy.lockTicks = Mth.clamp(lockTicks, 1, 200);
		policy.cooldownTicks = Mth.clamp(cooldownTicks, 1, 200);
		policy.salvo = Mth.clamp(salvo, 1, 8);
		policy.minRange = minRange;
		policy.maxRange = Math.max(minRange, maxRange);
		policy.allowRack = allowRack;
		policy.allowOrdinance = allowOrdinance;
		policy.allowAam = allowAam;
		policy.allowSam = allowSam;
		policy.allowAgm = allowAgm;
		policy.noseOn = noseOn;
		return policy;
	}

	private void save() {
		if (saved) {
			return;
		}
		saved = true;
		customProgram = true;
		DsGraphProgram graph = new DsGraphProgram(nodes).readyToInstall();
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(graph, editorPolicy());
		DsPolicyChannel.sendToServer(new DsPolicySavePacket(pos, true, policy, graph));
	}

	private void persistDocument() {
		if (docGroup) {
			String name = docName == null || docName.isBlank()
					? (groupBox == null ? "群" : groupBox.getValue())
					: docName;
			if (name == null || name.isBlank()) {
				name = "群";
			}
			try {
				DsGroupFiles.write(name, new DsGraphProgram(nodes));
				docName = DsGroupFiles.sanitize(name);
				DsEditorDoc.accept(docName, true);
				toast("已保存积木群「" + docName + "」");
				String keep = docName;
				init();
				if (groupBox != null) {
					groupBox.setValue(keep);
				}
			} catch (Exception ignored) {
				tell("积木群保存失败");
			}
			return;
		}
		String name = docName == null || docName.isBlank() ? "program" : docName;
		name = DsLibraryOps.sanitize(name);
		DsGraphProgram graph = new DsGraphProgram(nodes);
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(graph, editorPolicy());
		DsLibraryEntry entry = new DsLibraryEntry();
		entry.name = name;
		entry.air = airConsole;
		entry.bomber = bomberAirframe || DsGraphProgram.looksLikeBomber(graph)
				|| DsGraphProgram.looksLikePgm(graph);
		entry.time = System.currentTimeMillis();
		entry.program = graph;
		entry.policy = policy;
		try {
			DsProgramFiles.write(entry);
		} catch (Exception ex) {
			tell("本地保存失败");
			return;
		}
		DsPolicyChannel.sendToServer(new DsLibraryActionPacket(
				pos, DsLibraryActionPacket.SAVE_STAY, name, "", entry.bomber, graph, policy));
		docName = name;
		DsEditorDoc.accept(name, false);
	}

	private void toast(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null && mc.player != null) {
			mc.player.displayClientMessage(Component.literal(msg), true);
		}
	}

	private void applyDifficulty(int diff) {
		DsEngagePolicy preset = DsEngagePolicy.fromDifficulty(diff);
		difficulty = preset.difficulty;
		lockTicks = preset.lockTicks;
		cooldownTicks = preset.cooldownTicks;
		salvo = preset.salvo;
		minRange = preset.minRange;
		maxRange = preset.maxRange;
		allowRack = preset.allowRack;
		allowOrdinance = preset.allowOrdinance;
		allowAam = preset.allowAam;
		allowSam = preset.allowSam;
		allowAgm = preset.allowAgm;
		noseOn = preset.noseOn;
	}

	private void addNode(DsNodeKind kind) {
		int n = nodes.size();
		addNodeAt(kind, 8 + (n % 3) * 96, 8 + (n / 3) * 32);
	}

	private void addNodeAt(DsNodeKind kind, int x, int y) {
		if (kind == null) {
			return;
		}
		DsGraphNode over = overlappingNode(x, y);
		if (over != null && over.kind != DsNodeKind.START && kind != DsNodeKind.START) {
			replaceKind(over, kind);
			return;
		}
		if (nodes.size() >= DsGraphProgram.MAX_NODES) {
			tell("积木已满（" + DsGraphProgram.MAX_NODES + "），插不进去");
			return;
		}
		int id = 1;
		for (DsGraphNode node : nodes) {
			if (node.id >= id) {
				id = node.id + 1;
			}
		}
		DsGraphNode node = new DsGraphNode(id, kind, 0, 0, -1, -1);
		node.seedDefaults();
		node.x = snap(Mth.clamp(x, 0, 8000));
		node.y = snap(Mth.clamp(y, 0, 8000));
		nodes.add(node);
		selected = id;
		wireMode = 0;
		customProgram = true;
		applyTab();
	}

	private DsGraphNode overlappingNode(int x, int y) {
		for (DsGraphNode node : nodes) {
			if (node == null || node.kind == DsNodeKind.START) {
				continue;
			}
			if (x + 8 >= node.x && x <= node.x + node.boxW() - 8
					&& y + 8 >= node.y && y <= node.y + node.boxH() - 8) {
				return node;
			}
		}
		return null;
	}

	private void replaceKind(DsGraphNode node, DsNodeKind kind) {
		if (node == null || kind == null || node.kind == DsNodeKind.START) {
			return;
		}
		int keepNext = node.next;
		int keepAlt = node.alt;
		node.kind = kind;
		node.arg0 = 0;
		node.arg1 = 0;
		node.argVal = 0.0f;
		node.tune = null;
		node.expr = null;
		node.exprR = null;
		node.more = null;
		node.seedDefaults();
		node.next = keepNext;
		node.alt = kind.branch() ? keepAlt : -1;
		selected = node.id;
		wireMode = 0;
		customProgram = true;
		applyTab();
		tell("已换成「" + node.facePrefix() + "」，原连线还在这个位置");
	}

	private void deleteSelected() {
		Set<Integer> drop = new HashSet<>(boxed);
		if (selected >= 0) {
			drop.add(selected);
		}
		if (drop.isEmpty()) {
			return;
		}
		drop.removeIf(id -> {
			DsGraphNode node = find(id);
			return node == null || node.kind == DsNodeKind.START;
		});
		if (drop.isEmpty()) {
			return;
		}
		nodes.removeIf(node -> drop.contains(node.id));
		for (DsGraphNode other : nodes) {
			other.dropNexts(drop);
			if (drop.contains(other.alt)) {
				other.alt = -1;
			}
		}
		boxed.clear();
		selected = -1;
		wireMode = 0;
		customProgram = true;
		applyTab();
	}

	private void unlinkSelected() {
		DsGraphNode node = find(selected);
		if (node == null) {
			return;
		}
		if (node.kind == DsNodeKind.START) {
			node.clearNexts();
		} else {
			node.next = -1;
			node.alt = -1;
		}
		wireMode = 0;
		customProgram = true;
	}

	private void unlinkStartTo(int targetId) {
		for (DsGraphNode node : nodes) {
			if (node != null && node.kind == DsNodeKind.START && node.removeNext(targetId)) {
				customProgram = true;
				wireMode = 0;
				tell("已断一条开始线");
				return;
			}
		}
	}

	private void useNearest() {
		customProgram = false;
		nodes.clear();
		nodes.addAll((airConsole
				? DsGraphProgram.airProgram(bomberAirframe, agmAirframe, fox2Airframe, bvrAirframe, heliAirframe,
						heliAgmAirframe)
				: DsGraphProgram.starter()).copyNodes());
		clampNodesToCanvas();
		selected = -1;
		wireMode = 0;
		applyTab();
	}

	private void linkTo(int targetId) {
		DsGraphNode from = find(selected);
		if (from == null || targetId == from.id) {
			wireMode = 0;
			return;
		}
		if (wireMode == 2 && from.kind.branch()) {
			from.alt = targetId;
		} else if (from.kind == DsNodeKind.START) {
			from.addNext(targetId);
		} else {
			from.next = targetId;
		}
		wireMode = 0;
		customProgram = true;
	}

	private void cycleCond() {
		DsGraphNode node = find(selected);
		if (node != null && node.kind == DsNodeKind.SET_VAR) {
			node.arg0 = (node.arg0 + 1) % 3;
			customProgram = true;
			applyTab();
			return;
		}
		if (node == null || node.kind != DsNodeKind.IF) {
			return;
		}
		DsIfCond[] all = DsIfCond.values();
		node.arg0 = (node.arg0 + 1) % all.length;
		node.expr = null;
		DsIfCond cond = DsIfCond.byOrdinal(node.arg0);
		if (cond.numeric()) {
			node.argVal = cond.defaultValue();
			if (cond == DsIfCond.WEPCLASS) {
				node.arg1 = DsIfCmp.EQ.ordinal();
			} else if (cond == DsIfCond.NOSE) {
				node.arg1 = DsIfCmp.GT.ordinal();
			}
		} else {
			node.arg1 = 0;
		}
		customProgram = true;
	}

	private void cycleCmp() {
		DsGraphNode node = find(selected);
		if (node == null || node.kind != DsNodeKind.IF) {
			return;
		}
		DsIfCond cond = DsIfCond.byOrdinal(node.arg0);
		if (!cond.numeric()) {
			return;
		}
		node.arg1 = (node.arg1 + 1) % DsIfCmp.values().length;
		customProgram = true;
	}

	private void cyclePreset() {
		DsGraphNode node = find(selected);
		if (node == null || node.kind == null || !node.kind.presetCycle()) {
			return;
		}
		if (node.kind.tune()) {
			node.ensureTune();
		}
		if (node.kind == DsNodeKind.CFG_POLICY) {
			int d = 2;
			if (node.tune != null && node.tune.length > 0) {
				d = Mth.clamp(Math.round(node.tune[0]), 1, 5);
			}
			d = d >= 5 ? 1 : d + 1;
			node.arg0 = d;
			float[] t = DsEngagePolicy.fromDifficulty(d).toTune();
			System.arraycopy(t, 0, node.tune, 0, Math.min(t.length, node.tune.length));
		} else if (node.kind == DsNodeKind.CFG_WEPCLASS) {
			node.arg0 = DsWepClass.clamp(node.arg0 + 1);
			int first = DsWepClass.first(node.arg0);
			for (DsGraphNode other : nodes) {
				if (other != null && (other.kind == DsNodeKind.CFG_WEPKIND || other.kind == DsNodeKind.CFG_WEAPON)) {
					other.arg0 = first;
					other.ensureTune();
					if (other.kind == DsNodeKind.CFG_WEPKIND && other.tune != null && other.tune.length > 0) {
						other.tune[0] = first;
						other.argVal = first;
					}
				}
			}
		} else if (node.kind == DsNodeKind.CFG_WEAPON || node.kind == DsNodeKind.CFG_LOADOUT
				|| node.kind == DsNodeKind.CFG_WEPKIND) {
			int cls = wepClassOfGraph();
			int w = cls >= 0 ? DsWepClass.cycle(cls, node.arg0)
					: (DsTuneSheet.clampWeapon(node.arg0) + 1) % DsTuneSheet.WEAPON_KINDS;
			node.arg0 = w;
			float keepSpeed = node.kind == DsNodeKind.CFG_LOADOUT && node.tune.length > 0 ? node.tune[0] : 0.0f;
			DsTuneSheet.fill(node.kind, w, node.tune);
			if (node.kind == DsNodeKind.CFG_LOADOUT && keepSpeed > 0.0f) {
				node.tune[0] = keepSpeed;
				node.tune[1] = w;
			}
			if (node.kind == DsNodeKind.CFG_WEPKIND && node.tune != null && node.tune.length > 0) {
				node.tune[0] = w;
				node.argVal = w;
			}
		} else {
			node.arg0 = (DsTuneSheet.clampPreset(node.arg0) + 1) % 3;
			DsTuneSheet.fill(node.kind, node.arg0, node.tune);
		}
		customProgram = true;
		applyTab();
	}

	private void cycleTuneField() {
		DsGraphNode node = find(selected);
		if (node == null || node.kind == null || !node.kind.tune()) {
			return;
		}
		int n = DsTuneSheet.len(node.kind);
		if (n <= 0) {
			return;
		}
		node.arg1 = (DsTuneSheet.clampIndex(node.kind, node.arg1) + 1) % n;
		customProgram = true;
	}

	private void hotPush() {
		customProgram = true;
		DsGraphProgram graph = new DsGraphProgram(nodes).readyToInstall();
		DsEngagePolicy policy = DsEngagePolicy.fromProgram(graph, editorPolicy());
		DsPolicyChannel.sendToServer(new DsPolicySavePacket(pos, true, policy, graph));
	}

	private void nudgeTune(DsGraphNode node, int sign) {
		if (node == null || node.kind == null || !node.kind.tune()) {
			return;
		}
		node.ensureTune();
		int i = DsTuneSheet.clampIndex(node.kind, node.arg1);
		if (node.tune == null || i >= node.tune.length) {
			return;
		}
		if (DsTuneSheet.flag(node.kind, i)) {
			node.tune[i] = node.tune[i] >= 0.5f ? 0.0f : 1.0f;
		} else {
			node.tune[i] = DsTuneSheet.clampField(node.kind, i, node.tune[i] + sign * DsTuneSheet.step(node.kind, i));
		}
		customProgram = true;
	}

	private void nudgeArg(int sign) {
		DsGraphNode node = find(selected);
		if (node == null || !node.kind.hasArg()) {
			return;
		}
		if (node.kind.tune()) {
			nudgeTune(node, sign);
			return;
		}
		float step = 15.0f;
		if (node.kind == DsNodeKind.SPEED_UP || node.kind == DsNodeKind.SPEED_DOWN) {
			step = 1.0f;
			node.expr = null;
		} else if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY) {
			if (editSlot == 2) {
				node.arg0 = Math.max(1, (node.arg0 > 0 ? node.arg0 : 20) + sign * 4);
				customProgram = true;
				return;
			}
			if (editSlot == 1) {
				int cur = node.arg1 > 0 ? node.arg1 : 80;
				node.arg1 = Math.max(8, cur + sign * 10);
				customProgram = true;
				return;
			}
			step = 1.0f;
			node.expr = null;
		} else if (node.kind == DsNodeKind.NOTE) {
			node.arg0 = DsNoteText.clamp(node.arg0 + sign);
			customProgram = true;
			return;
		} else if (node.kind == DsNodeKind.TURN_BEAM || node.kind == DsNodeKind.TURN_CRANK) {
			step = node.kind == DsNodeKind.TURN_CRANK ? 5.0f : 15.0f;
			node.expr = null;
		} else if (node.kind == DsNodeKind.CLIMB || node.kind == DsNodeKind.DIVE) {
			step = 8.0f;
			if (node.argVal <= 0.0f) {
				node.argVal = 80.0f;
				customProgram = true;
				return;
			}
		} else if (node.kind == DsNodeKind.IF) {
			DsIfCond cond = DsIfCond.byOrdinal(node.arg0);
			if (cond == DsIfCond.NOSE || cond == DsIfCond.ROUNDS) {
				step = 1.0f;
			} else if (cond == DsIfCond.SPEED || cond == DsIfCond.ALT) {
				step = 4.0f;
			} else {
				step = 40.0f;
			}
		} else if (node.kind == DsNodeKind.IF_NOSE || node.kind == DsNodeKind.IF_ROUNDS) {
			step = 1.0f;
		} else if (node.kind == DsNodeKind.IF_SPEED_LT || node.kind == DsNodeKind.IF_SPEED_GT
				|| node.kind == DsNodeKind.IF_ALT_LT || node.kind == DsNodeKind.IF_ALT_GT) {
			step = 4.0f;
		} else if (node.kind == DsNodeKind.IF_RANGE_LT || node.kind == DsNodeKind.IF_RANGE_GT) {
			step = 40.0f;
		} else if (node.kind == DsNodeKind.WAIT || node.kind == DsNodeKind.COOLDOWN) {
			step = 1.0f;
		} else if (node.kind == DsNodeKind.IF_DETECT) {
			step = 5.0f;
		} else if (node.kind == DsNodeKind.FIRE_FAR || node.kind == DsNodeKind.FIRE_CLOSE) {
			if (editSlot == 1) {
				node.arg1 = Math.max(1, node.arg1 + sign * 2);
				node.exprR = null;
				customProgram = true;
				return;
			}
			step = 1.0f;
			node.expr = null;
		} else if (node.kind == DsNodeKind.FIRE_GUN) {
			node.arg1 = Math.max(1, (node.arg1 > 0 ? node.arg1 : 10) + sign * 2);
			node.exprR = null;
			customProgram = true;
			return;
		} else if (node.kind == DsNodeKind.TAIL_GUN) {
			if (editSlot == 2) {
				node.arg1 = Math.max(20, (node.arg1 > 0 ? node.arg1 : 100) + sign * 10);
				customProgram = true;
				return;
			}
			if (editSlot == 1) {
				node.arg0 = Math.max(10, (node.arg0 > 0 ? node.arg0 : 60) + sign * 10);
				customProgram = true;
				return;
			}
			step = 20.0f;
			if (node.argVal <= 0.0f) {
				node.argVal = 200.0f;
			}
		} else if (node.kind == DsNodeKind.RTB || node.kind == DsNodeKind.SET_VAR) {
			step = 1.0f;
			node.expr = null;
		} else if (node.kind == DsNodeKind.CFG_WEPCLASS) {
			node.arg0 = DsWepClass.clamp(node.arg0 + sign);
			customProgram = true;
			return;
		} else if (node.kind == DsNodeKind.SET_VAR && editSlot == 0 && Screen.hasShiftDown()) {
			node.arg0 = (node.arg0 + 1) % 3;
			customProgram = true;
			return;
		}
		node.argVal = Math.max(0.0f, node.argVal + sign * step);
		customProgram = true;
	}

	private int hitNode(double mx, double my) {
		if (!inCanvas(mx, my)) {
			return -1;
		}
		for (int i = nodes.size() - 1; i >= 0; i--) {
			DsGraphNode node = nodes.get(i);
			int x = nx(node);
			int y = ny(node);
			int nw = sw(node.boxW());
			int nh = sh(node.boxH());
			boolean body = mx >= x && mx < x + nw && my >= y && my < y + nh;
			boolean yesPin = node.kind.branch() && inPin(mx, my, x + nw, y + Math.round(6 * zoom));
			boolean noPin = node.kind.branch() && inPin(mx, my, x + nw, y + nh - Math.round(8 * zoom));
			boolean outPin = !node.kind.branch() && inPin(mx, my, x + nw, y + nh / 2 - Math.round(2 * zoom));
			if (body || yesPin || noPin || outPin) {
				return node.id;
			}
		}
		return -1;
	}

	private int portOf(DsGraphNode node, double mx, double my) {
		int x = nx(node);
		int y = ny(node);
		int nw = sw(node.boxW());
		int nh = sh(node.boxH());
		if (!node.kind.branch() && inPin(mx, my, x + nw, y + nh / 2 - Math.round(2 * zoom))) {
			return 1;
		}
		if (!node.kind.branch()) {
			return 0;
		}
		int edge = Math.round(24 * zoom);
		int pad = Math.round(8 * zoom);
		if (inPin(mx, my, x + nw, y + Math.round(6 * zoom))
				|| (mx >= x + nw - edge && mx < x + nw + pad && my >= y && my < y + nh / 2.0)) {
			return 1;
		}
		if (inPin(mx, my, x + nw, y + nh - Math.round(8 * zoom))
				|| (mx >= x + nw - edge && mx < x + nw + pad && my >= y + nh / 2.0 && my < y + nh + Math.round(4 * zoom))) {
			return 2;
		}
		return 0;
	}

	private boolean inPin(double mx, double my, int px, int py) {
		int pad = Math.max(6, Math.round(6 * zoom));
		return mx >= px - 2 && mx < px + pad + 4 && my >= py - pad && my < py + pad + 1;
	}

	private DsGraphNode find(int id) {
		for (DsGraphNode node : nodes) {
			if (node.id == id) {
				return node;
			}
		}
		return null;
	}

	private void copyLive(DsPolicySyncPacket pkt) {
		shipId = pkt.shipId;
		weapons.clear();
		if (pkt.weapons != null) {
			weapons.addAll(pkt.weapons);
		}
		weaponScroll = Mth.clamp(weaponScroll, 0, maxScroll());
	}

	private void copyEditor(DsPolicySyncPacket pkt) {
		DsEngagePolicy policy = pkt.policy == null ? DsEngagePolicy.fromDifficulty(2) : pkt.policy;
		difficulty = policy.difficulty;
		lockTicks = policy.lockTicks;
		cooldownTicks = policy.cooldownTicks;
		salvo = policy.salvo;
		minRange = policy.minRange;
		maxRange = policy.maxRange;
		allowRack = policy.allowRack;
		allowOrdinance = policy.allowOrdinance;
		allowAam = policy.allowAam;
		allowSam = policy.allowSam;
		allowAgm = policy.allowAgm;
		noseOn = policy.noseOn;
		customProgram = pkt.customProgram;
		nodes.clear();
		DsGraphProgram program = pkt.program;
		if (airConsole && (DsGraphProgram.looksLikeBomber(program) || DsGraphProgram.looksLikePgm(program))) {
			bomberAirframe = true;
		}
		if (airConsole && DsGraphProgram.looksLikeAgm(program)) {
			agmAirframe = true;
			bomberAirframe = true;
		}
		if (airConsole && DsGraphProgram.looksLikeBvr(program)) {
			bvrAirframe = true;
		}
		if (airConsole && DsGraphProgram.looksLikeFox2(program)) {
			fox2Airframe = true;
		}
		if (airConsole && DsGraphProgram.looksLikeHeliGun(program)) {
			heliAirframe = true;
		}
		if (airConsole && DsGraphProgram.looksLikeHeliAgm(program)) {
			heliAgmAirframe = true;
			heliAirframe = true;
		}
		if (program == null || program.isEmpty()) {
			program = airConsole ? DsGraphProgram.airProgram(bomberAirframe, agmAirframe, fox2Airframe, bvrAirframe,
					heliAirframe, heliAgmAirframe) : DsGraphProgram.starter();
		}
		for (DsGraphNode node : program.copyNodes()) {
			nodes.add(node);
		}
		selected = -1;
	}

	private void clampNodesToCanvas() {
		for (DsGraphNode node : nodes) {
			node.x = Mth.clamp(node.x, 0, 8000);
			node.y = Mth.clamp(node.y, 0, 8000);
		}
	}

	private void applyTab() {
		for (AbstractWidget widget : graphWidgets) {
			widget.visible = true;
		}
		DsGraphNode node = find(selected);
		boolean inspect = node != null;
		boolean isIf = inspect && node.kind == DsNodeKind.IF;
		boolean isVar = inspect && node.kind == DsNodeKind.SET_VAR;
		boolean numeric = isIf && DsIfCond.byOrdinal(node.arg0).numeric();
		boolean tune = inspect && node.kind != null && node.kind.tune();
		boolean showVal = inspect && node.kind.hasArg() && (!isIf || numeric || node.expr != null);
		for (int i = 0; i < inspectWidgets.size(); i++) {
			AbstractWidget widget = inspectWidgets.get(i);
			if (i == 0) {
				widget.visible = (isIf || isVar) && !tune;
				if (isVar) {
					widget.setMessage(Component.literal("换格 " + DsExpr.varName(node.arg0)));
				} else if (isIf) {
					widget.setMessage(Component.literal("换条件"));
				}
			} else if (i == 1) {
				widget.visible = numeric && !tune;
			} else if (i == 2 || i == 3) {
				widget.visible = showVal;
			} else if (i == 4) {
				boolean cycle = inspect && node.kind != null && node.kind.presetCycle();
				widget.visible = cycle;
				if (cycle) {
					String label = "换档";
					if (node.kind == DsNodeKind.CFG_WEAPON || node.kind == DsNodeKind.CFG_LOADOUT
							|| node.kind == DsNodeKind.CFG_WEPKIND) {
						label = "换弹种";
					} else if (node.kind == DsNodeKind.CFG_WEPCLASS) {
						label = "换大类";
					} else if (node.kind == DsNodeKind.CFG_POLICY) {
						label = "换难度";
					}
					widget.setMessage(Component.literal(label));
				}
			} else if (i == 5) {
				widget.visible = tune && DsTuneSheet.len(node.kind) > 1;
			} else {
				widget.visible = tune;
			}
		}
	}

	private void tell(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null && mc.player != null) {
			mc.player.displayClientMessage(Component.literal(msg), false);
		}
	}

	private void finishBox() {
		int sx0 = Math.min(boxX0, boxX1);
		int sy0 = Math.min(boxY0, boxY1);
		int sx1 = Math.max(boxX0, boxX1);
		int sy1 = Math.max(boxY0, boxY1);
		if (sx1 - sx0 < 6 && sy1 - sy0 < 6) {
			return;
		}
		if (!Screen.hasShiftDown()) {
			boxed.clear();
		}
		for (DsGraphNode node : nodes) {
			int x = nx(node);
			int y = ny(node);
			int nw = sw(node.boxW());
			int nh = sh(node.boxH());
			if (x < sx1 && x + nw > sx0 && y < sy1 && y + nh > sy0) {
				boxed.add(node.id);
			}
		}
		if (!boxed.isEmpty() && selected < 0) {
			selected = boxed.iterator().next();
			applyTab();
		}
	}

	private void saveBoxedGroup() {
		if (boxed.isEmpty()) {
			tell("先框选积木再 Ctrl+S");
			return;
		}
		String name = groupBox == null ? "" : groupBox.getValue();
		if (name == null || name.isBlank()) {
			name = "群";
		}
		List<DsGraphNode> copy = new ArrayList<>();
		for (DsGraphNode node : nodes) {
			if (boxed.contains(node.id)) {
				copy.add(node.copy());
			}
		}
		if (copy.isEmpty()) {
			tell("框选是空的");
			return;
		}
		try {
			DsGroupFiles.write(name, new DsGraphProgram(copy));
			tell("已存积木群「" + DsGroupFiles.sanitize(name) + "」（本机）");
			String keep = DsGroupFiles.sanitize(name);
			init();
			if (groupBox != null) {
				groupBox.setValue(keep);
			}
		} catch (Exception ignored) {
			tell("积木群保存失败");
		}
	}

	private void insertGroup(String name, int x, int y) {
		DsGraphProgram group = DsGroupFiles.program(name);
		if (group == null || group.isEmpty()) {
			tell("没有积木群「" + name + "」");
			return;
		}
		List<DsGraphNode> src = group.copyNodes();
		src.removeIf(n -> n.kind == DsNodeKind.START);
		if (src.isEmpty()) {
			tell("积木群是空的");
			return;
		}
		if (nodes.size() + src.size() > DsGraphProgram.MAX_NODES) {
			tell("积木已满（" + DsGraphProgram.MAX_NODES + "），这群插不进去");
			return;
		}
		int nextId = 1;
		for (DsGraphNode n : nodes) {
			if (n.id >= nextId) {
				nextId = n.id + 1;
			}
		}
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		for (DsGraphNode n : src) {
			minX = Math.min(minX, n.x);
			minY = Math.min(minY, n.y);
		}
		Map<Integer, Integer> map = new HashMap<>();
		for (DsGraphNode n : src) {
			map.put(n.id, nextId++);
		}
		boxed.clear();
		int last = -1;
		for (DsGraphNode n : src) {
			DsGraphNode c = n.copy();
			c.id = map.get(n.id);
			c.x = snap(Mth.clamp(x + (n.x - minX), 0, 8000));
			c.y = snap(Mth.clamp(y + (n.y - minY), 0, 8000));
			c.remapNexts(map);
			c.alt = c.alt >= 0 ? map.getOrDefault(c.alt, -1) : -1;
			nodes.add(c);
			boxed.add(c.id);
			last = c.id;
		}
		selected = last;
		customProgram = true;
		applyTab();
		tell("已插入积木群「" + name + "」");
	}

	private void palAdd(int col, int y, String label, DsNodeKind kind) {
		palAdd(col, y, label, kind, "");
	}

	private void palAddGroup(int col, int y, String name) {
		palAdd(col, y, name, DsNodeKind.START, name);
	}

	private void palAdd(int col, int y, String label, DsNodeKind kind, String group) {
		palCol.add(col);
		palBaseY.add(y);
		palLabels.add(label);
		palKinds.add(kind);
		palExprs.add(null);
		palGroupNames.add(group == null ? "" : group);
	}

	private void palAddVal(int col, int y, String label, DsExpr expr) {
		palCol.add(col);
		palBaseY.add(y);
		palLabels.add(label);
		palKinds.add(null);
		palExprs.add(expr);
		palGroupNames.add("");
	}

	private int palX(int col) {
		return left + 6 + col * 60;
	}

	private int palHit(double mx, double my) {
		if (my < top + 34 || my >= top + ph - 4 || mx < left + 4 || mx >= canvasX() - 2) {
			return -1;
		}
		int palTop = top + 34;
		int palBot = top + ph - 4;
		for (int i = palKinds.size() - 1; i >= 0; i--) {
			int y = palBaseY.get(i) - palScroll;
			int x = palX(palCol.get(i));
			if (y < palTop || y + 15 > palBot) {
				continue;
			}
			if (mx >= x && mx < x + 58 && my >= y && my < y + 15) {
				return i;
			}
		}
		return -1;
	}

	private boolean beginPalDrag(double mx, double my) {
		int hit = palHit(mx, my);
		if (hit < 0) {
			return false;
		}
		palDragKind = palKinds.get(hit);
		palDragExpr = hit < palExprs.size() ? palExprs.get(hit) : null;
		palDragGroup = hit < palGroupNames.size() ? palGroupNames.get(hit) : "";
		palDragging = true;
		palPressX = (int) mx;
		palPressY = (int) my;
		palGhostX = (int) mx;
		palGhostY = (int) my;
		return true;
	}

	private void finishPalDrag(double mx, double my) {
		DsNodeKind kind = palDragKind;
		DsExpr val = palDragExpr;
		String group = palDragGroup;
		boolean dragged = Math.abs(mx - palPressX) + Math.abs(my - palPressY) >= 6;
		palDragging = false;
		palDragKind = null;
		palDragExpr = null;
		palDragGroup = null;
		if (group != null && !group.isBlank()) {
			if (inCanvas(mx, my) || !dragged) {
				insertGroup(group, Math.round(graphX(mx) - 24.0f / zoom),
						Math.round(graphY(my) - 10.0f / zoom));
			}
			return;
		}
		if (val != null) {
			if (inCanvas(mx, my)) {
				int hit = hitNode(mx, my);
				DsGraphNode node = find(hit);
				if (node != null) {
					int slot = hitSlot(node, mx, my);
					attachExpr(node, val, slot < 0 ? 0 : slot);
				}
			}
			return;
		}
		if (kind == null) {
			return;
		}
		if (inCanvas(mx, my)) {
			int hit = hitNode(mx, my);
			DsGraphNode over = find(hit);
			if (over != null && over.kind != DsNodeKind.START && kind != DsNodeKind.START) {
				replaceKind(over, kind);
				return;
			}
			addNodeAt(kind, Math.round(graphX(mx) - 24.0f / zoom),
					Math.round(graphY(my) - 10.0f / zoom));
			return;
		}
		if (!dragged) {
			addNode(kind);
		}
	}

	private boolean inCanvas(double mx, double my) {
		return mx >= canvasX() && mx < canvasX() + canvasW() && my >= canvasY() && my < canvasY() + canvasH();
	}

	private void attachExpr(DsGraphNode node, DsExpr raw, int slot) {
		if (node == null || raw == null) {
			return;
		}
		DsExpr e = raw.copy();
		if (node.kind == DsNodeKind.IF && slot <= 0) {
			if (e.kind == DsExpr.CMP || e.booleanish()) {
				node.expr = e;
			} else if (e.kind == DsExpr.SENSOR && DsIfCond.byOrdinal(e.a0) == DsIfCond.WEPCLASS) {
				node.expr = DsExpr.cmp(e, DsIfCmp.EQ, DsExpr.lit(0.0f));
			} else {
				node.expr = DsExpr.cmp(e, DsIfCmp.GT, DsExpr.lit(node.argVal == 0.0f ? 20.0f : node.argVal));
			}
		} else if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY) {
			if (slot == 2) {
				if (e.kind == DsExpr.LIT) {
					node.arg0 = Math.max(1, Math.round(e.lit));
				}
			} else if (slot == 1) {
				if (e.kind == DsExpr.LIT) {
					node.arg1 = Math.max(8, Math.round(e.lit * 20.0f));
				}
			} else {
				node.expr = e;
				if (e.kind == DsExpr.LIT) {
					node.argVal = e.lit;
				}
			}
		} else if (node.kind == DsNodeKind.TAIL_GUN) {
			if (slot == 2) {
				if (e.kind == DsExpr.LIT) {
					node.arg1 = Math.max(20, Math.round(e.lit * 20.0f));
				}
			} else if (slot == 1) {
				if (e.kind == DsExpr.LIT) {
					node.arg0 = Math.max(10, Math.round(e.lit * 20.0f));
				}
			} else if (e.kind == DsExpr.LIT) {
				node.argVal = Math.max(20.0f, e.lit);
			}
		} else if (slot >= 1 && (node.kind == DsNodeKind.FIRE_CLOSE || node.kind == DsNodeKind.FIRE_FAR
				|| node.kind == DsNodeKind.FIRE_GUN)) {
			node.exprR = e;
			if (e.kind == DsExpr.LIT) {
				node.arg1 = Math.max(1, Math.round(e.lit * 20.0f));
			}
		} else {
			node.expr = e;
			if (e.kind == DsExpr.LIT) {
				node.argVal = e.lit;
			}
			if (node.kind == DsNodeKind.CFG_WEAPON && slot >= 0) {
				node.ensureTune();
				if (node.tune != null && slot < node.tune.length && e.kind == DsExpr.LIT) {
					node.tune[slot] = e.lit;
					node.arg1 = slot;
				}
			}
		}
		customProgram = true;
		applyTab();
	}

	private int wepClassOfGraph() {
		for (DsGraphNode node : nodes) {
			if (node != null && node.kind == DsNodeKind.CFG_WEPCLASS) {
				return DsWepClass.clamp(node.arg0);
			}
		}
		return -1;
	}

	private int hitSlot(DsGraphNode node, double mx, double my) {
		if (node == null) {
			return -1;
		}
		int n = node.slotCount();
		if (n <= 0) {
			return -1;
		}
		int x = nx(node);
		int y = ny(node);
		int nw = sw(node.boxW());
		int nh = sh(node.boxH());
		if (mx < x || mx >= x + nw || my < y || my >= y + nh) {
			return -1;
		}
		if (node.kind == DsNodeKind.CFG_WEAPON) {
			int row = (int) ((my - y - 4.0 * zoom) / (12.0 * zoom));
			if (row < 0) {
				return 0;
			}
			return Math.min(n - 1, row);
		}
		if (n == 1) {
			return 0;
		}
		if (n >= 3) {
			double t = (mx - x) / (double) nw;
			if (t < 1.0 / 3.0) {
				return 0;
			}
			if (t < 2.0 / 3.0) {
				return 1;
			}
			return 2;
		}
		int mid = x + nw / 2;
		return mx >= mid ? 1 : 0;
	}

	private void drawValueSlots(GuiGraphics g, DsGraphNode node, int x, int y, int nw, int nh, boolean on) {
		g.drawString(font, node.facePrefix(), x + 6, y + 3, 0xFFE8FFE0, false);
		int slotY = y + 16;
		if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY
				|| node.kind == DsNodeKind.TAIL_GUN) {
			boolean lit = on && node.id == selected;
			drawOval(g, x + 6, slotY, 58, 16, slotLabel(node, 0), lit && editSlot == 0);
			drawOval(g, x + 68, slotY, 58, 16, slotLabel(node, 1), lit && editSlot == 1);
			drawOval(g, x + 130, slotY, 60, 16, slotLabel(node, 2), lit && editSlot == 2);
			return;
		}
		if (node.kind == DsNodeKind.FIRE_CLOSE || node.kind == DsNodeKind.FIRE_FAR) {
			drawOval(g, x + 6, slotY, 76, 16, slotLabel(node, 0), on && editSlot == 0 && node.id == selected);
			drawOval(g, x + 86, slotY, 76, 16, slotLabel(node, 1), on && editSlot == 1 && node.id == selected);
			return;
		}
		if (node.kind == DsNodeKind.FIRE_GUN) {
			drawOval(g, x + 6, slotY, 100, 16, "间隔 " + slotLabel(node, 0), on && node.id == selected);
			return;
		}
		drawOval(g, x + 6, slotY, Math.min(nw - 12, 140), 16, slotLabel(node, 0), on && node.id == selected);
	}

	private String slotLabel(DsGraphNode node, int slot) {
		if (slot >= 1) {
			if (node.kind == DsNodeKind.TAIL_GUN) {
				if (slot >= 2) {
					float sec = (node.arg1 > 0 ? node.arg1 : 100) / 20.0f;
					return "冷却" + (Math.round(sec * 10.0f) / 10.0f) + "秒";
				}
				float sec = (node.arg0 > 0 ? node.arg0 : 60) / 20.0f;
				return "点射" + (Math.round(sec * 10.0f) / 10.0f) + "秒";
			}
			if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY) {
				if (slot >= 2) {
					int floor = node.arg0 > 0 ? node.arg0 : 20;
					return "最低离地" + floor;
				}
				float sec = node.arg1 > 0 ? node.arg1 / 20.0f : 4.0f;
				return (Math.round(sec * 10.0f) / 10.0f) + "秒";
			}
			if (node.exprR != null) {
				return node.exprR.face();
			}
			float sec = node.arg1 > 0 ? node.arg1 / 20.0f : 0.5f;
			return "间隔" + (Math.round(sec * 10.0f) / 10.0f) + "秒";
		}
		if (node.kind == DsNodeKind.CLIMB_BY || node.kind == DsNodeKind.DIVE_BY) {
			if (node.expr != null) {
				return node.expr.face() + "格";
			}
			return Math.round(node.argVal <= 0.0f ? 20.0f : node.argVal) + "格";
		}
		if (node.kind == DsNodeKind.TAIL_GUN) {
			return Math.round(node.argVal <= 0.0f ? 200.0f : node.argVal) + "格";
		}
		if (node.expr != null) {
			return node.expr.face();
		}
		if (node.kind == DsNodeKind.FIRE_CLOSE || node.kind == DsNodeKind.FIRE_FAR) {
			return "发数" + Math.round(node.argVal <= 0 ? (node.kind == DsNodeKind.FIRE_CLOSE ? 5 : 1) : node.argVal);
		}
		if (node.kind == DsNodeKind.FIRE_GUN) {
			float sec = node.arg1 > 0 ? node.arg1 / 20.0f : 0.5f;
			return (Math.round(sec * 10.0f) / 10.0f) + "秒";
		}
		if (node.kind == DsNodeKind.CFG_WEPCLASS) {
			return DsWepClass.label(node.arg0);
		}
		String arg = node.argText();
		return arg == null || arg.isEmpty() ? "值" : arg;
	}

	private void drawTuneSlots(GuiGraphics g, DsGraphNode node, int x, int y, int nw, boolean on) {
		node.ensureTune();
		int n = node.slotCount();
		g.drawString(font, "细项 " + DsTuneSheet.weaponLabel(node.arg0), x + 6, y + 2, 0xFFE8FFE0, false);
		for (int i = 0; i < n; i++) {
			int sy = y + 14 + i * 12;
			String name = DsTuneSheet.name(node.kind, i);
			String val = node.tune != null && i < node.tune.length
					? DsTuneSheet.format(node.kind, i, node.tune[i]) : "—";
			boolean lit = on && node.id == selected && node.arg1 == i;
			drawOval(g, x + 4, sy, nw - 8, 11, name + " " + val, lit);
		}
	}

	private void drawOval(GuiGraphics g, int x, int y, int w, int h, String text, boolean on) {
		int fill = on ? 0xFF2A5A38 : 0xFF081410;
		int r = h / 2;
		g.fill(x + r, y, x + w - r, y + h, fill);
		g.fill(x, y + 2, x + w, y + h - 2, fill);
		g.fill(x + r, y, x + w - r, y + 1, on ? 0xFF7CFF9A : 0xFF3A8A68);
		g.drawString(font, text == null ? "" : text, x + 6, y + Math.max(1, (h - 8) / 2), 0xFFE8FFE0, false);
	}

	private void drawMiniOval(GuiGraphics g, int x, int y, int w, int h, String label) {
		drawOval(g, x, y, w, h, label, false);
	}

	private void drawOvalGhost(GuiGraphics g, int mx, int my, String label) {
		int w = Math.max(64, font.width(label) + 16);
		drawOval(g, mx - w / 2, my - 8, w, 16, label, true);
	}

	private void drawGhost(GuiGraphics g, int mx, int my, DsNodeKind kind) {
		DsGraphNode probe = new DsGraphNode(0, kind, 0, 0, -1, -1);
		probe.seedDefaults();
		int w = probe.boxW();
		int h = probe.boxH();
		int x = mx - w / 2;
		int y = my - h / 2;
		int fill = fillOf(kind) & 0x00FFFFFF | 0x99000000;
		if (kind.branch()) {
			fillHex(g, x, y, w, h, fill, RadarWorkstationUi.MIL_PHOS);
		} else {
			fillRound(g, x, y, w, h, fill, RadarWorkstationUi.MIL_PHOS);
		}
		g.drawString(font, probe.face(), x + 8, y + 7, 0xFFE8FFE0, false);
	}

	private int hitStartWire(double mx, double my) {
		DsGraphNode start = null;
		for (DsGraphNode node : nodes) {
			if (node != null && node.kind == DsNodeKind.START) {
				start = node;
				break;
			}
		}
		if (start == null) {
			return -1;
		}
		for (int id : start.nexts()) {
			DsGraphNode to = find(id);
			if (to != null && nearLink(start, to, mx, my)) {
				return id;
			}
		}
		return -1;
	}

	private boolean nearLink(DsGraphNode from, DsGraphNode to, double mx, double my) {
		int x1 = pinX(from, true);
		int y1 = pinY(from, true);
		int x2 = inX(to);
		int y2 = inY(to);
		int stub = Math.max(4, Math.round(12 * zoom));
		int mid = x1 + stub;
		if (x2 > mid + 8) {
			mid = x1 + Math.max(stub, (x2 - x1) / 3);
		}
		return nearSeg(x1, y1, mid, y1, mx, my)
				|| nearSeg(mid, y1, mid, y2, mx, my)
				|| nearSeg(mid, y2, x2, y2, mx, my);
	}

	private boolean nearSeg(int x1, int y1, int x2, int y2, double mx, double my) {
		double dx = x2 - x1;
		double dy = y2 - y1;
		double len2 = dx * dx + dy * dy;
		double t = len2 < 1.0 ? 0.0 : ((mx - x1) * dx + (my - y1) * dy) / len2;
		t = Math.max(0.0, Math.min(1.0, t));
		double px = x1 + t * dx;
		double py = y1 + t * dy;
		double hit = Math.max(4.0, 5.0 * zoom);
		double ddx = mx - px;
		double ddy = my - py;
		return ddx * ddx + ddy * ddy <= hit * hit;
	}

	private int pinX(DsGraphNode node, boolean yes) {
		return toSx(node.x + node.boxW() + 5);
	}

	private int pinY(DsGraphNode node, boolean yes) {
		if (node.kind != null && node.kind.branch()) {
			return toSy(node.y + (yes ? 6 : node.boxH() - 8));
		}
		return toSy(node.y + node.boxH() / 2.0f);
	}

	private int inX(DsGraphNode node) {
		return toSx(node.x - 1);
	}

	private int inY(DsGraphNode node) {
		return toSy(node.y + node.boxH() / 2.0f);
	}

	private float graphX(double mx) {
		return panX + (float) ((mx - canvasX()) / zoom);
	}

	private float graphY(double my) {
		return panY + (float) ((my - canvasY()) / zoom);
	}

	private int toSx(float gx) {
		return Math.round(canvasX() + (gx - panX) * zoom);
	}

	private int toSy(float gy) {
		return Math.round(canvasY() + (gy - panY) * zoom);
	}

	private int nx(DsGraphNode node) {
		return toSx(node.x);
	}

	private int ny(DsGraphNode node) {
		return toSy(node.y);
	}

	private int sw(int w) {
		return Math.max(1, Math.round(w * zoom));
	}

	private int sh(int h) {
		return Math.max(1, Math.round(h * zoom));
	}

	private void zoomCanvas(double mx, double my, double delta) {
		float gx = graphX(mx);
		float gy = graphY(my);
		float factor = delta > 0.0 ? 1.12f : 1.0f / 1.12f;
		float next = Mth.clamp(zoom * factor, ZOOM_MIN, ZOOM_MAX);
		if (next == zoom) {
			return;
		}
		zoom = next;
		panX = gx - (float) ((mx - canvasX()) / zoom);
		panY = gy - (float) ((my - canvasY()) / zoom);
	}

	private static int snap(int v) {
		if (v < 0) {
			return 0;
		}
		return (v + GRID / 2) / GRID * GRID;
	}

	private AbstractWidget step(int x, int y, int sign, Runnable edit) {
		return addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, 14, 14,
				Component.literal(sign < 0 ? "-" : "+"), b -> edit.run()));
	}

	private AbstractWidget toggle(int x, int y, String label, java.util.function.BooleanSupplier on,
			java.util.function.Consumer<Boolean> set) {
		return addRenderableWidget(new RadarGuiTheme.SelectableButton(x, y, 40, 14,
				Component.literal(label), b -> set.accept(!on.getAsBoolean()), on));
	}

	private String policyStrip() {
		return "难度" + difficulty + "  锁" + lockTicks + "t  冷却" + cooldownTicks + "t  齐射" + salvo
				+ "  " + (int) minRange + "–" + (int) maxRange;
	}

	private int canvasX() {
		return left + PAL_W + 8;
	}

	private int canvasY() {
		return top + 56;
	}

	private int canvasW() {
		return Math.max(80, pw - PAL_W - INS_W - 20);
	}

	private int canvasH() {
		return Math.max(80, ph - 56 - 6);
	}

	private int inspectX() {
		return left + pw - INS_W - 8;
	}

	private boolean inWeaponBox(double mx, double my) {
		int boxY = top + 134;
		int boxH = Math.max(90, ph - 168);
		return mx >= left + 8 && mx <= left + pw - 8 && my >= boxY && my <= boxY + boxH;
	}

	private int maxScroll() {
		return Math.max(0, weapons.size() - 6);
	}
}
