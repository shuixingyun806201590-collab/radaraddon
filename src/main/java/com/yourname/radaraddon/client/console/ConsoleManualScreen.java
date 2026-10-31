package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleNetwork;
import com.yourname.radaraddon.console.ConsoleTemplatePacket;
import com.yourname.radaraddon.console.ConsoleTemplates;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * 操作台说明书界面（PL-008 D6；手册页 10-30）：琥珀 α 配色（荧光 #FFA826 / 底 #0E0B07，与 CRT 琥珀同源）。
 * 五页：摆放（原 D6 四个入口，发包 1 后关界面）/ 搜索席 / 火控席（真实部件模型的渲染图 + 编号 + 部件表：接线、操作）/
 * 流程（操作步骤与常见提示）/ 动画（操作台被一步步操作：搜索席、火控席、ANT 远程绑碟；逐帧 + 每步说明，可上一步 / 下一步）。图与表结构来自 {@link ConsoleManualData}，文字全走语言键。
 * 没对着核心打开、或不是创造模式时摆放按钮灰掉（服务端仍会再判）。
 */
public class ConsoleManualScreen extends Screen {

    static final int AMBER = 0xFFFFA826;
    static final int AMBER_DIM = 0xFF8A5A14;
    static final int BG = 0xFF0E0B07;
    static final int PANEL = 0xFF1A130A;
    static final int TEXT = 0xFFFFD9A0;
    static final int MUTED = 0xFFB08040;
    static final int WARN = 0xFFFF6040;
    static final int HOT = 0xFF3A2A10;

    static final int TAB_PLACE = 0, TAB_SEARCH = 1, TAB_FC = 2, TAB_PROCS = 3, TAB_ANIM = 4;
    private static final String[] TABS = {"place", "search", "fc", "procs", "anim"};
    private static final int DESC_LINES = 4;

    @Nullable
    private final BlockPos core;
    @Nullable
    private final ConsoleManualData data;
    private int tab;
    private int sel;
    private int left, top, w, h;
    // 模板页
    private int shot;
    private double scroll;
    private final List<ConsoleManualRowBox> rowBoxes = new ArrayList<>();
    private int listX0, listY0, listX1, listY1, listH;
    private int imgX, imgY, imgW, imgH;
    @Nullable
    private String hotId;
    // 流程页
    private final List<ConsoleManualLine> procLines = new ArrayList<>();
    // 动画页
    private int scenario;
    private boolean playing = true;
    private double animT;
    private long lastNanos;
    private final Set<ResourceLocation> usedTex = new HashSet<>();

    public ConsoleManualScreen(@Nullable BlockPos core) {
        super(Component.translatable("item.radaraddon.console_manual"));
        this.core = core;
        this.data = ConsoleManualData.get();
    }

    private String templateId() {
        List<String> ids = ConsoleTemplates.BUILTIN;
        return ids.get(Math.floorMod(sel, ids.size()));
    }

    private boolean usable() {
        Minecraft mc = Minecraft.getInstance();
        return core != null && mc.player != null && mc.player.getAbilities().instabuild;
    }

    @Nullable
    private ConsoleManualTemplate page() {
        if (data == null || (tab != TAB_SEARCH && tab != TAB_FC)) return null;
        String want = tab == TAB_SEARCH ? "search_operator" : "fire_control";
        for (ConsoleManualTemplate t : data.templates) if (t.id().equals(want)) return t;
        return null;
    }

    @Override
    protected void init() {
        w = Math.max(300, Math.min(width - 16, 560));
        h = Math.max(220, Math.min(height - 16, 340));
        left = (width - w) / 2;
        top = (height - h) / 2;
        int nTabs = data == null ? 1 : TABS.length;
        int tw = (w - 12 - 2 * (nTabs - 1)) / nTabs;
        for (int i = 0; i < nTabs; i++) {
            final int t = i;
            Button b = addRenderableWidget(Button.builder(Component.translatable("console.manual.tab." + TABS[i]), x -> {
                tab = t;
                scroll = 0;
                hotId = null;
                rebuildWidgets();
            }).bounds(left + 6 + i * (tw + 2), top + 16, tw, 16).build());
            b.active = tab != i;
        }
        switch (tab) {
            case TAB_PLACE -> initPlace();
            case TAB_SEARCH, TAB_FC -> initTemplate();
            case TAB_PROCS -> initProcs();
            case TAB_ANIM -> initAnim();
            default -> { }
        }
    }

