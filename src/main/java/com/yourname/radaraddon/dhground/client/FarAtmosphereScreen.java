package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Independent, persisted visual switches. Does not alter simulation range. */
public final class FarAtmosphereScreen extends Screen {
    private final Screen parent;
    public FarAtmosphereScreen(Screen parent) {
        super(Component.literal("远景与天气"));
        this.parent = parent;
    }
    private static Component terrainLabel() {
        return Component.literal("远景模式：" + switch (DhGroundConfig.terrainMode()) {
            case "legacy" -> "旧版 FarMesh";
            case "off" -> "扩展关闭";
            default -> "DH 原生";
        });
    }
    private static Component cloudLabel() {
        return Component.literal("动态云层：" + (DhGroundConfig.cloudsEnabled() ? "开启" : "关闭"));
    }
    private static Component qualityLabel() {
        return Component.literal("云层画质：" + switch (DhGroundConfig.cloudQuality()) {
            case 0 -> "流畅";
            case 2 -> "精细";
            default -> "均衡";
        });
    }
    private static Component vsLabel() {
        return Component.literal("VS 远景渲染：" + switch (DhGroundConfig.vsLodQuality()) {
            case 0 -> "关闭";
            case 1 -> "流畅";
            case 3 -> "精细";
            default -> "均衡";
        });
    }
    @Override public void removed() { DhGroundConfig.saveVsSwitch(); }
    @Override protected void init() {
        int x = width / 2 - 110, y = height / 2 - 76;
        addRenderableWidget(Button.builder(terrainLabel(), b -> {
            String next = switch (DhGroundConfig.terrainMode()) {
                case "native" -> "legacy";
                case "legacy" -> "off";
                default -> "native";
            };
            DhGroundClient.selectTerrainMode(next);
            b.setMessage(terrainLabel());
        }).bounds(x, y, 220, 20).build());
        addRenderableWidget(Button.builder(cloudLabel(), b -> {
            DhGroundConfig.setClouds(!DhGroundConfig.cloudsEnabled());
            b.setMessage(cloudLabel());
        }).bounds(x, y + 26, 220, 20).build());
        addRenderableWidget(Button.builder(qualityLabel(), b -> {
            DhGroundConfig.cycleCloudQuality();
            b.setMessage(qualityLabel());
        }).bounds(x, y + 52, 220, 20).build());
        addRenderableWidget(Button.builder(vsLabel(), b -> {
            DhGroundConfig.cycleVsQuality();
            b.setMessage(vsLabel());
        }).bounds(x, y + 78, 220, 20).build());
        addRenderableWidget(new VsDistanceSlider(x, y + 104));
        addRenderableWidget(Button.builder(Component.literal("完成"), b -> onClose())
                .bounds(x, y + 151, 220, 20).build());
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 99, 0xffffff);
        String hint = switch (DhGroundConfig.terrainMode()) {
            case "legacy" -> "旧版网格与其天空效果；切入后重进世界刷新 DH 覆盖";
            case "off" -> "停用扩展地形与据点预备；DH 保持原设置";
            default -> net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons")
                    ? "DH 绘制远景，扩展预备城市与据点；云层单独控制"
                    : "未安装 DH：扩展停用，保留原版与独立云层开关";
        };
        if (com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse())
            hint = "外部光影正在绘制天空，关闭光影包后使用独立云层";
        g.drawCenteredString(font, hint, width / 2, height / 2 + 57, 0xb8c5d1);
        super.render(g, mouseX, mouseY, partial);
    }
    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
}
