package com.yourname.radaraddon.client.ctab;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.yourname.radaraddon.ctab.CreativeSubTab;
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

/**
 * CTAB-1 r7: the category picker as a stack of yellow file papers tucked under the left edge of the creative inventory.
 * Collapsed: the current category's sheet sticks out with its label, the others peek out a few pixels.
 * Click: the sheets slide out and fan down the side, one label each. Hover: that sheet slides further out and comes to
 * the top, showing its pencil sketch and item count. Pick: back to a stack with the chosen sheet on top.
 *
 * <p>The sheets are drawn from {@link CreativeSubTabClientEvents} in {@code ScreenEvent.BackgroundRendered}, i.e. before
 * the inventory panel, so the panel covers their right part ("tucked in"). If that event did not run this frame the
 * widget draws them itself (on top) so the picker never disappears. The widget's bounds always cover the part that
 * sticks out; clicks, the JEI exclusion area and the no-drop rule all use them. Art: tools/ai/build_ctab_paper_assets.py.
 */
public class CreativeSubTabPapers extends AbstractWidget {

	static final ResourceLocation PAPER = new ResourceLocation("radaraddon", "textures/gui/ctab/paper.png");
	static final ResourceLocation SKETCH = new ResourceLocation("radaraddon", "textures/gui/ctab/sketches.png");
	static final int PW = 100, PH = 26;          // sheet size (GUI px), texture is 2x
	static final int SW = 20, SH = 18;           // sketch cell (GUI px), texture is 2x
	static final int STEP = 11;                  // vertical spacing when fanned out
	static final int LABEL_X = 8;                // text starts after the punch holes
	static final int INK = 0xFF3A2C14, INK_RED = 0xFFB0281E, INK_SOFT = 0xFF6E5A34;

	private final int guiLeft;
	private final int guiTop;
	private final int maxOut;                    // how far a sheet may stick out (room left of the GUI)
	private final int n = CreativeSubTab.values().length;
	private final float[] curOut = new float[n];
	private final float[] curY = new float[n];
	private final float[] tgtOut = new float[n];
	private final float[] tgtY = new float[n];
	private final float[] curRot = new float[n];
	private final float[] tgtRot = new float[n];
	private boolean expanded;
	private int hovered = -1;
	private long lastFrame;
	private boolean drawnBehind;

	public CreativeSubTabPapers(int guiLeft, int guiTop) {
		super(guiLeft - 40, guiTop, 40, PH, Component.translatable(CreativeSubTab.ALL.langKey()));
		this.guiLeft = guiLeft;
		this.guiTop = guiTop;
		this.maxOut = Math.max(24, guiLeft - 4);
		layoutTargets();
		for (int i = 0; i < n; i++) {
			curOut[i] = tgtOut[i];
			curY[i] = tgtY[i];
			curRot[i] = tgtRot[i];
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
		// paper sounds are played by open / collapse / pick instead of the button click
	}

	private int labelOut(CreativeSubTab t) {
		Font font = Minecraft.getInstance().font;
		return LABEL_X + font.width(Component.translatable(t.langKey())) + 6;
	}

	/** Small fixed "hand-placed" tilt per sheet, in degrees (-4..4). */
	private static float tilt(int i) {
		return ((i * 37 + 11) % 9 - 4) * 0.9F;
	}

	/** Where every sheet wants to be this frame (depends on expanded / hovered / current). */
	private void layoutTargets() {
		CreativeSubTab cur = CreativeSubTabState.current();
		for (int i = 0; i < n; i++) {
			CreativeSubTab t = CreativeSubTab.values()[i];
			if (expanded) {
				int out = Math.max(58, labelOut(t) + 10) + (i * 3) % 5;
				if (t == cur) out += 6;
				if (i == hovered) out = Math.max(out + 26, LABEL_X + 40 + SW + 30);
				tgtOut[i] = Math.min(maxOut, out);
				tgtY[i] = guiTop + 2 + i * STEP;
				tgtRot[i] = i == hovered ? 0F : tilt(i) * 0.35F;
			} else if (t == cur) {
				int out = Math.max(46, labelOut(t) + 16) + (hovered >= 0 ? 8 : 0);
				tgtOut[i] = Math.min(maxOut, out);
				tgtY[i] = guiTop + 6;
				tgtRot[i] = hovered >= 0 ? -0.5F : -1.5F;
			} else {
				// the rest of the pile: sheets pushed in at different depths and angles under the top one
				tgtOut[i] = Math.min(maxOut, 16 + (i * 5) % 15);
				tgtY[i] = guiTop + 6 + ((i * 7) % 11) - 5;
				tgtRot[i] = tilt(i);
			}
		}
	}

	/** Bounds = the part that sticks out (final positions, not the animation), so clicks never miss. */
	private void updateBounds() {
		int top = Integer.MAX_VALUE, bottom = 0, out = 0;
		for (int i = 0; i < n; i++) {
			top = Math.min(top, (int) tgtY[i]);
			bottom = Math.max(bottom, (int) tgtY[i] + PH);
			out = Math.max(out, (int) tgtOut[i]);
		}
		if (expanded) {
			out = Math.min(maxOut, Math.max(out, LABEL_X + 40 + SW + 30)); // room for a hovered sheet
		}
		setX(guiLeft - out);
		setY(top);
		setWidth(out);
		height = bottom - top;
	}

	/**
	 * Index of the sheet on top under (mx, my), or -1. Uses where the sheets are going (not the animation), so a quick
	 * click right after opening still hits the sheet it aims at. Only the part left of the GUI counts; tilt is ignored.
	 */
	private int sheetAt(double mx, double my) {
		if (mx >= guiLeft) return -1;
		int[] order = drawOrder();
		for (int k = order.length - 1; k >= 0; k--) {
			int i = order[k];
			double x0 = guiLeft - tgtOut[i];
			if (mx >= x0 && my >= tgtY[i] && my < tgtY[i] + PH) return i;
		}
		return -1;
	}

	/** Back to front. Collapsed: current on top. Expanded: list order, hovered on top. */
	private int[] drawOrder() {
		int top = expanded ? hovered : CreativeSubTabState.current().ordinal();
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
		CreativeSubTab pick = CreativeSubTab.values()[i];
		expanded = false;
		hovered = -1;
		paperSound(1.0F);
		CreativeSubTabState.select(pick);
		layoutTargets();
		updateBounds();
	}

	/** Called from ScreenEvent.BackgroundRendered (behind the GUI panel). */
	void drawBehind(GuiGraphics g, int mx, int my) {
		if (!visible) return;
		drawSheets(g, mx, my);
		drawnBehind = true;
	}

	@Override
	protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
		if (!drawnBehind) {
			drawSheets(g, mx, my); // fallback: the background event did not run this frame
		}
		drawnBehind = false;
	}