    // ---------------------------------------------------------------- 摆放页（原 D6）

    private void initPlace() {
        int y0 = top + 38;
        Button pick = addRenderableWidget(Button.builder(templateName(), b -> {
            sel++;
            b.setMessage(templateName());
        }).bounds(left + 8, y0 + 22, w - 16, 18).build());
        pick.active = ConsoleTemplates.BUILTIN.size() > 1;
        String[] keys = {"console.manual.place", "console.manual.wire", "console.manual.repair", "console.manual.save"};
        int bw = (w - 16 - 4 * (keys.length - 1)) / keys.length;
        int by = y0 + 22 + 18 + 8 + DESC_LINES * 10 + 6;
        for (int op = 0; op < keys.length; op++) {
            final int o = op;
            Button b = addRenderableWidget(Button.builder(Component.translatable(keys[op]), btn -> send(o))
                    .bounds(left + 8 + op * (bw + 4), by, bw, 20).build());
            b.active = usable();
        }
    }

    private Component templateName() {
        return Component.translatable("console.template." + templateId());
    }

    private void send(int op) {
        if (!usable()) return;
        boolean usesTemplate = op == ConsoleTemplatePacket.OP_PLACE || op == ConsoleTemplatePacket.OP_WIRE;
        ConsoleNetwork.sendToServer(new ConsoleTemplatePacket(core, op, usesTemplate ? templateId() : ""));
        onClose();
    }

    private void renderPlace(GuiGraphics g) {
        int y0 = top + 38;
        Component target = core == null ? Component.translatable("console.manual.no_core")
                : Component.translatable("console.manual.target", core.getX(), core.getY(), core.getZ());
        line(g, y0, target, core == null ? WARN : TEXT);
        line(g, y0 + 10, Component.translatable("console.manual.template"), MUTED);
        int y = y0 + 22 + 18 + 6;
        for (int i = 1; i <= DESC_LINES; i++) {
            line(g, y, Component.translatable("console.template." + templateId() + ".l" + i), TEXT);
            y += 10;
        }
        int by = y0 + 22 + 18 + 8 + DESC_LINES * 10 + 6 + 26;
        String[] desc = {"place_desc", "wire_desc", "repair_desc", "save_desc", "record_desc"};
        for (String d : desc) {
            by += wrapped(g, Component.translatable("console.manual." + d), left + 6, by, w - 12, MUTED) + 1;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && !mc.player.getAbilities().instabuild) {
            line(g, top + h - 12, Component.translatable("console.err.creative_only"), WARN);
        }
    }

    // ---------------------------------------------------------------- 模板页

    private void initTemplate() {
        ConsoleManualTemplate t = page();
        if (t == null) return;
        int y0 = top + 38;
        int contentW = w - 12;
        int leftW = contentW * 56 / 100;
        shot = Math.min(shot, t.shots().size() - 1);
        int bw = 46;
        for (int i = 0; i < t.shots().size(); i++) {
            final int s = i;
            Button b = addRenderableWidget(Button.builder(Component.translatable("console.manual.shot." + t.shots().get(i).key()), x -> {
                shot = s;
                rebuildWidgets();
            }).bounds(left + 6 + i * (bw + 2), y0, bw, 14).build());
            b.active = shot != i;
        }
        ConsoleManualShot sh = t.shots().get(shot);
        int availH = top + h - 6 - 62 - (y0 + 18);
        imgW = leftW;
        imgH = Math.round(imgW * sh.h() / (float) sh.w());
        if (imgH > availH) {
            imgH = availH;
            imgW = Math.round(imgH * sh.w() / (float) sh.h());
        }
        imgX = left + 6;
        imgY = y0 + 18;
        listX0 = left + 6 + leftW + 8;
        listX1 = left + w - 6;
        listY0 = y0;
        listY1 = top + h - 6;
        layoutRows(t, listX1 - listX0 - 4);
    }

