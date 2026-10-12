package com.yourname.radaraddon.blueprint;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Soft-classify ship blueprint blocks for preview tinting / layer filters / weapon stats.
 * Uses registry IDs (exact + substring); never hard-depends on CBC/TAOV classes.
 */
public final class BlueprintShipClassify {

    public enum Layer {
        STRUCTURE((byte) 0),
        POWER((byte) 1),
        WEAPON((byte) 2),
        FUNC((byte) 3);

        public final byte id;

        Layer(byte id) {
            this.id = id;
        }

        public static Layer of(byte b) {
            return switch (b) {
                case 1 -> POWER;
                case 2 -> WEAPON;
                case 3 -> FUNC;
                default -> STRUCTURE;
            };
        }
    }

    /** Weapon / functional subtype for counting. */
    public enum Kind {
        NONE,
        CANNON_MOUNT,
        FIXED_MOUNT,
        STEEL_BARREL,
        CAST_IRON_BARREL,
        BRONZE_BARREL,
        OTHER_BARREL,
        AUTOCANNON,
        TWIN_AUTOCANNON,
        HEAVY_AUTOCANNON,
        TORPEDO_TUBE,
        CBC_OTHER,
        CBCMS_OTHER,
        CBCAT_OTHER,
        HELM,
        RADAR,
        HELM_PROXY_PRIMARY,
        HELM_PROXY_ECONOMY,
        HELM_PROXY_STANDARD,
        HELM_PROXY_ENHANCED,
        HELM_PROXY_HEAVY,
        HELM_PROXY_ULTRA,
        HELM_PROXY_OTHER,
        /** 火控 / 自动火控 */
        CANNON_CTRL,
        AUTO_CANNON_CTRL,
        /** 火控动能接口（约 3 档） */
        CANNON_PROXY_PRIMARY,
        CANNON_PROXY_ECONOMY,
        CANNON_PROXY_STANDARD,
        CANNON_PROXY_OTHER,
        BLAZE_BURNER,
        STEAM_ENGINE,
        FLUID_TANK,
        STOCK_CONTAINER,
        RUDDER,
        POWER_OTHER,
        /** 配重 — 弱点图透视 */
        COUNTERWEIGHT,
        /** 易燃危重区 — 弱点图透视 */
        FLAMMABLE_CRITICAL
    }

    public record Classified(Layer layer, Kind kind, int tintArgb) {}

    private BlueprintShipClassify() {}