	private void drawSheets(GuiGraphics g, int mx, int my) {
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 1F : Math.min(0.1F, (now - lastFrame) / 1000F);
		lastFrame = now;
		hovered = expanded
				? (mx < guiLeft ? sheetAt(mx, my) : -1)
				: (isMouseOver(mx, my) ? CreativeSubTabState.current().ordinal() : -1);
		layoutTargets();
		updateBounds(); // a pulled-out sheet is still "on the picker" for clicks and the no-drop rule
		// critically damped-ish slide: fast start, soft landing; later sheets lag a little (fan effect)
		for (int i = 0; i < n; i++) {
			float k = 1F - (float) Math.exp(-dt * (16F - i * 0.6F));
			curOut[i] += (tgtOut[i] - curOut[i]) * k;
			curY[i] += (tgtY[i] - curY[i]) * k;
			curRot[i] += (tgtRot[i] - curRot[i]) * k;
		}
		Font font = Minecraft.getInstance().font;
		CreativeSubTab cur = CreativeSubTabState.current();
		RenderSystem.enableBlend();
		for (int i : drawOrder()) {
			CreativeSubTab t = CreativeSubTab.values()[i];
			int x = Math.round(guiLeft - curOut[i]);
			int y = Math.round(curY[i]);
			// tilt around the tucked-in end (under the GUI), so the visible end swings like a real sheet
			g.pose().pushPose();
			float px = guiLeft + 16F, py = y + PH / 2F;
			g.pose().translate(px, py, 0F);
			g.pose().mulPose(Axis.ZP.rotationDegrees(curRot[i]));
			g.pose().translate(-px, -py, 0F);
			// soft shadow on the sheet below, then the sheet
			g.fill(x - 1, y - 1, x + PW, y + PH + 2, 0x22000000);
			g.fill(x + 1, y + 2, x + PW + 1, y + PH + 2, 0x38000000);
			g.blit(PAPER, x, y, PW, PH, 0F, 0F, PW * 2, PH * 2, PW * 2, PH * 2);
			boolean top = expanded && i == hovered;
			boolean showLabel = expanded || t == cur;
			if (!showLabel) {
				g.pose().popPose();
				continue;
			}
			int ink = t == cur ? INK_RED : INK;
			String label = font.plainSubstrByWidth(Component.translatable(t.langKey()).getString(), Math.max(1, guiLeft - x - LABEL_X - 2));
			g.drawString(font, label, x + LABEL_X, y + 3, ink, false);
			int lw = font.width(label);
			if (t == cur && x + LABEL_X + lw + 12 < guiLeft) {
				g.blit(SKETCH, x + LABEL_X + lw + 2, y + 1, 10, 9, 11 * SW * 2, 0F, SW * 2, SH * 2, 12 * SW * 2, SH * 2);
			}
			if (top) {
				// the hovered sheet shows its sketch and how many items it holds
				int sx = x + LABEL_X + 40;
				if (sx + SW < guiLeft) {
					g.blit(SKETCH, sx, y + 6, SW, SH, i * SW * 2, 0F, SW * 2, SH * 2, 12 * SW * 2, SH * 2);
				}
				String count = CreativeSubTabState.count(t) + "";
				int cx = sx + SW + 4;
				if (cx + font.width(count) < guiLeft) {
					g.drawString(font, count, cx, y + 13, INK_SOFT, false);
				}
			}
			g.pose().popPose();
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput out) {
		defaultButtonNarrationText(out);
	}
}
