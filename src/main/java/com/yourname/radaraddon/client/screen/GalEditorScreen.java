package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.gal.GalOps;
import com.yourname.radaraddon.gal.GalPortraits;
import com.yourname.radaraddon.gal.GalScript;
import com.yourname.radaraddon.gal.GalSoundCatalog;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** OP Gal 对话编辑器：画布节点 + 拉线 + 音效点选。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class GalEditorScreen extends Screen {

    private static final int CHOICES = GalScript.MAX_CHOICES;
    private static final int NODE_W = 118;
    private static final int NODE_H = 48;
    private static final float ZOOM_MIN = 0.45f;
    private static final float ZOOM_MAX = 2.2f;
    private static final String[] FX = {"", "shake", "fade", "flash", "shake+fade"};

    private final List<GalScript> scripts = new ArrayList<>();
    private GalScript current;
    private int scriptIndex;
    private int nodeIndex;
    private int left, top, W, H;
    private int canvasX, canvasY, canvasW, canvasH;
    private int inspX, inspW;
    private int panX, panY;
    private float zoom = 1f;
    private String status = "拖节点 · 从右端口拉线 · 滚轮缩放 · 音效点选";

    private String dragId;
    private String linkFromId;
    private int linkFromPort = -1;
    private boolean panning;
    private double panGrabMx, panGrabMy;
    private int panGrabX, panGrabY;

    private boolean pickerOpen;
    private int pickerScroll;
    private List<String> pickerHits = List.of();

    private EditBox boxScriptId, boxTitle;
    private EditBox boxNodeId, boxSpeaker, boxWait, boxNext;
    private EditBox boxText, boxCmd, boxClickCmd, boxSoundSearch;
    private final EditBox[] boxChoiceLabel = new EditBox[CHOICES];
    private final EditBox[] boxChoiceCond = new EditBox[CHOICES];
    private final EditBox[] boxChoiceCmd = new EditBox[CHOICES];

    public GalEditorScreen(String payload) {
        super(Component.literal("对话编辑器"));
        parse(payload);
    }

    private void parse(String payload) {
        scripts.clear();
        try {
            JsonObject o = JsonParser.parseString(payload == null ? "{}" : payload).getAsJsonObject();
            if (o.has("scripts") && o.get("scripts").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("scripts")) {
                    GalScript s = GalScript.fromJson(e.toString());
                    if (s != null) scripts.add(s);
                }
            }
            String sel = GalScript.str(o, "selected", "");
            if (scripts.isEmpty()) {
                GalScript w = GalOps.builtinWelcome();
                if (w != null) scripts.add(cloneScript(w));
            }
            scriptIndex = 0;
            for (int i = 0; i < scripts.size(); i++) {
                if (scripts.get(i).id.equals(sel)) {
                    scriptIndex = i;
                    break;
                }
            }
        } catch (Exception e) {
            GalScript w = GalOps.builtinWelcome();
            if (w != null) scripts.add(cloneScript(w));
            scriptIndex = 0;
        }
        if (scripts.isEmpty()) scripts.add(blankScript("draft"));
        current = scripts.get(scriptIndex);
        GalScript.ensureLayout(current);
        nodeIndex = 0;
    }

    private static GalScript cloneScript(GalScript src) {
        GalScript s = GalScript.fromJson(src.toJson());
        if (s != null) GalScript.ensureLayout(s);
        return s == null ? src : s;
    }

    private static GalScript blankScript(String id) {
        GalScript s = new GalScript();
        s.id = id;
        s.title = "未命名";
        GalScript.GalNode n = new GalScript.GalNode();
        n.id = "n0";
        n.speaker = "米露";
        n.portrait = "idle";
        n.text = "……";
        n.x = 24;
        n.y = 24;
        s.nodes.add(n);
        return s;
    }

    private GalScript.GalNode node() {
        if (current == null || current.nodes.isEmpty()) return null;
        nodeIndex = Math.max(0, Math.min(nodeIndex, current.nodes.size() - 1));
        return current.nodes.get(nodeIndex);
    }

    private void layoutCanvas() {
        inspW = 228;
        inspX = left + W - inspW - 8;
        canvasX = left + 112;
        canvasY = top + RadarGuiTheme.HEADER_H + 6;
        canvasW = Math.max(80, inspX - 8 - canvasX);
        canvasH = Math.max(40, top + H - 30 - canvasY);
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.96f, 760, 400);
        W = wh[0];
        H = wh[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        layoutCanvas();
        clearWidgets();
        GalScript.GalNode n = node();
        int fx = inspX;
        int fy = canvasY + 86;
        int fw = inspW - 8;
        boxScriptId = field(fx, canvasY + 2, 72, 14, 24, current.id, "id");
        boxTitle = field(fx + 76, canvasY + 2, fw - 76, 14, 32, current.title, "标题");
        boxNodeId = field(fx, fy, 54, 14, 16, n == null ? "n0" : n.id, "n0");
        boxSpeaker = field(fx + 58, fy, 54, 14, 16, n == null ? "米露" : n.speaker, "说话人");
        boxWait = field(fx + 116, fy, 40, 14, 4, n == null || n.wait <= 0 ? "" : Integer.toString(n.wait), "tick");
        fy += 16;
        boxNext = field(fx, fy, fw, 14, 24, n == null ? "" : n.next, "@剧本 或留空=拉线");
        fy += 16;
        boxText = field(fx, fy, fw, 14, 800, n == null ? "" : n.text, "台词");
        fy += 16;
        boxCmd = field(fx, fy, fw, 14, 400, n == null ? "" : n.cmd, "/give @s … ; flag set x");
        fy += 16;
        boxClickCmd = field(fx, fy, fw, 14, 400, n == null ? "" : n.clickCmd, "点继续指令");
        fy += 18;
        int labW = 56;
        int condW = 58;
        int cmdW = Math.max(48, fw - labW - condW - 8);
        for (int i = 0; i < CHOICES; i++) {
            String lab = "";
            String cond = "";
            String cmd = "";
            if (n != null && i < n.choices.size()) {
                lab = n.choices.get(i).label;
                cond = n.choices.get(i).cond;
                cmd = n.choices.get(i).cmd;
            }
            boxChoiceLabel[i] = field(fx, fy, labW, 13, 24, lab, "选项");
            boxChoiceCond[i] = field(fx + labW + 4, fy, condW, 13, 64, cond, "条件");
            boxChoiceCmd[i] = field(fx + labW + condW + 8, fy, cmdW, 13, 200, cmd, "指令");
            fy += 14;
        }
        boxSoundSearch = field(canvasX + 12, canvasY + 22, Math.min(220, canvasW - 24), 14, 64, "", "搜索音效…");
        boxSoundSearch.visible = pickerOpen;

        int by = top + H - 24;
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 8, by, 48, 16, Component.literal("新剧本"), b -> newScript()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 58, by, 48, 16, Component.literal("新节点"), b -> newNode()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 108, by, 40, 16, Component.literal("删节点"), b -> delNode()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(inspX, by, 40, 16, Component.literal("立绘"), b -> cyclePortrait()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(inspX + 42, by, 40, 16, Component.literal("演出"), b -> cycleFx()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(inspX + 84, by, 40, 16, Component.literal("音效"), b -> openPicker()));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(inspX + 126, by, 36, 16, Component.literal("发布"),
                b -> { flush(); current.published = !current.published; }, () -> current.published));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + W - 156, by, 48, 16, Component.literal("保存"), b -> save()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 104, by, 48, 16, Component.literal("预览"), b -> preview()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 52, by, 44, 16, Component.literal("删除"), b -> deleteScript()));
    }

    private EditBox field(int x, int y, int w, int h, int max, String val, String hint) {
        EditBox box = new EditBox(font, x, y, w, h, Component.empty());
        box.setMaxLength(max);
        box.setValue(val == null ? "" : val);
        if (hint != null && !hint.isBlank()) box.setHint(Component.literal(hint));
        addRenderableWidget(box);
        return box;
    }

    private void flush() {
        if (current == null) return;
        current.id = boxScriptId.getValue().trim().toLowerCase();
        current.title = boxTitle.getValue().trim();
        GalScript.GalNode n = node();
        if (n == null) return;
        n.id = boxNodeId.getValue().trim();
        n.speaker = boxSpeaker.getValue().trim();
        n.next = boxNext.getValue().trim();
        n.text = boxText.getValue();
        n.cmd = boxCmd.getValue().trim();
        n.clickCmd = boxClickCmd.getValue().trim();
        n.wait = 0;
        try {
            String w = boxWait.getValue().trim();
            if (!w.isEmpty()) n.wait = Math.max(0, Math.min(1200, Integer.parseInt(w)));
        } catch (Exception ignored) {
        }
        List<GalScript.GalChoice> old = new ArrayList<>(n.choices);
        n.choices.clear();
        for (int i = 0; i < CHOICES; i++) {
            String lab = boxChoiceLabel[i].getValue().trim();
            if (lab.isEmpty()) continue;
            GalScript.GalChoice c = new GalScript.GalChoice();
            c.label = lab;
            c.cond = boxChoiceCond[i].getValue().trim();
            c.cmd = boxChoiceCmd[i].getValue().trim();
            c.next = i < old.size() ? old.get(i).next : "";
            n.choices.add(c);
        }
    }

    private void reloadFields() {
        pickerOpen = false;
        init();
    }

    private void selectScript(int i) {
        flush();
        scriptIndex = Math.max(0, Math.min(i, scripts.size() - 1));
        current = scripts.get(scriptIndex);
        GalScript.ensureLayout(current);
        nodeIndex = 0;
        panX = 0;
        panY = 0;
        reloadFields();
    }

    private void selectNode(int i) {
        flush();
        nodeIndex = Math.max(0, Math.min(i, current.nodes.size() - 1));
        reloadFields();
    }

    private void selectNodeId(String id) {
        for (int i = 0; i < current.nodes.size(); i++) {
            if (id.equals(current.nodes.get(i).id)) {
                selectNode(i);
                return;
            }
        }
    }

    private void newScript() {
        flush();
        GalScript s = blankScript("draft" + (scripts.size() + 1));
        scripts.add(s);
        scriptIndex = scripts.size() - 1;
        current = s;
        nodeIndex = 0;
        status = "新剧本 · 改 id 后保存";
        reloadFields();
    }

    private void newNode() {
        flush();
        GalScript.GalNode n = new GalScript.GalNode();
        n.id = "n" + current.nodes.size();
        n.speaker = "米露";
        n.portrait = "idle";
        n.text = "";
        n.x = 40 + panX + (current.nodes.size() % 3) * 20;
        n.y = 40 + panY + (current.nodes.size() % 3) * 16;
        current.nodes.add(n);
        nodeIndex = current.nodes.size() - 1;
        status = "新节点 · 从右端口拉到下一句";
        reloadFields();
    }

    private void delNode() {
        flush();
        if (current.builtin) {
            status = "内置剧本请另存为新 id";
            return;
        }
        if (current.nodes.size() <= 1) return;
        String dead = node() == null ? "" : node().id;
        current.nodes.remove(nodeIndex);
        for (GalScript.GalNode n : current.nodes) {
            if (dead.equals(n.next)) n.next = "";
            for (GalScript.GalChoice c : n.choices) {
                if (dead.equals(c.next)) c.next = "";
            }
        }
        nodeIndex = Math.max(0, nodeIndex - 1);
        reloadFields();
    }

    private void cyclePortrait() {
        flush();
        GalScript.GalNode n = node();
        if (n == null) return;
        String cur = GalPortraits.sanitize(n.portrait);
        int idx = 0;
        for (int i = 0; i < GalPortraits.IDS.length; i++) {
            if (GalPortraits.IDS[i].equals(cur)) {
                idx = i;
                break;
            }
        }
        n.portrait = GalPortraits.IDS[(idx + 1) % GalPortraits.IDS.length];
        status = "立绘 " + GalPortraits.label(n.portrait);
        reloadFields();
    }

    private void cycleFx() {
        flush();
        GalScript.GalNode n = node();
        if (n == null) return;
        int idx = 0;
        for (int i = 0; i < FX.length; i++) {
            if (FX[i].equals(n.fx)) {
                idx = i;
                break;
            }
        }
        n.fx = FX[(idx + 1) % FX.length];
        status = n.fx.isEmpty() ? "演出 关" : "演出 " + n.fx;
        reloadFields();
    }

    private void openPicker() {
        pickerOpen = !pickerOpen;
        pickerScroll = 0;
        if (boxSoundSearch != null) {
            boxSoundSearch.visible = pickerOpen;
            boxSoundSearch.setValue("");
            if (pickerOpen) setFocused(boxSoundSearch);
        }
        refreshPicker();
        status = pickerOpen ? "点选音效，再点可试听" : status;
    }

    private void refreshPicker() {
        String q = boxSoundSearch == null ? "" : boxSoundSearch.getValue();
        pickerHits = GalSoundCatalog.filter(q, 400);
        pickerScroll = Mth.clamp(pickerScroll, 0, Math.max(0, pickerHits.size() - 1));
    }

    private void pickSound(String id) {
        GalScript.GalNode n = node();
        if (n == null || id == null) return;
        n.sound = id;
        playSound(id);
        status = "音效 " + id;
        pickerOpen = false;
        if (boxSoundSearch != null) boxSoundSearch.visible = false;
        reloadFields();
    }

    private void playSound(String id) {
        if (id == null || id.isBlank() || minecraft == null || minecraft.player == null) return;
        ResourceLocation rl = ResourceLocation.tryParse(id.trim());
        if (rl == null) return;
        SoundEvent ev = ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (ev != null) minecraft.player.playSound(ev, 1f, 1f);
    }

    private void save() {
        flush();
        if ("welcome".equals(current.id)) {
            status = "不能覆盖 welcome，请改剧本 id 再保存";
            return;
        }
        current.builtin = false;
        String json = current.toJson();
        if (json.length() > GalOps.MAX_JSON) {
            status = "太长 " + json.length() + "/" + GalOps.MAX_JSON;
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.SAVE, current.id, json, ""));
        status = "已发送保存 " + current.id;
    }

    private void deleteScript() {
        flush();
        if (current.builtin || "welcome".equals(current.id)) {
            status = "不能删除内置";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.DELETE, current.id, "", ""));
        scripts.remove(current);
        if (scripts.isEmpty()) scripts.add(blankScript("draft"));
        scriptIndex = Math.min(scriptIndex, scripts.size() - 1);
        current = scripts.get(scriptIndex);
        nodeIndex = 0;
        status = "已请求删除";
        reloadFields();
    }

    private void preview() {
        flush();
        GalScript copy = cloneScript(current);
        if (minecraft != null) minecraft.setScreen(new GalPlayScreen(this, copy, node() == null ? "" : node().id));
    }

    private int nodeW() {
        return Math.max(72, Math.round(NODE_W * zoom));
    }

    private int nodeH(GalScript.GalNode n) {
        int extra = n == null || n.choices.isEmpty() ? 0 : Math.round(10 * zoom) * n.choices.size();
        return Math.max(36, Math.round(NODE_H * zoom) + extra);
    }

    private int[] nodePx(GalScript.GalNode n) {
        int x = canvasX + n.x - panX;
        int y = canvasY + n.y - panY;
        return new int[]{x, y, nodeW(), nodeH(n)};
    }

    private boolean inCanvas(double mx, double my) {
        return mx >= canvasX && mx < canvasX + canvasW && my >= canvasY && my < canvasY + canvasH;
    }

    private GalScript.GalNode hitNode(double mx, double my) {
        for (int i = current.nodes.size() - 1; i >= 0; i--) {
            GalScript.GalNode n = current.nodes.get(i);
            int[] b = nodePx(n);
            if (mx >= b[0] && mx < b[0] + b[2] + 10 && my >= b[1] && my < b[1] + b[3]) return n;
        }
        return null;
    }

    private int hitPort(GalScript.GalNode n, double mx, double my) {
        int[] p = portPx(n, -1);
        if (dist2(mx, my, p[0], p[1]) <= 36) return -1;
        for (int i = 0; i < n.choices.size(); i++) {
            p = portPx(n, i);
            if (dist2(mx, my, p[0], p[1]) <= 36) return i;
        }
        return -2;
    }

    private int[] portPx(GalScript.GalNode n, int port) {
        int[] b = nodePx(n);
        int x = b[0] + b[2];
        if (port < 0) return new int[]{x, b[1] + 14};
        int y = b[1] + Math.round(NODE_H * zoom) + port * Math.max(8, Math.round(10 * zoom)) - 4;
        return new int[]{x, y};
    }

    private static double dist2(double x1, double y1, double x2, double y2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        return dx * dx + dy * dy;
    }

    private GalScript.GalNode byId(String id) {
        return current == null ? null : current.findOrNull(id);
    }

    private void bindLink(String fromId, int port, String toId) {
        if (fromId == null || toId == null || fromId.equals(toId)) {
            linkFromId = null;
            return;
        }
        GalScript.GalNode from = byId(fromId);
        if (from == null) return;
        if (port < 0) {
            from.next = toId;
            if (node() == from && boxNext != null) boxNext.setValue(toId);
            status = from.id + " → " + toId;
        } else if (port < from.choices.size()) {
            from.choices.get(port).next = toId;
            status = from.id + " 选项「" + from.choices.get(port).label + "」→ " + toId;
        }
        linkFromId = null;
    }

    private void clearPort(GalScript.GalNode n, int port) {
        if (n == null) return;
        if (port < 0) {
            n.next = "";
            if (node() == n && boxNext != null) boxNext.setValue("");
            status = "已断开 " + n.id + " 默认出口";
        } else if (port < n.choices.size()) {
            n.choices.get(port).next = "";
            status = "已断开选项「" + n.choices.get(port).label + "」";
        }
    }

    private boolean boxFocused() {
        if (pickerOpen && boxSoundSearch != null && boxSoundSearch.isFocused()) return true;
        if (boxScriptId != null && boxScriptId.isFocused()) return true;
        if (boxTitle != null && boxTitle.isFocused()) return true;
        if (boxNodeId != null && boxNodeId.isFocused()) return true;
        if (boxSpeaker != null && boxSpeaker.isFocused()) return true;
        if (boxWait != null && boxWait.isFocused()) return true;
        if (boxNext != null && boxNext.isFocused()) return true;
        if (boxText != null && boxText.isFocused()) return true;
        if (boxCmd != null && boxCmd.isFocused()) return true;
        if (boxClickCmd != null && boxClickCmd.isFocused()) return true;
        for (int i = 0; i < CHOICES; i++) {
            if (boxChoiceLabel[i] != null && boxChoiceLabel[i].isFocused()) return true;
            if (boxChoiceCond[i] != null && boxChoiceCond[i].isFocused()) return true;
            if (boxChoiceCmd[i] != null && boxChoiceCmd[i].isFocused()) return true;
        }
        return false;
    }

    private boolean keyHeld(int key) {
        return minecraft != null && InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        layoutCanvas();
        if (pickerOpen) refreshPicker();
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        g.drawString(font, "对话编辑器 · 画布", left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, clip(status, 48), left + 130, top + 6, RadarGuiTheme.C_MUTED, false);

        int listTop = canvasY;
        int listH = canvasH;
        RadarGuiTheme.drawInsetPanel(g, left + 8, listTop, 98, listH);
        RadarGuiTheme.drawSectionLabel(g, font, "剧本", left + 10, listTop + 2, 94);
        for (int i = 0; i < scripts.size(); i++) {
            GalScript s = scripts.get(i);
            int y = listTop + 16 + i * 15;
            if (y + 15 > listTop + listH) break;
            RadarGuiTheme.drawListRow(g, left + 10, y, 94, 14, i == scriptIndex, false, RadarGuiTheme.C_ACCENT);
            String mark = s.published ? "§a● " : "§8○ ";
            g.drawString(font, mark + clip(s.id, 8), left + 12, y + 3, RadarGuiTheme.C_TEXT, false);
        }

        RadarGuiTheme.drawInsetPanel(g, canvasX, canvasY, canvasW, canvasH);
        RadarGuiTheme.drawTnoGrid(g, canvasX + 1, canvasY + 1, canvasW - 2, canvasH - 2);
        g.enableScissor(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);
        drawWires(g, mx, my);
        for (GalScript.GalNode n : current.nodes) drawNodeCard(g, n, mx, my);
        g.disableScissor();

        drawInspectorChrome(g);
        if (pickerOpen) drawPicker(g, mx, my);
        super.render(g, mx, my, pt);
        if (boxSoundSearch != null) boxSoundSearch.visible = pickerOpen;
    }

    private void drawWires(GuiGraphics g, int mx, int my) {
        for (GalScript.GalNode n : current.nodes) {
            drawWire(g, n, -1, n.next);
            for (int i = 0; i < n.choices.size(); i++) {
                drawWire(g, n, i, n.choices.get(i).next);
            }
        }
        if (linkFromId != null) {
            GalScript.GalNode from = byId(linkFromId);
            if (from != null) {
                int[] p = portPx(from, linkFromPort);
                RadarGuiTheme.drawOrthoLink(g, p[0], p[1], mx, my, RadarGuiTheme.C_AMBER);
            }
        }
    }

    private void drawWire(GuiGraphics g, GalScript.GalNode from, int port, String next) {
        if (next == null || next.isBlank() || GalScript.isScriptJump(next)) return;
        GalScript.GalNode to = byId(next);
        if (to == null) return;
        int[] a = portPx(from, port);
        int[] b = nodePx(to);
        int col = port < 0 ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER;
        RadarGuiTheme.drawOrthoLink(g, a[0], a[1], b[0], b[1] + 10, col);
    }

    private void drawNodeCard(GuiGraphics g, GalScript.GalNode n, int mx, int my) {
        int[] b = nodePx(n);
        boolean sel = node() == n;
        RadarGuiTheme.drawTnoNode(g, b[0], b[1], b[2], b[3], sel, false, false, false, 0f);
        int pw = Math.max(10, Math.round(14 * zoom));
        int ph = Math.max(14, Math.round(18 * zoom));
        RadarGuiTheme.blitBroker(g, n.portrait, b[0] + 3, b[1] + 3, pw, ph, 1f);
        int tx = b[0] + pw + 6;
        g.drawString(font, clip(n.id, 8), tx, b[1] + 3, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
        String line = n.text == null || n.text.isBlank() ? "（空）" : n.text;
        g.drawString(font, clip(line, zoom < 0.7f ? 6 : 12), tx, b[1] + 13, RadarGuiTheme.C_MUTED, false);
        if (n.sound != null && !n.sound.isBlank()) {
            g.drawString(font, "♪", b[0] + b[2] - 10, b[1] + 3, RadarGuiTheme.C_AMBER, false);
        }
        drawPort(g, n, -1, mx, my);
        for (int i = 0; i < n.choices.size(); i++) drawPort(g, n, i, mx, my);
    }

    private void drawPort(GuiGraphics g, GalScript.GalNode n, int port, int mx, int my) {
        int[] p = portPx(n, port);
        boolean hover = dist2(mx, my, p[0], p[1]) <= 36;
        int col = hover || (linkFromId != null && n.id.equals(linkFromId) && linkFromPort == port)
                ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT;
        g.fill(p[0] - 3, p[1] - 3, p[0] + 4, p[1] + 4, col);
        if (port >= 0 && zoom >= 0.75f && port < n.choices.size()) {
            g.drawString(font, clip(n.choices.get(port).label, 4), p[0] - 28, p[1] - 3, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void drawInspectorChrome(GuiGraphics g) {
        RadarGuiTheme.drawInsetPanel(g, inspX - 4, canvasY, inspW + 4, canvasH);
        GalScript.GalNode n = node();
        int px = inspX + inspW - 72;
        g.fillGradient(px, canvasY + 18, px + 68, canvasY + 82, 0xCC04100A, 0xEE020806);
        RadarGuiTheme.drawBorder(g, px, canvasY + 18, 68, 64, RadarGuiTheme.C_BORDER);
        if (n != null) {
            RadarGuiTheme.blitBroker(g, n.portrait, px + 6, canvasY + 20, 56, 48, 1f);
            g.drawCenteredString(font, GalPortraits.label(n.portrait), px + 34, canvasY + 70, RadarGuiTheme.C_ACCENT);
            String snd = n.sound == null || n.sound.isBlank() ? "无音效" : clip(n.sound, 22);
            g.drawString(font, snd, inspX, canvasY + 72, RadarGuiTheme.C_MUTED, false);
            String fx = n.fx == null || n.fx.isBlank() ? "演出关" : n.fx;
            g.drawString(font, fx, inspX + 110, canvasY + 72, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void drawPicker(GuiGraphics g, int mx, int my) {
        int px = canvasX + 8;
        int py = canvasY + 8;
        int pw = Math.min(280, canvasW - 16);
        int ph = Math.min(220, canvasH - 16);
        g.fill(px, py, px + pw, py + ph, 0xF004100C);
        RadarGuiTheme.drawBorder(g, px, py, pw, ph, RadarGuiTheme.C_ACCENT);
        g.drawString(font, "音效库  " + pickerHits.size(), px + 6, py + 6, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, "ESC 关闭", px + pw - 52, py + 6, RadarGuiTheme.C_MUTED, false);
        int rowH = 12;
        int listY = py + 40;
        int vis = Math.max(4, (ph - 48) / rowH);
        int maxScroll = Math.max(0, pickerHits.size() - vis);
        pickerScroll = Mth.clamp(pickerScroll, 0, maxScroll);
        for (int i = 0; i < vis; i++) {
            int idx = pickerScroll + i;
            if (idx >= pickerHits.size()) break;
            int y = listY + i * rowH;
            boolean hover = mx >= px + 4 && mx < px + pw - 4 && my >= y && my < y + rowH;
            if (hover) g.fill(px + 4, y, px + pw - 4, y + rowH, 0x553CFF6A);
            String id = pickerHits.get(idx);
            boolean fav = false;
            for (String f : GalSoundCatalog.FAVORITES) {
                if (f.equals(id)) {
                    fav = true;
                    break;
                }
            }
            g.drawString(font, clip(id, 34), px + 8, y + 2, fav ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_TEXT, false);
        }
    }

    private int pickerHitIndex(double mx, double my) {
        int px = canvasX + 8;
        int py = canvasY + 8;
        int pw = Math.min(280, canvasW - 16);
        int ph = Math.min(220, canvasH - 16);
        int rowH = 12;
        int listY = py + 40;
        int vis = Math.max(4, (ph - 48) / rowH);
        if (mx < px + 4 || mx >= px + pw - 4) return -1;
        int i = (int) ((my - listY) / rowH);
        if (i < 0 || i >= vis) return -1;
        int idx = pickerScroll + i;
        return idx < pickerHits.size() ? idx : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        layoutCanvas();
        if (pickerOpen) {
            int hit = pickerHitIndex(mx, my);
            if (hit >= 0) {
                String id = pickerHits.get(hit);
                if (button == 1) playSound(id);
                else pickSound(id);
                return true;
            }
            int px = canvasX + 8;
            int py = canvasY + 8;
            int pw = Math.min(280, canvasW - 16);
            int ph = Math.min(220, canvasH - 16);
            if (mx < px || mx > px + pw || my < py || my > py + ph) {
                pickerOpen = false;
                if (boxSoundSearch != null) boxSoundSearch.visible = false;
                return true;
            }
            return super.mouseClicked(mx, my, button);
        }

        int listTop = canvasY;
        for (int i = 0; i < scripts.size(); i++) {
            int y = listTop + 16 + i * 15;
            if (mx >= left + 10 && mx <= left + 104 && my >= y && my < y + 14) {
                selectScript(i);
                return true;
            }
        }

        if (inCanvas(mx, my) && !boxFocused()) {
            setFocused(null);
            GalScript.GalNode hit = hitNode(mx, my);
            if (hit != null) {
                int port = hitPort(hit, mx, my);
                if (button == 1 && port >= -1) {
                    clearPort(hit, port);
                    return true;
                }
                if (button == 0 && port >= -1) {
                    linkFromId = hit.id;
                    linkFromPort = port;
                    status = "拉到目标节点松开 · 右键端口断开";
                    return true;
                }
                if (button == 0) {
                    if (keyHeld(GLFW.GLFW_KEY_C)) {
                        if (linkFromId == null) {
                            linkFromId = hit.id;
                            linkFromPort = -1;
                            status = "再点下一句节点";
                        } else {
                            bindLink(linkFromId, linkFromPort, hit.id);
                        }
                        return true;
                    }
                    if (keyHeld(GLFW.GLFW_KEY_X)) {
                        clearPort(hit, -1);
                        return true;
                    }
                    if (node() != hit) selectNodeId(hit.id);
                    dragId = hit.id;
                    return true;
                }
            }
            if (button == 0) {
                linkFromId = null;
                panning = true;
                panGrabMx = mx;
                panGrabMy = my;
                panGrabX = panX;
                panGrabY = panY;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (panning && button == 0) {
            panX = panGrabX - (int) (mx - panGrabMx);
            panY = panGrabY - (int) (my - panGrabMy);
            return true;
        }
        if (dragId != null && button == 0) {
            GalScript.GalNode n = byId(dragId);
            if (n != null) {
                n.x = (int) (mx - canvasX + panX - nodeW() / 2.0);
                n.y = (int) (my - canvasY + panY - 12);
                n.x = Mth.clamp(n.x, 0, 2400);
                n.y = Mth.clamp(n.y, 0, 1600);
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (linkFromId != null && button == 0) {
            GalScript.GalNode over = hitNode(mx, my);
            if (over != null && !over.id.equals(linkFromId)) {
                bindLink(linkFromId, linkFromPort, over.id);
            } else {
                linkFromId = null;
            }
        }
        dragId = null;
        panning = false;
        return super.mouseReleased(mx, my, button);
    }

    private boolean applyZoom(double mx, double my, double delta) {
        if (pickerOpen) {
            pickerScroll += delta > 0 ? -3 : 3;
            return true;
        }
        if (delta == 0) return false;
        layoutCanvas();
        if (!inCanvas(mx, my) && !(mx >= canvasX && my >= canvasY)) return false;
        double ax = inCanvas(mx, my) ? mx : canvasX + canvasW * 0.5;
        double ay = inCanvas(mx, my) ? my : canvasY + canvasH * 0.5;
        float old = zoom;
        float next = Mth.clamp(zoom * (delta > 0 ? 1.12f : 1f / 1.12f), ZOOM_MIN, ZOOM_MAX);
        if (Math.abs(next - zoom) < 0.001f) return true;
        zoom = next;
        double worldX = (ax - canvasX + panX) / old;
        double worldY = (ay - canvasY + panY) / old;
        panX = (int) Math.round(worldX * zoom - (ax - canvasX));
        panY = (int) Math.round(worldY * zoom - (ay - canvasY));
        status = "缩放 " + Math.round(zoom * 100) + "%";
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onWheel(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof GalEditorScreen ed)) return;
        double sx = mc.getWindow().getScreenWidth();
        double sy = mc.getWindow().getScreenHeight();
        if (sx <= 0 || sy <= 0) return;
        double mx = mc.mouseHandler.xpos() * (double) mc.getWindow().getGuiScaledWidth() / sx;
        double my = mc.mouseHandler.ypos() * (double) mc.getWindow().getGuiScaledHeight() / sy;
        if (ed.applyZoom(mx, my, event.getScrollDelta()) && event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (applyZoom(mx, my, delta)) return true;
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (pickerOpen && key == GLFW.GLFW_KEY_ESCAPE) {
            pickerOpen = false;
            if (boxSoundSearch != null) boxSoundSearch.visible = false;
            return true;
        }
        if (!boxFocused()) {
            if (key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD) {
                applyZoom(canvasX + canvasW / 2.0, canvasY + canvasH / 2.0, 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_MINUS || key == GLFW.GLFW_KEY_KP_SUBTRACT) {
                applyZoom(canvasX + canvasW / 2.0, canvasY + canvasH / 2.0, -1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_0 || key == GLFW.GLFW_KEY_KP_0) {
                zoom = 1f;
                panX = 0;
                panY = 0;
                status = "缩放 100%";
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
