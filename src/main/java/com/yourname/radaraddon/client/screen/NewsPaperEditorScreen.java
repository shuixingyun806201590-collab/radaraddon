package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.NewsDailyTextures;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.NewsImagePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.newspaper.NewsPaperCatalog;
import com.yourname.radaraddon.newspaper.TaovDailyLine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * OP 编辑 TAOV《大冒险日报》：左 11 条、中原版 450×300 预览、右改当前条 + 本机插图路径。
 * 顶层 Screen，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class NewsPaperEditorScreen extends Screen {

    private final List<TaovDailyLine> lines = new ArrayList<>();
    private int selected;
    private String figure = "";
    private String status = "预览即大冒险日报版面 · 保存写入世界新闻 · 路径上传 png/jpg";
    private int days;
    private String eventKey = "";
    private String tension = "";
    private String abundance = "";
    private String trade = "";
    private int left, top, W, H;
    private int listX, listY, listW, listH;
    private int paperX, paperY, paperW, paperH;
    private int listScroll;

    private EditBox boxText;
    private EditBox boxPath;

    public NewsPaperEditorScreen(String payload) {
        super(Component.literal("大冒险日报"));
        parse(payload);
    }

    private void parse(String payload) {
        lines.clear();
        selected = 0;
        try {
            JsonObject o = JsonParser.parseString(payload == null ? "{}" : payload).getAsJsonObject();
            if (o.has("selected")) {
                try {
                    selected = o.get("selected").getAsInt();
                } catch (Exception ignored) {
                }
            }
            figure = o.has("figure") ? o.get("figure").getAsString() : "";
            if (o.has("days")) days = o.get("days").getAsInt();
            eventKey = o.has("eventKey") ? o.get("eventKey").getAsString() : "";
            tension = o.has("tension") ? o.get("tension").getAsString() : "";
            abundance = o.has("abundance") ? o.get("abundance").getAsString() : "";
            trade = o.has("trade") ? o.get("trade").getAsString() : "";
            if (o.has("lines") && o.get("lines").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("lines")) {
                    if (!e.isJsonObject()) continue;
                    lines.add(TaovDailyLine.fromJson(e.getAsJsonObject()));
                    if (lines.size() >= NewsPaperCatalog.MAX_DAILY_NEWS) break;
                }
            }
        } catch (Exception ignored) {
        }
        if (selected < 0 || selected >= Math.max(1, lines.size())) selected = 0;
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.96f, 760, 400);
        W = wh[0];
        H = wh[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        listX = left + 8;
        listY = top + RadarGuiTheme.HEADER_H + 16;
        listW = 168;
        listH = H - 110;
        paperW = Math.max(220, W - listW - 220 - 28);
        paperH = Math.max(160, H - 92);
        paperX = listX + listW + 8;
        paperY = listY;
        int insp = left + W - 206;
        int fy = listY;
        clearWidgets();
        TaovDailyLine cur = sel();
        boxText = field(insp, fy, 194, 16, NewsPaperCatalog.MAX_DAILY_LINE, cur == null ? "" : cur.text);
        fy += 52;
        boxPath = field(insp, fy, 194, 16, 260, boxPath == null ? "" : boxPath.getValue());
        int by = top + H - 22;
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 8, by, 44, 16, Component.literal("新条"), b -> {
            flush();
            RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_OPEN, "", "", "add"));
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 54, by, 44, 16, Component.literal("删条"), b -> {
            flush();
            RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_DELETE, String.valueOf(selected), "", ""));
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 100, by, 52, 16, Component.literal("循环插图"), b -> cycleFigure(1)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 154, by, 44, 16, Component.literal("上传"), b -> uploadPath()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 200, by, 44, 16, Component.literal("清图"), b -> {
            RadarAddonNetwork.sendToServer(NewsImagePacket.clearImage());
            status = "已请求清除自定义插图";
        }));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + 248, by, 44, 16, Component.literal("保存"), b -> save()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 294, by, 64, 16, Component.literal("打开日报"), b -> saveAndOpenDaily()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 64, by, 52, 16, Component.literal("关闭"), b -> onClose()));
    }

    private EditBox field(int x, int y, int w, int h, int max, String val) {
        EditBox box = new EditBox(font, x, y, w, h, Component.empty());
        box.setMaxLength(max);
        box.setValue(val == null ? "" : val);
        addRenderableWidget(box);
        return box;
    }

    private TaovDailyLine sel() {
        if (selected < 0 || selected >= lines.size()) return null;
        return lines.get(selected);
    }

    private void flush() {
        TaovDailyLine cur = sel();
        if (cur == null || boxText == null) return;
        String t = boxText.getValue();
        if (t == null) t = "";
        if (t.length() > NewsPaperCatalog.MAX_DAILY_LINE) t = t.substring(0, NewsPaperCatalog.MAX_DAILY_LINE);
        if (!t.equals(cur.text)) cur.custom = true;
        cur.text = t;
    }

    private void save() {
        flush();
        JsonObject o = new JsonObject();
        o.addProperty("taov_daily", true);
        o.addProperty("taov", true);
        o.addProperty("figure", figure == null ? "" : figure);
        o.addProperty("selected", selected);
        com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
        for (TaovDailyLine line : lines) arr.add(line.toJson());
        o.add("lines", arr);
        String json = o.toString();
        if (json.length() > NewsPaperCatalog.MAX_JSON) {
            status = "稿太长，缩短几条新闻";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_SAVE, String.valueOf(selected), json, ""));
        status = "已提交保存大冒险日报";
    }

    private void saveAndOpenDaily() {
        flush();
        JsonObject o = new JsonObject();
        o.addProperty("taov_daily", true);
        o.addProperty("taov", true);
        o.addProperty("figure", figure == null ? "" : figure);
        o.addProperty("selected", selected);
        com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
        for (TaovDailyLine line : lines) arr.add(line.toJson());
        o.add("lines", arr);
        String json = o.toString();
        if (json.length() > NewsPaperCatalog.MAX_JSON) {
            status = "稿太长，缩短几条新闻";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_SAVE, String.valueOf(selected), json, "daily"));
        status = "保存并打开大冒险日报";
    }

    private void cycleFigure(int dir) {
        flush();
        figure = NewsPaperCatalog.cycleIllustration(figure, dir);
        status = "插图 " + NewsPaperCatalog.illustrationLabel(figure)
                + (NewsDailyTextures.hasCustom() ? "（仍显示上传图，先点清图）" : "（保存后写入）");
    }

    private void uploadPath() {
        String path = boxPath == null ? "" : boxPath.getValue();
        status = NewsDailyTextures.encodePath(path);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        g.drawString(font, "大冒险日报编辑器", left + 10, top + 6, RadarGuiTheme.C_TEXT, false);
        g.fill(listX, listY, listX + listW, listY + listH, 0xAA120C08);
        int rowH = 16;
        int vis = Math.max(1, listH / rowH);
        int start = Mth.clamp(listScroll, 0, Math.max(0, lines.size() - vis));
        for (int i = 0; i < vis && start + i < lines.size(); i++) {
            TaovDailyLine line = lines.get(start + i);
            int y = listY + i * rowH;
            boolean on = start + i == selected;
            if (on) g.fill(listX, y, listX + listW, y + rowH, 0x5530A050);
            else if (mx >= listX && mx < listX + listW && my >= y && my < y + rowH) {
                g.fill(listX, y, listX + listW, y + rowH, RadarGuiTheme.C_ROW_HOVER);
            }
            String mark = (start + i < NewsPaperCatalog.MAIN_BLOCK) ? "主" : "副";
            String t = line.text == null ? "" : line.text.replace('\n', ' ');
            g.drawString(font, mark + (start + i + 1) + " " + clip(t, 12), listX + 3, y + 4,
                    on ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
        }
        NewsPaperPaint.drawTaovDailyPreview(g, font, paperX, paperY, paperW, paperH,
                lines, figure, selected, days, eventKey, tension, abundance, trade);
        int insp = left + W - 206;
        g.drawString(font, "当前新闻（≤180字）", insp, listY - 10, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "本机图片路径 png/jpg", insp, listY + 42, RadarGuiTheme.C_MUTED, false);
        int fy = listY + 80;
        String figLabel = NewsDailyTextures.hasCustom()
                ? "自定义上传图"
                : NewsPaperCatalog.illustrationLabel(figure);
        g.drawString(font, figLabel, insp, fy, RadarGuiTheme.C_TEXT, false);
        fy += 12;
        TaovDailyLine cur = sel();
        if (cur != null) {
            g.drawString(font, cur.custom ? "自制稿" : "原世界新闻", insp, fy, RadarGuiTheme.C_MUTED, false);
            fy += 12;
            g.drawString(font, clip(cur.key == null ? "" : cur.key, 22), insp, fy, RadarGuiTheme.C_MUTED, false);
        }
        g.drawString(font, clip(status, 48), left + 8, top + H - 36, RadarGuiTheme.C_MUTED, false);
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int rowH = 16;
        int vis = Math.max(1, listH / rowH);
        int start = Mth.clamp(listScroll, 0, Math.max(0, lines.size() - vis));
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            int i = (int) ((my - listY) / rowH);
            if (i >= 0 && start + i < lines.size()) {
                flush();
                selected = start + i;
                init();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= listX && mx < listX + listW) {
            listScroll = Mth.clamp(listScroll + (delta > 0 ? -1 : 1), 0, Math.max(0, lines.size() - 1));
            return true;
        }
        if (mx >= paperX && mx < paperX + paperW && my >= paperY && my < paperY + paperH) {
            cycleFigure(delta > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onWheel(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof NewsPaperEditorScreen ed)) return;
        double sx = mc.getWindow().getScreenWidth();
        double sy = mc.getWindow().getScreenHeight();
        if (sx <= 0 || sy <= 0) return;
        double mx = mc.mouseHandler.xpos() * (double) mc.getWindow().getGuiScaledWidth() / sx;
        double my = mc.mouseHandler.ypos() * (double) mc.getWindow().getGuiScaledHeight() / sy;
        if (ed.mouseScrolled(mx, my, event.getScrollDelta()) && event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_S && hasControlDown() && !pathFocused()) {
            save();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private boolean pathFocused() {
        return boxPath != null && boxPath.isFocused();
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
