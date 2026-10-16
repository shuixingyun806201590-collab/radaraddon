package com.yourname.radaraddon.bench;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public record BenchScenario(
        String id,
        String version,
        String dimension,
        int rounds,
        long seedBase,
        int settleTicks,
        int fightTicks,
        int spawnPerTick,
        double jitterPos,
        double jitterHeadingDeg,
        BenchSideSpec blue,
        BenchSideSpec red) {

    public static BenchScenario parse(Path file) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        return fromProperties(p, file.getFileName().toString());
    }

    public static BenchScenario parseResource(String resource) throws IOException {
        InputStream in = BenchScenario.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) throw new IllegalArgumentException("missing resource " + resource);
        Properties p = new Properties();
        try (in) {
            p.load(in);
        }
        return fromProperties(p, resource);
    }

    public static BenchScenario fromProperties(Properties p, String source) {
        String id = req(p, "id", source);
        String version = req(p, "version", source);
        String dimension = req(p, "dimension", source);
        int rounds = reqInt(p, "rounds", source);
        long seedBase = reqLong(p, "seedBase", source);
        int settleTicks = reqInt(p, "settleTicks", source);
        int fightTicks = reqInt(p, "fightTicks", source);
        int spawnPerTick = reqInt(p, "spawnPerTick", source);
        double jitterPos = reqDouble(p, "jitterPos", source);
        double jitterHeading = reqDouble(p, "jitterHeadingDeg", source);
        BenchSideSpec blue = parseSide(p, "blue", source);
        BenchSideSpec red = parseSide(p, "red", source);
        return new BenchScenario(id, version, dimension, rounds, seedBase, settleTicks, fightTicks,
                spawnPerTick, jitterPos, jitterHeading, blue, red);
    }

    public boolean unitsUnset() {
        return blue.unitsUnset() || red.unitsUnset();
    }

    public int craftCount() {
        return count(blue) + count(red);
    }

    private static int count(BenchSideSpec side) {
        int n = 0;
        for (BenchUnitSpec u : side.units()) n += u.count();
        return n;
    }

    private static BenchSideSpec parseSide(Properties p, String team, String source) {
        int iff = reqInt(p, team + ".iff", source);
        double[] origin = reqVec3(p, team + ".origin", source);
        double heading = reqDouble(p, team + ".headingDeg", source);
        double[] spacing = reqVec3(p, team + ".spacing", source);
        String unitsRaw = req(p, team + ".units", source);
        boolean stay = reqBool(p, team + ".stayStatic", source);
        ParsedUnits parsed = parseUnits(unitsRaw);
        return new BenchSideSpec(team, iff, origin[0], origin[1], origin[2], heading,
                spacing[0], spacing[1], spacing[2], parsed.units, parsed.unset, stay);
    }

    static ParsedUnits parseUnits(String raw) {
        if (raw == null) return new ParsedUnits(List.of(), true);
        String t = raw.trim();
        if (t.isEmpty() || "unset".equalsIgnoreCase(t) || "TBD".equalsIgnoreCase(t)) {
            return new ParsedUnits(List.of(), true);
        }
        List<BenchUnitSpec> out = new ArrayList<>();
        for (String part : t.split(";")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            int star = s.lastIndexOf('*');
            String unit;
            int count;
            if (star < 0) {
                unit = s;
                count = 1;
            } else {
                unit = s.substring(0, star).trim();
                count = Integer.parseInt(s.substring(star + 1).trim());
            }
            if (unit.isEmpty() || count < 1) {
                throw new IllegalArgumentException("bad unit spec: " + s);
            }
            out.add(new BenchUnitSpec(unit, count));
        }
        if (out.isEmpty()) return new ParsedUnits(List.of(), true);
        return new ParsedUnits(List.copyOf(out), false);
    }

    private static String req(Properties p, String key, String source) {
        String v = p.getProperty(key);
        if (v == null) throw new IllegalArgumentException("missing key " + key + " in " + source);
        return v.trim();
    }

    private static int reqInt(Properties p, String key, String source) {
        try {
            return Integer.parseInt(req(p, key, source));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad int " + key + " in " + source);
        }
    }

    private static long reqLong(Properties p, String key, String source) {
        try {
            return Long.parseLong(req(p, key, source));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad long " + key + " in " + source);
        }
    }

    private static double reqDouble(Properties p, String key, String source) {
        try {
            return Double.parseDouble(req(p, key, source));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad double " + key + " in " + source);
        }
    }

    private static boolean reqBool(Properties p, String key, String source) {
        return Boolean.parseBoolean(req(p, key, source));
    }

    private static double[] reqVec3(Properties p, String key, String source) {
        String v = req(p, key, source);
        String[] bits = v.split(",");
        if (bits.length != 3) throw new IllegalArgumentException("bad vec3 " + key + " in " + source);
        try {
            return new double[]{
                    Double.parseDouble(bits[0].trim()),
                    Double.parseDouble(bits[1].trim()),
                    Double.parseDouble(bits[2].trim())};
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad vec3 " + key + " in " + source);
        }
    }

    static final class ParsedUnits {
        final List<BenchUnitSpec> units;
        final boolean unset;
        ParsedUnits(List<BenchUnitSpec> units, boolean unset) {
            this.units = units;
            this.unset = unset;
        }
    }
}
