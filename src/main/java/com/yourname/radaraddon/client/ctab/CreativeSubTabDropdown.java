package com.yourname.radaraddon.client.ctab;

import com.yourname.radaraddon.ctab.CreativeSubTab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * CTAB-1: the sub-category picker left of the creative inventory - one collapsible text list in the mod's
 * radar-console palette (same colours as {@code client.screen.RadarGuiTheme}; copied, not referenced, so this class
 * only depends on vanilla). Collapsed: one header row with the current category. Expanded: one row per category.
 * The widget's own bounds grow with the list, so clicks, the JEI exclusion area and the no-drop rule all follow it.
 */
public class CreativeSubTabDropdown extends AbstractWidget {

	static final int HEADER_H = 14;
	static final int ROW_H = 12;
	static final int PAD = 4;

	// RadarGuiTheme palette
	static final int C_BG = 0xF0030806;
	static final int C_BG_LIGHT = 0xFF0C1A12;
	static final int C_HEADER = 0xF0050C08;
	static final int C_BORDER = 0xFF2A5038;
	static final int C_ACCENT = 0xFF3CFF6A;
	static final int C_ACCENT_DIM = 0xFF1A8038;
	static final int C_TEXT = 0xFFB8E8C0;
	static final int C_MUTED = 0xFF4A7058;
	static final int C_ROW_HOVER = 0x333CFF6A;
	static final int C_ROW_SEL = 0x5530A050;

	/** Unfold / fold time in ms (ease-out cubic); rows "print" in order while it unfolds. */
	static final float OPEN_MS = 180F;
	static final float CLOSE_MS = 120F;

	private final int rightEdge;
	private boolean expanded;
	private boolean showCounts = true;
	private long animStart;

	/** @param rightEdge x the box ends at (2 px left of the GUI); @param maxWidth room between screen edge and GUI */
	public CreativeSubTabDropdown(int rightEdge, int y, int maxWidth) {
		super(rightEdge - 10, y, 10, HEADER_H, Component.translatable(CreativeSubTab.ALL.langKey()));
		this.rightEdge = rightEdge;
		layout(maxWidth);
	}

	/** Width = longest "name  count" that fits; counts are dropped when the screen is too narrow. */
	private void layout(int maxWidth) {
		Font font = Minecraft.getInstance().font;
		int names = 0;
		for (CreativeSubTab t : CreativeSubTab.values()) {
			names = Math.max(names, font.width(Component.translatable(t.langKey())));
		}
		int arrow = 8;
		int withCounts = PAD + names + 6 + font.width("8888") + PAD + arrow;
		int w = withCounts;
		if (w > maxWidth) {
			showCounts = false;
			w = Math.min(maxWidth, PAD + names + PAD + arrow);
		}
		w = Math.max(w, 24);
		setWidth(w);
		setX(rightEdge - w);
	}

	public boolean expanded() {
		return expanded;
	}

	public void collapse() {
		if (expanded) {
			expanded = false;
			height = HEADER_H;
			animStart = System.currentTimeMillis();
		}
	}

	private void toggle() {
		expanded = !expanded;
		height = expanded ? HEADER_H + listHeight() : HEADER_H;
		animStart = System.currentTimeMillis();
	}

	private static int listHeight() {
		return CreativeSubTab.values().length * ROW_H + 2;
	}

	/** 0 = folded, 1 = fully open; eases while animating. Hit-testing uses the final size at once. */
	float openFraction() {
		float t = (System.currentTimeMillis() - animStart) / (expanded ? OPEN_MS : CLOSE_MS);
		t = Math.max(0F, Math.min(1F, t));
		float e = 1F - (1F - t) * (1F - t) * (1F - t);
		return expanded ? e : 1F - e;
	}

	private static float pulse() {
		return 0.5F + 0.5F * (float) Math.sin(System.currentTimeMillis() / 420.0);
	}

	private static int withAlpha(int rgb, float a) {
		int alpha = Math.max(0x08, Math.min(0xFF, (int) (((rgb >>> 24) & 0xFF) * a)));
		return (alpha << 24) | (rgb & 0xFFFFFF);
	}

	@Override
	public void onClick(double mx, double my) {
		if (!expanded || my < getY() + HEADER_H) {
			toggle();
			return;
		}
		int row = (int) ((my - getY() - HEADER_H) / ROW_H);
		CreativeSubTab[] all = CreativeSubTab.values();
		if (row >= 0 && row < all.length) {
			collapse();
			CreativeSubTabState.select(all[row]);
		}
	}

	@Override
	protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
		Font font = Minecraft.getInstance().font;
		int x = getX();
		int y = getY();
		int w = width;
		CreativeSubTab cur = CreativeSubTabState.current();
		setMessage(Component.translatable(cur.langKey()));
		float open = openFraction();
		int listH = Math.round(listHeight() * open);
		int boxH = HEADER_H + listH;
		long now = System.currentTimeMillis();
		float pulse = pulse();

