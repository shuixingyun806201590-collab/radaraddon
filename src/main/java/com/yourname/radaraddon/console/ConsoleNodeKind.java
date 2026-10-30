package com.yourname.radaraddon.console;

/** 操作台连通图里一格方块的身份（TK-007 1.2）。顶层枚举：核心 tick 与放置判定都用。 */
public enum ConsoleNodeKind {
    /** 不是操作台方块，BFS 不经过。 */
    NONE,
    PANEL,
    FRAME,
    CORE,
    /** 所在区块没加载：不知道是什么，不能当成"已拆"。 */
    UNLOADED;

    public boolean member() {
        return this == PANEL || this == FRAME;
    }
}
