package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.AntennaBindPacket;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import com.yourname.radaraddon.network.AntennaDirectoryRow;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAntennaCallsignPacket;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 搜索 / 火控 / 机载三台 ANT 页共用：工具条（ID 输入 + SET/SHR/EXC）、在用碟摘要、名录列表与点击。
 * 三台同一套控件类、字号、颜色、行高；各界面只决定放在哪。必须是顶层类（Screen 字段）。
 */
public final class AntennaBindPanel {

    /** 工具条控件高。 */
    public static final int TOOL_H = 12;
    /** 工具条下“在用碟”摘要行。 */
    public static final int INFO_H = 12;
    /** 列表表头（{@link AntennaBindUi#draw} 画在列表顶上方 14 像素）。 */
    public static final int HEAD_H = 14;
    public static final int BTN_W = 28;

    private final BlockPos console;
    public final EditBox input;
    public final Button set;
    public final Button share;
    public final Button excl;

    private List<AntennaDirectoryRow> rows = new ArrayList<>();
    private int selected = -1;
    private boolean lost;
    private byte result;
    private boolean remoteRf;
    @Nullable private BlockPos bound;
    @Nullable private BlockPos active;

    private int x;
    private int toolY;
    private int w;
    private boolean visible;

    public AntennaBindPanel(Font font, BlockPos console) {
        this.console = console;
        this.input = new EditBox(font, 0, 0, 52, TOOL_H, Component.literal("DISH ID"));
        this.input.setMaxLength(8);
        RadarFieldFocus.style(this.input, "ID");
        this.set = new RadarGuiTheme.StyledButton(0, 0, BTN_W, TOOL_H, Component.literal("SET"), b -> {
            if (selected >= 0 && selected < rows.size()) {
                RadarAddonNetwork.INSTANCE.sendToServer(new SetAntennaCallsignPacket(
                        this.console, rows.get(selected).pos(), input.getValue().trim()));
            }
        });
        this.share = new RadarGuiTheme.StyledButton(0, 0, BTN_W, TOOL_H, Component.literal("SHR"),
                b -> AntennaBindUi.sendCallsign(this.console, input.getValue(), AntennaBindPacket.SHARE));
        this.excl = new RadarGuiTheme.StyledButton(0, 0, BTN_W, TOOL_H, Component.literal("EXC"),
                b -> AntennaBindUi.sendCallsign(this.console, input.getValue(), AntennaBindPacket.EXCL));
        setVisible(false);
    }

    /** x/toolY：工具条左上；w：整页宽（列表同宽）。 */
    public void layout(int x, int toolY, int w) {
        this.x = x;
        this.toolY = toolY;
        this.w = w;
        input.setX(x + 22);
        input.setY(toolY);
        input.setWidth(52);
        set.setX(x + 76);
        set.setY(toolY);
        share.setX(x + 106);
        share.setY(toolY);
        excl.setX(x + 136);
        excl.setY(toolY);
    }

    public void setVisible(boolean v) {
        visible = v;
        input.visible = v;
        input.active = v;
        set.visible = v;
        share.visible = v;
        excl.visible = v;
        if (!v) input.setFocused(false);
    }

    public boolean visible() { return visible; }

    public int listTop() {
        return toolY + TOOL_H + 3 + INFO_H + HEAD_H + 1;
    }

    /** 列表区高度：至少 3 行。 */
    public int listHeight(int bottom) {
        return Math.max(AntennaBindUi.ROW_H * 3, bottom - listTop() - 6);
    }

    public void draw(GuiGraphics g, Font font, int bottom) {
        if (!visible) return;
        g.drawString(font, "ID", x + 2, toolY + 2, RadarWorkstationUi.MIL_MUTED, false);
        int iy = toolY + TOOL_H + 3;
        g.drawString(font, "IN USE", x + 2, iy + 1, RadarWorkstationUi.MIL_MUTED, false);
        String info = activeSummary();
        int col = lost ? RadarWorkstationUi.MIL_WARN
                : (active == null ? RadarWorkstationUi.MIL_MUTED
                : (bound != null ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT));
        g.drawString(font, font.plainSubstrByWidth(info, Math.max(10, w - 44)), x + 42, iy + 1, col, false);
        AntennaBindUi.draw(g, font, x, listTop(), w, listHeight(bottom), rows, selected, lost, result, remoteRf);
    }

    /** 当前在用的碟：编号 / 船或地面 / 距离 / 来源（绑定 BIND、同舰自动 AUTO、失联 LOST）。 */
    public String activeSummary() {
        if (lost) {
            AntennaDirectoryRow b = rowAt(bound);
            return (b != null ? b.callsign() + " " : "") + "LOST";
        }
        if (active == null) return bound == null ? "NONE  (同舰无碟)" : "NONE";
        AntennaDirectoryRow r = rowAt(active);
        String src = bound != null && bound.equals(active) ? "BIND" : "AUTO";
        if (r == null) {
            return String.format("@%d,%d,%d  %s", active.getX(), active.getY(), active.getZ(), src);
        }
        return String.format("%s  %s  %.0fm  %s", r.callsign(), r.shipLabel(), r.distM(), src);
    }

    @Nullable
    private AntennaDirectoryRow rowAt(@Nullable BlockPos pos) {
        if (pos == null) return null;
        for (AntennaDirectoryRow r : rows) {
            if (pos.equals(r.pos())) return r;
        }
        return null;
    }

    public boolean click(double mx, double my, int button, int bottom) {
        if (!visible || button != 0) return false;
        int fit = Math.max(1, listHeight(bottom) / AntennaBindUi.ROW_H);
        var hit = AntennaBindUi.hit(mx, my, x, listTop(), w, Math.min(rows.size(), fit));
        if (hit == null) return false;
        selected = hit.row();
        if (selected >= 0 && selected < rows.size()) {
            input.setValue(rows.get(selected).callsign());
            AntennaBindUi.send(console, rows.get(selected), hit.action());
        }
        return true;
    }

    public void update(AntennaDirectoryPacket pkt) {
        rows = pkt.rows != null ? new ArrayList<>(pkt.rows) : new ArrayList<>();
        lost = pkt.lost;
        result = pkt.bindResult;
        remoteRf = pkt.remoteRf;
        bound = pkt.bound;
        active = pkt.active;
        if (selected >= rows.size()) selected = rows.isEmpty() ? -1 : 0;
        if (selected < 0) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).mine()) {
                    selected = i;
                    break;
                }
            }
        }
    }

    public List<AntennaDirectoryRow> rows() { return rows; }

    public int selected() { return selected; }
}
