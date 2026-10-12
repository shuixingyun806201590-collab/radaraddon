package com.yourname.radaraddon.client.screen;

import java.util.UUID;

/** 船坞 GUI 点击热区。必须独立顶层类，禁止 {@code ShipYardScreen$BureauHit}。 */
public final class ShipYardBureauHit {
    public final int x, y, w, h;
    public final String kind;
    public final int idx;
    public final UUID id;

    public ShipYardBureauHit(int x, int y, int w, int h, String kind, int idx, UUID id) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.kind = kind;
        this.idx = idx;
        this.id = id;
    }
}
