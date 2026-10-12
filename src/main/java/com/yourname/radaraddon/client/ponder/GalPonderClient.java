package com.yourname.radaraddon.client.ponder;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.simibubi.create.foundation.ponder.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/**
 * 从 GAL 教学窗打开 Create 思索。独立顶层类，避免内部类 CNF。
 */
public final class GalPonderClient {

    private GalPonderClient() {}

    public static boolean isPonderMedia(String media) {
        return media != null && media.regionMatches(true, 0, "ponder:", 0, 7);
    }

    public static String ponderPath(String media) {
        if (!isPonderMedia(media)) return "";
        String path = media.substring(7).trim().toLowerCase();
        int slash = path.indexOf('/');
        if (slash > 0) path = path.substring(0, slash);
        return path.replaceAll("[^a-z0-9_]", "");
    }

    public static boolean open(String media) {
        String path = ponderPath(media);
        if (path.isEmpty()) return false;
        if (!ModList.get().isLoaded("create")) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        try {
            ResourceLocation id = new ResourceLocation("radaraddon", path);
            PonderUI ui = PonderUI.of(id);
            Screen cur = mc.screen;
            ScreenOpener.open(cur, ui);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
