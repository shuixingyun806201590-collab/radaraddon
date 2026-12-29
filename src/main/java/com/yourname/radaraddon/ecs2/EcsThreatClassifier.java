package com.yourname.radaraddon.ecs2;

import java.util.Locale;
import java.util.Map;

/**
 * ECS threat classifier: registered munition table first (fleet round, exact entity path), name fallback last.
 * Never reads a target's private target_ship to decide danger; "inbound" comes from the measured track.
 */
public final class EcsThreatClassifier {
    private EcsThreatClassifier() {}

    /** Exact entity registry paths of this mod's projectiles (bread arsenal + own registries). */
    /** Exact entity registry paths of this mod's projectiles (bread arsenal + own registries). */
    private static final Map<String, EcsThreatClass> TABLE = Map.ofEntries(
            // surface / ship launched missiles and torpedoes
            Map.entry("groundmissiletanshe", EcsThreatClass.ANTI_SHIP),
            Map.entry("groundmissile_2tanshe", EcsThreatClass.ANTI_SHIP),
            Map.entry("groundmissile_3tanshe", EcsThreatClass.ANTI_SHIP),
            Map.entry("missiletanshe", EcsThreatClass.ANTI_SHIP),
            Map.entry("missile_2tanshe", EcsThreatClass.ANTI_SHIP),
            Map.entry("highexplosiveguidedtorpedotanshe", EcsThreatClass.ANTI_SHIP),
            Map.entry("highexplosivetorpedotanshe", EcsThreatClass.ANTI_SHIP),
            // cruise missiles (nuclear variants add value)
            Map.entry("cruisemissiletanshe", EcsThreatClass.CRUISE),
            Map.entry("heavy_nuclear_cruise", EcsThreatClass.CRUISE),
            Map.entry("kh101_cruisemissile", EcsThreatClass.CRUISE),
            Map.entry("nuclearcruisemissiletanshe", EcsThreatClass.CRUISE),
            Map.entry("groundnuclearcruisemissiletanshe", EcsThreatClass.CRUISE),
            // tactical guided missiles (air-to-ground, ATGM, ARM; air-to-air rounds share the response)
            Map.entry("agm_1tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("agm_2tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("agm_3tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("agm_4tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("arm_missile_tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("antitankmissile_5tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("antitankmissile_6tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("light_ir_a", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("light_ir_c", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("air_medium_antiship_missile", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("light_ir_b", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("medium_radar_a", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("medium_radar_d_missile", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("closemissile_1tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("closemissile_2tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("closemissile_3tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("farmissile_1tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("farmissile_2tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("antiairmissiletanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("tv_guided_tanshe", EcsThreatClass.AIR_TO_GROUND),
            Map.entry("spike_tvguided", EcsThreatClass.AIR_TO_GROUND),
            // bombs, guided or not: same response family
            Map.entry("jdam_1tanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("jdam_2_tanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("glidebombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("bombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("medium_bombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("clusterbombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("nuclearbombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("earthpenetratorbombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("highresistancebombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("fire_bombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("gasbombtanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("firebombfiretanshe", EcsThreatClass.GUIDED_BOMB),
            Map.entry("littlebomb", EcsThreatClass.GUIDED_BOMB),
            Map.entry("littlebomb_2", EcsThreatClass.GUIDED_BOMB),
            // rockets, mortars, line charge: cannon-class response
            Map.entry("rocketstanshewu", EcsThreatClass.SHELL),
            Map.entry("farrocketclustertanshe", EcsThreatClass.SHELL),
            Map.entry("farrocketexplosiontanshe", EcsThreatClass.SHELL),
            Map.entry("farrocketfiretanshe", EcsThreatClass.SHELL),
            Map.entry("farrocketlaserguidedtanshe", EcsThreatClass.SHELL),
            Map.entry("farrocketwpsubtanshe", EcsThreatClass.SHELL),
            Map.entry("farrocketwptanshe", EcsThreatClass.SHELL),
            Map.entry("mortartanshe", EcsThreatClass.SHELL),
            Map.entry("mortarairbursttanshe", EcsThreatClass.SHELL),
            Map.entry("mortarfiretanshe", EcsThreatClass.SHELL),
            Map.entry("mortargastanshe", EcsThreatClass.SHELL),
            Map.entry("mortarlaserguidedtanshe", EcsThreatClass.SHELL),
            Map.entry("mortarsmoketanshe", EcsThreatClass.SHELL),
            Map.entry("s25o_rocket", EcsThreatClass.SHELL),
            Map.entry("ur77_line_charge", EcsThreatClass.SHELL),
            Map.entry("fireballtanshe", EcsThreatClass.SHELL),
            Map.entry("airminetanshe", EcsThreatClass.SHELL),
            // interceptors and blast debris are never threats
            Map.entry("portableantimissilemissiletanshe", EcsThreatClass.FRIENDLY),
            Map.entry("rocket_shrapnel", EcsThreatClass.FRIENDLY),
            Map.entry("shellrackexplodetanshe", EcsThreatClass.FRIENDLY)
    );

    public static EcsThreatVerdict classify(EcsThreatProbe p) {
        if (p == null) return new EcsThreatVerdict(EcsThreatClass.ANTI_SHIP, false);
        if (p.interceptor() || p.friendly()) return new EcsThreatVerdict(EcsThreatClass.FRIENDLY, true);
        if (p.aircraft() || p.drone()) {
            return new EcsThreatVerdict(p.drone() ? EcsThreatClass.DRONE : EcsThreatClass.AIRCRAFT, true);
        }
        if (p.ciwsShell()) return new EcsThreatVerdict(EcsThreatClass.SHELL, true);
        EcsThreatClass fleet = fleet(p.fleetRound());
        if (fleet != null) return new EcsThreatVerdict(fleet, true);
        String path = lower(p.registryPath());
        EcsThreatClass exact = TABLE.get(path);
        if (exact != null) return new EcsThreatVerdict(exact, true);
        if (p.ballistic()) return new EcsThreatVerdict(EcsThreatClass.CRUISE, true);
        return new EcsThreatVerdict(byName(path + " " + lower(p.className())), false);
    }

    /** Fleet catalogue: anti-ship / strike rounds by role, air defence rounds (someone else's) as tactical missiles. */
    static EcsThreatClass fleet(String round) {
        if (round == null || round.isEmpty()) return null;
        return switch (round) {
            case "HARPOON", "ONIKS", "TERMIT", "KH35U", "KH32" -> EcsThreatClass.ANTI_SHIP;
            case "KH38MT", "LD10", "KH58", "KH31P", "SPIKE", "VIKHR" -> EcsThreatClass.AIR_TO_GROUND;
            case "MK62" -> EcsThreatClass.GUIDED_BOMB;
            case "S25O" -> EcsThreatClass.SHELL;
            case "ESSM", "SM6", "AIM54", "AIM260", "R37M", "S400_40N6", "S400_48N6", "S400_9M96E2", "PAC2", "PAC3_MSE"
                    -> EcsThreatClass.AIR_TO_GROUND;
            default -> null;
        };
    }

    static EcsThreatClass byName(String s) {
        if (s.contains("antimissile")) return EcsThreatClass.FRIENDLY;
        if (s.contains("torpedo")) return EcsThreatClass.ANTI_SHIP;
        if (s.contains("cruise")) return EcsThreatClass.CRUISE;
        if (s.contains("jdam") || s.contains("bomb") || s.contains("glide")) return EcsThreatClass.GUIDED_BOMB;
        if (s.contains("shell") || s.contains("mortar") || s.contains("bullet")
                || (s.contains("rocket") && !s.contains("missile"))) return EcsThreatClass.SHELL;
        if (s.contains("agm") || s.contains("laser") || s.contains("antitank") || s.contains("arm_")
                || s.contains("atgm") || s.contains("antiair") || s.contains("closemissile") || s.contains("farmissile"))
            return EcsThreatClass.AIR_TO_GROUND;
        return EcsThreatClass.ANTI_SHIP;
    }

    /**
     * Threat value 0..200: class base, nuclear payload, inbound to the protected area, time pressure, speed.
     * @param tti seconds to CPA, negative when unknown
     * @param speedBpt measured speed in blocks per tick
     */
    public static int value(EcsThreatClass cls, boolean nuclear, boolean inbound, double tti, double speedBpt) {
        if (cls == null || cls == EcsThreatClass.FRIENDLY) return 0;
        double v = cls.baseValue;
        if (nuclear) v += 60;
        if (inbound) v += 25;
        if (tti >= 0 && Double.isFinite(tti)) v += Math.max(0, 30 - tti) * 1.2;
        if (Double.isFinite(speedBpt)) v += Math.min(20, Math.max(0, speedBpt) * 0.8);
        return (int) Math.max(0, Math.min(200, Math.round(v)));
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
