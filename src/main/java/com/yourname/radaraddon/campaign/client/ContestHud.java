package com.yourname.radaraddon.campaign.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import static com.yourname.radaraddon.campaign.client.ThreatIcons.ease;
import static com.yourname.radaraddon.campaign.client.ThreatIcons.seg;

/**
 * Stronghold contest HUD, tactical style (user 10-23: the first pass "太像二游，希望帅一点"; preview
 * docs/ai/previews/campaign-contest-hud.html v2). White hairlines, amber only for what matters, red for hostile; English
 * codes and figures with small Chinese captions (like the threat alert codes); motion is decode, rolling digits, snapping
 * lock brackets and hard flicker, no bounce, no pills.
 * H1 mission-update banner: rules run out from "据点 #n", text decodes, amber sub-line types in, holds 3 s, flickers out;
 * H2 wave clock, top centre: mono time, "局势烈度" + five stars + n/5 (user 10-23); a new star slams in red and flickers, changed
 *    digits roll, an extension turns the clock amber with a bracketed "+05:00"; red with a blinking colon in the last 30 s;
 *    shrinks after 8 s without change; replaces the stronghold panel;
 * H3 roster, top right: AIR / BMR groups, rows of outline icon + code + ACTIVE / REARM countdown with an amber progress
 *    hairline / STANDBY; a new slot sweeps in from the right; folds to "AIR 2/3   BMR 1/1" after 10 s without change;
 * H4 edge markers: caret toward the group (double and blinking red for bombers, a yellow diamond for transports), outline
 *    icon nose toward the player locked by snapping brackets, code ×count decoding in, distance in km and the Chinese name.
 * Heat (user 10-23: "压迫感，正当防卫 3 的通缉升级那种"): colours deepen with the level (1-2 white, 3-4 amber, 5 red);
 *    a level up pulses the screen edges red twice, shakes the wave clock, sweeps the new bar in red, slams
 *    "THREAT LEVEL n / 威胁升级 · 第 n 波" down under the clock and sounds three low klaxon blasts; from level 4 a red
 *    heartbeat stays on the screen edges.
 * Frontline cut-in "敌方前线部队开始行动" (user 10-23): an announcement of the first, low-heat wave, not a dogfight (the
 *    three-shot whip-pan version was turned down): a letterbox band over a dusk sky and two hill layers; three helicopters
 *    fly past at three depths (far small and slow, the near one right by the lens), bobbing and nodding gently, the near
 *    one banking a little while the scene buffets as it passes (the text stays still), the middle one climbing slowly; the
 *    camera pushes in, pans and drifts like handheld. Silhouettes are backlit with an orange rim; scanlines.
 * Strike cut-in "敌方空中打击群出动" (second wave, user 10-23): a taller band high above a cloud sea with sun glare. Far
 *    up, a bomber stream of three vics (nine) in true perspective, spread near / middle / far, flies left to right
 *    towards a vanishing point, four converging contrails each, further ones hazed into the sky. Far below on the cloud
 *    tops a fighter two-ship on afterburner rips past the same way; the wingman, a ship length back and stepped up, flies
 *    a barrel roll round the flight line (up and over, then swinging in so close the band crops it). The altitude gap is
 *    the point. The scene shakes as they cross (the text stays still); near wisps in front.
 * Raid cut-in "敌方轰炸机群临空" (made for the third wave, kept for a later one - the user's third wave is about AGMs):
 *    one continuous ground-level shot at dusk under an ash-red sky. A three-ship bomber formation comes straight at the
 *    lens from the horizon in true perspective (tiny and head-on at first, rushing in at the end); bombs fall ahead of it,
 *    so the carpet of blasts walks towards the camera - far ones small, near ones big, each a flash, a fireball, a dust
 *    ring, a lingering fire and smoke column; flak pops in the sky; the shake grows with every nearer blast, and the lead
 *    bomber roars overhead, out the top.
 * AGM-upgrade cut-in "敌方已获得批准更换高级装备" (third wave, user 10-23: helicopters and bombers now carry AGMs; "take the six
 *    black rockets off, move them away, a quad Hellfire comes in from there and mounts; the bomber swaps its bombs for
 *    missiles likewise"): two loadout swaps in flight. Beat 1 tracks along an attack helicopter's stub wing, ground and
 *    wisps streaming past, rotor shadow flicking: the rocket rack is bracketed, unclips and slides off down and back, a
 *    Hellfire quad slides in along the same line, lifts onto the pylon and snaps home (white flash, jolt), its seekers
 *    arm one by one. A hard glitch cut, then beat 2 under a bomber's wing: the iron-bomb rack out, a big AGM in, armed.
 * Final-wave cut-in "敌方已获得战术武器支援" (user 10-24: the enemy now has anti-radiation missiles and tactical nuclear
 *    support; the approval first, then the ARM on the left and the nuke on the right): night. A desk under a lamp: a
 *    stack of reports, the top one's approval box ticked in red by a pen that comes in and lifts away ("RELEASE REQUEST /
 *    PENDING → APPROVED"). A hard cut to a split screen. Left: a fighter in pure side view, the camera pushes in on the
 *    anti-radiation missile on its pylon; radar waves sweep in from an emitter off to the lower right, the seeker picks
 *    them up and locks ("ARM / EMITTER DETECTED → LOCK") while two badges at its seeker head show its interchangeable
 *    modules (above: a radar dish struck through with a red X - anti-radiation; below: a radiation trefoil turning,
 *    breathing a red glow and flashing - nuclear); the missile drops and fires away ("LAUNCH"), the camera eases
 *    back to the empty pylon. Right: the skyline, "TAC-NUC SUPPORT / T-3 T-2 T-1", a detonation - white-out spilling into
 *    the left half, a fireball climbing into a mushroom cloud with a condensation ring and base surge, and the dust shock
 *    wall rolling in at the lens with the heaviest shake of the set.
 * Side-mission-failed cut-in "支线任务失败 · 敌方提高支援预算" (user 10-24: the enemy raises its support budget - a command
 *    map table with pieces pushed onto it by the nodes, and the report signing): the budget request ticked APPROVED on
 *    the desk (a six-item checklist down the left margin, ticked one by one), then a hard cut to the plotting table from
 *    above under a lamp (sea, coast, contours, grid, one big red node): a long rake pushes three heaps of red pieces onto
 *    the node from the left, the right and below in turn; as each lands the table knocks, a third of a grease-pencil ring
 *    goes round the node and "+n" pops by the heap, while "SUPPORT BUDGET" counts up.
 * Side-mission-complete cut-in "支线任务完成 · 敌方支援受挫" (user 10-24: the enemy's support set back - a new design, not
 *    the failure's mirror; accented amber): our targeting pod's white-hot picture looking down on a road, the camera
 *    slowly orbiting; a four-truck supply convoy (canvas-topped cargo trucks and a fuel tanker) drives along it, the crosshair slews onto the lead truck and the track
 *    box locks ("SUPPLY CONVOY / TRACKING → LASING", "TTI 3 2 1"); the bomb lands - a sensor white-out and a shock ring -
 *    then secondary blasts run down the convoy, each truck left a white-hot burning wreck trailing grey smoke, the picture
 *    jolting with each; "SPLASH", "DESTROYED", "ENEMY SUPPORT" counting down to -35%.
 * War-zone side-mission cut-in "支线任务 · 轰炸战区" (user 10-24: a C-17 flies over dropping supplies, a T-72 below
 *    traverses its turret, with a close-up on the T-72; accented amber): late afternoon, a wide shot of the C-17 crossing
 *    low with its ramp open, three pallets rolling out, chutes opening, a small T-72 traversing below ("SIDE MISSION /
 *    ZONE RESUPPLY"); a hard cut to a low close-up of the T-72 side-on filling the band, exhaust smoking, chutes landing
 *    behind: its turret swings round until the gun points almost at the lens and stops with a jolt ("T-72 x3 / ARMOR
 *    ACTIVE", "STRIKE THE ZONE").
 * Animation only for now: the contest server logic feeds it through the static calls below; /contesthud demo plays a script.
 * Every look-and-feel constant is in the block right below, for tuning.
 */
public final class ContestHud {
    /* ---------------- look and feel (tune here) ---------------- */
    static final int W = 0xE9EEF0, W2 = 0x97A3AB, AMB = 0xFFB547, HOS = 0xFF4A3D, TRN = 0xF2C94C, SHADE = 0x060A0E;
    /** Banner top, wave clock top, roster right margin / width / row height, edge band insets (GUI px). */
    static final double BANNER_Y = 64, WAVE_Y = 6, ROSTER_MARGIN = 10, ROSTER_W = 104, ROSTER_ROW = 10, EDGE_SIDE = 40, EDGE_TOP = 74, EDGE_BOTTOM = 52;
    /** Banner hold, wave-clock shrink delay, roster fold delay, red-clock threshold (s). */
    static final double BANNER_OUT = 3.4, WAVE_COMPACT_AFTER = 8, ROSTER_FOLD_AFTER = 10, LATE_S = 30;
    /** Heat: edge glow depth (px), level-up pulse peak, steady heartbeat at level 4 / 5, callout top (px) and hold (s). */
    static final double HEAT_EDGE = 70, HEAT_PULSE = .4, HEAT_STEADY_4 = .06, HEAT_STEADY_5 = .1, CALLOUT_Y = 40, CALLOUT_HOLD = 2.1;
    static final int HEAT = 0xFF281E;
    /** Frontline cut-in: band top, width, height (px) and length (s); sky colours top → horizon. */
    static final double FRONT_Y = 56, FRONT_W = 390, FRONT_H = 64, FRONT_LEN = 4.6;
    static final int[] FRONT_SKY = {0x14090A, 0x4A1A0E, 0x9A4416, 0xB8561A};
    /** Strike cut-in length (s) and sky colours top → cloud sea. */
    static final double STRIKE_LEN = 4.8;
    static final int[] STRIKE_SKY = {0x0E1724, 0x2C4560, 0x7B95AD, 0xA9BCCC};
    /**
     * Raid cut-in "敌方轰炸机群临空" (spare, not in the demo): length (s), sky colours top → horizon, and the shot in world units (camera
     * at the origin looking +z): focal, sprite scale × depth, start depth, closing speed, bomber altitude, camera height above
     * the ground, bomb fall time. RAID: lead and wingmen {x, depth behind, release offset (s)}. FLAK: {time, x from centre,
     * px above the horizon}.
     */
    static final double RAID_LEN = 5.2, RAID_H = 92, RF = 300, RK = 460, RZ0 = 2000, RV = 480, RALT = 24, RCAM = 14, RTAU = .6;
    static final int[] RAID_SKY = {0x0F0C0F, 0x2B2024, 0x5E3A2E, 0x93502C};
    static final double[][] RAID = {{0, 0, 0}, {-70, 60, .06}, {70, 60, .11}};
    static final double[][] FLAK = {{.3, -140, 40}, {.7, 90, 30}, {1, -40, 48}, {1.3, 150, 22}, {1.6, -170, 28}, {1.9, 30, 36}, {2.2, 120, 44},
            {2.5, -90, 20}, {2.8, 170, 34}, {3.1, -20, 26}, {3.4, 60, 46}, {3.7, -130, 38}};
    /** The bomber head-on (x span, y up): round fuselage, drooping wings, four pods, tall fin, tailplane. */
    static final String[] FRONT_BMR = {"M3.2 0 C3.2 1.77 1.77 3.2 0 3.2 C-1.77 3.2 -3.2 1.77 -3.2 0 C-3.2 -1.77 -1.77 -3.2 0 -3.2 C1.77 -3.2 3.2 -1.77 3.2 0 Z", "M2.5 -1.6 L44 1.4 L44 2.4 L2.5 1 Z", "M-2.5 -1.6 L-44 1.4 L-44 2.4 L-2.5 1 Z", "M14.6 2.6 C14.6 3.48 13.88 4.2 13 4.2 C12.12 4.2 11.4 3.48 11.4 2.6 C11.4 1.72 12.12 1 13 1 C13.88 1 14.6 1.72 14.6 2.6 Z", "M-11.4 2.6 C-11.4 3.48 -12.12 4.2 -13 4.2 C-13.88 4.2 -14.6 3.48 -14.6 2.6 C-14.6 1.72 -13.88 1 -13 1 C-12.12 1 -11.4 1.72 -11.4 2.6 Z", "M28.5 3.2 C28.5 4.03 27.83 4.7 27 4.7 C26.17 4.7 25.5 4.03 25.5 3.2 C25.5 2.37 26.17 1.7 27 1.7 C27.83 1.7 28.5 2.37 28.5 3.2 Z", "M-25.5 3.2 C-25.5 4.03 -26.17 4.7 -27 4.7 C-27.83 4.7 -28.5 4.03 -28.5 3.2 C-28.5 2.37 -27.83 1.7 -27 1.7 C-26.17 1.7 -25.5 2.37 -25.5 3.2 Z", "M-.6 -3 L-.4 -15 L.4 -15 L.6 -3 Z", "M0 -2 L15 -1.4 L15 -.8 L0 -1 Z", "M0 -2 L-15 -1.4 L-15 -.8 L0 -1 Z"};
    private static final double[][] RAID_BLASTS = new double[64][3], RAID_BOMBS = new double[16][3];
    /**
     * AGM-upgrade cut-in "敌方已获得批准更换高级装备" (third wave): length (s), height, sky colours top → horizon, the hard cut (s).
     * SWAP_HELI / SWAP_BMR: the loadout swap's beats (s from the beat's start): bracket the old load, unclip, gone, slid
     * in, snapped home, first seeker armed. SWAP_DIR: off down and back, and in from there. Side views, nose +x: RKT the
     * helicopter's unguided rocket (~26 units), AGM_S the Hellfire (~31), IRON_BOMB the bomber's iron bomb (~35), AGM_L its big
     * AGM (~60) with wings and fins; the seeker domes light up when armed.
     */
    static final double ARM_LEN = 5.6, ARM_H = 92, ARM_CUT = 2.75;
    static final double[] SWAP_HELI = {.3, .75, 1.25, 1.75, 1.85, 1.95}, SWAP_BMR = {.2, .55, .95, 1.45, 1.55, 1.75}, SWAP_DIR = {-.85, .53};
    static final int[] ARM_SKY = {0x15171B, 0x2E3238, 0x5B5A55, 0x8C7A60};
    static final String[] RKT = {"M-12 -1 L10 -1 L13.5 0 L10 1 L-12 1 Z", "M-12 -1 L-10.2 -2.6 L-9.4 -1 Z", "M-12 1 L-10.2 2.6 L-9.4 1 Z"};
    static final String[] AGM_S = {"M-14 -1.4 L12 -1.4 C14.5 -1.4 16 -.8 16.5 0 C16 .8 14.5 1.4 12 1.4 L-14 1.4 Z", "M9 -1.4 L11 -3 L12 -3 L11.5 -1.4 Z", "M9 1.4 L11 3 L12 3 L11.5 1.4 Z",
            "M-14 -1.4 L-12 -4.2 L-10.5 -4.2 L-10 -1.4 Z", "M-14 1.4 L-12 4.2 L-10.5 4.2 L-10 1.4 Z", "M-14 -1 L-15 -.8 L-15 .8 L-14 1 Z"};
    static final String AGM_S_SEEKER = "M12 -1.4 C14.5 -1.4 16 -.8 16.5 0 C16 .8 14.5 1.4 12 1.4 Z";
    static final String[] IRON_BOMB = {"M-14 -2.6 C-6 -3.4 6 -3.4 12 -2 C15 -1 16 0 16 0 C16 0 15 1 12 2 C6 3.4 -6 3.4 -14 2.6 Z", "M-14 -2.6 L-19 -3.8 L-19 3.8 L-14 2.6 Z"};
    static final String[] AGM_L = {"M-28 -2.2 L24 -2.2 C28 -2.2 31 -1 32 0 C31 1 28 2.2 24 2.2 L-28 2.2 Z", "M-4 -2.2 L2 -2.2 L-6 -6.5 L-9 -6.5 Z", "M-4 2.2 L2 2.2 L-6 6.5 L-9 6.5 Z",
            "M-28 -2.2 L-22 -2.2 L-27 -7 L-29.5 -7 Z", "M-28 2.2 L-22 2.2 L-27 7 L-29.5 7 Z", "M-28 -1.6 L-30 -1.2 L-30 1.2 L-28 1.6 Z"};
    static final String AGM_L_SEEKER = "M24 -2.2 C28 -2.2 31 -1 32 0 C31 1 28 2.2 24 2.2 Z";
    /**
     * Final-wave cut-in "敌方已获得战术武器支援": length (s), height, the cut from the desk to the split screen (s). The split's
     * beats (s from the cut): the camera in on the ARM, the first radar wave reaching it, lock, launch, the camera back out;
     * the countdown and the detonation on the right. Night sky colours for the left (whole height) and the right (to the
     * horizon). The approval (first): TICK the red tick's tip path from the approval box's centre; the pen comes in, inks,
     * is done, is gone (s); PEN its side view, tip at the origin, body to +x (laid down-right at 35°). ARM_SHAPE the
     * anti-radiation missile, side view nose +x (~33 units), and its seeker; ARM_ON_JET where it hangs in the fighter's
     * units {x, y, scale}.
     */
    static final double NUKE_LEN = 6.9, NUKE_H = 92, NUKE_CUT = 1.7;
    static final double ARM_ZOOM_IN = .5, ARM_ZOOMED = 1.4, ARM_DETECT = 1.4, ARM_LOCK = 1.9, ARM_LAUNCH = 2.3, ARM_BACK = 2.6, ARM_OUT = 3.6, NUKE_T3 = 2, NUKE_DET = 2.9;
    static final int[] ARM_NIGHT = {0x0A0C12, 0x1A2232, 0x2E3444}, NUKE_SKY = {0x07080C, 0x121722, 0x2A2A33, 0x5A3A2C};
    static final double[][] TICK = {{-5, -1}, {-1, 4}, {11, -11}};
    static final double PEN_IN = .15, PEN_INK = .6, PEN_DONE = 1.05, PEN_OUT = 1.45;
    static final String[] PEN = {"M0 0 L6 -1.6 L6 1.6 Z", "M6 -2 L20 -2.4 L20 2.4 L6 2 Z", "M20 -2.6 L70 -2.6 C72 -2.6 73 -1.5 73 0 C73 1.5 72 2.6 70 2.6 L20 2.6 Z"};
    static final String PEN_CLIP = "M52 -2.6 L66 -4.4 L66 -3.4 L54 -2.6 Z";
    static final String[] ARM_SHAPE = {"M-15 -1.2 L13 -1.2 C15.5 -1.2 17 -.6 17.5 0 C17 .6 15.5 1.2 13 1.2 L-15 1.2 Z", "M2 -1.2 L5 -1.2 L1 -4.6 L-.5 -4.6 Z", "M2 1.2 L5 1.2 L1 4.6 L-.5 4.6 Z",
            "M-15 -1.2 L-12.5 -1.2 L-14.5 -4 L-15.8 -4 Z", "M-15 1.2 L-12.5 1.2 L-14.5 4 L-15.8 4 Z"};
    static final String ARM_SEEKER = "M13 -1.2 C15.5 -1.2 17 -.6 17.5 0 C17 .6 15.5 1.2 13 1.2 Z";
    static final double[] ARM_ON_JET = {-3, 6.4, .6};
    /** When the missile's two module badges pop in (s from the cut): the anti-radiation seeker and the nuclear warhead. */
    static final double ARM_BADGES = 1.25;
    /**
     * Side-mission-failed cut-in "支线任务失败 · 敌方提高支援预算": length (s), height, the cut from the desk to the map table
     * (s). BUDGET_NODE: the one node {x from the band centre, y from the band top}; BUDGET_PUSH: the three pushes onto it
     * from different sides {start x, y, end x, y (all from the node), pieces, start (s from the cut), the centre angle of
     * the ring third it draws (deg)}, each PUSH_LEN long; PIECE_AT: a cluster's pieces {along the push, across it}. The
     * desk's checklist: LIST_N items, ticked from LIST_START, LIST_EACH apart (s).
     */
    static final double BUDGET_LEN = 5.4, BUDGET_H = 92, BUDGET_CUT = 1.6, PUSH_LEN = .65, LIST_START = .45, LIST_EACH = .12;
    static final int LIST_N = 6;
    static final double[] BUDGET_NODE = {5, 52};
    /**
     * Side-mission-complete cut-in "支线任务完成 · 敌方支援受挫" (our targeting pod on an enemy supply convoy): length, the
     * track box slewing in and locked, lasing, the time-to-impact count, each truck's hit (s); the lead truck's place on
     * the road (0..1), its speed (/s), the spacing.
     */
    static final double WIN_LEN = 5, WIN_LOCK_IN = .2, WIN_LOCKED = .9, WIN_LASE = 1.2, WIN_TTI = 1.4, WIN_U0 = .5, WIN_SPEED = .012, WIN_GAP = .066;
    static final double[] WIN_HITS = {2.3, 2.55, 2.8, 3.05};
    static final double[][] BUDGET_PUSH = {{-235, 16, -32, 6, 4, .25, 180}, {235, 20, 32, 8, 4, 1, 0}, {-25, 85, -2, 24, 3, 1.75, 90}};
    static final double[][] PIECE_AT = {{0, 0}, {-7.4, -5.4}, {-7.4, 5.4}, {-14.8, 0}};
    /**
     * War-zone side-mission cut-in "支线任务 · 轰炸战区": length, the cut from the wide shot to the close-up, the pallets'
     * drops, the turret's traverse start and stop (s); late-afternoon sky. C17: the transport side-on, nose +x (~80 units):
     * fuselage with its upswept tail, high wing, nacelles, T-tail, gear fairing, ramp open. T72_*: the tank side-on, nose
     * +x: hull, track run, side skirt, turret dome.
     */
    static final double ZONE_LEN = 6.4, ZONE_CUT = 3, ZONE_TURN = 3.6, ZONE_TURNED = 5.2;
    static final double[] ZONE_DROPS = {.9, 1.15, 1.4};
    static final int[] ZONE_SKY = {0x2A3442, 0x4A5868, 0x8A8478, 0xB09A7A};
    static final String[] C17 = {"M-38 -2 C-30 -5 20 -6 30 -5 C36 -4.5 40 -2 41 0 C40 2 36 3.5 30 4 L-24 4 C-30 4 -34 2 -38 -2 Z", "M-6 -5.4 L14 -5.8 L13 -4.6 L-6 -4.4 Z",
            "M1 -3.4 C1 -4.4 9 -4.4 10 -3.4 L10 -.8 C9 .2 2 .2 1 -.8 Z", "M-30 -4 L-38 -20 L-31 -20 L-24 -5 Z", "M-42 -20.5 L-27 -20.5 L-28 -18.6 L-41 -18.6 Z",
            "M-6 4 L10 4 L9 6.5 L-5 6.5 Z", "M-24 4 L-33 2.5 L-36 6.5 L-26 8.2 Z"};
    static final String T72_HULL = "M-34 -3 L30 -3 L36 2 L33 7 L-32 7 L-35 2 Z", T72_TRACK = "M-30 4 L31 4 C35 4 36 8 34 11 C33 12 31 12.5 29 12.5 L-28 12.5 C-31 12.5 -34 10 -33 7 C-33 5 -32 4 -30 4 Z";
    static final String T72_SKIRT = "M-30 .5 L31 .5 L32 4.2 L-30 4.2 Z", T72_DOME = "M-10 -3 C-10 -10 -2 -12.5 6 -12.5 C14 -12.5 19 -9 19 -3 Z";
    private static final int[] HELI_CLOSE = {0, 1, 2, 3, 5};   // SIDE_HELI without its rocket pod: the swapped load goes there
    /** Strike band is taller than the frontline one: room for the altitude gap between the bomber stream and the two-ship. */
    static final double STRIKE_H = 92;
    /**
     * Bomber stream in real perspective (world units; camera at the origin looking +z, focal BF, horizon on the cloud line):
     * three vics spread near / middle / far rather than on one line - the near one big on the left, the middle one smaller
     * in the centre, the far one tiny on the right close to the horizon - each placed by where its lead starts on screen
     * {x from centre, px above the horizon, depth}; each vic is a lead and two wingmen either side {along, lateral (+ away
     * from the lens), up}. BK: sprite scale times depth.
     */
    static final double BF = 300, BK = 460, BHEAD = Math.toRadians(15), BV = 85;
    static final double[][] VICS = {{-150, 50, 650}, {-10, 59, 1100}, {115, 42, 1700}}, VIC = {{0, 0, 0}, {-120, -90, -5}, {-120, 90, 5}};
    /** The bomber from below for the perspective view: round fuselage, swept wings, four podded engines, tailplane. */
    static final String[] PLAN_BMR = {
            "M34 0 C34 -1.8 31 -3 26 -3 L-26 -2.6 C-29 -2.4 -31 -1.2 -31 0 C-31 1.2 -29 2.4 -26 2.6 L26 3 C31 3 34 1.8 34 0 Z",
            "M10 -3 L-14 -44 L-19 -44 L-8 -3 Z", "M10 3 L-14 44 L-19 44 L-8 3 Z", "M-22 -2.6 L-30 -15 L-33 -15 L-30 -2.4 Z", "M-22 2.6 L-30 15 L-33 15 L-30 2.4 Z",
            "M9 -14.6 L-1 -14.6 L-1 -11.4 L9 -11.4 Z", "M9 14.6 L-1 14.6 L-1 11.4 L9 11.4 Z", "M1 -28.6 L-9 -28.6 L-9 -25.4 L1 -25.4 Z", "M1 28.6 L-9 28.6 L-9 25.4 L1 25.4 Z"};
    static final double[][] BMR_ENGINES = {{-1, -13}, {-1, 13}, {-9, -27}, {-9, 27}};
    private static final double[][] BOMBERS = new double[9][3];
    private static final String[] CODES = {"FTR", "HEL", "BMR", "TRN"};
    private static final String[] NAMES = {"战斗机", "武装直升机", "轰炸机编队", "运输直升机"};
    private static final String GLYPHS = "#%&@$*0123456789ABCDEFX/<>";
    /** Tandem-rotor transport fuselage (48×30 icon units, nose up). */
    static final String TRANSPORT = "M21.6 4.2 C21.6 2.6 26.4 2.6 26.4 4.2 L26.4 25.8 C26.4 27.4 21.6 27.4 21.6 25.8 Z";
    /** Side-view attack helicopter for the frontline cut-in, nose right, about 52 units long. */
    static final String[] SIDE_HELI = {
            "M-6 -2 C-6 -5 -2 -6.5 3 -6.5 L12 -6.5 C17 -6.5 21 -4.5 23 -1.5 C24 0.5 22.5 2 19 2.5 L-2 3 C-5 3 -6 1 -6 -2 Z",
            "M-5 -3.2 L-24 -4.6 L-24 -2.8 L-5 0 Z", "M-23 -4.2 L-27 -10.5 L-24.6 -10.5 L-21.4 -4.4 Z",
            "M2 0.5 L12 0.5 L12 2 L2 2 Z", "M4 2 L11 2 L11 3.6 L4 3.6 Z", "M5.4 -6.5 L6.6 -6.5 L6.6 -8.6 L5.4 -8.6 Z"};
    /** Side-view fighter (nose +x, about 70 units) and its canopy; side-view four-engine bomber (about 67 units). */
    static final String[] SIDE_JET = {
            "M-28 0 L-24 -2.2 L-6 -3 L4 -3.2 L12 -5.6 L18 -5.8 L22 -3.6 L34 -1.2 L38 0 L34 1 L10 2.2 L-24 2.4 Z",
            "M-22 -2.4 L-28 -12 L-23.5 -12 L-14 -2.8 Z", "M-26 1 L-31 3 L-22 2.2 Z", "M-14 1.4 L6 1.6 L-4 4.2 L-16 3.4 Z",
            "M-28 -1.6 L-31 -1.2 L-31 1.4 L-28 1.8 Z"};
    static final String SIDE_CANOPY = "M12 -5.6 C14 -8.2 19 -8.4 22 -3.6 Z";
    /** The same fighter from above, for rolls: round fuselage (keeps its width), wings + tailplanes (span ±21), canopy. */
    static final String PLAN_BODY = "M38 0 L30 -2 L12 -2.8 L-28 -2.6 L-31 -1.8 L-31 1.8 L-28 2.6 L12 2.8 L30 2 Z";
    static final String[] PLAN_WINGS = {"M12 -2.6 L-10 -21 L-17 -21 L-13 -2.6 Z", "M12 2.6 L-10 21 L-17 21 L-13 2.6 Z",
            "M-19 -2.4 L-26 -10 L-30 -10 L-29 -2.4 Z", "M-19 2.4 L-26 10 L-30 10 L-29 2.4 Z"};
    static final String PLAN_CANOPY = "M11 0 C13 -2.2 20 -2.2 23 0 C20 2.2 13 2.2 11 0 Z";
    static final String[] SIDE_BMR = {
            "M-30 -1.5 C-30 -3 -26 -3.6 -20 -3.6 L26 -3.6 C31 -3.6 34 -2 34 0 C34 1.6 31 2.4 26 2.4 L-26 2.4 C-29 2.4 -30 1 -30 -1.5 Z",
            "M-26 -3.4 L-33 -14 L-28 -14 L-17 -3.6 Z", "M-6 0 L8 0 L3 2.4 L-10 2.4 Z", "M-6 2.4 L2 2.4 L2 4.2 L-6 4.2 Z", "M6 2.4 L13 2.4 L13 4 L6 4 Z"};
    static final List<ContestSlot> AIR = new ArrayList<>(), BOMB = new ArrayList<>();
    static final List<ContestIncoming> INCOMING = new ArrayList<>();
    /** Pending notes: {due s, pitch, 0 transport chime / 1 level-up klaxon}. */
    private static final List<double[]> CHIME = new ArrayList<>();
    private static boolean active;
    private static int level;
    private static int site;
    private static double zoneAt = -99, setbackAt = -99, budgetAt = -99, nukeAt = -99, armAt = -99, raidAt = -99, strikeAt = -99, frontAt = -99, openAt = -99, closedAt = -99, levelAt = -99, waveEnd, extendAt = -99, extendBy, lastChange = -99, slotsChange = -99, bannerAt = -99, rollAt = -99;
    private static String rollFrom = "";
    private static final java.util.Random RNG = new java.util.Random();