    private void layoutRows(ConsoleManualTemplate t, int width) {
        rowBoxes.clear();
        listH = 0;
        for (ConsoleManualRow r : t.rows()) {
            List<ConsoleManualLine> lines = new ArrayList<>();
            lines.add(new ConsoleManualLine(Component.literal(r.n() + "  " + r.label()).getVisualOrderText(), AMBER, 0));
            Component place = Component.translatable("console.manual.place_fmt", r.col(), Component.translatable("console.manual.kind." + r.kind()));
            for (FormattedCharSequence s : font.split(Component.literal(typeName(r.type()) + " · ").append(place), width - 10)) {
                lines.add(new ConsoleManualLine(s, MUTED, 10));
            }
            if (r.wires().isEmpty()) {
                lines.add(new ConsoleManualLine(Component.translatable("console.manual.no_wire").getVisualOrderText(), MUTED, 10));
            }
            for (ConsoleManualWire wi : r.wires()) {
                Component c = Component.translatable(wi.out() ? "console.manual.wire_out" : "console.manual.wire_in",
                        portName(r.type(), wi.port()), wireEnd(wi.core()));
                for (FormattedCharSequence s : font.split(c, width - 10)) lines.add(new ConsoleManualLine(s, TEXT, 10));
            }
            for (FormattedCharSequence s : font.split(Component.translatable("console.manual.use." + r.type()), width - 10)) {
                lines.add(new ConsoleManualLine(s, MUTED, 10));
            }
            int hh = lines.size() * 10 + 4;
            rowBoxes.add(new ConsoleManualRowBox(r, lines, hh));
            listH += hh;
        }
    }

    /** 物品名去掉"操作台部件："前缀。 */
    static String typeName(String type) {
        String s = Component.translatable("item.radaraddon.console_part_" + type).getString();
        int i = Math.max(s.indexOf('：'), s.indexOf(": "));
        return i >= 0 ? s.substring(s.charAt(i) == '：' ? i + 1 : i + 2).trim() : s;
    }

    /** 端口名去掉"部件 · "前缀；CRT 各型共用 {@code crt} 前缀（同 {@code ConsolePartPorts}）。 */
    /** 线的另一端：核心端口 ID，或部件到部件 {@code "@铭牌|类型|端口"}（{@code build_manual.py} 导出）。 */
    static Component wireEnd(String end) {
        if (end.startsWith("@")) {
            String[] f = end.substring(1).split("\\|", 3);
            if (f.length == 3) return Component.literal(f[0] + " · " + portName(f[1], f[2]));
        }
        return Component.translatable("console.port.core." + end);
    }

    static String portName(String type, String port) {
        String owner = type.startsWith("crt_") ? "crt" : type;
        String s = Component.translatable("console.port." + owner + "." + port).getString();
        int i = s.indexOf(" · ");
        return i >= 0 ? s.substring(i + 3) : s;
    }

