package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.radio.RadioClientState;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioActionPacket;
import com.yourname.radaraddon.network.RadioOpenPacket;
import com.yourname.radaraddon.network.RadioPttPacket;
import com.yourname.radaraddon.network.RadioSendTextPacket;
import com.yourname.radaraddon.network.RadioTunePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.util.List;
import com.yourname.radaraddon.network.RadioPresenceMember;
import com.yourname.radaraddon.radio.RadioLogEntry;

/**
 * CRT 电报台：原版字体可显示中文；支持 IME 输入。
 */
public class RadioTelegraphScreen extends Screen {

    private static final int LOG_INNER_W = 248;

    /** 快捷报文：label 按钮文字；urgent 标红；withCoords 附带坐标 */

    private static final RadioQuick[] QUICK = {
            new RadioQuick("收到", "收到", false, false),
            new RadioQuick("对接", "请求对接", false, false),
            new RadioQuick("完毕", "完毕", false, false),
            new RadioQuick("坐标", "我方位置", false, true),
            new RadioQuick("遇敌", "遇敌", true, false),
            new RadioQuick("接敌", "正在接敌", true, false),
            new RadioQuick("支援", "请求支援", true, true),
            new RadioQuick("撤离", "撤离", true, false),
    };

    private final BlockPos displayPos;
    private EditBox input;
    private boolean pttHeld;
    private int freq = 1;

    public RadioTelegraphScreen(BlockPos displayPos) {
        super(Component.literal("电台电报"));
        this.displayPos = displayPos.immutable();
        this.freq = RadioClientState.freq;
        RadioClientState.displayPos = this.displayPos;
        RadioClientState.crtOpen = true;
        RadioClientState.voicechatPresent = ModList.get().isLoaded("voicechat");
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int top = this.height / 6;
        RadarAddonNetwork.sendToServer(new RadioOpenPacket(displayPos, freq, false));

        input = new EditBox(this.font, cx - 120, top + 148, 180, 16, Component.literal("报文"));
        input.setMaxLength(80);
        input.setBordered(true);
        input.setHint(Component.literal("输入中文/英文…"));
        addRenderableWidget(input);
        setInitialFocus(input);

        addRenderableWidget(Button.builder(Component.literal("发送"), b -> send())
                .bounds(cx + 66, top + 146, 54, 20).build());
        addRenderableWidget(Button.builder(Component.literal("频率-"), b -> tune(-1))
                .bounds(cx - 120, top + 172, 50, 18).build());
        addRenderableWidget(Button.builder(Component.literal("频率+"), b -> tune(1))
                .bounds(cx - 66, top + 172, 50, 18).build());
        addRenderableWidget(Button.builder(Component.literal("通话"), b -> {})
                .bounds(cx - 10, top + 172, 50, 18).build());
        addRenderableWidget(Button.builder(Component.literal("关闭"), b -> onClose())
                .bounds(cx + 48, top + 172, 54, 18).build());

        int qx0 = cx - 120;
        int bw = 54;
        int gap = 4;
        for (int i = 0; i < QUICK.length; i++) {
            RadioQuick q = QUICK[i];
            int row = i / 4;
            int col = i % 4;
            int bx = qx0 + col * (bw + gap);
            int by = top + 196 + row * 18;
            addRenderableWidget(Button.builder(Component.literal(q.label()), b -> sendQuick(q))
                    .bounds(bx, by, bw, 16).build());
        }
    }

    private void sendQuick(RadioQuick q) {
        String msg = q.body();
        if (q.withCoords()) {
            msg = msg + " " + formatCoords();
        }
        RadarAddonNetwork.sendToServer(new RadioSendTextPacket(msg, q.urgent()));
    }

