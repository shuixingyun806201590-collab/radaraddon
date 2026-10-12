package com.yourname.radaraddon.client.display;

/** 战术桌面的单个窗口状态；顶层类型避免渲染路径加载内部类。 */
final class Win {
    final App app;
    boolean open;
    boolean offlineStub;
    int x;
    int y;
    int w;
    int h;
    int z;
    long openMs;

    Win(App app) {
        this.app = app;
    }
}
