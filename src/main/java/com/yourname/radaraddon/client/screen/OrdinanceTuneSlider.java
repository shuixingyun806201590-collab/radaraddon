package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.IntConsumer;

/**
 * 油箱/发动机配比滑块。必须顶层类，禁止挂到 Screen 内部。
 */
public final class OrdinanceTuneSlider extends AbstractWidget {

	private final int steps;
	private final IntConsumer onStep;
	private final int fillArgb;
	private double t;
	private int lastSent = Integer.MIN_VALUE;
	private boolean dragging;

	public OrdinanceTuneSlider(int x, int y, int w, int h, int steps, int fillArgb, IntConsumer onStep) {
		super(x, y, w, h, Component.empty());
		this.steps = Math.max(1, steps);
		this.fillArgb = fillArgb;
		this.onStep = onStep;
	}

	public void syncStep(int step) {
		int s = Mth.clamp(step, 0, steps);
		this.t = s / (double) steps;
		this.lastSent = s;
	}

	public int step() {
		return Mth.clamp((int) Math.round(t * steps), 0, steps);
	}

	public boolean dragging() {
		return dragging;
	}

	@Override
	protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
		int x = getX();
		int y = getY();
		int w = getWidth();
		int h = getHeight();
		g.fill(x, y, x + w, y + h, 0xCC050C08);
		g.fill(x, y, x + w, y + 1, RadarWorkstationUi.MIL_PHOS_DIM);
		g.fill(x, y + h - 1, x + w, y + h, RadarWorkstationUi.MIL_PHOS_DIM);
		g.fill(x, y, x + 1, y + h, RadarWorkstationUi.MIL_PHOS_DIM);
		g.fill(x + w - 1, y, x + w, y + h, RadarWorkstationUi.MIL_PHOS_DIM);
		int inner = w - 10;
		int trackY = y + h / 2 - 2;
		g.fill(x + 5, trackY, x + 5 + inner, trackY + 4, 0xFF102018);
		int fill = (int) Math.round(inner * Mth.clamp(t, 0.0, 1.0));
		g.fill(x + 5, trackY, x + 5 + fill, trackY + 4, fillArgb);
		int kx = x + 5 + fill - 3;
		g.fill(kx, y + 2, kx + 6, y + h - 2, 0xFF06140C);
		g.fill(kx + 1, y + 3, kx + 5, y + h - 3, isHoveredOrFocused() || dragging
				? RadarWorkstationUi.MIL_PHOS : fillArgb);
	}

	@Override
	public void onClick(double mx, double my) {
		dragging = true;
		applyMouse(mx);
	}

	@Override
	protected void onDrag(double mx, double my, double dx, double dy) {
		applyMouse(mx);
	}

	@Override
	public void onRelease(double mx, double my) {
		dragging = false;
		flush();
	}

	private void applyMouse(double mx) {
		int inner = getWidth() - 10;
		t = inner <= 0 ? 0.0 : Mth.clamp((mx - (getX() + 5)) / inner, 0.0, 1.0);
		flush();
	}

	private void flush() {
		int s = step();
		if (s == lastSent || onStep == null) {
			return;
		}
		lastSent = s;
		onStep.accept(s);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput out) {
		defaultButtonNarrationText(out);
	}
}
