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

    /** W3：某队写了 {@code <side>.ships} 但值还是 unset/TBD/空。 */
    public boolean shipsUnset() {
        return blue.shipsUnset() || red.shipsUnset();
    }

    /** W3：舰船目标所在队（red 优先）；两队都没有舰船时为 null，此时不写 -w3.csv。 */
    public String targetTeam() {
        if (red.hasShips() || red.shipsUnset()) return red.team();
        if (blue.hasShips() || blue.shipsUnset()) return blue.team();
        return null;
    }

    /** {@code /radar_bench run <id> [rounds] [seedBase]}：只换轮数与种子起点，其余照场景文件。 */
    public BenchScenario withRun(int newRounds, long newSeedBase) {
        if (newRounds < 1) throw new IllegalArgumentException("rounds must be >= 1");
        return new BenchScenario(id, version, dimension, newRounds, newSeedBase, settleTicks, fightTicks,
                spawnPerTick, jitterPos, jitterHeadingDeg, blue, red);
    }

    /**
     * 内联单位：null 的一侧照旧，非 null 的一侧换成给定单位（unitsUnset=false）。只这一次运行有效，不改资源文件。
     */
    public BenchScenario withUnits(List<BenchUnitSpec> blueUnits, List<BenchUnitSpec> redUnits) {
        return new BenchScenario(id, version, dimension, rounds, seedBase, settleTicks, fightTicks,
                spawnPerTick, jitterPos, jitterHeadingDeg, side(blue, blueUnits), side(red, redUnits));
    }

    /** 换 id / 交战拍数（训练：场景 id 用于输出文件名，交战拍数有上限）。 */
    public BenchScenario withIdAndFight(String newId, int newFightTicks) {
        if (newFightTicks < 1) throw new IllegalArgumentException("fightTicks must be >= 1");
        return new BenchScenario(newId, version, dimension, rounds, seedBase, settleTicks, newFightTicks,
                spawnPerTick, jitterPos, jitterHeadingDeg, blue, red);
    }

    /** 训练专用：换 id / FIGHT / SETTLE，不改场景文件（普通 bench 仍读 properties）。 */
    public BenchScenario withIdFightSettle(String newId, int newFightTicks, int newSettleTicks) {
        if (newFightTicks < 1) throw new IllegalArgumentException("fightTicks must be >= 1");
        if (newSettleTicks < 0) throw new IllegalArgumentException("settleTicks must be >= 0");
        return new BenchScenario(newId, version, dimension, rounds, seedBase, newSettleTicks, newFightTicks,
                spawnPerTick, jitterPos, jitterHeadingDeg, blue, red);
    }

    /**
     * 两机开局水平间隔（米=格），绕蓝红原点中点缩放，不是半径写成一倍。
     * 训练每局调用；普通 /radar_bench 与决斗保持文件 / hosted 800 m。
     */
    public BenchScenario withOpeningGap(double gapM) {
        if (!(gapM > 0.0)) throw new IllegalArgumentException("opening gap must be > 0");
        double cx = (blue.ox() + red.ox()) * 0.5;
        double cz = (blue.oz() + red.oz()) * 0.5;
        double bx = blue.ox() - cx;
        double bz = blue.oz() - cz;
        double rx = red.ox() - cx;
        double rz = red.oz() - cz;
        double bLen = Math.hypot(bx, bz);
        double rLen = Math.hypot(rx, rz);
        double half = gapM * 0.5;
        if (bLen < 1.0) {
            bx = 0.0;
            bz = -half;
            bLen = half;
        }
        if (rLen < 1.0) {
            rx = 0.0;
            rz = half;
            rLen = half;
        }
        return new BenchScenario(id, version, dimension, rounds, seedBase, settleTicks, fightTicks,
                spawnPerTick, jitterPos, jitterHeadingDeg,
                originOnly(blue, cx + bx * (half / bLen), blue.oy(), cz + bz * (half / bLen)),
                originOnly(red, cx + rx * (half / rLen), red.oy(), cz + rz * (half / rLen)));
    }

    /**
     * 训练每局改人数（1..3），单位名沿用当前两侧第一项。
     */
    public BenchScenario withPerSide(int n) {
        if (n < 1 || n > 3) throw new IllegalArgumentException("perSide must be 1..3");
        String b = firstUnit(blue);
        String r = firstUnit(red);
        if (b == null || r == null) throw new IllegalArgumentException("withPerSide needs units on both sides");
        return withUnits(List.of(new BenchUnitSpec(b, n)), List.of(new BenchUnitSpec(r, n)));
    }

    private static String firstUnit(BenchSideSpec side) {
        if (side == null || side.units() == null || side.units().isEmpty()) return null;
        return side.units().get(0).unit();
    }

    /**
     * {@code /radar_bench duel}：用本场景（s1_2v2_fighter）的几何与时长，两队各 perSide（1..3）架给定单位，
     * id = duel_1v1 / duel_2v2 / duel_3v3。rounds/seed 为 null 时照本场景。
     */
    public BenchScenario duel(String blueUnit, String redUnit, int perSide, Integer newRounds, Long newSeed) {
        if (perSide < 1 || perSide > 3) throw new IllegalArgumentException("perSide must be 1..3");
        BenchScenario s = withUnits(List.of(new BenchUnitSpec(blueUnit, perSide)),
                List.of(new BenchUnitSpec(redUnit, perSide)));
        int r = newRounds != null ? newRounds : rounds;
        long sd = newSeed != null ? newSeed : seedBase;
        if (r < 1) throw new IllegalArgumentException("rounds must be >= 1");
        return new BenchScenario("duel_" + perSide + "v" + perSide, version, dimension, r, sd, settleTicks,
                fightTicks, spawnPerTick, jitterPos, jitterHeadingDeg, s.blue, s.red);
    }

    /** 主世界等非竞技场维：每队距操作者水平距离（米），两机相距约 800。竞技场维仍用文件里的 ±1000。 */
    private static final double HOSTED_HALF_M = 400.0;
    private static final double HOSTED_SPACE = 36.0;
    private static final double HOSTED_JITTER = 12.0;

    /**
     * 竞技场维保持文件几何。其它维把两队收到操作者附近（各约 400 m，对射 800 m），
     * 不再整场平移 ±1000 的竞技场间距。
     */
    public BenchScenario hostedBy(net.minecraft.server.level.ServerPlayer operator) {
        if (operator == null) return this;
        String here = operator.serverLevel().dimension().location().toString();
        if ("radaraddon:arena_sea".equals(here) && here.equals(dimension)) return this;
        double cx = (blue.ox() + red.ox()) * 0.5;
        double cz = (blue.oz() + red.oz()) * 0.5;
        double bx = blue.ox() - cx;
        double bz = blue.oz() - cz;
        double rx = red.ox() - cx;
        double rz = red.oz() - cz;
        double bLen = Math.hypot(bx, bz);
        double rLen = Math.hypot(rx, rz);
        if (bLen < 1.0) {
            bx = 0.0;
            bz = -HOSTED_HALF_M;
            bLen = HOSTED_HALF_M;
        }
        if (rLen < 1.0) {
            rx = 0.0;
            rz = HOSTED_HALF_M;
            rLen = HOSTED_HALF_M;
        }
        double ox = operator.getX();
        double oz = operator.getZ();
        double oy = Math.max(operator.getY() + 56.0, 96.0);
        return new BenchScenario(id, version, here, rounds, seedBase, settleTicks, fightTicks,
                spawnPerTick, Math.min(jitterPos, HOSTED_JITTER), jitterHeadingDeg,
                place(blue, ox + bx * (HOSTED_HALF_M / bLen), oy, oz + bz * (HOSTED_HALF_M / bLen)),
                place(red, ox + rx * (HOSTED_HALF_M / rLen), oy, oz + rz * (HOSTED_HALF_M / rLen)));
    }

    private static BenchSideSpec originOnly(BenchSideSpec s, double x, double y, double z) {
        return new BenchSideSpec(s.team(), s.iff(), x, y, z, s.headingDeg(),
                s.sx(), s.sy(), s.sz(), s.units(), s.unitsUnset(), s.stayStatic(),
                s.ships(), s.shipsUnset(), s.requirePiloted(), s.requireRadiating());
    }

    private static BenchSideSpec place(BenchSideSpec s, double x, double y, double z) {
        double sx = s.sx() == 0.0 ? 0.0 : Math.copySign(Math.min(Math.abs(s.sx()), HOSTED_SPACE), s.sx());
        double sz = s.sz() == 0.0 ? 0.0 : Math.copySign(Math.min(Math.abs(s.sz()), HOSTED_SPACE), s.sz());
        return new BenchSideSpec(s.team(), s.iff(), x, y, z, s.headingDeg(),
                sx, s.sy(), sz, s.units(), s.unitsUnset(), s.stayStatic(),
                s.ships(), s.shipsUnset(), s.requirePiloted(), s.requireRadiating());
    }

    private static BenchSideSpec side(BenchSideSpec s, List<BenchUnitSpec> units) {
        if (units == null) return s;
        if (units.isEmpty()) throw new IllegalArgumentException("inline units empty for " + s.team());
        return new BenchSideSpec(s.team(), s.iff(), s.ox(), s.oy(), s.oz(), s.headingDeg(), s.sx(), s.sy(), s.sz(),
                List.copyOf(units), false, s.stayStatic(), s.ships(), s.shipsUnset(), s.requirePiloted(),
                s.requireRadiating());
    }

    public int craftCount() {
        return count(blue) + count(red);
    }

    private static int count(BenchSideSpec side) {
        int n = 0;
        for (BenchUnitSpec u : side.units()) n += u.count();
        for (BenchShipSpec s : side.ships()) n += s.count();
        return n;
    }

    private static BenchSideSpec parseSide(Properties p, String team, String source) {
        int iff = reqInt(p, team + ".iff", source);
        double[] origin = reqVec3(p, team + ".origin", source);
        double heading = reqDouble(p, team + ".headingDeg", source);
        double[] spacing = reqVec3(p, team + ".spacing", source);
        String shipsKey = team + ".ships";
        String shipsRaw = p.getProperty(shipsKey);
        // W3：有 ships 的队可以不写 units；没有 ships 时 units 仍是必填（EW-11 原样）。
        String unitsRaw = shipsRaw == null ? req(p, team + ".units", source) : p.getProperty(team + ".units");
        boolean stay = reqBool(p, team + ".stayStatic", source);
        ParsedUnits parsed = unitsRaw == null ? new ParsedUnits(List.of(), false) : parseUnits(unitsRaw);
        List<BenchShipSpec> ships = List.of();
        boolean shipsUnset = false;
        if (shipsRaw != null) {
            List<BenchShipSpec> got = parseShips(shipsRaw, shipsKey, source);
            if (got == null) shipsUnset = true;
            else ships = got;
        }
        boolean requirePiloted = optStrictBool(p, team + ".requirePiloted", true, source);
        boolean requireRadiating = optStrictBool(p, team + ".requireRadiating", false, source);
        return new BenchSideSpec(team, iff, origin[0], origin[1], origin[2], heading,
                spacing[0], spacing[1], spacing[2], parsed.units, parsed.unset, stay,
                ships, shipsUnset, requirePiloted, requireRadiating);
    }

    /**
     * {@code <side>.ships=<原理图键>*<数量>[;...]}。unset/TBD/空 → null（未定）。
     * 键名不合法、数量不是正整数 → IllegalArgumentException，消息含属性键名。
     */
    static List<BenchShipSpec> parseShips(String raw, String key, String source) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.isEmpty() || "unset".equalsIgnoreCase(t) || "TBD".equalsIgnoreCase(t)) return null;
        List<BenchShipSpec> out = new ArrayList<>();
        for (String part : t.split(";")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            int star = s.lastIndexOf('*');
            String ship = star < 0 ? s : s.substring(0, star).trim();
            int count = 1;
            if (star >= 0) {
                try {
                    count = Integer.parseInt(s.substring(star + 1).trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("bad ship count in " + key + " (" + s + ") in " + source);
                }
            }
            if (count < 1) {
                throw new IllegalArgumentException("ship count must be >= 1 in " + key + " (" + s + ") in " + source);
            }
            if (!validShipKey(ship)) {
                throw new IllegalArgumentException("bad schematic key in " + key + " (" + s
                        + "), want ns-name from /radar_bench ships, in " + source);
            }
            out.add(new BenchShipSpec(ship, count));
        }
        if (out.isEmpty()) return null;
        return List.copyOf(out);
    }

    /** TAOV 原理图键形如 {@code taov_core-destroyer}：横杠两边非空，无空白与分隔符。 */
    static boolean validShipKey(String k) {
        if (k == null || k.isEmpty()) return false;
        int dash = k.indexOf('-');
        if (dash <= 0 || dash >= k.length() - 1) return false;
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i);
            if (Character.isWhitespace(c) || c == ';' || c == '*' || c == ',' || c == '=') return false;
        }
        return true;
    }

    private static boolean optStrictBool(Properties p, String key, boolean dflt, String source) {
        String v = p.getProperty(key);
        if (v == null) return dflt;
        String t = v.trim();
        if ("true".equalsIgnoreCase(t)) return true;
        if ("false".equalsIgnoreCase(t)) return false;
        throw new IllegalArgumentException("bad boolean " + key + " in " + source);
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