    private void renderTemplate(GuiGraphics g, int mx, int my) {
        ConsoleManualTemplate t = page();
        if (t == null) return;
        ConsoleManualShot sh = t.shots().get(shot);
        usedTex.add(sh.tex());
        g.fill(imgX - 1, imgY - 1, imgX + imgW + 1, imgY + imgH + 1, AMBER_DIM);
        g.blit(sh.tex(), imgX, imgY, imgW, imgH, 0, 0, sh.w(), sh.h(), sh.w(), sh.h());
        // 编号：图小时字缩小
        float k = imgW < 360 ? 0.6f : 0.8f;
        String hoverMark = null;
        for (var e : sh.marks().entrySet()) {
            ConsoleManualRow r = row(t, e.getKey());
            if (r == null) continue;
            String n = Integer.toString(r.n());
            int px = imgX + Math.round(e.getValue()[0] / 100f * imgW), py = imgY + Math.round(e.getValue()[1] / 100f * imgH);
            int bw = Math.round((font.width(n) + 4) * k), bh = Math.round(10 * k);
            int x0 = px - bw / 2, y0 = py - bh / 2;
            if (mx >= x0 && mx < x0 + bw && my >= y0 && my < y0 + bh) hoverMark = e.getKey();
            boolean hot = e.getKey().equals(hotId);
            g.fill(x0 - 1, y0 - 1, x0 + bw + 1, y0 + bh + 1, 0xC0000000);
            g.fill(x0, y0, x0 + bw, y0 + bh, hot ? 0xFFFFFFFF : AMBER);
            g.pose().pushPose();
            g.pose().translate(x0 + 2 * k, y0 + 1.5f * k, 0);
            g.pose().scale(k, k, 1);
            g.drawString(font, n, 0, 0, 0xFF1A1203, false);
            g.pose().popPose();
        }
        int capY = imgY + imgH + 4;
        capY += wrapped(g, Component.translatable(tab == TAB_SEARCH ? "console.manual.search.intro" : "console.manual.fc.intro"),
                imgX, capY, Math.max(imgW, listX0 - imgX - 8), TEXT) + 2;
        wrapped(g, Component.translatable(sh.marks().isEmpty() ? "console.manual.hint_overview" : "console.manual.hint_parts"),
                imgX, capY, Math.max(imgW, listX0 - imgX - 8), MUTED);
        // 列表
        g.enableScissor(listX0, listY0, listX1, listY1);
        int y = listY0 - (int) scroll;
        String hoverRow = null;
        for (ConsoleManualRowBox b : rowBoxes) {
            if (y + b.height() >= listY0 && y <= listY1) {
                boolean in = mx >= listX0 && mx < listX1 && my >= Math.max(y, listY0) && my < Math.min(y + b.height(), listY1);
                if (in) hoverRow = b.row().id();
                if (b.row().id().equals(hotId)) g.fill(listX0, y, listX1, y + b.height() - 2, HOT);
                int ly = y + 2;
                for (ConsoleManualLine l : b.lines()) {
                    g.drawString(font, l.text(), listX0 + 2 + l.indent(), ly, l.color(), false);
                    ly += 10;
                }
                g.fill(listX0, y + b.height() - 1, listX1, y + b.height(), 0xFF2A1F0E);
            }
            y += b.height();
        }
        g.disableScissor();
        if (listH > listY1 - listY0) {   // 滚动条
            int track = listY1 - listY0;
            int bar = Math.max(12, track * track / listH);
            int pos = (int) ((track - bar) * scroll / (listH - track));
            g.fill(listX1 + 1, listY0 + pos, listX1 + 3, listY0 + pos + bar, AMBER_DIM);
        }
        hotId = hoverMark != null ? hoverMark : hoverRow;
    }

    @Nullable
    private static ConsoleManualRow row(ConsoleManualTemplate t, String id) {
        for (ConsoleManualRow r : t.rows()) if (r.id().equals(id)) return r;
        return null;
    }

    private void scrollToRow(String id) {
        int y = 0;
        for (ConsoleManualRowBox b : rowBoxes) {
            if (b.row().id().equals(id)) {
                scroll = clampScroll(y - (listY1 - listY0) / 3.0);
                return;
            }
            y += b.height();
        }
    }

    private double clampScroll(double s) {
        return Math.max(0, Math.min(Math.max(0, listH - (listY1 - listY0)), s));
    }

    // ---------------------------------------------------------------- 流程页

