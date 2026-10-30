package com.yourname.radaraddon.console;

/**
 * 部件状态字段的网络紧凑编码描述（TK-007 §3.8 "state 紧凑编码"）。
 * NBT 用字段名原样存；网络按 kind 定长编码。只放需要同步给客户端渲染的字段。
 *
 * @param key  NBT 键（TK-007 §2 表"状态"列）
 * @param kind 编码类型
 */
public record ConsolePartField(String key, Kind kind) {

    public enum Kind {
        /** 1 B：0/1 */
        BOOL,
        /** 1 B：有符号字节 */
        BYTE,
        /** 2 B：0..1 → 0..65535 */
        UNIT,
        /** 2 B：0..360 → 0..65535（环绕） */
        ANGLE,
        /** 4 B：float（有限） */
        FLOAT,
        /** ≤ 12 字符 UTF-8（1 B 长度 + 字节） */
        TEXT12
    }

    public static final int TEXT_MAX = 12;

    public static ConsolePartField bool(String key) {
        return new ConsolePartField(key, Kind.BOOL);
    }

    public static ConsolePartField b(String key) {
        return new ConsolePartField(key, Kind.BYTE);
    }

    public static ConsolePartField unit(String key) {
        return new ConsolePartField(key, Kind.UNIT);
    }

    public static ConsolePartField angle(String key) {
        return new ConsolePartField(key, Kind.ANGLE);
    }

    public static ConsolePartField f(String key) {
        return new ConsolePartField(key, Kind.FLOAT);
    }

    public static ConsolePartField text(String key) {
        return new ConsolePartField(key, Kind.TEXT12);
    }
}
