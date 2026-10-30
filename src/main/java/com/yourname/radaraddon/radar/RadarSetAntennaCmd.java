package com.yourname.radaraddon.radar;

import java.util.function.BooleanSupplier;

/**
 * 雷达机给天线的命令（PL-008 D3a，从 SearchRadarBlockEntity.driveAntenna 抽出的判定）。
 * 次序定死：本台独占 → 火控正锁定这面碟则让 → 碟还钉在盯视则先交还 → 按 TWS/SCAN 下令。
 * 优先级常量仍是 {@code RadarAntennaBlockEntity.PRI_SEARCH_TWS / PRI_SEARCH_SCAN}，由 {@link RadarSetScan#drive} 下发。
 */
public enum RadarSetAntennaCmd {
    NONE(false),
    SECTOR(false),
    SPIN(false),
    END_STARE_SECTOR(true),
    END_STARE_SPIN(true);

    private final boolean endStare;

    RadarSetAntennaCmd(boolean endStare) {
        this.endStare = endStare;
    }

    public boolean endStare() {
        return endStare;
    }

    public boolean sector() {
        return this == SECTOR || this == END_STARE_SECTOR;
    }

    public boolean spin() {
        return this == SPIN || this == END_STARE_SPIN;
    }

    /** fcrLocked / staring 惰性求值，次序同旧代码（独占时都不问，火控锁定时不问盯视）。 */
    public static RadarSetAntennaCmd decide(boolean active, boolean hasAntenna, boolean owner,
                                            BooleanSupplier fcrLocked, BooleanSupplier staring, boolean tws) {
        if (!active || !hasAntenna) return NONE;
        boolean end = false;
        if (owner) {
            // 搜索独占：锁定火控也不能抢这面碟
        } else if (fcrLocked.getAsBoolean()) {
            return NONE;
        } else if (staring.getAsBoolean()) {
            end = true;
        }
        if (tws) return end ? END_STARE_SECTOR : SECTOR;
        return end ? END_STARE_SPIN : SPIN;
    }
}
