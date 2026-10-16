package com.yourname.radaraddon;

/** 一艘船的 IFF 存档条目。tick / 读者路径用的数据类型，必须是顶层类。 */
public final class IffEntry {
    public final int code;
    public final String source;
    public final long gameTime;

    public IffEntry(int code, String source, long gameTime) {
        this.code = code;
        this.source = source == null ? "" : source;
        this.gameTime = gameTime;
    }
}
