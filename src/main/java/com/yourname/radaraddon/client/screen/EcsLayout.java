package com.yourname.radaraddon.client.screen;

/** GUI-pixel layout shared by paint and hit testing; never forces a window larger than the screen. */
public record EcsLayout(int x, int y, int w, int h) {
    public static EcsLayout fit(int screenW, int screenH) {
        int w = Math.min(1160, Math.max(1, screenW - 16));
        int h = Math.min(700, Math.max(1, screenH - 16));
        return new EcsLayout((screenW - w) / 2, (screenH - h) / 2, w, h);
    }
    public boolean wide() { return w >= 600; }
    public int bodyX() { return x + 10; }
    public int bodyY() { return y + 86; }
    public int bodyW() { return w - 20; }
    public int bodyH() { return Math.max(24, h - 144); }
    public int mapW() { return wide() ? bodyW() - 224 : bodyW(); }
    public int sideX() { return wide() ? bodyX() + mapW() + 8 : bodyX(); }
    public int sideW() { return wide() ? 216 : bodyW(); }
    public int row1() { return y + h - 50; }
    public int row2() { return y + h - 26; }
    public boolean bodyContains(double mx, double my, int bx, int bw) {
        return mx >= bx && mx < bx + bw && my >= bodyY() && my < bodyY() + bodyH();
    }
}
