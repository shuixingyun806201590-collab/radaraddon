package com.yourname.radaraddon.blueprint;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Blueprint stats for shipyard preview: assembly counts (not raw blocks),
 * Chinese names, estimated weight / TAOV-style knot speed.
 */
public final class BlueprintShipAnalysis {

    public final int mounts;
    public final int steelCannons;
    public final int castIronCannons;
    public final int bronzeCannons;
    public final int autocannons;
    public final int twinAutocannons;
    public final int heavyAutocannons;
    public final int torpedoTubes;
    public final int helms;
    public final int radars;
    public final int proxyPrimary;
    public final int proxyEconomy;
    public final int proxyStandard;
    public final int proxyEnhanced;
    public final int proxyHeavy;
    public final int proxyUltra;
    public final int proxyOther;
    public final int blazeBurners;
    public final int steamEngines;
    public final int fluidTanks;
    public final int stockContainers;
    public final int cannonCtrls;
    public final int autoCannonCtrls;
    public final int cannonProxyPrimary;
    public final int cannonProxyEconomy;
    public final int cannonProxyStandard;
    public final int cannonProxyOther;
    /** Estimated displacement tonnes (VS mass ≈ kg; TAOV uses mass/1000). */
    public final int weightTons;
    /** Estimated max knots from TAOV helm formula (proxy stress × assumed RPM / mass). */
    public final int speedKn;
    /** Compact chip line for parchment. */
    public final String summary;
    /** Multiline detail for expanded preview. */
    public final String detail;
    public final String listingDraft;
    /** Named assemblies: 中文名 → count (extra CBC/CBCMS/CBCAT heads). */
    public final Map<String, Integer> namedWeapons;

    private BlueprintShipAnalysis(Builder b) {
        mounts = b.mounts;
        steelCannons = b.steelCannons;
        castIronCannons = b.castIronCannons;
        bronzeCannons = b.bronzeCannons;
        autocannons = b.autocannons;
        twinAutocannons = b.twinAutocannons;
        heavyAutocannons = b.heavyAutocannons;
        torpedoTubes = b.torpedoTubes;
        helms = b.helms;
        radars = b.radars;
        proxyPrimary = b.proxyPrimary;
        proxyEconomy = b.proxyEconomy;
        proxyStandard = b.proxyStandard;
        proxyEnhanced = b.proxyEnhanced;
        proxyHeavy = b.proxyHeavy;
        proxyUltra = b.proxyUltra;
        proxyOther = b.proxyOther;
        blazeBurners = b.blazeBurners;
        steamEngines = b.steamEngines;
        fluidTanks = b.fluidTanks;
        stockContainers = b.stockContainers;
        cannonCtrls = b.cannonCtrls;
        autoCannonCtrls = b.autoCannonCtrls;
        cannonProxyPrimary = b.cannonProxyPrimary;
        cannonProxyEconomy = b.cannonProxyEconomy;
        cannonProxyStandard = b.cannonProxyStandard;
        cannonProxyOther = b.cannonProxyOther;
        weightTons = b.weightTons;
        speedKn = b.speedKn;
        namedWeapons = Map.copyOf(b.named);
        summary = buildSummary();
        detail = buildDetail(b.sx, b.sy, b.sz, b.blocks);
        listingDraft = buildDraft(b.sx, b.sy, b.sz, b.blocks);
    }

    public static BlueprintShipAnalysis analyze(AircraftBlueprint bp) {
        Builder b = new Builder();
        if (bp == null) return new BlueprintShipAnalysis(b);
        b.sx = bp.sizeX;
        b.sy = bp.sizeY;
        b.sz = bp.sizeZ;
        b.blocks = Math.max(bp.blockCount, bp.blocks.size());

        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            BlockState st = e.state();
            if (st == null || st.isAir()) continue;
            classifyBlock(st, b);
        }
        if (bp.companions != null) {
            for (BlueprintControlCraft.CompanionPart c : bp.companions) {
                if (c == null || c.blocks == null) continue;
                for (AircraftBlueprint.BlockEntry e : c.blocks) {
                    BlockState st = e.state();
                    if (st == null || st.isAir()) continue;
                    classifyBlock(st, b);
                }
            }
        }

