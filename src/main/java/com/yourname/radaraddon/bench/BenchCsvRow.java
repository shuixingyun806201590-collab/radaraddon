package com.yourname.radaraddon.bench;

public record BenchCsvRow(
        String scenario,
        String scenarioVersion,
        String build,
        int round,
        long seed,
        String dim,
        long startGameTime,
        int fightTicks,
        String endReason,
        int bluePiloted,
        int redPiloted,
        int blueAlive,
        int redAlive,
        int blueKills,
        int redKills,
        int blueLosses,
        int redLosses,
        int unattributedKills,
        int removedOther,
        double blueDmgMass,
        double redDmgMass,
        double blueDmgBlocks,
        double redDmgBlocks,
        double friendlyDmgMass,
        double unattributedDmgMass,
        double msptP50,
        double msptP95,
        double msptMax,
        double avgTickMs) {

    public String toCsv() {
        return BenchCsv.row(
                scenario, scenarioVersion, build,
                Integer.toString(round), Long.toString(seed), dim,
                Long.toString(startGameTime), Integer.toString(fightTicks), endReason,
                Integer.toString(bluePiloted), Integer.toString(redPiloted),
                Integer.toString(blueAlive), Integer.toString(redAlive),
                Integer.toString(blueKills), Integer.toString(redKills),
                Integer.toString(blueLosses), Integer.toString(redLosses),
                Integer.toString(unattributedKills), Integer.toString(removedOther),
                fmt(blueDmgMass), fmt(redDmgMass), fmt(blueDmgBlocks), fmt(redDmgBlocks),
                fmt(friendlyDmgMass), fmt(unattributedDmgMass),
                fmt(msptP50), fmt(msptP95), fmt(msptMax), fmt(avgTickMs));
    }

    private static String fmt(double v) {
        if (Double.isNaN(v)) return "";
        return Double.toString(v);
    }
}