    public static Classified classify(BlockState state) {
        if (state == null || state.isAir()) {
            return new Classified(Layer.STRUCTURE, Kind.NONE, 0);
        }
        Block block = state.getBlock();
        ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(block);
        String mod = rl == null ? "" : rl.getNamespace();
        String path = rl == null ? "" : rl.getPath();
        String full = mod + ":" + path;
        String cn = block.getClass().getName();

        // --- mounts ---
        if (eq(full, "createbigcannons:cannon_mount")
                || eq(full, "createbigcannons:cannon_mount_extension")
                || eq(full, "cbcmodernwarfare:compact_mount")
                || cn.contains("CannonMount")) {
            return tint(Layer.WEAPON, Kind.CANNON_MOUNT, 0xFFD4522A);
        }
        if (eq(full, "createbigcannons:fixed_cannon_mount") || cn.contains("FixedCannonMount")) {
            return tint(Layer.WEAPON, Kind.FIXED_MOUNT, 0xFFC43E1A);
        }

        // --- CBCAT ---
        if (mod.equals("cbc_at") || cn.contains("dsvv.cbcat") || cn.contains("cbcat.cannon")) {
            if (path.contains("twin_autocannon") || path.contains("vert_twin")) {
                return tint(Layer.WEAPON, Kind.TWIN_AUTOCANNON, 0xFFE07040);
            }
            if (path.contains("heavy_autocannon")) {
                return tint(Layer.WEAPON, Kind.HEAVY_AUTOCANNON, 0xFFCC5A28);
            }
            if (path.contains("rifled_barrel") || path.contains("_barrel")) {
                return tint(Layer.WEAPON, Kind.CBCAT_OTHER, 0xFFB84820);
            }
            return tint(Layer.WEAPON, Kind.CBCAT_OTHER, 0xFFA04028);
        }

        // --- CBCMS 0.2.23+：单/双联/宽口/大型/板岩合金/下界钢等全系炮管 ---
        if (mod.equals("cbcmoreshells") || cn.contains("cbcmoreshells.cannons")) {
            if (isCbcmsGunAssembly(path) || isCbcmsGunClass(cn)) {
                if (path.contains("torpedo") || cn.contains("TorpedoTube")) {
                    return tint(Layer.WEAPON, Kind.TORPEDO_TUBE, 0xFF3A7A9A);
                }
                if (path.contains("projectile_rack") || cn.contains("ProjectileRack")) {
                    return tint(Layer.WEAPON, Kind.CBCMS_OTHER, 0xFF9A5830);
                }
                return barrelKind(path, Layer.WEAPON);
            }
            // 炮弹/鱼雷弹药/装饰等不进透视
            return new Classified(Layer.STRUCTURE, Kind.NONE, 0);
        }

        // --- CBC modern warfare ---
        if (mod.equals("cbcmodernwarfare")) {
            if (path.contains("torpedo")) {
                return tint(Layer.WEAPON, Kind.TORPEDO_TUBE, 0xFF3A7A9A);
            }
            if (path.contains("rotarycannon") || path.contains("mediumcannon") || path.contains("barrel")) {
                return barrelKind(path, Layer.WEAPON);
            }
            return tint(Layer.WEAPON, Kind.CBC_OTHER, 0xFF9A5830);
        }

        // --- base CBC ---
        if (mod.equals("createbigcannons")) {
            if (path.contains("autocannon")) {
                return tint(Layer.WEAPON, Kind.AUTOCANNON, 0xFFD07038);
            }
            if (path.contains("cannon_barrel") || path.contains("built_up") && path.contains("barrel")) {
                return barrelKind(path, Layer.WEAPON);
            }
            if (path.contains("cannon_chamber") || path.contains("breech") || path.contains("cannon_end")
                    || path.contains("cannon_layer") || path.contains("built_up_cannon")) {
                return barrelKind(path, Layer.WEAPON);
            }
            if (path.contains("cannon") || path.contains("yaw_controller") || path.contains("loader")
                    || path.contains("carriage")) {
                return tint(Layer.WEAPON, Kind.CBC_OTHER, 0xFF8A5030);
            }
        }

        // --- Create：锅炉 / 蒸汽机 / 水箱（透视动力） ---
        if (mod.equals("create")) {
            if (path.equals("blaze_burner") || path.equals("lit_blaze_burner")
                    || path.endsWith("_blaze_burner")) {
                return tint(Layer.POWER, Kind.BLAZE_BURNER, 0xFFFF6A20);
            }
            if (path.equals("steam_engine")) {
                return tint(Layer.POWER, Kind.STEAM_ENGINE, 0xFFE8C040);
            }
            if (path.equals("fluid_tank") || path.startsWith("fluid_tank")) {
                return tint(Layer.POWER, Kind.FLUID_TANK, 0xFF40A0E8);
            }
        }

            // --- 配重 / 危重：任意命名空间，路径命中即可 ---
        if (path.equals("counterweight") || path.contains("counterweight")) {
            return tint(Layer.STRUCTURE, Kind.COUNTERWEIGHT, 0xFFFF2040);
        }
        if (path.equals("flammable_critical_area") || path.contains("flammable_critical")) {
            return tint(Layer.STRUCTURE, Kind.FLAMMABLE_CRITICAL, 0xFFFF1040);
        }

        // --- TAOV helm / radar / kinetic proxy / fire control ---
        if (mod.equals("taov_core")) {
            if (path.equals("player_helm") || path.equals("ai_helm") || path.equals("naval_navigator")
                    || cn.contains("PlayerHelm") || cn.contains("AIHelm")) {
                return tint(Layer.FUNC, Kind.HELM, 0xFF00E8A8);
            }
            if (path.equals("radar") || path.equals("antenna") || path.equals("master_goggle")) {
                return tint(Layer.FUNC, Kind.RADAR, 0xFF40C8FF);
            }
            if (path.equals("ship_stock_container")) {
                return tint(Layer.FUNC, Kind.STOCK_CONTAINER, 0xFFC8A878);
            }
            // 动力代理：凡含 player_helm_kinetic_portal（含 6 档前缀）
            if (path.contains("helm_kinetic_portal")) {
                return helmProxy(path);
            }
            // 火控动能接口：约 3 档（须先于普通 cannon_controller）
            if (path.contains("cannon_controller_kinetic_portal")) {
                return cannonProxy(path);
            }
            if (path.equals("auto_player_cannon_controller")) {
                return tint(Layer.WEAPON, Kind.AUTO_CANNON_CTRL, 0xFFE07040);
            }
            if (path.equals("player_cannon_controller")
                    || path.equals("ai_big_cannon_controller")
                    || path.equals("experimental_big_cannon_controller")
                    || (path.contains("cannon_controller") && !path.contains("kinetic"))) {
                return tint(Layer.WEAPON, Kind.CANNON_CTRL, 0xFFD4522A);
            }
            if (path.contains("ai_big_cannon") || path.contains("ai_autocannon") || path.contains("schematic_cannon")) {
                return tint(Layer.WEAPON, Kind.CBC_OTHER, 0xFFA05038);
            }
        }

        // --- ControlCraft：襟翼/喷口不算「战舰船舵」，避免透视糊成一片
        if (mod.equals("vscontrolcraft")) {
            if (path.equals("jet_rudder") || path.equals("pivot") || path.contains("rudder")
                    || path.contains("flap") || path.contains("wing")) {
                // 结构层淡色，不进功能透视
                return tint(Layer.STRUCTURE, Kind.RUDDER, 0xFF3A6A58);
            }
            if (path.contains("kinetic_proxy") || path.contains("propeller") || path.contains("motor")
                    || path.contains("servo") || path.contains("slider") || path.contains("joint")) {
                return tint(Layer.POWER, Kind.POWER_OTHER, 0xFFC9A227);
            }
        }

        // --- Warium radar / props ---
        if (mod.equals("valkyrien_warium")) {
            if (path.contains("radar")) {
                return tint(Layer.FUNC, Kind.RADAR, 0xFF3A8CC8);
            }
            if (path.contains("propeller") || path.contains("rotor") || path.contains("engine")) {
                return tint(Layer.POWER, Kind.POWER_OTHER, 0xFFC9A227);
            }
        }

        // --- this mod ---
        if (mod.equals("radaraddon")) {
            if (path.contains("radar") || path.contains("sonar") || path.contains("esm")
                    || path.contains("missile_warning") || path.contains("designator")
                    || path.contains("periscope")) {
                return tint(Layer.FUNC, Kind.RADAR, 0xFF3A8CC8);
            }
            if (path.contains("thruster") || path.contains("tank") || path.contains("engine")) {
                return tint(Layer.POWER, Kind.POWER_OTHER, 0xFFC9A227);
            }
            if (path.contains("rack") || path.contains("warhead") || path.contains("munition")
                    || path.contains("magazine") || path.contains("weapon")) {
                return tint(Layer.WEAPON, Kind.CBC_OTHER, 0xFFB05030);
            }
            // 潜艇舵 / 动能接口（精确匹配，避免 helm 子串误伤）
            if (path.equals("submarine_helm") || path.equals("hover_yaw")) {
                return tint(Layer.FUNC, Kind.HELM, 0xFF00E8A8);
            }
            if (path.contains("helm_kinetic_portal")) {
                return tint(Layer.POWER, Kind.HELM_PROXY_OTHER, 0xFFFFC020);
            }
        }

        return new Classified(Layer.STRUCTURE, Kind.NONE, 0);
    }