    private void initProcs() {
        procLines.clear();
        int width = w - 24;
        String[][] secs = {{"setup", "3"}, {"search", "6"}, {"fc", "7"}, {"ab", "5"}};
        for (String[] sec : secs) {
            procLines.add(new ConsoleManualLine(Component.translatable("console.manual.proc." + sec[0]).getVisualOrderText(), AMBER, 0));
            int n = Integer.parseInt(sec[1]);
            for (int i = 1; i <= n; i++) {
                List<FormattedCharSequence> parts = font.split(Component.literal(i + ". ").append(
                        Component.translatable("console.manual.proc." + sec[0] + "." + i)), width - 6);
                for (int j = 0; j < parts.size(); j++) procLines.add(new ConsoleManualLine(parts.get(j), TEXT, j == 0 ? 6 : 18));
            }
            procLines.add(new ConsoleManualLine(FormattedCharSequence.EMPTY, TEXT, 0));
        }
        procLines.add(new ConsoleManualLine(Component.translatable("console.manual.proc.trouble").getVisualOrderText(), AMBER, 0));
        for (int i = 1; i <= 6; i++) {
            procLines.add(new ConsoleManualLine(Component.translatable("console.manual.trouble." + i).getVisualOrderText(), TEXT, 6));
            for (FormattedCharSequence s : font.split(Component.translatable("console.manual.trouble." + i + ".d"), width - 18)) {
                procLines.add(new ConsoleManualLine(s, MUTED, 18));
            }
        }
        listX0 = left + 8;
        listX1 = left + w - 8;
        listY0 = top + 38;
        listY1 = top + h - 6;
        listH = procLines.size() * 10;
    }

    private void renderProcs(GuiGraphics g) {
        g.enableScissor(listX0, listY0, listX1, listY1);
        int y = listY0 - (int) scroll;
        for (ConsoleManualLine l : procLines) {
            if (y + 10 >= listY0 && y <= listY1) g.drawString(font, l.text(), listX0 + l.indent(), y, l.color(), false);
            y += 10;
        }
        g.disableScissor();
    }

    // ---------------------------------------------------------------- 动画页

    private void initAnim() {
        if (data == null || data.scenarios.isEmpty()) return;
        scenario = Math.min(scenario, data.scenarios.size() - 1);
        int y0 = top + 38;
        int x = left + 6;
        for (int i = 0; i < data.scenarios.size(); i++) {
            final int s = i;
            Button b = addRenderableWidget(Button.builder(Component.translatable("console.manual.anim." + data.scenarios.get(i).id()), z -> {
                scenario = s;
                animT = 0;
                rebuildWidgets();
            }).bounds(x, y0, 78, 14).build());
            b.active = scenario != i;
            x += 80;
        }
        int bx = left + w - 6 - 46 - 2 - 2 * 20;
        addRenderableWidget(Button.builder(Component.literal("<"), z -> stepBy(-1)).bounds(bx, y0, 18, 14).build());
        addRenderableWidget(Button.builder(Component.translatable(playing ? "console.manual.anim.pause" : "console.manual.anim.play"), z -> {
            playing = !playing;
            lastNanos = 0;
            z.setMessage(Component.translatable(playing ? "console.manual.anim.pause" : "console.manual.anim.play"));
        }).bounds(bx + 20, y0, 46, 14).build());
        addRenderableWidget(Button.builder(Component.literal(">"), z -> stepBy(1)).bounds(bx + 68, y0, 18, 14).build());
        int availH = top + h - 6 - 46 - (y0 + 18);
        imgW = w - 12;
        imgH = Math.round(imgW * data.animH / (float) data.animW);
        if (imgH > availH) {
            imgH = availH;
            imgW = Math.round(imgH * data.animW / (float) data.animH);
        }
        imgX = left + (w - imgW) / 2;
        imgY = y0 + 18;
    }

    /** 当前步（按各步起始秒）。 */
    private int currentStep(ConsoleManualScenario sc) {
        int p = 0;
        for (int i = 0; i < sc.phases().length; i++) if (animT >= sc.phases()[i]) p = i;
        return p;
    }

    /** 上一步 / 下一步：跳到那一步的开头（循环）。 */
    private void stepBy(int d) {
        if (data == null || data.scenarios.isEmpty()) return;
        ConsoleManualScenario sc = data.scenarios.get(scenario);
        int n = sc.phases().length;
        animT = sc.phases()[Math.floorMod(currentStep(sc) + d, n)] + 0.01;
    }

