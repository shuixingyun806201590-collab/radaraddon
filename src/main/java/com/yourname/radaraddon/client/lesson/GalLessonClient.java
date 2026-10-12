package com.yourname.radaraddon.client.lesson;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * GAL 教学窗打开自研思索。独立顶层类。
 */
public final class GalLessonClient {

    private static LessonPlayer preview;
    private static String previewId = "";

    private GalLessonClient() {}

    public static boolean isLessonMedia(String media) {
        return media != null && (media.regionMatches(true, 0, "lesson:", 0, 7)
                || media.regionMatches(true, 0, "ponder:", 0, 7));
    }

    public static String lessonId(String media) {
        if (media == null) return "";
        String s = media.trim();
        int colon = s.indexOf(':');
        if (colon < 0) return s.toLowerCase();
        return s.substring(colon + 1).trim().toLowerCase().replaceAll("[^a-z0-9_]", "");
    }

    public static LessonPlayer previewPlayer(String media) {
        if (!isLessonMedia(media)) return null;
        String id = lessonId(media);
        if (preview == null || !id.equals(previewId)) {
            LessonSpec spec = LessonLibrary.get(id);
            if (spec == null) spec = LessonLibrary.radarStation();
            preview = new LessonPlayer(spec);
            previewId = id;
        }
        return preview;
    }

    public static void tickPreview(String media) {
        LessonPlayer p = previewPlayer(media);
        if (p == null) return;
        if (p.done) p.rewind();
        p.tick();
    }

    public static boolean open(String media) {
        if (!isLessonMedia(media)) return false;
        LessonSpec spec = LessonLibrary.get(lessonId(media));
        if (spec == null) spec = LessonLibrary.radarStation();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        Screen cur = mc.screen;
        mc.setScreen(new LessonScreen(cur, spec));
        return true;
    }
}
