package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleNetwork;
import com.yourname.radaraddon.console.ConsoleTemplatePacket;
import com.yourname.radaraddon.console.ConsoleTemplates;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 操作台说明书界面（PL-008 D6）：琥珀 α 配色（荧光 #FFA826 / 底 #0E0B07，与 CRT 琥珀同源），版式同核心面板。
 * 列模板（第一期 {@code search_operator}）与摆法，四个入口：摆放模板 / 只接线 / 修复 / 设为完好布局（发包 1 后关界面，结果看动作栏）。
 * 没对着核心打开、或不是创造模式时按钮灰掉（服务端仍会再判）。
 */
public class ConsoleManualScreen extends Screen {

    static final int AMBER = 0xFFFFA826;
    static final int AMBER_DIM = 0xFF8A5A14;
    static final int BG = 0xFF0E0B07;
    static final int PANEL = 0xFF1A130A;
    static final int TEXT = 0xFFFFD9A0;
    static final int MUTED = 0xFFB08040;
    static final int WARN = 0xFFFF6040;

    private static final int W = 268;
    private static final int H = 224;
    private static final int DESC_LINES = 4;

    @Nullable
    private final BlockPos core;
    private int sel;
    private int left, top;
    private Button pick;

    public ConsoleManualScreen(@Nullable BlockPos core) {
        super(Component.translatable("item.radaraddon.console_manual"));
        this.core = core;
    }

    private String templateId() {
        List<String> ids = ConsoleTemplates.BUILTIN;
        return ids.get(Math.floorMod(sel, ids.size()));
    }

    private boolean usable() {
        Minecraft mc = Minecraft.getInstance();
        return core != null && mc.player != null && mc.player.getAbilities().instabuild;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        pick = addRenderableWidget(Button.builder(templateName(), b -> {
            sel++;
            b.setMessage(templateName());
        }).bounds(left + 8, top + 40, W - 16, 18).build());
        pick.active = ConsoleTemplates.BUILTIN.size() > 1;
        String[] keys = {"console.manual.place", "console.manual.wire", "console.manual.repair", "console.manual.save"};
        int bw = (W - 16 - 4 * (keys.length - 1)) / keys.length;
        int by = top + 40 + 18 + 8 + DESC_LINES * 10 + 6;
        for (int op = 0; op < keys.length; op++) {
            addOp(Component.translatable(keys[op]), op, left + 8 + op * (bw + 4), by, bw);
        }
    }

    private Component templateName() {
        return Component.translatable("console.template." + templateId());
    }

    private void addOp(Component label, int op, int x, int y, int w) {
        Button b = addRenderableWidget(Button.builder(label, btn -> send(op)).bounds(x, y, w, 20).build());
        b.active = usable();
    }

    private void send(int op) {
        if (!usable()) return;
        boolean usesTemplate = op == ConsoleTemplatePacket.OP_PLACE || op == ConsoleTemplatePacket.OP_WIRE;
        ConsoleNetwork.sendToServer(new ConsoleTemplatePacket(core, op, usesTemplate ? templateId() : ""));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.fill(left, top, left + W, top + H, BG);
        g.fill(left + 1, top + 1, left + W - 1, top + 14, PANEL);
        g.fill(left, top + H - 1, left + W, top + H, AMBER_DIM);
        g.fill(left, top, left + W, top + 1, AMBER_DIM);
        g.fill(left, top, left + 1, top + H, AMBER_DIM);
        g.fill(left + W - 1, top, left + W, top + H, AMBER_DIM);
        g.drawString(font, title, left + 6, top + 4, AMBER, false);
        Component target = core == null ? Component.translatable("console.manual.no_core")
                : Component.translatable("console.manual.target", core.getX(), core.getY(), core.getZ());
        line(g, top + 20, target, core == null ? WARN : TEXT);
        line(g, top + 30, Component.translatable("console.manual.template"), MUTED);
        int y = top + 40 + 18 + 6;
        for (int i = 1; i <= DESC_LINES; i++) {
            line(g, y, Component.translatable("console.template." + templateId() + ".l" + i), TEXT);
            y += 10;
        }
        int by = top + 40 + 18 + 8 + DESC_LINES * 10 + 6 + 26;
        line(g, by, Component.translatable("console.manual.place_desc"), MUTED);
        line(g, by + 10, Component.translatable("console.manual.wire_desc"), MUTED);
        line(g, by + 20, Component.translatable("console.manual.repair_desc"), MUTED);
        line(g, by + 30, Component.translatable("console.manual.save_desc"), MUTED);
        line(g, by + 42, Component.translatable("console.manual.record_desc"), MUTED);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && !mc.player.getAbilities().instabuild) {
            line(g, top + H - 12, Component.translatable("console.err.creative_only"), WARN);
        }
        super.render(g, mx, my, partial);
    }

    private void line(GuiGraphics g, int y, Component c, int color) {
        g.drawString(font, font.plainSubstrByWidth(c.getString(), W - 12), left + 6, y, color, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
