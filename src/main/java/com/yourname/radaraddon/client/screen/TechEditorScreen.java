package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** OP 科技树编辑器：画布拖节点，按住 C 连前置。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class TechEditorScreen extends Screen {

    private static final int CELL = 52;
    private static final int NODE_W = 44;
    private static final int NODE_H = 36;
    private static final float ZOOM_MIN = 0.4f;
    private static final float ZOOM_MAX = 2.5f;

    private final List<TechCatalog.Node> nodes = new ArrayList<>();
    private TechCatalog.Node current;
    private int index;
    private int left, top, W, H;
    private int canvasX, canvasY, canvasW, canvasH;
    private int panX, panY;
    private float zoom = 1f;
    private String status = "滚轮缩放 · 拖空白平移 · 画布不限格 · C 连前置 · X 清前置";
    private int pick = 0;
    private static final int PICK_MAT0 = 0;
    private static final int PICK_PRODUCT = 4;

    private String dragId;
    private String linkFrom;
    private boolean panning;
    private double panGrabMx, panGrabMy;
    private int panGrabX, panGrabY;

    private EditBox boxId, boxName, boxBranch, boxPrereq, boxTime, boxCheque, boxRp, boxBlurb, boxMedia;

    public TechEditorScreen(String payload) {
        super(Component.literal("科技树编辑器"));
        parse(payload);
    }

    private void parse(String payload) {
        nodes.clear();
        String sel = "";
        try {
            JsonObject o = JsonParser.parseString(payload == null ? "{}" : payload).getAsJsonObject();
            sel = o.has("selected") ? o.get("selected").getAsString() : "";
            if (o.has("nodes") && o.get("nodes").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("nodes")) {
                    if (!e.isJsonObject()) continue;
                    TechCatalog.Node n = TechCatalog.nodeFromJson(e.getAsJsonObject());
                    if (n != null) nodes.add(n);
                }
            }
        } catch (Exception ignored) {
        }
        if (nodes.isEmpty()) {
            nodes.add(blank("draft", 0, 2));
        }
        index = 0;
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).id().equals(sel)) {
                index = i;
                break;
            }
        }
        current = nodes.get(index);
    }

    private static TechCatalog.Node blank(String id, int col, int row) {
        return new TechCatalog.Node(id, "新科技", "radar", List.of(), 10, 6, 300, 0,
                TechCatalog.QuestKind.NONE, "craft_" + id, "", "简介", "", List.of(), col, row, false);
    }

    private int[] emptyCell() {
        HashSet<Long> used = new HashSet<>();
        for (TechCatalog.Node n : nodes) {
            used.add((((long) n.col()) << 32) ^ (n.row() & 0xffffffffL));
        }
        int row = current != null ? current.row() : 0;
        row = TechCatalog.clampCoord(row);
        for (int col = 0; col <= TechCatalog.LAYOUT_COORD_MAX; col++) {
            long k = (((long) col) << 32) ^ (row & 0xffffffffL);
            if (!used.contains(k)) return new int[]{col, row};
        }
        return new int[]{0, TechCatalog.clampCoord(row + 1)};
    }

    private void layoutCanvas() {
        canvasX = left + 8;
        canvasY = top + RadarGuiTheme.HEADER_H + 18;
        canvasW = Math.max(80, W - 230);
        canvasH = Math.max(40, H - 116 - (canvasY - top));
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.96f, 640, 360);
        W = wh[0];
        H = wh[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        layoutCanvas();
        clearWidgets();
        int insp = left + W - 206;
        int fy = top + RadarGuiTheme.HEADER_H + 16;
        boxId = field(insp, fy, 88, 16, 24, current.id());
        boxName = field(insp + 92, fy, 102, 16, 24, current.name());
        fy += 28;
        boxBranch = field(insp, fy, 70, 16, 12, current.branch());
        boxPrereq = field(insp + 74, fy, 120, 16, 48, String.join(",", current.prereqs()));
        fy += 28;
        boxTime = field(insp, fy, 62, 16, 8, Integer.toString(current.timeNeed()));
        boxCheque = field(insp + 66, fy, 50, 16, 6, Integer.toString(current.chequeNeed()));
        boxRp = field(insp + 120, fy, 50, 16, 6, Integer.toString(current.rpNeed()));
        fy += 28;
        boxBlurb = field(insp, fy, 194, 16, 240, current.blurb());
        fy += 28;
        boxMedia = field(insp, fy, 194, 16, 80, current.media());
        int by = top + H - 22;
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 8, by, 52, 16, Component.literal("新科技"), b -> newNode()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 64, by, 52, 16, Component.literal("工厂"), b -> {
            String id = current == null ? "" : current.id();
            RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_OPEN, id, "", "factory"));
        }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 120, by, 44, 16, Component.literal("导出"),
                b -> RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_OPEN, "", "", "pack_export"))));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + W - 168, by, 52, 16, Component.literal("保存"), b -> save()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 112, by, 52, 16, Component.literal("删除"), b -> delete()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 56, by, 44, 16, Component.literal("关闭"), b -> onClose()));
    }

    private EditBox field(int x, int y, int w, int h, int max, String val) {
        EditBox box = new EditBox(font, x, y, w, h, Component.empty());
        box.setMaxLength(max);
        box.setValue(val == null ? "" : val);
        addRenderableWidget(box);
        return box;
    }

    private void flush() {
        if (current == null) return;
        String id = TechCatalog.sanitizeId(boxId.getValue());
        if (id.isEmpty()) id = current.id();
        List<String> pre = new ArrayList<>();
        String rawPre = boxPrereq.getValue() == null ? "" : boxPrereq.getValue();
        for (String part : rawPre.split("[,\\s]+")) {
            String p = TechCatalog.sanitizeId(part);
            if (!p.isEmpty() && !p.equals(id) && !pre.contains(p)) pre.add(p);
        }
        int time = parse(boxTime.getValue(), current.timeNeed());
        int cheque = parse(boxCheque.getValue(), current.chequeNeed());
        int rp = parse(boxRp.getValue(), current.rpNeed());
        current = new TechCatalog.Node(id, boxName.getValue().trim(), boxBranch.getValue().trim(),
                pre, cheque, rp, time, current.questNeed(), current.quest(),
                current.unlockRecipe(), current.iconId(), boxBlurb.getValue(), boxMedia.getValue().trim(),
                current.extraMats(), current.col(), current.row(), TechCatalog.isBuiltin(id));
        nodes.set(index, current);
    }

    private static int parse(String s, int d) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return d;
        }
    }

    private void select(int i) {
        flush();
        index = Math.max(0, Math.min(i, nodes.size() - 1));
        current = nodes.get(index);
        init();
    }

    private void selectId(String id) {
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).id().equals(id)) {
                select(i);
                return;
            }
        }
    }

    private void newNode() {
        flush();
        String id = "tech" + (nodes.size() + 1);
        int[] slot = emptyCell();
        TechCatalog.Node n = blank(id, slot[0], slot[1]);
        nodes.add(n);
        index = nodes.size() - 1;
        current = n;
        status = "新科技 · 拖到画布上，改 id 后保存";
        init();
    }

    private void save() {
        flush();
        pushNode(current);
        status = "已保存 " + current.id();
    }

    private void pushNode(TechCatalog.Node n) {
        if (n == null) return;
        JsonObject o = TechCatalog.nodeJson(n);
        String json = o.toString();
        if (json.length() > 8000) {
            status = "太长";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_SAVE, n.id(), json, ""));
    }

    private void delete() {
        flush();
        String id = current == null ? "" : current.id();
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_DELETE, id, "", ""));
        nodes.removeIf(n -> n.id().equals(id));
        if (nodes.isEmpty()) {
            int[] slot = emptyCell();
            nodes.add(blank("draft", slot[0], slot[1]));
        }
        index = Math.min(index, nodes.size() - 1);
        current = nodes.get(index);
        status = "已删除 " + id;
        init();
    }

    private boolean boxFocused() {
        return (boxId != null && boxId.isFocused())
                || (boxName != null && boxName.isFocused())
                || (boxBranch != null && boxBranch.isFocused())
                || (boxPrereq != null && boxPrereq.isFocused())
                || (boxTime != null && boxTime.isFocused())
                || (boxCheque != null && boxCheque.isFocused())
                || (boxRp != null && boxRp.isFocused())
                || (boxBlurb != null && boxBlurb.isFocused())
                || (boxMedia != null && boxMedia.isFocused());
    }

    private boolean keyHeld(int key) {
        if (minecraft == null) return false;
        return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key);
    }

    private int cell() {
        return Math.max(18, Math.round(CELL * zoom));
    }

    private int nodeW() {
        return Math.max(12, Math.round(NODE_W * zoom));
    }

    private int nodeH() {
        return Math.max(10, Math.round(NODE_H * zoom));
    }

    private int[] nodePx(TechCatalog.Node n) {
        int c = cell();
        int x = canvasX + n.col() * c - panX;
        int y = canvasY + n.row() * c - panY;
        return new int[]{x, y, nodeW(), nodeH()};
    }

    private TechCatalog.Node hitCanvasNode(double mx, double my) {
        for (int i = nodes.size() - 1; i >= 0; i--) {
            TechCatalog.Node n = nodes.get(i);
            int[] b = nodePx(n);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3] + Math.max(6, (int) (10 * zoom))) return n;
        }
        return null;
    }

    private boolean inCanvas(double mx, double my) {
        return mx >= canvasX && mx < canvasX + canvasW && my >= canvasY && my < canvasY + canvasH;
    }

    private boolean reaches(String from, String target) {
        if (from == null || target == null) return false;
        Set<String> seen = new HashSet<>();
        List<String> stack = new ArrayList<>();
        stack.add(from);
        while (!stack.isEmpty()) {
            String id = stack.remove(stack.size() - 1);
            if (!seen.add(id)) continue;
            if (id.equals(target)) return true;
            TechCatalog.Node n = nodeById(id);
            if (n == null) continue;
            stack.addAll(n.prereqs());
        }
        return false;
    }

    private TechCatalog.Node nodeById(String id) {
        for (TechCatalog.Node n : nodes) {
            if (n.id().equals(id)) return n;
        }
        return null;
    }

    private void replaceNode(TechCatalog.Node n) {
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).id().equals(n.id())) {
                nodes.set(i, n);
                if (i == index) current = n;
                return;
            }
        }
    }

    private void bindPrereq(String fromId, String toId) {
        if (fromId == null || toId == null || fromId.equals(toId)) return;
        if (reaches(fromId, toId)) {
            status = "会成环：" + fromId + " 已经依赖 " + toId;
            linkFrom = null;
            return;
        }
        TechCatalog.Node to = nodeById(toId);
        if (to == null) return;
        List<String> pre = new ArrayList<>(to.prereqs());
        if (pre.contains(fromId)) {
            status = "已是前置 " + fromId + " → " + to.name();
            linkFrom = null;
            return;
        }
        pre.add(fromId);
        TechCatalog.Node next = TechCatalog.withPrereqs(to, pre);
        replaceNode(next);
        pushNode(next);
        if (current != null && current.id().equals(toId)) {
            boxPrereq.setValue(String.join(",", pre));
        }
        status = "前置 " + fromId + " → " + next.name() + "（先研 " + fromId + "）";
        linkFrom = null;
    }

    private void clearPrereqs(String id) {
        TechCatalog.Node n = nodeById(id);
        if (n == null) return;
        TechCatalog.Node next = TechCatalog.withPrereqs(n, List.of());
        replaceNode(next);
        pushNode(next);
        if (current != null && current.id().equals(id)) boxPrereq.setValue("");
        status = "已清空「" + next.name() + "」前置";
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        layoutCanvas();
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        g.drawString(font, "科技树编辑器", left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, clip(status, 42), left + 110, top + 6, RadarGuiTheme.C_MUTED, false);

        RadarGuiTheme.drawInsetPanel(g, canvasX, canvasY, canvasW, canvasH);
        RadarGuiTheme.drawTnoGrid(g, canvasX + 1, canvasY + 1, canvasW - 2, canvasH - 2, panX, panY);
        g.enableScissor(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);
        for (TechCatalog.Node n : nodes) {
            for (String pre : n.prereqs()) {
                TechCatalog.Node from = nodeById(pre);
                if (from == null) continue;
                int[] a = nodePx(from);
                int[] b = nodePx(n);
                RadarGuiTheme.drawOrthoLink(g,
                        a[0] + a[2] / 2, a[1] + a[3] / 2,
                        b[0] + b[2] / 2, b[1] + b[3] / 2, RadarGuiTheme.C_TNO);
            }
        }
        if (linkFrom != null) {
            TechCatalog.Node from = nodeById(linkFrom);
            if (from != null) {
                int[] a = nodePx(from);
                RadarGuiTheme.drawOrthoLink(g, a[0] + a[2] / 2, a[1] + a[3] / 2, mx, my, RadarGuiTheme.C_AMBER);
            }
        }
        for (TechCatalog.Node n : nodes) {
            int[] b = nodePx(n);
            boolean sel = current != null && n.id().equals(current.id());
            boolean linkSel = linkFrom != null && n.id().equals(linkFrom);
            RadarGuiTheme.drawTnoNode(g, b[0], b[1], b[2], b[3], sel || linkSel, false, false, false, 0f);
            int icon = Math.max(8, (int) (16 * zoom));
            blitIcon(g, n.iconId(), b[0] + b[2] / 2 - icon / 2, b[1] + Math.max(2, (int) (4 * zoom)), zoom);
            g.drawString(font, clip(n.name(), zoom < 0.7f ? 4 : 8), b[0], b[1] + b[3] + 1,
                    sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
        }
        g.disableScissor();

        int insp = left + W - 206;
        int listTop = top + RadarGuiTheme.HEADER_H + 6;
        RadarGuiTheme.drawInsetPanel(g, insp - 4, listTop, 210, canvasH + (canvasY - listTop));
        g.drawString(font, "id / 名称", insp, listTop + 2, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "轨 / 前置(逗号)", insp, listTop + 30, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "秒 / 券 / 点", insp, listTop + 58, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "简介", insp, listTop + 86, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "演示视频 id", insp, listTop + 114, RadarGuiTheme.C_MUTED, false);

        int slotY = canvasY + canvasH - 58;
        g.drawString(font, "材料", insp, slotY - 12, RadarGuiTheme.C_MUTED, false);
        for (int i = 0; i < TechCatalog.MAX_MAT_SLOTS; i++) {
            drawItemSlot(g, insp + i * 22, slotY, matStack(i), pick == i);
        }
        g.drawString(font, "产品", insp + 96, slotY - 12, RadarGuiTheme.C_MUTED, false);
        drawItemSlot(g, insp + 96, slotY, productStack(), pick == PICK_PRODUCT);
        RadarGuiTheme.drawTnoVideoSlot(g, font, insp, slotY + 22, 194, 32, current.media());

        drawInventory(g, mx, my);
        super.render(g, mx, my, pt);
    }

    private void blitIcon(GuiGraphics g, String itemId, int x, int y, float scale) {
        if (itemId == null || itemId.isBlank()) return;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 150);
        g.pose().scale(scale, scale, scale);
        g.renderItem(new ItemStack(item), 0, 0);
        g.pose().popPose();
    }

    private ItemStack matStack(int i) {
        if (i < 0 || i >= current.extraMats().size()) return ItemStack.EMPTY;
        TechCatalog.Cost c = current.extraMats().get(i);
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(c.itemId()));
        return item == null ? ItemStack.EMPTY : new ItemStack(item, c.count());
    }

    private ItemStack productStack() {
        if (current.iconId() == null || current.iconId().isBlank()) return ItemStack.EMPTY;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(current.iconId()));
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    private void drawItemSlot(GuiGraphics g, int x, int y, ItemStack st, boolean sel) {
        g.fill(x, y, x + 18, y + 18, sel ? 0xFF1A4020 : 0xFF081208);
        RadarGuiTheme.drawBorder(g, x, y, 18, 18, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_BORDER);
        if (!st.isEmpty()) {
            g.renderItem(st, x + 1, y + 1);
            g.renderItemDecorations(font, st, x + 1, y + 1);
        }
    }

    private void drawInventory(GuiGraphics g, int mx, int my) {
        Inventory inv = minecraft == null || minecraft.player == null ? null : minecraft.player.getInventory();
        int ox = left + 8;
        int oy = top + H - 88;
        g.drawString(font, "背包：点选填入右侧格子", ox, oy - 10, RadarGuiTheme.C_MUTED, false);
        if (inv == null) return;
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int slot = row == 3 ? col : 9 + row * 9 + col;
                int x = ox + col * 18;
                int y = oy + (row == 3 ? 3 * 18 + 4 : row * 18);
                ItemStack st = inv.getItem(slot);
                boolean hover = mx >= x && mx < x + 18 && my >= y && my < y + 18;
                g.fill(x, y, x + 18, y + 18, hover ? 0xFF142820 : 0xFF081208);
                RadarGuiTheme.drawBorder(g, x, y, 18, 18, RadarGuiTheme.C_BORDER);
                if (!st.isEmpty()) {
                    g.renderItem(st, x + 1, y + 1);
                    g.renderItemDecorations(font, st, x + 1, y + 1);
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        layoutCanvas();
        int insp = left + W - 206;
        int slotY = canvasY + canvasH - 58;
        for (int i = 0; i < TechCatalog.MAX_MAT_SLOTS; i++) {
            int x = insp + i * 22;
            if (mx >= x && mx < x + 18 && my >= slotY && my < slotY + 18) {
                if (button == 1) clearMat(i);
                else {
                    pick = i;
                    status = "材料格 " + (i + 1) + " · 点背包填入，右键清空";
                }
                return true;
            }
        }
        int px = insp + 96;
        if (mx >= px && mx < px + 18 && my >= slotY && my < slotY + 18) {
            if (button == 1) setProduct(ItemStack.EMPTY);
            else {
                pick = PICK_PRODUCT;
                status = "产品格 · 点背包填入，右键清空";
            }
            return true;
        }
        if (clickInventory(mx, my)) return true;

        if (inCanvas(mx, my) && button == 0) {
            setFocused(null);
            TechCatalog.Node hit = hitCanvasNode(mx, my);
            boolean c = !boxFocused() && keyHeld(GLFW.GLFW_KEY_C);
            boolean x = !boxFocused() && keyHeld(GLFW.GLFW_KEY_X);
            if (hit != null && c) {
                if (linkFrom == null) {
                    linkFrom = hit.id();
                    status = "已选前置「" + hit.name() + "」· 再点要解锁的节点";
                } else {
                    bindPrereq(linkFrom, hit.id());
                }
                return true;
            }
            if (hit != null && x) {
                clearPrereqs(hit.id());
                return true;
            }
            if (hit != null) {
                if (current == null || !hit.id().equals(current.id())) selectId(hit.id());
                dragId = hit.id();
                return true;
            }
            linkFrom = null;
            panning = true;
            panGrabMx = mx;
            panGrabMy = my;
            panGrabX = panX;
            panGrabY = panY;
            return true;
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
            int col = TechCatalog.clampCoord((int) Math.floor((mx - canvasX + panX) / (double) cell()));
            int row = TechCatalog.clampCoord((int) Math.floor((my - canvasY + panY) / (double) cell()));
            TechCatalog.Node n = nodeById(dragId);
            if (n != null && (n.col() != col || n.row() != row)) {
                TechCatalog.Node next = TechCatalog.withLayout(n, col, row);
                replaceNode(next);
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragId != null) {
            TechCatalog.Node n = nodeById(dragId);
            if (n != null) pushNode(n);
            dragId = null;
        }
        panning = false;
        return super.mouseReleased(mx, my, button);
    }

    private boolean applyZoom(double mx, double my, double delta) {
        if (delta == 0) return false;
        layoutCanvas();
        double ax = inCanvas(mx, my) ? mx : canvasX + canvasW * 0.5;
        double ay = inCanvas(mx, my) ? my : canvasY + canvasH * 0.5;
        int oldCell = cell();
        float next = Mth.clamp(zoom * (delta > 0 ? 1.12f : 1f / 1.12f), ZOOM_MIN, ZOOM_MAX);
        if (Math.abs(next - zoom) < 0.001f) return true;
        zoom = next;
        int newCell = cell();
        double worldX = (ax - canvasX + panX) / (double) oldCell;
        double worldY = (ay - canvasY + panY) / (double) oldCell;
        panX = (int) Math.round(worldX * newCell - (ax - canvasX));
        panY = (int) Math.round(worldY * newCell - (ay - canvasY));
        status = "缩放 " + Math.round(zoom * 100) + "%  ·  滚轮 / +/- ，0 复位";
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onWheel(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TechEditorScreen ed)) return;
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

    private boolean clickInventory(double mx, double my) {
        Inventory inv = minecraft == null || minecraft.player == null ? null : minecraft.player.getInventory();
        if (inv == null) return false;
        int ox = left + 8;
        int oy = top + H - 88;
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int slot = row == 3 ? col : 9 + row * 9 + col;
                int x = ox + col * 18;
                int y = oy + (row == 3 ? 3 * 18 + 4 : row * 18);
                if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
                    ItemStack st = inv.getItem(slot);
                    if (st.isEmpty()) return true;
                    if (pick == PICK_PRODUCT) setProduct(st);
                    else putMat(pick, st);
                    return true;
                }
            }
        }
        return false;
    }

    private void putMat(int slot, ItemStack st) {
        flush();
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
        if (key == null) return;
        List<TechCatalog.Cost> mats = new ArrayList<>(current.extraMats());
        TechCatalog.Cost cost = new TechCatalog.Cost(key.toString(), Math.max(1, Math.min(64, st.getCount())));
        if (slot < mats.size()) mats.set(slot, cost);
        else {
            while (mats.size() < slot && mats.size() < TechCatalog.MAX_MAT_SLOTS) {
                mats.add(new TechCatalog.Cost("minecraft:air", 1));
            }
            if (mats.size() < TechCatalog.MAX_MAT_SLOTS) mats.add(cost);
            else if (slot < mats.size()) mats.set(slot, cost);
        }
        mats.removeIf(c -> c.itemId() == null || c.itemId().isBlank() || "minecraft:air".equals(c.itemId()));
        current = TechCatalog.withMats(current, mats);
        nodes.set(index, current);
        status = "材料 " + st.getHoverName().getString() + "×" + cost.count();
        init();
    }

    private void clearMat(int slot) {
        flush();
        List<TechCatalog.Cost> mats = new ArrayList<>(current.extraMats());
        if (slot >= 0 && slot < mats.size()) mats.remove(slot);
        current = TechCatalog.withMats(current, mats);
        nodes.set(index, current);
        init();
    }

    private void setProduct(ItemStack st) {
        flush();
        if (st == null || st.isEmpty()) {
            current = TechCatalog.withProduct(current, "", current.unlockRecipe());
        } else {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
            if (key == null) return;
            String rec = current.unlockRecipe() == null || current.unlockRecipe().isBlank()
                    ? "craft_" + current.id() : current.unlockRecipe();
            current = TechCatalog.withProduct(current, key.toString(), rec);
            status = "产品 " + st.getHoverName().getString();
        }
        nodes.set(index, current);
        init();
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
