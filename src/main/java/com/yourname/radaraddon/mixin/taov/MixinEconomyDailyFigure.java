package com.yourname.radaraddon.mixin.taov;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;
import java.util.List;

/**
 * TAOV 0.7.17《大冒险日报》：换自定义插图，新闻栏裁剪防溢出。
 * 织进 taov 后禁止硬引用 radaraddon 类。
 */
@Pseudo
@Mixin(targets = "com.verr1.taov.items.economy_daily.EconomyDailyScreen", remap = false)
public abstract class MixinEconomyDailyFigure {

    @Redirect(
            method = "renderWindow",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/verr1/taov/util/TaovGUIUtil;drawGraph(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/gui/GuiGraphics;IIII)V"
            ),
            remap = false,
            require = 0
    )
    private void radar$figure(ResourceLocation tex, GuiGraphics g, int x0, int y0, int x1, int y1) {
        ResourceLocation over = radar$overlay();
        radar$drawGraph(over != null ? over : tex, g, x0, y0, x1, y1);
    }

    @Inject(method = "renderWindow", at = @At("TAIL"), remap = false, require = 0)
    private void radar$coverFigure(GuiGraphics g, int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        try {
            this.getClass().getDeclaredField("mainNews");
        } catch (Throwable t) {
            return;
        }
        ResourceLocation over = radar$overlay();
        if (over == null) return;
        int gw = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int gh = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int x = (gw - 450) / 2;
        int y = (gh - 300) / 2;
        radar$drawGraph(over, g, x + 60, y + 110, x + 180, y + 170);
    }

    @Redirect(
            method = "renderNewspaper",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/verr1/taov/util/TaovGUIUtil;drawStringWrappedSized(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Ljava/util/List;IIIFI)V"
            ),
            remap = false,
            require = 0
    )
    private static void radar$clipNews(GuiGraphics g, Font font, List<Component> lines, int maxW, int x, int y, float fontSize, int color) {
        int gh = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int estimatedTop = (gh - 300) / 2;
        int clipH = y < estimatedTop + 160 ? 155 : 88;
        g.enableScissor(x, y, x + maxW + 2, y + clipH);
        try {
            radar$wrapped(g, font, lines, maxW, x, y, fontSize / 9.0f, color);
        } finally {
            g.disableScissor();
        }
    }

    @Unique
    private static ResourceLocation radar$overlay() {
        try {
            Method m = radar$hook().getMethod("overlayOrNull");
            Object v = m.invoke(null);
            return v instanceof ResourceLocation r ? r : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Unique
    private static Class<?> radar$hook() throws Exception {
        ClassLoader cl = null;
        try {
            Object inst = net.minecraftforge.fml.ModList.get()
                    .getModContainerById("radaraddon")
                    .map(net.minecraftforge.fml.ModContainer::getMod)
                    .orElse(null);
            if (inst != null) cl = inst.getClass().getClassLoader();
        } catch (Throwable ignored) {
        }
        if (cl == null) cl = Thread.currentThread().getContextClassLoader();
        return Class.forName("com.yourname.radaraddon.client.NewsDailyTextures", true, cl);
    }

    @Unique
    private static void radar$drawGraph(ResourceLocation tex, GuiGraphics g, int x0, int y0, int x1, int y1) {
        try {
            Class<?> util = Class.forName("com.verr1.taov.util.TaovGUIUtil");
            util.getMethod("drawGraph", ResourceLocation.class, GuiGraphics.class, int.class, int.class, int.class, int.class)
                    .invoke(null, tex, g, x0, y0, x1, y1);
        } catch (Throwable t) {
            int w = Math.max(1, x1 - x0);
            int h = Math.max(1, y1 - y0);
            g.blit(tex, x0, y0, 0, 0, w, h, w, h);
        }
    }

    @Unique
    private static void radar$wrapped(GuiGraphics g, Font font, List<Component> lines, int maxW, int x, int y, float scale, int color) {
        try {
            Class<?> util = Class.forName("com.verr1.taov.util.TaovGUIUtil");
            try {
                Method m = util.getMethod("drawStringWrapped", GuiGraphics.class, Font.class, List.class,
                        int.class, int.class, int.class, float.class, int.class, boolean.class);
                m.invoke(null, g, font, lines, maxW, x, y, scale, color, false);
                return;
            } catch (NoSuchMethodException ignored) {
            }
            util.getMethod("drawStringWrapped", GuiGraphics.class, Font.class, List.class,
                    int.class, int.class, int.class, int.class)
                    .invoke(null, g, font, lines, maxW, x, y, color);
        } catch (Throwable ignored) {
        }
    }
}
