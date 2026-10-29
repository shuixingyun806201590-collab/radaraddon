package com.yourname.radaraddon.client.lesson;

/** 时间轴一条指令。必须顶层类。 */
public final class LessonCue {
    public final int at;
    public final String text;
    public final int[] reveal;
    public final String fx;
    public final int fxCell;
    public final int pingTo;
    public final int outline;
    public final float yaw;
    public final float pitch;
    public final String gui;
    public final String cmd;
    public final float cursorNx;
    public final float cursorNy;
    public final boolean click;
    public final String actor;
    public final float guiZoom;
    public final float guiPanX;
    public final float guiPanY;
    public final float consoleFrac;

    public LessonCue(int at, String text, int[] reveal, String fx, int fxCell,
                     int pingTo, int outline, float yaw, float pitch) {
        this(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                "", "", -1f, -1f, false, "", 0f, 0.5f, 0.5f, 0f);
    }

    public LessonCue(int at, String text, int[] reveal, String fx, int fxCell,
                     int pingTo, int outline, float yaw, float pitch,
                     String gui, String cmd, float cursorNx, float cursorNy,
                     boolean click, String actor,
                     float guiZoom, float guiPanX, float guiPanY, float consoleFrac) {
        this.at = at;
        this.text = text == null ? "" : text;
        this.reveal = reveal == null ? new int[0] : reveal;
        this.fx = fx == null ? "" : fx;
        this.fxCell = fxCell;
        this.pingTo = pingTo;
        this.outline = outline;
        this.yaw = yaw;
        this.pitch = pitch;
        this.gui = gui == null ? "" : gui;
        this.cmd = cmd == null ? "" : cmd;
        this.cursorNx = cursorNx;
        this.cursorNy = cursorNy;
        this.click = click;
        this.actor = actor == null ? "" : actor;
        this.guiZoom = guiZoom;
        this.guiPanX = guiPanX;
        this.guiPanY = guiPanY;
        this.consoleFrac = consoleFrac;
    }

    public LessonCue withGui(String gui, String cmd, boolean click) {
        float[] t = LessonConsolePainter.target(cmd);
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                gui, cmd, t[0], t[1], click, actor, guiZoom, guiPanX, guiPanY, consoleFrac);
    }

    public LessonCue withActor(String actor) {
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                gui, cmd, cursorNx, cursorNy, click, actor, guiZoom, guiPanX, guiPanY, consoleFrac);
    }

    public LessonCue withFocus(String region) {
        float[] f = LessonConsolePainter.focus(region);
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                gui, cmd, cursorNx, cursorNy, click, actor, f[0], f[1], f[2], f[3]);
    }

    public LessonCue withConsole(float frac) {
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                gui, cmd, cursorNx, cursorNy, click, actor, guiZoom, guiPanX, guiPanY, frac);
    }

    /** 假鼠标落点（画家自己的归一化坐标），不走 {@link LessonConsolePainter#target}。 */
    public LessonCue withCursor(float nx, float ny, boolean press) {
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                gui, cmd, nx, ny, press, actor, guiZoom, guiPanX, guiPanY, consoleFrac);
    }

    /** 控制台放大到某处：zoom、归一化中心、右栏宽度比例。 */
    public LessonCue withView(float zoom, float panX, float panY, float frac) {
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch,
                gui, cmd, cursorNx, cursorNy, click, actor, zoom, panX, panY, frac);
    }
}
