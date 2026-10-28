package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.TrackHydroKeys;
import com.yourname.radaraddon.network.TrackConfigPacket;
import com.yourname.radaraddon.network.TrackNetwork;
import com.yourname.radaraddon.vehicle.wheel.TrackAdjust;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackHydroControl;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * TR-3 履带悬挂界面（空手右键履带格打开，管点到的这一整排）：
 * <ul>
 *   <li>液气悬挂：选通道 1–4，点每格的按钮循环"不跟 / 升键升 / 升键降"，或整排套用（全升 / 全降 / 前升后降 / 前降后升 / 清空）；
 *       每格上面的条 = 当前升高；"升高归零"把整排放回原高；底下列出各通道当前绑的键（控制设置里改）；</li>
 *   <li>端轮：诱导轮 / 主动轮上下、前后各挪 1 px（同扳手左键），换外形预设，拆装侧裙。</li>
 * </ul>
 * 数据读客户端同步来的履带格；按钮经履带通道发 {@link TrackConfigPacket}。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class TrackConfigScreen extends Screen {
	private static final int PW = 340, PH = 252, MAX_CELLS = 24;

	private final BlockPos pos;
	private int left, top, channel;
	private final List<Button> cellButtons = new ArrayList<>();

	public TrackConfigScreen(BlockPos pos) {
		super(Component.translatable("radaraddon.track.ui.title"));
		this.pos = pos;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		left = (width - PW) / 2;
		top = (height - PH) / 2;
		cellButtons.clear();
		for (int c = 0; c < TrackHydroControl.CHANNELS; c++) {
			int ch = c;
			Component label = Component.translatable("radaraddon.track.ui.channel", c + 1);
			addRenderableWidget(Button.builder(c == channel ? Component.literal("▶ ").append(label) : label, b -> {
				channel = ch;
				rebuildWidgets();
			}).bounds(left + 8 + c * 64, top + 20, 60, 16).build());
		}
		String[] pats = {"all_up", "all_down", "pitch_up", "pitch_down", "clear"};
		int[] codes = {TrackConfigPacket.PAT_ALL_UP, TrackConfigPacket.PAT_ALL_DOWN, TrackConfigPacket.PAT_PITCH_UP,
				TrackConfigPacket.PAT_PITCH_DOWN, TrackConfigPacket.PAT_CLEAR};
		for (int k = 0; k < pats.length; k++) {
			int code = codes[k];
			addRenderableWidget(Button.builder(Component.translatable("radaraddon.track.ui.pat." + pats[k]),
					b -> send(TrackConfigPacket.OP_PATTERN, 0, channel, code)).bounds(left + 8 + k * 65, top + 40, 62, 16).build());
		}
		int n = Math.min(MAX_CELLS, rowSize());
		int cw = cellWidth(n);
		for (int i = 0; i < n; i++) {
			int idx = i;
			Button b = Button.builder(Component.literal("·"), btn -> cycle(idx)).bounds(left + 12 + i * cw, top + 108, cw - 2, 16).build();
			cellButtons.add(addRenderableWidget(b));
		}
		addRenderableWidget(Button.builder(Component.translatable("radaraddon.track.ui.level"),
				b -> send(TrackConfigPacket.OP_LEVEL, 0, 0, 0)).bounds(left + PW - 92, top + 128, 84, 16).build());
		endRow(0, top + 152);
		endRow(1, top + 172);
		addRenderableWidget(Button.builder(Component.translatable("radaraddon.track.ui.preset"),
				b -> send(TrackConfigPacket.OP_PRESET, 0, 0, 0)).bounds(left + PW - 92, top + 152, 84, 16).build());
		addRenderableWidget(Button.builder(Component.translatable("radaraddon.track.ui.skirt"),
				b -> send(TrackConfigPacket.OP_SKIRT, 0, 0, 0)).bounds(left + PW - 92, top + 172, 84, 16).build());
		refreshCells();
	}

	/** 端轮一行：▲ ▼（上下）◀ ▶（往里 / 往外），每下 1 px，按住 Shift 4 px。 */
	private void endRow(int which, int y) {
		int x = left + 150;
		addRenderableWidget(Button.builder(Component.literal("▲"), b -> nudge(which, 1, 0)).bounds(x, y, 18, 16).build());
		addRenderableWidget(Button.builder(Component.literal("▼"), b -> nudge(which, -1, 0)).bounds(x + 20, y, 18, 16).build());
		addRenderableWidget(Button.builder(Component.literal("◀"), b -> nudge(which, 0, -1)).bounds(x + 44, y, 18, 16).build());
		addRenderableWidget(Button.builder(Component.literal("▶"), b -> nudge(which, 0, 1)).bounds(x + 64, y, 18, 16).build());
	}

	private void nudge(int which, int dy, int dz) {
		int k = hasShiftDown() ? 4 : 1;
		send(TrackConfigPacket.OP_END, which, dy * k, dz * k);
	}

	private static int cellWidth(int n) {
		return Math.max(10, Math.min(24, (PW - 24) / Math.max(1, n)));
	}

	private void cycle(int i) {
		TrackBlockEntity t = cell(i);
		int v = t == null ? 0 : t.hydroChannel(channel);
		send(TrackConfigPacket.OP_CHANNEL, i, channel, v == 0 ? 1 : v == 1 ? -1 : 0);
	}

	private void send(int op, int a, int b, int c) {
		TrackNetwork.sendToServer(new TrackConfigPacket(pos, op, a, b, c));
	}

	private Level level() {
		return minecraft == null ? null : minecraft.level;
	}

	private int rowSize() {
		return TrackAdjust.rowSize(level(), pos);
	}

	private TrackBlockEntity cell(int i) {
		Level l = level();
		return l == null ? null : TrackAdjust.rowCell(l, pos, i);
	}

	@Override
	public void tick() {
		super.tick();
		Level l = level();
		if (l == null || !(l.getBlockState(pos).getBlock() instanceof TrackBlock)) {
			onClose();
			return;
		}
		if (Math.min(MAX_CELLS, rowSize()) != cellButtons.size()) rebuildWidgets();
		else refreshCells();
	}

	private void refreshCells() {
		for (int i = 0; i < cellButtons.size(); i++) {
			TrackBlockEntity t = cell(i);
			int v = t == null ? 0 : t.hydroChannel(channel);
			cellButtons.get(i).setMessage(Component.literal(v > 0 ? "↑" : v < 0 ? "↓" : "·"));
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		g.fill(0, 0, width, height, 0xC0020404);
		RadarWorkstationUi.drawMilFrame(g, left, top, PW, PH);
		RadarGuiTheme.drawScanlines(g, left + 2, top + 16, PW - 4, PH - 18);
		g.drawString(font, title, left + 8, top + 4, RadarWorkstationUi.MIL_PHOS, false);
		int n = Math.min(MAX_CELLS, rowSize()), cw = cellWidth(n);
		TrackBlockEntity any = cell(0);
		RadarWorkstationUi.drawGroupBox(g, font, left + 8, top + 60, PW - 16, 88, "HYDRO");
		g.drawString(font, Component.translatable("radaraddon.track.ui.front"), left + 12, top + 68, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, Component.translatable("radaraddon.track.ui.rear"), left + 12 + Math.max(0, n * cw - 14), top + 68,
				RadarWorkstationUi.MIL_TEXT, false);
		for (int i = 0; i < n; i++) {
			TrackBlockEntity t = cell(i);
			if (t == null) continue;
			double frac = t.hydroNow() / TrackPose.hydroMax(t.kind());
			int x = left + 12 + i * cw, h = (int) Math.round(24 * Math.max(0.0, Math.min(1.0, frac)));
			g.fill(x + 2, top + 80, x + cw - 4, top + 104, 0x40203828);
			if (h > 0) g.fill(x + 2, top + 104 - h, x + cw - 4, top + 104, RadarWorkstationUi.MIL_PHOS);
		}
		if (any != null) {
			g.drawString(font, Component.translatable("radaraddon.track.ui.max", String.format(java.util.Locale.ROOT, "%.2f",
					TrackPose.hydroMax(any.kind()))), left + 12, top + 132, RadarWorkstationUi.MIL_TEXT, false);
		}
		RadarWorkstationUi.drawGroupBox(g, font, left + 8, top + 148, PW - 108, 44,
				Component.translatable("radaraddon.track.ui.end_hint").getString());
		TrackBlockEntity f = cell(0), r = cell(Math.max(0, rowSize() - 1));
		endLabel(g, "radaraddon.track.ui.idler", f, top + 156);
		endLabel(g, "radaraddon.track.ui.sprocket", r, top + 176);
		RadarWorkstationUi.drawGroupBox(g, font, left + 8, top + 196, PW - 16, 50, "KEYS");
		for (int c = 0; c < TrackHydroControl.CHANNELS; c++) {
			Component line = Component.translatable("radaraddon.track.ui.keys", c + 1, TrackHydroKeys.UP[c].getTranslatedKeyMessage(),
					TrackHydroKeys.DOWN[c].getTranslatedKeyMessage());
			g.drawString(font, line, left + 14 + (c % 2) * 162, top + 204 + (c / 2) * 11, RadarWorkstationUi.MIL_TEXT, false);
		}
		g.drawString(font, Component.translatable("radaraddon.track.ui.reset", TrackHydroKeys.RESET.getTranslatedKeyMessage()),
				left + 14, top + 228, RadarWorkstationUi.MIL_TEXT, false);
		super.render(g, mx, my, pt);
	}

	private void endLabel(GuiGraphics g, String key, TrackBlockEntity t, int y) {
		String v = t == null || rowSize() < 2 ? "—" : t.endDy() + " / " + t.endDz();
		g.drawString(font, Component.translatable(key, v), left + 14, y + 4, RadarWorkstationUi.MIL_TEXT, false);
	}
}
