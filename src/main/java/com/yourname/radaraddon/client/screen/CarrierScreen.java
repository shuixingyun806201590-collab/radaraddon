package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierSession;
import com.yourname.radaraddon.compat.ia.IaBbModelBridge;
import com.yourname.radaraddon.compat.ia.IaSoftCompat;
import com.yourname.radaraddon.menu.CarrierMenu;
import com.yourname.radaraddon.network.CarrierBlockActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Shift+右键航母：仅保留清空编队 + 切换机型，并内置旋转预览。
 * 作战指令请用普通右键战术俯视。
 */
public class CarrierScreen extends AbstractContainerScreen<CarrierMenu> {

    private float previewYaw;

    public CarrierScreen(CarrierMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 300;
        this.imageHeight = 268;
        this.inventoryLabelY = 10000; // 隐藏原版背包标签
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;

        addRenderableWidget(Button.builder(Component.literal("机型 <"),
                        b -> {
                            String[] avail = CarrierConfig.availableModels();
                            sendVal(CarrierBlockActionPacket.Action.SET_MODEL,
                                    Math.floorMod(menu.modelIndex() - 1, avail.length));
                        })
                .bounds(x + 20, y + 208, 72, 20).build());

        addRenderableWidget(Button.builder(Component.literal("机型 >"),
                        b -> {
                            String[] avail = CarrierConfig.availableModels();
                            sendVal(CarrierBlockActionPacket.Action.SET_MODEL,
                                    Math.floorMod(menu.modelIndex() + 1, avail.length));
                        })
                .bounds(x + 104, y + 208, 72, 20).build());

        addRenderableWidget(Button.builder(Component.literal("清空编队"),
                        b -> send(CarrierBlockActionPacket.Action.CLEAR))
                .bounds(x + 188, y + 208, 92, 20).build());
    }

    private void send(CarrierBlockActionPacket.Action action) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new CarrierBlockActionPacket(menu.getBlockPos(), action));
    }

    private void sendVal(CarrierBlockActionPacket.Action action, int value) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new CarrierBlockActionPacket(menu.getBlockPos(), action, value));
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xF0121A22);
        g.renderOutline(x, y, imageWidth, imageHeight, 0xFF3A8A9A);

        // 预览窗
        int px = x + 16;
        int py = y + 28;
        int pw = imageWidth - 32;
        int ph = 148;
        g.fill(px, py, px + pw, py + ph, 0xFF0A1018);
        g.renderOutline(px, py, pw, ph, 0xFF2A5060);

        renderModelPreview(g, px + pw / 2, py + ph / 2 + 8, partialTick, px + 1, py + 1, pw - 2, ph - 2);
    }

    private void renderModelPreview(GuiGraphics g, int cx, int cy, float partialTick,
                                    int clipX, int clipY, int clipW, int clipH) {
        previewYaw = (previewYaw + 0.9f) % 360f;
        ResourceLocation model = CarrierSession.parseModel(
                CarrierConfig.modelAt(menu.modelIndex()));

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 50);
        // GUI Y 向下；ZP180 把模型翻正（原版 InventoryScreen 同理），再略俯视 + 自转
        pose.scale(48f, 48f, 48f);
        pose.mulPose(Axis.ZP.rotationDegrees(180f));
        pose.mulPose(Axis.XP.rotationDegrees(-18f));
        pose.mulPose(Axis.YP.rotationDegrees(previewYaw));

        boolean drawn = false;
        com.yourname.radaraddon.client.ShaderPipelineCompat.pushPipeline();
        try {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            int light = 0xF000F0;
            g.enableScissor(clipX, clipY, clipX + clipW, clipY + clipH);
            RenderSystem.enableDepthTest();
            if (IaBbModelBridge.isReady()) {
                drawn = IaBbModelBridge.renderGhost(pose, buffers, light,
                        model, 0f, 0f, 0f, previewYaw * 0.04f, partialTick);
            }
            buffers.endBatch();
        } finally {
            RenderSystem.disableDepthTest();
            g.disableScissor();
            pose.popPose();
            com.yourname.radaraddon.client.ShaderPipelineCompat.popPipeline();
        }

        if (!drawn) {
            drawFallbackSilhouette(g, cx, cy - 8);
        }
    }

    /** IA/WW 模型不可用时的简单侧视剪影 */
    private void drawFallbackSilhouette(GuiGraphics g, int cx, int cy) {
        int c = 0xFF68A0C0;
        // 机身
        g.fill(cx - 36, cy - 2, cx + 38, cy + 4, c);
        // 机头
        g.fill(cx + 36, cy - 5, cx + 46, cy + 3, c);
        // 座舱
        g.fill(cx + 4, cy - 10, cx + 20, cy - 1, 0xFF90C0D8);
        // 翼
        g.fill(cx - 8, cy + 3, cx + 22, cy + 10, c);
        g.fill(cx - 12, cy + 8, cx + 28, cy + 13, 0xFF4A7890);
        // 垂尾（向上）
        g.fill(cx - 38, cy - 18, cx - 28, cy + 2, c);
        g.fill(cx - 36, cy - 22, cx - 30, cy - 10, c);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, "航母机型 / 清空", 10, 10, 0xB8E8FF, false);
        String model = menu.modelShortName();
        String full = CarrierConfig.modelAt(menu.modelIndex());
        g.drawCenteredString(font, "当前机型: " + model, imageWidth / 2, 184, 0xFFE8D080);
        g.drawCenteredString(font, full, imageWidth / 2, 234, 0xFF8098A8);
        g.drawString(font, "作战请普通右键进战术俯视", 10, 250, 0xFF708090, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }
}
