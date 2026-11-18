package com.yourname.radaraddon.client.ctab;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.yourname.radaraddon.ctab.CreativeSubTab;
import com.yourname.radaraddon.ctab.CreativeSubTabRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

import java.util.List;

/**
 * CTAB-1 r9: the category picker as manila file folders tucked under the left edge of the creative inventory;
 * each folder (category) holds documents (sections = sub-pages of the category).
 * <ul>
 * <li>Collapsed: a pile of folders, tabs at three staggered positions; the current category's folder on top, and if a
 * section is picked its document peeks out of it with the section name.</li>
 * <li>Click: the folders slide out and fan down the side, each showing its tab.</li>
 * <li>Hover a folder: it is pulled out and straightened, and its documents rise out of it like index cards, one name
 * strip each (the hovered one lifts a little more). Click a document = that section; click the folder = whole
 * category.</li>
 * </ul>
 * Drawn from {@link CreativeSubTabClientEvents} in {@code ScreenEvent.BackgroundRendered} (before the inventory panel,
 * so the panel covers the tucked-in part); if that event did not run this frame the widget draws itself. Bounds always
 * cover what sticks out; clicks, JEI exclusion and the no-drop rule use them. Art: tools/ai/build_ctab_paper_assets.py.
 */
public class CreativeSubTabPapers extends AbstractWidget {

	static final ResourceLocation FOLDER = new ResourceLocation("radaraddon", "textures/gui/ctab/folder.png");
	static final ResourceLocation DOC = new ResourceLocation("radaraddon", "textures/gui/ctab/doc.png");
	static final ResourceLocation SKETCH = new ResourceLocation("radaraddon", "textures/gui/ctab/sketches.png");
	static final int FW = 150, FH = 44, TAB_H = 10;              // folder (GUI px), textures are 2x
	static final int DW = 100, DH = 42;                          // document
	static final int DOC_X = 26;                                 // document left edge inside the folder
	static final int STRIP = 11;                                 // visible strip of each risen document
	static final int SW = 20, SH = 18;                           // sketch cell
	static final int STEP = 16;                                  // folder spacing when fanned out (user 11-18: 13 was too tight)
	static final int HOVER_OUT = 132;
	static final int INK = 0xFF3A2C14, INK_RED = 0xFFB0281E, INK_SOFT = 0xFF8A7650;

	private final int guiLeft;
	private final int guiTop;
	private final int maxOut;
	private final int n = CreativeSubTab.values().length;
	private final float[] curOut = new float[n], tgtOut = new float[n];
	private final float[] curY = new float[n], tgtY = new float[n];
	private final float[] curRot = new float[n], tgtRot = new float[n];
	private final float[] curRise = new float[n], tgtRise = new float[n]; // 0..1: documents out of the folder
	private boolean expanded;
	private int hovered = -1;
	private int hoveredDoc = -1;
	private int shift;   // fanned column moved down (columnShift), cached per layout
	private int gap;     // fanned: room opened above the hovered folder for its documents
	private long lastFrame;
	private boolean drawnBehind;

	public CreativeSubTabPapers(int guiLeft, int guiTop) {
		super(guiLeft - 60, guiTop, 60, FH, Component.translatable(CreativeSubTab.ALL.langKey()));
		this.guiLeft = guiLeft;
		this.guiTop = guiTop;
		this.maxOut = Math.max(24, guiLeft - 4);
		layoutTargets();
		for (int i = 0; i < n; i++) {
			curOut[i] = tgtOut[i];
			curY[i] = tgtY[i];
			curRot[i] = tgtRot[i];
			curRise[i] = tgtRise[i];
		}
		updateBounds();
	}

	public boolean expanded() {
		return expanded;
	}

	public void collapse() {
		if (expanded) {
			expanded = false;
			hovered = -1;
			paperSound(0.9F);
			layoutTargets();
			updateBounds();
		}
	}

	private void open() {
		expanded = true;
		paperSound(1.15F);
		layoutTargets();
		updateBounds();
	}

