package com.yourname.radaraddon.client.screen;

/**
 * ECS-2 GUI-pixel layout shared by paint and hit testing. Never larger than the screen; below 560 px the
 * mode keys move to a second header row; the situation page keeps a side column when it is at least 120 px.
 */
public record EcsLayout(int x, int y, int w, int h) {
    public static final int KEY_H = 14;

    public static EcsLayout fit(int screenW, int screenH) {
        int w = Math.min(1160, Math.max(1, screenW - 8));
        int h = Math.min(700, Math.max(1, screenH - 8));
        return new EcsLayout((screenW - w) / 2, (screenH - h) / 2, w, h);
    }

    public boolean wide() { return w >= 600; }
    public boolean twoRowHeader() { return w < 560; }
    public int tabsY() { return y + 19; }
    public int modeY() { return twoRowHeader() ? y + 35 : y + 19; }
    public int statusY() { return twoRowHeader() ? y + 51 : y + 35; }
    public int bodyX() { return x + 6; }
    public int bodyW() { return Math.max(1, w - 12); }
    public int bodyY() { return statusY() + 14; }
    public int barY() { return y + h - KEY_H - 4; }
    public int bodyH() { return Math.max(24, barY() - 3 - bodyY()); }

    // Situation page.
    public boolean side() { return bodyW() - Math.min(bodyH(), bodyW()) - 6 >= 120; }
    public int ppiSize() { return side() ? Math.min(bodyH(), bodyW() - 126) : Math.min(bodyH(), bodyW()); }
    public int ppiX() { return bodyX(); }
    public int ppiY() { return bodyY() + (bodyH() - ppiSize()) / 2; }
    public int sideX() { return bodyX() + ppiSize() + 6; }
    public int sideW() { return Math.max(0, bodyX() + bodyW() - sideX()); }
    /** Threat ladder takes the upper part of the side column, plan cards the rest. */
    public int ladderH() { return Math.max(40, (int) (bodyH() * 0.58)); }
    public int cardsY() { return bodyY() + ladderH() + 4; }
    public int cardsH() { return Math.max(0, bodyY() + bodyH() - cardsY()); }

    // Old names kept for the antenna / ammunition panels.
    public int mapW() { return ppiSize(); }
    public int row1() { return barY(); }
    public int row2() { return barY(); }

    public boolean bodyContains(double mx, double my, int bx, int bw) {
        return mx >= bx && mx < bx + bw && my >= bodyY() && my < bodyY() + bodyH();
    }

    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