    private ContestHud() {}

    static double now() { return Util.getMillis() / 1000.0; }

    public static boolean active() { return active; }

    /* ---------------- data in (server packets later; /contesthud demo now) ---------------- */

    public static void open(int site, int waveSeconds) {
        double now = now();
        active = true;
        level = 1;
        levelAt = openAt = lastChange = now;
        waveEnd = now + waveSeconds;
        extendAt = -99;
        rollAt = -99;
        INCOMING.clear();
        bannerAt = now;
        ContestHud.site = site;
    }

    /** Remember the clock as shown, so the digits that change roll. */
    private static void roll(double now) { rollFrom = clock(waveEnd - now); rollAt = now; }

    /** "敌方前线部队开始行动" cut-in. */
    public static void frontline() { frontAt = now(); }

    /** "敌方空中打击群出动" cut-in (second wave). */
    public static void strike() { strikeAt = now(); }

    /** "敌方轰炸机群临空" cut-in (third wave). */
    public static void raid() { raidAt = now(); }

    /** "敌方已获得批准更换高级装备" cut-in (third wave: helicopters and bombers now carry AGMs). */
    public static void arm() { armAt = now(); }

    /** "敌方已获得战术武器支援" cut-in (final wave: anti-radiation missiles, the release approved, a tactical nuclear strike). */
    public static void nuclear() { nukeAt = now(); }

    /** "支线任务失败 · 敌方提高支援预算" cut-in (a side mission failed: the enemy raises its support budget). */
    public static void budget() { budgetAt = now(); }

    /** "支线任务完成 · 敌方支援受挫" cut-in (a side mission completed: the enemy's support is set back). */
    public static void setback() { setbackAt = now(); }

    /** "支线任务 · 轰炸战区" cut-in (a side mission: strike the war zone the enemy is resupplying). */
    public static void warZone() { zoneAt = now(); }

    public static void close() {
        if (!active) return;
        active = false;
        closedAt = now();
    }

    /** Level 1-5 and the time left in this wave; a higher level blinks its new cell. */
    public static void setWave(int newLevel, int remainSeconds) {
        double now = now();
        newLevel = Mth.clamp(newLevel, 1, 5);
        roll(now);
        if (newLevel > level) {
            levelAt = now;
            for (int k = 0; k < 6; k++) CHIME.add(new double[]{now + .22 * k, k % 2 == 0 ? .63 : .5, 1});   // klaxon: three low two-tone blasts
        }
        level = newLevel;
        waveEnd = now + remainSeconds;
        lastChange = now;
    }

    public static void levelUp(int waveSeconds) { setWave(level + 1, waveSeconds); }

    public static void extend(int seconds) {
        double now = now();
        roll(now);
        waveEnd += seconds;
        extendAt = lastChange = now;
        extendBy = seconds;
    }

    public static void clearSlots() { AIR.clear(); BOMB.clear(); slotsChange = now(); }

    public static void addSlot(boolean bomber, int kind, double cooldownS) {
        double now = now();
        ContestSlot s = new ContestSlot(kind, now, cooldownS);
        s.added = now;
        (bomber ? BOMB : AIR).add(s);
        slotsChange = now;
    }

    public static void fillSlot(boolean bomber, int index, int kind) {
        List<ContestSlot> row = bomber ? BOMB : AIR;
        if (index < 0 || index >= row.size()) return;
        ContestSlot s = row.get(index);
        s.kind = kind;
        s.filled = slotsChange = now();
    }

    public static void emptySlot(boolean bomber, int index, double cooldownS) {
        List<ContestSlot> row = bomber ? BOMB : AIR;
        if (index < 0 || index >= row.size()) return;
        ContestSlot s = row.get(index);
        double now = now();
        s.kind = ContestSlot.EMPTY;
        s.cd0 = now;
        s.cd1 = now + cooldownS;
        slotsChange = now;
    }

    /** A group heading in: world position and ground velocity (m, m/s), shown for lifeS unless refreshed. */
    public static void incoming(int kind, int count, double x, double z, double vx, double vz, double lifeS) {
        double now = now();
        for (ContestIncoming i : INCOMING) {
            if (i.kind == kind && now < i.until) { i.count = count; i.set(x, z, vx, vz, now, lifeS); return; }
        }
        INCOMING.removeIf(i -> i.kind == kind);
        INCOMING.add(new ContestIncoming(kind, count, x, z, vx, vz, now, lifeS));
        if (kind == ContestIncoming.TRANSPORT) {
            for (int k = 0; k < 4; k++) CHIME.add(new double[]{now + .16 * k, k % 2 == 0 ? 1.0 : 1.335, 0});
        }
    }

    public static void clear() {
        active = false;
        closedAt = bannerAt = frontAt = strikeAt = raidAt = armAt = nukeAt = budgetAt = setbackAt = zoneAt = -99;
        AIR.clear(); BOMB.clear(); INCOMING.clear(); CHIME.clear();
    }