    private void renderAnim(GuiGraphics g) {
        if (data == null || data.scenarios.isEmpty()) return;
        long now = System.nanoTime();
        ConsoleManualScenario sc = data.scenarios.get(scenario);
        double length = sc.frames() / (double) data.fps;
        if (playing && lastNanos != 0) animT = (animT + (now - lastNanos) / 1e9) % length;
        lastNanos = playing ? now : 0;
        int f = Math.max(0, Math.min(sc.frames() - 1, (int) Math.floor(animT * data.fps)));
        ResourceLocation tex = ConsoleManualData.frame(sc.id(), f);
        usedTex.add(tex);
        g.fill(imgX - 1, imgY - 1, imgX + imgW + 1, imgY + imgH + 1, AMBER_DIM);
        g.blit(tex, imgX, imgY, imgW, imgH, 0, 0, data.animW, data.animH, data.animW, data.animH);
        // 时间条
        int barY = imgY + imgH + 2;
        g.fill(imgX, barY, imgX + imgW, barY + 2, PANEL);
        g.fill(imgX, barY, imgX + (int) (imgW * animT / length), barY + 2, AMBER);
        int p = currentStep(sc);
        int ty = barY + 5;
        g.drawString(font, Component.translatable("console.manual.anim." + sc.id()).getString() + " · "
                + Component.translatable("console.manual.anim." + sc.id() + "." + p).getString(), left + 8, ty, AMBER, false);
        ty += 11;
        ty += wrapped(g, Component.translatable("console.manual.anim." + sc.id() + "." + p + ".d"), left + 8, ty, w - 16, TEXT);
        line(g, top + h - 12, Component.translatable("console.manual.anim.note"), MUTED);
    }

    // ---------------------------------------------------------------- 通用

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.fill(left, top, left + w, top + h, BG);
        g.fill(left + 1, top + 1, left + w - 1, top + 14, PANEL);
        g.fill(left, top + h - 1, left + w, top + h, AMBER_DIM);
        g.fill(left, top, left + w, top + 1, AMBER_DIM);
        g.fill(left, top, left + 1, top + h, AMBER_DIM);
        g.fill(left + w - 1, top, left + w, top + h, AMBER_DIM);
        g.drawString(font, title, left + 6, top + 4, AMBER, false);
        switch (tab) {
            case TAB_PLACE -> renderPlace(g);
            case TAB_SEARCH, TAB_FC -> renderTemplate(g, mx, my);
            case TAB_PROCS -> renderProcs(g);
            case TAB_ANIM -> renderAnim(g);
            default -> { }
        }
        super.render(g, mx, my, partial);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if ((tab == TAB_SEARCH || tab == TAB_FC || tab == TAB_PROCS) && mx >= listX0 && mx < listX1 && my >= listY0 && my < listY1) {
            scroll = clampScroll(scroll - delta * 20);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        ConsoleManualTemplate t = page();
        if (t != null && hotId != null && button == 0) {
            boolean onImage = mx >= imgX && mx < imgX + imgW && my >= imgY && my < imgY + imgH;
            if (onImage) {
                scrollToRow(hotId);
            } else if (!t.shots().get(shot).marks().containsKey(hotId)) {
                // 点表格行：切到能看见它的视角
                for (int i = 0; i < t.shots().size(); i++) {
                    if (t.shots().get(i).marks().containsKey(hotId)) {
                        double keep = scroll;
                        shot = i;
                        rebuildWidgets();
                        scroll = keep;
                        break;
                    }
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public void removed() {
        // 说明书的大图与动画帧只在开着时占显存
        var tm = Minecraft.getInstance().getTextureManager();
        for (ResourceLocation rl : usedTex) tm.release(rl);
        usedTex.clear();
        super.removed();
    }

    private void line(GuiGraphics g, int y, Component c, int color) {
        g.drawString(font, font.plainSubstrByWidth(c.getString(), w - 12), left + 6, y, color, false);
    }

    /** 自动换行画一段字，返回占用高度。 */
    private int wrapped(GuiGraphics g, Component c, int x, int y, int width, int color) {
        int yy = y;
        for (FormattedCharSequence s : font.split(c, width)) {
            g.drawString(font, s, x, yy, color, false);
            yy += 10;
        }
        return yy - y;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