        // ~1.2 t/block rough VS density; TAOV floors massTons at 800 for helm math
        b.weightTons = Math.max(1, (int) Math.round(b.blocks * 1.2));
        b.speedKn = estimateKnots(b);
        return new BlueprintShipAnalysis(b);
    }

    public static BlueprintShipAnalysis empty() {
        return new BlueprintShipAnalysis(new Builder());
    }

    private static void classifyBlock(BlockState state, Builder b) {
        Block block = state.getBlock();
        ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(block);
        String mod = rl == null ? "" : rl.getNamespace();
        String path = rl == null ? "" : rl.getPath();
        String full = mod + ":" + path;
        boolean incomplete = path.startsWith("incomplete_");

        // 船舵 / 动力代理 / 雷达：与预览分类同源，避免漏计附属船与本模组舵
        BlueprintShipClassify.Classified cl = BlueprintShipClassify.classify(state);
        switch (cl.kind()) {
            case HELM -> {
                b.helms++;
                return;
            }
            case RADAR -> {
                b.radars++;
                return;
            }
            case HELM_PROXY_PRIMARY -> { b.proxyPrimary++; return; }
            case HELM_PROXY_ECONOMY -> { b.proxyEconomy++; return; }
            case HELM_PROXY_STANDARD -> { b.proxyStandard++; return; }
            case HELM_PROXY_ENHANCED -> { b.proxyEnhanced++; return; }
            case HELM_PROXY_HEAVY -> { b.proxyHeavy++; return; }
            case HELM_PROXY_ULTRA -> { b.proxyUltra++; return; }
            case HELM_PROXY_OTHER -> { b.proxyOther++; return; }
            case BLAZE_BURNER -> { b.blazeBurners++; return; }
            case STEAM_ENGINE -> { b.steamEngines++; return; }
            case FLUID_TANK -> { b.fluidTanks++; return; }
            case STOCK_CONTAINER -> { b.stockContainers++; return; }
            case CANNON_CTRL -> { b.cannonCtrls++; return; }
            case AUTO_CANNON_CTRL -> { b.autoCannonCtrls++; return; }
            case CANNON_PROXY_PRIMARY -> { b.cannonProxyPrimary++; return; }
            case CANNON_PROXY_ECONOMY -> { b.cannonProxyEconomy++; return; }
            case CANNON_PROXY_STANDARD -> { b.cannonProxyStandard++; return; }
            case CANNON_PROXY_OTHER -> { b.cannonProxyOther++; return; }
            case CANNON_MOUNT, FIXED_MOUNT -> { b.mounts++; return; }
            default -> { /* fall through to weapons */ }
        }

        // --- assembly heads (breech / end) — not barrels ---
        if (incomplete) return;

        if (isCannonBreech(path)) {
            if (path.contains("steel") || path.contains("nethersteel") || path.contains("nether_steel")
                    || path.contains("tough_steel") || path.contains("slate_alloy")
                    || path.contains("military_slate")) {
                b.steelCannons++;
            } else if (path.contains("cast_iron")) b.castIronCannons++;
            else if (path.contains("bronze") || path.contains("brass") || path.contains("rosequartz")) {
                b.bronzeCannons++;
            } else addNamed(b, block, 1);
            return;
        }

        if (isAutocannonBreech(path)) {
            if (mod.equals("cbc_at") || path.contains("twin")) {
                if (path.contains("heavy")) b.heavyAutocannons++;
                else if (path.contains("twin")) b.twinAutocannons++;
                else b.autocannons++;
            } else {
                b.autocannons++;
            }
            return;
        }

        if ((path.contains("torpedo_tube") || path.contains("torpedo_breech"))
                && (path.contains("breech") || path.endsWith("_tube") || path.contains("launcher"))) {
            b.torpedoTubes++;
            return;
        }

        // Named CBC / CBCMS / CBCAT / CBCMW functional heads (not raw barrels/chambers/layers)
        if (isWeaponFamily(mod) && looksLikeAssemblyHead(path)) {
            addNamed(b, block, 1);
        }
    }

    private static boolean isWeaponFamily(String mod) {
        return mod.equals("createbigcannons") || mod.equals("cbcmoreshells")
                || mod.equals("cbc_at") || mod.equals("cbcmodernwarfare")
                || mod.equals("taov_core");
    }

    private static boolean isCannonBreech(String path) {
        if (path.contains("autocannon")) return false;
        if (path.contains("mould") || path.contains("cast_mould")) return false;
        return path.contains("sliding_breech")
                || path.contains("screw_breech")
                || path.contains("quickfiring_breech")
                || path.contains("magazine_breech")
                || path.endsWith("_cannon_end")
                || path.equals("cannon_end")
                || path.equals("log_cannon_end");
    }

    private static boolean isAutocannonBreech(String path) {
        if (path.contains("mould")) return false;
        return path.contains("autocannon_breech")
                || (path.contains("autocannon") && path.contains("breech"));
    }

    private static boolean looksLikeAssemblyHead(String path) {
        if (path.contains("barrel") || path.contains("chamber") || path.contains("layer")
                || path.contains("tube_segment") || path.contains("loader") || path.contains("carriage")
                || path.contains("yaw_controller") || path.contains("mount") || path.contains("mould")
                || path.contains("shell") || path.contains("projectile") || path.contains("fuze")
                || path.contains("propellant") || path.contains("wadding") || path.contains("powder")) {
            return false;
        }
        return path.contains("breech") || path.contains("cannon_end")
                || path.contains("controller") || path.contains("launcher")
                || path.contains("turret") || path.contains("gun")
                || (path.contains("cannon") && !path.contains("built_up"));
    }

    private static void addNamed(Builder b, Block block, int n) {
        String name = block.getName().getString();
        if (name == null || name.isBlank()) {
            ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(block);
            name = rl == null ? "未知武装" : rl.getPath();
        }
        // strip common noise
        name = name.replace("方块", "").trim();
        if (name.length() > 14) name = name.substring(0, 13) + "…";
        b.named.merge(name, n, Integer::sum);
    }

    /**
     * TAOV-inspired estimate:
     * massTons = max(kg/1000, 800); power ≈ Σ(stressCap × 256rpm);
     * kn ≈ min(28, 9.1 × (power/2)^0.8 / massTons + 3)
     */
    private static int estimateKnots(Builder b) {
        int proxies = b.proxyPrimary + b.proxyEconomy + b.proxyStandard + b.proxyEnhanced
                + b.proxyHeavy + b.proxyUltra + b.proxyOther;
        if (proxies <= 0 || b.helms <= 0) return 0;
        double stress = b.proxyPrimary * 2048
                + b.proxyEconomy * 4096
                + b.proxyStandard * 8192
                + b.proxyEnhanced * 12288
                + b.proxyHeavy * 16384
                + b.proxyUltra * 24576
                + b.proxyOther * 6144;
        double speedRpm = 160.0; // 保守：满转速少见，避免人人顶死 28kn
        double power = Math.abs(stress * speedRpm);
        if (power < 4096) power = 4096;
        double massTons = Math.max(b.weightTons, 800);
        double raw = Math.pow(power / 2.0, 0.8) / massTons;
        double kn = 9.1 * raw + 3.0;
        // soft size penalty for long hulls
        double span = Math.max(b.sx, Math.max(b.sy, b.sz));
        if (span > 64) {
            kn *= 64.0 / span;
        }
        if (kn > 26) kn = 26;
        if (kn < 1) kn = 1;
        return (int) Math.round(kn);
    }

    private String buildSummary() {
        StringBuilder sb = new StringBuilder();
        append(sb, "火炮底座", mounts);
        append(sb, "钢炮", steelCannons);
        append(sb, "铸铁炮", castIronCannons);
        append(sb, "青铜炮", bronzeCannons);
        append(sb, "机炮", autocannons);
        append(sb, "双联机炮", twinAutocannons);
        append(sb, "重机炮", heavyAutocannons);
        append(sb, "鱼雷管", torpedoTubes);
        for (Map.Entry<String, Integer> e : namedWeapons.entrySet()) {
            append(sb, e.getKey(), e.getValue());
        }
        append(sb, "战舰船舵", helms);
        appendProxy(sb);
        append(sb, "火控", cannonCtrls);
        append(sb, "自动火控", autoCannonCtrls);
        appendCannonProxy(sb);
        append(sb, "烈焰人", blazeBurners);
        append(sb, "蒸汽机", steamEngines);
        append(sb, "水箱", fluidTanks);
        append(sb, "库存箱", stockContainers);
        append(sb, "雷达", radars);
        if (weightTons > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append("重").append(formatTons(weightTons));
        }
        if (speedKn > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append("速约").append(speedKn).append("kn");
        }
        return sb.toString();
    }

    private String buildDetail(int sx, int sy, int sz, int blocks) {
        List<String> lines = new ArrayList<>();
        if (sx > 0 && sy > 0 && sz > 0) {
            lines.add(sx + "×" + sy + "×" + sz + (blocks > 0 ? " · " + blocks + "块" : ""));
        } else if (blocks > 0) {
            lines.add(blocks + "块");
        }
        StringBuilder phys = new StringBuilder();
        if (weightTons > 0) phys.append("重量 ").append(formatTons(weightTons));
        if (speedKn > 0) {
            if (phys.length() > 0) phys.append("  ·  ");
            phys.append("航速约 ").append(speedKn).append("kn");
        } else if (helms > 0) {
            if (phys.length() > 0) phys.append("  ·  ");
            phys.append("航速 —（无动力代理）");
        }
        if (phys.length() > 0) lines.add(phys.toString());

        addLine(lines, "火炮底座", mounts);
        addLine(lines, "钢制大炮", steelCannons);
        addLine(lines, "铸铁大炮", castIronCannons);
        addLine(lines, "青铜大炮", bronzeCannons);
        addLine(lines, "机炮", autocannons);
        addLine(lines, "双联机炮", twinAutocannons);
        addLine(lines, "重机炮", heavyAutocannons);
        addLine(lines, "鱼雷管", torpedoTubes);
        for (Map.Entry<String, Integer> e : namedWeapons.entrySet()) {
            addLine(lines, e.getKey(), e.getValue());
        }
        if (helms > 0 || proxyTotal() > 0) {
            StringBuilder helm = new StringBuilder();
            if (helms > 0) helm.append("战舰船舵 ").append(helms);
            int pt = proxyTotal();
            if (pt > 0) {
                if (helm.length() > 0) helm.append("  ·  ");
                if (proxyTiersUsed() == 1) {
                    helm.append(proxyLabel());
                } else {
                    helm.append("动力代理 ").append(pt);
                    String px = proxyLabel();
                    if (!px.isEmpty()) {
                        helm.append("（").append(px).append("）");
                    }
                }
            }
            lines.add(helm.toString());
        }
        addLine(lines, "火控", cannonCtrls);
        addLine(lines, "自动火控", autoCannonCtrls);
        int cpt = cannonProxyTotal();
        if (cpt > 0) {
            if (cannonProxyTiersUsed() == 1) {
                lines.add(cannonProxyLabel());
            } else {
                lines.add("火控动能接口 " + cpt + "（" + cannonProxyLabel() + "）");
            }
        }
        addLine(lines, "烈焰燃烧室", blazeBurners);
        addLine(lines, "蒸汽引擎", steamEngines);
        addLine(lines, "流体储罐", fluidTanks);
        addLine(lines, "舰船库存箱", stockContainers);
        addLine(lines, "雷达", radars);

        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private int proxyTotal() {
        return proxyPrimary + proxyEconomy + proxyStandard + proxyEnhanced
                + proxyHeavy + proxyUltra + proxyOther;
    }

    private int proxyTiersUsed() {
        int n = 0;
        if (proxyPrimary > 0) n++;
        if (proxyEconomy > 0) n++;
        if (proxyStandard > 0) n++;
        if (proxyEnhanced > 0) n++;
        if (proxyHeavy > 0) n++;
        if (proxyUltra > 0) n++;
        if (proxyOther > 0) n++;
        return n;
    }

    private String proxyLabel() {
        StringBuilder sb = new StringBuilder();
        tier(sb, "1级动力代理", proxyPrimary);
        tier(sb, "2级动力代理", proxyEconomy);
        tier(sb, "3级动力代理", proxyStandard);
        tier(sb, "4级动力代理", proxyEnhanced);
        tier(sb, "5级动力代理", proxyHeavy);
        tier(sb, "超动力代理", proxyUltra);
        tier(sb, "动力代理", proxyOther);
        return sb.toString();
    }

    private void appendProxy(StringBuilder sb) {
        int pt = proxyTotal();
        if (pt <= 0) return;
        if (sb.length() > 0) sb.append(' ');
        if (proxyTiersUsed() == 1) {
            sb.append(proxyLabel().replace(" ", ""));
            return;
        }
        sb.append("动力代理").append(pt);
        boolean first = true;
        first = compactTier(sb, first, "1", proxyPrimary);
        first = compactTier(sb, first, "2", proxyEconomy);
        first = compactTier(sb, first, "3", proxyStandard);
        first = compactTier(sb, first, "4", proxyEnhanced);
        first = compactTier(sb, first, "5", proxyHeavy);
        first = compactTier(sb, first, "超", proxyUltra);
        compactTier(sb, first, "+", proxyOther);
    }

    private static boolean compactTier(StringBuilder sb, boolean first, String name, int n) {
        if (n <= 0) return first;
        sb.append(first ? ':' : '/').append(name).append(n);
        return false;
    }

    private static void tier(StringBuilder sb, String name, int n) {
        if (n <= 0) return;
        if (sb.length() > 0) sb.append(' ');
        sb.append(name).append(' ').append(n);
    }

    private static void addLine(List<String> lines, String label, int n) {
        if (n <= 0) return;
        lines.add(label + "  " + n);
    }

    private static void append(StringBuilder sb, String label, int n) {
        if (n <= 0) return;
        if (sb.length() > 0) sb.append(' ');
        sb.append(label).append(n);
    }

    private static String formatTons(int t) {
        if (t >= 10000) return String.format(Locale.ROOT, "%.1f万t", t / 10000.0);
        return t + "t";
    }

    private String buildDraft(int sx, int sy, int sz, int blocks) {
        StringBuilder sb = new StringBuilder();
        if (sx > 0 && sy > 0 && sz > 0) {
            sb.append(sx).append('×').append(sy).append('×').append(sz);
        }
        if (blocks > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(blocks).append("块");
        }
        if (weightTons > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(formatTons(weightTons));
        }
        if (speedKn > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append('≈').append(speedKn).append("kn");
        }
        String sum = summary;
        if (sum != null && !sum.isEmpty()) {
            // strip phys chips already in draft
            String stripped = sum.replaceAll("重\\S+", "").replaceAll("速约\\d+kn", "").replaceAll("速≈\\d+kn", "").trim();
            if (!stripped.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(stripped);
            }
        }
        if (sb.length() > 140) return sb.substring(0, 137) + "…";
        return sb.toString();
    }

    private static boolean eq(String a, String b) {
        return a.equals(b);
    }

    private void appendCannonProxy(StringBuilder sb) {
        int n = cannonProxyTotal();
        if (n <= 0) return;
        if (sb.length() > 0) sb.append(' ');
        if (cannonProxyTiersUsed() == 1) {
            sb.append(cannonProxyLabel().replace(" ", ""));
            return;
        }
        sb.append("火控接口").append(n);
    }

    private int cannonProxyTotal() {
        return cannonProxyPrimary + cannonProxyEconomy + cannonProxyStandard + cannonProxyOther;
    }

    private int cannonProxyTiersUsed() {
        int n = 0;
        if (cannonProxyPrimary > 0) n++;
        if (cannonProxyEconomy > 0) n++;
        if (cannonProxyStandard > 0) n++;
        if (cannonProxyOther > 0) n++;
        return n;
    }

    private String cannonProxyLabel() {
        StringBuilder sb = new StringBuilder();
        tier(sb, "1级火控接口", cannonProxyPrimary);
        tier(sb, "2级火控接口", cannonProxyEconomy);
        tier(sb, "3级火控接口", cannonProxyStandard);
        tier(sb, "火控接口", cannonProxyOther);
        return sb.toString();
    }

    private static final class Builder {
        int mounts, steelCannons, castIronCannons, bronzeCannons;
        int autocannons, twinAutocannons, heavyAutocannons, torpedoTubes;
        int helms, radars;
        int proxyPrimary, proxyEconomy, proxyStandard, proxyEnhanced, proxyHeavy, proxyUltra, proxyOther;
        int blazeBurners, steamEngines, fluidTanks, stockContainers;
        int cannonCtrls, autoCannonCtrls;
        int cannonProxyPrimary, cannonProxyEconomy, cannonProxyStandard, cannonProxyOther;
        int weightTons, speedKn, sx, sy, sz, blocks;
        final Map<String, Integer> named = new LinkedHashMap<>();
    }
}
