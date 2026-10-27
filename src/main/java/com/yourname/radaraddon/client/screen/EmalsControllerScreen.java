package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.CatapultActionPacket;
import com.yourname.radaraddon.network.CatapultNetwork;
import com.yourname.radaraddon.vehicle.catapult.CatapultPhase;
import com.yourname.radaraddon.vehicle.catapult.CatapultTuning;
import com.yourname.radaraddon.vehicle.catapult.EmalsControllerBlockEntity;
import com.yourname.radaraddon.vehicle.catapult.EmalsTrackBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 弹射控制台界面（EM-1 R1）：绑定（绑定轨道 / 解除）、状态（轨道、阶段、末速、挂上的飞机与预检、上次弹射）、
 * 操作（挂钩 / 弹射 / 脱钩 / 末速 −+）。右侧画当前末速档的速度—行程剖面与梭车位置。数据读客户端同步来的
 * 控制台与弹射器本体；按钮经弹射器通道发 {@link CatapultActionPacket}。顶层 Screen，禁止内部类。
 */
@OnlyIn(Dist.CLIENT)
public class EmalsControllerScreen extends Screen {
	private static final int PW = 320, PH = 206;

	private final BlockPos pos;
	private int left, top;

	public EmalsControllerScreen(BlockPos pos) {
		super(Component.translatable("radaraddon.emals.ui.title"));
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
		int by = top + PH - 26, bw = 58, gap = 4, bx = left + 10;
		button(bx, by, bw, "radaraddon.emals.ui.hook", EmalsControllerBlockEntity.ACT_HOOK);
		button(bx + (bw + gap), by, bw, "radaraddon.emals.ui.fire", EmalsControllerBlockEntity.ACT_FIRE);
		button(bx + 2 * (bw + gap), by, bw, "radaraddon.emals.ui.unhook", EmalsControllerBlockEntity.ACT_UNHOOK);
		button(bx + 3 * (bw + gap), by, 26, "radaraddon.emals.ui.speed_down", EmalsControllerBlockEntity.ACT_SPEED_DOWN);
		button(bx + 3 * (bw + gap) + 30, by, 26, "radaraddon.emals.ui.speed_up", EmalsControllerBlockEntity.ACT_SPEED_UP);
		button(left + PW - 150, top + 22, 68, "radaraddon.emals.ui.bind", EmalsControllerBlockEntity.ACT_BIND);
		button(left + PW - 78, top + 22, 68, "radaraddon.emals.ui.unbind", EmalsControllerBlockEntity.ACT_UNBIND);
	}

	private void button(int x, int y, int w, String key, int action) {
		addRenderableWidget(Button.builder(Component.translatable(key), b -> send(action)).bounds(x, y, w, 18).build());
	}

	private void send(int action) {
		CatapultNetwork.sendToServer(new CatapultActionPacket(pos, CatapultActionPacket.SOURCE_CONSOLE, action));
		if (action == EmalsControllerBlockEntity.ACT_BIND) onClose();  // 关界面去点轨道
	}

	private EmalsControllerBlockEntity console() {
		return minecraft != null && minecraft.level != null
				&& minecraft.level.getBlockEntity(pos) instanceof EmalsControllerBlockEntity c ? c : null;
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		g.fill(0, 0, width, height, 0xC0020404);
		RadarWorkstationUi.drawMilFrame(g, left, top, PW, PH);
		RadarGuiTheme.drawScanlines(g, left + 2, top + 16, PW - 4, PH - 18);
		g.drawString(font, title, left + 8, top + 4, RadarWorkstationUi.MIL_PHOS, false);
		EmalsControllerBlockEntity c = console();
		EmalsTrackBlockEntity t = c == null ? null : c.clientTrack();
		CatapultPhase ph = t == null ? null : t.phase();
		RadarGuiTheme.drawLamp(g, left + PW - 38, top + 5, 5, RadarWorkstationUi.MIL_PHOS, ph == CatapultPhase.READY);
		RadarGuiTheme.drawLamp(g, left + PW - 28, top + 5, 5, RadarWorkstationUi.MIL_AMBER, ph == CatapultPhase.HOOKED || ph == CatapultPhase.TENSION);
		RadarGuiTheme.drawLamp(g, left + PW - 18, top + 5, 5, RadarWorkstationUi.MIL_WARN, ph == CatapultPhase.STROKE);

		RadarWorkstationUi.drawGroupBox(g, font, left + 8, top + 20, PW - 162, 22, "BIND");
		if (c != null) g.drawString(font, c.bindLine(), left + 14, top + 28, RadarWorkstationUi.MIL_TEXT, false);

		int sy = top + 48, sh = PH - 80;
		RadarWorkstationUi.drawGroupBox(g, font, left + 8, sy, 176, sh, "STATUS");
		List<Component> lines = new ArrayList<>();
		if (t != null) {
			t.appendStatus(lines);
		} else {
			lines.add(Component.translatable(c != null && c.bindState() == EmalsControllerBlockEntity.BIND_LOST
					? "radaraddon.emals.bind.lost" : "radaraddon.emals.ui.no_track"));
		}
		int ly = sy + 8;
		for (Component line : lines) {
			for (FormattedCharSequence seq : font.split(line, 164)) {
				if (ly > sy + sh - 10) break;
				g.drawString(font, seq, left + 14, ly, RadarWorkstationUi.MIL_TEXT, false);
				ly += 10;
			}
		}
		drawProfile(g, left + 190, sy, PW - 198, sh, t, pt);
		super.render(g, mx, my, pt);
	}

	/** 速度—行程剖面：v(s) = √(2as)，a = v末² / (2·行程)；竖线 = 梭车当前位置；虚线 = 设定末速。 */
	private void drawProfile(GuiGraphics g, int x, int y, int w, int h, EmalsTrackBlockEntity t, float pt) {
		RadarWorkstationUi.drawGroupBox(g, font, x, y, w, h, "V-S");
		if (t == null || !t.validTrack()) return;
		double stroke = t.trackLength() - CatapultTuning.BRAKE_ZONE, vEnd = t.endSpeed(), vMax = 85.0;
		int gx = x + 6, gy = y + 10, gw = w - 12, gh = h - 26;
		int py = gy + gh - (int) Math.round(gh * vEnd / vMax);
		RadarWorkstationUi.dashedLine(g, gx, py, gx + gw, py, RadarWorkstationUi.MIL_PHOS_DIM, 3, 3);
		int prevX = gx, prevY = gy + gh;
		for (int i = 1; i <= gw; i++) {
			double s = stroke * i / gw;
			double v = vEnd * Math.sqrt(s / stroke);
			int yy = gy + gh - (int) Math.round(gh * v / vMax);
			g.fill(Math.min(prevX, gx + i), Math.min(prevY, yy), Math.max(prevX, gx + i) + 1, Math.max(prevY, yy) + 1, RadarWorkstationUi.MIL_PHOS);
			prevX = gx + i;
			prevY = yy;
		}
		double sNow = t.renderShuttleS(pt);
		int sx = gx + (int) Math.round(gw * Math.min(1.0, sNow / stroke));
		g.fill(sx, gy, sx + 1, gy + gh, RadarWorkstationUi.MIL_AMBER);
		g.drawString(font, String.format(java.util.Locale.ROOT, "%.0f m/s", vEnd), gx, gy + gh + 4, RadarWorkstationUi.MIL_TEXT, false);
		String len = String.format(java.util.Locale.ROOT, "%.0f m", stroke);
		g.drawString(font, len, gx + gw - font.width(len), gy + gh + 4, RadarWorkstationUi.MIL_MUTED, false);
	}
}
