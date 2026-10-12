package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TargetPointerConfigPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 目标指示方块：IFF + 火力频道 + 照射。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class TargetPointerScreen extends Screen {

	private static final int PW = 280;
	private static final int PH = 168;

	private final BlockPos pos;
	private final int entityId;
	private final int boundHint;
	private IffXpdrPanel iff;
	private int pri;
	private boolean lase;
	private int left;
	private int top;
	private boolean saved;

	public TargetPointerScreen(BlockPos pos, int entityId, int iffCode, int pri, boolean lase) {
		super(Component.literal("TARGET POINTER"));
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.entityId = entityId;
		this.pri = pri < 1 || pri > 3 ? 1 : pri;
		this.lase = lase;
		this.boundHint = iffCode;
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
		iff = new IffXpdrPanel().create(font, this::sendNow);
		iff.layout(left + 12, top + 28);
		iff.syncFrom(boundHint);
		addRenderableWidget(iff.box);
		addRenderableWidget(iff.setBtn);
		addRenderableWidget(iff.clrBtn);

		int chY = top + 52;
		addRenderableWidget(new RadarGuiTheme.SelectableButton(left + 18, chY, 36, 14,
				Component.literal("1"), b -> pri = 1, () -> pri == 1));
		addRenderableWidget(new RadarGuiTheme.SelectableButton(left + 58, chY, 36, 14,
				Component.literal("2"), b -> pri = 2, () -> pri == 2));
		addRenderableWidget(new RadarGuiTheme.SelectableButton(left + 98, chY, 36, 14,
				Component.literal("3"), b -> pri = 3, () -> pri == 3));

		addRenderableWidget(new RadarGuiTheme.SelectableButton(left + 18, top + 92, 56, 14,
				Component.literal("LASE"), b -> lase = !lase, () -> lase));

		addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + 10, top + PH - 22, 56, 16,
				Component.literal("STORE"), b -> {
					save();
					onClose();
				}));
		setInitialFocus(iff.box);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		g.fill(0, 0, width, height, 0xC0020404);
		RadarWorkstationUi.drawMilFrame(g, left, top, PW, PH);
		RadarGuiTheme.drawScanlines(g, left + 2, top + 16, PW - 4, PH - 18);

		int bound = iff != null ? iff.parseCode() : boundHint;
		String title = "TARGET POINTER"
				+ (bound > 0 ? "  IFF " + String.format("%04d", bound) : "  IFF ----");
		g.drawString(font, title, left + 8, top + 4, RadarWorkstationUi.MIL_PHOS, false);
		RadarGuiTheme.drawLamp(g, left + PW - 28, top + 5, 5, RadarWorkstationUi.MIL_PHOS, lase);
		RadarGuiTheme.drawLamp(g, left + PW - 18, top + 5, 5, RadarWorkstationUi.MIL_FRIEND, bound > 0);

		if (iff != null) {
			iff.draw(g, font, bound);
		}

		RadarWorkstationUi.drawGroupBox(g, font, left + 10, top + 48, PW - 20, 36, "火力频道");
		g.drawString(font, "PRI 1 手持级 / 2 吊舱级 / 3 低", left + 148, top + 56,
				RadarWorkstationUi.MIL_MUTED, false);

		RadarWorkstationUi.drawGroupBox(g, font, left + 10, top + 88, PW - 20, 40, "LASE");
		g.drawString(font, lase ? "照射开  从朝向面射出" : "待机  红石/底座通电也可开",
				left + 80, top + 102,
				lase ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_MUTED, false);

		RadarWorkstationUi.drawSoftKeyRail(g, left + 2, top + PH - 26, PW - 4, 24);
		String status = String.format("CH %d  %s  IFF %s",
				pri,
				lase ? "LASE" : "STBY",
				bound > 0 ? String.format("%04d", bound) : "----");
		g.drawString(font, status, left + 74, top + PH - 18, RadarWorkstationUi.MIL_TEXT, false);
		g.drawString(font, "ESC", left + PW - 28, top + PH - 18, RadarWorkstationUi.MIL_MUTED, false);

		super.render(g, mx, my, pt);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (iff != null && iff.clickDigits(this, mx, my)) {
			return true;
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == 257 || key == 335) {
			save();
			onClose();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public void onClose() {
		save();
		super.onClose();
	}

	private void sendNow() {
		RadarAddonNetwork.sendToServer(new TargetPointerConfigPacket(pos, entityId, parseIff(), pri, lase));
	}

	private void save() {
		if (saved) {
			return;
		}
		saved = true;
		sendNow();
	}

	private int parseIff() {
		return iff != null ? iff.parseCode() : 0;
	}
}