		// box: drop shadow, gradient body, border, accent corners (RadarGuiTheme.drawWindow in small)
		g.fill(x + 2, y + 2, x + w + 2, y + boxH + 2, 0x50000000);
		g.fillGradient(x, y, x + w, y + boxH, C_BG, C_BG_LIGHT);
		g.fill(x, y, x + w, y + HEADER_H, C_HEADER);
		g.fillGradient(x, y, x + w, y + HEADER_H, 0x223CFF6A, 0x00000000);
		boolean headHover = mx >= x && mx < x + w && my >= y && my < y + HEADER_H;
		if (headHover) g.fill(x + 1, y + 1, x + w - 1, y + HEADER_H - 1, C_ROW_HOVER);
		// CRT: scanlines + a slow sweep line over the whole box
		for (int yy = y + 1; yy < y + boxH - 1; yy += 2) g.fill(x + 1, yy, x + w - 1, yy + 1, 0x14000000);
		int sweep = (int) ((now / 28) % (boxH + 24)) - 12;
		if (sweep > 0 && sweep < boxH - 2) {
			g.fill(x + 1, y + sweep, x + w - 1, y + sweep + 1, 0x283CFF6A);
			g.fill(x + 1, Math.max(y + 1, y + sweep - 3), x + w - 1, y + sweep, 0x0C3CFF6A);
		}
		// pulsing accent underline under the header (same rhythm as RadarGuiTheme windows)
		g.fill(x + 1, y + HEADER_H - 1, x + w - 1, y + HEADER_H, withAlpha(C_ACCENT, 0.30F + 0.30F * pulse));
		border(g, x, y, w, boxH, headHover || expanded ? C_ACCENT_DIM : C_BORDER);
		corners(g, x, y, w, boxH, C_ACCENT);

		// header: current category, its count, arrow (flips half way through the animation)
		int textY = y + (HEADER_H - 8) / 2;
		int arrowX = x + w - PAD - 5;
		String countText = showCounts ? String.valueOf(CreativeSubTabState.count(cur)) : "";
		int countW = countText.isEmpty() ? 0 : font.width(countText) + 4;
		String name = font.plainSubstrByWidth(Component.translatable(cur.langKey()).getString(), Math.max(1, arrowX - 2 - countW - (x + PAD)));
		g.drawString(font, name, x + PAD, textY, C_ACCENT, false);
		if (!countText.isEmpty()) g.drawString(font, countText, arrowX - 2 - font.width(countText), textY, C_MUTED, false);
		arrow(g, arrowX, y + HEADER_H / 2, open > 0.5F, C_ACCENT);

		if (listH <= 0) return;
		g.enableScissor(x, y + HEADER_H, x + w, y + boxH);
		CreativeSubTab[] all = CreativeSubTab.values();
		float printed = open * all.length * 1.25F; // rows light up one after another while unfolding
		for (int i = 0; i < all.length; i++) {
			CreativeSubTab t = all[i];
			int ry = y + HEADER_H + 1 + i * ROW_H;
			float a = Math.max(0F, Math.min(1F, printed - i));
			if (a <= 0F) break;
			boolean sel = t == cur;
			boolean hover = expanded && mx >= x && mx < x + w && my >= ry && my < ry + ROW_H;
			if (sel) {
				g.fill(x + 1, ry, x + w - 1, ry + ROW_H, withAlpha(C_ROW_SEL, a));
				g.fill(x + 1, ry, x + 3, ry + ROW_H, withAlpha(C_ACCENT, (0.65F + 0.35F * pulse) * a));
			} else if (hover) {
				g.fill(x + 1, ry, x + w - 1, ry + ROW_H, C_ROW_HOVER);
				g.fill(x + 1, ry, x + 2, ry + ROW_H, C_ACCENT_DIM);
			}
			int n = CreativeSubTabState.count(t);
			int color = sel ? C_ACCENT : n == 0 ? C_MUTED : C_TEXT;
			String c = showCounts ? String.valueOf(n) : "";
			int cw = c.isEmpty() ? 0 : font.width(c) + 4;
			String full = font.plainSubstrByWidth(Component.translatable(t.langKey()).getString(), Math.max(1, w - 2 * PAD - cw));
			// terminal "typing": the label prints character by character, the count appears when the row is done
			int chars = a >= 1F ? full.length() : (int) Math.ceil(full.length() * a);
			String label = full.substring(0, Math.max(0, Math.min(full.length(), chars)));
			g.drawString(font, label, x + PAD + 1, ry + 2, withAlpha(color, Math.max(0.35F, a)), false);
			if (a < 1F && chars < full.length()) {
				int cx = x + PAD + 1 + font.width(label);
				g.fill(cx + 1, ry + 2, cx + 5, ry + 10, withAlpha(C_ACCENT, 0.8F)); // block cursor
			}
			if (!c.isEmpty() && a >= 1F) g.drawString(font, c, x + w - PAD - font.width(c), ry + 2, C_MUTED, false);
		}
		g.disableScissor();
	}

	private static void border(GuiGraphics g, int x, int y, int w, int h, int c) {
		g.fill(x, y, x + w, y + 1, c);
		g.fill(x, y + h - 1, x + w, y + h, c);
		g.fill(x, y, x + 1, y + h, c);
		g.fill(x + w - 1, y, x + w, y + h, c);
	}

	private static void corners(GuiGraphics g, int x, int y, int w, int h, int c) {
		int l = 4;
		g.fill(x, y, x + l, y + 1, c);
		g.fill(x, y, x + 1, y + l, c);
		g.fill(x + w - l, y, x + w, y + 1, c);
		g.fill(x + w - 1, y, x + w, y + l, c);
		g.fill(x, y + h - 1, x + l, y + h, c);
		g.fill(x, y + h - l, x + 1, y + h, c);
		g.fill(x + w - l, y + h - 1, x + w, y + h, c);
		g.fill(x + w - 1, y + h - l, x + w, y + h, c);
	}

	/** Small filled triangle: down when collapsed (opens), up when expanded. */
	private static void arrow(GuiGraphics g, int x, int cy, boolean up, int c) {
		for (int i = 0; i < 3; i++) {
			int row = up ? cy + 1 - i : cy - 1 + i;
			g.fill(x + i, row, x + 5 - i, row + 1, c);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput out) {
		defaultButtonNarrationText(out);
	}
}
