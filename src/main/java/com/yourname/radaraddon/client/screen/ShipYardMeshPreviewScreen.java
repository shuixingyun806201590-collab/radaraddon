package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.client.armortest.ArmorTestController;
import com.yourname.radaraddon.client.armortest.ArmorTestPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 船坞船只 3D 预览（按需网格）。含装甲测试模式。ESC / 按钮返回。
 */
public class ShipYardMeshPreviewScreen extends Screen {

    private static final int FRAME = 0xFF1C1E22;
    private static final int FRAME_EDGE = 0xFF0C0D10;
    private static final int CHROME = 0xFF2A2D33;
    private static final int TEXT = 0xFFE6E8EC;
    private static final int MUTED = 0xFF9AA0AA;
    private static final int ACCENT = 0xFFD4B45A;
    private static final int BP = 0xFF486E92;

    private final Screen parent;
    private final String titleText;
    private final AiSchematicMesh mesh;

    private int left, top, W, H;
    private int stageX, stageY, stageW, stageH;
    private float viewYaw = 145f;
    private float viewPitch = 28f;
    private float viewZoom = 1f;
    private boolean dragging;
    private double dragLastX, dragLastY;

    private final ArmorTestController armor = new ArmorTestController();
    private boolean pendingArmorClick;
    private double armorClickX, armorClickY;

    public ShipYardMeshPreviewScreen(Screen parent, String title, AiSchematicMesh mesh) {
        super(Component.literal("船只 3D 预览"));
        this.parent = parent;
        this.titleText = title == null || title.isBlank() ? "船只" : title;
        this.mesh = mesh == null ? AiSchematicMesh.empty() : mesh;
    }

    private void layout() {
        W = Mth.clamp((int) (this.width * 0.78), 480, 820);
        H = Mth.clamp((int) (this.height * 0.82), 320, 520);
        left = (this.width - W) / 2;
        top = (this.height - H) / 2;
        stageX = left + 12;
        stageY = top + 36;
        stageW = W - 24;
        stageH = H - 68;
    }

    @Override
    protected void init() {
        layout();
        clearWidgets();
        armor.ensureIndex(mesh);
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 60, top + H - 26, 48, 18,
                Component.literal("关闭"), b -> onClose()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 60 - 56, top + H - 26, 48, 18,
                Component.literal(armor.enabled ? "关装甲" : "装甲"), b -> {
                    armor.enabled = !armor.enabled;
                    if (!armor.enabled) armor.clearShot();
                    b.setMessage(Component.literal(armor.enabled ? "关装甲" : "装甲"));
                }));
    }

    @Override
    public void resize(net.minecraft.client.Minecraft mc, int w, int h) {
        super.resize(mc, w, h);
        layout();
        SchematicGui3dRenderer.invalidateCache();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        layout();
        if (armor.enabled) armor.tickAnim(0.045f);
        renderBackground(g);
        g.fill(left, top, left + W, top + H, FRAME);
        RadarGuiTheme.drawBorder(g, left, top, W, H, FRAME_EDGE);
        g.fill(left, top, left + W, top + 28, CHROME);
        g.drawString(font, "3D · " + titleText, left + 12, top + 10, TEXT, false);
        String hint = armor.enabled
                ? "装甲测试 · 左键试射 · 右键旋转"
                : mesh.count() + " 块 · 拖拽旋转 · 滚轮缩放";
        g.drawString(font, hint, left + 12, top + H - 22, MUTED, false);

        g.fill(stageX, stageY, stageX + stageW, stageY + stageH, BP);
        RadarGuiTheme.drawBorder(g, stageX, stageY, stageW, stageH, 0xFF2A4A68);

        int drawX = stageX + 8;
        int drawY = stageY + 8;
        int drawW = stageW - 16;
        int drawH = stageH - 16;
        if (armor.enabled) drawW = Math.max(40, drawW - 176);

        if (!mesh.isEmpty()) {
            armor.ensureIndex(mesh);
            g.enableScissor(drawX, drawY, drawX + drawW, drawY + drawH);
            SchematicGui3dRenderer.render(g, mesh, drawX, drawY, drawW, drawH,
                    viewYaw, viewPitch, viewZoom,
                    armor.enabled && armor.xrayEnabled,
                    armor.enabled ? armor : null);
            g.disableScissor();
        } else {
            g.drawCenteredString(font, "无网格数据", left + W / 2, top + H / 2, MUTED);
        }

        if (armor.enabled) {
            ArmorTestPanel.draw(g, font, armor,
                    stageX + stageW - 168 - 6, stageY + 8, 168, stageH - 16);
        }

        g.drawString(font, String.format("yaw %.0f  pitch %.0f  ×%.2f", viewYaw, viewPitch, viewZoom),
                stageX + 8, stageY + 6, ACCENT, false);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= stageX && mx < stageX + stageW && my >= stageY && my < stageY + stageH) {
            if (armor.enabled) {
                int panelX = stageX + stageW - 168 - 6;
                int panelY = stageY + 8;
                if (ArmorTestPanel.mouseClicked(armor, panelX, panelY, 168, stageH - 16, mx, my)) {
                    return true;
                }
                pendingArmorClick = true;
                armorClickX = mx;
                armorClickY = my;
                dragging = false;
                return true;
            }
            dragging = true;
            dragLastX = mx;
            dragLastY = my;
            return true;
        }
        if (button == 1 && mx >= stageX && mx < stageX + stageW && my >= stageY && my < stageY + stageH) {
            dragging = true;
            dragLastX = mx;
            dragLastY = my;
            return true;
        }
        if (button == 1 && !armor.enabled) {
            onClose();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (pendingArmorClick && button == 0) {
            if (Math.abs(mx - armorClickX) + Math.abs(my - armorClickY) > 4) {
                pendingArmorClick = false;
                dragging = true;
                dragLastX = mx;
                dragLastY = my;
            }
        }
        if (dragging && (button == 0 || button == 1)) {
            viewYaw += (float) (mx - dragLastX) * 0.45f;
            viewPitch = Mth.clamp(viewPitch + (float) (my - dragLastY) * 0.35f, -80f, 80f);
            dragLastX = mx;
            dragLastY = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && pendingArmorClick && armor.enabled && !mesh.isEmpty()) {
            pendingArmorClick = false;
            int drawX = stageX + 8;
            int drawY = stageY + 8;
            int drawW = Math.max(40, stageW - 16 - 176);
            int drawH = stageH - 16;
            if (mx >= drawX && mx < drawX + drawW && my >= drawY && my < drawY + drawH) {
                armor.fireAt(mesh, drawX, drawY, drawW, drawH,
                        viewYaw, viewPitch, viewZoom, mx, my);
            }
            return true;
        }
        if (button == 0 || button == 1) {
            pendingArmorClick = false;
            dragging = false;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (armor.enabled) {
            int panelX = stageX + stageW - 168 - 6;
            int panelY = stageY + 8;
            if (ArmorTestPanel.mouseScrolled(armor, panelX, panelY, 168, stageH - 16, mx, my, delta)) {
                return true;
            }
        }
        if (mx >= stageX && mx < stageX + stageW && my >= stageY && my < stageY + stageH) {
            viewZoom = Mth.clamp(viewZoom + (float) delta * 0.08f, 0.35f, 2.8f);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (armor.enabled && ArmorTestPanel.keyPressed(armor, key)) return true;
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        SchematicGui3dRenderer.invalidateCache();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
