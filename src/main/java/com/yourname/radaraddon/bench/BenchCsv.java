package com.yourname.radaraddon.bench;

public final class BenchCsv {
    private BenchCsv() {}

    public static final String[] COLUMNS = {
            "scenario", "scenarioVersion", "build", "round", "seed", "dim",
            "startGameTime", "fightTicks", "endReason",
            "bluePiloted", "redPiloted", "blueAlive", "redAlive",
            "blueKills", "redKills", "blueLosses", "redLosses",
            "unattributedKills", "removedOther",
            "blueDmgMass", "redDmgMass", "blueDmgBlocks", "redDmgBlocks",
            "friendlyDmgMass", "unattributedDmgMass",
            "msptP50", "msptP95", "msptMax", "avgTickMs"
    };

    public static final String HEADER = String.join(",", COLUMNS);

    public static String row(String... cells) {
        if (cells == null || cells.length != COLUMNS.length) {
            throw new IllegalArgumentException("csv row must have " + COLUMNS.length + " cells");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escape(cells[i] == null ? "" : cells[i]));
        }
        return sb.toString();
    }

    static String escape(String s) {
        if (s.indexOf(',') < 0 && s.indexOf('"') < 0 && s.indexOf('\n') < 0) return s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
