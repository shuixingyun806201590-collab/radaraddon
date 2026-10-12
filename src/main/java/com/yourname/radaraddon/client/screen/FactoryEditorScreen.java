package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** OP 工厂配方：材料格 + 制造秒数。顶层 Screen，无内部类。 */
public class FactoryEditorScreen extends Screen {

    private final List<TechCatalog.Recipe> all = new ArrayList<>();
    private final List<String> techIds = new ArrayList<>();
    private final List<String> techNames = new ArrayList<>();
    private TechCatalog.Recipe current;
    private String techFilter = "";
    private int recIndex;
    private int techScroll;
    private int recScroll;
    private int pick;
    private String status = "点背包填材料 · 右键清空格 · 工时可写秒或 20h / 2d";

    private int left, top, W, H;
    private EditBox boxName, boxSec, boxCount;

    public FactoryEditorScreen(String payload) {
        super(Component.literal("工厂配方编辑器"));
        parse(payload);
    }

    private void parse(String payload) {
        all.clear();
        techIds.clear();
        techNames.clear();
        String sel = "";
        try {
            JsonObject o = JsonParser.parseString(payload == null ? "{}" : payload).getAsJsonObject();
            sel = o.has("selected") ? o.get("selected").getAsString() : "";
            techFilter = o.has("tech") ? o.get("tech").getAsString() : "";
            if (o.has("techs") && o.get("techs").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("techs")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject t = e.getAsJsonObject();
                    String id = t.has("id") ? t.get("id").getAsString() : "";
                    if (id == null || id.isBlank()) continue;
                    techIds.add(id);
                    techNames.add(t.has("name") ? t.get("name").getAsString() : id);
                }
            }
            if (o.has("recipes") && o.get("recipes").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("recipes")) {
                    if (!e.isJsonObject()) continue;
                    TechCatalog.Recipe r = TechCatalog.recipeFromJson(e.getAsJsonObject());
                    if (r != null) all.add(r);
                }
            }
        } catch (Exception ignored) {
        }
        List<TechCatalog.Recipe> vis = visible();
        recIndex = 0;
        for (int i = 0; i < vis.size(); i++) {
            if (vis.get(i).id().equals(sel)) {
                recIndex = i;
                break;
            }
        }
        if (techFilter.isBlank() && !vis.isEmpty()) techFilter = vis.get(recIndex).techId();
        current = vis.isEmpty() ? null : vis.get(Math.min(recIndex, vis.size() - 1));
    }

    private List<TechCatalog.Recipe> visible() {
        if (techFilter == null || techFilter.isBlank()) return all;
        List<TechCatalog.Recipe> out = new ArrayList<>();
        for (TechCatalog.Recipe r : all) {
            if (techFilter.equals(r.techId())) out.add(r);
        }
        return out;
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.94f, 620, 340);
        W = wh[0];
        H = wh[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();
        int insp = left + W - 210;
        int fy = top + RadarGuiTheme.HEADER_H + 18;
        boxName = field(insp, fy, 194, 16, 24, current == null ? "" : current.name());
        fy += 28;
        boxSec = field(insp, fy, 90, 16, 16, current == null ? "30" : Integer.toString(current.seconds()));
        boxCount = field(insp + 98, fy, 96, 16, 3, current == null ? "1" : Integer.toString(current.outputCount()));
        int by = top + H - 22;
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 8, by, 52, 16, Component.literal("科技树"),
                b -> RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_OPEN, "", "", ""))));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 64, by, 52, 16, Component.literal("新配方"),
                b -> newRecipe()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + 120, by, 44, 16, Component.literal("导出"),
                b -> RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_OPEN, "", "", "pack_export"))));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + W - 176, by, 52, 16, Component.literal("保存"), b -> save()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 116, by, 52, 16, Component.literal("删除"), b -> deleteRecipe()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 56, by, 44, 16, Component.literal("关闭"), b -> onClose()));
    }

    private int[] geom() {
        int listX = left + 8;
        int listY = top + RadarGuiTheme.HEADER_H + 8;
        int techW = 100;
        int recW = W - 230 - techW - 16;
        int listH = H - 118 - (listY - top);
        int insp = left + W - 210;
        int slotY = top + RadarGuiTheme.HEADER_H + 76;
        return new int[]{listX, listY, techW, recW, listH, insp, slotY};
    }

    private EditBox field(int x, int y, int w, int h, int max, String val) {
        EditBox box = new EditBox(font, x, y, w, h, Component.empty());
        box.setMaxLength(max);
        box.setValue(val == null ? "" : val);
        addRenderableWidget(box);
        return box;
    }

    private void selectTech(String id) {
        flush();
        techFilter = id == null ? "" : id;
        recIndex = 0;
        recScroll = 0;
        List<TechCatalog.Recipe> vis = visible();
        current = vis.isEmpty() ? null : vis.get(0);
        init();
    }

    private void selectRec(int i) {
        flush();
        List<TechCatalog.Recipe> vis = visible();
        if (vis.isEmpty()) return;
        recIndex = Math.max(0, Math.min(i, vis.size() - 1));
        current = vis.get(recIndex);
        init();
    }

    private void flush() {
        if (current == null) return;
        int sec = TechCatalog.parseDuration(boxSec.getValue(), current.seconds());
        int n = parse(boxCount.getValue(), current.outputCount());
        String name = boxName.getValue() == null ? current.name() : boxName.getValue().trim();
        TechCatalog.Recipe next = new TechCatalog.Recipe(current.id(), name, current.techId(),
                current.inputs(), current.outputId(), n, sec);
        replace(next);
        current = next;
    }

    private void replace(TechCatalog.Recipe r) {
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(r.id())) {
                all.set(i, r);
                return;
            }
        }
        all.add(r);
    }

    private void save() {
        flush();
        if (current == null) {
            status = "没有配方";
            return;
        }
        JsonObject o = TechCatalog.recipeJson(current);
        o.addProperty("kind", "recipe");
        String json = o.toString();
        if (json.length() > 8000) {
            status = "太长";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_SAVE, current.id(), json, ""));
        status = "已保存 " + current.id() + "  " + TechCatalog.formatSec(current.seconds());
    }

    private void newRecipe() {
        flush();
        String tech = techFilter == null || techFilter.isBlank()
                ? (techIds.isEmpty() ? "" : techIds.get(0))
                : techFilter;
        if (tech.isBlank()) {
            status = "先点左侧科技";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_OPEN, tech, "", "factory_new"));
        status = "正在新建…";
    }

    private void deleteRecipe() {
        if (current == null) {
            status = "没有配方";
            return;
        }
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.TECH_DELETE, current.id(), "", "recipe"));
        status = "正在删除 " + current.id();
    }

    private static int parse(String s, int d) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return d;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        g.drawString(font, "FACTORY  //  RECIPE", left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, clip(status, 36), left + 148, top + 6, RadarGuiTheme.C_MUTED, false);

        int[] geo = geom();
        int listX = geo[0];
        int listY = geo[1];
        int techW = geo[2];
        int recW = geo[3];
        int listH = geo[4];
        int insp = geo[5];
        int slotY = geo[6];
        RadarGuiTheme.drawInsetPanel(g, listX, listY, techW, listH);
        RadarGuiTheme.drawInsetPanel(g, listX + techW + 6, listY, recW, listH);

        int rowH = 14;
        int visT = Math.max(1, (listH - 6) / rowH);
        techScroll = Math.max(0, Math.min(techScroll, Math.max(0, techIds.size() - visT)));
        for (int i = 0; i < visT && i + techScroll < techIds.size(); i++) {
            int idx = i + techScroll;
            int y = listY + 4 + i * rowH;
            boolean sel = techIds.get(idx).equals(techFilter);
            if (sel) g.fill(listX + 2, y - 1, listX + techW - 2, y + 12, 0x5530A050);
            g.drawString(font, clip(techNames.get(idx), 9), listX + 4, y, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
        }

        List<TechCatalog.Recipe> vis = visible();
        recIndex = vis.isEmpty() ? 0 : Math.min(recIndex, vis.size() - 1);
        int recRow = 36;
        int visR = Math.max(1, (listH - 6) / recRow);
        recScroll = Math.max(0, Math.min(recScroll, Math.max(0, vis.size() - visR)));
        int rx = listX + techW + 6;
        for (int i = 0; i < visR && i + recScroll < vis.size(); i++) {
            int idx = i + recScroll;
            TechCatalog.Recipe r = vis.get(idx);
            int y = listY + 4 + i * recRow;
            boolean sel = current != null && r.id().equals(current.id());
            RadarGuiTheme.drawFactoryCard(g, rx + 4, y, recW - 8, recRow - 3, sel, false);
            RadarGuiTheme.drawItemWell(g, rx + 8, y + 8, 18, sel);
            blitItem(g, r.outputId(), rx + 9, y + 9, 1.0f);
            g.drawString(font, clip(r.name(), 12), rx + 30, y + 4, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
            String time = TechCatalog.formatSecShort(r.seconds());
            g.drawString(font, time, rx + recW - 8 - font.width(time), y + 4, RadarGuiTheme.C_AMBER, false);
            int ix = rx + 30;
            for (TechCatalog.Cost c : r.inputs()) {
                RadarGuiTheme.drawItemWell(g, ix, y + 16, 14, false);
                blitItem(g, c.itemId(), ix + 1, y + 17, 0.75f);
                g.drawString(font, "×" + c.count(), ix + 14, y + 20, RadarGuiTheme.C_MUTED, false);
                ix += 34;
                if (ix > rx + recW - 40) break;
            }
        }

        int fy = top + RadarGuiTheme.HEADER_H + 6;
        RadarGuiTheme.drawInsetPanel(g, insp - 4, fy, 208, listH + 12);
        g.drawString(font, "名称", insp, fy + 2, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "工时 / 产出数量", insp, fy + 30, RadarGuiTheme.C_MUTED, false);
        int hintSec = TechCatalog.parseDuration(boxSec == null ? "" : boxSec.getValue(),
                current == null ? 30 : current.seconds());
        String hint = TechCatalog.formatSec(hintSec);
        int hx = insp + 200 - font.width(hint);
        if (hx < insp + 108) hx = insp + 108;
        g.drawString(font, hint, hx, fy + 30, RadarGuiTheme.C_AMBER, false);
        g.drawString(font, "消耗 → 时间 → 产品", insp, slotY - 12, RadarGuiTheme.C_MUTED, false);
        for (int i = 0; i < TechCatalog.MAX_MAT_SLOTS; i++) {
            drawSlot(g, insp + i * 22, slotY, matStack(i), pick == i);
        }
        RadarGuiTheme.drawCraftArrow(g, font, insp + 90, slotY - 1, 48, 20,
                current == null ? "—" : TechCatalog.formatSecShort(current.seconds()), true);
        drawSlot(g, insp + 144, slotY, productStack(), pick == TechCatalog.MAX_MAT_SLOTS);
        if (current != null) {
            g.drawString(font, "id " + current.id(), insp, slotY + 24, RadarGuiTheme.C_MUTED, false);
            g.drawString(font, "科技 " + current.techId(), insp, slotY + 36, RadarGuiTheme.C_MUTED, false);
        }

        drawInventory(g, mx, my);
        super.render(g, mx, my, pt);
    }

    private ItemStack matStack(int i) {
        if (current == null || i < 0 || i >= current.inputs().size()) return ItemStack.EMPTY;
        TechCatalog.Cost c = current.inputs().get(i);
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(c.itemId()));
        return item == null ? ItemStack.EMPTY : new ItemStack(item, c.count());
    }

    private ItemStack productStack() {
        if (current == null || current.outputId() == null || current.outputId().isBlank()) return ItemStack.EMPTY;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(current.outputId()));
        return item == null ? ItemStack.EMPTY : new ItemStack(item, Math.max(1, current.outputCount()));
    }

    private void drawSlot(GuiGraphics g, int x, int y, ItemStack st, boolean sel) {
        g.fill(x, y, x + 18, y + 18, sel ? 0xFF1A4020 : 0xFF081208);
        RadarGuiTheme.drawBorder(g, x, y, 18, 18, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_BORDER);
        if (!st.isEmpty()) {
            g.renderItem(st, x + 1, y + 1);
            g.renderItemDecorations(font, st, x + 1, y + 1);
        }
    }

    private void blitItem(GuiGraphics g, String itemId, int x, int y, float scale) {
        if (itemId == null || itemId.isBlank()) return;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 150);
        g.pose().scale(scale, scale, scale);
        g.renderItem(new ItemStack(item), 0, 0);
        g.pose().popPose();
    }

    private void drawInventory(GuiGraphics g, int mx, int my) {
        Inventory inv = minecraft == null || minecraft.player == null ? null : minecraft.player.getInventory();
        int ox = left + 8;
        int oy = top + H - 88;
        g.drawString(font, "背包：点选填入材料/产品", ox, oy - 10, RadarGuiTheme.C_MUTED, false);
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
        int[] geo = geom();
        int listX = geo[0];
        int listY = geo[1];
        int techW = geo[2];
        int recW = geo[3];
        int listH = geo[4];
        int insp = geo[5];
        int slotY = geo[6];
        int rowH = 14;
        int visT = Math.max(1, (listH - 6) / rowH);
        if (mx >= listX && mx < listX + techW && my >= listY && my < listY + listH) {
            int i = (int) ((my - listY - 4) / rowH);
            int idx = i + techScroll;
            if (idx >= 0 && idx < techIds.size() && i >= 0 && i < visT) {
                selectTech(techIds.get(idx));
                return true;
            }
        }
        int recRow = 36;
        int visR = Math.max(1, (listH - 6) / recRow);
        int rx = listX + techW + 6;
        if (mx >= rx && mx < rx + recW && my >= listY && my < listY + listH) {
            int i = (int) ((my - listY - 4) / recRow);
            List<TechCatalog.Recipe> vis = visible();
            int idx = i + recScroll;
            if (idx >= 0 && idx < vis.size() && i >= 0 && i < visR) {
                selectRec(idx);
                return true;
            }
        }
        for (int i = 0; i < TechCatalog.MAX_MAT_SLOTS; i++) {
            int x = insp + i * 22;
            if (mx >= x && mx < x + 18 && my >= slotY && my < slotY + 18) {
                if (button == 1) clearMat(i);
                else {
                    pick = i;
                    status = "材料格 " + (i + 1) + " · 点背包填入";
                }
                return true;
            }
        }
        int px = insp + 144;
        if (mx >= px && mx < px + 18 && my >= slotY && my < slotY + 18) {
            if (button == 1) setProduct(ItemStack.EMPTY);
            else {
                pick = TechCatalog.MAX_MAT_SLOTS;
                status = "产品格 · 点背包填入";
            }
            return true;
        }
        if (clickInventory(mx, my)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int[] geo = geom();
        int listX = geo[0];
        int listY = geo[1];
        int techW = geo[2];
        int listH = geo[4];
        if (mx >= listX && mx < listX + techW && my >= listY && my < listY + listH) {
            techScroll -= (int) Math.signum(delta);
            techScroll = Math.max(0, techScroll);
            return true;
        }
        recScroll -= (int) Math.signum(delta);
        recScroll = Math.max(0, recScroll);
        return true;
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
                    if (pick == TechCatalog.MAX_MAT_SLOTS) setProduct(st);
                    else putMat(pick, st);
                    return true;
                }
            }
        }
        return false;
    }

    private void putMat(int i, ItemStack st) {
        if (current == null || st == null || st.isEmpty()) return;
        Item item = st.getItem();
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) return;
        List<TechCatalog.Cost> ins = new ArrayList<>(current.inputs());
        while (ins.size() <= i && ins.size() < TechCatalog.MAX_MAT_SLOTS) {
            ins.add(new TechCatalog.Cost("minecraft:air", 1));
        }
        if (i >= TechCatalog.MAX_MAT_SLOTS) return;
        if (i < ins.size()) ins.set(i, new TechCatalog.Cost(key.toString(), Math.max(1, Math.min(64, st.getCount()))));
        else ins.add(new TechCatalog.Cost(key.toString(), Math.max(1, Math.min(64, st.getCount()))));
        ins.removeIf(c -> c == null || c.itemId() == null || c.itemId().isBlank() || "minecraft:air".equals(c.itemId()));
        TechCatalog.Recipe next = TechCatalog.withRecipeInputs(current, ins);
        replace(next);
        current = next;
        status = "材料已填";
    }

    private void clearMat(int i) {
        if (current == null) return;
        List<TechCatalog.Cost> ins = new ArrayList<>(current.inputs());
        if (i >= 0 && i < ins.size()) ins.remove(i);
        TechCatalog.Recipe next = TechCatalog.withRecipeInputs(current, ins);
        replace(next);
        current = next;
        status = "已清空材料格";
    }

    private void setProduct(ItemStack st) {
        if (current == null) return;
        String out = "";
        int n = 1;
        if (st != null && !st.isEmpty()) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
            if (key != null) {
                out = key.toString();
                n = Math.max(1, Math.min(64, st.getCount()));
            }
        }
        if (out.startsWith("radaraddon:ai_")) {
            status = "AI 方块不进工厂";
            return;
        }
        TechCatalog.Recipe next = new TechCatalog.Recipe(current.id(), current.name(), current.techId(),
                current.inputs(), out, n, current.seconds());
        replace(next);
        current = next;
        if (boxCount != null) boxCount.setValue(Integer.toString(n));
        status = out.isEmpty() ? "已清空产品" : "产品已填";
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
