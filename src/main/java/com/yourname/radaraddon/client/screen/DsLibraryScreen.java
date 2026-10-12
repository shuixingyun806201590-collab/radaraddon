package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.BlueprintImportClient;
import com.yourname.radaraddon.client.BlueprintLocalFiles;
import com.yourname.radaraddon.client.DsEditorDoc;
import com.yourname.radaraddon.client.DsGroupFiles;
import com.yourname.radaraddon.client.DsLibraryPreview;
import com.yourname.radaraddon.client.DsProgramFiles;
import com.yourname.radaraddon.deadlystrike.DsEngagePolicy;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsLibraryActionPacket;
import com.yourname.radaraddon.deadlystrike.DsLibraryEntry;
import com.yourname.radaraddon.deadlystrike.DsLibraryListPacket;
import com.yourname.radaraddon.deadlystrike.DsPolicyChannel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * ARMA3 式程序库主菜单。顶层 Screen，无内部类。
 */
@OnlyIn(Dist.CLIENT)
public class DsLibraryScreen extends Screen {

	private static final SimpleDateFormat TIME = new SimpleDateFormat("MM-dd HH:mm");
	private static final int ROW = 16;
	private static final String[] TABS = {"在场", "TAOV飞机", "TAOV舰", "已存", "积木群"};
	private static final int TAB_LIVE = 0;
	private static final int TAB_AIR = 1;
	private static final int TAB_SHIP = 2;
	private static final int TAB_SAVED = 3;
	private static final int TAB_GROUP = 4;

	private int pw = 720;
	private int ph = 400;
	private int left;
	private int top;
	private final BlockPos pos;
	private final boolean airConsole;
	private long shipId;
	private final List<DsLibraryEntry> entries = new ArrayList<>();
	private final List<DsLibraryEntry> shown = new ArrayList<>();
	private int tab;
	private int selected = -1;
	private int scroll;
	private String status = "";
	private EditBox nameBox;
	private int lastClickRow = -1;
	private long lastClickAt;

	public DsLibraryScreen(DsLibraryListPacket pkt) {
		super(Component.literal("程序库"));
		this.pos = pkt == null || pkt.pos == null ? BlockPos.ZERO : pkt.pos.immutable();
		this.airConsole = pkt != null && pkt.airConsole;
		applyPacket(pkt);
	}

	public boolean samePos(BlockPos other) {
		return other != null && pos.equals(other);
	}

	public void refresh(DsLibraryListPacket pkt) {
		applyPacket(pkt);
		mergeLocal();
		rebuildShown();
		if (selected >= shown.size()) {
			selected = shown.isEmpty() ? -1 : 0;
		}
	}

	private void applyPacket(DsLibraryListPacket pkt) {
		if (pkt == null) {
			return;
		}
		shipId = pkt.shipId;
		status = pkt.status == null ? "" : pkt.status;
		entries.clear();
		if (pkt.entries != null) {
			entries.addAll(pkt.entries);
		}
		if (pkt.sidecar != null) {
			try {
				DsLibraryEntry side = DsLibraryEntry.load(pkt.sidecar);
				side.local = true;
				side.source = DsLibraryEntry.SRC_LOCAL;
				if (side.name == null || side.name.isBlank()) {
					side.name = pkt.sidecarName;
				}
				DsProgramFiles.write(side);
				if (pkt.sidecarName != null && !pkt.sidecarName.isBlank()) {
					DsProgramFiles.writeSidecar(pkt.sidecarName, side);
				}
			} catch (Exception ignored) {
			}
		}
		mergeLocal();
		rebuildShown();
		if (selected < 0 && !shown.isEmpty()) {
			selected = 0;
		}
	}

	private void mergeLocal() {
		for (DsLibraryEntry local : DsProgramFiles.list()) {
			boolean found = false;
			for (DsLibraryEntry e : entries) {
				if (e.name != null && e.name.equals(local.name) && e.source != DsLibraryEntry.SRC_LIVE) {
					if (e.program == null || e.program.isEmpty()) {
						e.program = local.program;
						e.policy = local.policy;
					}
					e.local = true;
					if (e.source == DsLibraryEntry.SRC_SAVED) {
						e.source = DsLibraryEntry.SRC_LOCAL;
					}
					found = true;
					break;
				}
			}
			if (!found) {
				local.source = DsLibraryEntry.SRC_LOCAL;
				entries.add(local);
			}
		}
	}

