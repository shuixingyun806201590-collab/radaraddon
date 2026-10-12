package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.newspaper.NewsPaperIssue;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** 读报。顶层 Screen，无内部 record。 */
public class NewsPaperReaderScreen extends Screen {

    private final List<NewsPaperIssue> issues = new ArrayList<>();
    private int index;
    private int page;
    private int left, top, W, H;
    private int paperX, paperY, paperW, paperH;

    public NewsPaperReaderScreen(String payload) {
        super(Component.literal("大冒险日报"));
        parse(payload);
    }

    private void parse(String payload) {
        issues.clear();
        String sel = "";
        try {
            JsonObject o = JsonParser.parseString(payload == null ? "{}" : payload).getAsJsonObject();
            sel = o.has("selected") ? o.get("selected").getAsString() : "";
            if (o.has("issues") && o.get("issues").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("issues")) {
                    if (!e.isJsonObject()) continue;
                    NewsPaperIssue i = NewsPaperIssue.fromJson(e.getAsJsonObject());
                    if (!i.id.isEmpty()) issues.add(i);
                }
            } else if (o.has("issue") && o.get("issue").isJsonObject()) {
                NewsPaperIssue i = NewsPaperIssue.fromJson(o.getAsJsonObject("issue"));
                if (!i.id.isEmpty()) issues.add(i);
            }
        } catch (Exception ignored) {
        }
        index = 0;
        for (int n = 0; n < issues.size(); n++) {
            if (issues.get(n).id.equals(sel)) {
                index = n;
                break;
            }
        }
        page = 0;
    }

    private NewsPaperIssue current() {
        if (issues.isEmpty()) return null;
        return issues.get(Math.max(0, Math.min(index, issues.size() - 1)));
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.94f, 520, 320);
        W = wh[0];
        H = wh[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        paperW = Math.min(W - 40, (int) (H * 0.72f));
        paperH = H - 56;
        paperX = left + (W - paperW) / 2;
        paperY = top + 28;
        clearWidgets();
        int by = top + H - 22;
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 8, by, 52, 16, Component.literal("上期"), b -> {
            if (!issues.isEmpty()) {
                index = (index - 1 + issues.size()) % issues.size();
                page = 0;
            }
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 64, by, 52, 16, Component.literal("下期"), b -> {
            if (!issues.isEmpty()) {
                index = (index + 1) % issues.size();
                page = 0;
            }
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 120, by, 52, 16, Component.literal("上一页"), b -> {
            NewsPaperIssue i = current();
            if (i != null) page = Math.max(0, page - 1);
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 176, by, 52, 16, Component.literal("下一页"), b -> {
            NewsPaperIssue i = current();
            if (i != null) page = Math.min(i.pageCount() - 1, page + 1);
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 120, by, 52, 16, Component.literal("编辑"), b ->
                RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_OPEN,
                        current() == null ? "" : current().id, "", "editor"))));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 64, by, 52, 16, Component.literal("关闭"), b -> onClose()));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H, true);
        NewsPaperIssue issue = current();
        String head = issue == null ? "无稿" : issue.title + "  " + (issue.volume == null ? "" : issue.volume);
        g.drawString(font, head, left + 10, top + 6, NewsPaperPaint.PAPER, false);
        if (issue != null) {
            page = Math.max(0, Math.min(page, issue.pageCount() - 1));
            NewsPaperPaint.drawIssue(g, font, issue, page, paperX, paperY, paperW, paperH, "", false);
            String pg = (page + 1) + " / " + issue.pageCount();
            g.drawString(font, pg, left + W - 8 - font.width(pg), top + 6, RadarGuiTheme.C_MUTED, false);
        } else {
            g.drawString(font, "还没有发布的报纸。OP 用 /gal news 编辑。", paperX + 16, paperY + 40, NewsPaperPaint.INK_SOFT, false);
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_LEFT) {
            page = Math.max(0, page - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_RIGHT) {
            NewsPaperIssue i = current();
            if (i != null) page = Math.min(i.pageCount() - 1, page + 1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
