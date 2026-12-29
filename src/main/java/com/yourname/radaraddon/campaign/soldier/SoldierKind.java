package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 (D7): the four campaign infantry kinds and their weapon numbers. Anchors (SOLDIER-1 card, section 3): the player's
 * mounted MG on a remote weapon station does 4.0 a round (RcwsRoundService), the node CIWS does 5 a second to a person on foot
 * (CampaignCiws.PERSON_DPS); a rifleman stays under the mounted MG per round, the marksman hits harder but slowly. Vanilla hurt
 * immunity (10 ticks) also caps how much several soldiers can put into one player at once. The shoulder SAM fires this mod's own
 * man-portable IR missile (ManpadsLauncherOps numbers: 400 lock range, 100 tick cooldown for a player; a soldier waits longer).
 * Pure Java (no Minecraft), top-level.
 */
public final class SoldierKind {
    public static final int RIFLE = 0, LMG = 1, SNIPER = 2, VERBA = 3, RPG = 4, COUNT = 5;
    /** Art model prefixes (sam_models/soldier_<name>_<pose>.json, delivered on art/soldier-20261106). */
    public static final String[] ART = {"rifle", "lmg", "sniper", "verba", "rpg"};
    public static final String[] WORDS = {"步枪兵", "机枪手", "精确射手", "肩扛防空兵", "火箭筒兵"};

    /**
     * SOLDIER-2 (user 11-09 "伤害无视护甲，大约 4~5 发打死玩家，机枪 6 发，狙击枪 3 发"): damage per round to a player, dealt as
     * radaraddon:soldier_shot (bypasses armour and enchantments; SoldierDamage) by both the hitscan and the Musket Mod bullet:
     * a full 20-health player falls to 5 rifle, 6 MG or 3 marksman rounds. VERBA: the missile decides.
     */
    public static final float[] PLAYER_DAMAGE = {4.5f, 3.4f, 8.0f, 0f, 0f};
    /** SOLDIER-4D2a (PL-022 #2): a round on another side's soldier - its own table (today the same numbers: 4-5 rounds a 20-health soldier). */
    public static final float[] NPC_DAMAGE = {4.5f, 3.4f, 8.0f, 0f, 0f};
    /** Damage per round to anything but a player (other mobs, Musket Mod bullets at non-players): unchanged by SOLDIER-2. */
    public static final float[] DAMAGE = {3.0f, 2.5f, 9.0f, 0f, 0f};
    /** Ticks between rounds inside a burst (rifle 600/min, MG 650/min, marksman one aimed shot per 1.6 s). */
    public static final int[] INTERVAL = {2, 2, 32, 0, 0};
    /** Rounds per burst: [min, max]. The marksman fires single shots; the MG fires short suppressive strings. */
    public static final int[][] BURST = {{3, 5}, {5, 8}, {1, 1}, {1, 1}, {1, 1}};
    /** Ticks between bursts: [min, max]. */
    public static final int[][] PAUSE = {{8, 18}, {8, 14}, {0, 0}, {0, 0}, {0, 0}};
    /** Magazine (rounds); VERBA: one missile in the tube, the next after the cooldown (RELOAD). */
    public static final int[] MAGAZINE = {30, 100, 10, 1, 1};
    /** Reload ticks: the art's reload clip is 64 ticks (3.2 s); the MG box takes the same clip. VERBA: launcher cooldown. */
    public static final int[] RELOAD = {64, 64, 64, 600, 120};
    /** Engagement range in blocks. VERBA: the man-portable seeker's lock range. */
    public static final double[] RANGE = {72, 96, 140, 400, 90};
    /** Aim scatter, one standard deviation in degrees, standing still. Walking doubles it. */
    public static final double[] SIGMA_DEG = {1.6, 2.4, 0.15, 0, 0};
    /** Chance a round that strikes a VS vehicle's soft block (hardness <= 2) chips it: small damage only (D7). */
    public static final double[] VEHICLE_CHIP = {0.08, 0.06, 0.20, 0, 0};
    /** Hardest block (destroy speed) a soldier's round can chip; harder armour is never damaged. */
    public static final float CHIP_HARDNESS = 2.0f;
    /** Ticks to shoulder the weapon before the first round (the aim clip plays at double speed for 0.6 s). */
    public static final int RAISE = 12;
    /** Ticks the shoulder SAM tracks a target with its seeker before it may launch. */
    public static final int VERBA_LOCK = 30;

    private SoldierKind() {}

    /** Shared by combat and the logistics loadout readout. */
    public static double kitRange(int kind,int kit){
        return switch(kit){case 1,2->75;case 3->250;case 4->180;case 5->170;default->RANGE[kind];};
    }
    public static float kitPower(int kit){return kit==5?1.7f:kit==3?1.35f:1f;}
    public static int kitReload(int kind,int kit){
        return kit==5?80:kit==4?SoldierRocket.reload(kit):RELOAD[kind];
    }

    public static boolean valid(int kind) {
        return kind >= 0 && kind < COUNT;
    }

    /** SOLDIER-4D2a (PL-022 #1): a player's soldier is a rifleman or an MG gunner only - anything else becomes a rifleman. */
    public static int friendly(int kind) {
        return kind == LMG ? LMG : RIFLE;
    }

    public static int clamp(int kind) {
        return valid(kind) ? kind : RIFLE;
    }

    /** SOLDIER-3 (user 11-09): the RPG soldier fights players' ground / surface VS vehicles only, with HE rockets (SoldierRocket). */
    public static boolean antiArmor(int kind) {
        return kind == RPG;
    }

    /** A launcher (shoulder SAM or RPG): one shot, a long reload, no rifle-style moving up. */
    public static boolean launcher(int kind) {
        return kind == VERBA || kind == RPG;
    }

    /** True for the shoulder SAM: it engages aircraft only, and only aircraft (D7). */
    public static boolean antiAir(int kind) {
        return kind == VERBA;
    }

    /** Art model id for a kind and pose (SoldierPose.HOLD / WALK / AIM / RELOAD). VERBA has no reload clip: hold instead. */
    public static String model(int kind, int pose) {
        int k = clamp(kind);
        String p;
        switch (pose) {
            case SoldierPose.WALK: p = "walk"; break;
            case SoldierPose.AIM: p = "aim"; break;
            case SoldierPose.RELOAD: p = launcher(k) ? "hold" : "reload"; break;
            // SOLDIER-4A: the new poses' art (SOLDIER-4F); the renderer falls back (SoldierPose.fallback) while one is missing
            case SoldierPose.SIGNAL: p = "signal"; break;
            case SoldierPose.CROUCH_WALK: case SoldierPose.CROUCH: p = "crouch"; break;
            case SoldierPose.RUSH: p = "rush"; break;
            case SoldierPose.PRONE: p = "prone"; break;
            case SoldierPose.THROW: p = "throw"; break;
            case SoldierPose.DRAG: p = "drag"; break;
            case SoldierPose.DOWNED: p = "downed"; break;
            default: p = "hold";
        }
        return "soldier_" + ART[k] + "_" + p;
    }
}
