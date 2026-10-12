package com.yourname.radaraddon.client.lesson;

/** 假鼠标。坐标是控制台 0..1。必须顶层类。 */
public final class LessonCursor {
    public boolean visible;
    public float x = 0.82f;
    public float y = 0.12f;
    public float wantX = 0.82f;
    public float wantY = 0.12f;
    public int clickTicks;
    public boolean pendingClick;

    public void rewind() {
        visible = false;
        x = 0.82f;
        y = 0.12f;
        wantX = 0.82f;
        wantY = 0.12f;
        clickTicks = 0;
        pendingClick = false;
    }

    public void move(float nx, float ny) {
        if (nx < 0f || ny < 0f) return;
        visible = true;
        wantX = nx;
        wantY = ny;
    }

    public void click() {
        visible = true;
        pendingClick = true;
    }

    public void tick() {
        x += (wantX - x) * 0.045f;
        y += (wantY - y) * 0.045f;
        if (pendingClick && Math.abs(x - wantX) < 0.018f && Math.abs(y - wantY) < 0.018f) {
            pendingClick = false;
            clickTicks = 22;
        }
        if (clickTicks > 0) clickTicks--;
    }
}