    /** Client tick: the transport chime and the klaxon play even with the HUD hidden. */
    static void tick() {
        if (CHIME.isEmpty()) return;
        double now = now();
        for (Iterator<double[]> it = CHIME.iterator(); it.hasNext(); ) {
            double[] n = it.next();
            if (now < n[0]) continue;
            boolean klaxon = n[2] > 0;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    (klaxon ? SoundEvents.NOTE_BLOCK_BASS : SoundEvents.NOTE_BLOCK_BIT).value(), (float) n[1], klaxon ? 1f : .55f));
            it.remove();
        }
    }

    /* ---------------- drawing ---------------- */

    /** Overlay layer (campaign_contest), between the stronghold panel and the kill notice. */
    public static void render(GuiGraphics g, int w, int h) {
        double now = now();
        if (!active && now - closedAt > .5 && INCOMING.isEmpty() && now - frontAt > FRONT_LEN && now - strikeAt > STRIKE_LEN && now - raidAt > RAID_LEN && now - armAt > ARM_LEN && now - nukeAt > NUKE_LEN && now - budgetAt > BUDGET_LEN && now - setbackAt > WIN_LEN && now - zoneAt > ZONE_LEN) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        Font font = mc.font;
        int bottom = 0;
        vignette(g, now, w, h, minPx);
        bottom = Math.max(bottom, wave(g, font, now, w, minPx));
        slots(g, font, now, w, minPx);
        incoming(g, font, mc, now, w, h, minPx);
        bottom = Math.max(bottom, callout(g, font, now, w, minPx));
        bottom = Math.max(bottom, banner(g, font, now, w, minPx));
        bottom = Math.max(bottom, frontCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, strikeCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, raidCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, armCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, nukeCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, budgetCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, setbackCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, zoneCut(g, font, now, w, minPx));
        if (bottom > 0) CampaignFrontHud.bottom = Math.max(CampaignFrontHud.bottom, bottom);   // the kill notice stacks below
    }

    /** H1: returns its bottom edge while shown. */
    private static int banner(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - bannerAt;
        if (t < 0 || t > BANNER_OUT + .35) return 0;
        String title = "据点 #" + site, sub = "已摧毁据点武器 · 开始争夺此据点";
        double cx = w / 2.0, y = BANNER_Y, out = seg(t, BANNER_OUT, BANNER_OUT + .3);
        float al = (float) (seg(t, 0, .06) * (1 - out) * flicker(t, BANNER_OUT, BANNER_OUT + .3));
        if (al <= .02f) return 0;
        double tw = width(font, title, 18, 0), ext = outCubic(seg(t, 0, .3)) * (1 - ease(out)), g0 = tw / 2 + 14, len = 130 * ext;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        band(c, cx - 200, cx + 200, y - 6, y + 44, .5f * (float) ext, false);   // soft dark band so the text reads over sky
        c.line(cx - g0, y + 17, cx - g0 - len, y + 17, .6, W, 1f);
        c.line(cx + g0, y + 17, cx + g0 + len, y + 17, .6, W, 1f);
        if (len > 4) {
            c.line(cx - g0 - len, y + 14, cx - g0 - len, y + 20, .6, W, 1f);
            c.line(cx + g0 + len, y + 14, cx + g0 + len, y + 20, .6, W, 1f);
        }
        double hot = 1 - seg(t, .05, .3);
        if (hot > 0) c.line(cx - 220 * ext, y + 17, cx + 220 * ext, y + 17, .4, 0xFFFFFF, (float) hot);
        brackets(c, cx, y + 17.5, tw / 2 + 7, 11, W, (float) seg(t, .15, .3));
        c.end();
        text(g, font, decode("ZONE CONTESTED", t - .05, .35), cx, y, 6, W2, al, 1, 1.6);
        text(g, font, decode(title, t - .1, .45), cx, y + 8, 18, W, al, 1, 0);
        int n = (int) Math.floor(sub.length() * seg(t, .45, .85));
        String typed = sub.substring(0, n) + (n > 0 && n < sub.length() && ((int) Math.floor(t * 14)) % 2 == 1 ? "_" : "");
        text(g, font, typed, cx - width(font, sub, 7.5, 0) / 2, y + 31, 7.5, AMB, al, 0, 0);
        return (int) Math.ceil(y + 42);
    }

    /** H2: returns its bottom edge while shown. */
    private static int wave(GuiGraphics g, Font font, double now, int w, float minPx) {
        double shown = active ? seg(now - openAt, .1, .3) : 1 - seg(now - closedAt, 0, .3);
        if (shown <= 0) return 0;
        double compact = ease(seg(now - lastChange, WAVE_COMPACT_AFTER, WAVE_COMPACT_AFTER + .6));
        float sc = (float) lerp(1, .85, compact), al = (float) (lerp(1, .7, compact) * shown * flicker(now - openAt, .1, .3));
        double bt0 = now - levelAt, shake = level > 1 && bt0 < .45 ? (RNG.nextDouble() - .5) * 5 * (1 - bt0 / .45) : 0;   // jolts on a level up
        float cx = (float) (w / 2.0 + shake), y = (float) WAVE_Y;
        g.pose().pushPose();
        g.pose().translate(cx, y, 0); g.pose().scale(sc, sc, 1); g.pose().translate(-cx, -y, 0);
        double remain = Math.max(0, waveEnd - now), et = now - extendAt, bt = now - levelAt;
        boolean late = remain < LATE_S;
        double R5 = 4.6, gap = 11, total = 4 * gap, bx = cx - total / 2, by = y + 22;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx / Math.max(.1f, sc));
        c.begin();
        c.alpha = al;
        band(c, cx - 80, cx + 80, y - 4, y + 32, .42f, false);
        for (int i = 0; i < 5; i++) {   // 局势烈度: the new star slams in red and flickers
            double sx = bx + i * gap;
            boolean fresh = i == level - 1 && level > 1 && bt < .75;
            if (i >= level) { double[] st = star(sx, by, R5); c.fill(st, W2, .06f); c.stroke(st, true, .45, W2, .55f); continue; }
            if (fresh) {
                double[] st = star(sx, by, R5 * (1 + .9 * (1 - outCubic(seg(bt, 0, .15)))));
                if (bt < .15 || ((int) Math.floor((bt - .15) / .08)) % 2 == 0) { c.fill(st, HOS, 1f); c.stroke(st, true, .5, HOS, 1f); }
                else { c.fill(st, W2, .06f); c.stroke(st, true, .45, W2, .55f); }
                continue;
            }
            double[] st = star(sx, by, R5);
            c.fill(st, levelCol(level), .95f);
            c.stroke(st, true, .45, levelCol(level), 1f);
        }
        if (et < 1.8) {
            double ex = cx + width(font, "00:00", 13, 0) / 2 + 8 + 4 * outCubic(seg(et, 0, .3));
            brackets(c, ex + 17, y + 7.5, 20, 6.5, AMB, (float) (1 - seg(et, 1.2, 1.8)));
        }
        c.end();
        // the clock: changed digits roll; amber after an extension, red with a blinking colon near the end
        String str = clock(remain);
        if (late && ((int) Math.floor(now * 2)) % 2 == 1) str = str.replace(':', ' ');
        int col = et < 1.2 ? AMB : late ? HOS : levelCol(level);
        double size = 13, tw = width(font, "00:00", size, 0), x = cx - tw / 2, rp = seg(now - rollAt, 0, .32);
        g.enableScissor((int) Math.floor(x - 4), (int) Math.floor(y - 1), (int) Math.ceil(x + tw + 4), (int) Math.ceil(y + 15));
        for (int i = 0; i < str.length(); i++) {
            String ch = str.substring(i, i + 1);
            if (rp < 1 && i < rollFrom.length() && rollFrom.charAt(i) != str.charAt(i)) {
                double e = outCubic(rp);
                text(g, font, rollFrom.substring(i, i + 1), x, y - 14 * e, size, col, al * (float) (1 - e), 0, 0);
                text(g, font, ch, x, y + 14 * (1 - e), size, col, al * (float) e, 0, 0);
            } else text(g, font, ch, x, y, size, col, al, 0, 0);
            x += width(font, ch, size, 0);
        }
        g.disableScissor();   // scissor is in screen space: only correct at full size, the roll is short and happens on a change (full size)
        if (et < 1.8) text(g, font, decode("+" + clock(extendBy), et, .3), cx + tw / 2 + 8 + 4 * outCubic(seg(et, 0, .3)), y + 3, 8, AMB, al * (float) (1 - seg(et, 1.2, 1.8)), 0, 0);
        text(g, font, "局势烈度", bx - R5 - 6, by - 3.8, 6.5, W2, al, 2, 0);
        text(g, font, Math.max(1, level) + "/5", bx + total + R5 + 6, by - 3.4, 6.5, levelCol(level), al, 0, 0);
        g.pose().popPose();
        return (int) Math.ceil(y + 32 * sc);
    }

    static int levelCol(int l) { return l >= 5 ? HOS : l >= 3 ? AMB : W; }

    /** Heat: red edge pulses on a level up, a heartbeat that stays from level 4. */
    private static void vignette(GuiGraphics g, double now, int w, int h, float minPx) {
        if (!active) return;
        double bt = now - levelAt, a = 0;
        if (level > 1) a = HEAT_PULSE * Math.max(0, Math.sin(Math.PI * seg(bt, 0, .45))) + HEAT_PULSE * .75 * Math.max(0, Math.sin(Math.PI * seg(bt, .5, 1)));
        if (level >= 4) a = Math.max(a, (level >= 5 ? HEAT_STEADY_5 : HEAT_STEADY_4) * (1 + .8 * (.5 + .5 * Math.sin(now * 2 * Math.PI / 1.2))));
        if (a <= .005) return;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        int n = 14;
        double d = HEAT_EDGE;
        for (int i = 0; i < n; i++) {
            double u = i / (double) n, st = d / n, k = (1 - (i + .5) / n);
            float al = (float) (a * k * k);
            c.fill(rect(0, u * d, w, st + .01), HEAT, al);
            c.fill(rect(0, h - u * d - st, w, st + .01), HEAT, al);
            c.fill(rect(u * d, 0, st + .01, h), HEAT, al);
            c.fill(rect(w - u * d - st, 0, st + .01, h), HEAT, al);
        }
        c.end();
    }

    /** Heat: "THREAT LEVEL n" slams down under the clock on a level up; returns its bottom edge while shown. */
    private static int callout(GuiGraphics g, Font font, double now, int w, float minPx) {
        if (!active || level < 2) return 0;
        double bt = now - levelAt;
        if (bt > CALLOUT_HOLD + .3) return 0;
        float al = (float) ((1 - seg(bt, CALLOUT_HOLD, CALLOUT_HOLD + .3)) * flicker(bt, .12, .4) * flicker(bt, CALLOUT_HOLD, CALLOUT_HOLD + .3));
        if (al <= .02f) return 0;
        float cx = w / 2f, y = (float) CALLOUT_Y, slam = (float) (1 + .7 * (1 - outCubic(seg(bt, 0, .12))));
        double ext = outCubic(seg(bt, .05, .35));
        String big = "THREAT LEVEL " + level;
        double bw = width(font, big, 11, 2.5);
        g.pose().pushPose();
        g.pose().translate(cx, y + 8, 0); g.pose().scale(slam, slam, 1); g.pose().translate(-cx, -y - 8, 0);
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx / slam);
        c.begin();
        c.alpha = al;
        for (int i = 0; i < 16; i++) {   // dark red band, fading at both ends
            double u = (i + .5) / 16;
            c.fill(rect(cx - 170 + 340.0 * i / 16, y - 5, 340.0 / 16 + .01, 34), 0x280402, (float) (.6 * (1 - Math.abs(u * 2 - 1))));
        }
        c.line(cx - bw / 2 - 10, y + 7, cx - bw / 2 - 10 - 90 * ext, y + 7, .7, HOS, 1f);
        c.line(cx + bw / 2 + 10, y + 7, cx + bw / 2 + 10 + 90 * ext, y + 7, .7, HOS, 1f);
        for (int i = 0; i < level; i++) {   // one star per level, the new one blinking
            double tx = cx - (level - 1) * 5.5 + i * 11;
            boolean dim = i == level - 1 && bt < .6 && ((int) Math.floor(bt * 12)) % 2 == 1;
            c.fill(star(tx, y + 25, 3.6), HOS, dim ? .2f : .95f);
        }
        c.end();
        text(g, font, big, cx, y + 1, 11, HOS, al, 1, 2.5);
        text(g, font, "局势烈度升级 · " + level + " 星", cx, y + 13.5, 7, W, al, 1, 0);
        g.pose().popPose();
        return (int) Math.ceil(y + 30);
    }

    /** Frontline cut-in; returns its bottom edge while shown. */
    private static int frontCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - frontAt, D = FRONT_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = FRONT_H, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double pan = 26 - 52 * seg(t, 0, D), zoom = 1.12 - .12 * ease(seg(t, 0, D));
        // the near one passing right by the lens: the scene (not the text) buffets, peaking as it crosses the middle
        double bell = Math.exp(-Math.pow((t - 2.3) / .55, 2));
        double shx = 3.2 * bell * (Math.sin(t * 41) + .6 * Math.sin(t * 67 + 1.7)), shy = 2.4 * bell * (Math.sin(t * 47 + .5) + .6 * Math.sin(t * 59 + 2.3));
        double roll = .6 * Math.sin(t * 1.3) + .9 * bell * Math.sin(t * 29 + .8), drift = .8 * Math.sin(t * 1.7);   // handheld + buffet
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, bh, FRONT_SKY, al);   // dusk sky, fading at both ends
        c.push();
        c.translate(cx + shx, mid + shy + drift); c.rotate(roll); c.scale(zoom + .03 * bell); c.translate(-cx, -mid);   // camera: slow push-in
        c.alpha = al;
        hills(c, cx, pan, y + bh, .2, 22, 8, .3, 0x160A0A, .6f);
        hills(c, cx, pan, y + bh, .5, 30, 12, 2.1, 0x070404, .8f);
        // {depth, height in the band, speed px/s, start x, alpha, phase}: far small and slow → near big, fast and close
        double[][] helis = {{.36, .66, 52, -150, .85, .4}, {.7, .48, 105, -250, .95, 1.3}, {2.8, .8, 330, -760, 1, 2.1}};
        int[] body = {0x2A120C, 0x140806, 0x040202}, rim = {0xA34A1C, 0xD4682A, 0xFF8A3A};
        for (int k = 0; k < 3; k++) {
            double[] hz = helis[k];
            double dep = hz[0], hx = cx + hz[3] + hz[2] * t + pan * dep;
            double hy = y + bh * hz[1] + Math.sin(t * 1.6 + hz[5]) * 1.2 * dep - (k == 1 ? 6 * ease(seg(t, 1, 4)) : 0);
            double pitch = 4 + 2 * Math.sin(t * 1.9 + hz[5]), bank = k == 2 ? 1 - .12 * Math.sin(Math.PI * seg(t, 1.5, 3.1)) : 1;
            c.push();
            c.translate(hx, hy); c.rotate(pitch); c.scale(dep, dep * bank);
            sideHeli(c, now, body[k], rim[k], (float) hz[4], hz[5]);
            c.pop();
        }
        c.pop();
        c.end();
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "ENEMY FRONTLINE ADVANCING", "敌方前线部队开始行动");
        return (int) Math.ceil(y + bh);
    }

    /** Strike cut-in; returns its bottom edge while shown. */
    private static int strikeCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - strikeAt, D = STRIKE_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = STRIKE_H, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double pan = 20 - 40 * seg(t, 0, D), zoom = 1.1 - .1 * ease(seg(t, 0, D));   // camera trucks along with the formation
        double bell = Math.min(1, Math.exp(-Math.pow((t - 1.95) / .4, 2)) + .8 * Math.exp(-Math.pow((t - 2.58) / .35, 2)));   // leader crossing, then the rolling wingman swinging in close: the scene (not the text) shakes
        double shx = 4 * bell * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = 3 * bell * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        double roll = .5 * Math.sin(t * 1.1) + 1.2 * bell * Math.sin(t * 37), drift = .7 * Math.sin(t * 1.5);
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, bh, STRIKE_SKY, al);
        c.push();
        c.translate(cx + shx, mid + shy + drift); c.rotate(roll); c.scale(zoom + .04 * bell); c.translate(-cx, -mid);
        c.alpha = al;
        for (int i = 14; i >= 1; i--) c.fill(ThreatCanvas.circle(cx + 120 + pan * .1, y + 10, 2.6 * i, 2.6 * i), 0xFFF1CF, .028f);   // sun glare
        for (int k = -1; k < 14; k++) puff(c, cx - 230 + k * 36 + pan * .15, y + bh + 2, 13 + 4 * Math.abs(Math.sin(k * 1.9)), 0xD6DEE8, .7f, k);   // cloud sea
        for (int k = 0; k < 5; k++) puff(c, cx - 200 + k * 100 + pan * .3, y + 56 + 3 * Math.sin(k * 2.3), 8 + 3 * (k % 2), 0xB7C4D2, .22f, k + 9);   // thin layer between the two altitudes
        bombers(c, cx, y + 92, t, pan * .2);   // horizon on the cloud line
        // fighter two-ship low on the cloud tops, same heading: wingman about a ship length back and stepped up (a bit further)
        double climb = 6 * ease(seg(t, 1.2, 2.6));
        // wingman: a barrel roll, flown round the flight line rather than on the spot: it climbs up and over (top turned to
        // the lens, further off, smaller), then swings down and in right by the lens (belly, true 1/z perspective about the
        // screen centre: twice the size and pushed outward, so the band crops it and only part of the airframe shows); it
        // swings in near the right edge and leaves the frame still mid-roll rather than rolling level first.
        // The near side of the roll sits low, past the band's bottom edge and clear of the title.
        double phi = 2 * Math.PI * ease(seg(t, 1.1, 3.3)), wk = 1 / (1 + .5 * Math.sin(phi)), wx = cx - 760 + 330 * t + pan;
        double wy = y + 64 - climb - 9 * (1 - Math.cos(phi)) + 14 * Math.max(0, -Math.sin(phi)), lx = cx - 900 + 460 * t + pan, ly = y + 82 - climb;
        if (wk < 1.4) {   // in front of the leader when it swings in close
            jet(c, cx + (wx - cx) * wk, mid + (wy - mid) * wk, 1.5 * wk, t, phi);
            jet(c, lx, ly, 2.1, t + .3, 0);
        } else {
            jet(c, lx, ly, 2.1, t + .3, 0);
            jet(c, cx + (wx - cx) * wk, mid + (wy - mid) * wk, 1.5 * wk, t, phi);
        }
        for (int k = 0; k < 3; k++) puff(c, cx - 260 + k * 230 - 160 * t + pan * 1.6, y + bh * (.3 + .28 * k), 22, 0xE8EEF5, .18f, k + 20);   // wisps in front
        c.pop();
        c.end();
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "ENEMY STRIKE PACKAGE INBOUND", "敌方空中打击群出动");
        return (int) Math.ceil(y + bh);
    }

    /**
     * The bomber stream, projected: every bomber is drawn on its own local basis (screen images of the flight line, the
     * span and the vertical), so the side profile and the planform seen from below shear and foreshorten with depth; the
     * four contrails per bomber are true 3D lines behind the engines, so they all run out of one vanishing point and widen
     * as they come back towards the lens; further bombers fade into the sky (aerial perspective).
     */
    private static void bombers(ThreatCanvas c, double cx, double hz, double t, double px) {
        double dx = Math.cos(BHEAD), dz = Math.sin(BHEAD), u = BK / BF;   // flight line, world units per sprite unit
        int n = 0;
        for (double[] v : VICS) for (double[] o : VIC) {
            double a = o[0] + BV * t, l = o[1];   // along the flight line, lateral (+ away from the lens)
            double[] b = BOMBERS[n++];
            b[0] = v[0] * v[2] / BF + a * dx - l * dz; b[1] = v[1] * v[2] / BF + o[2] + Math.sin(t * .8 + v[0] + o[0]) * .6; b[2] = v[2] + a * dz + l * dx;
        }
        for (int i = 1; i < n; i++) for (int j = i; j > 0 && BOMBERS[j][2] > BOMBERS[j - 1][2]; j--) {   // far first
            double[] tmp = BOMBERS[j]; BOMBERS[j] = BOMBERS[j - 1]; BOMBERS[j - 1] = tmp;
        }
        for (double[] b : BOMBERS) for (double[] e : BMR_ENGINES) {   // contrails first, under every bomber
            double ex = b[0] + (e[0] * dx - e[1] * dz) * u, ey = b[1] - u, ez = b[2] + (e[0] * dz + e[1] * dx) * u;
            for (int k = 0; k < 10; k++) {
                double s0 = (14 + k * 30) * u, s1 = s0 + 30 * u, z0 = ez - dz * s0, z1 = ez - dz * s1;
                double x0 = cx + px + BF * (ex - dx * s0) / z0, y0 = hz - BF * ey / z0, x1 = cx + px + BF * (ex - dx * s1) / z1, y1 = hz - BF * ey / z1;
                double w = BK / z0 * (1 + .35 * k), fade = Math.pow(1 - k / 10.0, 1.3);
                c.line(x0, y0, x1, y1, w * 3, 0xEEF3F8, (float) (.08 * fade));
                c.line(x0, y0, x1, y1, w, 0xF6F9FC, (float) (.45 * fade));
            }
        }
        for (double[] b : BOMBERS) {
            double x = b[0], yy = b[1], z = b[2], sx = cx + px + BF * x / z, sy = hz - BF * yy / z;
            double zf = z + dz * u, ax = cx + px + BF * (x + dx * u) / zf - sx, ay = hz - BF * yy / zf - sy;   // flight line
            double upy = BF * u / z;   // the vertical, pointing down the screen (sprite y is down)
            double zl = z + dx * u, lx = cx + px + BF * (x - dz * u) / zl - sx, ly = hz - BF * yy / zl - sy;   // span
            int col = mix(0x121A25, 0x4B6178, .15 + .55 * Math.min(1, Math.max(0, (z - 950) / 700)));
            c.push(); c.translate(sx, sy);
            c.push(); c.transform(ax, ay, 0, upy);   // side profile (fin up)
            for (String d : SIDE_BMR) for (double[] part : ThreatPath.of(d).parts) c.fill(part, col, .95f);
            c.pop();
            c.push(); c.transform(ax, ay, lx, ly);   // planform from below
            for (String d : PLAN_BMR) for (double[] part : ThreatPath.of(d).parts) c.fill(part, col, .95f);
            c.pop();
            c.pop();
        }
    }

    /**
     * One fighter, nose +x and slightly up, afterburner flicker, sky-lit rim. phi rolls it about its own axis: the side
     * profile projects with cos, the wings with sin (planform shows mid-roll), the round fuselage keeps its width.
     */
    private static void jet(ThreatCanvas c, double x, double y, double s, double t, double phi) {
        double fl = 8 + 4 * Math.abs(Math.sin(t * 43)), cs = Math.cos(phi), sn = Math.sin(phi);
        c.push();
        c.translate(x, y); c.rotate(-3); c.scale(s);
        c.fill(new double[]{-31, -1.2, -31 - fl, 0, -31, 1.4}, 0xFFB15C, .9f);
        c.fill(new double[]{-31, -.6, -31 - fl * .55, 0, -31, .8}, 0xFFF1C4, 1f);
        c.push(); c.translate(0, -.7);
        jetShape(c, cs, sn, 0xE9F1FF, .55f);   // sky-lit rim
        c.pop();
        jetShape(c, cs, sn, 0x0B0F15, 1f);
        if (Math.abs(cs) > .02) {
            c.push(); c.scale(1, cs);
            for (double[] part : ThreatPath.of(SIDE_CANOPY).parts) c.fill(part, 0x2B3A4C, 1f);
            c.pop();
        }
        if (sn > .02) for (double[] part : ThreatPath.of(PLAN_CANOPY).parts) c.fill(part, 0x2B3A4C, (float) Math.min(1, sn * 1.4));   // top turned to the lens
        c.pop();
    }

    private static void jetShape(ThreatCanvas c, double cs, double sn, int col, float al) {
        for (double[] part : ThreatPath.of(SIDE_JET[4]).parts) c.fill(part, col, al);
        if (Math.abs(sn) > .02) {
            for (double[] part : ThreatPath.of(PLAN_BODY).parts) c.fill(part, col, al);
            c.push(); c.scale(1, sn);
            for (String d : PLAN_WINGS) for (double[] part : ThreatPath.of(d).parts) c.fill(part, col, al);
            c.pop();
        }
        if (Math.abs(cs) > .02) {
            c.push(); c.scale(1, cs);
            for (int i = 0; i < 4; i++) for (double[] part : ThreatPath.of(SIDE_JET[i]).parts) c.fill(part, col, al);
            c.pop();
        }
    }

    /** Raid cut-in; returns its bottom edge while shown. */
    private static int raidCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - raidAt, D = RAID_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = RAID_H, y = FRONT_Y, mid = y + bh / 2, hz = y + 58;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        // the stick of bombs from each bomber: falling ones and landed blasts {x, depth, age}; nearer blasts shake harder
        double gr = 2 * (RALT + RCAM) / (RTAU * RTAU), amp = 0;
        int nb = 0, nx = 0;
        boolean nearHit = false;
        for (double[] b : RAID) for (int i = 0; ; i++) {
            double tr = .5 + i * .18 + b[2], zr = RZ0 + b[1] - RV * tr, zl = zr - RV * RTAU;
            if (zl < 170 || tr > t) break;
            double bx = b[0] + 8 * Math.sin(i * 7.3 + b[0]), tau = t - tr;
            if (tau < RTAU) {
                if (nb < RAID_BOMBS.length) { double[] o = RAID_BOMBS[nb++]; o[0] = bx; o[1] = RALT - .5 * gr * tau * tau; o[2] = zr - RV * tau; }
            } else if (nx < RAID_BLASTS.length) {
                double a = tau - RTAU;
                double[] o = RAID_BLASTS[nx++]; o[0] = bx; o[1] = zl; o[2] = a;
                if (a < .6) amp += 200 / zl * (1 - a / .6);
                if (zl < 380 && a < .1) nearHit = true;
            }
        }
        for (int i = 1; i < nx; i++) for (int j = i; j > 0 && RAID_BLASTS[j][1] > RAID_BLASTS[j - 1][1]; j--) {   // far first
            double[] tmp = RAID_BLASTS[j]; RAID_BLASTS[j] = RAID_BLASTS[j - 1]; RAID_BLASTS[j - 1] = tmp;
        }
        amp = Math.min(5, amp + 3 * Math.exp(-Math.pow((t - 3.95) / .3, 2)));   // + the lead roaring overhead
        double pan = 10 - 20 * seg(t, 0, D), zoom = 1.06 - .06 * ease(seg(t, 0, D)), px = pan * .3;
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = .8 * amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        double roll = .4 * Math.sin(t * 1.2) + .25 * amp * Math.sin(t * 37), drift = .6 * Math.sin(t * 1.4);
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, hz - y, RAID_SKY, al);
        c.push();
        c.translate(cx + shx, mid + shy + drift); c.rotate(roll); c.scale(zoom); c.translate(-cx, -mid);
        c.alpha = al;
        c.fill(ThreatCanvas.circle(cx + px, hz, 230, 9), 0xFF6A2A, (float) (.12 + .12 * Math.min(1, nx / 20.0)));   // fires along the horizon
        for (double[] fk : FLAK) {   // flak: a spark, then a dark puff that hangs
            double a = t - fk[0];
            if (a < 0 || a > 1.6) continue;
            double x = cx + fk[1] + pan * .2, yy = hz - fk[2];
            if (a < .08) c.fill(ThreatCanvas.circle(x, yy, 3, 3), 0xFFD27A, (float) (1 - a / .08));
            for (int j = 0; j < 3; j++) {
                double r = (1.6 + 3.4 * outCubic(Math.min(1, a / .5))) * (1 - j * .2);
                c.fill(ThreatCanvas.circle(x + (j - 1) * 2.2, yy + Math.sin(j * 2.1) * 1.4, r, r), 0x1B1416, (float) (.7 * (1 - a / 1.6)));
            }
        }
        // ground: dark plain with field lines closing up into the distance, a town's skyline on the horizon
        c.fill(rect(cx - bw / 2 - 20, hz, bw + 40, bh), 0x140E0D, 1f);
        for (double z : new double[]{2400, 1300, 800, 520, 360, 260, 200}) c.fill(rect(cx - bw / 2 - 20, hz + RF * RCAM / z, bw + 40, .5), 0x7A4630, .12f);
        for (int k = -22; k <= 22; k++) {
            double bwid = 6 + 3 * Math.abs(Math.sin(k * 2.1)), hh = 1.5 + 5 * Math.abs(Math.sin(k * 1.3 + .5));
            c.fill(rect(cx + k * 9.5 + px, hz - hh, bwid, hh + .5), 0x120D0D, 1f);
        }
        c.fill(rect(cx - bw / 2 - 20, hz, bw + 40, .7), 0x6A3A24, .3f);
        for (int i = 0; i < nx; i++) {   // blasts, far first
            double bx = RAID_BLASTS[i][0], z = RAID_BLASTS[i][1], a = RAID_BLASTS[i][2];
            double gx = cx + px + RF * bx / z, gy = hz + RF * RCAM / z, sz = 2400 / z, sd = bx * 1.7 + z;
            if (a < .7) { double rx = sz * (1 + 4 * a); c.stroke(ThreatCanvas.circle(gx, gy, rx, rx * (.12 + 6 / z)), true, .6, 0xE8C9A0, (float) (.5 * (1 - a / .7))); }   // dust ring, flatter further off
            c.fill(ThreatCanvas.circle(gx, gy, sz * .9, sz * .3), 0xFF7A2A, (float) (.5 * (.6 + .4 * Math.sin(t * 23 + sd)) * Math.max(0, 1 - a / 4)));   // the ground keeps burning
            for (int j = 4; j >= 0; j--) {   // ragged smoke column that stays and leans with the wind
                double k = Math.min(1, a / 1.4), r = sz * (.5 + .22 * j) * (.35 + .65 * k) * (.85 + .3 * Math.abs(Math.sin(sd + j * 2.7)));
                c.fill(ThreatCanvas.circle(gx + (j * .25 * a + .3 * Math.sin(sd + j)) * sz, gy - sz * (.5 + .95 * j) * k - sz * .25 * a, r, r),
                        j < 2 ? 0x3A2A24 : 0x2A2022, (float) (.5 * Math.max(0, 1 - a / 7) * (1 - j * .12)));
            }
            if (a < .8) {   // fireball: a cluster of lobes, hot core, fading to dark orange
                double k = outCubic(Math.min(1, a / .35)), lift = sz * (.5 * k + .5 * a);
                for (int j = 0; j < 6; j++) {
                    double ang = sd + j * 2.4, rr = sz * (.35 + .25 * Math.abs(Math.sin(sd * 1.3 + j))) * (.5 + .9 * k);
                    c.fill(ThreatCanvas.circle(gx + Math.cos(ang) * sz * .55 * k, gy - lift - Math.abs(Math.sin(ang)) * sz * .7 * k, rr, rr), mix(0xFFB347, 0x8A2A0C, a / .8), (float) (.9 * (1 - a / .8)));
                }
                double cr = sz * .5 * (1 - a / .8) * (.6 + .4 * k);
                c.fill(ThreatCanvas.circle(gx, gy - lift, cr, cr), 0xFFF1B8, (float) (.9 * (1 - a / .8)));
            }
            if (a < .1) c.fill(ThreatCanvas.circle(gx, gy - sz * .3, sz * 1.5, sz * 1.5), 0xFFF4D6, (float) (.75 * (1 - a / .1)));   // flash
        }
        for (int i = 0; i < nb; i++) {
            double z = RAID_BOMBS[i][2], r = Math.min(2.2, Math.max(.4, 150 / z));
            c.fill(ThreatCanvas.circle(cx + px + RF * RAID_BOMBS[i][0] / z, hz - RF * RAID_BOMBS[i][1] / z, r, r), 0x0C0A0B, 1f);
        }
        // the formation, far first, nose towards the lens: head-on silhouette plus the belly opening up as it climbs overhead
        double u = RK / RF;
        for (int pass = 0; pass < 2; pass++) for (double[] b : RAID) {   // wingmen (further back) first, then the lead
            if ((b[1] > 0) != (pass == 0)) continue;
            double z = RZ0 + b[1] - RV * t;
            if (z < 30) continue;
            double sx = cx + px + RF * b[0] / z, sy = hz - RF * RALT / z, ay = (hz - RF * RALT / (z - u)) - sy, lx = RF * u / z;
            int col = mix(0x0C0A0B, 0x5E3A2E, .7 * Math.min(1, Math.max(0, (z - 300) / 1500)));
            for (int lit = 0; lit < 2; lit++) {   // rim lit orange from the fires below, then the silhouette
                double oy = lit == 0 ? .8 : 0;
                int cc = lit == 0 ? 0xFF7A3A : col;
                float ca = lit == 0 ? .45f : .97f;
                c.push(); c.translate(sx, sy + oy); c.scale(lx);
                for (String d : FRONT_BMR) for (double[] part : ThreatPath.of(d).parts) c.fill(part, cc, ca);
                c.pop();
                c.push(); c.translate(sx, sy + oy); c.transform(0, ay, lx, 0);
                for (String d : PLAN_BMR) for (double[] part : ThreatPath.of(d).parts) c.fill(part, cc, ca);
                c.pop();
            }
        }
        c.pop();
        if (nearHit) c.fill(rect(cx - bw / 2, top, bw, h), 0xFFF4D6, .12f * al);   // a near hit whites the frame
        c.end();
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "CARPET BOMBING INBOUND", "敌方轰炸机群临空");
        return (int) Math.ceil(y + bh);
    }

    /** AGM-upgrade cut-in; returns its bottom edge while shown. */
    private static int armCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - armAt, D = ARM_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = ARM_H, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        boolean two = t >= ARM_CUT;
        double bt = two ? t - ARM_CUT : t;
        double[] sw = two ? SWAP_BMR : SWAP_HELI;
        double lab = sw[0], drop = sw[1], gone = sw[2], come = sw[3], snap = sw[4], arm = sw[5];
        // where the old and the new load sit: slide 0..1 along SWAP_DIR and drop 0..1, or out of frame
        boolean oldIn = bt < gone, newIn = bt >= gone;
        double oSlide = bt < drop + .1 ? 0 : Math.pow(seg(bt, drop + .1, gone), 2), oDrop = ease(seg(bt, drop, drop + .1));
        double nSlide = bt < come ? 1 - outCubic(seg(bt, gone, come)) : 0, nDrop = 1 - ease(seg(bt, come, snap));
        double flash = bt > snap ? Math.max(0, 1 - (bt - snap) / .15) : 0;
        // shake: the helicopter's buzz / the bomber's hum, a small kick as the old load unclips, a jolt as the new one snaps home
        double amp = (two ? .3 : .45) + .8 * Math.exp(-Math.pow((bt - drop) / .06, 2)) + 1.8 * Math.exp(-Math.pow((bt - snap - .03) / .08, 2));
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        double zoom = two ? 1.04 + .04 * ease(seg(bt, 0, D - ARM_CUT)) : 1.08 - .05 * ease(seg(t, 0, ARM_CUT));
        double roll = two ? .3 * Math.sin(t * 1.3) : .6 * Math.sin(t * 2.1);
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, bh, ARM_SKY, al);
        c.push();
        c.translate(cx + shx, mid + shy); c.rotate(roll); c.scale(zoom); c.translate(-cx, -mid);
        c.alpha = al;
        double lx, ly, ex, ey;   // readout anchor and the point its leader line runs to (scene space)
        int seekers;
        String oldName, newName;
        if (!two) {
            // beat 1: ground far below and wisps streaming past (we fly right with the helicopter), the camera dollying along it
            double gx = -70 * t, gk = Math.floor(gx / 20);
            double[] gp = new double[2 * 31];
            gp[0] = cx - 260; gp[1] = y + bh + 4;
            for (int k = -14; k <= 14; k++) {
                double kk = k - gk;
                gp[2 * (k + 15)] = cx + k * 20 + gx % 20;
                gp[2 * (k + 15) + 1] = y + 74 - 7 * (.55 * Math.abs(Math.sin(kk * 1.7 + 1.3)) + .45 * (.5 + .5 * Math.sin(kk * .6 + 2.6)));
            }
            gp[60] = cx + 260; gp[61] = y + bh + 4;
            c.fill(gp, 0x3A3630, 1f);
            for (int k = 0; k < 4; k++) puff(c, ((cx + 300 + k * 170 - 380 * t) % 680 + 680) % 680 + cx - 340, y + 30 + 18 * k % 50, 16, 0xC9C6BD, .14f, k + 30);
            double s6 = 6.2, hx = cx - 60 + 70 * (1 - ease(seg(t, 0, ARM_CUT))), hy = y + 18 + 1.2 * Math.sin(t * 2.1);   // framed on the pylon: the body runs out of the top, behind the title
            double[][] noses = new double[4][];
            c.push();
            c.translate(hx, hy); c.rotate(-2 + .6 * Math.sin(t * 1.7)); c.scale(s6);
            for (int lit = 0; lit < 2; lit++) {   // warm rim from the low sun, then the airframe
                c.push(); c.translate(0, lit == 0 ? -.15 : 0);
                for (int i : HELI_CLOSE) for (double[] part : ThreatPath.of(SIDE_HELI[i]).parts) c.fill(part, lit == 0 ? 0xC98A52 : 0x0D0F12, lit == 0 ? .5f : 1f);
                c.pop();
            }
            c.fill(new double[]{5, 2, 9, 2, 8.6, 3.4, 5.4, 3.4}, 0x0D0F12, 1f);   // pylon
            if (oldIn) {   // the six unguided rockets on their beam
                c.push(); c.translate(SWAP_DIR[0] * oSlide * 50, SWAP_DIR[1] * oSlide * 50 + 1.2 * oDrop);
                c.fill(rect(.5, 3.4, 14.5, .6), 0x0D0F12, 1f);
                for (int r = 1; r >= 0; r--) for (int k = 2; k >= 0; k--) {
                    c.push(); c.translate(5.4 + k * 2.4 - r * .4, 5 + r * 2.1 + k * .5); c.scale(.42 - k * .04);
                    for (String d : RKT) for (double[] part : ThreatPath.of(d).parts) c.fill(part, mix(0x0D0F12, 0x3B3C3E, k * .3), 1f);
                    c.pop();
                }
                c.pop();
            }
            if (newIn) {   // the quad Hellfire launcher: two rails, two deep
                double ox = SWAP_DIR[0] * nSlide * 50, oy = SWAP_DIR[1] * nSlide * 50 + 1.2 * nDrop;
                c.push(); c.translate(ox, oy);
                c.fill(rect(1.5, 3.4, 12.5, .7), 0x0D0F12, 1f);
                c.fill(rect(2, 6.2, 11.4, .5), 0x121418, 1f);
                for (int r = 1; r >= 0; r--) for (int k = 1; k >= 0; k--) {
                    int i = r * 2 + k;
                    double mx = 6.2 + k * 2.6 - r * .3, my = 5 + r * 2.6 + k * .5, ms = .44 - k * .04, at = arm + i * .15;
                    boolean on = bt > at;
                    c.push(); c.translate(mx, my); c.scale(ms);
                    for (String d : AGM_S) for (double[] part : ThreatPath.of(d).parts) c.fill(part, mix(0x0D0F12, 0x3B3C3E, k * .3), 1f);
                    for (double[] part : ThreatPath.of(AGM_S_SEEKER).parts) c.fill(part, on ? HOS : 0x2A2C30, on ? (float) (.65 + .35 * Math.sin(t * 9 + i)) : 1f);
                    if (flash > 0) for (String d : AGM_S) for (double[] part : ThreatPath.of(d).parts) c.fill(part, W, (float) (.5 * flash));   // snapped home
                    c.pop();
                    noses[i] = new double[]{hx + s6 * (mx + 15 * ms + ox), hy + s6 * (my + oy), at};
                }
                c.pop();
            }
            c.pop();
            if (oldIn && bt > lab && bt < drop) brackets(c, hx + s6 * 8.5, hy + s6 * 6.3, 50 + 10 * (1 - outCubic(seg(bt, lab, lab + .2))), 22, W, .8f);   // the old load picked out
            if (newIn && bt > snap) for (double[] n : noses) {   // lock brackets snap in as each seeker arms
                double a = bt - n[2];
                if (a < 0) continue;
                double r = 3 + 5 * (1 - outCubic(Math.min(1, a / .2)));
                brackets(c, n[0], n[1], r, r, a < .2 ? W : HOS, a < .2 ? 1f : .8f);
            }
            lx = hx + s6 * 17.5; ly = hy + s6 * 5.2; ex = hx + s6 * 14.5; ey = hy + s6 * 5.6;
            seekers = 4; oldName = "RKT \u00d76"; newName = "HELLFIRE \u00d74";
            for (int k = 0; k < 2; k++) {   // rotor shadow flicking over the lens
                double ph = (t * 6.3 + k * .5) % 1;
                if (ph < .18) c.fill(rect(cx - bw / 2, y + bh * (ph / .18) - 30, bw, 26), 0x000000, .12f);
            }
        } else {
            // beat 2: under a bomber's wing, the cloud deck streaming past far below
            for (int k = -1; k < 14; k++) puff(c, ((cx - 230 + k * 36 - 220 * bt) % 540 + 540) % 540 + cx - 270, y + bh + 4, 14 + 4 * Math.abs(Math.sin(k * 1.9)), 0xB8B2A6, .55f, k);
            c.fill(new double[]{cx - 260, y - 20, cx + 260, y - 20, cx + 260, y + 20, cx - 260, y + 31}, 0x0D0F12, 1f);   // the wing's underside
            c.fill(new double[]{cx - 260, y + 31, cx + 260, y + 20, cx + 260, y + 21, cx - 260, y + 32}, 0x8A6A48, .5f);   // warm light on its edge
            c.fill(new double[]{cx - 170, y + 30, cx - 70, y + 27, cx - 64, y + 33, cx - 66, y + 43, cx - 168, y + 45, cx - 176, y + 38}, 0x121418, 1f);   // engine nacelle
            c.fill(ThreatCanvas.circle(cx - 65, y + 35, 7, 7), 0x1C1F24, 1f);
            c.fill(ThreatCanvas.circle(cx - 65, y + 35, 4.5, 4.5), 0x08090B, 1f);
            c.fill(new double[]{cx + 8, y + 26, cx + 50, y + 24, cx + 46, y + 44, cx + 14, y + 45}, 0x101216, 1f);   // pylon
            if (oldIn) {   // an ejector rack of three iron bombs
                c.push(); c.translate(SWAP_DIR[0] * oSlide * 320, SWAP_DIR[1] * oSlide * 320 + 6 * oDrop);
                c.fill(new double[]{cx - 18, y + 44, cx + 78, y + 44, cx + 76, y + 47.5, cx - 16, y + 47.5}, 0x101216, 1f);
                for (double[] b : new double[][]{{cx + 2, y + 53}, {cx + 56, y + 53}, {cx + 30, y + 63}}) {
                    c.push(); c.translate(b[0], b[1]); c.scale(1.4);
                    for (int lit = 0; lit < 2; lit++) {
                        c.push(); c.translate(0, lit == 0 ? -.25 : 0);
                        for (String d : IRON_BOMB) for (double[] part : ThreatPath.of(d).parts) c.fill(part, lit == 0 ? 0xC98A52 : 0x15171B, lit == 0 ? .45f : 1f);
                        c.pop();
                    }
                    c.pop();
                }
                c.pop();
            }
            double ms = 2.5, mx = cx + 30, my = y + 52;
            if (newIn) {   // the big AGM
                c.push(); c.translate(SWAP_DIR[0] * nSlide * 320 + mx, SWAP_DIR[1] * nSlide * 320 + 6 * nDrop + my); c.scale(ms);
                for (int lit = 0; lit < 2; lit++) {
                    c.push(); c.translate(0, lit == 0 ? -.25 : 0);
                    for (String d : AGM_L) for (double[] part : ThreatPath.of(d).parts) c.fill(part, lit == 0 ? 0xC98A52 : 0x15171B, lit == 0 ? .45f : 1f);
                    c.pop();
                }
                boolean on = bt > arm;
                for (double[] part : ThreatPath.of(AGM_L_SEEKER).parts) c.fill(part, on ? HOS : 0x2A2C30, on ? (float) (.7 + .3 * Math.sin(t * 9)) : 1f);
                if (flash > 0) for (String d : AGM_L) for (double[] part : ThreatPath.of(d).parts) c.fill(part, W, (float) (.5 * flash));   // snapped home
                c.pop();
            }
            if (oldIn && bt > lab && bt < drop) brackets(c, cx + 30, y + 56, 58 + 10 * (1 - outCubic(seg(bt, lab, lab + .2))), 16, W, .8f);   // the old load picked out
            if (newIn && bt > arm) {
                double a = bt - arm, r = 5 + 9 * (1 - outCubic(Math.min(1, a / .2)));
                brackets(c, mx + 32 * ms, my, r, r, a < .2 ? W : HOS, a < .2 ? 1f : .8f);
            }
            lx = cx + 128; ly = y + 34; ex = cx + 112; ey = y + 46;
            seekers = 1; oldName = "BOMB \u00d73"; newName = "AGM \u00d72";
        }
        c.line(ex, ey, lx - 2, ly + 4, .5, W2, (float) (.6 * Math.min(1, Math.max(0, (bt - lab) * 4))));
        c.pop();
        if (t > ARM_CUT - .06 && t < ARM_CUT + .1) {   // the hard cut: a white frame and torn scanline slices
            c.fill(rect(cx - bw / 2, y, bw, bh), W, .35f * al);
            for (int k = 0; k < 6; k++) c.fill(rect(cx - bw / 2 + 40 * Math.sin(k * 7.1 + t * 90), y + bh * ((k * .37 + t * 5) % 1), bw, 2 + k % 3), k % 2 == 1 ? 0x0D0F12 : W, .5f * al);
        }
        c.end();
        // the readout: what is on the pylon and what is happening to it; it rides with the shake
        double armed = arm + (seekers - 1) * .15 + .1;
        String s1 = bt < gone ? oldName : newName, s2;
        double t1 = bt < gone ? bt - lab : bt - gone, t2;
        int c2;
        if (bt < drop) { s2 = "LOADED"; t2 = bt - lab - .2; c2 = W2; }
        else if (bt < gone) { s2 = "REMOVE"; t2 = bt - drop; c2 = AMB; }
        else if (bt < snap) { s2 = "MOUNT"; t2 = bt - gone; c2 = W; }
        else if (bt < armed) { s2 = "MOUNTED"; t2 = bt - snap; c2 = W; }
        else { s2 = "ARMED"; t2 = bt - armed; c2 = HOS; }
        if (t1 > 0) text(g, font, decode(s1, t1, .3), lx + shx, ly + shy, 6, W, al, 0, 1.2);
        if (t2 > 0) text(g, font, decode(s2, t2, .3), lx + shx, ly + shy + 8, 6, c2, al, 0, 1.2);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "ENEMY UPGRADE AUTHORIZED", "敌方已获得批准更换高级装备");
        return (int) Math.ceil(y + bh);
    }

    /** Final-wave cut-in; returns its bottom edge while shown. */
    private static int nukeCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - nukeAt, D = NUKE_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = NUKE_H, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        boolean desk = t < NUKE_CUT;
        double st = t - NUKE_CUT, a = st - NUKE_DET;   // a: time since the detonation
        double amp = desk ? .12 : .2 + 1.6 * Math.exp(-Math.pow((st - ARM_LAUNCH - .12) / .12, 2)) + (a > 0 ? 1.2 * Math.exp(-a / .12) : 0)
                + 5 * Math.exp(-Math.pow((st - NUKE_DET - 1.15) / .25, 2));
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        // readouts {x, y} and their two rows
        double lx1, ly1, lx2 = 0, ly2 = 0;
        String a1, a2, b1 = "", b2 = "";
        double ta1, ta2, tb1 = 0, tb2 = 0;
        int ca2, cb2 = W;
        if (desk) {
            // beat 1: the release request on a desk under a lamp; a pen ticks the approval box in red
            double pt = t;
            desk(c, cx, y, bh, mid, pt, shx, shy, 0);
            lx1 = cx + 98; ly1 = y + 44;
            a1 = "RELEASE REQUEST"; ta1 = pt - .1;
            if (pt < PEN_DONE) { a2 = "PENDING"; ta2 = pt - .25; ca2 = AMB; } else { a2 = "APPROVED"; ta2 = pt - PEN_DONE; ca2 = HOS; }
        } else {
            double lcx = cx - 98, rcx = cx + 98, pw2 = 193;   // the two halves, 4 px apart
            // ---- left: the fighter, the ARM, the radar waves, the launch ----
            c.push();
            c.clipRect(cx - bw / 2, top, cx - bw / 2 + pw2, top + h);
            vgrad(c, cx - bw / 2, y, pw2, bh, ARM_NIGHT);
            for (int k = 0; k < 6; k++) puff(c, ((lcx + 120 + k * 70 - 160 * st) % 420 + 420) % 420 + lcx - 210, y + 84 + 4 * Math.sin(k * 1.7), 10 + 3 * (k % 2), 0x3A4050, .5f, k + 40);   // cloud tops streaming past below
            double js = 1.5, jx = lcx - 5 + shx, jy = y + 50 + 1.2 * Math.sin(st * 2.2) + shy, ax0 = ARM_ON_JET[0], ay0 = ARM_ON_JET[1], as = ARM_ON_JET[2];
            double zin = ease(seg(st, ARM_ZOOM_IN, ARM_ZOOMED)), zout = ease(seg(st, ARM_BACK, ARM_OUT));
            double z = 1 + 2 * zin - 1.7 * zout, foc = zin * (1 - zout);   // camera: push in on the pylon, then ease back out to the fighter
            double fx = jx + js * (ax0 + 4) * foc, fy = jy + js * ay0 * foc, aimX = lcx, aimY = y + 50 + 16 * foc;   // the missile sits low in frame, the airframe above it
            double[] m = armPos(st);
            c.push();
            c.translate(aimX, aimY); c.scale(z); c.translate(-fx, -fy);
            c.push(); c.translate(jx, jy); c.scale(js);
            for (int lit = 0; lit < 2; lit++) {   // moonlit rim, then the airframe
                c.push(); c.translate(0, lit == 0 ? -.6 : 0);
                for (String d : SIDE_JET) for (double[] part : ThreatPath.of(d).parts) c.fill(part, lit == 0 ? 0xB8CBE0 : 0x0B0F15, lit == 0 ? .7f : 1f);
                c.pop();
            }
            for (double[] part : ThreatPath.of(SIDE_CANOPY).parts) c.fill(part, 0x2B3A4C, 1f);
            c.fill(new double[]{-6, 3.4, 0, 3.6, -.5, 5.1, -5.5, 5.1}, 0x11151B, 1f);   // the pylon
            double fl = 7 + 3 * Math.abs(Math.sin(t * 41));
            c.fill(new double[]{-31, -1, -31 - fl, 0, -31, 1.2}, 0xFFB15C, .8f);   // afterburner
            if (st > ARM_LAUNCH + .1) for (double te = ARM_LAUNCH + .1; te < st; te += .02) {   // the missile's smoke, left behind in the air streaming past
                double[] pp = armPos(te);
                double age = st - te, r = .5 + 2.4 * Math.pow(age, .7);
                c.fill(ThreatCanvas.circle(pp[0] - 15 * as - 60 * age, pp[1] + .6 * Math.sin(te * 40) - 2 * age, r, r), 0x9A9AA0, (float) (.25 * Math.max(0, 1 - age / 1.2)));
            }
            c.push(); c.translate(m[0], m[1]); c.scale(as);
            if (m[2] > 0) {
                double f2 = 9 + 4 * Math.abs(Math.sin(t * 47));
                c.fill(new double[]{-15, -1, -15 - f2, 0, -15, 1}, 0xFFB15C, 1f);
                c.fill(new double[]{-15, -.5, -15 - f2 * .5, 0, -15, .5}, 0xFFF1C4, 1f);
            }
            for (int lit = 0; lit < 2; lit++) {   // a pale missile on the dark airframe
                c.push(); c.translate(0, lit == 0 ? -.35 : 0);
                for (String d : ARM_SHAPE) for (double[] part : ThreatPath.of(d).parts) c.fill(part, lit == 0 ? 0x9FB4CC : 0xC9CCD2, lit == 0 ? .4f : 1f);
                c.pop();
            }
            boolean det = st > ARM_DETECT, lock = st > ARM_LOCK;
            for (double[] part : ThreatPath.of(ARM_SEEKER).parts) c.fill(part, lock ? HOS : det ? AMB : 0x3A3E46, det && !lock ? (float) (.6 + .4 * Math.sin(t * 18)) : 1f);
            c.pop();
            c.pop(); c.pop();
            if (st > .6 && st < ARM_LAUNCH + .6) {   // radar waves from an emitter off to the lower right, sweeping over the missile
                double ex = cx - 2 + 200, ey = y + 150;
                for (int k = 0; k < 6; k++) {
                    double r = (st - .66 - k * .2) * 300;
                    if (r > 0) c.stroke(ThreatCanvas.circle(ex, ey, r, r), true, .8, AMB, (float) (.7 * Math.max(0, 1 - Math.max(0, r - 250) / 80)));
                }
            }
            double sx = aimX + (jx + js * (m[0] + 16 * as) - fx) * z, sy = aimY + (jy + js * m[1] - fy) * z;   // the seeker on screen
            if (st > ARM_DETECT && st < ARM_LAUNCH + .25) {
                double r = st > ARM_LOCK ? 5 + 6 * (1 - outCubic(Math.min(1, (st - ARM_LOCK) / .2))) : 12;
                brackets(c, sx, sy, r, r, st > ARM_LOCK ? HOS : AMB, .9f);
            }
            if (st > ARM_BADGES && st < ARM_LAUNCH + .15) {   // the missile's two modules: an anti-radiation seeker, a nuclear warhead
                double pop = outCubic(seg(st, ARM_BADGES, ARM_BADGES + .2)), fade = st < ARM_LAUNCH ? 1 : 1 - (st - ARM_LAUNCH) / .15, age = st - ARM_BADGES;
                int seekerEdge = st > ARM_LOCK ? HOS : st > ARM_DETECT ? AMB : W2;
                // both at the seeker head: the anti-radiation one above it, the warhead one below it
                c.line(sx - 3, sy - 2, sx + 6, sy - 17 + 6 * pop, .5, W2, (float) (.7 * fade));
                badge(c, sx + 6, sy - 17, 0, seekerEdge, (float) fade, pop, age);
                c.line(sx - 3, sy + 2, sx + 6, sy + 17 - 6 * pop, .5, W2, (float) (.7 * fade));
                badge(c, sx + 6, sy + 17, 1, HOS, (float) fade, pop, age);
            }
            if (st > ARM_LAUNCH + .1 && st < ARM_LAUNCH + .2) c.fill(rect(cx - bw / 2, y, pw2, bh), 0xFFF1C4, .25f);
            c.pop();
            lx1 = cx - 188; ly1 = y + 36;
            a1 = "ARM"; ta1 = st - .1;
            if (st < ARM_DETECT) { a2 = "SEEKER STANDBY"; ta2 = st - .2; ca2 = W2; }
            else if (st < ARM_LOCK) { a2 = "EMITTER DETECTED"; ta2 = st - ARM_DETECT; ca2 = AMB; }
            else if (st < ARM_LAUNCH) { a2 = "LOCK"; ta2 = st - ARM_LOCK; ca2 = HOS; }
            else { a2 = "LAUNCH"; ta2 = st - ARM_LAUNCH; ca2 = HOS; }
            // ---- right: the skyline, the countdown, the detonation ----
            c.push();
            c.clipRect(cx + 2, top, cx + 2 + pw2, top + h);
            c.push(); c.translate(shx, shy);
            double dx = rcx + 35, h2 = y + 72;
            vgrad(c, cx + 2, y - 10, pw2, h2 - y + 10, NUKE_SKY);
            if (a > 0) c.fill(ThreatCanvas.circle(dx, h2 - 20, 120, 120), 0xFF7A2A, (float) (.3 * Math.exp(-a * .45)));   // the sky lit by the fireball
            c.fill(rect(cx + 2, h2, pw2, bh), 0x0A0B0E, 1f);
            for (int k = -11; k <= 11; k++) {   // a town, black against the glow
                double bwid = 6 + 3 * Math.abs(Math.sin(k * 2.1)), hh = 1.5 + 6 * Math.abs(Math.sin(k * 1.3 + .5));
                c.fill(rect(rcx + k * 9.5, h2 - hh, bwid, hh + .5), 0x0A0B0E, 1f);
            }
            if (a > 0) {
                double fA = Math.max(0, 1 - a / 2.6), surge = 10 + 70 * outCubic(Math.min(1, a / 2));
                c.fill(ThreatCanvas.circle(dx, h2, surge, 3 + 3 * a), 0x7A5038, (float) (.65 * fA + .2));   // base surge
                double capR = 7 + 15 * outCubic(Math.min(1, a / 1.5)) + 2 * a, capY = h2 - 8 - 28 * outCubic(Math.min(1, a / 2.2)) - 2 * a, cool = Math.min(1, a / 2.5);
                if (a > .35) {   // the stem
                    double sw = 3 + 3 * Math.min(1, a / 1.5);
                    c.fill(new double[]{dx - sw * 2.2, h2, dx - sw, h2 - 8, dx - sw * .8, capY + capR * .2, dx + sw * .8, capY + capR * .2, dx + sw, h2 - 8, dx + sw * 2.2, h2},
                            mix(0xFF9A3A, 0x5A3020, cool), .9f);
                }
                for (int j = 0; j < 9; j++) {   // the cap: a rolling flattened ring of lobes, lit from below
                    double ang = j / 9.0 * Math.PI * 2 + a * .6, lr = capR * .48;
                    boolean low = Math.sin(ang) > 0;
                    c.fill(ThreatCanvas.circle(dx + Math.cos(ang) * capR * .8, capY + Math.sin(ang) * capR * .28, lr, lr),
                            mix(low ? 0xFFB347 : 0xC0501C, low ? 0x7A3A1C : 0x3A2018, cool), .95f);
                }
                double core = capR * .5;
                c.fill(ThreatCanvas.circle(dx, capY, core, core), 0xFFF1B8, (float) (.9 * Math.max(0, 1 - a / 1.2)));   // the hot core
                if (a > .25 && a < 1.3) {   // condensation ring
                    double rr = capR * (1.2 + 1.4 * (a - .25));
                    c.stroke(ThreatCanvas.circle(dx, capY + capR * .1, rr, rr * .22), true, 1.2, W, (float) (.45 * (1 - (a - .25) / 1.05)));
                }
                c.fill(rect(cx + 2, h2, pw2, bh), 0xFF7A2A, (float) (.25 * Math.exp(-a * 1.5)));   // the ground lit
                double fw = Math.min(1, a / 1.15), yf = h2 + (y + bh + 8 - h2) * fw * fw;   // the dust shock wall rolling in at the lens
                if (a < 1.6) {
                    double[] wl = new double[2 * 19];
                    wl[0] = cx - 2; wl[1] = yf + 2;
                    for (int k = -6; k <= 6; k++) {
                        wl[2 * (k + 7)] = rcx + k * 18;
                        wl[2 * (k + 7) + 1] = yf - (5 + 30 * fw) * (.7 + .3 * Math.abs(Math.sin(k * 1.9 + a * 3)));
                    }
                    wl[28] = cx + 200; wl[29] = yf + 2;
                    wl[30] = cx + 200; wl[31] = y + bh + 10;
                    wl[32] = cx - 2; wl[33] = y + bh + 10;
                    c.fill(java.util.Arrays.copyOf(wl, 34), 0x6A4A35, (float) (.6 * Math.min(1, (1.6 - a) * 2)));
                }
            }
            c.pop();
            if (a > 0) {   // the white-out, and the dust filling the lens when the wall arrives
                c.fill(rect(cx + 2, y, pw2, bh), 0xFFF6E0, (float) (a < .08 ? 1 : .9 * Math.exp(-(a - .08) * 4)));
                if (a > 1.1) c.fill(rect(cx + 2, y, pw2, bh), 0x6A4A35, (float) (.5 * Math.exp(-(a - 1.1) * 2.2)));
            }
            c.pop();
            if (a > 0) c.fill(rect(cx - bw / 2, y, pw2, bh), 0xFFF6E0, (float) (.4 * (a < .08 ? 1 : Math.exp(-(a - .08) * 4))));   // the flash spills into the left half
            c.fill(rect(cx - 2, y, 4, bh), 0x05060A, 1f);   // the split
            lx2 = cx + 10; ly2 = y + 36;
            b1 = "TAC-NUC SUPPORT"; tb1 = st - .2;
            if (a > 0) { b2 = "DETONATION"; tb2 = a; cb2 = HOS; }
            else if (st > NUKE_T3) { b2 = "T-" + (3 - Math.min(2, (int) Math.floor((st - NUKE_T3) / .3))); tb2 = st - NUKE_T3; cb2 = AMB; }
            else { b2 = "STANDBY"; tb2 = st - .35; cb2 = W2; }
        }
        if (t > NUKE_CUT - .06 && t < NUKE_CUT + .1) {   // the hard cut: a white frame and torn scanline slices
            c.fill(rect(cx - bw / 2, y, bw, bh), W, .35f);
            for (int k = 0; k < 6; k++) c.fill(rect(cx - bw / 2 + 40 * Math.sin(k * 7.1 + t * 90), y + bh * ((k * .37 + t * 5) % 1), bw, 2 + k % 3), k % 2 == 1 ? 0x0D0F12 : W, .5f);
        }
        c.end();
        // readouts ride with the shake
        if (ta1 > 0) text(g, font, decode(a1, ta1, .3), lx1 + shx, ly1 + shy, 6, W, al, 0, 1.2);
        if (ta2 > 0) text(g, font, decode(a2, ta2, .3), lx1 + shx, ly1 + shy + 8, 6, ca2, al, 0, 1.2);
        if (tb1 > 0) text(g, font, decode(b1, tb1, .3), lx2 + shx, ly2 + shy, 6, W, al, 0, 1.2);
        if (tb2 > 0) text(g, font, decode(b2, tb2, .3), lx2 + shx, ly2 + shy + 8, 6, cb2, al, 0, 1.2);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "TACTICAL WEAPONS SUPPORT AUTHORIZED", "敌方已获得战术武器支援");
        return (int) Math.ceil(y + bh);
    }

    /** Side-mission-failed cut-in; returns its bottom edge while shown. */
    private static int budgetCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - budgetAt, D = BUDGET_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = BUDGET_H, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        boolean onDesk = t < BUDGET_CUT;
        double mt = t - BUDGET_CUT, amp = .12;
        if (!onDesk) for (double[] pu : BUDGET_PUSH) amp += .9 * Math.exp(-Math.pow((mt - pu[5] - PUSH_LEN) / .06, 2));   // a knock as each heap lands
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        double lx, ly, z = 1, rot = 0;
        String r1, r2;
        double t1, t2;
        int c2;
        double[][] tags = new double[3][];   // {x, y, count, age} of each "+n", scene space
        if (onDesk) {
            double done = desk(c, cx, y, bh, mid, t, shx, shy, 1)[0];   // a checklist down the left margin, ticked item by item
            lx = cx + 98; ly = y + 44;
            r1 = "BUDGET REQUEST"; t1 = t - .1;
            if (t < done) { r2 = "PENDING"; t2 = t - .25; c2 = AMB; } else { r2 = "APPROVED"; t2 = t - done; c2 = HOS; }
        } else {
            z = 1.04 + .05 * ease(seg(mt, 0, D - BUDGET_CUT)); rot = -1.5;
            c.push();
            c.translate(cx + shx, mid + shy); c.scale(z); c.rotate(rot); c.translate(-cx, -mid);
            table(c, cx, y, bh, mid);
            double x = cx + BUDGET_NODE[0], yy = y + BUDGET_NODE[1];
            node(c, x, yy, 0);
            for (int pi = 0; pi < BUDGET_PUSH.length; pi++) {
                double[] pu = BUDGET_PUSH[pi];
                double tx = x + pu[2], ty = yy + pu[3], sx = x + pu[0], sy = yy + pu[1], d = mt - pu[5];
                if (d < 0) continue;
                double u = outCubic(seg(d, 0, PUSH_LEN)), px = sx + (tx - sx) * u, py = sy + (ty - sy) * u, len = Math.hypot(tx - sx, ty - sy), dx = (tx - sx) / len, dy = (ty - sy) / len;
                for (int i = 0; i < (int) pu[4]; i++) piece(c, px + dx * PIECE_AT[i][0] - dy * PIECE_AT[i][1], py + dy * PIECE_AT[i][0] + dx * PIECE_AT[i][1]);   // the heap
                double back = d < PUSH_LEN + .1 ? 0 : Math.pow(seg(d, PUSH_LEN + .1, PUSH_LEN + .45), 2) * 120;   // the rake: head behind the heap, handle off the table
                double hx = px - dx * (20 + back), hy = py - dy * (20 + back);
                if (back < 119) {
                    c.line(hx - dy * 13, hy + dx * 13, hx + dy * 13, hy - dx * 13, 2, 0x2A1C12, 1f);
                    c.line(hx, hy, hx - dx * 230, hy - dy * 230, 1.4, 0x3A2A1C, 1f);
                    c.line(hx, hy - .5, hx - dx * 230, hy - dy * 230 - .5, .4, 0x8A6A48, .5f);
                }
                if (d > PUSH_LEN) {   // its third of the grease-pencil ring round the node, and the count by its heap
                    int n = (int) Math.floor(12 * seg(d, PUSH_LEN, PUSH_LEN + .3));
                    double[] ring = new double[2 * (n + 1)];
                    for (int i = 0; i <= n; i++) {
                        double ang = Math.toRadians(pu[6] - 65 + i / 12.0 * 130), rr = 24 + 1.5 * Math.sin(i * 1.7 + pu[6]);
                        ring[2 * i] = x + Math.cos(ang) * rr; ring[2 * i + 1] = yy + Math.sin(ang) * rr * .85;
                    }
                    if (n > 0) c.stroke(ring, false, 1.4, 0xD42A1E, .9f);
                    tags[pi] = new double[]{tx + Math.signum(pu[2]) * 12 - 4, ty - 12, pu[4], d - PUSH_LEN};
                }
            }
            c.pop();
            lx = cx - 188; ly = y + 36;
            r1 = "SUPPORT BUDGET"; t1 = mt - .1;
            r2 = "+" + Math.round(40 * ease(seg(mt, .2, 3))) + "%"; t2 = mt - .2; c2 = AMB;
        }
        if (t > BUDGET_CUT - .06 && t < BUDGET_CUT + .1) {   // the hard cut: a white frame and torn scanline slices
            c.fill(rect(cx - bw / 2, y, bw, bh), W, .35f);
            for (int k = 0; k < 6; k++) c.fill(rect(cx - bw / 2 + 40 * Math.sin(k * 7.1 + t * 90), y + bh * ((k * .37 + t * 5) % 1), bw, 2 + k % 3), k % 2 == 1 ? 0x0D0F12 : W, .5f);
        }
        c.end();
        if (t1 > 0) text(g, font, decode(r1, t1, .3), lx + shx, ly + shy, 6, W, al, 0, 1.2);
        if (t2 > 0) text(g, font, decode(r2, t2, .3), lx + shx, ly + shy + 8, 6, c2, al, 0, 1.2);
        double cr = Math.cos(Math.toRadians(rot)), sr = Math.sin(Math.toRadians(rot));
        for (double[] tg : tags) {   // the counts, carried through the table's camera to the screen
            if (tg == null) continue;
            double ox = tg[0] - cx, oy = tg[1] - mid;
            text(g, font, decode("+" + (int) tg[2], tg[3], .2), cx + shx + z * (ox * cr - oy * sr), mid + shy + z * (ox * sr + oy * cr), 8, HOS, al, 0, .5);
        }
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "SIDE MISSION FAILED \u00b7 ENEMY SUPPORT BUDGET RAISED", "支线任务失败 · 敌方提高支援预算");
        return (int) Math.ceil(y + bh);
    }

    /** The plotting table from above under a lamp: sea, a coast, land with contours, a grid. */
    private static void table(ThreatCanvas c, double cx, double y, double bh, double mid) {
        c.fill(rect(cx - 260, y - 30, 520, bh + 60), 0x22343A, 1f);
        double[] land = new double[2 * 31];
        for (int k = -14; k <= 14; k++) { land[2 * (k + 14)] = cx + k * 19; land[2 * (k + 14) + 1] = coastY(y, k); }
        land[58] = cx + 270; land[59] = y + bh + 30; land[60] = cx - 270; land[61] = y + bh + 30;
        c.fill(land, 0x5E5C44, 1f);
        for (double d : new double[]{8, 18, 30}) {   // contours
            double[] con = new double[2 * 29];
            for (int k = -14; k <= 14; k++) { con[2 * (k + 14)] = cx + k * 19; con[2 * (k + 14) + 1] = coastY(y, k) + d + 3 * Math.sin(k * 1.4 + d); }
            c.stroke(con, false, .4, 0x3F3E2C, .7f);
        }
        for (int gx = -240; gx <= 240; gx += 40) c.line(cx + gx, y - 30, cx + gx, y + bh + 30, .3, 0xD8D0B0, .25f);   // grid
        for (int gy = -20; gy <= bh + 20; gy += 40) c.line(cx - 260, y + gy, cx + 260, y + gy, .3, 0xD8D0B0, .25f);
        c.fill(ThreatCanvas.circle(cx, mid + 10, 230, 70), 0xFFE2A8, .1f);   // lamp light
    }

    /** The one node on the table: a big red mark with rings round it, greying out by dim (0..1). */
    private static void node(ThreatCanvas c, double x, double yy, double dim) {
        int col = mix(0xC0281C, 0x6A6A66, dim);
        c.fill(new double[]{x, yy - 7, x + 7, yy, x, yy + 7, x - 7, yy}, col, .95f);
        c.fill(ThreatCanvas.circle(x, yy, 2, 2), 0xECE6D8, (float) (.9 - .4 * dim));
        c.stroke(ThreatCanvas.circle(x, yy, 11, 11), true, .6, col, .7f);
        c.stroke(ThreatCanvas.circle(x, yy, 15, 15), true, .4, col, .35f);
    }

    /** Side-mission-complete cut-in; returns its bottom edge while shown. */
    private static int setbackCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - setbackAt, D = WIN_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = 92, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double amp = .15;
        for (int i = 0; i < WIN_HITS.length; i++) amp += (i > 0 ? 1.2 : 2.6) * Math.exp(-Math.pow((t - WIN_HITS[i] - .03) / (i > 0 ? .07 : .12), 2));   // a jolt per blast
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        double[] lead = roadAt(cx, y, convoyU(0, t));
        double lock = ease(seg(t, WIN_LOCK_IN, WIN_LOCKED)), aimX = lead[0] + 34 * (1 - lock), aimY = lead[1] - 14 * (1 - lock);
        double rot = -10 + 7 * seg(t, 0, D), z = 1.25 - .15 * ease(seg(t, 0, D));   // the slow orbit and pull-back
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy); c.scale(z); c.rotate(rot); c.translate(-aimX, -aimY);
        // the ground in white-hot: cool dark earth, fields a shade apart, tree clumps, the road a little warmer
        c.fill(rect(cx - 420, y - 160, 840, 410), 0x262A2B, 1f);
        double[][] fields = {{-230, -60, 150, 90, 0x2E3334}, {-40, 40, 170, 70, 0x2A2F30}, {80, -90, 160, 80, 0x313637}, {-260, 60, 120, 80, 0x2C3132}};
        for (double[] fd : fields)
            c.fill(new double[]{cx + fd[0], y + fd[1], cx + fd[0] + fd[2], y + fd[1] + 8, cx + fd[0] + fd[2] - 10, y + fd[1] + fd[3], cx + fd[0] - 6, y + fd[1] + fd[3] - 6}, (int) fd[4], 1f);
        for (int i = 0; i < 46; i++) {
            double px = cx - 300 + (i * 97) % 600, py = y - 60 + (i * 53) % 220, r = 2 + 2.5 * Math.abs(Math.sin(i * 1.7));
            c.fill(ThreatCanvas.circle(px, py, r, r), 0x353A3B, 1f);
            c.fill(ThreatCanvas.circle(px + r * .6, py + r * .4, r * .7, r * .7), 0x3C4142, 1f);
        }
        double[] road = new double[2 * 41];
        for (int i = 0; i <= 40; i++) { double[] rp = roadAt(cx, y, i / 40.0); road[2 * i] = rp[0]; road[2 * i + 1] = rp[1]; }
        c.stroke(road, false, 8, 0x3F4546, 1f);
        c.stroke(road, false, 5, 0x4A5051, 1f);
        // the convoy: driving, then burning wrecks with smoke drifting off on the wind
        for (int i = 3; i >= 0; i--) {
            double[] tr = roadAt(cx, y, convoyU(i, t));
            double x = tr[0], yy = tr[1], hd = tr[2], hit = t - WIN_HITS[i];
            if (hit < 0) {
                for (int k = 0; k < 4; k++) {   // warm wash behind it
                    double r = 1.2 + k * .6;
                    c.fill(ThreatCanvas.circle(x - Math.cos(hd) * (12 + k * 3), yy - Math.sin(hd) * (12 + k * 3), r, r), 0x7A8080, (float) (.2 * (1 - k / 4.0)));
                }
                supplyTruck(c, x, yy, hd, i == 2);
            } else {
                c.fill(ThreatCanvas.circle(x, yy, 9, 9), 0x1C1F20, .7f);   // scorch
                for (int k = 0; k < 7; k++) {   // smoke
                    double a2 = hit - k * .18;
                    if (a2 < 0) continue;
                    double r = 3 + 4 * a2;
                    c.fill(ThreatCanvas.circle(x - 10 * a2 - k * 2, yy - 13 * a2 - k * 2.5, r, r), 0x8A9090, (float) (.35 * Math.max(0, 1 - a2 / 2.2)));
                }
                double fr = 7 + Math.sin(t * 23 + i);   // the fire, white-hot
                c.fill(ThreatCanvas.circle(x, yy, fr, fr), 0xE8EEEE, (float) (.3 + .1 * Math.sin(t * 17 + i)));
                c.fill(ThreatCanvas.circle(x, yy, 3.4, 3.4), 0xFFFFFF, 1f);
                if (hit < .45) {   // blast, shock ring
                    double rr = 6 + (i > 0 ? 30 : 55) * outCubic(hit / .45), cr = (i > 0 ? 10 : 16) * (1 - hit / .45);
                    c.stroke(ThreatCanvas.circle(x, yy, rr, rr), true, 1.2, 0xFFFFFF, (float) (.8 * (1 - hit / .45)));
                    c.fill(ThreatCanvas.circle(x, yy, cr, cr), 0xFFFFFF, (float) (.9 * (1 - hit / .45)));
                }
                if (hit < .5) for (int k = 0; k < 8; k++) {   // debris
                    double ang = k * .8 + i, d1 = 8 + 50 * hit, d0 = d1 - 6;
                    c.line(x + Math.cos(ang) * d0, yy + Math.sin(ang) * d0, x + Math.cos(ang) * d1, yy + Math.sin(ang) * d1, .7, 0xFFFFFF, (float) (1 - hit / .5));
                }
            }
        }
        c.pop();
        if (t > WIN_HITS[0] && t < WIN_HITS[0] + .3) c.fill(rect(cx - bw / 2, y, bw, bh), 0xFFFFFF, (float) (1 - (t - WIN_HITS[0]) / .3));   // the sensor whites out
        for (int i = 0; i < 3; i++) c.fill(rect(cx - bw / 2, y + (t * 37 + i * 31) % bh, bw, 1), 0xFFFFFF, .05f);   // a rolling band of sensor noise
        // the pod's symbology, fixed on the screen
        boolean hot = t > WIN_HITS[0];
        double cxs = cx + shx * .3, mys = mid + shy * .3;
        double[][] hair = {{-34, -9, 0, 0}, {9, 34, 0, 0}, {0, 0, -16, -7}, {0, 0, 7, 26}};
        for (double[] hl : hair) c.line(cxs + hl[0], mys + hl[2], cxs + hl[1], mys + hl[3], .7, W, .9f);   // crosshair
        if (!hot) {   // the track box: on the lead truck as it slews in, then locked at the centre
            double dx = -34 * (1 - lock), dy = 14 * (1 - lock), rr = Math.toRadians(rot);
            brackets(c, cx + shx + z * (dx * Math.cos(rr) - dy * Math.sin(rr)), mid + shy + z * (dx * Math.sin(rr) + dy * Math.cos(rr)), 7, 7, lock >= 1 ? AMB : W, .9f);
        }
        for (int q = 0; q < 4; q++) {   // the display's corners
            double sx = q == 0 || q == 3 ? -1 : 1, sy = q < 2 ? -1 : 1, qx = cx + sx * (bw / 2 - 26), qy = y + (sy < 0 ? 6 : bh - 6);
            c.line(qx, qy, qx - sx * 10, qy, .6, W2, .7f);
            c.line(qx, qy, qx, qy - sy * 8, .6, W2, .7f);
        }
        c.end();
        if (t > .15) text(g, font, decode("TGP  WHT", t - .15, .3), cx - 188, y + 36, 5.5, W2, al, 0, 1.2);
        if (t > .2) text(g, font, decode("NFOV  x8", t - .2, .3), cx - 188, y + 44, 5.5, W2, al, 0, 1.2);
        if (t > .3) text(g, font, decode("SUPPLY CONVOY", t - .3, .3), cx - 188, y + 66, 6, W, al, 0, 1.2);
        String st;
        double stT;
        int stC;
        if (t < WIN_LASE) { st = "TRACKING"; stT = t - WIN_LOCKED; stC = W2; }
        else if (t < WIN_HITS[0]) { st = "LASING"; stT = t - WIN_LASE; stC = ((int) Math.floor(t * 6)) % 2 == 1 ? AMB : W; }
        else { st = "DESTROYED"; stT = t - WIN_HITS[0]; stC = AMB; }
        if (stT > 0) text(g, font, decode(st, stT, .3), cx - 188, y + 74, 6, stC, al, 0, 1.2);
        if (t >= WIN_TTI) {
            boolean splash = t >= WIN_HITS[0];
            String tti = splash ? "SPLASH" : "TTI " + Math.max(1, 3 - (int) Math.floor((t - WIN_TTI) / .3));
            text(g, font, tti, cx, y + 84, 6.5, splash ? AMB : W, al * (!splash || ((int) Math.floor(t * 5)) % 2 == 1 ? 1 : .55f), 1, 1.6);
        }
        text(g, font, String.format(java.util.Locale.ROOT, "RNG %.1f KM", 4.6 - .3 * Math.min(t, WIN_HITS[0])), cx + 110, y + 36, 5.5, W2, al, 0, 1.2);
        if (hot) {
            text(g, font, decode("ENEMY SUPPORT", t - WIN_HITS[0], .3), cx + 110, y + 66, 6, W, al, 0, 1.2);
            text(g, font, Math.round(-35 * ease(seg(t, WIN_HITS[0], WIN_HITS[3] + .6))) + "%", cx + 110, y + 74, 6, AMB, al, 0, 1.2);
        }
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "SIDE MISSION COMPLETE · ENEMY SUPPORT DISRUPTED", "支线任务完成 · 敌方支援受挫", AMB);
        return (int) Math.ceil(y + bh);
    }

    /**
     * A supply truck from above in white-hot, nose +x (~20 long): warm tyres out at the sides, a cab with a white-hot hood
     * and an exhaust stack, a gap, then either a canvas-covered cargo bed with its tarp hoops showing as bands, or (tanker)
     * a cool rounded fuel tank with ring bands and a walkway along its top.
     */
    private static void supplyTruck(ThreatCanvas c, double x, double yy, double hd, boolean tanker) {
        c.push(); c.translate(x, yy); c.rotate(Math.toDegrees(hd));
        for (double ax : new double[]{7.2, -4.2, -7}) for (int sd = -1; sd <= 1; sd += 2) c.fill(rect(ax - 1.1, sd < 0 ? -3.9 : 3.1, 2.2, .8), 0xC4CACA, 1f);   // tyres
        c.fill(new double[]{5.2, -2.7, 10, -2.7, 10.6, -1.8, 10.6, 1.8, 10, 2.7, 5.2, 2.7}, 0xA4AAAA, 1f);   // the cab
        c.fill(new double[]{8.4, -2.4, 10.4, -1.6, 10.4, 1.6, 8.4, 2.4}, 0xF2F6F6, 1f);   // the hood
        c.fill(rect(6.6, -2.4, 1, 4.8), 0x5E6464, 1f);   // the windscreen
        c.fill(ThreatCanvas.circle(5.6, -2.2, .7, .7), 0xFFFFFF, 1f);   // the exhaust stack
        if (tanker) {
            c.fill(new double[]{-10, -2.4, 3.6, -2.4, 4.4, -1.4, 4.4, 1.4, 3.6, 2.4, -10, 2.4, -10.8, 1.4, -10.8, -1.4}, 0x6A7070, 1f);
            for (double bx : new double[]{-7.5, -3.5, .5}) c.line(bx, -2.4, bx, 2.4, .5, 0x545A5A, .9f);
            c.line(-10, 0, 3.6, 0, .6, 0x8A9090, .9f);
        } else {
            c.fill(rect(-10.5, -3, 14.7, 6), 0x7C8282, 1f);
            c.stroke(rect(-10.5, -3, 14.7, 6), true, .4, 0x9AA0A0, .8f);
            for (double bx : new double[]{-8.2, -5, -1.8, 1.4}) c.line(bx, -3, bx, 3, .55, 0x9EA4A4, .9f);
        }
        c.pop();
    }

    /** The lead truck is 0: where truck i is on the road at t - driving until hit, then where it burns. */
    private static double convoyU(int i, double t) { return WIN_U0 - i * WIN_GAP + WIN_SPEED * Math.min(t, WIN_HITS[i]); }

    /** The road through the pod's picture: a cubic; {x, y, heading (rad)} at u (0..1). */
    private static double[] roadAt(double cx, double y, double u) {
        double[][] p = {{cx - 260, y + 74}, {cx - 80, y + 86}, {cx + 20, y + 18}, {cx + 260, y + 30}};
        double v = 1 - u;
        double x = v * v * v * p[0][0] + 3 * v * v * u * p[1][0] + 3 * v * u * u * p[2][0] + u * u * u * p[3][0];
        double yy = v * v * v * p[0][1] + 3 * v * v * u * p[1][1] + 3 * v * u * u * p[2][1] + u * u * u * p[3][1];
        double dx = 3 * v * v * (p[1][0] - p[0][0]) + 6 * v * u * (p[2][0] - p[1][0]) + 3 * u * u * (p[3][0] - p[2][0]);
        double dy = 3 * v * v * (p[1][1] - p[0][1]) + 6 * v * u * (p[2][1] - p[1][1]) + 3 * u * u * (p[3][1] - p[2][1]);
        return new double[]{x, yy, Math.atan2(dy, dx)};
    }

    /** War-zone side-mission cut-in; returns its bottom edge while shown. */
    private static int zoneCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - zoneAt, D = ZONE_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = 92, y = FRONT_Y, mid = y + bh / 2;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        boolean wide = t < ZONE_CUT;
        double ct2 = t - ZONE_CUT;
        double amp = wide ? .15 : .2 + .7 * Math.exp(-Math.pow((t - ZONE_TURNED - .03) / .07, 2));   // idle shiver; the turret stopping
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, bh, ZONE_SKY, al);
        c.alpha = al;
        String[] rows = new String[3];
        double[] rowT = new double[3];
        int[] rowC = new int[3];
        if (wide) {
            double zoom = 1 + .04 * seg(t, 0, ZONE_CUT);
            c.push();
            c.translate(cx + shx, mid + shy); c.scale(zoom); c.translate(-cx, -mid);
            // far hills and the plain
            c.fill(new double[]{cx - 260, y + 66, cx - 200, y + 58, cx - 120, y + 62, cx - 40, y + 55, cx + 60, y + 61, cx + 150, y + 54, cx + 260, y + 60, cx + 260, y + bh + 20, cx - 260, y + bh + 20}, 0x5A5448, 1f);
            c.fill(new double[]{cx - 260, y + 70, cx + 260, y + 68, cx + 260, y + bh + 20, cx - 260, y + bh + 20}, 0x6A6250, 1f);
            t72(c, cx + 70, y + 76, .45, .6 * Math.sin(t * 1.3), 0x2E2C26, 0xC8A878);   // the T-72, small, traversing slowly
            // the C-17 and its drop: low, under the title - a low-level drop
            double px = cx - 300 + 200 * t, py = y + 42 + 2 * Math.sin(t * 1.4), sc = 1.35;
            for (double tr : ZONE_DROPS) {
                double d = t - tr;
                if (d < 0) continue;
                double rx = cx - 300 + 200 * tr - 34 * sc, ry = y + 42 + 5 * sc;
                double fall = Math.min(d, .3), sway = d > .3 ? Math.sin(d * 2.2 + tr) * 3 : 0;
                double qx = rx + 70 * (1 - Math.exp(-d * 2)) + sway * .5, qy = Math.min(ry + .5 * 100 * fall * fall + (d > .3 ? 7 * (d - .3) : 0), ry + 24);
                double ch = d > .3 ? outCubic(seg(d, .3, .55)) : 0;
                if (ch > 0) chute(c, qx, qy, ch, sway * .03, 1f);
                c.fill(rect(qx - 2.4, qy - 2, 4.8, 4), 0x4A4234, 1f);   // the pallet, strapped
                c.line(qx - 2.4, qy, qx + 2.4, qy, .4, 0x2A241A, .8f);
            }
            c.push(); c.translate(px, py); c.scale(sc);
            for (int lit = 0; lit < 2; lit++) {   // sunlit top edge, then the grey airframe
                c.push(); c.translate(0, lit == 0 ? -.5 : 0);
                for (String d : C17) for (double[] part : ThreatPath.of(d).parts) c.fill(part, lit == 0 ? 0xE8C890 : 0x3A4048, lit == 0 ? .5f : 1f);
                c.pop();
            }
            c.pop();
            c.pop();
            rows[0] = "SIDE MISSION"; rowT[0] = t - .2; rowC[0] = W;
            rows[1] = "ZONE RESUPPLY"; rowT[1] = t - .4; rowC[1] = AMB;
            rows[2] = "C-17  AIRDROP"; rowT[2] = t - ZONE_DROPS[0]; rowC[2] = W2;
        } else {
            // the close-up: low and side-on, the tank filling the band, chutes landing behind
            double zoom = 1 + .1 * ease(seg(ct2, 0, D - ZONE_CUT)), th = 1.25 * ease(seg(t, ZONE_TURN, ZONE_TURNED));
            c.push();
            c.translate(cx + shx, mid + shy); c.scale(zoom); c.translate(-cx - 20 * seg(ct2, 0, D - ZONE_CUT), -mid);
            c.fill(new double[]{cx - 260, y + 70, cx - 160, y + 62, cx - 60, y + 66, cx + 40, y + 60, cx + 140, y + 65, cx + 260, y + 61, cx + 260, y + bh + 20, cx - 260, y + bh + 20}, 0x6A6458, .9f);   // far ridge
            double[][] far = {{150, 1.6, .7}, {-140, 2.2, .55}};
            for (double[] fc : far) {   // chutes still coming down behind
                double d = t - fc[1], qx = cx + fc[0] + 4 * Math.sin(d * 1.7), qy = y + 6 + 8 * d;
                chute(c, qx, qy, fc[2], 0, .7f);
                c.fill(rect(qx - 1.5, qy, 3, 2.5), 0x4A4234, .8f);
            }
            c.fill(new double[]{cx - 260, y + 80, cx + 260, y + 78, cx + 260, y + bh + 20, cx - 260, y + bh + 20}, 0x7A6E58, 1f);   // the ground it stands on
            for (int k = 0; k < 6; k++) {   // exhaust smoke from the back deck
                double a2 = (ct2 * .6 + k / 6.0) % 1, r = 3 + 8 * a2;
                c.fill(ThreatCanvas.circle(cx - 105 - 30 * a2, y + 66 - 22 * a2, r, r), 0x5A5650, (float) (.35 * (1 - a2)));
            }
            t72(c, cx - 20, y + 62 + .3 * Math.sin(t * 31), 2.3, th, 0x2E2C26, 0xE0B880);
            c.pop();
            rows[0] = "T-72  ×3"; rowT[0] = ct2 - .2; rowC[0] = W;
            rows[1] = "ARMOR ACTIVE"; rowT[1] = ct2 - .4; rowC[1] = HOS;
            rows[2] = "STRIKE THE ZONE"; rowT[2] = ct2 - .6; rowC[2] = AMB;
        }
        if (t > ZONE_CUT - .06 && t < ZONE_CUT + .1) {   // the hard cut: a white frame and torn scanline slices
            c.fill(rect(cx - bw / 2, y, bw, bh), W, .35f);
            for (int k = 0; k < 6; k++) c.fill(rect(cx - bw / 2 + 40 * Math.sin(k * 7.1 + t * 90), y + bh * ((k * .37 + t * 5) % 1), bw, 2 + k % 3), k % 2 == 1 ? 0x0D0F12 : W, .5f);
        }
        c.end();
        if (rowT[0] > 0) text(g, font, decode(rows[0], rowT[0], .3), cx - 188 + shx, y + 36 + shy, 6, rowC[0], al, 0, 1.2);
        if (rowT[1] > 0) text(g, font, decode(rows[1], rowT[1], .3), cx - 188 + shx, y + 44 + shy, 6, rowC[1], al, 0, 1.2);
        if (rowT[2] > 0) text(g, font, decode(rows[2], rowT[2], .3), cx + 110 + shx, y + 36 + shy, 6, rowC[2], al, 0, 1.2);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "SIDE MISSION · STRIKE THE WAR ZONE", "支线任务 · 轰炸战区", AMB);
        return (int) Math.ceil(y + bh);
    }

    /** A cargo chute, open by ch (0..1), tilted by tilt (rad), canopy above (x, y) on its rigging. */
    private static void chute(ThreatCanvas c, double x, double y, double ch, double tilt, float a) {
        c.push(); c.translate(x, y); c.rotate(Math.toDegrees(tilt));
        double r = 7 * ch;
        c.fill(new double[]{-r, -10 * ch, -r * .7, -15 * ch, 0, -16.5 * ch, r * .7, -15 * ch, r, -10 * ch, r * .5, -11 * ch, 0, -10.5 * ch, -r * .5, -11 * ch}, 0xD8D0BC, .95f * a);
        for (double lx : new double[]{-r, 0, r}) c.line(lx, -10 * ch, 0, -2, .4, 0x8A8070, .8f * a);
        c.pop();
    }

    /**
     * A T-72 side-on, nose +x, at (x, y) scaled sc: track run, hull, turret dome lit along the top by rim, side skirt, road
     * wheels, sprocket and idler, a rear fuel drum; the turret's cupola, smoke dischargers, mantlet and gun slide round
     * with the traverse th (0 the gun along +x, PI/2 straight at the lens), the gun foreshortening to its muzzle.
     */
    private static void t72(ThreatCanvas c, double x, double y, double sc, double th, int col, int rim) {
        c.push(); c.translate(x, y); c.scale(sc);
        double ct = Math.cos(th), st = Math.sin(th);
        for (int lit = 0; lit < 2; lit++) {
            c.push(); c.translate(0, lit == 0 ? -.5 : 0);
            for (String d : new String[]{T72_TRACK, T72_HULL, T72_DOME}) for (double[] part : ThreatPath.of(d).parts) c.fill(part, lit == 0 ? rim : col, lit == 0 ? .55f : 1f);
            c.pop();
        }
        for (double[] part : ThreatPath.of(T72_SKIRT).parts) c.fill(part, mix(col, 0x000000, .25), 1f);
        for (double wx : new double[]{-22, -13, -4, 5, 14, 23}) {
            c.fill(ThreatCanvas.circle(wx, 9, 2.8, 2.8), mix(col, 0xFFFFFF, .08), 1f);
            c.fill(ThreatCanvas.circle(wx, 9, 1, 1), mix(col, 0x000000, .3), 1f);
        }
        c.fill(ThreatCanvas.circle(-29, 8, 2.2, 2.2), mix(col, 0xFFFFFF, .1), 1f);   // sprocket
        c.fill(ThreatCanvas.circle(30.5, 7.6, 2, 2), mix(col, 0xFFFFFF, .1), 1f);   // idler
        c.fill(ThreatCanvas.circle(-30.5, -4.4, 2.2, 2.2), mix(col, 0xFFFFFF, .05), 1f);   // a rear fuel drum, lying across the deck
        c.fill(ThreatCanvas.circle(-30.5, -4.4, 1, 1), mix(col, 0x000000, .25), 1f);
        double tx = 4, ty = -7.5;
        c.fill(rect(tx - 4 + ct * 2, -14.6, 6, 2.1), col, 1f);   // cupola
        c.fill(rect(tx + ct * 11 - 2, ty - 3.2, 3, 1.4), mix(col, 0xFFFFFF, .1), 1f);   // smoke dischargers
        double mx = tx + ct * 13, my = ty + st * .9, gl = 42, ex = mx + ct * gl, ey = my + st * 2.6;
        c.fill(rect(mx - 1.6 * Math.abs(st) - .2, my - 2.2, 2.4 * ct + 1.6 * Math.abs(st) + .2, 4.4), col, 1f);   // mantlet
        c.line(mx, my, ex, ey, 1.5, col, 1f);   // the gun
        double fx = mx + ct * gl * .55, fy = my + st * 2.6 * .55;
        c.line(fx - ct * 2.5, fy - st * .2, fx + ct * 2.5, fy + st * .2, 2.3, col, 1f);   // fume extractor
        if (st > .5) {   // the muzzle, turned to the lens
            c.fill(ThreatCanvas.circle(ex, ey, 1.4, 1.4), mix(col, 0xFFFFFF, .12), 1f);
            c.fill(ThreatCanvas.circle(ex, ey, .8, .8), 0x050505, (float) ((st - .5) * 2));
        }
        c.pop();
    }

    /** The coastline on the map table: y of the k-th point. */
    private static double coastY(double y, int k) { return y + 34 + 6 * Math.sin(k * .9) + 3 * Math.sin(k * 2.3 + 1); }

    /** A red token from above: shadow, body, lit top, a white unit mark. */
    private static void piece(ThreatCanvas c, double x, double y) {
        c.fill(ThreatCanvas.circle(x + 1.3, y + 1.7, 4.1, 4.1), 0x000000, .4f);
        c.fill(ThreatCanvas.circle(x, y, 4.1, 4.1), 0x8A1C16, 1f);
        c.fill(ThreatCanvas.circle(x - .6, y - .6, 2.8, 2.8), 0xC8443A, 1f);
        c.line(x - 1.9, y - .5, x + 1.9, y - .5, .6, 0xECE6D8, .9f);
        c.line(x, y - 1.7, x, y + 1.2, .6, 0xECE6D8, .9f);
    }

    /**
     * A report on a desk under a lamp, ticked in red by a pen that comes in and lifts away (pt: s into the shot). mode 0:
     * one tick in the approval box at the bottom; mode 1: a LIST_N-item checklist down the page's left margin, ticked one
     * after another. Returns {when the last tick is done, -, -, the shot's zoom}.
     */
    private static double[] desk(ThreatCanvas c, double cx, double y, double bh, double mid, double pt, double shx, double shy, int mode) {
        boolean list = mode == 1;
        double zoom = 1 + .06 * ease(seg(pt, 0, 1.7));
        c.push();
        c.translate(cx + shx, mid + shy); c.scale(zoom); c.translate(-cx, -mid);
        c.fill(rect(cx - 260, y - 10, 520, bh + 20), 0x17120E, 1f);
        c.fill(ThreatCanvas.circle(cx - 20, y + 64, 210, 60), 0x3A2A1C, .55f);   // the lamp's pool of light
        c.fill(ThreatCanvas.circle(cx - 20, y + 66, 130, 38), 0x5A4028, .35f);
        double px0 = cx - 95, py0 = y + 36, pw = 150;   // the top sheet runs off the bottom of the band
        c.fill(rect(px0 + 4, py0 + 5, pw + 2, bh), 0x000000, .35f);   // the stack's shadow
        double[][] under = {{8, -5, 2.6, 0xBDB4A2}, {-7, -3, -1.8, 0xCFC6B3}, {3, -1.5, .9, 0xDDD5C3}};   // the sheets under it, a little askew
        for (double[] u : under) {
            c.push(); c.translate(px0 + pw / 2 + u[0], py0 + 40 + u[1]); c.rotate(u[2]);
            c.fill(rect(-pw / 2, -40, pw, 100), (int) u[3], 1f);
            c.pop();
        }
        c.fill(rect(px0, py0, pw, bh), 0xECE6D8, 1f);
        c.stroke(rect(px0 + 104, py0 + 3, 36, 10), true, .8, 0xC0281C, .85f);   // classification stamp
        c.fill(rect(px0 + 108, py0 + 7, 28, 2), 0xC0281C, .7f);
        double[][] ticks;   // {x, y, scale, slot start, slot end}
        if (list) {
            c.fill(rect(px0 + 10, py0 + 3, 60, 3), 0x2A2620, .8f);   // heading
            ticks = new double[LIST_N][];
            for (int i = 0; i < LIST_N; i++) {   // the checklist: a box and a line of text per item, down the left margin
                double ry = py0 + 11 + i * 7.3, lw = (pw - 60) * (.5 + .45 * Math.abs(Math.sin(i * 2.3 + 1)));
                c.stroke(rect(px0 + 9, ry - 2.6, 5.2, 5.2), true, .5, 0x2A2620, .9f);
                c.fill(rect(px0 + 19, ry - .7, lw, 1.4), 0x5A554C, .55f);
                ticks[i] = new double[]{px0 + 11.6, ry, .5, LIST_START + i * LIST_EACH, LIST_START + (i + 1) * LIST_EACH};
            }
        } else {
            c.fill(rect(px0 + 10, py0 + 5, 68, 4), 0x2A2620, .8f);   // heading
            for (int i = 0; i < 3; i++) c.fill(rect(px0 + 10, py0 + 16 + i * 5, (pw - 20) * (.55 + .4 * Math.abs(Math.sin(i * 2.3 + 1))), 1.5), 0x5A554C, .55f);   // text lines
            double bx = px0 + 69, by = py0 + 38;   // the approval box
            c.fill(rect(px0 + 10, by - 1, 42, 2), 0x2A2620, .7f);
            c.stroke(rect(bx - 9, by - 6, 18, 12), true, .7, 0x2A2620, .9f);
            c.line(px0 + 84, by + 5, px0 + pw - 10, by + 5, .5, 0x2A2620, .6f);   // the signature line
            ticks = new double[][]{{bx, by, 1, PEN_INK, PEN_DONE}};
        }
        // the ink: each tick drawn in the last three quarters of its slot (the first quarter the pen travels to it)
        for (int j = 0; j < ticks.length; j++) {
            double p = seg(pt, inkFrom(ticks, j), ticks[j][4]);
            if (p <= 0) continue;
            double[] ink = tickPath(p), pts = new double[ink.length];
            for (int i = 0; i < ink.length; i += 2) { pts[i] = ticks[j][0] + ink[i] * ticks[j][2]; pts[i + 1] = ticks[j][1] + ink[i + 1] * ticks[j][2]; }
            c.stroke(pts, false, 1.8 * Math.max(.7, ticks[j][2]), 0xD42A1E, .95f);
        }
        // the pen: comes in from the lower right, writes tick by tick (lifting a touch between them), lifts away up and right
        int last = ticks.length - 1;
        double done = ticks[last][4], out = done + .4, fx = cx + 210, fy = y + bh + 50, gx = cx + 230, gy = y - 30, tx, ty, lift;
        double s0x = ticks[0][0] + TICK[0][0] * ticks[0][2], s0y = ticks[0][1] + TICK[0][1] * ticks[0][2];
        if (pt < inkFrom(ticks, 0)) {
            double u = outCubic(seg(pt, PEN_IN, inkFrom(ticks, 0)));
            tx = fx + (s0x - fx) * u; ty = fy + (s0y - fy) * u; lift = 1 - u * .85;
        } else if (pt < done) {
            int j = 0;
            while (j < last && pt >= ticks[j][4]) j++;
            if (pt >= inkFrom(ticks, j)) {
                double[] e = tickEnd(ticks[j], seg(pt, inkFrom(ticks, j), ticks[j][4]));
                tx = e[0]; ty = e[1]; lift = .1;
            } else {
                double u = seg(pt, ticks[j][3], inkFrom(ticks, j));
                double[] a = tickEnd(ticks[j - 1], 1);
                double bx2 = ticks[j][0] + TICK[0][0] * ticks[j][2], by2 = ticks[j][1] + TICK[0][1] * ticks[j][2];
                tx = a[0] + (bx2 - a[0]) * u; ty = a[1] + (by2 - a[1]) * u; lift = .1 + .3 * Math.sin(Math.PI * u);
            }
        } else {
            double[] e = tickEnd(ticks[last], 1);
            double u = Math.pow(seg(pt, done, out), 2);
            tx = e[0] + (gx - e[0]) * u; ty = e[1] + (gy - e[1]) * u; lift = .1 + u;
        }
        for (int pass = 0; pass < 2; pass++) {   // shadow, then the pen
            boolean shadow = pass == 0;
            c.push(); c.translate(tx + (shadow ? 3 + 6 * lift : 0), ty + (shadow ? 4 + 8 * lift : 0)); c.rotate(35); c.scale(1.25);
            for (String d : PEN) for (double[] part : ThreatPath.of(d).parts) c.fill(part, shadow ? 0x000000 : 0x0D0F12, shadow ? .3f : 1f);
            if (!shadow) {
                for (double[] part : ThreatPath.of(PEN_CLIP).parts) c.fill(part, 0x9AA0A8, 1f);
                c.line(22, -1.6, 68, -1.6, .5, 0x5A6068, .5f);
            }
            c.pop();
        }
        c.pop();
        return new double[]{done, 0, 0, zoom};
    }

    /** When tick j's ink starts: its slot's start for the first, a quarter into the slot after that (the pen travels first). */
    private static double inkFrom(double[][] ticks, int j) { return j == 0 ? ticks[0][3] : ticks[j][3] + .25 * (ticks[j][4] - ticks[j][3]); }

    /** Where the pen tip is on tick {x, y, scale, ...} at progress p. */
    private static double[] tickEnd(double[] tk, double p) {
        double[] ink = tickPath(p);
        return new double[]{tk[0] + ink[ink.length - 2] * tk[2], tk[1] + ink[ink.length - 1] * tk[2]};
    }

    /** Where the ARM is, in the fighter's units, st seconds after the cut: hanging, dropping clear, then firing away forward. {x, y, motor lit}. */
    private static double[] armPos(double st) {
        double x0 = ARM_ON_JET[0], y0 = ARM_ON_JET[1];
        if (st < ARM_LAUNCH) return new double[]{x0, y0, 0};
        double d = st - ARM_LAUNCH, drop = 90 * Math.pow(Math.min(d, .15), 2) + (d > .15 ? 3 * (d - .15) : 0), go = d < .1 ? 0 : .5 * 650 * Math.pow(d - .1, 2);
        return new double[]{x0 + go, y0 + drop, d > .1 ? 1 : 0};
    }

    /**
     * A module badge centred on (x, y), age since it popped in (pop scales it in): a dark tile with a coloured edge and an
     * animated icon. Kind 0, the anti-radiation seeker: a half-disc radar dish with its feed square to its face, on a stand, then two red slashes drawn across it
     * (an X), pulsing. Kind 1, the nuclear warhead: a radiation trefoil turning slowly, a red glow breathing behind it, a
     * bright flash running through it every 1.2 s.
     */
    private static void badge(ThreatCanvas c, double x, double y, int kind, int edge, float a, double pop, double age) {
        double r = 6 * pop;
        double[] tile = rect(x - r, y - r, 2 * r, 2 * r);
        if (kind == 1) c.fill(ThreatCanvas.circle(x, y, r * 1.7, r * 1.7), HOS, (float) (a * .22 * (.5 + .5 * Math.sin(age * 4))));   // breathing glow
        c.fill(tile, 0x0B0F15, .85f * a);
        c.stroke(tile, true, .6, edge, a);
        if (kind == 0) {
            // the dish: a half disc facing up and to the right, the feed standing straight out of its face, a stand behind it
            double tilt = Math.toRadians(35), dr = 3.4 * pop, ox = x + .6 * pop, oy = y - .8 * pop, cs = Math.cos(tilt), sn = Math.sin(tilt);
            double[] bowl = new double[26];
            for (int i = 0; i <= 12; i++) {
                double u = Math.PI * i / 12, px = Math.cos(u) * dr, py = Math.sin(u) * dr;
                bowl[2 * i] = ox + px * cs - py * sn; bowl[2 * i + 1] = oy + px * sn + py * cs;
            }
            c.fill(bowl, 0xC9CCD2, a);
            double fx = ox + 3 * pop * sn, fy = oy - 3 * pop * cs, fd = .6 * pop;   // the feed: perpendicular to the dish's face
            c.line(ox, oy, fx, fy, .6, 0xC9CCD2, a);
            c.fill(ThreatCanvas.circle(fx, fy, fd, fd), 0xC9CCD2, a);
            double bx = ox - dr * sn * .8, by = oy + dr * cs * .8;   // the dish's back, on its stand
            c.line(bx, by, bx, y + 4.6 * pop, .6, 0xC9CCD2, a);
            c.line(bx - 1.8 * pop, y + 4.6 * pop, bx + 1.8 * pop, y + 4.6 * pop, .6, 0xC9CCD2, a);
            // the X, slash by slash, then pulsing
            double s1 = seg(age, .3, .42), s2 = seg(age, .45, .57), k = 4.6 * pop;
            float xa = (float) (a * (age < .6 ? 1 : .7 + .3 * Math.sin(age * 10)));
            if (s1 > 0) c.line(x - k, y - k, x - k + 2 * k * s1, y - k + 2 * k * s1, 1.1, HOS, xa);
            if (s2 > 0) c.line(x + k, y - k, x + k - 2 * k * s2, y - k + 2 * k * s2, 1.1, HOS, xa);
        } else {
            double hi = Math.max(0, 1 - ((age + .4) % 1.2) / .25), rot = age * .7;   // a flash every 1.2 s; the trefoil turning
            int col = mix(TRN, 0xFFFFFF, hi * .8);
            for (int b = 0; b < 3; b++) {   // three blades, 60 degrees wide, round a centre dot
                double a0 = Math.toRadians(-90 + b * 120 - 30) + rot;
                double[] blade = new double[28];
                for (int i = 0; i <= 6; i++) {
                    double ang = a0 + i / 6.0 * Math.PI / 3;
                    blade[2 * i] = x + Math.cos(ang) * 4.4 * pop; blade[2 * i + 1] = y + Math.sin(ang) * 4.4 * pop;
                    double back = a0 + (6 - i) / 6.0 * Math.PI / 3;
                    blade[14 + 2 * i] = x + Math.cos(back) * 1.5 * pop; blade[15 + 2 * i] = y + Math.sin(back) * 1.5 * pop;
                }
                c.fill(blade, col, a);
            }
            double dot = .9 * pop;
            c.fill(ThreatCanvas.circle(x, y, dot, dot), col, a);
            if (hi > 0) c.fill(tile, 0xFFFFFF, (float) (a * .25 * hi));   // the flash on the tile
        }
    }

    /** A vertical gradient through the palette over a rectangle (no end fades: a half of a split screen). */
    private static void vgrad(ThreatCanvas c, double x, double y, double w, double h, int[] pal) {
        int rows = 12;
        for (int r = 0; r < rows; r++) c.fill(rect(x, y + h * r / rows, w, h / rows + .3), sky(pal, (r + .5) / rows), .97f);
    }

    /** The drawn part of the red tick at progress p (0..1): a polyline {x0, y0, x1, y1, ...} from the box's centre. */
    private static double[] tickPath(double p) {
        double tot = 0;
        for (int i = 1; i < TICK.length; i++) tot += Math.hypot(TICK[i][0] - TICK[i - 1][0], TICK[i][1] - TICK[i - 1][1]);
        double left = p * tot;
        double[] out = new double[2 * TICK.length];
        int n = 0;
        out[n++] = TICK[0][0]; out[n++] = TICK[0][1];
        for (int i = 1; i < TICK.length; i++) {
            double d = Math.hypot(TICK[i][0] - TICK[i - 1][0], TICK[i][1] - TICK[i - 1][1]);
            if (left >= d) { out[n++] = TICK[i][0]; out[n++] = TICK[i][1]; left -= d; continue; }
            double f = left / d;
            out[n++] = TICK[i - 1][0] + (TICK[i][0] - TICK[i - 1][0]) * f; out[n++] = TICK[i - 1][1] + (TICK[i][1] - TICK[i - 1][1]) * f;
            break;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** A blast: a cluster of lobes and a hot core, cooling to dark orange (a: age 0..0.8). */
    private static void fireball(ThreatCanvas c, double x, double y, double sz, double a, double seed) {
        double k = outCubic(Math.min(1, a / .35)), lift = sz * (.5 * k + .5 * a);
        for (int j = 0; j < 6; j++) {
            double ang = seed + j * 2.4, rr = sz * (.35 + .25 * Math.abs(Math.sin(seed * 1.3 + j))) * (.5 + .9 * k);
            c.fill(ThreatCanvas.circle(x + Math.cos(ang) * sz * .55 * k, y - lift - Math.abs(Math.sin(ang)) * sz * .7 * k, rr, rr), mix(0xFFB347, 0x8A2A0C, a / .8), (float) (.9 * (1 - a / .8)));
        }
        double cr = sz * .5 * (1 - a / .8) * (.6 + .4 * k);
        c.fill(ThreatCanvas.circle(x, y - lift, cr, cr), 0xFFF1B8, (float) (.9 * (1 - a / .8)));
    }

    /** Sky gradient across the cut-in band, fading at both ends. */
    private static void skyBand(ThreatCanvas c, double cx, double bw, double y, double bh, int[] pal, float al) {
        int cols = 64, rows = 12;
        for (int i = 0; i < cols; i++) {
            double fa = Math.min(1, (1 - Math.abs((i + .5) / cols * 2 - 1)) * 2.2);
            for (int r = 0; r < rows; r++) c.fill(rect(cx - bw / 2 + bw * i / cols, y + bh * r / rows, bw / cols, bh / rows), sky(pal, (r + .5) / rows), (float) (.97 * fa * al));
        }
    }

    /** Scanlines, the two texts (scissored to the band, steady while the scene shakes), band edges and red ticks. */
    private static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh,
                                 double top, double h, float al, double edge, String sub, String title) {
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, edge, sub, title, HOS);
    }

    /** The same, with the small line and the ticks in an accent colour (red for the enemy's moves, amber for ours). */
    private static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh,
                                 double top, double h, float al, double edge, String sub, String title, int accent) {
        c.begin();
        for (double ly = top; ly < top + h; ly += 2) c.fill(rect(cx - bw / 2, ly, bw, .7), 0x000000, .07f);
        c.end();
        text(g, font, decode(sub, t - .25, .45), cx, y + 12, 6, accent, al, 1, 1.6);
        text(g, font, decode(title, t - .35, .5), cx, y + 21, 14, W, al, 1, 0);
        g.disableScissor();
        c.begin();
        c.alpha = al * (float) edge;
        c.line(cx - bw / 2 + 30, top, cx + bw / 2 - 30, top, .5, W2, .5f);
        c.line(cx - bw / 2 + 30, top + h, cx + bw / 2 - 30, top + h, .5, W2, .5f);
        double tick = Math.max(72, width(font, title, 14, 0) / 2 + 8);   // red ticks clear of a long title
        c.line(cx - tick - 20, y + 27, cx - tick, y + 27, .8, accent, 1f);
        c.line(cx + tick, y + 27, cx + tick + 20, y + 27, .8, accent, 1f);
        c.end();
    }

    /** A cloud puff: a cluster of six soft discs. */
    private static void puff(ThreatCanvas c, double x, double y, double r, int col, float al, double seed) {
        for (int i = 0; i < 6; i++) {
            double ox = (i - 2.5) * r * .42 + Math.sin(seed * 7 + i * 2.1) * r * .15, oy = -Math.abs(Math.sin(seed * 3 + i * 1.3)) * r * .35;
            double rr = r * (.45 + .25 * Math.abs(Math.sin(seed + i)));
            c.fill(ThreatCanvas.circle(x + ox, y + oy, rr, rr), col, al);
        }
    }

    /** One hill layer across the band, shifted by the camera pan times depth d. */
    private static void hills(ThreatCanvas c, double cx, double pan, double base, double d, double step, double amp, double seed, int col, float al) {
        int k1 = (int) Math.ceil(640 / step) + 2, n = k1 + 3;
        double[] p = new double[2 * (n + 2)];
        p[0] = cx - 320 - 2 * step + pan * d; p[1] = base + 30;
        for (int k = -2; k <= k1; k++) {
            int i = 2 * (k + 3);
            p[i] = cx - 320 + k * step + pan * d;
            p[i + 1] = base - 2 - amp * (.55 * Math.abs(Math.sin(k * 1.7 + seed)) + .45 * (.5 + .5 * Math.sin(k * .6 + seed * 2)));
        }
        p[2 * (n + 1)] = cx - 320 + k1 * step + pan * d; p[2 * (n + 1) + 1] = base + 30;
        c.fill(p, col, al);
    }

    private static int sky(int[] pal, double v) {
        double p = v * (pal.length - 1);
        int i = Math.min(pal.length - 2, (int) p);
        return mix(pal[i], pal[i + 1], p - i);
    }

    private static int mix(int a, int b, double k) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
        return (r << 16) | (g << 8) | bl;
    }

    /** Side-view helicopter, nose +x, backlit: an orange rim on the upper edges, then the dark body; flickering rotor blur. */
    private static void sideHeli(ThreatCanvas c, double t, int col, int rim, float al, double phase) {
        c.push();
        c.translate(0, -.8);
        for (String d : SIDE_HELI) for (double[] part : ThreatPath.of(d).parts) c.fill(part, rim, al * .85f);
        c.pop();
        for (String d : SIDE_HELI) for (double[] part : ThreatPath.of(d).parts) c.fill(part, col, al);
        c.line(0, 3, -1, 6, .9, col, al);
        c.line(14, 2.5, 15, 6, .9, col, al);
        c.line(-4, 6, 19, 6, .9, col, al);
        double L = 25 * (.3 + .7 * Math.abs(Math.cos(t * 31 + phase)));
        c.line(6 - 26, -8.9, 6 + 26, -8.9, .7, col, al * .25f);
        c.line(6 - L, -8.9, 6 + L, -8.9, 1.1, col, al);
        c.stroke(ThreatCanvas.circle(-25, -6.6, 4, 4), true, .5, col, al * .35f);
    }

    /** H3. */
    private static void slots(GuiGraphics g, Font font, double now, int w, float minPx) {
        double shown = active ? seg(now - openAt, .3, .5) : 1 - seg(now - closedAt, 0, .3);
        if (shown <= 0 || AIR.isEmpty() && BOMB.isEmpty()) return;
        double fold = ease(seg(now - slotsChange, ROSTER_FOLD_AFTER, ROSTER_FOLD_AFTER + .5));
        float al = (float) (shown * flicker(now - openAt, .3, .5)), fa = al * (float) (1 - fold);
        double R = w - ROSTER_MARGIN, RW = ROSTER_W, top = 8;
        double full = 2 * 12 + (AIR.size() + BOMB.size()) * ROSTER_ROW + 4, h = lerp(full, 12, fold);
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        band(c, R - RW - 30, R + 10, top - 4, top + h + 4, .45f, true);
        c.end();
        if (fold > .02) text(g, font, "AIR " + filled(AIR) + "/" + AIR.size() + "   BMR " + filled(BOMB) + "/" + BOMB.size(), R, top, 6.5, W, al * (float) fold, 2, 1);
        if (fa <= .02f) return;
        g.enableScissor((int) Math.floor(R - RW - 30), (int) Math.floor(top - 4), (int) Math.ceil(R + 10), (int) Math.ceil(top + h + 4));
        double y = top;
        for (int r = 0; r < 2; r++) {
            List<ContestSlot> row = r == 0 ? AIR : BOMB;
            boolean hostile = r == 1;
            text(g, font, (hostile ? "BMR " : "AIR ") + filled(row) + "/" + row.size(), R, y, 6.5, hostile ? HOS : W, fa, 2, 1);
            text(g, font, hostile ? "轰炸机" : "空中", R - RW, y + .5, 6, W2, fa, 0, 0);
            c.begin(); c.alpha = fa; c.line(R - RW, y + 9, R, y + 9, .4, W2, .45f); c.end();
            y += 12;
            for (ContestSlot s : row) { row(g, font, c, s, R, y, RW, fa, hostile, now); y += ROSTER_ROW; }
        }
        g.disableScissor();
    }

    private static int filled(List<ContestSlot> row) { int k = 0; for (ContestSlot s : row) if (s.kind != ContestSlot.EMPTY) k++; return k; }

    private static void row(GuiGraphics g, Font font, ThreatCanvas c, ContestSlot s, double R, double y, double RW, float al, boolean hostile, double now) {
        double at = now - s.added;
        if (at >= 0 && at < .6) {   // new slot: a line sweeps in from the right, then the row flickers on
            c.begin(); c.alpha = al; c.line(R, y + 8, R - RW * outCubic(seg(at, 0, .25)), y + 8, .6, AMB, 1f); c.end();
            if (at < .25) return;
            al *= (float) flicker(at, .25, .6);
        }
        int col = hostile ? HOS : W;
        if (s.kind != ContestSlot.EMPTY) {
            float fa = al * (float) flicker(now - s.filled, 0, .3);
            c.begin();
            c.alpha = fa;
            c.push(); c.translate(R - RW + 5, y + 4); c.scale(9 / 48.0); c.translate(-24, -15); icon(c, s.kind, now, col); c.pop();
            c.fill(rect(R - 36, y + 2, 2.5, 2.5), col, 1f);
            c.end();
            text(g, font, CODES[s.kind], R - RW + 14, y, 6.5, col, fa, 0, 1);
            text(g, font, "ACTIVE", R, y, 6, W2, fa, 2, .8);
        } else {
            double p = s.cd1 > s.cd0 ? seg(now, s.cd0, s.cd1) : 1;
            text(g, font, "---", R - RW + 14, y, 6.5, W2, al * .7f, 0, 1);
            if (p < 1) {
                c.begin(); c.alpha = al;
                c.line(R - RW + 14, y + 8, R, y + 8, .4, W2, .3f);
                c.line(R - RW + 14, y + 8, R - RW + 14 + (RW - 14) * p, y + 8, .6, AMB, 1f);
                c.end();
                text(g, font, "REARM " + clock(s.cd1 - now), R, y, 6, AMB, al, 2, .8);
            } else text(g, font, "STANDBY", R, y, 6, W2, al * .8f, 2, .8);
        }
    }

    /** H4. */
    private static void incoming(GuiGraphics g, Font font, Minecraft mc, double now, int w, int h, float minPx) {
        INCOMING.removeIf(i -> now >= i.until + .3);
        if (INCOMING.isEmpty()) return;
        double cx = w / 2.0, cy = h / 2.0, L = EDGE_SIDE, R = w - EDGE_SIDE, T = Math.min(EDGE_TOP, cy - 12), B = Math.max(h - EDGE_BOTTOM, cy + 12);
        double px = mc.player.getX(), pz = mc.player.getZ();
        float yaw = mc.player.getYRot();
        for (ContestIncoming inc : INCOMING) {
            double t = now - inc.start;
            double dx = inc.xAt(now) - px, dz = inc.zAt(now) - pz, dist = Math.hypot(dx, dz);
            double phiDeg = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)) - yaw), phi = Math.toRadians(phiDeg);
            double sx = Math.sin(phi), sy = -Math.cos(phi);
            double kx = sx > 1e-6 ? (R - cx) / sx : sx < -1e-6 ? (L - cx) / sx : Double.MAX_VALUE;
            double ky = sy > 1e-6 ? (B - cy) / sy : sy < -1e-6 ? (T - cy) / sy : Double.MAX_VALUE;
            double k = Math.min(kx, ky), ex = cx + sx * k, ey = cy + sy * k;
            boolean hostile = inc.kind == ContestIncoming.BOMBER, trn = inc.kind == ContestIncoming.TRANSPORT;
            int col = hostile ? HOS : trn ? TRN : W;
            double blink = hostile && ((int) Math.floor(t * 4)) % 2 == 1 ? .3 : 1;   // bomber formation: hard 2 Hz blink
            float al = (float) (seg(t, 0, .05) * (1 - seg(now, inc.until, inc.until + .3)) * blink * flicker(t, 0, .2));
            if (al <= .02f) continue;
            double ix = ex - sx * 22, iy = ey - sy * 22, lock = outCubic(seg(t, 0, .2));
            ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
            c.begin();
            c.alpha = al;
            c.push(); c.translate(ex, ey); c.rotate(phiDeg);   // caret(s) at the edge pointing out; a diamond for transports
            if (trn) c.stroke(new double[]{0, -8, 4, -4, 0, 0, -4, -4}, true, .8, col, 1f);
            else for (int i = 0; i < (hostile ? 2 : 1); i++) c.stroke(new double[]{-5, -1 - i * 4, 0, -6 - i * 4, 5, -1 - i * 4}, false, .9, col, 1f);
            c.pop();
            c.push(); c.translate(ix, iy); c.rotate(phiDeg + 180); c.scale(18 / 48.0); c.translate(-24, -15); icon(c, inc.kind, now, col); c.pop();   // nose toward the player
            brackets(c, ix, iy, 9 + 14 * (1 - lock), 9 + 14 * (1 - lock), col, lock < 1 ? 1f : .55f);   // lock snaps in
            c.end();
            boolean right = ex < cx;
            double tx = right ? ix + 14 : ix - 14;
            int align = right ? 0 : 2;
            String code = CODES[inc.kind] + (inc.count > 1 ? " ×" + inc.count : "");
            String d = dist >= 1000 ? String.format(Locale.ROOT, "%.1f KM", dist / 1000) : Math.round(dist) + " M";
            text(g, font, decode(code, t - .05, .3), tx, iy - 9, 7.5, col, al, align, 1);
            text(g, font, d, tx, iy + .5, 6, hostile ? HOS : W, al, align, .6);
            text(g, font, NAMES[inc.kind], tx, iy + 8, 6, W2, al, align, 0);
        }
    }

    /** Outline icons in 48×30 units, nose up: 0 jet, 1 attack helicopter, 2 bomber, 3 transport helicopter. */
    static void icon(ThreatCanvas c, int kind, double t, int col) {
        c.ink = col;
        c.fillA = 0;
        switch (kind) {
            case 0 -> c.sil(ThreatIcons.JET);
            case 2 -> c.sil(ThreatIcons.BOMBER);
            case 1 -> {
                c.sil(ThreatIcons.HELI);
                c.line(24, 18.9, 24, 27, .6, col, 1f);
                c.line(19, 26.4, 29, 26.4, .6, col, 1f);
                c.push(); c.translate(24, 11); c.rotate(Math.toDegrees(t * 25) % 360);
                for (int i = 0; i < 2; i++) { c.rotate(90); c.line(-12, 0, 12, 0, .5, col, .7f); }
                c.pop();
            }
            default -> {
                c.sil(TRANSPORT);
                for (int r = 0; r < 2; r++) {
                    c.push(); c.translate(24, r == 0 ? 7 : 23); c.rotate(Math.toDegrees((r == 0 ? 1 : -1) * t * 22) % 360);
                    for (int i = 0; i < 3; i++) { c.rotate(120); c.line(0, 0, 10, 0, .5, col, .7f); }
                    c.pop();
                }
            }
        }
        c.fillA = .2f;
    }

    /** Four corner marks around (cx, cy), half-sizes hx, hy. */
    private static void brackets(ThreatCanvas c, double cx, double cy, double hx, double hy, int col, float al) {
        double k = Math.max(2.5, Math.min(hx, hy) * .45);
        for (int q = 0; q < 4; q++) {
            double sx = q == 0 || q == 3 ? -1 : 1, sy = q < 2 ? -1 : 1;
            c.stroke(new double[]{cx + sx * hx, cy + sy * (hy - k), cx + sx * hx, cy + sy * hy, cx + sx * (hx - k), cy + sy * hy}, false, .6, col, al);
        }
    }

    /** Horizontal shade, 16 strips: fading at both ends, or only toward the left (rightFade = false keeps both). */
    private static void band(ThreatCanvas c, double x0, double x1, double y0, double y1, float max, boolean toRight) {
        int n = 16;
        for (int i = 0; i < n; i++) {
            double u = (i + .5) / n, a = toRight ? u : 1 - Math.abs(u * 2 - 1);
            c.fill(rect(x0 + (x1 - x0) * i / n, y0, (x1 - x0) / n + .01, y1 - y0), SHADE, (float) (max * a));
        }
    }

    /* ---------------- helpers ---------------- */

    private static double outCubic(double x) { return 1 - Math.pow(1 - x, 3); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    /** Hard on/off at 25 Hz between a and b, 1 elsewhere (no fades). */
    private static double flicker(double t, double a, double b) { return t > a && t < b && ((int) Math.floor(t * 25)) % 2 == 1 ? .15 : 1; }
    private static double[] rect(double x, double y, double w, double h) { return new double[]{x, y, x + w, y, x + w, y + h, x, y + h}; }

    /** Five-pointed star, point up. */
    static double[] star(double cx, double cy, double r) {
        double[] p = new double[20];
        for (int i = 0; i < 10; i++) {
            double rr = i % 2 == 1 ? r * .42 : r, a = -Math.PI / 2 + i * Math.PI / 5;
            p[2 * i] = cx + Math.cos(a) * rr;
            p[2 * i + 1] = cy + Math.sin(a) * rr;
        }
        return p;
    }

    /** Decrypt: characters settle left to right over dur seconds; the rest are random glyphs each frame. */
    private static String decode(String s, double t, double dur) {
        if (t <= 0) return "";
        if (t >= dur) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0, n = s.length(); i < n; i++) {
            char ch = s.charAt(i);
            b.append(ch == ' ' || t >= dur * (i + 1) / n ? ch : GLYPHS.charAt(RNG.nextInt(GLYPHS.length())));
        }
        return b.toString();
    }

    private static String clock(double seconds) {
        long s = (long) Math.ceil(Math.max(0, seconds));
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    /** Width at a preview pixel size (8 = Minecraft's own), with extra tracking between characters. */
    private static double width(Font font, String s, double size, double track) {
        return font.width(s) * size / 8.0 + track * Math.max(0, s.length() - 1);
    }

    /** Text at a preview pixel size; align 0 left, 1 centre, 2 right; track adds px between characters. */
    private static void text(GuiGraphics g, Font font, String s, double x, double y, double size, int rgb, float al, int align, double track) {
        int a = (int) (Math.min(1, al) * 255);
        if (a < 8 || s.isEmpty()) return;   // the font turns alpha < 4 opaque
        float sc = (float) (size / 8.0);
        double wpx = width(font, s, size, track), cx = x + (align == 1 ? -wpx / 2 : align == 2 ? -wpx : 0);
        int color = (a << 24) | rgb;
        if (track == 0) { draw(g, font, s, cx, y, sc, color); return; }
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            draw(g, font, ch, cx, y, sc, color);
            cx += font.width(ch) * sc + track;
        }
    }

    private static void draw(GuiGraphics g, Font font, String s, double x, double y, float sc, int color) {
        g.pose().pushPose();
        g.pose().translate((float) x, (float) y, 0);
        g.pose().scale(sc, sc, 1);
        g.drawString(font, s, 0, 0, color, true);
        g.pose().popPose();
    }
}
