package com.yourname.radaraddon.display;

import java.util.UUID;

/**
 * 墙屏操作权。独立顶层类：禁止做成 EventBus / Screen 内部类。
 * slot: 0–127 窗口 app；241 反应 / 242 扫雷 / 243 蛇 / 244 CRT / 255 释放。
 */
public final class TacOsGrabLock {

    public static final byte KIND_NONE = 0;
    public static final byte KIND_DRAG = 1;
    public static final byte KIND_RESIZE = 2;
    public static final byte KIND_PLAY = 3;
    public static final byte KIND_CRT = 4;

    public static final int SLOT_NONE = 255;
    public static final int SLOT_REACT = 241;
    public static final int SLOT_MINE = 242;
    public static final int SLOT_SNAKE = 243;
    public static final int SLOT_CRT = 244;

    public static final long TTL_DRAG_MS = 900L;
    public static final long TTL_PLAY_MS = 2500L;
    public static final long TTL_REACT_MS = 8000L;
    public static final long TTL_MINE_MS = 600L;

    public UUID uuid;
    public String name = "";
    public int slot;
    public byte kind;
    public long untilMs;

    public TacOsGrabLock() {}

    public TacOsGrabLock(UUID uuid, String name, int slot, byte kind, long untilMs) {
        this.uuid = uuid;
        this.name = name == null ? "" : name;
        this.slot = slot;
        this.kind = kind;
        this.untilMs = untilMs;
    }

    public boolean heldBy(UUID id, long now) {
        return uuid != null && uuid.equals(id) && untilMs >= now;
    }

    public boolean blockedFor(UUID id, long now) {
        if (uuid == null || untilMs < now) return false;
        return id == null || !uuid.equals(id);
    }

    public static int playSlot(int gameKind) {
        return switch (gameKind) {
            case TacOsPlaySnap.KIND_REACT -> SLOT_REACT;
            case TacOsPlaySnap.KIND_MINE -> SLOT_MINE;
            case TacOsPlaySnap.KIND_SNAKE -> SLOT_SNAKE;
            default -> SLOT_NONE;
        };
    }

    public static long ttlMs(int slot, byte kind) {
        if (slot == SLOT_REACT) return TTL_REACT_MS;
        if (slot == SLOT_SNAKE) return TTL_PLAY_MS;
        if (slot == SLOT_MINE) return TTL_MINE_MS;
        if (kind == KIND_DRAG || kind == KIND_RESIZE) return TTL_DRAG_MS;
        if (kind == KIND_CRT) return TTL_PLAY_MS;
        return TTL_DRAG_MS;
    }
}
