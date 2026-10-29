package com.yourname.radaraddon.console;

/**
 * 部件声明的端口（TK-007 §2 表"端口"列）。信号类型用字节码，顺序与 TK-007 §3.2 表一致（B,N,E,V,T,D,P），
 * D2b 的 {@code ConsoleSignal} 枚举 ordinal 必须与此相同（只追加不重排）。
 *
 * @param id     端口 ID（部件内唯一；存档接口，不改名）
 * @param output true = OUT（部件读出），false = IN（线缆写入部件状态）
 * @param signal 信号类型码
 */
public record ConsolePartPortSpec(String id, boolean output, byte signal) {

    public static final byte SIG_B = 0;
    public static final byte SIG_N = 1;
    public static final byte SIG_E = 2;
    public static final byte SIG_V = 3;
    public static final byte SIG_T = 4;
    /** 预留（不实现，占位） */
    public static final byte SIG_D = 5;
    public static final byte SIG_P = 6;
    public static final int SIG_COUNT = 7;

    public static ConsolePartPortSpec out(String id, byte signal) {
        return new ConsolePartPortSpec(id, true, signal);
    }

    public static ConsolePartPortSpec in(String id, byte signal) {
        return new ConsolePartPortSpec(id, false, signal);
    }

    public static boolean validSignal(int code) {
        return code >= 0 && code < SIG_COUNT;
    }

    public static String signalName(int code) {
        switch (code) {
            case SIG_B: return "B";
            case SIG_N: return "N";
            case SIG_E: return "E";
            case SIG_V: return "V";
            case SIG_T: return "T";
            case SIG_D: return "D";
            case SIG_P: return "P";
            default: return "?";
        }
    }
}