	private void rebuildShown() {
		shown.clear();
		if (tab == TAB_GROUP) {
			shown.addAll(DsGroupFiles.list());
			return;
		}
		for (DsLibraryEntry e : entries) {
			if (e == null) {
				continue;
			}
			if (tab == TAB_LIVE && e.source == DsLibraryEntry.SRC_LIVE) {
				shown.add(e);
			} else if (tab == TAB_AIR && e.source == DsLibraryEntry.SRC_TAOV && e.air) {
				shown.add(e);
			} else if (tab == TAB_SHIP && e.source == DsLibraryEntry.SRC_TAOV && !e.air) {
				shown.add(e);
			} else if (tab == TAB_SAVED && (e.source == DsLibraryEntry.SRC_SAVED
					|| e.source == DsLibraryEntry.SRC_LOCAL || e.local)
					&& e.source != DsLibraryEntry.SRC_LIVE && e.source != DsLibraryEntry.SRC_TAOV) {
				shown.add(e);
			}
		}
	}

	private DsLibraryEntry sel() {
		return selected >= 0 && selected < shown.size() ? shown.get(selected) : null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		int[] fit = RadarGuiTheme.fitWindow(width, height, 0.88f, 680, 400);
		pw = fit[0];
		ph = fit[1];
		left = Math.max(0, (width - pw) / 2);
		top = Math.max(0, (height - ph) / 2);
		rebuildShown();
		int listW = pw - 196;
		nameBox = new EditBox(font, left + 14, top + ph - 46, Math.min(240, listW - 16), 16, Component.literal("名称"));
		nameBox.setMaxLength(40);
		nameBox.setTextColor(RadarGuiTheme.C_TEXT);
		DsLibraryEntry cur = sel();
		if (cur != null) {
			nameBox.setValue(cur.name);
		}
		addRenderableWidget(nameBox);
		int bx = left + pw - 180;
		int bw = 82;
		int by = top + RadarGuiTheme.HEADER_H + 118;
		btn(bx, by, bw, "新建", DsLibraryActionPacket.NEW);
		btn(bx + 86, by, bw, "打开编辑", DsLibraryActionPacket.OPEN_EDIT);
		by += 18;
		btn(bx, by, bw, "保存", DsLibraryActionPacket.SAVE);
		btn(bx + 86, by, bw, "另存为", DsLibraryActionPacket.SAVE_AS);
		by += 18;
		btn(bx, by, bw, "重命名", DsLibraryActionPacket.RENAME);
		btn(bx + 86, by, bw, "删除", DsLibraryActionPacket.DELETE);
		by += 24;
		wide(bx, by, "运用到当前船", DsLibraryActionPacket.APPLY);
		by += 18;
		wide(bx, by, "替换当前图", DsLibraryActionPacket.REPLACE);
		by += 18;
		wide(bx, by, "设为默认图", DsLibraryActionPacket.SET_DEFAULT);
		by += 18;
		wide(bx, by, "热刷新", DsLibraryActionPacket.HOT_REFRESH);
		by += 24;
		wide(bx, by, "保存当前蓝图到本地", DsLibraryActionPacket.EXPORT_SHIP);
		by += 18;
		addRenderableWidget(new RadarGuiTheme.PrimaryButton(bx, by, 168, 16,
				Component.literal("从本地上传服务器"), b -> uploadLocal()));
		by += 18;
		wide(bx, by, "插入本机 TAOV AI", DsLibraryActionPacket.REGISTER_TAOV);
		by += 18;
		wide(bx, by, "生成此编制", DsLibraryActionPacket.SPAWN);
	}