	private static void paperSound(float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, pitch, 0.6F));
	}

	@Override
	public void playDownSound(SoundManager sounds) {
		// page-turn sounds are played by open / collapse / pick instead of the button click
	}

	static int tabX(int i) {
		return 4 + (i % 3) * 14;
	}

	private int tabLabelEnd(int i) {
		Font font = Minecraft.getInstance().font;
		return tabX(i) + 5 + font.width(Component.translatable(CreativeSubTab.values()[i].langKey())) + 6;
	}

	private static float tilt(int i) {
		return ((i * 37 + 11) % 9 - 4) * 0.9F;
	}

	/** Documents shown for folder i: all sections when hovered (expanded), the picked one on the collapsed top. */
	private List<String> docs(int i) {
		CreativeSubTab t = CreativeSubTab.values()[i];
		if (expanded) {
			return CreativeSubTabRules.sections(t);
		}
		String sec = CreativeSubTabState.section();
		return sec != null && t == CreativeSubTabState.current() ? List.of(sec) : List.of();
	}

	/** Strip height for folder i's documents: STRIP, squeezed when the screen top is too close. */
	private int strip(int i, int count) {
		if (count == 0) return STRIP;
		// fanned: the documents sit in a gap above the hovered folder; the whole column above it moves up by that
		// gap, so the room is what is left above the first folder. 2 px margin + 3 px lift of the hovered document.
		int room = expanded ? guiTop - 18 + shift - 5 : (int) tgtY[i] - 5;
		return Math.max(6, Math.min(STRIP, room / count));
	}

	/**
	 * Code review r3 M7: how far the fanned column moves down so every folder's documents fit under the screen top
	 * (full strips when there is room below, at least 6 px strips otherwise), without pushing the last folder off the
	 * bottom.
	 */
	private int columnShift() {
		int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		int lastBottom = guiTop - 18 + (n - 1) * STEP + FH;
		int roomBelow = Math.max(0, screenH - 2 - lastBottom);
		int maxCount = 0;
		for (int i = 0; i < n; i++) {
			maxCount = Math.max(maxCount, CreativeSubTabRules.sections(CreativeSubTab.values()[i]).size());
		}
		// user 11-18: the documents open a gap above the hovered folder (folders above move up), so the gap must fit
		// above the first folder
		int base0 = guiTop - 18;
		int wantFull = 2 + maxCount * STRIP + 3 - base0;
		int wantMin = 2 + maxCount * 6 + 3 - base0;
		return Math.max(0, Math.max(Math.min(wantFull, roomBelow), wantMin));
	}

	private void layoutTargets() {
		int cur = CreativeSubTabState.current().ordinal();
		shift = expanded ? columnShift() : 0;
		gap = 0;
		if (expanded && hovered >= 0) {
			int count = docs(hovered).size();
			gap = count * strip(hovered, count);
		}
		for (int i = 0; i < n; i++) {
			tgtRise[i] = 0F;
			if (expanded) {
				int out = Math.max(84, tabLabelEnd(i) + 12) + (i * 3) % 7;
				if (i == cur) out += 8;
				if (i == hovered) {
					out = HOVER_OUT;
					tgtRise[i] = 1F;
				}
				tgtOut[i] = Math.min(maxOut, out);
				tgtY[i] = guiTop - 18 + i * STEP + shift - (hovered >= 0 && i < hovered ? gap : 0);
				tgtRot[i] = i == hovered ? 0F : tilt(i) * 0.35F;
			} else if (i == cur) {
				tgtOut[i] = Math.min(maxOut, Math.max(80, tabLabelEnd(i) + 14) + (hovered >= 0 ? 8 : 0));
				tgtY[i] = guiTop + 4 + (CreativeSubTabState.section() != null ? STRIP : 0);
				tgtRot[i] = hovered >= 0 ? -0.5F : -1.5F;
				tgtRise[i] = CreativeSubTabState.section() != null ? 1F : 0F;
			} else {
				tgtOut[i] = Math.min(maxOut, 30 + (i * 7) % 29);
				tgtY[i] = guiTop + 4 + ((i * 7) % 9) - 4;
				tgtRot[i] = tilt(i);
			}
		}
	}

	/** Document left edge inside a folder that sticks out {@code out} px: further left when there is little room. */
	static int docX(float out) {
		return Math.max(6, Math.min(DOC_X, Math.round(out) - 44));
	}

	/** Top y of document j of folder i at full rise (targets). */
	private int docTop(int i, int j, int count, float y) {
		return Math.round(y - (count - j) * strip(i, count));
	}

	private void updateBounds() {
		int top = Integer.MAX_VALUE, bottom = 0, out = 0;
		for (int i = 0; i < n; i++) {
			int count = tgtRise[i] > 0 ? docs(i).size() : 0;
			top = Math.min(top, (int) tgtY[i] - count * strip(i, count));
			bottom = Math.max(bottom, (int) tgtY[i] + FH);
			out = Math.max(out, (int) tgtOut[i]);
		}
		if (expanded) {
			out = Math.min(maxOut, Math.max(out, HOVER_OUT));
			for (int i = 0; i < n; i++) {
				int count = CreativeSubTabRules.sections(CreativeSubTab.values()[i]).size();
				top = Math.min(top, (int) tgtY[i] - count * strip(i, count)); // room for any folder's documents
			}
		}
		// code review r2 L5: tilted folders swing their visible end up / down around the pivot (guiLeft + 16);
		// grow the bounds by that swing (+ shadow) so a click on a tilted corner is still "on the picker".
		float maxTilt = 0F;
		for (int i = 0; i < n; i++) maxTilt = Math.max(maxTilt, Math.abs(tgtRot[i]));
		int swing = (int) Math.ceil((out + 16) * Math.sin(Math.toRadians(maxTilt))) + 3;
		top -= swing;
		bottom += swing;
		top = Math.max(0, top);
		bottom = Math.min(bottom, Minecraft.getInstance().getWindow().getGuiScaledHeight());
		setX(guiLeft - out - 2);
		setY(top);
		setWidth(out + 2);
		height = bottom - top;
	}

	/** Folder on top under (mx, my), by target positions; a hovered folder owns the documents above it. */
	private int sheetAt(double mx, double my) {
		if (mx >= guiLeft) return -1;
		if (expanded) {
			// user 11-18: bands that do not overlap. Folder i owns [its top, next folder's top); the hovered one also
			// owns its documents' gap above it. Before, the hovered folder (drawn on top, 44 px tall, plus documents)
			// swallowed its neighbours, so the categories in the middle were hard to hit.
			for (int i = 0; i < n; i++) {
				double top = tgtY[i] - (i == hovered ? gap : 0);
				double bottom = i == n - 1 ? tgtY[i] + FH : tgtY[i + 1] - (i + 1 == hovered ? gap : 0);
				if (my >= top && my < bottom) return mx >= guiLeft - tgtOut[i] ? i : -1;
			}
			return -1;
		}
		int[] order = drawOrder();
		for (int k = order.length - 1; k >= 0; k--) {
			int i = order[k];
			double x0 = guiLeft - tgtOut[i];
			int count = (expanded && i == hovered) ? docs(i).size() : 0;
			double y0 = tgtY[i] - count * strip(i, count);
			if (mx >= x0 && my >= y0 && my < tgtY[i] + FH) return i;
		}
		return -1;
	}

	/** Document of the hovered folder under (mx, my), or -1 (only the strips above the folder count). */
	private int docAt(int i, double mx, double my) {
		if (i < 0 || !expanded || i != hovered) return -1;
		List<String> d = docs(i);
		double x0 = guiLeft - tgtOut[i] + docX(tgtOut[i]);
		if (mx < x0 || my >= tgtY[i]) return -1;
		for (int j = d.size() - 1; j >= 0; j--) {
			int top = docTop(i, j, d.size(), tgtY[i]);
			if (my >= top && my < top + strip(i, d.size())) return j;
		}
		return -1;
	}

	private int[] drawOrder() {
		// fanned: natural order, each folder covers the lower part of the one above (matches the hit bands);
		// collapsed: the current folder on top
		int top = expanded ? -1 : CreativeSubTabState.current().ordinal();
		int[] o = new int[n];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (i != top) o[k++] = i;
		}
		if (top >= 0) o[k] = top;
		return o;
	}

	@Override
	public void onClick(double mx, double my) {
		if (!expanded) {
			open();
			return;
		}
		int i = sheetAt(mx, my);
		if (i < 0) {
			collapse();
			return;
		}
		CreativeSubTab tab = CreativeSubTab.values()[i];
		int j = docAt(i, mx, my);
		String sec = j >= 0 ? docs(i).get(j) : null;
		expanded = false;
		hovered = -1;
		paperSound(1.0F);
		CreativeSubTabState.select(tab, sec);
		layoutTargets();
		updateBounds();
	}

	void drawBehind(GuiGraphics g, int mx, int my) {
		if (!visible) return;
		drawFolders(g, mx, my);
		drawnBehind = true;
	}

	@Override
	protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
		if (!drawnBehind) {
			drawFolders(g, mx, my);
		}
		drawnBehind = false;
	}

	private void drawFolders(GuiGraphics g, int mx, int my) {
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 1F : Math.min(0.1F, (now - lastFrame) / 1000F);
		lastFrame = now;
		hovered = expanded
				? (mx < guiLeft ? sheetAt(mx, my) : -1)
				: (isMouseOver(mx, my) ? CreativeSubTabState.current().ordinal() : -1);
		layoutTargets();
		hoveredDoc = docAt(hovered, mx, my);
		updateBounds();
		for (int i = 0; i < n; i++) {
			float k = 1F - (float) Math.exp(-dt * (15F - i * 0.6F));
			curOut[i] += (tgtOut[i] - curOut[i]) * k;
			curY[i] += (tgtY[i] - curY[i]) * k;
			curRot[i] += (tgtRot[i] - curRot[i]) * k;
			curRise[i] += (tgtRise[i] - curRise[i]) * (1F - (float) Math.exp(-dt * 12F));
		}
		Font font = Minecraft.getInstance().font;
		int cur = CreativeSubTabState.current().ordinal();
		RenderSystem.enableBlend();
		for (int i : drawOrder()) {
			CreativeSubTab t = CreativeSubTab.values()[i];
			int x = Math.round(guiLeft - curOut[i]);
			int y = Math.round(curY[i]);
			g.pose().pushPose();
			float px = guiLeft + 16F, py = y + FH / 2F;
			g.pose().translate(px, py, 0F);
			g.pose().mulPose(Axis.ZP.rotationDegrees(curRot[i]));
			g.pose().translate(-px, -py, 0F);

			if (curRise[i] > 0.02F) {
				drawDocs(g, font, i, x, y);
			}
			g.fill(x + 1, y + TAB_H + 2, x + FW + 1, y + FH + 2, 0x40000000);
			g.blit(FOLDER, x, y, FW, FH, 0F, (i % 3) * FH * 2, FW * 2, FH * 2, FW * 2, FH * 2 * 3);

			if (expanded || i == cur) {
				boolean picked = i == cur;
				int lx = x + tabX(i) + 5;
				String label = font.plainSubstrByWidth(Component.translatable(t.langKey()).getString(), Math.max(1, guiLeft - lx - 2));
				g.drawString(font, label, lx, y + 2, picked ? INK_RED : INK, false);
				if (picked && CreativeSubTabState.section() == null) {
					int cx = lx + font.width(label) + 2;
					if (cx + 9 < guiLeft) {
						g.blit(SKETCH, cx, y, 9, 8, 11 * SW * 2, 0F, SW * 2, SH * 2, 12 * SW * 2, SH * 2);
					}
				}
			}
			// typed file number and item count on the front (top folder / hovered folder)
			if ((expanded && i == hovered) || (!expanded && i == cur)) {
				g.pose().pushPose();
				g.pose().translate(x + 8, y + TAB_H + 9, 0F);
				g.pose().scale(0.75F, 0.75F, 1F);
				g.drawString(font, String.format("RA-%02d", i), 0, 0, INK_SOFT, false);
				g.drawString(font, String.valueOf(CreativeSubTabState.count(t)), 0, 11, INK, false);
				g.pose().popPose();
			}
			g.pose().popPose();
		}
	}

	/** Documents rising out of folder i: back (first section, highest) to front; the folder front covers the rest. */
	private void drawDocs(GuiGraphics g, Font font, int i, int x, int y) {
		List<String> d = docs(i);
		int count = d.size();
		if (count == 0) return;
		CreativeSubTab t = CreativeSubTab.values()[i];
		int st = strip(i, count);
		float rise = curRise[i];
		String picked = t == CreativeSubTabState.current() ? CreativeSubTabState.section() : null;
		for (int j = 0; j < count; j++) {
			int lift = (j == hoveredDoc && i == hovered) ? 3 : 0;
			int full = y + TAB_H + 2 - (y + TAB_H + 2 - docTop(i, j, count, y));
			int top = Math.round(y + TAB_H + 2 - (y + TAB_H + 2 - full) * rise) - lift;
			int dx = x + docX(curOut[i]) + j * 2;
			g.fill(dx + 1, top + 1, dx + DW + 1, top + DH, 0x26000000);
			g.blit(DOC, dx, top, DW, DH, 0F, 0F, DW * 2, DH * 2, DW * 2, DH * 2);
			if (j == count - 1 || st >= 9) {
				g.blit(SKETCH, dx + 5, top + 15, SW, SH, i * SW * 2, 0F, SW * 2, SH * 2, 12 * SW * 2, SH * 2);
			}
			String key = d.get(j);
			boolean on = key.equals(picked);
			String name = Component.translatable(CreativeSubTabRules.sectionLangKey(t, key)).getString();
			int maxW = guiLeft - (dx + 4) - 2;
			String label = font.plainSubstrByWidth(name, Math.max(1, maxW));
			g.pose().pushPose();
			g.pose().translate(dx + 4, top + (st >= 10 ? 2 : 1), 0F);
			float sc = st >= 10 ? 1F : 0.75F;
			g.pose().scale(sc, sc, 1F);
			g.drawString(font, label, 0, 0, on || (j == hoveredDoc && i == hovered) ? INK_RED : INK, false);
			g.pose().popPose();
			String c = String.valueOf(CreativeSubTabState.sectionCount(t, key));
			int cx = Math.min(dx + DW - 26, guiLeft - 4) - font.width(c);
			if (cx > dx + 4 + font.width(label) * sc + 4 && st >= 10) {
				g.drawString(font, c, cx, top + 2, INK_SOFT, false);
			}
		}
	}

	/**
	 * Diagnostic (container test, code review r3 M7): per folder {index, folder top, first document top, last
	 * document top, document count, strip, document left x} as laid out when that folder is hovered (fanned out).
	 */
	private static float hoverOut(int maxOut) {
		return Math.min(maxOut, HOVER_OUT);
	}

	public java.util.List<int[]> docLayout() {
		java.util.List<int[]> out = new java.util.ArrayList<>();
		for (int i = 0; i < n; i++) {
			int count = CreativeSubTabRules.sections(CreativeSubTab.values()[i]).size();
			if (count == 0) continue;
			int y = Math.round(tgtY[i]);
			out.add(new int[]{i, y, docTop(i, 0, count, y), docTop(i, count - 1, count, y), count, strip(i, count),
					Math.round(guiLeft - hoverOut(maxOut) + docX(hoverOut(maxOut)))});
		}
		return out;
	}

	/**
	 * Diagnostic (container test, code review r2 L5): the outer (left) corners of every folder, top and bottom, after
	 * its target tilt around the pivot - {x, y} pairs in GUI coordinates.
	 */
	public java.util.List<double[]> tiltedCorners() {
		java.util.List<double[]> out = new java.util.ArrayList<>();
		double px = guiLeft + 16;
		for (int i = 0; i < n; i++) {
			double a = Math.toRadians(tgtRot[i]);
			double x = guiLeft - tgtOut[i];
			double py = tgtY[i] + FH / 2.0;
			for (double y : new double[]{tgtY[i] + TAB_H, tgtY[i] + FH}) {
				double dx = x - px, dy = y - py;
				out.add(new double[]{px + dx * Math.cos(a) - dy * Math.sin(a), py + dx * Math.sin(a) + dy * Math.cos(a)});
			}
		}
		return out;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput out) {
		defaultButtonNarrationText(out);
	}
}