    /** Layer 字节高位：弱点透视（与低 2 bit 功能层并存）。 */
    public static final int WEAKNESS_FLAG = 0x40;

    /**
     * 预览图层：仅稀有透视标记（用户指定的动力/火控/船舵等）。
     * 普通炮管/甲板不进图层，避免整船染色且拖垮 GUI。
     * 危重/配重额外置 {@link #WEAKNESS_FLAG}。
     */
    public static byte previewLayerId(Classified cl) {
        if (cl == null) return Layer.STRUCTURE.id;
        if (isWeaknessMarker(cl.kind())) {
            return (byte) WEAKNESS_FLAG;
        }
        if (isSparseMarker(cl.kind())) return cl.layer().id;
        return Layer.STRUCTURE.id;
    }

    public static boolean isWeaknessMarker(Kind kind) {
        return kind == Kind.COUNTERWEIGHT || kind == Kind.FLAMMABLE_CRITICAL;
    }

    /**
     * 3D 透视高亮类型：配重红 / 危重橙 / 炮座黄。
     */
    public enum XrayKind {
        NONE,
        COUNTERWEIGHT,
        FLAMMABLE,
        CANNON_MOUNT
    }

    public static XrayKind xrayKind(BlockState state) {
        if (state == null || state.isAir()) return XrayKind.NONE;
        try {
            Classified cl = classify(state);
            if (cl.kind() == Kind.COUNTERWEIGHT) return XrayKind.COUNTERWEIGHT;
            if (cl.kind() == Kind.FLAMMABLE_CRITICAL) return XrayKind.FLAMMABLE;
            if (cl.kind() == Kind.CANNON_MOUNT || cl.kind() == Kind.FIXED_MOUNT) {
                return XrayKind.CANNON_MOUNT;
            }
            ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (rl == null) return XrayKind.NONE;
            String ns = rl.getNamespace();
            String p = rl.getPath().toLowerCase(java.util.Locale.ROOT);
            if (p.contains("counterweight")) return XrayKind.COUNTERWEIGHT;
            if (p.contains("flammable_critical")) return XrayKind.FLAMMABLE;
            if (("createbigcannons".equals(ns) || "cbcmodernwarfare".equals(ns))
                    && (p.equals("cannon_mount") || p.equals("cannon_mount_extension")
                    || p.equals("fixed_cannon_mount") || p.equals("compact_mount")
                    || p.contains("cannon_mount"))) {
                return XrayKind.CANNON_MOUNT;
            }
            return XrayKind.NONE;
        } catch (Throwable t) {
            return XrayKind.NONE;
        }
    }