	private void btn(int x, int y, int w, String label, int action) {
		addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, w, 16,
				Component.literal(label), b -> act(action)));
	}

	private void wide(int x, int y, String label, int action) {
		addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, 168, 16,
				Component.literal(label), b -> act(action)));
	}

	private void act(int action) {
		if (action == DsLibraryActionPacket.NEW) {
			String typedNew = nameBox == null ? "" : nameBox.getValue();
			DsEditorDoc.accept(typedNew == null || typedNew.isBlank() ? "program" : typedNew, false);
		}
		DsLibraryEntry sel = sel();
		String typed = nameBox == null ? "" : nameBox.getValue();
		String selectedName = sel == null ? "" : sel.name;
		String name;
		String name2 = typed;
		if (action == DsLibraryActionPacket.RENAME || action == DsLibraryActionPacket.SAVE_AS) {
			name = selectedName;
			if (typed == null || typed.isBlank()) {
				name2 = selectedName;
			}
		} else {
			name = (typed == null || typed.isBlank()) ? selectedName : typed;
			name2 = name;
		}
		if (sel != null && sel.source == DsLibraryEntry.SRC_TAOV && sel.note != null && !sel.note.isBlank()) {
			if (action == DsLibraryActionPacket.SPAWN) {
				name2 = sel.note;
			}
		}
		long targetShip = sel == null ? 0L : sel.shipId;
		if (sel != null && sel.source == DsLibraryEntry.SRC_GROUP) {
			if (action == DsLibraryActionPacket.DELETE) {
				DsGroupFiles.delete(sel.name);
				rebuildShown();
				selected = shown.isEmpty() ? -1 : 0;
				status = "已删积木群";
				return;
			}
			if (action == DsLibraryActionPacket.RENAME) {
				DsGroupFiles.rename(sel.name, name2);
				rebuildShown();
				status = "已改名积木群";
				return;
			}
			if (action == DsLibraryActionPacket.SAVE_AS) {
				DsGroupFiles.copy(sel.name, name2 == null || name2.isBlank() ? sel.name + "_copy" : name2);
				rebuildShown();
				status = "已复制积木群";
				return;
			}
		}
		if (action == DsLibraryActionPacket.OPEN_EDIT) {
			boolean group = sel != null && sel.source == DsLibraryEntry.SRC_GROUP;
			String doc = "";
			if (sel != null && sel.source != DsLibraryEntry.SRC_LIVE
					&& sel.name != null && !sel.name.isBlank()) {
				doc = sel.name;
			}
			DsEditorDoc.accept(doc, group);
			DsGraphProgram program = sel == null ? null : sel.program;
			if (sel != null && sel.source == DsLibraryEntry.SRC_TAOV
					&& (program == null || program.isEmpty())) {
				program = sel.air ? DsGraphProgram.airProgram(sel.bomber) : DsGraphProgram.starter();
			}
			if (sel != null && sel.source == DsLibraryEntry.SRC_GROUP) {
				program = sel.program;
			}
			boolean bomber = sel != null && sel.bomber;
			DsEngagePolicy policy = sel == null ? null : sel.policy;
			DsPolicyChannel.sendToServer(new DsLibraryActionPacket(
					pos, DsLibraryActionPacket.OPEN_EDIT, name, name2, bomber, program, policy, targetShip));
			return;
		}
		if (action == DsLibraryActionPacket.DELETE && sel != null && sel.local) {
			DsProgramFiles.delete(sel.name);
		}
		if (action == DsLibraryActionPacket.SAVE || action == DsLibraryActionPacket.SAVE_AS) {
			if (sel != null && sel.program != null) {
				try {
					DsLibraryEntry copy = DsLibraryEntry.load(sel.save());
					copy.name = DsProgramFiles.sanitize(
							action == DsLibraryActionPacket.SAVE_AS ? name2 : name);
					copy.time = System.currentTimeMillis();
					DsProgramFiles.write(copy);
				} catch (Exception ignored) {
				}
			}
		}
		boolean bomber = sel != null && sel.bomber;
		DsGraphProgram program = sel == null ? null : sel.program;
		DsEngagePolicy policy = sel == null ? null : sel.policy;
		DsPolicyChannel.sendToServer(new DsLibraryActionPacket(pos, action, name, name2, bomber, program, policy, targetShip));
	}

	private void uploadLocal() {
		String name = nameBox == null ? "" : nameBox.getValue();
		DsLibraryEntry sel = sel();
		if ((name == null || name.isBlank()) && sel != null) {
			name = sel.name;
		}
		name = DsProgramFiles.sanitize(name);
		for (BlueprintLocalFiles.Entry e : BlueprintLocalFiles.list()) {
			if (e.name.equals(name)) {
				BlueprintImportClient.upload(e.path, e.name);
				status = "正在上传「" + e.name + "」";
				return;
			}
		}
		Path guess = BlueprintLocalFiles.dir().resolve(name + BlueprintLocalFiles.EXT);
		if (guess.toFile().isFile()) {
			BlueprintImportClient.upload(guess, name);
			status = "正在上传「" + name + "」";
			return;
		}
		status = "本地没有「" + name + ".radarship」，先保存当前蓝图";
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		g.fill(0, 0, width, height, 0xC0020404);
		RadarGuiTheme.drawWindow(g, left, top, pw, ph);
		String title = airConsole ? "空战程序库" : "作战程序库";
		g.drawString(font, title, left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
		String ship = shipId > 0L ? ("本船 #" + shipId) : "不在船上";
		g.drawString(font, ship, left + 10 + font.width(title) + 12, top + 6, RadarGuiTheme.C_MUTED, false);
		g.drawString(font, "双击打开", left + pw - 196 - 8 - font.width("双击打开"), top + 6,
				RadarGuiTheme.C_MUTED, false);

		int listX = left + 10;
		int tabY = top + RadarGuiTheme.HEADER_H + 4;
		int listY = tabY + 16;
		int listW = pw - 196;
		int listH = ph - (listY - top) - 64;
		int tabW = Math.max(52, listW / TABS.length);
		for (int i = 0; i < TABS.length; i++) {
			int tx = listX + i * tabW;
			boolean on = tab == i;
			g.fill(tx, tabY, tx + tabW - 2, tabY + 14, on ? 0xCC0A3A32 : 0x88061018);
			g.drawCenteredString(font, TABS[i], tx + (tabW - 2) / 2, tabY + 3,
					on ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED);
		}
		RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);
		g.drawString(font, "名称", listX + 8, listY + 4, RadarGuiTheme.C_MUTED, false);
		g.drawString(font, "种类", listX + listW - 210, listY + 4, RadarGuiTheme.C_MUTED, false);
		g.drawString(font, "来源", listX + listW - 140, listY + 4, RadarGuiTheme.C_MUTED, false);
		g.drawString(font, "时间", listX + listW - 70, listY + 4, RadarGuiTheme.C_MUTED, false);
		g.fill(listX + 2, listY + 15, listX + listW - 2, listY + 16, 0x333CFF6A);

		int bodyY = listY + 18;
		int bodyH = listH - 20;
		int max = Math.max(1, bodyH / ROW);
		scroll = Mth.clamp(scroll, 0, Math.max(0, shown.size() - max));
		if (shown.isEmpty()) {
			String empty = tab == TAB_LIVE ? "没有在场编制"
					: tab == TAB_AIR ? "没有 TAOV 飞机"
					: tab == TAB_SHIP ? "没有 TAOV 舰"
					: tab == TAB_GROUP ? "还没有积木群"
					: "还没有已存程序";
			RadarGuiTheme.drawEmptyPlaceholder(g, font, listX + 4, bodyY, listW - 8, bodyH, empty);
		} else {
			for (int i = 0; i < max && scroll + i < shown.size(); i++) {
				DsLibraryEntry e = shown.get(scroll + i);
				int y = bodyY + i * ROW;
				boolean on = scroll + i == selected;
				boolean hover = mx >= listX && mx < listX + listW && my >= y && my < y + ROW;
				int accent = accentOf(e);
				RadarGuiTheme.drawListRow(g, listX + 2, y, listW - 8, ROW, on, hover, accent);
				String name = e.name == null || e.name.isBlank() ? "（未命名）" : e.name;
				if (e.shipId > 0L && e.source == DsLibraryEntry.SRC_LIVE) {
					name = name + "  #" + e.shipId;
				}
				int nameW = listW - 230;
				if (font.width(name) > nameW) {
					name = font.plainSubstrByWidth(name, nameW - 8) + "…";
				}
				g.drawString(font, name, listX + 8, y + 4, on ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
				g.drawString(font, e.kindLabel(), listX + listW - 210, y + 4, RadarGuiTheme.C_MUTED, false);
				g.drawString(font, e.sourceLabel(), listX + listW - 140, y + 4, RadarGuiTheme.C_MUTED, false);
				String when = e.time > 0L ? TIME.format(new Date(e.time)) : "—";
				g.drawString(font, when, listX + listW - 70, y + 4, RadarGuiTheme.C_MUTED, false);
			}
			RadarGuiTheme.drawScrollbar(g, listX + listW - 6, bodyY, bodyH, scroll, shown.size(), max);
		}

		int sideX = left + pw - 184;
		int sideY = top + RadarGuiTheme.HEADER_H + 6;
		DsLibraryEntry preview = sel();
		DsLibraryPreview.bind(preview);
		DsLibraryPreview.render(g, font, sideX, sideY, 168, 88, pt);
		RadarGuiTheme.drawSectionLabel(g, font, "程序", sideX, sideY + 92, 168);

		g.drawString(font, "名称", left + 14, top + ph - 58, RadarGuiTheme.C_MUTED, false);
		if (status != null && !status.isEmpty()) {
			g.drawString(font, status, left + 270, top + ph - 42, RadarGuiTheme.C_AMBER, false);
		}
		g.drawString(font, "分栏全量 TAOV。内置积木群在模组里，自建的仍在本机。双击打开编辑。",
				left + 12, top + ph - 18, RadarGuiTheme.C_MUTED, false);
		super.render(g, mx, my, pt);
	}

	private static int accentOf(DsLibraryEntry e) {
		if (e == null) {
			return RadarGuiTheme.C_ACCENT;
		}
		if (e.source == DsLibraryEntry.SRC_LIVE) {
			return RadarGuiTheme.C_ACCENT;
		}
		if (e.source == DsLibraryEntry.SRC_TAOV) {
			return RadarGuiTheme.C_AMBER;
		}
		if (e.source == DsLibraryEntry.SRC_GROUP) {
			return 0xFFC8A04A;
		}
		if (e.source == DsLibraryEntry.SRC_LOCAL || e.local) {
			return RadarGuiTheme.C_BRASS;
		}
		return RadarGuiTheme.C_ACCENT_DIM;
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		int listX = left + 10;
		int tabY = top + RadarGuiTheme.HEADER_H + 4;
		int listY = tabY + 16;
		int listW = pw - 196;
		int listH = ph - (listY - top) - 64;
		int tabW = Math.max(52, listW / TABS.length);
		if (button == 0 && my >= tabY && my < tabY + 14 && mx >= listX && mx < listX + listW) {
			int next = (int) ((mx - listX) / tabW);
			if (next >= 0 && next < TABS.length) {
				tab = next;
				rebuildShown();
				selected = shown.isEmpty() ? -1 : 0;
				scroll = 0;
				if (nameBox != null && sel() != null) {
					nameBox.setValue(sel().name);
				}
				return true;
			}
		}
		int bodyY = listY + 18;
		int bodyH = listH - 20;
		if (button == 0 && mx >= listX && mx < listX + listW && my >= bodyY && my < bodyY + bodyH) {
			int row = (int) ((my - bodyY) / ROW) + scroll;
			if (row >= 0 && row < shown.size()) {
				selected = row;
				if (nameBox != null) {
					nameBox.setValue(shown.get(row).name);
				}
				long now = System.currentTimeMillis();
				if (row == lastClickRow && now - lastClickAt < 400L) {
					act(DsLibraryActionPacket.OPEN_EDIT);
				}
				lastClickRow = row;
				lastClickAt = now;
				return true;
			}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double delta) {
		int listX = left + 10;
		int listY = top + RadarGuiTheme.HEADER_H + 4 + 16;
		int listW = pw - 196;
		int listH = ph - (listY - top) - 64;
		int bodyY = listY + 18;
		int bodyH = listH - 20;
		if (mx >= listX && mx < listX + listW && my >= bodyY && my < bodyY + bodyH) {
			int max = Math.max(1, bodyH / ROW);
			scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, shown.size() - max));
			return true;
		}
		return super.mouseScrolled(mx, my, delta);
	}
}