    private static String formatCoords() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return "@?,?,?";
        Vec3 p = mc.player.position();
        return String.format("@%.0f %.0f %.0f", p.x, p.y, p.z);
    }

    private void tune(int d) {
        freq = Math.max(1, Math.min(99, freq + d));
        RadioClientState.freq = freq;
        RadarAddonNetwork.sendToServer(new RadioTunePacket(freq));
    }

    private void send() {
        String t = input.getValue();
        if (t == null || t.isBlank()) return;
        String text = t.trim();
        boolean urgent = text.startsWith("!") || text.contains("请求支援") || text.contains("遇敌");
        RadarAddonNetwork.sendToServer(new RadioSendTextPacket(text, urgent));
        input.setValue("");
    }

    private void setPtt(boolean on) {
        if (pttHeld == on) return;
        pttHeld = on;
        RadioClientState.ptt = on;
        RadarAddonNetwork.sendToServer(new RadioPttPacket(on));
    }

    @Override
    public boolean charTyped(char c, int mods) {
        boolean ok = super.charTyped(c, mods);
        if (ok && !Character.isISOControl(c)) {
            RadarAddonNetwork.sendToServer(new RadioActionPacket(RadioActionPacket.KEY_CLICK));
        }
        return ok;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) {
            onClose();
            return true;
        }
        if (key == 257 || key == 335) {
            send();
            return true;
        }
        if (key == 342 || key == 346) {
            setPtt(true);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == 342 || key == 346) {
            setPtt(false);
            return true;
        }
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int cx = this.width / 2;
        int top = this.height / 6;
        if (button == 0 && mx >= cx - 10 && mx < cx + 40 && my >= top + 172 && my < top + 190) {
            setPtt(true);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && pttHeld) {
            setPtt(false);
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int cx = this.width / 2;
        int top = this.height / 6;
        int x0 = cx - 130;
        int y0 = top;

        g.fill(x0 - 4, y0 - 4, x0 + 264, y0 + 238, 0xFF0A1810);
        g.fill(x0, y0, x0 + 260, y0 + 234, 0xFF12241A);
        g.drawString(this.font, "TAC 电台电报", x0 + 6, y0 + 6, 0xFFB8FFE0, false);
        g.drawString(this.font, String.format("频道 %02d", RadioClientState.freq), x0 + 178, y0 + 6, 0xFFFFCC66, false);

        String link = RadioClientState.linked ? "已联通" : "联通中…";
        g.drawString(this.font, link, x0 + 6, y0 + 18, 0xFF3CFF9A, false);
        String vc = RadioClientState.voicechatPresent
                ? (RadioClientState.ptt ? "通话中" : "Alt/按钮 通话")
                : "无语音模组·仅电报";
        g.drawString(this.font, vc, x0 + 70, y0 + 18,
                RadioClientState.ptt ? 0xFFFF6644 : 0xFF6A8878, false);

        List<RadioPresenceMember> listeners = RadioClientState.listeners();
        StringBuilder who = new StringBuilder("在听 ");
        if (listeners.isEmpty()) who.append("—");
        else {
            int n = 0;
            for (RadioPresenceMember l : listeners) {
                if (n++ > 0) who.append(' ');
                who.append(l.ptt ? "*" : "").append(l.callsign);
                if (who.length() > 36) {
                    who.append("…");
                    break;
                }
            }
        }
        g.drawString(this.font, who.toString(), x0 + 6, y0 + 30, 0xFF88AACC, false);

        g.fill(x0 + 4, y0 + 42, x0 + 256, y0 + 140, 0xFF08140E);
        List<RadioLogEntry> log = RadioClientState.forFreq(RadioClientState.freq);
        int maxLines = 9;
        int start = Math.max(0, log.size() - maxLines);
        int yy = y0 + 46;
        for (int i = start; i < log.size(); i++) {
            RadioLogEntry e = log.get(i);
            String line = String.format("[%02d] <%s> %s", e.freq, e.callsign, e.text);
            int col = e.urgent ? 0xFFFF5544 : 0xFFA8E0C0;
            g.drawString(this.font, ellipsize(line, LOG_INNER_W - 8), x0 + 8, yy, col, false);
            yy += 10;
        }
        if (log.isEmpty()) {
            g.drawString(this.font, "— 暂无报文 —", x0 + 88, y0 + 80, 0xFF4A7060, false);
        }

        g.drawString(this.font, "红=紧急 · 支援/坐标会附带位置", x0 + 6, y0 + 232, 0xFF4A7060, false);
        super.render(g, mx, my, pt);
    }

    private String ellipsize(String text, int maxPx) {
        if (text == null || text.isEmpty()) return "";
        if (this.font.width(text) <= maxPx) return text;
        String dots = "…";
        int budget = maxPx - this.font.width(dots);
        if (budget <= 0) return dots;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String next = new String(Character.toChars(cp));
            if (this.font.width(sb.toString() + next) > budget) break;
            sb.append(next);
            i += Character.charCount(cp);
        }
        return sb.append(dots).toString();
    }

    public BlockPos displayPos() {
        return displayPos;
    }

    @Override
    public void onClose() {
        setPtt(false);
        RadarAddonNetwork.sendToServer(new RadioActionPacket(RadioActionPacket.CRT_CLOSE));
        RadarAddonNetwork.sendToServer(com.yourname.radaraddon.network.TacOsActionPacket.crt(displayPos, false));
        RadioClientState.crtOpen = false;
        if (!RadioClientState.wallListening) {
            RadioClientState.linked = false;
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