    public static boolean isXrayMarker(BlockState state) {
        return xrayKind(state) != XrayKind.NONE;
    }

    public static boolean isWeaknessBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        try {
            if (isWeaknessMarker(classify(state).kind())) return true;
            ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (rl == null) return false;
            String p = rl.getPath();
            if (p == null || p.isEmpty()) return false;
            String low = p.toLowerCase(java.util.Locale.ROOT);
            return low.equals("counterweight")
                    || low.equals("flammable_critical_area")
                    || low.contains("counterweight")
                    || low.contains("flammable_critical");
        } catch (Throwable t) {
            return false;
        }
    }

    /** Soft blend functional tint over MapColor base. */
    public static int blendTint(int baseArgb, int tintArgb) {
        return blendTint(baseArgb, tintArgb, 0.55f);
    }

    /** Stronger blend for scarce markers (helm / proxy / radar). */
    public static int blendTint(int baseArgb, int tintArgb, float strength) {
        if (tintArgb == 0) return baseArgb;
        float t = Math.max(0f, Math.min(1f, strength));
        int br = (baseArgb >> 16) & 0xFF, bg = (baseArgb >> 8) & 0xFF, bb = baseArgb & 0xFF;
        int tr = (tintArgb >> 16) & 0xFF, tg = (tintArgb >> 8) & 0xFF, tb = tintArgb & 0xFF;
        int r = (int) (br * (1f - t) + tr * t);
        int g = (int) (bg * (1f - t) + tg * t);
        int b = (int) (bb * (1f - t) + tb * t);
        return 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    /** Preview color with layer-aware strength (舵/代理近乎实色). */
    public static int previewColor(int baseArgb, Classified cl) {
        if (cl == null || cl.tintArgb() == 0) return baseArgb;
        float t = switch (cl.kind()) {
            case HELM, RADAR -> 0.92f;
            case HELM_PROXY_PRIMARY, HELM_PROXY_ECONOMY, HELM_PROXY_STANDARD,
                 HELM_PROXY_ENHANCED, HELM_PROXY_HEAVY, HELM_PROXY_ULTRA, HELM_PROXY_OTHER -> 0.88f;
            case CANNON_MOUNT, FIXED_MOUNT, CANNON_CTRL, AUTO_CANNON_CTRL,
                 CANNON_PROXY_PRIMARY, CANNON_PROXY_ECONOMY, CANNON_PROXY_STANDARD, CANNON_PROXY_OTHER -> 0.75f;
            case BLAZE_BURNER, STEAM_ENGINE, FLUID_TANK -> 0.80f;
            case STOCK_CONTAINER -> 0.70f;
            default -> cl.layer() == Layer.WEAPON ? 0.60f
                    : cl.layer() == Layer.POWER ? 0.75f
                    : cl.layer() == Layer.FUNC ? 0.80f
                    : 0.55f;
        };
        return blendTint(baseArgb, cl.tintArgb(), t);
    }

    /**
     * 透视标记：船舵/雷达/动力代理/火控/锅炉蒸汽水箱/库存箱/火炮底座/炮管/危重配重。
     * 不含襟翼、普通甲板。
     */
    public static boolean isSparseMarker(Kind kind) {
        return switch (kind) {
            case HELM, RADAR, STOCK_CONTAINER,
                 HELM_PROXY_PRIMARY, HELM_PROXY_ECONOMY, HELM_PROXY_STANDARD,
                 HELM_PROXY_ENHANCED, HELM_PROXY_HEAVY, HELM_PROXY_ULTRA, HELM_PROXY_OTHER,
                 BLAZE_BURNER, STEAM_ENGINE, FLUID_TANK,
                 CANNON_CTRL, AUTO_CANNON_CTRL,
                 CANNON_PROXY_PRIMARY, CANNON_PROXY_ECONOMY, CANNON_PROXY_STANDARD, CANNON_PROXY_OTHER,
                 CANNON_MOUNT, FIXED_MOUNT,
                 STEEL_BARREL, CAST_IRON_BARREL, BRONZE_BARREL, OTHER_BARREL,
                 AUTOCANNON, TWIN_AUTOCANNON, HEAVY_AUTOCANNON, TORPEDO_TUBE,
                 CBC_OTHER, CBCMS_OTHER, CBCAT_OTHER,
                 COUNTERWEIGHT, FLAMMABLE_CRITICAL -> true;
            default -> false;
        };
    }

    /** @deprecated use {@link #isSparseMarker(Kind)} */
    public static boolean piercesPreview(Layer layer) {
        return layer == Layer.FUNC || layer == Layer.POWER;
    }

    private static Classified barrelKind(String path, Layer layer) {
        // CBCMS：slate / nether / tough / military / rosequartz 等材质
        if (path.contains("nether_steel") || path.contains("nethersteel")) {
            return tint(layer, Kind.STEEL_BARREL, 0xFF6A3038);
        }
        if (path.contains("tough_steel")) {
            return tint(layer, Kind.STEEL_BARREL, 0xFF7A8A98);
        }
        if (path.contains("military_slate") || path.contains("slate_alloy")) {
            return tint(layer, Kind.OTHER_BARREL, 0xFF6A7080);
        }
        if (path.contains("rosequartz")) {
            return tint(layer, Kind.BRONZE_BARREL, 0xFFC87890);
        }
        if (path.contains("cast_iron")) return tint(layer, Kind.CAST_IRON_BARREL, 0xFF6A6058);
        if (path.contains("bronze") || path.contains("brass")) {
            return tint(layer, Kind.BRONZE_BARREL, 0xFFB88840);
        }
        if (path.contains("steel")) return tint(layer, Kind.STEEL_BARREL, 0xFF8A9AA8);
        return tint(layer, Kind.OTHER_BARREL, 0xFF7A7068);
    }

    /** CBCMS 炮管/药室/炮闩/充能器（含 wide_/large_/dual_/single_） */
    private static boolean isCbcmsGunAssembly(String path) {
        if (path == null || path.isEmpty()) return false;
        if (path.contains("shell") || path.contains("shot") || path.contains("bomb")
                || path.contains("rocket") || path.contains("warhead") || path.contains("munition")) {
            // 弹药名偶发含 cannon（如 aphe_cannon_rocket），排除
            if (!path.contains("barrel") && !path.contains("chamber") && !path.contains("breech")
                    && !path.contains("charger") && !path.contains("torpedo_tube")) {
                return false;
            }
        }
        if (path.contains("cannon_barrel") || path.endsWith("_barrel") || path.contains("_barrel_")) {
            return true;
        }
        if (path.contains("cannon_chamber") || path.contains("chamber_shielded")
                || (path.contains("chamber") && (path.contains("cannon") || path.contains("torpedo")
                || path.contains("rack")))) {
            return true;
        }
        if (path.contains("quickfiring_breech") || path.contains("magazine_breech")
                || path.contains("sliding_breech") || path.endsWith("_breech")) {
            return true;
        }
        if (path.contains("cannon_charger") || (path.endsWith("_charger") && path.contains("cannon"))) {
            return true;
        }
        if (path.contains("torpedo_tube") || path.contains("projectile_rack")) {
            return true;
        }
        return false;
    }

    private static boolean isCbcmsGunClass(String cn) {
        if (cn == null || cn.isEmpty()) return false;
        return cn.contains("DualCannon") || cn.contains("SolidDualCannon")
                || cn.contains("TorpedoTube") || cn.contains("ProjectileRack")
                || cn.contains("NethersteelQuickfiring") || cn.contains("NethersteelSliding");
    }

    private static Classified helmProxy(String path) {
        // 高亮琥珀金：动力代理与船体灰分明
        if (path.startsWith("primary_")) return tint(Layer.POWER, Kind.HELM_PROXY_PRIMARY, 0xFFFFE060);
        if (path.startsWith("economy_")) return tint(Layer.POWER, Kind.HELM_PROXY_ECONOMY, 0xFFFFD040);
        if (path.startsWith("enhanced_")) return tint(Layer.POWER, Kind.HELM_PROXY_ENHANCED, 0xFFFFC028);
        if (path.startsWith("heavy_")) return tint(Layer.POWER, Kind.HELM_PROXY_HEAVY, 0xFFFFB010);
        if (path.startsWith("ultra_") || path.startsWith("ultimate_")) {
            return tint(Layer.POWER, Kind.HELM_PROXY_ULTRA, 0xFFFF9800);
        }
        if (path.equals("player_helm_kinetic_portal") || path.contains("player_helm_kinetic_portal")) {
            return tint(Layer.POWER, Kind.HELM_PROXY_STANDARD, 0xFFFFD030);
        }
        return tint(Layer.POWER, Kind.HELM_PROXY_OTHER, 0xFFFFC020);
    }

    private static Classified cannonProxy(String path) {
        if (path.startsWith("primary_")) {
            return tint(Layer.WEAPON, Kind.CANNON_PROXY_PRIMARY, 0xFFFF8040);
        }
        if (path.startsWith("economy_")) {
            return tint(Layer.WEAPON, Kind.CANNON_PROXY_ECONOMY, 0xFFE86830);
        }
        if (path.equals("player_cannon_controller_kinetic_portal")
                || path.endsWith("player_cannon_controller_kinetic_portal")) {
            return tint(Layer.WEAPON, Kind.CANNON_PROXY_STANDARD, 0xFFD4522A);
        }
        return tint(Layer.WEAPON, Kind.CANNON_PROXY_OTHER, 0xFFC84828);
    }

    /** Kind → 预览强调色（蓝图俯视炮管/底座）。 */
    public static int tintArgbOf(Kind kind) {
        if (kind == null) return 0xFFB05030;
        return switch (kind) {
            case CANNON_MOUNT, FIXED_MOUNT -> 0xFFD4522A;
            case STEEL_BARREL -> 0xFF8A9AA8;
            case CAST_IRON_BARREL -> 0xFF6A6058;
            case BRONZE_BARREL -> 0xFFC88838;
            case OTHER_BARREL -> 0xFF9A8070;
            case AUTOCANNON, TWIN_AUTOCANNON, HEAVY_AUTOCANNON -> 0xFFD07038;
            case TORPEDO_TUBE -> 0xFF3A7A9A;
            case CANNON_CTRL, AUTO_CANNON_CTRL -> 0xFFE07040;
            case CBC_OTHER, CBCMS_OTHER, CBCAT_OTHER -> 0xFFB05030;
            default -> 0xFFB84828;
        };
    }

    /** 俯视只染「炮管」本体；药室/炮闩保持金属色，避免双管融成粗条。 */
    public static boolean isGunBarrelBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (!isGunTubeBlock(state)) return false;
        String path = pathOf(state);
        if (path.contains("chamber") || path.contains("breech") || path.contains("cannon_end")
                || path.contains("charger")) {
            return false;
        }
        return path.contains("barrel") || path.contains("built_up")
                || path.contains("torpedo_tube") || path.contains("autocannon");
    }

    /** 炮管/药室/炮闩等「一门炮」的管体（不含底座/偏航/装填）。 */
    public static boolean isGunTubeBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        Classified cl = classify(state);
        Kind k = cl.kind();
        if (k == Kind.CANNON_MOUNT || k == Kind.FIXED_MOUNT) return false;
        if (k == Kind.CANNON_CTRL || k == Kind.AUTO_CANNON_CTRL) return false;
        if (k == Kind.CANNON_PROXY_PRIMARY || k == Kind.CANNON_PROXY_ECONOMY
                || k == Kind.CANNON_PROXY_STANDARD || k == Kind.CANNON_PROXY_OTHER) return false;
        String path = pathOf(state);
        if (path.contains("yaw") || path.contains("mount") || path.contains("loader")
                || path.contains("carriage") || path.contains("recoil") || path.contains("fuze")
                || path.contains("shell") || path.contains("projectile") && !path.contains("rack")) {
            return false;
        }
        return switch (k) {
            case STEEL_BARREL, CAST_IRON_BARREL, BRONZE_BARREL, OTHER_BARREL,
                 AUTOCANNON, TWIN_AUTOCANNON, HEAVY_AUTOCANNON, TORPEDO_TUBE,
                 CBC_OTHER, CBCMS_OTHER, CBCAT_OTHER -> true;
            default -> path.contains("barrel") || path.contains("chamber")
                    || path.contains("breech") || path.contains("cannon_end")
                    || path.contains("built_up") || path.contains("torpedo_tube");
        };
    }

    /** 一门炮的种子：炮闩 / 炮尾，洪水填充由此出发。 */
    public static boolean isGunSeedBlock(BlockState state) {
        if (!isGunTubeBlock(state)) return false;
        String path = pathOf(state);
        return path.contains("breech") || path.contains("cannon_end")
                || (path.endsWith("_end") && (path.contains("cannon") || path.contains("barrel")))
                || path.contains("quickfiring") || path.contains("sliding_breech");
    }

    /** 薄顶盖（copycat 层/半层/切片、台阶板等）：俯视易盖住下层切角外形。 */
    public static boolean isThinRoofBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        String path = pathOf(state);
        if (path.contains("slab") || path.contains("carpet") || path.contains("pressure_plate")) {
            return true;
        }
        if (path.contains("copycat_layer") || path.contains("copycat_half")
                || path.contains("copycat_slice") || path.contains("copycat_panel")
                || path.contains("copycat_byte") || path.contains("copycat_board")
                || path.contains("stacked_half_layer") || path.contains("vertical_slice")
                || path.contains("vertical_half")) {
            return true;
        }
        // 楼梯在俯视占满格，但切角靠它——不标 thin，留给实心优先逻辑
        return false;
    }

    /**
     * 甲板暖色（VS 俯视木甲板）：橙板 / 棕色 locometal，不可当炮塔装甲洪水。
     */
    public static boolean isDeckWarmBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        return isDeckWarmPath(pathOf(state));
    }

    public static boolean isDeckWarmPath(String path) {
        if (path == null || path.isEmpty()) return false;
        if (path.contains("sheetmetal_colored_orange")
                || (path.contains("sheetmetal") && path.contains("orange"))) {
            return true;
        }
        if (path.contains("orange_concrete") || path.contains("orange_wool")
                || path.contains("orange_terracotta")) {
            return true;
        }
        if (path.contains("brown_") && path.contains("locometal")) return true;
        return path.contains("plank") || path.contains("stripped")
                || (path.contains("birch") && (path.contains("wood") || path.contains("log")));
    }

    /**
     * 炮塔装甲/围壳（非炮管）：Railways locometal、IE 板材、copycat、石质围壳等。
     * 用于俯视还原切角外形。不含甲板橙板（否则洪水把整片甲板刷成炮塔灰）。
     */
    public static boolean isTurretArmorBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        if (isGunTubeBlock(state) || isGunMountBlock(state)) return false;
        if (isDeckWarmBlock(state)) return false;
        String path = pathOf(state);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String mod = id == null ? "" : id.getNamespace();
        if (path.contains("locometal") || path.contains("riveted") || path.contains("boilershaft")) {
            return true;
        }
        if (path.contains("sheetmetal") || path.contains("sheet_metal")) return true;
        if (mod.equals("copycats") || path.startsWith("copycat_") || path.contains("copycat")) {
            return true;
        }
        if (mod.equals("create") && path.contains("copycat")) return true;
        if (path.contains("scaffolding") && (path.contains("alu") || path.contains("steel"))) return true;
        // 常见炮塔石壳
        if ((path.contains("andesite") || path.contains("stone_brick") || path.contains("deepslate_brick")
                || path.contains("polished_deepslate") || path.contains("iron_block")
                || path.contains("copper") && path.contains("block"))
                && (path.contains("stair") || path.contains("wall") || path.contains("slab")
                || !path.contains("ore"))) {
            return path.contains("stair") || path.contains("wall") || path.endsWith("_block")
                    || path.contains("bricks") || path.contains("polished");
        }
        return false;
    }

    public static boolean isGunMountBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        Classified cl = classify(state);
        if (cl.kind() == Kind.CANNON_MOUNT || cl.kind() == Kind.FIXED_MOUNT) return true;
        // 偏航座 / 装填 / 炮架也算炮塔结构（俯视画成钢色底座）
        String path = pathOf(state);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String mod = id == null ? "" : id.getNamespace();
        return path.contains("yaw_controller") || path.contains("cannon_mount")
                || path.contains("fixed_cannon_mount") || path.contains("compact_mount")
                || path.contains("mount_extension")
                || (path.contains("loader") && (path.contains("cannon") || mod.equals("createbigcannons")))
                || path.contains("cannon_carriage") || path.equals("carriage")
                || path.contains("recoil_spring");
    }

    private static String pathOf(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id == null ? "" : id.getPath().toLowerCase(java.util.Locale.ROOT);
    }

    private static Classified tint(Layer layer, Kind kind, int argb) {
        return new Classified(layer, kind, argb);
    }

    private static boolean eq(String a, String b) {
        return a.equals(b);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
