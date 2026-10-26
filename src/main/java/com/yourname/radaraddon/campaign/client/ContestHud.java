package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.client.perf.GpuProbe;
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
 * Rally-point strike side-mission cut-in "支线任务 · 轰炸敌方集结点" (first named "轰炸战区"; user 10-24: a C-17 flies over dropping supplies, a T-72 below
 *    traverses its turret, with a close-up on the T-72; accented amber): late afternoon, a wide shot of the C-17 crossing
 *    low with its ramp open, three pallets rolling out, chutes opening, a small T-72 traversing below ("SIDE MISSION /
 *    ZONE RESUPPLY"); a hard cut to a low close-up of the T-72 side-on filling the band, exhaust smoking, chutes landing
 *    behind: its turret swings round until the gun points almost at the lens and stops with a jolt ("T-72 x3 / ARMOR
 *    ACTIVE", "HIT RALLY POINT").
 * Contest-won cut-in "争夺胜利 · 据点已占领" (user 10-24: draw it as you see fit, then: too plain, no camera work, the jets'
 *    coming and going badly done; accented amber): dawn over the taken site in true perspective with a moving camera - low
 *    behind the nearer wrecked Patriot launcher, burning black against the sunrise, it cranes up and pulls back panning
 *    right to find our flag going up its pole (user: no people), and settles low on it flying against the sun; grass,
 *    stones and debris give the move its parallax. Our jets come in from behind the camera, big, seen from below with
 *    their afterburners lit, sweep over - the camera tilting after them, the shot shaking - pull up and climb away into
 *    the sunrise ("SITE 03", "CONTROL nn%", "ENEMY AD DOWN", "SITE CAPTURED").
 * Missile-cruiser side-mission cut-in "支线任务 · 摧毁敌方导弹舰" (user 10-24: draw it as you see fit; accented amber):
 *    through our submarine's periscope in high power, riding the swell - a Slava-class cruiser bow-quarter on at 1.5 km in
 *    true perspective (hull loft with its red bottom, twin AK-130, the sixteen P-500 tubes, tower foremast, funnels,
 *    mainmast with its ensign, Top Dome, hangar), the reticle and stadimeter over it; then (user: a sea-skimming anti-ship
 *    missile attack) two Harpoons broach short of the lens, climb on their boosters and skim in; a wave washes over the
 *    lens; chaff and AK-630 tracer; both hit above the waterline, the P-500 banks go up, the ship settles burning and lists
 *    away until its red bottom shows ("SLAVA CG / RNG 1500 M", "HARPOON x2", "TTI 0:xx", "HIT x2", "TARGET SINKING").
 * Contest-lost cut-in "争夺失败 · 敌方加固据点" (user 10-24: in the middle distance a CH-53 Super Stallion, in 3D, circles
 *    and lowers a supply pallet; in the middle and near distance PAC launchers slowly raise): dusk, overcast, one fixed
 *    lens in true perspective; two M901 Patriot launching stations, the near one partly out of frame, raise their packs on
 *    the rams to the launch elevation and stop with a clunk; a CH-53E comes round in a banked orbit with a pallet slung
 *    under it, slows into a hover, lowers the pallet into its downwash dust and lets it go ("PAC-2 x2 / ELEV", "CH-53E
 *    INBOUND", "SLING LOAD", "SITE LOST").
 * The contest server logic feeds it through the static calls below.
 * Every look-and-feel constant is in the block right below, for tuning.
 */
public final class ContestHud {
    /* ---------------- look and feel (tune here) ---------------- */
    static final int W = 0xE9EEF0, W2 = 0x97A3AB, AMB = 0xFFB547, HOS = 0xFF4A3D, TRN = 0xF2C94C, SHADE = 0x060A0E;
    /** Banner top, wave clock top, roster right margin / width / row height, edge band insets (GUI px). */
    /** The comms panel's top edge (GUI px): under the cut-in band. */
    static final double COMMS_Y = 156;
    static final double BANNER_Y = 64, WAVE_Y = 6, ROSTER_MARGIN = 10, ROSTER_W = 104, ROSTER_ROW = 10, EDGE_SIDE = 40, EDGE_TOP = 74, EDGE_BOTTOM = 52;
    /** Banner hold, wave-clock shrink delay, roster fold delay, red-clock threshold (s). */
    static final double BANNER_OUT = 3.4, WAVE_COMPACT_AFTER = 8, ROSTER_FOLD_AFTER = 10, LATE_S = 30;
    /** Heat: edge glow depth (px), level-up pulse peak, steady heartbeat at level 4 / 5, callout top (px) and hold (s). */
    static final double HEAT_EDGE = 70, HEAT_PULSE = .4, HEAT_STEADY_4 = .06, HEAT_STEADY_5 = .1, CALLOUT_Y = 40, CALLOUT_HOLD = 2.1;
    static final int HEAT = 0xFF281E;
    /** Frontline cut-in: band top, width, height (px) and length (s); the sun's bearing and elevation (deg); sky colours top → horizon, ground horizon → foot. */
    static final double FRONT_Y = 56, FRONT_W = 390, FRONT_H = 92, FRONT_LEN = 6.4;
    static final double[] FRONT_SUN = {-158, 2.2};
    static final int[] FRONT_SKY = {0x1C1222, 0x2E1828, 0x4A2230, 0x7A3430, 0xA8442A, 0xE07028}, FRONT_GROUND = {0x3A2224, 0x100C0E};
    /**
     * The route (user 10-26: the flying looked like sliding models): curvature (1/m) from - to (m along it from the pass):
     * weaving in, then easing left away; where it goes by the lens (x, z m; just off its left shoulder) and its heading
     * there (x per -z); when it goes by (s). The helicopters' attitude comes from their own motion along it.
     */
    static final double[][] FRONT_TURNS = {{-240, -120, -1 / 800.0}, {-120, -20, 1 / 800.0}, {40, 260, 1 / 700.0}};
    static final double[] FRONT_OVER = {-14, 0, -.15};
    static final double FRONT_PASS = 2.95;
    /** Three gunships and the Mi-8 trailing them: lag behind the lead (s), climb (m), offset out to the left - away from the lens (m), phase, type (0 Mi-24, 1 Mi-8). */
    static final double[][] FRONT_WING = {{0, 0, 0, 0, 0}, {.45, 1.5, 26, 1.3, 0}, {.9, 3, 52, 2.4, 0}, {1.5, 6, 20, 3.1, 1}};
    /** Flare salvoes (user: "如果他们还能打干扰弹"): which helicopter, when (s); three pairs each, out to both sides. */
    static final double[][] FRONT_FLARES = {{0, 3.4}, {1, 3.75}, {2, 4.1}, {0, 4.6}, {3, 4.9}, {1, 5.15}};
    /** The camera's dolly as Bezier controls (m; ground at -1.6): low in the grass, craning up. */
    static final double[][] FRONT_CAM = {{1.2, -1.25, -1.5}, {.6, -.6, -.8}, {0, .9, .3}, {-1.1, 1.8, 1.2}};
    /** The front's smoke columns behind the lens: bearing (deg), range (m), phase. */
    static final double[][] FRONT_SMOKE = {{-150, 1700, .2}, {-158, 2100, .55}, {-145, 1500, .8}, {-167, 2600, .35}, {-139, 1900, .1}};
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
     * Rally-point strike side-mission cut-in "支线任务 · 轰炸敌方集结点": one fixed lens, two T-72Bs abreast and broadside (the nearer
     * cropped to its turret and upper hull) crawling and braking as the C-17 comes in from far off in true perspective and
     * goes over the lens. Length, when it is overhead (s); the pallets' drops (close in) and the flare bursts, the turrets'
     * traverse (s); the lens's focal length (px), the C-17's height over the lens and the lens's over the ground (m); the
     * tanks far to near (x where it stops, depth (m), brake and traverse delay (s)); where each pallet glides to (x, depth);
     * the tanks' crawl (m/s), when they brake and how long the stop takes (s); late-afternoon sky. C17_*: the transport in its own frame (units of .62 m, nose +x, span y): wing and tailplane
     * planforms, the fin side-on (y up); its heading and span axes in the world (x right, y up, z ahead). T72_*: the T-72B
     * side-on, true to the real tank (units of .1 m, nose +x, ground at y 12.6): the track run round the raised rear
     * sprocket and the front idler, the hull side with the upper and lower glacis, the cast turret; WD its width; the six
     * road wheels.
     */
    static final double ZONE_LEN = 6.4, ZONE_OVER = 3.25, ZONE_F = 340, ZONE_ALT = 13, ZONE_CAM = 2;
    static final double[][] ZONE_TANKS = {{.6, 20, .1}, {-4, 9, 0}}, ZONE_DROP_TO = {{5, 21}, {12, 25}, {-1, 30}};
    static final double ZONE_V = 1.6, ZONE_BRAKE = 2.55, ZONE_BRAKE_LEN = .45;
    static final double[] ZONE_DROPS = {2.8, 2.9, 3}, ZONE_FLARES = {2.25, 2.6, 2.9}, ZONE_TURN = {3.6, 5.3};
    static final int[] ZONE_SKY = {0x2A3442, 0x4A5868, 0x8A8478, 0xB09A7A};
    static final String[] C17_WING = {"M10 -4 L-8 -40 L-15 -40 L-4 -4 Z", "M10 4 L-8 40 L-15 40 L-4 4 Z"}, C17_TAILPLANE = {"M-32 -4 L-40 -16 L-44 -16 L-40 -4 Z", "M-32 4 L-40 16 L-44 16 L-40 4 Z"};
    static final String C17_FIN = "M-30 0 L-40 -18 L-33.5 -18 L-24 0 Z";
    static final double[] C17_FWD = {-.53 / Math.hypot(.53, 1), 0, -1 / Math.hypot(.53, 1)}, C17_SPAN = {1 / Math.hypot(.53, 1), 0, -.53 / Math.hypot(.53, 1)};
    static final String T72_TRACK = "M-30.5 2.6 L31 3.2 C34.8 3.2 35.6 7.4 33.6 9.8 L30.6 12.6 L-27.6 12.6 L-32.6 10.4 C-35.6 7.8 -34.6 2.6 -30.5 2.6 Z";
    static final String T72_HULL = "M-34.8 -2.6 L25 -2.6 L34.8 2.4 L33.8 4.4 L30.6 8.2 L-33.4 8.2 L-34.8 5.2 Z";
    static final String T72_TURRET = "M-13.6 -2.6 C-14.8 -6.4 -12.2 -9.3 -6 -10.4 C-1 -11.1 6 -11.1 11 -10.2 C16.2 -9.2 19.8 -6.6 20.9 -3.8 L20.6 -2.6 Z";
    static final double T72_WD = 36;
    static final double[] T72_WHEELS = {-22.2, -13.6, -5, 3.6, 12.2, 20.8};
    /**
     * Contest-lost cut-in "争夺失败 · 敌方加固据点": one fixed lens at dusk, two M901 Patriot launching stations (middle and
     * near distance) raising their packs while a CH-53E circles, hovers and lowers a sling-loaded pallet. Length (s); the
     * lens's height (m); the launch elevation (deg) and how long a raise takes (s); the launchers far to near (x, depth (m),
     * when it starts raising (s)); the CH-53's orbit (centre x, depth, radius (m)), when it hovers, lowers and lets go (s);
     * the launchers' turn toward the lens and the sky light on their faces; dusk sky.
     */
    static final double LOST_LEN = 6.6, LOST_CAM = 1.6, LOST_ELEV = 38, LOST_RAISE = 4.2, LOST_HOVER = 3, LOST_RELEASE = 5.1;
    static final double[][] LOST_PACS = {{4, 34, 1.1}, {-8, 17, 1.5}};
    static final double[] LOST_ORBIT = {38, 65, 13}, LOST_LOWER = {3.3, 4.9};
    static final double PAC_YAW = Math.toRadians(18);
    static final double[] PAC_LIGHT = {-.4 / Math.sqrt(1.0025), .8 / Math.sqrt(1.0025), -.45 / Math.sqrt(1.0025)};
    static final int[] LOST_SKY = {0x1C232C, 0x343E4A, 0x5E6670, 0x7E7C76};
    /**
     * Missile-cruiser side-mission cut-in "支线任务 · 摧毁敌方导弹舰": through our submarine's periscope, a Slava-class cruiser
     * sunk by two sea-skimming Harpoons. Length (s); the periscope's focal length (px) and its height off the sea (m); the
     * cruiser's range (m) and how far its bow is turned toward us; the launches, the hits, chaff, the guns opening up, the
     * secondary blast, the ship settling (s); a wave over the lens (s); where each missile broaches (x, depth (m)) and hits
     * (ship coordinates); the hull's stations (x, half beam, deck height (m)); the sky light on its faces; overcast sky, the
     * sea.
     */
    static final double SHIP_LEN = 6.6, SHIP_F = 1500, SHIP_CAM = 1.2, SHIP_Z = 1500, SHIP_YAW = Math.toRadians(25);
    static final double SHIP_CHAFF = 2.3, SHIP_CIWS = 2.5, SHIP_BLAST = 4.05, SHIP_SETTLE = 3.8;
    static final double[] SHIP_LAUNCH = {.6, .95}, SHIP_HITS = {3.3, 3.6}, SHIP_WASH = {1.6, 2.2};
    static final double[][] SHIP_FROM = {{-10, 150}, {8, 160}}, SHIP_AT = {{24, 7.5, -10.4}, {-14, 7, -10.4}};
    static final double[][] SHIP_HULL = {{-93, 7, 9}, {-75, 9.5, 9}, {-50, 10, 9.2}, {-20, 10.2, 9.2}, {10, 10.2, 9.4}, {35, 9.4, 9.8}, {55, 8, 10.5}, {70, 6, 11.5}, {82, 3.6, 12.6}, {90, 1.4, 13.6}, {93, .2, 14.2}};
    static final double[] SHIP_LIGHT = {.5 / Math.sqrt(.9725), .75 / Math.sqrt(.9725), -.4 / Math.sqrt(.9725)};
    static final int[] SHIP_SKY = {0x5A6670, 0xA8B0B2}, SHIP_SEA = {0x6A777E, 0x3E4C54, 0x2C3940, 0x1C262C};
    /**
     * Contest-won cut-in "争夺胜利 · 据点已占领": dawn over the taken site with a moving camera, the enemy's launchers wrecked
     * and burning, our flag hoisted, our jets in from behind the camera and away into the sunrise. Length (s); the flag
     * going up and the jets' pass (s); the wrecks (x, depth (m), the pack left at (rad), when its fire flares (s)); the
     * flagpole (x, depth, height (m)); the camera's path as Bezier controls (x, y, z (m, ground at -LOST_CAM), yaw, pitch
     * (deg)); the jets' path as Bezier controls (m); the dawn sky, the ground.
     */
    static final double WON_LEN = 6.6;
    static final double[] WON_RAISE = {2.6, 4.8}, WON_PASS = {3.2, 6.4}, WON_POLE = {12, 35, 6};
    static final double[][] WON_CAM = {{-9, -.9, 30, 0, 2}, {-6, 2.4, 22, 4, 3}, {0, .8, 12, 5, 5}, {4.75, -.6, 7.95, 2, 6}};
    static final double[][] WON_JET = {{-8, 9, -70}, {-3, 4.5, 40}, {8, 10, 330}, {35, 240, 1300}};
    static final double[][] WON_WRECKS = {{-13, 44, 0, .2}, {-2, 70, .22, .45}};
    static final int[] WON_SKY = {0x1A2440, 0x3E3A58, 0x5A4A62, 0xA8604E, 0xD0784A, 0xF4B060}, WON_GROUND = {0x3A3034, 0x141418};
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
    /** The moving camera (contest-won cut-in): on while that cut draws, its position (m) and yaw / pitch (rad); zoneProj and the launchers' faces go by it. */
    private static boolean camOn;
    private static double camX, camY, camZ, camYaw, camPitch;
    private static int budgetAir = 1, budgetBmr = 1, wonReward = 15000, zoneCount = 3, zoneLimit = 480, mlrsCount = 3, mlrsLimit = 480;
    private static double mlrsAt = -99;
    private static double wonAt = -99, shipAt = -99, lostAt = -99, zoneAt = -99, setbackAt = -99, budgetAt = -99, nukeAt = -99, armAt = -99, raidAt = -99, strikeAt = -99, frontAt = -99, openAt = -99, closedAt = -99, levelAt = -99, waveEnd, extendAt = -99, extendBy, lastChange = -99, slotsChange = -99, bannerAt = -99, rollAt = -99;
    private static String rollFrom = "";
    /** The wave's end transport is out: the clock shows --:-- instead of sitting on 00:00 until it is shot down or drops. */
    private static boolean endOut;
    public static void endTransport(boolean out) { endOut = out; }
    /** When the cut-in band is free again: cut-ins queue behind the banner, the level-up callout and each other instead of drawing over them. */
    private static double busyUntil = -99;
    private static final java.util.Random RNG = new java.util.Random();

    private ContestHud() {}

    static double now() { return Util.getMillis() / 1000.0; }

    public static boolean active() { return active; }

    /* ---------------- data in (campaign snapshot packets) ---------------- */

    public static void open(int site, int waveSeconds) {
        double now = now();
        busyUntil = Math.max(busyUntil, now + BANNER_OUT + .35);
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

    /** The wave clock back on without the banner (logged in mid-contest, or a wave starting after a side mission): level and time left. */
    public static void resume(int site, int newLevel, int remainSeconds) {
        double now = now();
        if (!active) { openAt = now; INCOMING.clear(); }
        active = true;
        ContestHud.site = site;
        setWave(newLevel, remainSeconds);
    }

    /** The wave clock put right quietly (no roll, no klaxon) when it has drifted from the server's. */
    public static void syncClock(int remainSeconds) {
        double now = now();
        if (active && Math.abs(waveEnd - now - remainSeconds) > 3) waveEnd = now + remainSeconds;
    }

    /** Start time for a cut-in of length len wanted delay s from now: after whatever holds the band. */
    private static double queue(double delay, double len) {
        double at = Math.max(now() + delay, busyUntil);
        busyUntil = at + len;
        return at;
    }

    /** Remember the clock as shown, so the digits that change roll. */
    private static void roll(double now) { rollFrom = clock(waveEnd - now); rollAt = now; }

    /** "敌方前线部队开始行动" cut-in. */
    public static void frontline() { frontAt = queue(0, FRONT_LEN); }

    /** "敌方空中打击群出动" cut-in (second wave). */
    public static void strike() { strikeAt = queue(0, STRIKE_LEN); }

    /** "敌方轰炸机群临空" cut-in (third wave). */
    public static void raid() { raidAt = queue(0, RAID_LEN); }

    /** "敌方已获得批准更换高级装备" cut-in (third wave: helicopters and bombers now carry AGMs). */
    public static void arm() { armAt = queue(0, ARM_LEN); }

    /** "敌方已获得战术武器支援" cut-in (final wave: anti-radiation missiles, the release approved, a tactical nuclear strike). */
    public static void nuclear() { nukeAt = queue(0, NUKE_LEN); }

    /** "支线任务失败 · 敌方提高支援预算" cut-in (a side mission failed: the enemy raises its support budget). */
    public static void budget() { budget(1, 1); }

    /** The same, with the slots the failure adds (the server: every slot +1 the first time, one at random after). */
    public static void budget(int airSlots, int bomberSlots) { budgetAt = queue(0, BUDGET_LEN); budgetAir = airSlots; budgetBmr = bomberSlots; }

    /** "支线任务完成 · 敌方支援受挫" cut-in (a side mission completed: the enemy's support is set back). */
    public static void setback() { setbackAt = queue(0, WIN_LEN); }

    /** "支线任务 · 轰炸敌方集结点" cut-in (a side mission: strike the point where the enemy is massing and resupplying - the air-defence zones). */
    public static void warZone() { warZone(3, 480); }

    /** The rally-point cut-in for the server's side mission: zones strike zones (2-3) to destroy within limitSec. */
    public static void warZone(int zones, int limitSec) { zoneAt = queue(0, ZONE_LEN); zoneCount = zones; zoneLimit = limitSec; }

    /** "争夺失败 · 敌方加固据点" cut-in (the contest lost: the enemy resupplies the site and raises its air defence). */
    public static void lost() { lostAt = queue(0, LOST_LEN); }

    /** "支线任务 · 摧毁敌方导弹舰" cut-in (a side mission: sink the enemy's missile cruiser). */
    public static void missileShip() { shipAt = queue(0, SHIP_LEN); }

    /** "支线任务 · 摧毁敌方火箭炮" cut-in (MLRS-1, MlrsCut): count launchers in the battery, limitSec the mission's clock. */
    public static void mlrs(int count, int limitSec) { mlrsAt = queue(0, MlrsCut.D); mlrsCount = count; mlrsLimit = limitSec; }

    /** "争夺胜利 · 据点已占领" cut-in (the contest won: the site taken, our flag up). */
    public static void won() { won(15000); }

    /** The same, with this player's share of the capture's tickets. */
    public static void won(int reward) { wonAt = queue(0, WON_LEN); wonReward = reward; }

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
            levelAt = Math.max(now, busyUntil);   // the THREAT LEVEL callout waits for a cut-in already playing (a failed side mission's budget)
            busyUntil = levelAt + CALLOUT_HOLD + .3;   // the wave's own cut-in after it
            for (int k = 0; k < 6; k++) CHIME.add(new double[]{levelAt + .22 * k, k % 2 == 0 ? .63 : .5, 1});   // klaxon: three low two-tone blasts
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
        for (Iterator<ContestIncoming> it = INCOMING.iterator(); it.hasNext(); ) if (it.next().kind == kind) it.remove();
        INCOMING.add(new ContestIncoming(kind, count, x, z, vx, vz, now, lifeS));
        if (kind == ContestIncoming.TRANSPORT) {
            for (int k = 0; k < 4; k++) CHIME.add(new double[]{now + .16 * k, k % 2 == 0 ? 1.0 : 1.335, 0});
        }
    }

    public static void clear() {
        active = false;
        closedAt = mlrsAt = bannerAt = frontAt = strikeAt = raidAt = armAt = nukeAt = budgetAt = setbackAt = zoneAt = lostAt = shipAt = wonAt = busyUntil = -99;
        AIR.clear(); BOMB.clear(); INCOMING.clear(); CHIME.clear();
        ContestVoice.clear();
        endOut = false;
    }

    /** Client tick: the transport chime and the klaxon play even with the HUD hidden. */
    static void tick() {
        ContestVoice.tick();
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
        if (GpuProbe.off(GpuProbe.AB_CONTEST)) return;
        GpuProbe.begin(GpuProbe.CONTEST);
        try {
            draw(g, w, h);
        } finally {
            GpuProbe.end(GpuProbe.CONTEST);
        }
    }

    private static void draw(GuiGraphics g, int w, int h) {
        double now = now();
        if (!active && now - closedAt > .5 && INCOMING.isEmpty() && now - bannerAt > BANNER_OUT + .35 && now - frontAt > FRONT_LEN && now - strikeAt > STRIKE_LEN && now - raidAt > RAID_LEN && now - armAt > ARM_LEN && now - nukeAt > NUKE_LEN && now - budgetAt > BUDGET_LEN && now - setbackAt > WIN_LEN && now - zoneAt > ZONE_LEN && now - lostAt > LOST_LEN && now - shipAt > SHIP_LEN && now - mlrsAt > MlrsCut.D && now - wonAt > WON_LEN && !ContestVoice.showing(now)) return;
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
        bottom = Math.max(bottom, lostCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, shipCut(g, font, now, w, minPx));
        bottom = Math.max(bottom, MlrsCut.draw(g, font, now - mlrsAt, w, minPx, mlrsCount, mlrsLimit));
        bottom = Math.max(bottom, wonCut(g, font, now, w, minPx));
        comms(g, font, now, h, minPx);
        if (bottom > 0) CampaignFrontHud.bottom = Math.max(CampaignFrontHud.bottom, bottom);   // the kill notice stacks below
    }

    /**
     * The voice line on air (user 10-24: the recordings and the HUD felt apart, "add an animation that shows someone is talking"): a
     * comms panel slides in at the left under the cut-in band - a blinking RX, "战区通讯 · COMMS" and the line's code decoding in, the
     * line's gist, and a level meter that moves while it plays and settles when it ends; it flickers out just after.
     */
    private static void comms(GuiGraphics g, Font font, double now, int h, float minPx) {
        if (!ContestVoice.showing(now)) return;
        int kind = ContestVoice.speaking;
        double t = now - ContestVoice.speakAt, len = ContestVoice.speakLen, in = outCubic(seg(t, 0, .2));
        float al = (float) ((1 - seg(t, len + .3, len + .6)) * flicker(t, 0, .15) * flicker(t, len + .3, len + .6));
        if (al <= .02f) return;
        double pw = 132, ph = 36, x0 = 8 - 24 * (1 - in), y0 = Math.max(COMMS_Y, h * .42);
        boolean live = t < len;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        c.fill(rect(x0, y0, pw, ph), SHADE, .55f);
        c.fill(rect(x0, y0, 1.5, ph), AMB, .9f);
        brackets(c, x0 + pw / 2, y0 + ph / 2, pw / 2, ph / 2, W2, .5f);
        c.fill(ThreatCanvas.circle(x0 + 7, y0 + 6.5, 1.8, 1.8), HOS, live && ((int) Math.floor(t * 3)) % 2 == 0 ? 1f : .35f);
        int n = 30;
        double bx = x0 + 6, bw = pw - 12, mid = y0 + 29, rise = seg(t, 0, .15) * (1 - seg(t, len - .25, len));
        for (int i = 0; i < n; i++) {   // the level meter: bars moving with the voice, flat between lines
            double u = i / (double) (n - 1), lv = live ? .3 + .7 * Math.abs(Math.sin(t * 7.3 + i * .9) * Math.sin(t * 3.1 + i * 1.7 + kind)) : 0;
            double hh = .6 + 4.2 * lv * rise * (1 - .5 * Math.abs(u * 2 - 1));
            c.line(bx + u * bw, mid - hh, bx + u * bw, mid + hh, .9, live ? AMB : W2, .85f);
        }
        c.end();
        text(g, font, "RX", x0 + 11, y0 + 3.5, 6, HOS, al, 0, .8);
        text(g, font, decode("战区通讯 · COMMS  " + ContestVoice.CODE[kind], t - .05, .35), x0 + 26, y0 + 3.5, 6, W2, al, 0, .6);
        text(g, font, decode(ContestVoice.GIST[kind], t - .15, .5), x0 + 6, y0 + 13, 8, W, al, 0, 0);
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
        // No shrinking when it settles (a 0.85 scale put the pixel font off the screen pixel grid again): it only dims a little.
        float sc = 1, al = (float) (lerp(1, .85, compact) * shown * flicker(now - openAt, .1, .3));
        double bt0 = now - levelAt, shake = level > 1 && bt0 >= 0 && bt0 < .45 ? (RNG.nextDouble() - .5) * 5 * (1 - bt0 / .45) : 0;   // jolts on a level up
        float cx = (float) (w / 2.0 + shake), y = (float) WAVE_Y;
        g.pose().pushPose();
        g.pose().translate(cx, y, 0); g.pose().scale(sc, sc, 1); g.pose().translate(-cx, -y, 0);
        double remain = Math.max(0, waveEnd - now), et = now - extendAt, bt = now - levelAt;
        boolean late = remain < LATE_S;
        double R5 = 4.6, gap = 11, total = 4 * gap, bx = cx - total / 2, by = y + 25;
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx / Math.max(.1f, sc));
        c.begin();
        c.alpha = al;
        // A plain plate with corner ticks (the 16-strip soft band showed as vertical stripes over a bright sky).
        c.fill(rect(cx - 64, y - 3, 128, 36), SHADE, .5f);
        c.fill(rect(cx - 64, y - 3, 128, .6), W2, .35f);
        brackets(c, cx, y + 15, 64, 18, W2, .7f);
        for (int i = 0; i < 5; i++) {   // 局势烈度: the new star slams in red and flickers
            double sx = bx + i * gap;
            boolean fresh = i == level - 1 && level > 1 && bt >= 0 && bt < .75;   // (levelAt may wait in the queue)
            if (i >= level) { double[] st = star(sx, by, R5); c.fill(st, SHADE, .35f); c.stroke(st, true, .5, W2, .9f); continue; }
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
        String str = endOut ? "--:--" : clock(remain);
        if (!endOut && late && ((int) Math.floor(now * 2)) % 2 == 1) str = str.replace(':', ' ');
        int col = endOut ? HOS : et < 1.2 ? AMB : late ? HOS : levelCol(level);
        double size = 16, tw = width(font, "00:00", size, 0), x = cx - tw / 2, rp = seg(now - rollAt, 0, .32);   // 16 px = the font at 2x: whole screen pixels
        g.enableScissor((int) Math.floor(x - 4), (int) Math.floor(y - 1), (int) Math.ceil(x + tw + 4), (int) Math.ceil(y + 17));
        // No digit rolling: the whole clock in one draw (same pixels: every advance is whole screen pixels, see fontScale).
        boolean rolling = false;
        if (rp < 1) for (int i = 0; i < str.length() && !rolling; i++) rolling = i < rollFrom.length() && rollFrom.charAt(i) != str.charAt(i);
        if (!rolling) text(g, font, str, x, y, size, col, al, 0, 0);
        else for (int i = 0; i < str.length(); i++) {
            String ch = str.substring(i, i + 1);
            if (rp < 1 && i < rollFrom.length() && rollFrom.charAt(i) != str.charAt(i)) {
                double e = outCubic(rp);
                text(g, font, rollFrom.substring(i, i + 1), x, y - 17 * e, size, col, al * (float) (1 - e), 0, 0);
                text(g, font, ch, x, y + 17 * (1 - e), size, col, al * (float) e, 0, 0);
            } else text(g, font, ch, x, y, size, col, al, 0, 0);
            x += width(font, ch, size, 0);
        }
        g.disableScissor();   // scissor is in screen space: only correct at full size, the roll is short and happens on a change (full size)
        if (et < 1.8) text(g, font, decode("+" + clock(extendBy), et, .3), cx + tw / 2 + 8 + 4 * outCubic(seg(et, 0, .3)), y + 3, 8, AMB, al * (float) (1 - seg(et, 1.2, 1.8)), 0, 0);
        text(g, font, "局势烈度", bx - R5 - 6, by - 3.8, 6.5, W2, al, 2, 0);
        text(g, font, Math.max(1, level) + "/5", bx + total + R5 + 6, by - 3.4, 6.5, levelCol(level), al, 0, 0);
        g.pose().popPose();
        return (int) Math.ceil(y + 34 * sc);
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
        if (bt < 0 || bt > CALLOUT_HOLD + .3) return 0;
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

    /**
     * Frontline cut-in (first wave; user 10-26: redo it with the contest-won cut's power and camera work, the flying must
     * not look like sliding models, add flares and a transport). Dusk, true perspective, one moving camera: low in the
     * grass on a long lens, three Mi-24s and a Mi-8 come in head-on weaving over the treeline; the lens widens and cranes
     * up as the lead hops over it - rotor over the frame, grass flattened, the shot shaking with the blade slap - and whips
     * round after them as they dump flares and bank away toward the front burning under the setting sun. Returns its
     * bottom edge while shown.
     */
    private static int frontCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - frontAt, D = FRONT_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = FRONT_H, y = FRONT_Y, mid = y + bh / 2, gnd = -LOST_CAM;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double[] cam = frontCamAt(t), lead = frontHeli(0, t);
        double dist = Math.sqrt(sq(lead[0] - cam[0]) + sq(lead[1] - cam[1]) + sq(lead[2] - cam[2]));
        double pass = Math.exp(-sq((t - FRONT_PASS) / .32)), slap = Math.pow(Math.abs(Math.sin(t * 27)), 6);   // the blade slap as it goes over
        double amp = .1 + 1.8 * pass * (.45 + .55 * slap) + .25 * Math.exp(-sq((t - FRONT_PASS - .35) / .5));
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        double roll = 2.5 - 4 * ease(seg(t, 1.6, 3.6)) + 1.2 * ease(seg(t, 3.6, D)) + .8 * pass * Math.sin(t * 23);   // leaning into the whip, then settling
        double fz = cam[5];
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy); c.rotate(roll); c.translate(-cx, -mid);
        // the dusk: the sky graded down to the horizon, the sun low over the front behind the lens, its glow
        double yw = Math.toRadians(cam[3]);
        double hzS = frontProj(cam, cx, mid, cam[0] + Math.sin(yw) * 9000, gnd, cam[2] + Math.cos(yw) * 9000)[1];
        double sb = Math.toRadians(FRONT_SUN[0]);
        double[] sun = frontProj(cam, cx, mid, cam[0] + Math.sin(sb) * 9000, gnd + Math.tan(Math.toRadians(FRONT_SUN[1])) * 9000, cam[2] + Math.cos(sb) * 9000);
        c.fill(rect(cx - 270, hzS - 900, 540, 732), FRONT_SKY[0], .97f);
        vgrad(c, cx - 270, hzS - 170, 540, 170, FRONT_SKY);
        boolean sunUp = sun[2] > 0;
        if (sunUp) {
            for (int k = 6; k >= 1; k--) { double r = 6 + k * 11; c.fill(ThreatCanvas.circle(sun[0], sun[1], r, r), 0xFF9A50, .07f); }
            c.fill(ThreatCanvas.circle(sun[0], sun[1], 7.5, 7.5), 0xFFE0B0, 1f);
        }
        for (int k = 0; k < 12; k++) {   // streaks of lit cloud
            double a = Math.toRadians(k * 30);
            double[] q = frontProj(cam, cx, mid, Math.sin(a) * 3000, gnd + 260 + 60 * fHash(k), Math.cos(a) * 3000);
            if (q[2] > 0) c.fill(ThreatCanvas.circle(q[0], q[1], 60 + 30 * fHash(k + 9), 2.2), 0xD0603A, .18f);
        }
        for (int k = 0; k < 16; k++) {   // the cloud deck overhead, lit from under by the sunset: what they go dark against when the lens looks up
            double[] q = frontProj(cam, cx, mid, (fHash(k + 70) - .5) * 1800, gnd + 380 + 220 * fHash(k + 80), (fHash(k + 90) - .5) * 1800);
            if (q[2] < 50) continue;
            double kq = ZONE_F * fz / q[2];
            c.fill(ThreatCanvas.circle(q[0], q[1], 150 * kq, 34 * kq), k % 3 != 0 ? 0xB0503A : 0xD07048, .28f);
            c.fill(ThreatCanvas.circle(q[0] + 30 * kq, q[1] - 6 * kq, 90 * kq, 16 * kq), 0xE8905A, .16f);
        }
        // the far hills and the nearer treeline, both rings fixed in the world so the pan slides them past
        double[][] rings = {{2800, 30, 40, 3, 0x2A1820}, {700, 4, 10, 2.4, 0x160E12}};
        for (double[] rg : rings) {
            double R = rg[0], base = rg[1], amp2 = rg[2], st = rg[3];
            int k0 = (int) Math.floor((cam[3] - 100) / st), k1 = (int) Math.ceil((cam[3] + 100) / st), n = 0;
            double[] ridge = new double[2 * (k1 - k0 + 3)];
            for (int k = k0; k <= k1; k++) {
                double a = Math.toRadians(k * st), ht = base + amp2 * (.5 * fHash(Math.round(k * 7 + R)) + .5 * Math.abs(Math.sin(k * .37 + R))) + (R < 1000 && Math.floorMod(k, 3) == 0 ? 5 * fHash(k) : 0);
                double[] q = frontProj(cam, cx, mid, Math.sin(a) * R, gnd + ht, Math.cos(a) * R);
                if (q[2] > 0) { ridge[n++] = q[0]; ridge[n++] = q[1]; }
            }
            if (n > 4) { ridge[n++] = cx + 700; ridge[n++] = hzS + 60; ridge[n++] = cx - 700; ridge[n++] = hzS + 60; c.fill(java.util.Arrays.copyOf(ridge, n), (int) rg[4], 1f); }
        }
        // the front line: smoke columns lit from below where it burns, a gun flash now and then
        for (double[] sm : FRONT_SMOKE) {
            double a = Math.toRadians(sm[0]), bx = Math.sin(a) * sm[1], bz = Math.cos(a) * sm[1], phs = sm[2];
            double[] q0 = frontProj(cam, cx, mid, bx, gnd + 20, bz);
            if (q0[2] < 0) continue;
            double kq = ZONE_F * fz / q0[2];
            c.fill(ThreatCanvas.circle(q0[0], q0[1], 28 * kq, 6 * kq), 0xFF7A30, (float) (.35 + .15 * Math.sin(t * 5 + phs * 9)));
            for (int k = 0; k < 26; k++) {
                double u = (t * .04 + k / 26.0 + phs) % 1, j = fHash(k + phs * 50) - .5;
                double[] q = frontProj(cam, cx, mid, bx + 220 * u * u + 40 * j * u, gnd + 18 + 540 * Math.pow(u, 1.3), bz + 30 * j);
                double r = (34 + 100 * u) * kq;
                c.fill(ThreatCanvas.circle(q[0], q[1], r, r), mix(0x6A3226, 0x1E1418, Math.min(1, u * 1.4)), (float) (.2 * (1 - u * .8)));
            }
            double fl = Math.pow(Math.max(0, Math.sin(t * 2.3 + phs * 20)), 30);
            if (fl > .02) {
                c.fill(ThreatCanvas.circle(q0[0], q0[1] + 2 * kq, 26 * kq, 9 * kq), 0xFFB060, (float) (.35 * fl));
                double r = Math.max(.6, 4 * kq);
                c.fill(ThreatCanvas.circle(q0[0], q0[1] + 2 * kq, r, r), 0xFFF0C0, (float) fl);
            }
        }
        // the ground falling away from the horizon, the sun's light lying along it
        vgrad(c, cx - 270, hzS, 540, 90, FRONT_GROUND);
        c.fill(rect(cx - 270, hzS + 90, 540, 310), FRONT_GROUND[1], 1f);
        if (sunUp) c.fill(ThreatCanvas.circle(sun[0], hzS + 2, 160, 3), 0xFF8A40, .2f);
        // the downwash: where the lead's rotor presses the grass flat and lifts the dust
        double wa = Math.max(0, 1 - (lead[1] - gnd - 4) / 12);
        if (wa > 0) for (int i = 0; i < 26; i++) {   // a ring of dust rolling out under it
            double u = (t * 1.3 + i / 26.0) % 1, ang = i * 2.4, r = 3 + 18 * u;
            double[] q = frontProj(cam, cx, mid, lead[0] + Math.cos(ang) * r, gnd + .4 + 1.6 * u, lead[2] + Math.sin(ang) * r);
            if (q[2] < 1) continue;
            double kq = ZONE_F * fz / q[2];
            c.fill(ThreatCanvas.circle(q[0], q[1], (1.4 + 4.5 * u) * kq, (.7 + 2 * u) * kq), u < .3 ? 0xA06A4A : 0x6A4A3E, (float) (.14 * wa * (1 - u)));
        }
        // the grass and stones around the lens: the parallax, and what the downwash flattens
        for (int i = 0; i < 170; i++) {
            double gx = (fHash(i) - .5) * 160, gz = (fHash(i + 400) - .5) * 160;
            double[] q = frontProj(cam, cx, mid, gx, gnd, gz);
            if (q[2] < 9 * fz) continue;   // nearer, the long lens blows a tuft up into a pole
            double k = ZONE_F * fz / q[2], dx = gx - lead[0], dz = gz - lead[2], dd = Math.hypot(dx, dz) + .5, bk = wa * Math.max(0, 1 - dd / 26), bx = dx / dd * bk, bz = dz / dd * bk;
            if (i % 9 == 0) c.fill(ThreatCanvas.circle(q[0], q[1], .3 * k, .1 * k), 0x1C1418, .9f);   // a stone
            else for (int b2 = -1; b2 <= 1; b2++) {
                double[] tip = frontProj(cam, cx, mid, gx + b2 * .12 + bx * .5 + .04 * Math.sin(t * 2 + i), gnd + .35 * (1 - .7 * Math.hypot(bx, bz)), gz + bz * .5);
                c.line(q[0] + b2 * .06 * k, q[1], tip[0], tip[1], Math.max(.3, .03 * k), 0x1A1216, .85f);
            }
        }
        // the four, far to near; the flares' trails behind them, their burning heads over them
        frontFlares(c, t, cam, cx, mid, false);
        double[][] helis = new double[4][];
        for (int i = 0; i < 4; i++) helis[i] = frontPose(t, i);
        for (int i = 1; i < 4; i++) for (int j = i; j > 0 && frontProj(cam, cx, mid, helis[j][0], helis[j][1], helis[j][2])[2] > frontProj(cam, cx, mid, helis[j - 1][0], helis[j - 1][1], helis[j - 1][2])[2]; j--) { double[] sw = helis[j]; helis[j] = helis[j - 1]; helis[j - 1] = sw; }
        for (double[] hp : helis) {
            double d = frontProj(cam, cx, mid, hp[0], hp[1], hp[2])[2];
            if (d > 1.5) frontHind(c, hp, t, cam, cx, mid, Math.min(.75, Math.max(0, (d - 60) / 500)));
        }
        frontFlares(c, t, cam, cx, mid, true);
        // the tall grass right at the lens, thrashing in the downwash (not on the long lens: there it reads as poles)
        if (fz <= 1.2) for (int i = 0; i < 22; i++) {
            double a = Math.toRadians(-75 + 150 * fHash(i + 900)), r = 1.6 + 3 * fHash(i + 950), gx = Math.sin(a) * r, gz = Math.cos(a) * r;
            double[] q = frontProj(cam, cx, mid, gx, gnd, gz);
            if (q[2] < .6) continue;
            double dx = gx - lead[0], dz = gz - lead[2], dd = Math.hypot(dx, dz) + .5, bk = wa * Math.max(0, 1 - dd / 26), bx = dx / dd * bk, bz = dz / dd * bk;
            double thr = wa * pass * Math.sin(t * 31 + i * 1.7) * .25, ht = .55 + .35 * fHash(i), lean = .18 * (fHash(i + 30) - .5);
            double[] md = frontProj(cam, cx, mid, gx + bx * .5 + thr * .5 + lean * .4, gnd + ht * .55, gz + bz * .5);
            double[] tip = frontProj(cam, cx, mid, gx + bx * 1.1 + thr + lean + .05 * Math.sin(t * 1.5 + i), gnd + ht * (1 - .5 * Math.hypot(bx, bz)), gz + bz * 1.1);
            if (tip[1] < mid) continue;
            double wd = Math.max(.35, .012 * ZONE_F * fz / q[2]);
            c.fill(new double[]{q[0] - wd, q[1], md[0] - wd * .6, md[1], tip[0], tip[1], md[0] + wd * .6, md[1], q[0] + wd, q[1]}, 0x0E0A0C, .92f);   // a tapered blade
        }
        c.pop();
        if (sunUp) {   // the sun's streak across the lens
            c.fill(ThreatCanvas.circle(sun[0] + shx, sun[1] + shy, 170, 1.1), 0xFFB070, .22f);
            c.fill(ThreatCanvas.circle(sun[0] + shx, sun[1] + shy, 70, .5), 0xFFF0D0, .3f);
        }
        c.fill(rect(cx - bw / 2, top, bw, h), 0x2A1410, (float) (.25 * pass));   // the rotor's shadow sweeping the lens
        c.end();
        double brgD = (Math.toDegrees(Math.atan2(lead[0], lead[2])) + 360) % 360;
        String brg = String.format(java.util.Locale.ROOT, "%03d", (int) Math.round(brgD) % 360);
        String rng = dist >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f km", dist / 1000) : Math.round(dist) + " m";
        if (t > .3) text(g, font, decode("WAVE 01", t - .3, .3), cx - 188 + shx, y + 12 + shy, 6, W, al, 0, 1.2);
        if (t > .5) text(g, font, decode("ROTARY  ×4", t - .5, .3), cx - 188 + shx, y + 20 + shy, 6, HOS, al, 0, 1.2);
        if (t > .7) text(g, font, decode("RANGE  " + rng, t - .7, .3), cx + 104 + shx, y + 70 + shy, 6, W2, al, 0, 1.2);
        if (t > .9) text(g, font, decode("BRG  " + brg, t - .9, .3), cx + 104 + shx, y + 78 + shy, 6, W2, al, 0, 1.2);
        if (t > 4.4) text(g, font, decode("FRONT  ADVANCING", t - 4.4, .3), cx + 104 + shx, y + 86 + shy, 6, HOS, al, 0, 1.2);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "ENEMY FRONTLINE ADVANCING", "敌方前线部队开始行动");
        return (int) Math.ceil(y + bh);
    }

    private static double sq(double v) { return v * v; }

    /** A repeatable 0..1 scatter for the cut's grass, clouds and ridges. */
    static double fHash(double k) { double s = Math.sin(k * 127.1 + 311.7) * 43758.5453; return s - Math.floor(s); }

    /** The first-wave camera {x, y, z, yaw deg, pitch deg} to {screen x, screen y, depth}; the depth is not clamped (callers cull). cam[5] is the zoom. */
    static double[] frontProj(double[] cam, double cx, double cy, double x, double y, double z) {
        double f = ZONE_F * cam[5], cyw = Math.cos(Math.toRadians(cam[3])), syw = Math.sin(Math.toRadians(cam[3])), cp = Math.cos(Math.toRadians(cam[4])), sp = Math.sin(Math.toRadians(cam[4]));
        double dx = x - cam[0], dy = y - cam[1], dz = z - cam[2], x1 = dx * cyw - dz * syw, z1 = dx * syw + dz * cyw, y1 = dy * cp - z1 * sp, z2 = dy * sp + z1 * cp, zz = Math.max(z2, .3);
        return new double[]{cx + f * x1 / zz, cy - f * y1 / zz, z2};
    }

    /** The dolly (Bezier, eased) and where it looks: after the lead, lagging, tight on it as it goes over, the whip carrying on round behind the lens. */
    private static double[] frontCamAt(double t) {
        double u = ease(seg(t, 0, FRONT_LEN)), v = 1 - u;
        double[] b = {v * v * v, 3 * v * v * u, 3 * v * u * u, u * u * u}, c = new double[3];
        for (int k = 0; k < 3; k++) for (int i = 0; i < 4; i++) c[k] += b[i] * FRONT_CAM[i][k];
        double lag = .5 - .42 * Math.exp(-sq((t - FRONT_PASS) / .45));
        double[] aim = frontHeli(0, t - lag);
        double yaw = Math.toDegrees(Math.atan2(aim[0] - c[0], aim[2] - c[2]));
        double pitch = Math.toDegrees(Math.atan2(aim[1] - c[1], Math.hypot(aim[0] - c[0], aim[2] - c[2])));
        double zoom = 1 + .7 * (1 - ease(seg(t, .2, 2.5))) + .3 * ease(seg(t, 3.8, FRONT_LEN));   // long lens on the far ones, wide for the pass, closing in again
        double low = Math.toDegrees(Math.atan(22 / (ZONE_F * zoom)));   // aim so they sit below the title, the horizon low in the frame
        double cap = Math.toDegrees(Math.atan(34 / (ZONE_F * zoom))) + 22 * Math.exp(-sq((t - FRONT_PASS) / .8));   // keep the horizon in frame, except to look up at the lead going over
        return new double[]{c[0], c[1], c[2], yaw > 100 ? yaw - 360 : yaw, Math.max(.5, Math.min(cap, pitch + low)), zoom};
    }

    private static double[] frontSig, frontXs, frontZs, frontHd;

    /** Metres along the route from the pass at tau s from it: 64 m/s, easing to 58 as it goes over. */
    private static double frontSigma(double tau) {
        if (frontSig == null) {
            double[] tab = new double[2401];
            double hs = 1 / 240.0;
            for (int i = 1; i <= 2400; i++) { double uu = -5 + i * hs - hs / 2; tab[i] = tab[i - 1] + (64 - 6 * Math.exp(-uu * uu / 2.5)) * hs; }
            double z = tab[1200];
            for (int i = 0; i <= 2400; i++) tab[i] -= z;
            frontSig = tab;
        }
        double k = Math.max(0, Math.min(2399.999, (tau + 5) * 240));
        int i = (int) Math.floor(k);
        return frontSig[i] + (frontSig[i + 1] - frontSig[i]) * (k - i);
    }

    private static double frontRamp(double x) { double u = Math.max(0, Math.min(1, x + .5)); return u * u * (3 - 2 * u); }

    private static double frontCurv(double q) {
        double k = 0;
        for (double[] tn : FRONT_TURNS) k += tn[2] * frontRamp((q - tn[0]) / 80) * frontRamp((tn[1] - q) / 80);
        return k;
    }

    /** The route at sig m from the pass: {x, z, left normal x, z, height over the ground}. The heading is integrated through a curvature that eases in and out (no step: the wingmen would jolt). */
    private static double[] frontPath(double sig) {
        int n = 2000;
        double hs = .5;
        if (frontXs == null) {
            double[] xs = new double[2 * n + 1], zs = new double[2 * n + 1], hd = new double[2 * n + 1];
            xs[n] = FRONT_OVER[0]; zs[n] = FRONT_OVER[1]; hd[n] = Math.atan2(1, FRONT_OVER[2]);
            for (int dir = 1; dir >= -1; dir -= 2) for (int i = n; i != n + dir * n; i += dir) {
                double q = (i - n) * hs, m = q + dir * hs / 2, kk = frontCurv(m), hh = hd[i] + dir * hs * kk / 2;
                hd[i + dir] = hd[i] + dir * hs * kk; xs[i + dir] = xs[i] + dir * hs * Math.cos(hh); zs[i + dir] = zs[i] - dir * hs * Math.sin(hh);
            }
            frontXs = xs; frontZs = zs; frontHd = hd;
        }
        double f = Math.max(0, Math.min(2 * n - 1e-6, n + sig / hs));
        int i = (int) Math.floor(f);
        double u = f - i, x = frontXs[i] + (frontXs[i + 1] - frontXs[i]) * u, z = frontZs[i] + (frontZs[i + 1] - frontZs[i]) * u, h = frontHd[i] + (frontHd[i + 1] - frontHd[i]) * u;
        double dx = Math.cos(h), dz = -Math.sin(h);
        double hgt = 6 + 2.5 * Math.exp(-sig * sig / 3600) + .04 * ((sig + Math.hypot(sig, 80)) / 2 - 40);   // nap of the earth, hopping up over the lens, climbing away (smooth: a kink here jolted the wingmen)
        return new double[]{x, z, dz, -dx, hgt};
    }

    /** Helicopter i's position at t: its own line (the lead's, set out to the left), so it flies its own way. */
    private static double[] frontHeli(int i, double t) {
        double[] wg = FRONT_WING[i], p = frontPath(frontSigma(t - FRONT_PASS - wg[0]));
        return new double[]{p[0] + p[2] * wg[2], -LOST_CAM + p[4] + wg[1] + .35 * Math.sin(t * 1.4 + wg[3]), p[1] + p[3] * wg[2]};
    }

    /** {x, y, z, nose x, y, z, rotor axis x, y, z, phase, type}: the attitude follows from its motion - the rotor's pull is gravity plus its acceleration plus drag. */
    private static double[] frontPose(double t, int i) {
        double hh = .45, ph = FRONT_WING[i][3];
        double[] p = frontHeli(i, t), a = frontHeli(i, t - hh), b = frontHeli(i, t + hh), v = new double[3], acc = new double[3];
        for (int j = 0; j < 3; j++) { v[j] = (b[j] - a[j]) / (2 * hh); acc[j] = (b[j] - 2 * p[j] + a[j]) / (hh * hh); }
        double vl = Math.max(1e-6, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
        double[] fv = {v[0] / vl, v[1] / vl, v[2] / vl};
        double along = fv[0] * acc[0] + fv[1] * acc[1] + fv[2] * acc[2], cut = Math.max(-2, Math.min(2, along)) - along;   // a gentle surge at most
        double[] up = new double[3];
        for (int j = 0; j < 3; j++) up[j] = acc[j] + fv[j] * cut + .025 * v[j] + (j == 1 ? 9.8 : 0);   // banks into the turn, noses down to run, flares to slow
        double[] side = {fv[1] * up[2] - fv[2] * up[1], fv[2] * up[0] - fv[0] * up[2], fv[0] * up[1] - fv[1] * up[0]};
        double sl = Math.max(1e-6, Math.sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2])), ul = Math.max(1e-6, Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]));
        double gust = .025 * Math.sin(t * 2.3 + ph * 3) + .015 * Math.sin(t * 5.1 + ph), bob = .02 * Math.sin(t * 1.9 + ph * 2);   // a little rough air
        for (int j = 0; j < 3; j++) up[j] = up[j] / ul + side[j] / sl * gust + fv[j] * bob;
        double ul2 = Math.max(1e-6, Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]));
        for (int j = 0; j < 3; j++) up[j] /= ul2;
        double dv = fv[0] * up[0] + fv[1] * up[1] + fv[2] * up[2];
        double[] f0 = {fv[0] - up[0] * dv, fv[1] - up[1] * dv, fv[2] - up[2] * dv};
        double fl = Math.max(1e-6, Math.sqrt(f0[0] * f0[0] + f0[1] * f0[1] + f0[2] * f0[2]));
        return new double[]{p[0], p[1], p[2], f0[0] / fl, f0[1] / fl, f0[2] / fl, up[0], up[1], up[2], ph, FRONT_WING[i][4]};
    }

    /** The salvoes: each flare kicked out sideways and back, dragging to a stop and sinking; the smoke trail behind it, or (glow) its burning head. */
    private static void frontFlares(ThreatCanvas c, double t, double[] cam, double cx, double cy, boolean glow) {
        for (double[] sv : FRONT_FLARES) for (int k = 0; k < 6; k++) {
            int i = (int) sv[0];
            double tr = sv[1] + .13 * (k / 2), tau = t - tr;
            if (tau <= 0 || tau > 3) continue;
            double sb = k % 2 == 1 ? 1 : -1;
            double[] ps = frontPose(tr, i), a = frontHeli(i, tr - .05), b = frontHeli(i, tr + .05);
            double[] f = {ps[3], ps[4], ps[5]}, up = {ps[6], ps[7], ps[8]}, s = {f[1] * up[2] - f[2] * up[1], f[2] * up[0] - f[0] * up[2], f[0] * up[1] - f[1] * up[0]};
            double kick = 16 + 4 * fHash(k + i * 7);
            double[] p0 = new double[3], v0 = new double[3];
            for (int j = 0; j < 3; j++) { p0[j] = ps[j] - f[j] * 2.5 - up[j] * .6 + s[j] * sb * .9; v0[j] = (b[j] - a[j]) / .1 - f[j] * 8 + s[j] * sb * kick - up[j] * 3; }
            if (!glow) {   // the trail: thickening, greying, fading back toward the release; right at the lens it would smear the frame
                double[] prev = null;
                for (int j = 0; j <= 12; j++) {
                    double u = Math.max(0, tau - j * .09), e = (1 - Math.exp(-1.6 * u)) / 1.6;
                    double[] q = frontProj(cam, cx, cy, p0[0] + v0[0] * e, p0[1] + v0[1] * e - 2.4 * u * u, p0[2] + v0[2] * e);
                    if (q[2] < 12) { prev = null; continue; }
                    if (prev != null) c.line(prev[0], prev[1], q[0], q[1], Math.min(2.5, Math.max(.5, (.25 + .05 * j) * ZONE_F * cam[5] / q[2])), 0xD8C8B8, (float) (.35 * (1 - j / 13.0)));
                    prev = q;
                    if (u == 0) break;
                }
                continue;
            }
            double e = (1 - Math.exp(-1.6 * tau)) / 1.6, burn = Math.max(0, 1 - Math.max(0, tau - 2.1) / .9), fl = .75 + .25 * Math.sin(t * 47 + k * 2.3);
            double[] q = frontProj(cam, cx, cy, p0[0] + v0[0] * e, p0[1] + v0[1] * e - 2.4 * tau * tau, p0[2] + v0[2] * e);
            if (q[2] < 3 || burn <= 0) continue;
            double r = Math.min(2.2, Math.max(.7, .35 * ZONE_F * cam[5] / q[2]));
            c.fill(ThreatCanvas.circle(q[0], q[1], r * 5, r * 5), 0xFFB050, (float) (.16 * burn * fl));
            c.fill(ThreatCanvas.circle(q[0], q[1], r * 2, r * 2), 0xFFD890, (float) (.45 * burn * fl));
            c.fill(ThreatCanvas.circle(q[0], q[1], r, r), 0xFFFBE8, (float) burn);
        }
    }

    /** A point of the helicopter hp (frontPose) in its own frame (a along the nose, b to the side, c up), projected. */
    private static double[] frontPt(double[] hp, double[] s, double a, double b, double cc, double[] cam, double cx, double cy) {
        return frontProj(cam, cx, cy, hp[0] + hp[3] * a + s[0] * b + hp[6] * cc, hp[1] + hp[4] * a + s[1] * b + hp[7] * cc, hp[2] + hp[5] * a + s[2] * b + hp[8] * cc);
    }

    /** A section ring of the helicopter: 14 points {x0, y0, x1, y1, ...}. */
    private static double[] frontRing(double[] hp, double[] s, double a, double rb, double rc, double cc, double bb, double[] cam, double cx, double cy) {
        double[] o = new double[28];
        for (int k = 0; k < 14; k++) {
            double q = k / 14.0 * Math.PI * 2;
            double[] p = frontPt(hp, s, a, bb + rb * Math.cos(q), cc + rc * Math.sin(q), cam, cx, cy);
            o[2 * k] = p[0]; o[2 * k + 1] = p[1];
        }
        return o;
    }

    /** Convex hull (monotone chain) of points {x0, y0, x1, y1, ...}. */
    static double[] frontHull(double[] pts) {
        int n = pts.length / 2;
        int[] idx = new int[n];   // insertion sort by x, then y (a handful of points; no comparator class on the render path)
        for (int i = 0; i < n; i++) {
            int j = i;
            while (j > 0 && (pts[2 * idx[j - 1]] > pts[2 * i] || pts[2 * idx[j - 1]] == pts[2 * i] && pts[2 * idx[j - 1] + 1] > pts[2 * i + 1])) { idx[j] = idx[j - 1]; j--; }
            idx[j] = i;
        }
        int[] hull = new int[2 * n];
        int m = 0;
        for (int pass = 0; pass < 2; pass++) {
            int start = m;
            for (int j = 0; j < n; j++) {
                int v = idx[pass == 0 ? j : n - 1 - j];
                while (m - start >= 2) {
                    int o = hull[m - 2], a = hull[m - 1];
                    double cr = (pts[2 * a] - pts[2 * o]) * (pts[2 * v + 1] - pts[2 * o + 1]) - (pts[2 * a + 1] - pts[2 * o + 1]) * (pts[2 * v] - pts[2 * o]);
                    if (cr > 0) break;
                    m--;
                }
                hull[m++] = v;
            }
            m--;   // the last point starts the other chain
        }
        double[] out = new double[2 * m];
        for (int i = 0; i < m; i++) { out[2 * i] = pts[2 * hull[i]]; out[2 * i + 1] = pts[2 * hull[i] + 1]; }
        return out;
    }

    /** The sections' radii {across, up, centre height} at a for tube profile id. */
    private static double[] frontProf(int id, double a) {
        switch (id) {
            case 0: return new double[]{.26, .26, -.85};   // Mi-24 rocket pod
            case 1: return new double[]{.42, .42, 1.45};   // Mi-24 engine
            case 2: case 3: {   // Mi-24 cabin, boom, nose (3: its upper flanks)
                double[] r;
                if (a > 6.6) { double e = Math.sqrt(Math.max(.05, 1 - sq((a - 6.6) / 2.1))); r = new double[]{.55 * e, .7 * e, -.2}; }
                else if (a > -1.6) r = new double[]{1.05, 1.15, 0};
                else if (a > -3.4) r = new double[]{1.05 - .32 * (-1.6 - a), 1.15 - .3 * (-1.6 - a), .1 * (-1.6 - a)};
                else r = new double[]{Math.max(.24, .48 - .045 * (-3.4 - a)), Math.max(.28, .6 - .05 * (-3.4 - a)), .18 + .04 * (-3.4 - a)};
                return id == 2 ? r : new double[]{r[0] * .92, r[1] * .55, r[2] + r[1] * .4};
            }
            case 4: return new double[]{.75, .55, 1.25};   // Mi-24 gearbox fairing
            case 5: return new double[]{.44, .44, -.5};   // Mi-8 fuel tank
            case 6: case 7: {   // Mi-8 cabin and nose (7: its upper flanks)
                double[] r;
                if (a > 5) r = new double[]{1.2 * Math.sqrt(Math.max(.06, 1 - sq((a - 5) / 2.3))), 1.3 * Math.sqrt(Math.max(.06, 1 - sq((a - 5) / 2.6))), -.1};
                else if (a > -3) r = new double[]{1.2, 1.35, .1};
                else r = new double[]{1.2 - .14 * (-3 - a), 1.35 - .16 * (-3 - a), .1 + .2 * (-3 - a)};
                return id == 6 ? r : new double[]{r[0] * .9, r[1] * .5, r[2] + r[1] * .42};
            }
            case 8: return new double[]{Math.max(.26, .62 + .045 * (a + 4.6)), Math.max(.3, .7 + .05 * (a + 4.6)), .9 + .06 * (-4.6 - a)};   // Mi-8 tail boom
            default: return new double[]{1.0, .55, 1.75 - (a < -.6 ? .15 * (-.6 - a) : 0)};   // Mi-8 engine cowling
        }
    }

    /** A tube along a from a0 to a1 in n sections: the hull of each pair of neighbouring rings (smooth up close, no ring seams). */
    private static void frontTube(List<double[]> parts, List<Integer> cols, int col, int id, double a0, double a1, int n, double bb, double[] hp, double[] s, double[] cam, double cx, double cy) {
        double[] prev = null;
        for (int i = 0; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n;
            double[] pr = frontProf(id, a), ring = frontRing(hp, s, a, pr[0], pr[1], pr[2], bb, cam, cx, cy);
            if (prev != null) {
                double[] both = new double[prev.length + ring.length];
                System.arraycopy(prev, 0, both, 0, prev.length); System.arraycopy(ring, 0, both, prev.length, ring.length);
                parts.add(frontHull(both)); cols.add(col);
            }
            prev = ring;
        }
    }

    private static double[] frontFlat(double[] hp, double[] s, double[][] local, double[] cam, double cx, double cy) {
        double[] o = new double[2 * local.length];
        for (int k = 0; k < local.length; k++) { double[] q = frontPt(hp, s, local[k][0], local[k][1], local[k][2], cam, cx, cy); o[2 * k] = q[0]; o[2 * k + 1] = q[1]; }
        return o;
    }

    /**
     * A Mi-24 (or the Mi-8 trailing them) in true perspective, backlit by the dusk and hazed with distance: the rotor disc
     * and blades (under the rest seen from above, over it from below), the tail rotor on its side, the far stub wing and
     * pods, engines, cabin and boom with its lit upper flanks, fin and tailplane, the stepped canopies, the near side; the
     * dusk on the upper edges, the hot exhausts, the belly beacon.
     */
    private static void frontHind(ThreatCanvas c, double[] hp, double t, double[] cam, double cx, double cy, double haze) {
        double[] s = {hp[4] * hp[8] - hp[5] * hp[7], hp[5] * hp[6] - hp[3] * hp[8], hp[3] * hp[7] - hp[4] * hp[6]};
        double[] c0 = frontPt(hp, s, 0, 0, 0, cam, cx, cy);
        if (c0[2] < 1) return;
        double kz = ZONE_F * cam[5] / c0[2], ph = hp[9];
        boolean hip = hp[10] > .5;
        double near = Math.signum(s[0] * (cam[0] - hp[0]) + s[1] * (cam[1] - hp[1]) + s[2] * (cam[2] - hp[2]));
        if (near == 0) near = 1;
        boolean above = hp[6] * (cam[0] - hp[0]) + hp[7] * (cam[1] - hp[1]) + hp[8] * (cam[2] - hp[2]) > 0;
        double far = -near, rr = hip ? 10.6 : 8.6;
        double[] tr = hip ? new double[]{-12.4, -.6, 2.7, 1.95} : new double[]{-9.6, -.55, 2.1, 1.9}, hub = hip ? new double[]{.2, 0, 3.1} : new double[]{.4, 0, 2.5};
        if (above) frontRotor(c, hp, s, hub, rr, hip ? 18 : 20.5, t, ph, kz, haze, cam, cx, cy);
        if (near > 0) frontTailRotor(c, hp, s, tr, t, kz, haze, cam, cx, cy);
        List<double[]> parts = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        if (hip) {
            frontTube(parts, cols, 0x2A2624, 5, 2.6, -1.2, 2, 1.45 * far, hp, s, cam, cx, cy);   // the far fuel tank
            frontTube(parts, cols, 0x2C2826, 6, -5.2, 7.1, 16, 0, hp, s, cam, cx, cy);   // the cabin and nose
            frontTube(parts, cols, 0x3A3330, 7, -5.2, 7.1, 16, 0, hp, s, cam, cx, cy);   // its upper flanks
            frontTube(parts, cols, 0x2A2624, 8, -4.6, -12.8, 8, 0, hp, s, cam, cx, cy);   // the tail boom
            parts.add(frontFlat(hp, s, new double[][]{{-11.6, 0, 1.2}, {-12.6, 0, 3.4}, {-13.4, 0, 3.4}, {-13, 0, 1.1}}, cam, cx, cy)); cols.add(0x2A2624);   // the fin
            for (int sb = -1; sb <= 1; sb += 2) { parts.add(frontFlat(hp, s, new double[][]{{-10.4, .2 * sb, 1.3}, {-10.8, 1.5 * sb, 1.3}, {-11.3, 1.5 * sb, 1.3}, {-11.1, .2 * sb, 1.3}}, cam, cx, cy)); cols.add(0x2A2624); }
            frontTube(parts, cols, 0x332E2B, 9, 4.2, -1.4, 4, 0, hp, s, cam, cx, cy);   // the engine cowling
            for (int i = 0; i <= 3; i++) { double a = 6.6 - i * .4; parts.add(frontRing(hp, s, a, .95 - .05 * i, .5, .55, 0, cam, cx, cy)); cols.add(0x3A4048); }   // the glazed nose
            frontTube(parts, cols, 0x332E2B, 5, 2.6, -1.2, 2, 1.45 * near, hp, s, cam, cx, cy);   // the near fuel tank
            for (double a : new double[]{3.2, 1.6, 0, -1.6}) { parts.add(frontFlat(hp, s, new double[][]{{a, 1.22 * near, .3}, {a + .55, 1.22 * near, .3}, {a + .55, 1.22 * near, .8}, {a, 1.22 * near, .8}}, cam, cx, cy)); cols.add(0x1C2228); }   // cabin windows
        } else {
            double[][] wingF = {{1.6, .9 * far, .15}, {.1, 3.4 * far, -.45}, {-.9, 3.4 * far, -.45}, {-.6, .9 * far, .15}}, wingN = {{1.6, .9 * near, .15}, {.1, 3.4 * near, -.45}, {-.9, 3.4 * near, -.45}, {-.6, .9 * near, .15}};
            parts.add(frontFlat(hp, s, wingF, cam, cx, cy)); cols.add(0x25211F);   // the far stub wing and its rocket pods
            frontTube(parts, cols, 0x1F1B1A, 0, 1.3, -.8, 2, 2.3 * far, hp, s, cam, cx, cy);
            frontTube(parts, cols, 0x1F1B1A, 0, 1.3, -.8, 2, 3.05 * far, hp, s, cam, cx, cy);
            frontTube(parts, cols, 0x2C2826, 1, 3.4, .2, 3, -.62 * near, hp, s, cam, cx, cy);   // the far engine
            frontTube(parts, cols, 0x2A2624, 2, -9.2, 8.6, 20, 0, hp, s, cam, cx, cy);   // the cabin, the tapering boom, the nose
            frontTube(parts, cols, 0x3A3330, 3, -9.2, 8.6, 20, 0, hp, s, cam, cx, cy);   // its upper flanks catching the sky
            parts.add(frontFlat(hp, s, new double[][]{{-8.4, 0, .5}, {-9.9, 0, 3.1}, {-10.6, 0, 3.1}, {-9.6, 0, .4}}, cam, cx, cy)); cols.add(0x2A2624);   // the fin
            for (int sb = -1; sb <= 1; sb += 2) { parts.add(frontFlat(hp, s, new double[][]{{-7.4, .2 * sb, .4}, {-7.9, 1.6 * sb, .5}, {-8.4, 1.6 * sb, .5}, {-8.2, .2 * sb, .4}}, cam, cx, cy)); cols.add(0x2A2624); }   // the tailplane
            frontTube(parts, cols, 0x332E2B, 4, 1.8, -1.2, 2, 0, hp, s, cam, cx, cy);   // the gearbox fairing
            for (int i = 0; i <= 3; i++) { double a = 7.3 - i * .35; parts.add(frontRing(hp, s, a, .5 - .05 * i, .45, .55 - .05 * i, 0, cam, cx, cy)); cols.add(0x3A4048); }   // the gunner's bubble
            for (int i = 0; i <= 4; i++) { double a = 5.6 - i * .35; parts.add(frontRing(hp, s, a, .55, .5, 1.05, 0, cam, cx, cy)); cols.add(0x3A4048); }   // the pilot's, stepped up behind
            frontTube(parts, cols, 0x332E2B, 1, 3.4, .2, 3, .62 * near, hp, s, cam, cx, cy);   // the near engine
            parts.add(frontFlat(hp, s, wingN, cam, cx, cy)); cols.add(0x2C2826);   // the near stub wing and pods
            frontTube(parts, cols, 0x24201E, 0, 1.3, -.8, 2, 2.3 * near, hp, s, cam, cx, cy);
            frontTube(parts, cols, 0x24201E, 0, 1.3, -.8, 2, 3.05 * near, hp, s, cam, cx, cy);
        }
        c.push(); c.translate(0, -Math.max(.4, .05 * kz));
        for (double[] p : parts) c.fill(p, mix(0xE08A50, 0x6A4A52, haze), .35f);   // the dusk on its upper edges
        c.pop();
        for (int i = 0; i < parts.size(); i++) c.fill(parts.get(i), mix(cols.get(i), 0x6A4A52, haze), 1f);
        if (hip) {
            double[][] wheels = {{5, 0}, {-1, 1.7}, {-1, -1.7}};
            for (double[] wh : wheels) { double[] q = frontPt(hp, s, wh[0], wh[1], -1.55, cam, cx, cy); double r = Math.max(.4, .38 * kz); c.fill(ThreatCanvas.circle(q[0], q[1], r, r), mix(0x141113, 0x6A4A52, haze), 1f); }   // fixed wheels
        } else {
            double[] q = frontPt(hp, s, 8.1, 0, -.75, cam, cx, cy);
            double r = Math.max(.4, .28 * kz);
            c.fill(ThreatCanvas.circle(q[0], q[1], r, r), mix(0x141113, 0x6A4A52, haze), 1f);   // the chin turret
        }
        for (int sb = -1; sb <= 1; sb += 2) {   // the engines' hot exhausts
            double[] e = hip ? frontPt(hp, s, -1.3, .55 * sb, 1.75, cam, cx, cy) : frontPt(hp, s, .1, .62 * sb, 1.45, cam, cx, cy);
            double r1 = Math.max(.5, .38 * kz), r2 = Math.max(.3, .18 * kz);
            c.fill(ThreatCanvas.circle(e[0], e[1], r1, r1), 0xFF8A40, (float) (.25 * (1 - haze)));
            c.fill(ThreatCanvas.circle(e[0], e[1], r2, r2), 0xFFC070, (float) (.6 * (1 - haze)));
        }
        if (Math.floorMod((int) Math.floor(t * 1.6 + ph), 2) == 0) {   // the belly beacon
            double[] q = hip ? frontPt(hp, s, -2, 0, -1.4, cam, cx, cy) : frontPt(hp, s, -1, 0, -1.1, cam, cx, cy);
            double r1 = Math.max(1.4, .55 * kz), r2 = Math.max(.6, .2 * kz);
            c.fill(ThreatCanvas.circle(q[0], q[1], r1, r1), 0xFF3A2A, .2f);
            c.fill(ThreatCanvas.circle(q[0], q[1], r2, r2), 0xFF5A4A, .95f);
        }
        if (near < 0) frontTailRotor(c, hp, s, tr, t, kz, haze, cam, cx, cy);
        if (!above) frontRotor(c, hp, s, hub, rr, hip ? 18 : 20.5, t, ph, kz, haze, cam, cx, cy);
    }

    /** Five blades and the disc they blur into, the mast; ghosts trail each blade. */
    private static void frontRotor(ThreatCanvas c, double[] hp, double[] s, double[] hub, double rr, double spin, double t, double ph, double kz, double haze, double[] cam, double cx, double cy) {
        double[] disc = new double[60];
        for (int k = 0; k < 30; k++) {
            double q = k / 30.0 * Math.PI * 2;
            double[] p = frontPt(hp, s, hub[0] + rr * Math.cos(q), rr * Math.sin(q), hub[2] + .35 * Math.cos(q), cam, cx, cy);
            disc[2 * k] = p[0]; disc[2 * k + 1] = p[1];
        }
        c.fill(disc, mix(0x2A2426, 0x6A4A52, haze), .14f);
        c.stroke(disc, true, .4, mix(0x3A3034, 0x6A4A52, haze), .22f);
        double[] hq = frontPt(hp, s, hub[0], hub[1], hub[2], cam, cx, cy);
        int bl = mix(0x151214, 0x6A4A52, haze);
        float[] ghost = {.75f, .32f, .16f, .07f};
        for (int k = 0; k < 5; k++) for (int gk = 0; gk < 4; gk++) {
            double q = t * spin + ph + k / 5.0 * Math.PI * 2 - gk * .09;
            double[] p = frontPt(hp, s, hub[0] + rr * Math.cos(q), rr * Math.sin(q), hub[2] + .35 * Math.cos(q), cam, cx, cy);
            c.line(hq[0], hq[1], p[0], p[1], Math.max(.4, .32 * kz), bl, ghost[gk]);
        }
        double r = Math.max(.4, .3 * kz);
        c.fill(ThreatCanvas.circle(hq[0], hq[1], r, r), bl, 1f);
    }

    /** The tail rotor {a, b, c, radius} on its side of the boom: a disc and three blades. */
    private static void frontTailRotor(ThreatCanvas c, double[] hp, double[] s, double[] tr, double t, double kz, double haze, double[] cam, double cx, double cy) {
        double[] o = new double[32];
        for (int k = 0; k < 16; k++) {
            double q = k / 16.0 * Math.PI * 2;
            double[] p = frontPt(hp, s, tr[0] + tr[3] * Math.cos(q), tr[1], tr[2] + tr[3] * Math.sin(q), cam, cx, cy);
            o[2 * k] = p[0]; o[2 * k + 1] = p[1];
        }
        c.fill(o, mix(0x2A2426, 0x6A4A52, haze), .18f);
        double[] c0 = frontPt(hp, s, tr[0], tr[1], tr[2], cam, cx, cy);
        for (int k = 0; k < 3; k++) {
            double q = t * 37 + k * 2.09;
            double[] p = frontPt(hp, s, tr[0] + tr[3] * Math.cos(q), tr[1], tr[2] + tr[3] * Math.sin(q), cam, cx, cy);
            c.line(c0[0], c0[1], p[0], p[1], Math.max(.3, .18 * kz), mix(0x151214, 0x6A4A52, haze), .6f);
        }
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
        int slotRow = 0;   // what the failure costs: more enemy slots
        if (!onDesk && budgetAir > 0 && mt > 2.6) text(g, font, decode("AIR SLOT  +" + budgetAir, mt - 2.6, .3), cx + 122 + shx, y + 78 + shy + 8 * slotRow++, 6, HOS, al, 0, 1.2);
        if (!onDesk && budgetBmr > 0 && mt > 2.8) text(g, font, decode("BMR SLOT  +" + budgetBmr, mt - 2.8, .3), cx + 122 + shx, y + 78 + shy + 8 * slotRow, 6, HOS, al, 0, 1.2);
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

    /** Rally-point strike side-mission cut-in; returns its bottom edge while shown. */
    private static int zoneCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - zoneAt, D = ZONE_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = 92, y = FRONT_Y, mid = y + bh / 2, hz = y + 52;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        // idle; the C-17's roar building and going over; the turret stopping
        double amp = .18 + .9 * seg(t, 2.2, 3) + 3.4 * Math.exp(-Math.pow((t - ZONE_OVER) / .3, 2)) + .7 * Math.exp(-Math.pow((t - ZONE_TURN[1] - .03) / .07, 2));
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, bh, ZONE_SKY, al);
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy); c.rotate(-3); c.translate(-cx, -mid);   // the fixed lens, a touch off level
        c.fill(new double[]{cx - 260, hz + 1, cx - 150, hz - 5, cx - 30, hz - 2, cx + 60, hz - 7, cx + 160, hz - 3, cx + 260, hz - 6, cx + 260, hz + 4, cx - 260, hz + 4}, 0x6A6458, .9f);   // far ridge
        c.fill(new double[]{cx - 260, hz + 1, cx + 260, hz, cx + 260, y + bh + 40, cx - 260, y + bh + 40}, 0x7A6E58, 1f);   // the plain
        for (int i = 0; i < 3; i++) {   // the bundles, out of the ramp close in and gliding down on their chutes right in front of the lens
            double d = t - ZONE_DROPS[i];
            if (d < 0) continue;
            double[] r0 = c17W(c17At(ZONE_DROPS[i]), -31, 0, -4), to = ZONE_DROP_TO[i];
            double gl = 1 - Math.exp(-1.1 * d), fall = Math.min(d, .5), land = .5 + (r0[1] - 1.225 + ZONE_CAM - .55) / 4.4;
            double[] wp = {r0[0] + (to[0] - r0[0]) * gl + .5 * Math.sin(d * 1.7 + i), Math.max(r0[1] - 4.9 * fall * fall - Math.max(0, d - .5) * 4.4, .55 - ZONE_CAM), r0[2] + (to[1] - r0[2]) * gl};
            zoneCargo(c, wp, .5 + .35 * Math.sin(d * 1.3 + i), outCubic(seg(d, .3, .7)), ease(seg(d, land, land + .9)), cx, hz, 1);
        }
        for (double tf : ZONE_FLARES) {   // the flares, three a side, arcing out and down on smoke trails
            double d0 = t - tf;
            if (d0 < 0) continue;
            double[] e = c17At(tf);
            float fade = (float) (1 - seg(d0, 2.2, 3.4));
            for (int side = -1; side <= 1; side += 2) for (int n = 0; n < 3; n++) {
                double a = -(.06 + n * .26);
                double[] dir = {C17_SPAN[0] * side * Math.cos(a), Math.sin(a), C17_SPAN[2] * side * Math.cos(a)};
                for (int k = 12; k >= 1; k--) {
                    double d1 = d0 - k * .1, d2 = d0 - (k - 1) * .1, age = k * .1;
                    if (d1 < 0 || flareOut(e, dir, d1)) continue;
                    double[] p1 = flareAt(cx, hz, e, dir, d1), p2 = flareAt(cx, hz, e, dir, flareOut(e, dir, d2) ? d1 : d2);
                    c.line(p1[0], p1[1], p2[0], p2[1], Math.max(.5, (.8 + 2.4 * age) * ZONE_F / p2[2]), 0xD8D0C4, (float) (.45 * (1 - age / 1.3)) * fade);
                }
                if (d0 < 2.2 && !flareOut(e, dir, d0)) {
                    double[] q = flareAt(cx, hz, e, dir, d0);
                    double k = ZONE_F / q[2], fl = .8 + .2 * Math.sin(t * 47 + n * 3 + side), gr = Math.max(1.6, 3.2 * k) * fl, cr = Math.max(.7, k);
                    c.fill(ThreatCanvas.circle(q[0], q[1], gr, gr), 0xFFF0B0, (float) (.35 * (1 - d0 / 2.2 * .5)));
                    c.fill(ThreatCanvas.circle(q[0], q[1], cr, cr), 0xFFFFFF, .95f);
                }
            }
        }
        double[] pl = c17At(t);
        if (t > .3 && pl[2] > 30) c17Fly(c, pl, cx, hz, t);
        for (double[] tk : ZONE_TANKS) {   // the two tanks broadside, far to near: each scaled by its depth, its deck showing a little more the nearer it is
            double sc = ZONE_F * .1 / tk[1], gy = hz + ZONE_F * ZONE_CAM / tk[1];
            double[] dv = zoneDrive(t - ZONE_BRAKE - tk[2]);
            t72(c, cx + ZONE_F * (tk[0] + dv[0]) / tk[1], gy - 12.6 * sc, sc,
                    (Math.atan2(tk[1], -tk[0]) - .06) * ease(seg(t, ZONE_TURN[0] + tk[2], ZONE_TURN[1] + tk[2])), 1 / tk[1], t + tk[1], dv[0] * 10, dv[1], dv[2], tk[0] + dv[0]);   // the gun swung to just off the lens
        }
        c.pop();
        if (t > ZONE_OVER - .15 && t < ZONE_OVER + .2) c.fill(rect(cx - bw / 2, y, bw, bh), 0x000000, (float) (.3 * Math.sin(Math.PI * (t - ZONE_OVER + .15) / .35)));   // its shadow over the lens
        c.end();
        if (t > .3) text(g, font, decode("T-72B  ×2", t - .3, .3), cx - 188 + shx, y + 12 + shy, 6, W, al, 0, 1.2);
        if (t > .5) text(g, font, decode("ARMOR ACTIVE", t - .5, .3), cx - 188 + shx, y + 20 + shy, 6, HOS, al, 0, 1.2);
        if (t > .7) text(g, font, decode("AD ZONES  ×" + zoneCount, t - .7, .3), cx + 122 + shx, y + 54 + shy, 6, W, al, 0, 1.2);   // the server's side mission: the zones to strike, the clock on it
        if (t > .9) { int left = (int) Math.max(0, Math.floor(zoneLimit - (t - .9))); text(g, font, decode(String.format(Locale.ROOT, "TIME LIMIT %d:%02d", left / 60, left % 60), t - .9, .3), cx + 122 + shx, y + 62 + shy, 6, W, al, 0, 1.2); }
        if (t > ZONE_DROPS[0]) text(g, font, decode("C-17  AIRDROP", t - ZONE_DROPS[0], .3), cx + 122 + shx, y + 70 + shy, 6, W2, al, 0, 1.2);
        if (t > ZONE_FLARES[0]) text(g, font, decode("FLARES", t - ZONE_FLARES[0], .3), cx + 122 + shx, y + 78 + shy, 6, HOS, al, 0, 1.2);
        if (t > ZONE_TURN[0]) text(g, font, decode("HIT RALLY POINT", t - ZONE_TURN[0], .3), cx + 122 + shx, y + 86 + shy, 6, AMB, al, 0, 1.2);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "SIDE MISSION · STRIKE THE ENEMY RALLY POINT", "支线任务 · 轰炸敌方集结点", AMB);
        return (int) Math.ceil(y + bh);
    }

    /** The lens: world metres (x right, y up, z ahead) to {screen x, screen y, depth}, true perspective, horizon at hz. */
    private static double[] zoneProj(double cx, double hz, double x, double y, double z) {
        if (camOn) {   // the moving camera: hz is then the picture's centre
            double dx = x - camX, dy = y - camY, dz = z - camZ, cyw = Math.cos(camYaw), syw = Math.sin(camYaw), cp = Math.cos(camPitch), sp = Math.sin(camPitch);
            double x1 = dx * cyw - dz * syw, z1 = dx * syw + dz * cyw, y1 = dy * cp - z1 * sp, z2 = Math.max(dy * sp + z1 * cp, .5);
            return new double[]{cx + ZONE_F * x1 / z2, hz - ZONE_F * y1 / z2, z2};
        }
        double zz = Math.max(z, 2);
        return new double[]{cx + ZONE_F * x / zz, hz - ZONE_F * y / zz, zz};
    }

    /** A tank u s after its brakes go on: {metres short of the stop (<= 0), hull pitch (deg, nose down +), the dust it raises (0..1)}. */
    private static double[] zoneDrive(double u) {
        double b = ZONE_BRAKE_LEN, v = ZONE_V;
        if (u < 0) return new double[]{v * u - v * b / 2, 0, 1};
        if (u < b) return new double[]{v * (u - u * u / (2 * b)) - v * b / 2, 2.2 * Math.sin(Math.PI / 2 * u / b), 1};
        double r = u - b;
        return new double[]{0, 2.2 * Math.exp(-4 * r) * Math.cos(9 * r), Math.exp(-1.2 * r)};   // stopped, rocking back on its springs, the dust settling
    }

    /** The C-17 at t: straight in from far off on the right, over the lens. */
    private static double[] c17At(double t) {
        double z = 1000 - 330 * (t - .3);
        return new double[]{-29.5 + .53 * z, ZONE_ALT, z};
    }

    /** A point of the C-17 at p, given in its own frame (a along the nose, b along the span, c up), in world metres. */
    private static double[] c17W(double[] p, double a, double b, double c) {
        return new double[]{p[0] + (C17_FWD[0] * a + C17_SPAN[0] * b) * .62, p[1] + c * .62, p[2] + (C17_FWD[2] * a + C17_SPAN[2] * b) * .62};
    }

    /** A flare d s after it left the C-17 at e along dir: kicked out, dragging back and down; in world metres. */
    private static double[] flareW(double[] e, double[] dir, double d) {
        double k = 1 - Math.exp(-1.8 * d), dr = -6 + 22 * (1 - Math.exp(-2 * d));
        return new double[]{e[0] + C17_FWD[0] * dr + dir[0] * 24 * k, e[1] - 2 + dir[1] * 24 * k - 1.6 * d * d, e[2] + C17_FWD[2] * dr + dir[2] * 24 * k};
    }

    /** The flare, projected. */
    private static double[] flareAt(double cx, double hz, double[] e, double[] dir, double d) { return zoneProj(cx, hz, flareW(e, dir, d)); }

    /** Whether the flare has come down on the ground by d s and burnt out there. */
    private static boolean flareOut(double[] e, double[] dir, double d) { return flareW(e, dir, d)[1] < .3 - ZONE_CAM; }

    /**
     * The C-17 at p from wherever the lens sees it, each point in true perspective: tailplane, fin and wings as flat parts;
     * the fuselage, gear sponsons and engine pods as rings stacked along their axes; the intakes, the open door and the
     * lowered ramp; sunlit edges, the belly's keel, the beacon.
     */
    private static void c17Fly(ThreatCanvas c, double[] p, double cx, double hz, double t) {
        List<double[]> polys = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        for (String d : C17_TAILPLANE) for (double[] part : ThreatPath.of(d).parts) { polys.add(c17Flat(part, p, cx, hz, 0)); cols.add(0x3C424B); }
        for (double[] part : ThreatPath.of(C17_FIN).parts) { polys.add(c17Flat(part, p, cx, hz, 1)); cols.add(0x363C44); }
        for (String d : C17_WING) for (double[] part : ThreatPath.of(d).parts) { polys.add(c17Flat(part, p, cx, hz, 2)); cols.add(0x3C424B); }
        c17Tube(polys, cols, p, cx, hz, -41, 44, 28, 0, 0, 0x3C424B);
        for (double s : new double[]{-5, 5}) c17Tube(polys, cols, p, cx, hz, -7, 10, 5, s, 1, 0x3A4049);
        double[][] pods = {{14, 1, 11}, {-14, 1, 11}, {25, -5, 5}, {-25, -5, 5}};
        for (double[] pd : pods) c17Tube(polys, cols, p, cx, hz, pd[1], pd[2], 4, pd[0], 2, 0x4A5059);
        for (double[] pd : pods) c17Tube(polys, cols, p, cx, hz, pd[2], pd[2], 0, pd[0], 3, 0x121418);   // the intakes
        polys.add(c17Pts(new double[]{-26, -3.2, -3.6, -37, -2.2, -.5, -37, 2.2, -.5, -26, 3.2, -3.6}, p, cx, hz)); cols.add(0x0E1014);   // the open cargo door
        polys.add(c17Pts(new double[]{-26, -3.2, -3.6, -33, -3, -5.8, -33, 3, -5.8, -26, 3.2, -3.6}, p, cx, hz)); cols.add(0x4A5059);   // the ramp, lowered
        c.push(); c.translate(0, -1);
        for (double[] pp : polys) c.fill(pp, 0xE0C08A, .4f);   // sunlit edges
        c.pop();
        for (int i = 0; i < polys.size(); i++) c.fill(polys.get(i), cols.get(i), 1f);
        double[] keel = new double[2 * 16];
        for (int i = 0; i < 16; i++) {
            double xs = -22 + 4 * i;
            double[] q = zoneProj(cx, hz, c17W(p, xs, 0, c17FusC(xs) - .95 * c17FusR(xs) + .6));
            keel[2 * i] = q[0]; keel[2 * i + 1] = q[1];
        }
        double kz = ZONE_F / Math.max(p[2], 2);
        c.stroke(keel, false, Math.max(.4, kz * 1.4), 0x4E555F, 1f);   // the belly's rounded keel
        if (((int) Math.floor(t * 1.6)) % 2 == 0) {   // the belly beacon
            double[] q = zoneProj(cx, hz, c17W(p, 2, 0, -5.2));
            double r1 = Math.max(.8, kz * .5), r2 = Math.max(2, kz * 1.6);
            c.fill(ThreatCanvas.circle(q[0], q[1], r1, r1), 0xFF5040, .9f);
            c.fill(ThreatCanvas.circle(q[0], q[1], r2, r2), 0xFF5040, .2f);
        }
    }

    private static double[] zoneProj(double cx, double hz, double[] wp) { return zoneProj(cx, hz, wp[0], wp[1], wp[2]); }

    /** A flat part of the C-17 to the screen: 0 the tailplane (on the fin's top), 1 the fin (side-on, y up), 2 the wing. */
    private static double[] c17Flat(double[] part, double[] p, double cx, double hz, int kind) {
        double[] o = new double[part.length];
        for (int k = 0; k < part.length; k += 2) {
            double[] q = zoneProj(cx, hz, kind == 1 ? c17W(p, part[k], 0, -part[k + 1]) : c17W(p, part[k], part[k + 1], kind == 0 ? 18 : 4));
            o[k] = q[0]; o[k + 1] = q[1];
        }
        return o;
    }

    /** Points of the C-17 in its own frame (triples) to the screen. */
    private static double[] c17Pts(double[] local, double[] p, double cx, double hz) {
        double[] o = new double[local.length / 3 * 2];
        for (int k = 0; k < local.length / 3; k++) {
            double[] q = zoneProj(cx, hz, c17W(p, local[3 * k], local[3 * k + 1], local[3 * k + 2]));
            o[2 * k] = q[0]; o[2 * k + 1] = q[1];
        }
        return o;
    }

    /** The fuselage's radius at station xs: the rounded nose, the cargo hold, the tail tapering. */
    private static double c17FusR(double xs) {
        return xs > 26 ? 5 * Math.sqrt(Math.max(.02, 1 - Math.pow((xs - 26) / 18.5, 2))) : xs < -22 ? 5 - 3.1 * (-22 - xs) / 20 : 5;
    }

    /** The fuselage's centre height at station xs: the tail sweeping up. */
    private static double c17FusC(double xs) { return xs < -22 ? 2.6 * (-22 - xs) / 20 : 0; }

    /**
     * Rings stacked along the C-17's axis from x0 to x1 (n + 1 of them) at span b: kind 0 the fuselage, 1 a gear sponson,
     * 2 an engine pod (tapering at the back), 3 a pod's intake disc.
     */
    private static void c17Tube(List<double[]> polys, List<Integer> cols, double[] p, double cx, double hz, double x0, double x1, int n, double b, int kind, int col) {
        for (int i = 0; i <= n; i++) {
            double xs = n == 0 ? x0 : x0 + (x1 - x0) * i / n, rad, cc, rr = 1;
            if (kind == 0) { rad = c17FusR(xs); cc = c17FusC(xs); rr = .95; }
            else if (kind == 1) { rad = 1.7 - .5 * Math.abs(xs - 1.5) / 8.5; cc = -3.2; }
            else if (kind == 2) { rad = 1.8 - .5 * Math.max(0, (x0 + 2 - xs) / 2); cc = 1.6; }
            else { rad = 1.25; cc = 1.6; }
            double[] o = new double[36];
            for (int k = 0; k < 18; k++) {
                double a = k / 18.0 * Math.PI * 2;
                double[] q = zoneProj(cx, hz, c17W(p, xs, b + rad * Math.cos(a), cc + rad * rr * Math.sin(a)));
                o[2 * k] = q[0]; o[2 * k + 1] = q[1];
            }
            polys.add(o); cols.add(col);
        }
    }

    /** A parallelogram face at o spanned by (e1x, e1y) and (e2x, e2y): one reactive-armour brick, edged. */
    private static void eraBrick(ThreatCanvas c, double ox, double oy, double e1x, double e1y, double e2x, double e2y, int col, int edge) {
        double[] q = {ox, oy, ox + e1x, oy + e1y, ox + e1x + e2x, oy + e1y + e2y, ox + e2x, oy + e2y};
        c.fill(q, col, 1f);
        c.stroke(q, true, .2, edge, .9f);
    }

    /** A Kontakt-1 box on the T-72's turret at p facing bearing a, bw by bh: its face, its lit top, its bolts. */
    private static void t72Brick(ThreatCanvas c, double[] p, double a, double bw, double bh, boolean bolts) {
        double w = bw * Math.abs(Math.sin(a)) + .8 * Math.abs(Math.cos(a));
        double[] q = rect(p[0] - w / 2, p[1] - bh / 2, w, bh);
        c.fill(q, 0x4E5436, 1f);
        c.fill(rect(p[0] - w / 2, p[1] - bh / 2, w, .35), 0x6C7350, 1f);
        c.stroke(q, true, .2, 0x15170F, .8f);
        if (bolts && Math.abs(Math.sin(a)) > .4) {
            c.fill(ThreatCanvas.circle(p[0] - w * .28, p[1] + bh * .15, .16, .16), 0x23261A, 1f);
            c.fill(ThreatCanvas.circle(p[0] + w * .28, p[1] + bh * .15, .16, .16), 0x23261A, 1f);
        }
    }

    private static void t72Outline(ThreatCanvas c, double[] p, float a) { c.stroke(p, true, .22, 0x15170F, a); }

    private static void t72Fill(ThreatCanvas c, String d, int col, float a, boolean outline) {
        for (double[] part : ThreatPath.of(d).parts) {
            c.fill(part, col, a);
            if (outline) t72Outline(c, part, .7f);
        }
    }

    /**
     * The T-72B side-on, true to the real tank, nose +x, at (x, y) scaled sc; th the turret's traverse (0 the gun along +x,
     * toward the lens as it grows); kz how far its far side rises on the screen per unit of depth; t its own clock; roll
     * units driven (the ground links stay put, wheels and sprocket turn); pitch nose-down (deg) as it brakes; dust 0..1 off
     * the tracks; wx0 its x in the world (m), its depth being 1 / kz - for the gun's true perspective. The deck and upper glacis faces with louvres and four rows of Kontakt-1 (the near row proud side-on); the
     * hull side, dozer blade, tow hook; the drum and unditching log on the back; the track, six dished road wheels with
     * ribs, the toothed rear sprocket and spoked front idler; the rubber skirt in bolted panels, K-1 on its front ones;
     * fender boxes, the exhaust outlet and its soot, the headlights; road dust. The cast turret with its bustle bin,
     * snorkel, whip antennas, the commander's cupola with the NSVT, the gunner's hatch and 1A40 sight, the Luna lamp, the
     * 902A smoke tubes, the cheek and roof K-1 - each placed by bearing and drawn behind the dome on the far side - and the
     * 125 mm gun out of its canvas boot: tapering, lit along the top, sleeve clamps, fume extractor, muzzle; the exhaust.
     */
    private static void t72(ThreatCanvas c, double x, double y, double sc, double th, double kz, double t, double roll, double pitch, double dust, double wx0) {
        final int cG = 0x454A32, cGd = 0x2F3322, cGl = 0x646A46, cGt = 0x596040, cE = 0x4E5436, cEt = 0x6C7350, cB = 0x23261A, cLit = 0xD8C08A, cInk = 0x15170F;
        c.push(); c.translate(x, y); c.scale(sc);
        for (int k = 0; k < 10; k++) {   // the dust the tracks throw up behind
            double a2 = (t * 1.1 + k / 10.0) % 1, w = Math.sin(k * 2.3), r = 2.5 + 12 * a2;
            c.fill(ThreatCanvas.circle(-30 - 38 * a2 + 4 * w, 10.5 - (9 + 5 * w) * a2, r, r), k % 2 == 1 ? 0xA89A7C : 0xBCAE8E, (float) (.42 * dust * Math.pow(1 - a2, 1.3)));
        }
        c.translate(0, 8); c.rotate(pitch); c.translate(0, -8);
        double ct = Math.cos(th), st = Math.sin(th), dz = -kz * T72_WD;
        // the deck's top face receding: engine-deck louvres, the air intake; the upper glacis's face
        c.fill(new double[]{-34.8, -2.6, 25, -2.6, 25, -2.6 + dz, -34.8, -2.6 + dz}, cGt, 1f);
        for (int k = 0; k < 14; k++) c.line(-33.6 + k * 1.1, -2.75, -33.6 + k * 1.1, -2.6 + dz * .85, .28, cB, .55f);
        c.fill(new double[]{-17, -2.7, -11, -2.7, -11, -2.6 + dz * .85, -17, -2.6 + dz * .85}, 0x3E4330, 1f);
        c.fill(new double[]{25, -2.6, 34.8, 2.4, 34.8, 2.4 + dz, 25, -2.6 + dz}, cGl, 1f);
        c.line(-34.8, -2.6 + dz, 25, -2.6 + dz, .3, cLit, .7f);
        c.line(25, -2.6 + dz, 34.8, 2.4 + dz, .3, cLit, .8f);
        // glacis Kontakt-1: four rows down the slope, three blocks across, each a box standing proud of the plate - its top
        // face on the glacis, its near end side-on
        for (int k = 0; k < 4; k++) {
            double p0x = 25 + 2.45 * (k + .06), p0y = -2.6 + 1.25 * (k + .06), p1x = p0x + 2.45 * .88, p1y = p0y + 1.25 * .88;
            for (int r = 2; r >= 0; r--) eraBrick(c, p0x + .33, p0y - .65 + dz * (r / 3.0 + .02), 2.45 * .88, 1.25 * .88, 0, dz * .3, cE, cGd);
            double[] prof = {p0x, p0y, p1x, p1y, p1x + .33, p1y - .65, p0x + .33, p0y - .65};
            c.fill(prof, cGd, 1f);
            t72Outline(c, prof, .7f);
            c.line(p0x + .33, p0y - .65, p1x + .33, p1y - .65, .3, cEt, .8f);
        }
        // the hull side, the deck edge catching the light; the dozer blade folded under the nose, a tow hook
        t72Fill(c, T72_HULL, cG, 1f, true);
        c.line(-34.8, -2.6, 25, -2.6, .35, 0x7E8058, .9f);
        double[] blade = {30.6, 8.2, 35, 6.6, 35.8, 8.8, 31.4, 9.8};
        c.fill(blade, 0x3A3F2C, 1f);
        t72Outline(c, blade, .7f);
        c.line(33, 5.6, 34.4, 6.2, .5, cB, 1f);
        // the rear: a 200 l drum on its bracket, the unditching log above it with its strap
        c.fill(rect(-36.4, 1.9, 1.6, .6), cB, 1f);
        c.fill(ThreatCanvas.circle(-36.9, -1, 2.95, 2.95), 0x4A4F36, 1f);
        t72Outline(c, ThreatCanvas.circle(-36.9, -1, 2.95, 2.95), .7f);
        c.stroke(ThreatCanvas.circle(-36.9, -1, 2.3, 2.3), true, .3, 0x353A27, 1f);
        c.fill(ThreatCanvas.circle(-36.9, -1, 1.7, 1.7), 0x42472F, 1f);
        c.fill(ThreatCanvas.circle(-35.9, -1.8, .35, .35), 0x25281B, 1f);
        c.fill(ThreatCanvas.circle(-36.3, -4.8, 1.8, 1.8), 0x6A5A3C, 1f);
        c.stroke(ThreatCanvas.circle(-36.3, -4.8, 1.25, 1.25), true, .22, 0x4A3E28, 1f);
        c.stroke(ThreatCanvas.circle(-36.3, -4.8, .65, .65), true, .2, 0x4A3E28, 1f);
        t72Outline(c, ThreatCanvas.circle(-36.3, -4.8, 1.8, 1.8), .7f);
        c.line(-36.3, -6.6, -36.3, -3, .35, 0x2A2B20, 1f);
        // the track: shoes on the ground that stay put as the hull rolls over them, links round the sprocket and the idler
        t72Fill(c, T72_TRACK, 0x24241F, 1f, false);
        c.fill(new double[]{-27.6, 11.3, 30.6, 11.3, 30.6, 12.6, -27.6, 12.6}, 0x37372F, 1f);
        for (double lx = -27.6 + ((-roll % 1.5) + 1.5) % 1.5; lx <= 30.6; lx += 1.5) {
            c.line(lx, 11.3, lx, 12.6, .3, 0x18180F, .9f);
            c.line(lx + .3, 11.55, lx + 1.2, 11.55, .25, 0x56564A, .6f);
        }
        for (int k = 0; k < 9; k++) {
            double a2 = Math.PI * (.5 + k / 8.0) + roll / 4.4, a3 = Math.PI * (-.5 + k / 8.0) + roll / 4.4;
            c.line(-30.8 + Math.cos(a2) * 3.5, 6 + Math.sin(a2) * 3.5, -30.8 + Math.cos(a2) * 4.4, 6 + Math.sin(a2) * 4.4, .3, 0x4A4A40, .8f);
            c.line(31 + Math.cos(a3) * 3.4, 6.6 + Math.sin(a3) * 3.4, 31 + Math.cos(a3) * 4.3, 6.6 + Math.sin(a3) * 4.3, .3, 0x4A4A40, .8f);
        }
        // six big road wheels: rubber tyre, rim, the dished face with its ribs and the light on its upper side, the hub
        for (double wx : T72_WHEELS) {
            c.fill(ThreatCanvas.circle(wx, 8.4, 3.75, 3.75), 0x191A15, 1f);
            c.fill(ThreatCanvas.circle(wx, 8.4, 3.15, 3.15), 0x3A3F2D, 1f);
            c.fill(ThreatCanvas.circle(wx, 8.4, 2.75, 2.75), 0x454A35, 1f);
            c.fill(ThreatCanvas.circle(wx - .45, 7.95, 2.15, 2.15), 0x545A43, .7f);
            for (int k = 0; k < 8; k++) {
                double a2 = k / 8.0 * Math.PI * 2 + roll / 3.75;
                c.line(wx + Math.cos(a2) * 1.2, 8.4 + Math.sin(a2) * 1.2, wx + Math.cos(a2) * 2.6, 8.4 + Math.sin(a2) * 2.6, .4, 0x2C3020, .85f);
            }
            c.fill(ThreatCanvas.circle(wx, 8.4, 1.1, 1.1), 0x363A28, 1f);
            c.stroke(ThreatCanvas.circle(wx, 8.4, 1.1, 1.1), true, .2, cInk, .8f);
            c.fill(ThreatCanvas.circle(wx, 8.4, .5, .5), 0x5E644C, 1f);
            c.stroke(ThreatCanvas.circle(wx, 8.4, 3.75, 3.75), true, .2, cInk, .8f);
        }
        // the sprocket at the back: toothed ring, holed disc; the idler at the front: spoked
        c.fill(ThreatCanvas.circle(-30.8, 6, 3.3, 3.3), 0x2C2F22, 1f);
        for (int k = 0; k < 12; k++) { double a2 = k / 12.0 * Math.PI * 2 + roll / 3.3; c.fill(ThreatCanvas.circle(-30.8 + Math.cos(a2) * 3.3, 6 + Math.sin(a2) * 3.3, .5, .5), 0x202219, 1f); }
        c.fill(ThreatCanvas.circle(-30.8, 6, 2.4, 2.4), 0x3D4230, 1f);
        for (int k = 0; k < 6; k++) { double a2 = k / 6.0 * Math.PI * 2 + roll / 3.3; c.fill(ThreatCanvas.circle(-30.8 + Math.cos(a2) * 1.5, 6 + Math.sin(a2) * 1.5, .45, .45), 0x1E2017, 1f); }
        c.fill(ThreatCanvas.circle(-30.8, 6, .7, .7), 0x5A604A, 1f);
        c.fill(ThreatCanvas.circle(31, 6.6, 3.1, 3.1), 0x33372A, 1f);
        c.fill(ThreatCanvas.circle(31, 6.6, 2.6, 2.6), 0x41462F, 1f);
        for (int k = 0; k < 6; k++) { double a2 = k / 6.0 * Math.PI * 2 + roll / 3.1; c.fill(ThreatCanvas.circle(31 + Math.cos(a2) * 1.6, 6.6 + Math.sin(a2) * 1.6, .55, .55), 0x1A1C14, 1f); }
        c.fill(ThreatCanvas.circle(31, 6.6, .7, .7), 0x5A604A, 1f);
        c.stroke(ThreatCanvas.circle(31, 6.6, 3.1, 3.1), true, .2, cInk, .8f);
        // the rubber skirt in panels, each hanging a little differently, bolted along the top; the fender lip, the front mudguard
        for (int k = 0; k < 9; k++) {
            double x0 = -30.5 + k * 6.8, x1 = x0 + 6.6;
            double[] pp = {x0, .6, x1, .6, k == 8 ? x1 + 2.2 : x1, 5.5 + .25 * Math.sin(k * 2.1 + 1.3), x0, 5.5 + .25 * Math.sin(k * 2.1)};
            c.fill(pp, k % 2 == 1 ? 0x2B2E22 : 0x2F3225, 1f);
            t72Outline(c, pp, .8f);
            for (int b = 0; b < 4; b++) c.fill(ThreatCanvas.circle(x0 + .9 + b * 1.6, 1.15, .2, .2), 0x4C513B, 1f);
        }
        c.line(-30.5, .6, 33, .6, .6, 0x555A40, 1f);
        double[] guard = {31, .2, 35.6, 2.4, 35.2, 3, 30.8, 1};
        c.fill(guard, cG, 1f);
        t72Outline(c, guard, .7f);
        for (int r = 0; r < 2; r++) for (int k = 0; k < 4; k++) {   // Kontakt-1 on the skirt's front panels
            double bx = 17.6 + k * 3.3, by = 1.7 + r * 1.95;
            double[] q = rect(bx, by, 3, 1.75);
            c.fill(q, cE, 1f);
            c.line(bx, by + .15, bx + 3, by + .15, .3, cEt, .9f);
            t72Outline(c, q, .8f);
            c.fill(ThreatCanvas.circle(bx + .7, by + 1, .17, .17), cB, 1f);
            c.fill(ThreatCanvas.circle(bx + 2.3, by + 1, .17, .17), cB, 1f);
        }
        // the left fender: stowage boxes with lids and latches, the exhaust's louvred outlet sooting the hull above it, the headlights
        for (double[] bx : new double[][]{{-15.5, 7.2}, {-7.6, 6.8}, {0, 7.6}, {8.4, 5.4}}) {
            double[] fp = rect(bx[0], -2.9, bx[1], 3.4);
            c.fill(fp, 0x4B5037, 1f);
            c.fill(new double[]{bx[0], -2.9, bx[0] + bx[1], -2.9, bx[0] + bx[1], -2.9 + dz * .18, bx[0], -2.9 + dz * .18}, cGl, 1f);
            t72Outline(c, fp, .85f);
            c.line(bx[0] + .2, -2.2, bx[0] + bx[1] - .2, -2.2, .2, 0x32361F, .6f);
            c.fill(ThreatCanvas.circle(bx[0] + bx[1] * .3, -1, .25, .25), cB, 1f);
            c.fill(ThreatCanvas.circle(bx[0] + bx[1] * .7, -1, .25, .25), cB, 1f);
        }
        c.fill(rect(-26, -2.5, 7.5, 3), 0x1E2017, 1f);
        for (int k = 0; k < 6; k++) c.line(-25.4 + k * 1.2, -2.2, -24.8 + k * 1.2, .2, .4, 0x3A3E2C, .8f);
        c.fill(ThreatCanvas.circle(-26.5, -3.6, 4, 1.6), 0x151510, .3f);
        c.fill(ThreatCanvas.circle(31.6, -.5, .95, .95), 0x575C45, 1f);
        c.fill(ThreatCanvas.circle(31.6, -.5, .55, .55), 0xC8C8A0, .6f);
        c.stroke(rect(30.4, -1.6, 2.4, 2.2), true, .2, cB, .8f);
        c.fill(rect(-36, 4.5, 72, 8.3), 0x8A7C5E, .16f);   // road dust on the running gear
        for (int k = 0; k < 6; k++) {   // and kicked up between the wheels
            double a2 = (t * 1.6 + k / 6.0) % 1, r = 1.5 + 3.5 * a2;
            c.fill(ThreatCanvas.circle(-24 + k * 10 - 9 * a2, 11.8 - 2.5 * a2, r, r), 0xB4A688, (float) (.3 * dust * (1 - a2)));
        }
        // the turret on its ring at the deck's middle depth; what hangs off it is placed by bearing (+ toward the lens)
        double tz = -kz * 18;
        c.fill(ThreatCanvas.circle(3, -2.6 + tz * .5, 17, 2.2), 0x000000, .3f);
        double[][] items = new double[34][];   // {bearing, kind, column, row}
        int n = 0;
        items[n++] = new double[]{th + Math.PI, 0, 0, 0};
        items[n++] = new double[]{th + 2.3, 1, 0, 0};
        items[n++] = new double[]{th - 2.7, 2, 0, 0};
        items[n++] = new double[]{th + 2.7, 2, 0, 0};
        items[n++] = new double[]{th - 1.2, 3, 0, 0};
        items[n++] = new double[]{th + 1.35, 4, 0, 0};
        items[n++] = new double[]{th + .8, 5, 0, 0};
        items[n++] = new double[]{th - .42, 6, 0, 0};
        items[n++] = new double[]{th - .95, 7, 0, 0};
        items[n++] = new double[]{th + .95, 7, 0, 0};
        for (int s = -1; s <= 1; s += 2) for (int c2 = 0; c2 < 4; c2++) {
            for (int r = 0; r < 2; r++) items[n++] = new double[]{th + s * (.22 + c2 * .2), 8, c2, r};
            items[n++] = new double[]{th + s * (.12 + c2 * .18), 9, c2, 0};
        }
        for (int i = 1; i < n; i++) for (int j = i; j > 0 && Math.sin(items[j][0]) < Math.sin(items[j - 1][0]); j--) { double[] sw = items[j]; items[j] = items[j - 1]; items[j - 1] = sw; }
        for (int i = 0; i < n; i++) if (Math.sin(items[i][0]) < 0) t72Item(c, items[i], th, kz, tz);   // the far side, behind the dome
        c.push(); c.translate(0, tz - .45);
        t72Fill(c, T72_TURRET, cLit, .3f, false);
        c.pop();
        c.push(); c.translate(0, tz);
        t72Fill(c, T72_TURRET, cG, 1f, false);
        c.push(); c.translate(0, -2.6); c.scale(1, .5); c.translate(0, 2.6);   // the cast dome rounding into shadow below
        t72Fill(c, T72_TURRET, cGd, .5f, false);
        c.pop();
        for (double[] part : ThreatPath.of(T72_TURRET).parts) t72Outline(c, part, .7f);
        for (double[] pit : new double[][]{{-8, -6.5}, {-3, -7.8}, {5, -7}, {10, -6}, {-10, -4.2}, {0, -5}}) c.fill(ThreatCanvas.circle(pit[0], pit[1], .3, .3), cGd, .45f);   // the casting's pits
        c.fill(new double[]{-13.4, -2.6, 20.5, -2.6, 20.5, -3.2, -13.6, -3.2}, cGd, .9f);
        c.pop();
        c.fill(ThreatCanvas.circle(3, -10.2 + tz, 12, Math.max(.3, kz * 13)), cGt, 1f);
        c.line(-9, -10.6 + tz, 14, -10.1 + tz, .3, cLit, .55f);
        for (int i = 0; i < n; i++) if (Math.sin(items[i][0]) >= 0) t72Item(c, items[i], th, kz, tz);   // the near side
        // the 125 mm gun out of its canvas boot: tapering barrel, lit along the top, thermal-sleeve clamps, fume extractor, muzzle
        // lip; at the lens's height it stays level as it turns, and in true perspective it foreshortens toward the lens and
        // its muzzle grows (pz: the tank's depth over the muzzle's)
        double[] m = t72Ring(th, 18.6, -5.6, tz, kz);
        double gl = 44, zt = 1 / kz, zm = Math.max(.35 * zt, zt - gl * .1 * st), pz = zt / zm;
        double ex = 10 * zt * ((wx0 + m[0] * .1 + gl * .1 * ct) / zm - wx0 / zt), ey = m[1] + .05 * gl * st, gx = ex - m[0], gy = ey - m[1];
        double glen = Math.max(1e-6, Math.hypot(gx, gy)), nx = -gy / glen, ny = gx / glen, fore = Math.max(.05, Math.min(1, glen / gl));
        double w0 = t72Hw(0, pz), w38 = t72Hw(.38, pz), w45 = t72Hw(.45, pz) + .75, w52 = t72Hw(.52, pz), w1 = t72Hw(1, pz);
        t72Bar(c, m, gx, gy, nx, ny, 0, .38, w0, w38, cG);
        t72Bar(c, m, gx, gy, nx, ny, .52, 1, w52, w1, cG);
        t72Bar(c, m, gx, gy, nx, ny, .37, .53, w45, w45, cG);
        c.line(m[0] - nx * w0 * .55, m[1] - ny * w0 * .55, ex - nx * w1 * .55, ey - ny * w1 * .55, .35, 0x7A7E56, .8f);
        c.line(m[0] + nx * w0 * .6, m[1] + ny * w0 * .6, ex + nx * w1 * .6, ey + ny * w1 * .6, .35, cGd, .6f);
        c.line(m[0] + gx * .37 - nx * (w45 - .35), m[1] + gy * .37 - ny * (w45 - .35), m[0] + gx * .53 - nx * (w45 - .35), m[1] + gy * .53 - ny * (w45 - .35), .35, 0x7A7E56, .8f);
        for (double f2 : new double[]{.12, .26, .66, .84}) {
            double wf = t72Hw(f2, pz) + .15;
            c.line(m[0] + gx * f2 - nx * wf, m[1] + gy * f2 - ny * wf, m[0] + gx * f2 + nx * wf, m[1] + gy * f2 + ny * wf, .4, cB, .9f);
        }
        t72Bar(c, m, gx, gy, nx, ny, .975, 1, w1 + .2, w1 + .2, cGd);
        if (fore < .7) {   // the muzzle, turned to the lens
            double mw = w1 + .2, ff = 1 - fore;
            double[] mz = ThreatCanvas.circle(ex, ey, mw * (.2 + .8 * ff), mw);
            c.fill(mz, 0x3A3E2C, 1f);
            c.stroke(mz, true, .25, cInk, .8f);
            c.fill(ThreatCanvas.circle(ex, ey, mw * .62 * ff, mw * .62), 0x050505, (float) Math.min(1, (.7 - fore) * 2.5));
        }
        t72Bar(c, m, gx, gy, nx, ny, -.08 / fore, .075 / fore, 2.3, t72Hw(.075, pz) + .3, 0x55583E);   // the canvas boot over the gun's root, in folds, sunk into the turret's face
        for (int k = 0; k < 3; k++) {
            double f2 = (-.05 + k * .04) / fore, wf = 2.2 - k * .3;
            c.line(m[0] + gx * f2 - nx * wf, m[1] + gy * f2 - ny * wf, m[0] + gx * f2 + nx * wf, m[1] + gy * f2 + ny * wf, .3, cGd, .7f);
        }
        for (int k = 0; k < 6; k++) {   // exhaust off the left fender
            double a2 = (t * .7 + k / 6.0) % 1, r = 1.4 + 4 * a2;
            c.fill(ThreatCanvas.circle(-21 - (14 + 10 * dust) * a2, -4 - 9 * a2, r, r), 0x5A5650, (float) ((.3 + .2 * dust) * (1 - a2)));
        }
        c.pop();
    }

    /** The gun's half-width f of the way to the muzzle, growing toward it by its nearness pz (the tank's depth over the muzzle's). */
    private static double t72Hw(double f, double pz) { return (1.45 - .4 * f) * (1 + (pz - 1) * f); }

    /** A length of the gun from f0 to f1 of the way to the muzzle, half-widths w0 to w1 across (nx, ny), outlined. */
    private static void t72Bar(ThreatCanvas c, double[] m, double gx, double gy, double nx, double ny, double f0, double f1, double w0, double w1, int col) {
        double[] p = {m[0] + gx * f0 + nx * w0, m[1] + gy * f0 + ny * w0, m[0] + gx * f1 + nx * w1, m[1] + gy * f1 + ny * w1,
                m[0] + gx * f1 - nx * w1, m[1] + gy * f1 - ny * w1, m[0] + gx * f0 - nx * w0, m[1] + gy * f0 - ny * w0};
        c.fill(p, col, 1f);
        t72Outline(c, p, .6f);
    }

    /** A point on the T-72's turret at bearing a (0 along +x, toward the lens as it grows), radius r, height hgt; kz as in t72. */
    private static double[] t72Ring(double a, double r, double hgt, double tz, double kz) {
        return new double[]{2 + r * Math.cos(a), hgt + tz + kz * r * Math.sin(a)};
    }

    /**
     * One thing on the T-72's turret, {bearing, kind, column, row}: 0 the bustle bin, 1 the snorkel tube, 2 a whip antenna,
     * 3 the commander's cupola with its periscopes and NSVT, 4 the gunner's hatch, 5 his 1A40 sight, 6 the Luna lamp, 7 a
     * 902A smoke-tube bank, 8 a cheek Kontakt-1 box, 9 one of the roof's chevron.
     */
    private static void t72Item(ThreatCanvas c, double[] it, double th, double kz, double tz) {
        double a = it[0], ct = Math.cos(th), st = Math.sin(th);
        int kind = (int) it[1];
        if (kind == 0) {
            double[] p = t72Ring(a, 13.6, -5.6, tz, kz);
            double w = 12 * Math.abs(Math.sin(a)) + 3.5 * Math.abs(Math.cos(a));
            double[] q = rect(p[0] - w / 2, p[1] - 1.8, w, 3.6);
            c.fill(q, 0x43482F, 1f);
            c.line(p[0] - w / 2, p[1] - 1.6, p[0] + w / 2, p[1] - 1.6, .35, 0x646A46, .8f);
            t72Outline(c, q, .7f);
        } else if (kind == 1) {
            double[] p1 = t72Ring(th + 1.95, 13.8, -7.6, tz, kz), p2 = t72Ring(th + 2.65, 13.8, -7.6, tz, kz);
            c.line(p1[0], p1[1], p2[0], p2[1], 1.5, 0x3B4030, 1f);
            c.line(p1[0], p1[1] - .5, p2[0], p2[1] - .5, .3, 0x646A46, .8f);
            c.fill(ThreatCanvas.circle(p1[0], p1[1], .75, .75), 0x2F3322, 1f);
            c.fill(ThreatCanvas.circle(p2[0], p2[1], .75, .75), 0x2F3322, 1f);
        } else if (kind == 2) {
            double[] p = t72Ring(a, 9, -9.4, tz, kz);
            c.fill(ThreatCanvas.circle(p[0], p[1], .5, .5), 0x2F3322, 1f);
            c.line(p[0], p[1], p[0] - 1.5, p[1] - 22, .2, 0x202219, .9f);
        } else if (kind == 3) {
            double[] p = t72Ring(a, 6.5, -9.5, tz, kz);
            double[] q = {p[0] - 2.6, p[1], p[0] + 2.6, p[1], p[0] + 2.4, p[1] - 1.7, p[0] - 2.4, p[1] - 1.7};
            c.fill(q, 0x3F4430, 1f);
            t72Outline(c, q, .7f);
            for (int k = 0; k < 4; k++) c.fill(rect(p[0] - 2 + k * 1.2, p[1] - 1.3, .6, .6), 0x1A1C14, 1f);
            c.fill(ThreatCanvas.circle(p[0], p[1] - 1.7, 2.4, .35 + kz * 2.5), 0x646A46, 1f);
            c.line(p[0] - .6, p[1] - 1.8, p[0] - .6, p[1] - 2.8, .45, 0x1A1C14, 1f);
            c.line(p[0] - 1.6, p[1] - 2.9, p[0] - 1.6 + ct * 9.5, p[1] - 2.9 + kz * 9.5 * st, .55, 0x1A1C14, 1f);
            c.fill(rect(p[0] - 1.2, p[1] - 3.6, 1.6, 1.2), 0x3A3F2C, 1f);
        } else if (kind == 4) {
            double[] p = t72Ring(a, 5, -9.6, tz, kz), e = ThreatCanvas.circle(p[0], p[1], 2, .35 + kz * 2);
            c.fill(e, 0x646A46, 1f);
            c.stroke(e, true, .2, 0x15170F, .7f);
        } else if (kind == 5) {
            double[] p = t72Ring(a, 9.5, -9.4, tz, kz);
            double[] q = {p[0] - 1.3, p[1], p[0] + 1.3, p[1], p[0] + 1.3, p[1] - 2, p[0] - .8, p[1] - 2};
            c.fill(q, 0x3A3F2C, 1f);
            t72Outline(c, q, .7f);
            c.fill(new double[]{p[0] + .2 + .4 * ct, p[1] - 1.7, p[0] + 1.2, p[1] - 1.7, p[0] + 1.2, p[1] - .9, p[0] + .2 + .4 * ct, p[1] - .9}, 0x8A9A9A, .55f);
        } else if (kind == 6) {
            double[] p = t72Ring(a, 15.5, -8.8, tz, kz);
            c.fill(ThreatCanvas.circle(p[0], p[1], 1.6, 1.6), 0x30341F, 1f);
            c.fill(ThreatCanvas.circle(p[0] + ct * .5, p[1], .4 + st, 1.1), 0x6A6C55, 1f);
            t72Outline(c, ThreatCanvas.circle(p[0], p[1], 1.6, 1.6), .7f);
        } else if (kind == 7) {
            double[] p = t72Ring(a, 14.6, -5.9, tz, kz);
            for (int k = 0; k < 4; k++) c.line(p[0] - .9, p[1] + k * .65 - 1, p[0] + 1, p[1] + k * .65 - 1.9, .55, 0x2A2D1E, 1f);
        } else if (kind == 8) {
            t72Brick(c, t72Ring(a, 15.5 - it[2] * .6, -7.4 + it[3] * 2.1, tz, kz), a, 2.6, 1.9, true);
        } else {
            t72Brick(c, t72Ring(a, 13 - it[2] * 1.6, -10.2 - it[2] * .2, tz, kz), a, 2.4, 1.1, false);
        }
    }

    /**
     * One A-22 bundle centred at wp (world metres) under its canopy, in true perspective: the canopy open by op and folding
     * over by fold once down - the dome in gores, its inside showing through the mouth from below - the rigging, and the
     * box (turned by yaw, scaled by sz) in its visible faces with the straps across them.
     */
    private static void zoneCargo(ThreatCanvas c, double[] wp, double yaw, double op, double fold, double cx, double hz, double sz) {
        double cy = Math.cos(yaw), sy = Math.sin(yaw);
        double[] h = {.7 * sz, .55 * sz, .6 * sz};
        if (op > 0) {
            double r = 3.1 * op * (1 - .35 * fold), hd = 1.9 * op * (1 - .8 * fold);
            double ccx = wp[0] + 3.4 * fold, ccy = wp[1] + (4.4 * (1 - fold) + .4) * op, ccz = wp[2];
            double[] apex = zoneProj(cx, hz, ccx + 1.2 * fold, ccy + hd, ccz);
            double[][] rim = new double[16][], mid = new double[16][];
            for (int k = 0; k < 16; k++) {
                double a = k / 16.0 * Math.PI * 2;
                rim[k] = zoneProj(cx, hz, ccx + r * Math.cos(a), ccy, ccz + r * Math.sin(a));
                mid[k] = zoneProj(cx, hz, ccx + .82 * r * Math.cos(a) + .7 * fold, ccy + .62 * hd, ccz + .82 * r * Math.sin(a));
            }
            for (int k = 0; k < 16; k++) {
                int k2 = (k + 1) % 16, col = k % 2 == 1 ? 0xDDD4BE : 0xCEC5AD;
                c.fill(new double[]{rim[k][0], rim[k][1], rim[k2][0], rim[k2][1], mid[k2][0], mid[k2][1], mid[k][0], mid[k][1]}, col, .97f);
                c.fill(new double[]{mid[k][0], mid[k][1], mid[k2][0], mid[k2][1], apex[0], apex[1]}, col, .97f);
            }
            if (ccy > 0) {   // from below: the inside through the mouth
                double[] mouth = new double[32];
                for (int k = 0; k < 16; k++) { mouth[2 * k] = rim[k][0]; mouth[2 * k + 1] = rim[k][1]; }
                c.fill(mouth, 0x9E9580, .95f);
                for (int k = 0; k < 16; k += 2) c.line(rim[k][0], rim[k][1], apex[0], apex[1], .3, 0x7E7664, .35f);
            }
            double[] top = zoneProj(cx, hz, wp[0], wp[1] + h[1], wp[2]);
            for (int k = 0; k < 16; k += 2) c.line(rim[k][0], rim[k][1], top[0], top[1], .3, 0x8A8070, (float) (.55 * (1 - fold)));   // the rigging
        }
        int[][] cols = {{0x58523F, 0x58523F}, {0x3C382A, 0x6B6550}, {0x4D4836, 0x4D4836}};
        double kp = ZONE_F / Math.max(wp[2], 2), sw = Math.max(.3, .06 * kp);
        int[][] cs = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int i = 0; i < 3; i++) for (int s = -1; s <= 1; s += 2) {
            double[] nl = new double[3];
            nl[i] = s;
            double nwx = nl[0] * cy - nl[2] * sy, nwy = nl[1], nwz = nl[0] * sy + nl[2] * cy;
            double cfx = wp[0] + nwx * h[i], cfy = wp[1] + nwy * h[i], cfz = wp[2] + nwz * h[i];
            if (-(nwx * cfx + nwy * cfy + nwz * cfz) <= 0) continue;   // facing away from the lens
            int j = (i + 1) % 3, k = (i + 2) % 3;
            double[] pts = new double[8];
            for (int q = 0; q < 4; q++) {
                double[] lc = new double[3];
                lc[i] = s * h[i]; lc[j] = cs[q][0] * h[j]; lc[k] = cs[q][1] * h[k];
                double[] sp = zoneProj(cx, hz, wp[0] + lc[0] * cy - lc[2] * sy, wp[1] + lc[1], wp[2] + lc[0] * sy + lc[2] * cy);
                pts[2 * q] = sp[0]; pts[2 * q + 1] = sp[1];
            }
            c.fill(pts, cols[i][s > 0 ? 1 : 0], 1f);
            c.stroke(pts, true, .25, 0x1E1C14, .8f);
            c.line((pts[0] + pts[2]) / 2, (pts[1] + pts[3]) / 2, (pts[4] + pts[6]) / 2, (pts[5] + pts[7]) / 2, sw, 0x2A271C, .9f);   // the straps
            c.line((pts[2] + pts[4]) / 2, (pts[3] + pts[5]) / 2, (pts[6] + pts[0]) / 2, (pts[7] + pts[1]) / 2, sw, 0x2A271C, .9f);
        }
    }

    /** Contest-lost cut-in; returns its bottom edge while shown. */
    private static int lostCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - lostAt, D = LOST_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = 92, y = FRONT_Y, mid = y + bh / 2, hz = y + 56;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double amp = .15;
        for (double[] pc : LOST_PACS) amp += .9 * Math.exp(-Math.pow((t - pc[2] - LOST_RAISE - .03) / .07, 2));   // a clunk as each pack stops
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        skyBand(c, cx, bw, y, bh, LOST_SKY, al);
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy); c.rotate(2); c.translate(-cx, -mid);   // the fixed lens, a touch off level
        for (int k = 0; k < 4; k++) c.fill(new double[]{cx - 260 + k * 37, y + 30 + k * 6, cx + 260 - k * 41, y + 26 + k * 5, cx + 260, y + 32 + k * 6, cx - 260, y + 36 + k * 6}, 0x2A323C, .25f);   // low cloud
        double[] ridge = new double[2 * 29];
        ridge[0] = cx - 260; ridge[1] = hz + 1;
        for (int k = 0; k <= 26; k++) { ridge[2 + 2 * k] = cx - 260 + k * 20; ridge[3 + 2 * k] = hz - 2.5 - 2 * Math.abs(Math.sin(k * 1.9)) - (k % 3 == 0 ? 1.5 : 0); }
        ridge[56] = cx + 260; ridge[57] = hz + 1;
        c.fill(ridge, 0x283028, 1f);   // the far treeline
        c.fill(new double[]{cx - 260, hz, cx + 260, hz, cx + 260, y + bh + 40, cx - 260, y + bh + 40}, 0x4C5244, 1f);   // the field
        double[] pad = new double[8];
        double[][] pc4 = {{-34, 9}, {12, 9}, {12, 48}, {-34, 48}};
        for (int k = 0; k < 4; k++) { double[] q = zoneProj(cx, hz, pc4[k][0], -LOST_CAM, pc4[k][1]); pad[2 * k] = q[0]; pad[2 * k + 1] = q[1]; }
        c.fill(pad, 0x666254, 1f);   // the gravel pad the launchers stand on
        // the CH-53E: banked orbit, slowing into a hover; the pallet under it on the sling, lowered into its dust and let go
        double[] hs = ch53At(t), pp = {hs[0], hs[1], hs[2]};
        double hd = hs[3], roll = hs[4], ground = -LOST_CAM, sz = 2.2;
        double[] hook = ch53W(pp, hd, roll, .4, 0, -1.6);
        double down = hook[1] - ground - .55 * sz - .8, sling = 6;
        boolean rel = t > LOST_RELEASE;
        double lc = rel ? sling + (down - sling) * (1 - ease(seg(t, LOST_RELEASE, LOST_RELEASE + .7))) : sling + (down - sling) * ease(seg(t, LOST_LOWER[0], LOST_LOWER[1]));
        double sp = 1 - outCubic(seg(t, 0, LOST_HOVER)), sw = Math.sin(t * 2.3) * .6 * (1 - seg(t, LOST_LOWER[0], LOST_LOWER[1]));
        double[] ls = ch53At(LOST_RELEASE), lh = ch53W(new double[]{ls[0], ls[1], ls[2]}, ls[3], 0, .4, 0, -1.6);
        double[] load = rel ? new double[]{lh[0], ground + .55 * sz, lh[2]}
                : new double[]{hook[0] - Math.cos(hd) * 3 * sp + sw, Math.max(hook[1] - lc - .55 * sz, ground + .55 * sz), hook[2] - Math.sin(hd) * 3 * sp};
        double low = hook[1] - ground;
        if (low < 22) for (int k = 0; k < 10; k++) {   // the downwash's dust ring
            double a2 = (t * .9 + k / 10.0) % 1, q = k / 10.0 * Math.PI * 2 + 1.3, r2 = 4 + 12 * a2;
            double[] dp = zoneProj(cx, hz, pp[0] + Math.cos(q) * r2, ground + 1.2 * a2, pp[2] + Math.sin(q) * r2);
            double rr = (1.5 + 3 * a2) * ZONE_F / dp[2];
            c.fill(ThreatCanvas.circle(dp[0], dp[1], rr, rr), 0x8A887C, (float) (.32 * (1 - a2) * Math.min(1, (22 - low) / 6)));
        }
        if (!rel || t < LOST_RELEASE + .7) {
            double[] hk = zoneProj(cx, hz, hook), cend = rel ? zoneProj(cx, hz, hook[0], hook[1] - lc, hook[2]) : zoneProj(cx, hz, load[0], load[1] + .55 * sz, load[2]);
            c.line(hk[0], hk[1], cend[0], cend[1], .45, 0x141618, .9f);
        }
        zoneCargo(c, load, hd + .3, 0, 0, cx, hz, sz);
        ch53Fly(c, pp, hd, roll, t, cx, hz);
        // the launchers, far to near, in true perspective: each pack coming up slowly on the rams and stopping
        for (double[] pc : LOST_PACS) pac3(c, pc[0], pc[1], Math.toRadians(LOST_ELEV) * ease(seg(t, pc[2], pc[2] + LOST_RAISE)), cx, hz, 0);
        c.pop();
        c.end();
        int elv = (int) Math.round(LOST_ELEV * ease(seg(t, LOST_PACS[0][2], LOST_PACS[0][2] + LOST_RAISE)));
        if (t > .3) text(g, font, decode("PAC-2  ×2", t - .3, .3), cx - 188 + shx, y + 12 + shy, 6, W, al, 0, 1.2);
        if (t > LOST_PACS[0][2]) text(g, font, decode("ELEV " + elv + "°", t - LOST_PACS[0][2], .3), cx - 188 + shx, y + 20 + shy, 6, HOS, al, 0, 1.2);
        if (t > .4) text(g, font, decode("CH-53E  INBOUND", t - .4, .3), cx + 122 + shx, y + 70 + shy, 6, W2, al, 0, 1.2);
        if (t > LOST_LOWER[0]) text(g, font, decode("SLING LOAD", t - LOST_LOWER[0], .3), cx + 122 + shx, y + 78 + shy, 6, W2, al, 0, 1.2);
        if (t > LOST_RELEASE) text(g, font, decode("SITE LOST", t - LOST_RELEASE, .3), cx + 122 + shx, y + 86 + shy, 6, HOS, al, 0, 1.2);
        if (t > LOST_RELEASE + .3) {   // the node's weapons now untouchable for ten minutes
            int left = (int) Math.max(0, Math.floor(600 - (t - LOST_RELEASE - .3)));
            text(g, font, decode(String.format(Locale.ROOT, "INVULN %d:%02d", left / 60, left % 60), t - LOST_RELEASE - .3, .3), cx - 188 + shx, y + 28 + shy, 6, HOS, al, 0, 1.2);
        }
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "CONTEST LOST · ENEMY FORTIFIES THE SITE", "争夺失败 · 敌方加固据点");
        return (int) Math.ceil(y + bh);
    }

    /** The CH-53E at t: {x, y, z, heading (rad in x-z), bank (rad)} - a banked orbit slowing into a hover, then drifting off. */
    private static double[] ch53At(double t) {
        double u = outCubic(seg(t, 0, LOST_HOVER)), ph = -.3 + Math.PI * 1.15 * u, away = ease(seg(t, 5.5, LOST_LEN)), hd = ph + Math.PI / 2;
        return new double[]{LOST_ORBIT[0] + LOST_ORBIT[2] * Math.cos(ph) + Math.cos(hd) * 14 * away, 9 - 4 * ease(seg(t, 2.2, 3.6)) + 6 * away,
                LOST_ORBIT[1] + LOST_ORBIT[2] * Math.sin(ph) + Math.sin(hd) * 14 * away, hd, .3 * (1 - u)};
    }

    /** A point of the CH-53E at p (heading hd, bank roll) given in its own frame (a along the nose, b to the side, c up), in world metres. */
    private static double[] ch53W(double[] p, double hd, double roll, double a, double b, double c) {
        double fx = Math.cos(hd), fz = Math.sin(hd), s0x = Math.sin(hd), s0z = -Math.cos(hd), cr = Math.cos(roll), sr = Math.sin(roll);
        double sx = s0x * cr, sy = sr, sz = s0z * cr, ux = -s0x * sr, uy = cr, uz = -s0z * sr;
        return new double[]{p[0] + fx * a + sx * b + ux * c, p[1] + sy * b + uy * c, p[2] + fz * a + sz * b + uz * c};
    }

    /** A ring of the CH-53E across its axis at a (centre b, c; half-sizes rb, rc), projected; half: only its upper half. */
    private static double[] ch53Ring(double[] p, double hd, double roll, double a, double b, double cc, double rb, double rc, int n, boolean half, double cx, double hz) {
        int m = half ? n / 2 + 1 : n;
        double[] o = new double[2 * m];
        for (int k = 0; k < m; k++) {
            double q = k / (double) n * Math.PI * 2;
            double[] s = zoneProj(cx, hz, ch53W(p, hd, roll, a, b + rb * Math.cos(q), cc + rc * Math.sin(q)));
            o[2 * k] = s[0]; o[2 * k + 1] = s[1];
        }
        return o;
    }

    /** Rings along the CH-53E from a0 to a1 at side b: kind 0 the fuselage and tail boom, 1 a sponson, 2 an engine, 3 the transmission fairing. */
    private static void ch53Tube(List<double[]> polys, List<Integer> cols, double[] p, double hd, double roll, double a0, double a1, int n, double b, int kind, boolean half, int col, double cx, double hz) {
        for (int i = 0; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n, rb, rc, cc;
            if (kind == 0) {
                if (a > 7.5) { rb = 1.4 * Math.sqrt(Math.max(.04, 1 - Math.pow((a - 7.5) / 3.2, 2))); rc = 1.5 * Math.sqrt(Math.max(.04, 1 - Math.pow((a - 7.5) / 3.4, 2))); cc = -.15; }
                else if (a < -4) { rb = Math.max(.32, 1.4 - .16 * (-4 - a)); rc = Math.max(.36, 1.5 - .17 * (-4 - a)); cc = .2 + .2 * (-4 - a); }
                else { rb = 1.4; rc = 1.5; cc = 0; }
            } else if (kind == 1) { rb = .6; rc = .55 - .1 * Math.abs(a) / 2.6; cc = -.9; }
            else if (kind == 2) { rb = .45; rc = .45; cc = 1.8; }
            else { rb = .95; rc = .55; cc = 1.45; }
            polys.add(ch53Ring(p, hd, roll, a, b, cc, rb, rc, 14, half, cx, hz));
            cols.add(col);
        }
    }

    private static double[] ch53Quad(double[] p, double hd, double roll, double[][] local, double cx, double hz) {
        double[] o = new double[2 * local.length];
        for (int k = 0; k < local.length; k++) {
            double[] s = zoneProj(cx, hz, ch53W(p, hd, roll, local[k][0], local[k][1], local[k][2]));
            o[2 * k] = s[0]; o[2 * k + 1] = s[1];
        }
        return o;
    }

    /** The tail rotor's blur and blades, on the left of the pylon. */
    private static void ch53TailRotor(ThreatCanvas c, double[] p, double hd, double roll, double t, double kz, double cx, double hz) {
        double[] o = new double[36];
        for (int k = 0; k < 18; k++) {
            double q = k / 18.0 * Math.PI * 2;
            double[] s = zoneProj(cx, hz, ch53W(p, hd, roll, -12.3 + 3 * Math.cos(q), -.5, 5.1 + 3 * Math.sin(q)));
            o[2 * k] = s[0]; o[2 * k + 1] = s[1];
        }
        c.fill(o, 0x1E242A, .2f);
        double[] c0 = zoneProj(cx, hz, ch53W(p, hd, roll, -12.3, -.5, 5.1));
        for (int k = 0; k < 4; k++) {
            double q = t * 31 + k * Math.PI / 2;
            double[] s = zoneProj(cx, hz, ch53W(p, hd, roll, -12.3 + 3 * Math.cos(q), -.5, 5.1 + 3 * Math.sin(q)));
            c.line(c0[0], c0[1], s[0], s[1], Math.max(.4, .3 * kz), 0x1A1F24, .5f);
        }
    }

    /**
     * The CH-53E at p in true perspective: the main rotor's blur and seven blades with their ghosts, the tail rotor; the far
     * sponson and engine, the canted pylon and gull-winged stabiliser, the fuselage and tail boom as stacked rings (belly in
     * shadow, upper half lit), the transmission fairing, the near sponson and engine, the last light along the upper edges;
     * windscreen, side door and windows, intakes, the refuelling probe, gear, the anti-collision beacon.
     */
    private static void ch53Fly(ThreatCanvas c, double[] p, double hd, double roll, double t, double cx, double hz) {
        double kz = ZONE_F / Math.max(p[2], 2), near = Math.signum(-(Math.sin(hd) * p[0] - Math.cos(hd) * p[2]));
        if (near == 0) near = 1;
        double[] disc = new double[56];
        for (int k = 0; k < 28; k++) {
            double q = k / 28.0 * Math.PI * 2;
            double[] s = zoneProj(cx, hz, ch53W(p, hd, roll, .3 + 12 * Math.cos(q), 12 * Math.sin(q), 3));
            disc[2 * k] = s[0]; disc[2 * k + 1] = s[1];
        }
        c.fill(disc, 0x1E242A, .16f);
        c.stroke(disc, true, .4, 0x1E242A, .2f);
        double[] hp = zoneProj(cx, hz, ch53W(p, hd, roll, .3, 0, 2.8));
        float[] ga = {.6f, .25f, .1f};
        for (int k = 0; k < 7; k++) for (int gi = 0; gi < 3; gi++) {
            double q = t * 19 + k / 7.0 * Math.PI * 2 - gi * .1;
            double[] s = zoneProj(cx, hz, ch53W(p, hd, roll, .3 + 12 * Math.cos(q), 12 * Math.sin(q), 2.55));
            c.line(hp[0], hp[1], s[0], s[1], Math.max(.5, .45 * kz), 0x1A1F24, ga[gi]);
        }
        if (near > 0) ch53TailRotor(c, p, hd, roll, t, kz, cx, hz);
        List<double[]> polys = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        ch53Tube(polys, cols, p, hd, roll, -2.6, 2.6, 4, -1.9 * near, 1, false, 0x4C535B, cx, hz);   // the far sponson
        ch53Tube(polys, cols, p, hd, roll, .5, 4.6, 3, -1.25 * near, 2, false, 0x4C535B, cx, hz);   // the far engine
        polys.add(ch53Quad(p, hd, roll, new double[][]{{-10.4, 0, 1.2}, {-9.2, 0, 1.5}, {-11.5, 0, 5.8}, {-12.7, 0, 5.6}}, cx, hz)); cols.add(0x545B63);   // the canted tail pylon
        polys.add(ch53Quad(p, hd, roll, new double[][]{{-11.9, 0, 4.7}, {-11.1, 0, 4.8}, {-11.2, 2.5, 5.5}, {-11.9, 2.5, 5.4}}, cx, hz)); cols.add(0x545B63);   // the gull-winged stabiliser
        ch53Tube(polys, cols, p, hd, roll, -11, 10.6, 22, 0, 0, false, 0x4F565E, cx, hz);   // the fuselage and its tail boom, the belly in shadow
        ch53Tube(polys, cols, p, hd, roll, -11, 10.6, 22, 0, 0, true, 0x69717A, cx, hz);   // its upper half in the light
        ch53Tube(polys, cols, p, hd, roll, -1.6, 3.2, 3, 0, 3, false, 0x626A73, cx, hz);   // the transmission fairing
        ch53Tube(polys, cols, p, hd, roll, -2.6, 2.6, 4, 1.9 * near, 1, false, 0x4C535B, cx, hz);   // the near sponson
        ch53Tube(polys, cols, p, hd, roll, .5, 4.6, 3, 1.25 * near, 2, false, 0x545B63, cx, hz);   // the near engine
        c.push(); c.translate(0, -.6);
        for (double[] pp : polys) c.fill(pp, 0xC9B38A, .25f);   // the last light on the upper edges
        c.pop();
        for (int i = 0; i < polys.size(); i++) c.fill(polys.get(i), cols.get(i), 1f);
        c.fill(ch53Quad(p, hd, roll, new double[][]{{8.6, -.95, .55}, {9.9, -.7, .25}, {9.9, .7, .25}, {8.6, .95, .55}, {8.2, .9, 1.1}, {8.2, -.9, 1.1}}, cx, hz), 0x151A1F, .9f);   // windscreen
        double[] door = ch53Quad(p, hd, roll, new double[][]{{1.6, 1.43 * near, -1}, {3.3, 1.43 * near, -1}, {3.3, 1.43 * near, .9}, {1.6, 1.43 * near, .9}}, cx, hz);
        c.fill(door, 0x474E56, 1f);
        c.stroke(door, true, .3, 0x1A1E22, .7f);   // the side door
        for (double a : new double[]{6.8, 3.4, .8, -1.6}) c.fill(ch53Quad(p, hd, roll, new double[][]{{a, 1.42 * near, .2}, {a + .9, 1.42 * near, .2}, {a + .9, 1.42 * near, .9}, {a, 1.42 * near, .9}}, cx, hz), 0x151A1F, .85f);
        double r1 = Math.max(.4, .35 * kz);
        for (int s = -1; s <= 1; s += 2) { double[] q = zoneProj(cx, hz, ch53W(p, hd, roll, 4.6, 1.25 * s, 1.8)); c.fill(ThreatCanvas.circle(q[0], q[1], r1, r1), 0x1A1E22, 1f); }   // the intakes
        double[] pr1 = zoneProj(cx, hz, ch53W(p, hd, roll, 9.6, .95, .45)), pr2 = zoneProj(cx, hz, ch53W(p, hd, roll, 14.6, 1.15, .8));
        c.line(pr1[0], pr1[1], pr2[0], pr2[1], Math.max(.4, .15 * kz), 0x3E454C, 1f);   // the refuelling probe
        for (double[] gw : new double[][]{{8, 0}, {.2, 1.9}, {.2, -1.9}}) { double[] q = zoneProj(cx, hz, ch53W(p, hd, roll, gw[0], gw[1], -1.6)); c.fill(ThreatCanvas.circle(q[0], q[1], r1, r1), 0x16191C, 1f); }
        if (((int) Math.floor(t * 1.4)) % 2 == 0) {   // the anti-collision beacon
            double[] q = zoneProj(cx, hz, ch53W(p, hd, roll, -2, 0, 2.3));
            double b1 = Math.max(.7, .3 * kz), b2 = Math.max(1.5, .5 * kz);
            c.fill(ThreatCanvas.circle(q[0], q[1], b1, b1), 0xFF4A3A, .9f);
            c.fill(ThreatCanvas.circle(q[0], q[1], b2, b2), 0xFF4A3A, .18f);
        }
        if (near < 0) ch53TailRotor(c, p, hd, roll, t, kz, cx, hz);
    }

    /** A point of the launcher at (ox, oz) (metres: x toward the gooseneck, y up from the ground, z across); pack: on the pack (x along it from the pivot, y up from its belly) raised el. */
    private static double[] pacW(double ox, double oz, double el, boolean pack, double x, double y, double z) {
        if (pack) { double u = x, v = y; x = -4.2 + u * Math.cos(el) - v * Math.sin(el); y = 1.55 + u * Math.sin(el) + v * Math.cos(el); }
        double cyw = Math.cos(PAC_YAW), syw = Math.sin(PAC_YAW);
        return new double[]{ox + x * cyw - z * syw, -LOST_CAM + y, oz + x * syw + z * cyw};
    }

    /** A box of the launcher, its faces that look at the lens queued shaded by the sky light: {0, distance², colour, detail, 12 coordinates}; det: a detail per face (-x +x -y +y -z +z). */
    private static void pacBox(List<double[]> items, double ox, double oz, double el, boolean pack, double x0, double x1, double y0, double y1, double z0, double z1, int col, int[] det) {
        double[] lo = {x0, y0, z0}, hi = {x1, y1, z1}, cb = pacW(ox, oz, el, pack, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2);
        int[][] cs = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 3; i++) for (int s = 0; s < 2; s++) {
            int j = (i + 1) % 3, k = (i + 2) % 3;
            double[] it = new double[16];
            double fx = 0, fy = 0, fz = 0;
            for (int q = 0; q < 4; q++) {
                double[] lc = new double[3];
                lc[i] = s == 1 ? hi[i] : lo[i]; lc[j] = cs[q][0] == 1 ? hi[j] : lo[j]; lc[k] = cs[q][1] == 1 ? hi[k] : lo[k];
                double[] wp = pacW(ox, oz, el, pack, lc[0], lc[1], lc[2]);
                it[4 + 3 * q] = wp[0]; it[5 + 3 * q] = wp[1]; it[6 + 3 * q] = wp[2];
                fx += wp[0] / 4; fy += wp[1] / 4; fz += wp[2] / 4;
            }
            double nx = fx - cb[0], ny = fy - cb[1], nz = fz - cb[2], nl = Math.max(1e-6, Math.sqrt(nx * nx + ny * ny + nz * nz));
            if (nx * (camX - fx) + ny * (camY - fy) + nz * (camZ - fz) <= 0) continue;   // facing away from the lens
            double lit = .62 + .38 * Math.max(0, (nx * PAC_LIGHT[0] + ny * PAC_LIGHT[1] + nz * PAC_LIGHT[2]) / nl);
            it[0] = 0; it[1] = (fx - camX) * (fx - camX) + (fy - camY) * (fy - camY) + (fz - camZ) * (fz - camZ); it[2] = mix(0x000000, col, lit); it[3] = det == null ? 0 : det[i * 2 + s];
            items.add(it);
        }
    }

    /** A bar of the launcher (a leg, a ram, a run of cable) from a to b, w metres thick: {1, distance², w, colour, 6 coordinates}. */
    private static void pacBar(List<double[]> items, double[] a, double[] b, double w, int col) {
        double mx = (a[0] + b[0]) / 2, my = (a[1] + b[1]) / 2, mz = (a[2] + b[2]) / 2;
        items.add(new double[]{1, (mx - camX) * (mx - camX) + (my - camY) * (my - camY) + (mz - camZ) * (mz - camZ) - .5, w, col, a[0], a[1], a[2], b[0], b[1], b[2]});
    }

    /** A wheel at x along the launcher, z across, its outer face on side s (-1 near): {2, distance², outer?, hub xyz, 16 inner rim points, 16 outer}. */
    private static void pacWheel(List<double[]> items, double ox, double oz, double x, double z, int s) {
        double[] it = new double[6 + 96];
        double[] c0 = pacW(ox, oz, 0, false, x, .55, z), hub = pacW(ox, oz, 0, false, x, .55, z + .17 * s);
        it[0] = 2; it[1] = (c0[0] - camX) * (c0[0] - camX) + (c0[1] - camY) * (c0[1] - camY) + (c0[2] - camZ) * (c0[2] - camZ) + .3; it[2] = s < 0 ? 1 : 0; it[3] = hub[0]; it[4] = hub[1]; it[5] = hub[2];
        for (int r = 0; r < 2; r++) for (int k = 0; k < 16; k++) {
            double q = k / 16.0 * Math.PI * 2;
            double[] wp = pacW(ox, oz, 0, false, x + .55 * Math.cos(q), .55 + .55 * Math.sin(q), z + (r == 0 ? -.17 : .17) * s);
            System.arraycopy(wp, 0, it, 6 + 48 * r + 3 * k, 3);
        }
        items.add(it);
    }

    /**
     * An M901 Patriot launching station at (ox, oz) in true perspective, turned PAC_YAW so its near side and back face the
     * lens: the trailer's frame and gooseneck, the power and electronics housing (louvres, door, exhaust stack), fenders,
     * the pack's mount, landing legs, outriggers on their pads, the tandem wheels; the four-canister pack on its pivot,
     * raised el, ribbed and banded with its data plates, its frangible covers at the exit end; the two rams (barrel and
     * chrome rod); the data cable sagging to it. Faces are shaded by a low sky light and drawn far to near; dark: 0 whole
     * .. 1 a burnt-out wreck.
     */
    private static void pac3(ThreatCanvas c, double ox, double oz, double el, double cx, double hz, double dark) {
        final int cG = mix(0x66705A, 0x141418, dark), cGd = mix(0x424A3A, 0x101014, dark);
        List<double[]> items = new ArrayList<>();
        pacBox(items, ox, oz, el, false, -5, 2.2, .95, 1.25, -1.15, 1.15, cG, new int[]{0, 0, 0, 0, 1, 0});
        pacBox(items, ox, oz, el, false, 1.9, 2.5, .95, 1.75, -1.15, 1.15, cG, null);
        pacBox(items, ox, oz, el, false, 2.5, 5, 1.25, 1.75, -1.15, 1.15, cG, null);
        pacBox(items, ox, oz, el, false, 2.9, 4.9, 1.75, 3.1, -1.1, 1.1, cG, new int[]{0, 0, 0, 4, 2, 3});
        pacBox(items, ox, oz, el, false, 3.1, 3.45, 3.1, 3.55, .5, .85, cGd, null);   // the exhaust stack
        pacBox(items, ox, oz, el, false, -4, -1.7, 1.25, 1.36, -1.27, -.86, cGd, null);   // fenders
        pacBox(items, ox, oz, el, false, -4, -1.7, 1.25, 1.36, .86, 1.27, cGd, null);
        pacBox(items, ox, oz, el, false, -4.7, -3.6, 1.25, 1.7, -.8, .8, cGd, null);   // the pack's mount
        for (double z : new double[]{-.8, .8}) {   // landing legs
            pacBox(items, ox, oz, el, false, 4.3, 4.5, .08, 1.25, z - .1, z + .1, cGd, null);
            pacBox(items, ox, oz, el, false, 4.15, 4.65, 0, .08, z - .25, z + .25, 0x22261C, null);
        }
        for (double[] xx : new double[][]{{-4.8, -5.5}, {1.9, 2.6}}) for (int s = -1; s <= 1; s += 2) {   // outriggers
            pacBar(items, pacW(ox, oz, el, false, xx[0], 1, 1.15 * s), pacW(ox, oz, el, false, xx[1], .08, 2.3 * s), .16, cG);
            pacBox(items, ox, oz, el, false, xx[1] - .25, xx[1] + .25, 0, .08, 2.3 * s - .25, 2.3 * s + .25, 0x22261C, null);
        }
        for (double x : new double[]{-3.4, -2.3}) { pacWheel(items, ox, oz, x, -1, -1); pacWheel(items, ox, oz, x, 1, 1); }
        pacBox(items, ox, oz, el, true, 0, 6, 0, 1.95, -1, 1, cG, new int[]{9, 8, 0, 7, 5, 6});
        for (double z : new double[]{-.55, .55}) {   // the rams: chrome rod, then the barrel over it
            double[] a = pacW(ox, oz, el, false, -2.6, 1.25, z), b = pacW(ox, oz, el, true, 2.1, 0, z);
            pacBar(items, a, b, .09, 0xB8BCB4);
            pacBar(items, a, new double[]{a[0] + (b[0] - a[0]) * .55, a[1] + (b[1] - a[1]) * .55, a[2] + (b[2] - a[2]) * .55}, .2, cGd);
        }
        double[] ca = pacW(ox, oz, el, false, 2.9, 2, -1.1), cb = pacW(ox, oz, el, true, 1, .3, -1), prev = ca;
        for (int k = 1; k <= 6; k++) {   // the data cable, sagging
            double f = k / 6.0;
            double[] q = {ca[0] + (cb[0] - ca[0]) * f, ca[1] + (cb[1] - ca[1]) * f - .8 * Math.sin(Math.PI * f), ca[2] + (cb[2] - ca[2]) * f};
            pacBar(items, prev, q, .05, 0x1C2016);
            prev = q;
        }
        for (int i = 1; i < items.size(); i++) for (int j = i; j > 0 && items.get(j)[1] > items.get(j - 1)[1]; j--) { double[] sw = items.get(j); items.set(j, items.get(j - 1)); items.set(j - 1, sw); }
        for (double[] it : items) {
            if (it[0] == 0) {
                double[] q = new double[8];
                double depth = 2;
                for (int k = 0; k < 4; k++) { double[] s = zoneProj(cx, hz, it[4 + 3 * k], it[5 + 3 * k], it[6 + 3 * k]); q[2 * k] = s[0]; q[2 * k + 1] = s[1]; if (k == 0) depth = s[2]; }
                c.fill(q, (int) it[2], 1f);
                c.stroke(q, true, .3, 0x14170F, .6f);
                pacDetail(c, (int) it[3], it, ZONE_F / depth, cx, hz, dark);
            } else if (it[0] == 1) {
                double[] a = zoneProj(cx, hz, it[4], it[5], it[6]), b = zoneProj(cx, hz, it[7], it[8], it[9]);
                c.line(a[0], a[1], b[0], b[1], Math.max(.4, it[2] * ZONE_F / ((a[2] + b[2]) / 2)), (int) it[3], 1f);
            } else {
                double[][] pts = new double[32][];
                for (int k = 0; k < 32; k++) pts[k] = zoneProj(cx, hz, it[6 + 3 * k], it[7 + 3 * k], it[8 + 3 * k]);
                c.fill(hull2(pts), 0x17181A, 1f);   // the tyre
                double[] face = new double[32];
                for (int k = 0; k < 16; k++) { face[2 * k] = pts[16 + k][0]; face[2 * k + 1] = pts[16 + k][1]; }
                c.fill(face, 0x1E1F1C, 1f);
                if (it[2] == 1) {   // the near wheels' hubs and lug nuts
                    double[] hb = zoneProj(cx, hz, it[3], it[4], it[5]);
                    double r = .3 * ZONE_F / hb[2], rh = r * 1.1, rl = Math.max(.25, r * .09), rc = r * .35;
                    c.fill(ThreatCanvas.circle(hb[0], hb[1], rh, rh), 0x3E4434, 1f);
                    for (int k = 0; k < 10; k++) { double q = k / 10.0 * Math.PI * 2; c.fill(ThreatCanvas.circle(hb[0] + Math.cos(q) * r * .75, hb[1] + Math.sin(q) * r * .75, rl, rl), 0x22261C, 1f); }
                    c.fill(ThreatCanvas.circle(hb[0], hb[1], rc, rc), 0x2C3125, 1f);
                }
            }
        }
    }

    /** A point f0 of the way along the face's first edge pair and f1 across, projected (the face's corners at it[4..15]). */
    private static double[] pacFacePt(double[] it, double fa, double fb, double cx, double hz) {
        double[] r = new double[3];
        for (int d = 0; d < 3; d++) {
            double p0 = it[4 + d], p1 = it[7 + d], p2 = it[10 + d], p3 = it[13 + d];
            double e = p0 + (p1 - p0) * fa, f = p3 + (p2 - p3) * fa;
            r[d] = e + (f - e) * fb;
        }
        return zoneProj(cx, hz, r);
    }

    /** Lines across a face: along A (between edges 0-1 and 3-2) or B (between 0-3 and 1-2) at the fractions fs. */
    private static void pacRibs(ThreatCanvas c, double[] it, boolean alongA, double[] fs, int col, double w, double kp, double cx, double hz) {
        for (double f : fs) {
            double[] a = alongA ? pacFacePt(it, f, 0, cx, hz) : pacFacePt(it, 0, f, cx, hz), b = alongA ? pacFacePt(it, f, 1, cx, hz) : pacFacePt(it, 1, f, cx, hz);
            c.line(a[0], a[1], b[0], b[1], Math.max(.3, w * .1 * kp), col, .85f);
        }
    }

    /** A cell of a face from (a0, b0) to (a1, b1). */
    private static double[] pacCell(double[] it, double a0, double a1, double b0, double b1, double cx, double hz) {
        double[][] ab = {{a0, b0}, {a1, b0}, {a1, b1}, {a0, b1}};
        double[] o = new double[8];
        for (int k = 0; k < 4; k++) { double[] s = pacFacePt(it, ab[k][0], ab[k][1], cx, hz); o[2 * k] = s[0]; o[2 * k + 1] = s[1]; }
        return o;
    }

    /**
     * A launcher face's detail: 1 the frame's ribs, 2 the housing's near side (louvres, door, handle), 3 its far side's
     * louvres, 4 its lid's seam, 5 and 6 the pack's sides (ribs, the seam between the canisters, the end bands, data
     * plates), 7 its top, 8 the exit end's four frangible covers, 9 the rear end's.
     */
    private static void pacDetail(ThreatCanvas c, int code, double[] it, double kp, double cx, double hz, double dark) {
        final int cGd = 0x424A3A, cDk = 0x22261C;
        double[] louv = new double[9], ribs = new double[15];
        for (int k = 0; k < 9; k++) louv[k] = .08 + k * .045;
        for (int k = 1; k < 16; k++) ribs[k - 1] = k / 16.0;
        if (code == 1) pacRibs(c, it, true, new double[]{.08, .2, .32, .44, .56, .68, .8, .92}, cGd, .25, kp, cx, hz);
        else if (code == 2) {
            pacRibs(c, it, true, louv, cGd, .4, kp, cx, hz);
            c.fill(pacCell(it, .6, .95, .12, .88, cx, hz), 0x3E4534, .9f);
            c.fill(pacCell(it, .9, .93, .45, .52, cx, hz), 0x1C2016, .9f);
        } else if (code == 3) pacRibs(c, it, true, louv, cGd, .4, kp, cx, hz);
        else if (code == 4) pacRibs(c, it, false, new double[]{.5}, cGd, .3, kp, cx, hz);
        else if (code == 5 || code == 6) {
            pacRibs(c, it, true, ribs, cGd, .35, kp, cx, hz);
            pacRibs(c, it, false, new double[]{.5}, cDk, .6, kp, cx, hz);
            if (code == 5) {
                pacRibs(c, it, true, new double[]{.015, .985}, cDk, 1.2, kp, cx, hz);
                c.fill(pacCell(it, .1, .2, .58, .78, cx, hz), mix(0xC8C4A8, 0x18181C, dark), .9f);
                c.fill(pacCell(it, .1, .2, .08, .28, cx, hz), mix(0xC8C4A8, 0x18181C, dark), .9f);
            }
        } else if (code == 7) {
            pacRibs(c, it, false, ribs, cGd, .35, kp, cx, hz);
            pacRibs(c, it, true, new double[]{.5}, cDk, .6, kp, cx, hz);
        } else if (code == 8 || code == 9) {
            for (int r = 0; r < 2; r++) for (int k = 0; k < 2; k++) {
                double[] q = pacCell(it, (r + .1) / 2, (r + .9) / 2, (k + .1) / 2, (k + .9) / 2, cx, hz);
                c.fill(q, code == 8 ? 0x5C624D : 0x2C3226, 1f);
                c.stroke(q, true, .3, 0x14170F, .7f);
            }
        }
    }

    /** The convex hull (monotone chain) of projected points, as a flat polygon. */
    private static double[] hull2(double[][] p) {
        double[][] q = p.clone();
        for (int i = 1; i < q.length; i++) for (int j = i; j > 0 && (q[j][0] < q[j - 1][0] || (q[j][0] == q[j - 1][0] && q[j][1] < q[j - 1][1])); j--) { double[] s = q[j]; q[j] = q[j - 1]; q[j - 1] = s; }
        double[][] h = new double[2 * q.length][];
        int n = 0;
        for (double[] v : q) { while (n >= 2 && hullCross(h[n - 2], h[n - 1], v) <= 0) n--; h[n++] = v; }
        for (int i = q.length - 2, lo = n + 1; i >= 0; i--) { double[] v = q[i]; while (n >= lo && hullCross(h[n - 2], h[n - 1], v) <= 0) n--; h[n++] = v; }
        double[] o = new double[2 * (n - 1)];
        for (int k = 0; k < n - 1; k++) { o[2 * k] = h[k][0]; o[2 * k + 1] = h[k][1]; }
        return o;
    }

    private static double hullCross(double[] o, double[] a, double[] b) { return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]); }

    /** Missile-cruiser side-mission cut-in; returns its bottom edge while shown. */
    private static int shipCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - shipAt, D = SHIP_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = 92, y = FRONT_Y, mid = y + bh / 2, hz = y + 70;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double bob = 3.2 * Math.sin(t * 1.7) + 1.2 * Math.sin(t * 2.9 + 1), tilt = .8 * Math.sin(t * 1.3 + .4);   // the periscope riding the swell
        double amp = .1 + 1.2 * Math.exp(-Math.pow((t - SHIP_BLAST - .1) / .15, 2));
        for (double tl : SHIP_LAUNCH) amp += .7 * Math.exp(-Math.pow((t - tl - .05) / .08, 2));
        for (double th2 : SHIP_HITS) amp += .6 * Math.exp(-Math.pow((t - th2 - .1) / .1, 2));
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        c.alpha = al;
        c.push();
        c.translate(cx + shx, mid + shy + bob); c.rotate(tilt); c.translate(-cx, -mid);
        // overcast sky and the sea: wave crests row by row, bigger and farther apart toward the lens, drifting
        vgrad(c, cx - 260, y - 30, 520, hz - y + 30, SHIP_SKY);
        vgrad(c, cx - 260, hz, 520, bh + 40, SHIP_SEA);
        for (int k = 0; k < 24; k++) {
            double z = 60 * Math.pow(1.17, k), sk = SHIP_F / z, yy = hz + SHIP_F * SHIP_CAM / z;
            if (yy > y + bh + 20) continue;
            for (int i = 0; i < 26; i++) {
                double wx = cx - 260 + ((i * 97 + k * 53) % 520) + 18 * Math.sin(t * .7 + i * 1.9 + k), wy = yy + Math.min(4, .5 * sk) * Math.sin(t * 1.6 + i * 1.3 + k * .7), len = Math.min(26, 2.2 * sk + 1);
                double dy = Math.max(.4, .12 * sk);
                c.line(wx, wy + dy, wx + len, wy + dy, Math.max(.3, .1 * sk), 0x1E2B32, .45f);
                c.line(wx + len * .1, wy, wx + len * .8, wy - Math.min(1.5, .05 * sk), Math.max(.3, .07 * sk), 0xB8C6CA, .35f);
            }
        }
        // the cruiser: rolling on the swell; hit, it settles by the stern and lists away until its red bottom shows
        double dmg = ease(seg(t, SHIP_SETTLE, D)), th = .035 * dmg, sink = 2 * dmg, roll = .02 * Math.sin(t * .9) - .3 * dmg, k0 = SHIP_F / SHIP_Z;
        for (int k = 0; k < 8; k++) {   // funnel smoke
            double a2 = (t * .35 + k / 8.0) % 1, r = (2 + 6 * a2) * k0 * .5;
            double[] q = shipProj(cx, hz, shipW(-16 - 30 * a2, 26 + 14 * a2, 0, th, sink, roll));
            c.fill(ThreatCanvas.circle(q[0] - 6 * a2, q[1], r, r), 0x55595C, (float) (.35 * (1 - a2)));
        }
        double cd = t - SHIP_CHAFF;   // chaff: rockets up from either beam, blooming into drifting clouds over the ship
        if (cd > 0) for (int k = 0; k < 4; k++) {
            double[] r0 = shipW(-4, 18, 0, th, sink, roll);
            double up = Math.min(1, cd / .35);
            double[] q = shipProj(cx, hz, new double[]{r0[0] + (k - 1.5) * 26 * up, r0[1] + 40 * up + 6 * (k % 2), r0[2] - 20 * up});
            if (cd < .35) c.fill(ThreatCanvas.circle(q[0], q[1], .9, .9), 0xFFE0A0, .9f);
            else {
                double g2 = cd - .35, rr = (6 + 22 * Math.min(1, g2 / 1.5)) * k0, fa = Math.max(0, 1 - g2 / 3.6);
                c.fill(ThreatCanvas.circle(q[0] - 4 * g2, q[1] + 2 * g2, rr, rr), 0x8E969A, (float) (.45 * fa));
                c.fill(ThreatCanvas.circle(q[0] - 4 * g2 + rr * .3, q[1] + 2 * g2 - rr * .2, rr * .7, rr * .7), 0xA8AFB2, (float) (.35 * fa));
            }
        }
        double wl = shipProj(cx, hz, new double[]{0, -SHIP_CAM, SHIP_Z})[1];
        c.push();
        c.clipRect(cx - 260, y - 60, cx + 260, wl);
        shipDraw(c, th, sink, roll, t, cx, hz);
        c.pop();
        double[] bw2 = shipProj(cx, hz, shipW(93, 0, 0, th, sink, roll));
        c.fill(ThreatCanvas.circle(bw2[0] + 3, wl, 9, 1.2), 0xE4EAEC, (float) (.7 * (1 - dmg)));   // the bow wave
        for (int i = 0; i < 2; i++) {   // the AK-630s hosing tracer at the incoming missiles
            if (t < SHIP_CIWS || t > SHIP_HITS[i]) continue;
            double[] m = shipProj(cx, hz, shipW(i == 1 ? -5 : 25, 14.5, -4.8, th, sink, roll)), mp = shipProj(cx, hz, shipMissile(i, seg(t, SHIP_LAUNCH[i], SHIP_HITS[i]), t));
            for (int k = 0; k < 6; k++) {
                double ff = (t * 6 + k / 6.0 + i * .3) % 1, ox = 4 * Math.sin(k * 2.7 + t * 13), oy = 2 * Math.sin(k * 1.9 + t * 11), f2 = Math.min(1, ff + .06);
                c.line(m[0] + (mp[0] + ox - m[0]) * ff, m[1] + (mp[1] + oy - m[1]) * ff, m[0] + (mp[0] + ox - m[0]) * f2, m[1] + (mp[1] + oy - m[1]) * f2, .7, 0xFFC060, .9f);
            }
            c.fill(ThreatCanvas.circle(m[0], m[1], 1.2, 1.2), 0xFFF0C0, (float) (.7 + .3 * Math.sin(t * 60)));
        }
        // the hits: flash, fireball, flying debris, black smoke rising; the secondary blast at the P-500 banks; the fires after
        double[][] blasts = {{SHIP_HITS[0], SHIP_AT[0][0], SHIP_AT[0][1], SHIP_AT[0][2], 1}, {SHIP_HITS[1], SHIP_AT[1][0], SHIP_AT[1][1], SHIP_AT[1][2], 1}, {SHIP_BLAST, 26, 15, -3, 1.9}};
        for (double[] bl : blasts) {
            double d = t - bl[0], big = bl[4];
            if (d < 0) continue;
            double[] q = shipProj(cx, hz, shipW(bl[1], bl[2], bl[3], th, sink, roll));
            double k1 = SHIP_F / q[2];
            for (int k = 0; k < 10; k++) {
                double a2 = (d * .4 + k / 10.0) % 1, sp = Math.min(1, d / .6), rs = (5 + 14 * a2) * k1 * big;
                c.fill(ThreatCanvas.circle(q[0] - 26 * a2 * k1 - 3 * Math.sin(k), q[1] - 55 * a2 * k1 * sp * big, rs, rs), k % 2 == 1 ? 0x2A2C2E : 0x3A3C3E, (float) (.6 * (1 - a2) * sp));
            }
            if (d < .12) { double r = 14 * k1 * big; c.fill(ThreatCanvas.circle(q[0], q[1], r, r), 0xFFFFFF, .95f); }
            if (d < 1.3) {
                double r = (7 + 13 * outCubic(Math.min(1, d / .45))) * k1 * big;
                c.fill(ThreatCanvas.circle(q[0], q[1] - r * .3, r, r), 0xFF9A3A, (float) (.85 * (1 - d / 1.3)));
                c.fill(ThreatCanvas.circle(q[0], q[1] - r * .3, r * .55, r * .55), 0xFFE6A0, (float) (.9 * Math.max(0, 1 - d / .7)));
            }
            if (d < .7) for (int k = 0; k < 9; k++) {
                double ang = -Math.PI / 2 + (k - 4) * .32, d1 = (6 + 40 * d) * k1 * big, dropY = 20 * d * d * k1;
                c.line(q[0] + Math.cos(ang) * d1 * .7, q[1] + Math.sin(ang) * d1 * .7 + dropY, q[0] + Math.cos(ang) * d1, q[1] + Math.sin(ang) * d1 + dropY, .6, 0xFFD890, (float) (1 - d / .7));
            }
            double rf = 3 * k1 * big * (1 + .3 * Math.sin(t * 23 + bl[0]));
            c.fill(ThreatCanvas.circle(q[0], q[1], rf, rf), 0xFF7A24, (float) (.8 * Math.min(1, d / .3)));
        }
        // the Harpoons: broaching in a burst of spray, climbing on the booster's flame and smoke, pitching over to skim in
        for (int i = 0; i < 2; i++) {
            double tl = SHIP_LAUNCH[i], d = t - tl;
            if (d < 0 || t > SHIP_HITS[i]) continue;
            double u = seg(t, tl, SHIP_HITS[i]);
            double[] q = shipProj(cx, hz, shipMissile(i, u, t)), b0 = shipProj(cx, hz, new double[]{SHIP_FROM[i][0], -SHIP_CAM, SHIP_FROM[i][1]});
            double k1 = SHIP_F / q[2], kb = SHIP_F / b0[2];
            if (d < 1) for (int k = 0; k < 7; k++) {   // the broach
                double ry = (1 + 6 * Math.min(1, d / .3)) * kb * (k + 1) / 7, rx = (2.5 - k * .25) * kb;
                c.fill(ThreatCanvas.circle(b0[0] + Math.sin(k * 2.3) * kb, b0[1] - ry, rx, rx * .8), k % 2 == 1 ? 0xE8EEF0 : 0xCFD8DC, (float) (.85 * (1 - d)));
            }
            double burn = Math.min(d, .9);
            double[] prev = null;
            double prevAge = 0;
            for (int k = 0; k <= 12; k++) {   // the booster's smoke
                double tk = tl + burn * k / 12;
                double[] p = shipProj(cx, hz, shipMissile(i, seg(tk, tl, SHIP_HITS[i]), tk));
                if (prev != null) c.line(prev[0], prev[1], p[0], p[1], Math.min(30, Math.max(.6, (1.2 + 2.5 * prevAge) * SHIP_F / prev[2])), 0xE6E8E8, (float) (.5 * Math.max(0, 1 - prevAge / 2.6)));
                prev = p;
                prevAge = t - tk;
            }
            double[] q2 = shipProj(cx, hz, shipMissile(i, Math.max(0, u - .01), t));
            double dx = q[0] - q2[0], dy = q[1] - q2[1], dl = Math.max(1e-6, Math.hypot(dx, dy)), ln = Math.max(1.5, 4.6 * k1);
            c.line(q[0] - dx / dl * ln, q[1] - dy / dl * ln, q[0], q[1], Math.max(.6, .4 * k1), 0xD8DCDC, 1f);
            double fl = d < .9 ? Math.max(1.2, .9 * k1) : Math.max(.5, .3 * k1);
            c.fill(ThreatCanvas.circle(q[0] - dx / dl * ln, q[1] - dy / dl * ln, fl, fl), d < .9 ? 0xFFF0B0 : 0xFFB070, .9f);
        }
        c.pop();
        // a wave washing over the lens: green water rising and draining, streaks running down
        if (t > SHIP_WASH[0] && t < SHIP_WASH[1] + .6) {
            double uw = seg(t, SHIP_WASH[0], SHIP_WASH[1]), lvl = y + bh - bh * 1.1 * Math.sin(Math.PI * uw), dr = seg(t, SHIP_WASH[1], SHIP_WASH[1] + .6);
            if (uw < 1) {
                double[] wp = new double[2 * 43];
                wp[0] = cx - 200; wp[1] = y + bh + 5;
                for (int k = 0; k <= 40; k++) { double xx = -200 + k * 10; wp[2 + 2 * k] = cx + xx; wp[3 + 2 * k] = lvl + 3 * Math.sin(xx * .05 + t * 9); }
                wp[84] = cx + 200; wp[85] = y + bh + 5;
                c.fill(wp, 0x2C4A48, .82f);
            }
            for (int k = 0; k < 14; k++) {
                double sx = cx - 180 + k * 27 + 7 * Math.sin(k * 3.3), sy = y + 10 + ((k * 13) % 30) + 70 * dr * (1 + (k % 3) * .3);
                c.line(sx, sy - 8, sx, sy, .8, 0xB8D0D0, (float) (.45 * (1 - dr) * (uw >= 1 ? 1 : 0) + .3 * (uw < 1 && uw > .5 ? 1 : 0)));
            }
        }
        // the periscope: an oval vignette, the reticle and the stadimeter, the bearing tape
        for (int k = 0; k < 7; k++) c.stroke(ThreatCanvas.circle(cx, mid, 205 + k * 9, 56 + k * 7), true, 10, 0x05080A, (float) (.32 + k * .1));
        int ink = 0xD8E4E4;
        double ry0 = mid + bob * .2;
        c.line(cx - 150, ry0, cx - 12, ry0, .5, ink, .7f);
        c.line(cx + 12, ry0, cx + 150, ry0, .5, ink, .7f);
        c.line(cx, y + 30, cx, mid - 8, .5, ink, .7f);
        c.line(cx, mid + 8, cx, y + bh - 6, .5, ink, .7f);
        for (int k = -6; k <= 6; k++) if (k != 0) { double tk = k % 2 != 0 ? 2 : 4; c.line(cx + k * 20, mid - tk, cx + k * 20, mid + tk, .4, ink, .7f); }
        for (int k = 1; k <= 4; k++) c.line(cx - 3, mid + k * 8, cx + 3, mid + k * 8, .4, ink, .6f);   // the stadimeter's rungs
        double brg = 47 + tilt * .5;
        for (int k = -5; k <= 5; k++) { long v = Math.round(brg) + k; double xx = cx + (v - brg) * 9; c.line(xx, y + 31, xx, y + 31 + (v % 5 != 0 ? 2 : 4), .4, ink, .6f); }
        c.end();
        int tti = (int) Math.max(0, Math.ceil(28 * (1 - seg(t, SHIP_LAUNCH[0], SHIP_HITS[0]))));
        int hits = (t > SHIP_HITS[0] ? 1 : 0) + (t > SHIP_HITS[1] ? 1 : 0);
        if (t > .3) text(g, font, decode("SLAVA  CG", t - .3, .3), cx - 188 + shx, y + 12 + shy, 6, W, al, 0, 1.2);
        if (t > .45) text(g, font, decode("RNG 1500 M", t - .45, .3), cx - 188 + shx, y + 20 + shy, 6, W2, al, 0, 1.2);
        if (t > SHIP_LAUNCH[0]) text(g, font, decode("HARPOON  ×2", t - SHIP_LAUNCH[0], .3), cx + 122 + shx, y + 70 + shy, 6, W2, al, 0, 1.2);
        if (hits > 0) text(g, font, decode("HIT  ×" + hits, t - SHIP_HITS[0], .3), cx + 122 + shx, y + 78 + shy, 6, AMB, al, 0, 1.2);
        else if (t > SHIP_LAUNCH[0] + .2) text(g, font, decode(String.format(Locale.ROOT, "TTI 0:%02d", tti), t - SHIP_LAUNCH[0] - .2, .3), cx + 122 + shx, y + 78 + shy, 6, W, al, 0, 1.2);
        if (t > SHIP_BLAST + .4) text(g, font, decode("TARGET SINKING", t - SHIP_BLAST - .4, .3), cx + 122 + shx, y + 86 + shy, 6, AMB, al, 0, 1.2);
        if (t > .2) text(g, font, decode(String.format(Locale.ROOT, "%03d", Math.round(brg)), t - .2, .3), cx, y + 41, 5, ink, al * .8f, 1, .8);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "SIDE MISSION · SINK THE ENEMY MISSILE CRUISER", "支线任务 · 摧毁敌方导弹舰", AMB);
        return (int) Math.ceil(y + bh);
    }

    /** Missile i at u (0..1) of its run - broach, climb on the booster, pitch over, skim - in world metres. */
    private static double[] shipMissile(int i, double u, double t) {
        double[] f = SHIP_FROM[i], tg = shipW(SHIP_AT[i][0], SHIP_AT[i][1], SHIP_AT[i][2], 0, 0, 0);
        double[][] cp = {{f[0], -SHIP_CAM, f[1]}, {f[0] * .9, 24, f[1] + 160}, {f[0] + (tg[0] - f[0]) * .35, 1.8 - SHIP_CAM + 1.2, f[1] + 420}, tg};
        double v = 1 - u;
        double[] p = new double[3];
        for (int k = 0; k < 3; k++) p[k] = v * v * v * cp[0][k] + 3 * v * v * u * cp[1][k] + 3 * v * u * u * cp[2][k] + u * u * u * cp[3][k];
        p[1] += .35 * Math.sin(t * 9 + i * 2) * seg(u, .5, .7);   // weaving over the swell
        return p;
    }

    /** The periscope's lens: world metres to {screen x, screen y, depth}. */
    private static double[] shipProj(double cx, double hz, double[] p) {
        double z = Math.max(p[2], 2);
        return new double[]{cx + SHIP_F * p[0] / z, hz - SHIP_F * p[1] / z, z};
    }

    /**
     * The cruiser's frame (x to the bow, y up from the waterline, z across, + away from us) to world metres: trimmed bow-up
     * by th about amidships, settled by sink, rolled by roll (- lists it away from us), turned SHIP_YAW bow toward us at
     * SHIP_Z.
     */
    private static double[] shipW(double x, double y, double z, double th, double sink, double roll) {
        double c = Math.cos(th), s = Math.sin(th);
        double bx = x * c - y * s, by0 = x * s + y * c - sink, by = by0 * Math.cos(roll) + z * Math.sin(roll), bz = z * Math.cos(roll) - by0 * Math.sin(roll);
        double cs = Math.cos(SHIP_YAW), sn = Math.sin(SHIP_YAW);
        return new double[]{-bx * cs - bz * sn, by - SHIP_CAM, SHIP_Z - bx * sn + bz * cs};
    }

    /** A face of the cruiser (world points) queued if it looks at the lens, shaded: {0, distance², colour, n, 3n coordinates}; its outward normal from cb, or from its winding. */
    private static void shipFace(List<double[]> items, double[][] pts, int col, double[] cb) {
        int n = pts.length;
        double fx = 0, fy = 0, fz = 0;
        for (double[] p : pts) { fx += p[0] / n; fy += p[1] / n; fz += p[2] / n; }
        double nx, ny, nz;
        if (cb != null) { nx = fx - cb[0]; ny = fy - cb[1]; nz = fz - cb[2]; }
        else {
            double ux = pts[1][0] - pts[0][0], uy = pts[1][1] - pts[0][1], uz = pts[1][2] - pts[0][2], vx = pts[n - 1][0] - pts[0][0], vy = pts[n - 1][1] - pts[0][1], vz = pts[n - 1][2] - pts[0][2];
            nx = uy * vz - uz * vy; ny = uz * vx - ux * vz; nz = ux * vy - uy * vx;
        }
        double nl = Math.max(1e-9, Math.sqrt(nx * nx + ny * ny + nz * nz));
        if (-(nx * fx + ny * fy + nz * fz) <= 0) return;   // facing away from the lens
        double lit = .55 + .45 * Math.max(0, (nx * SHIP_LIGHT[0] + ny * SHIP_LIGHT[1] + nz * SHIP_LIGHT[2]) / nl);
        double[] it = new double[4 + 3 * n];
        it[0] = 0; it[1] = fx * fx + fy * fy + fz * fz; it[2] = mix(0x000000, col, lit); it[3] = n;
        for (int k = 0; k < n; k++) System.arraycopy(pts[k], 0, it, 4 + 3 * k, 3);
        items.add(it);
    }

    /** A box of the cruiser from lo to hi (ship coordinates). */
    private static void shipSolid(List<double[]> items, double[] sh, double[] lo, double[] hi, int col) {
        double[] cb = shipW((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2, sh[0], sh[1], sh[2]);
        int[][] cs = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 3; i++) for (int s = 0; s < 2; s++) {
            int j = (i + 1) % 3, k = (i + 2) % 3;
            double[][] pts = new double[4][];
            for (int q = 0; q < 4; q++) {
                double[] lc = new double[3];
                lc[i] = s == 1 ? hi[i] : lo[i]; lc[j] = cs[q][0] == 1 ? hi[j] : lo[j]; lc[k] = cs[q][1] == 1 ? hi[k] : lo[k];
                pts[q] = shipW(lc[0], lc[1], lc[2], sh[0], sh[1], sh[2]);
            }
            shipFace(items, pts, col, cb);
        }
    }

    /** A tube from a to b (ship coordinates) r thick: {1, distance², r, colour, cap, a xyz, b xyz}; cap: its end at b shows its cover. */
    private static void shipTube(List<double[]> items, double[] sh, double[] a, double[] b, double r, int col, boolean cap) {
        double[] pa = shipW(a[0], a[1], a[2], sh[0], sh[1], sh[2]), pb = shipW(b[0], b[1], b[2], sh[0], sh[1], sh[2]);
        double mx = (pa[0] + pb[0]) / 2, my = (pa[1] + pb[1]) / 2, mz = (pa[2] + pb[2]) / 2;
        items.add(new double[]{1, mx * mx + my * my + mz * mz - 4, r, col, cap ? 1 : 0, pa[0], pa[1], pa[2], pb[0], pb[1], pb[2]});
    }

    /**
     * The Slava-class cruiser in true perspective, faces toward the lens shaded and drawn far to near: the hull's loft
     * between stations, the twin AK-130 on the forecastle, the sixteen P-500 tubes in two banks with their covered ends
     * toward us, the forward superstructure and tower foremast with Top Pair and the bridge wings, the funnel block and its
     * uptakes, the lattice mainmast with Top Steer, the after deckhouse with Top Dome, the hangar, the AK-630 mounts; then
     * the boot topping, the deck-edge rail and the ensign on the mainmast.
     */
    private static void shipDraw(ThreatCanvas c, double th, double sink, double roll, double t, double cx, double hz) {
        final int cGr = 0x7A838A, cDk = 0x4E565C, cTop = 0x5C656B;
        double[] sh = {th, sink, roll};
        List<double[]> items = new ArrayList<>();
        for (int i = 0; i + 1 < SHIP_HULL.length; i++) {
            double[] s0 = SHIP_HULL[i], s1 = SHIP_HULL[i + 1];
            shipFace(items, new double[][]{shipW(s0[0], 0, -s0[1], th, sink, roll), shipW(s1[0], 0, -s1[1], th, sink, roll), shipW(s1[0], s1[2], -s1[1], th, sink, roll), shipW(s0[0], s0[2], -s0[1], th, sink, roll)}, 0x6C757C, null);
            shipFace(items, new double[][]{shipW(s0[0], -6, -s0[1] * .6, th, sink, roll), shipW(s1[0], -6, -s1[1] * .6, th, sink, roll), shipW(s1[0], 0, -s1[1], th, sink, roll), shipW(s0[0], 0, -s0[1], th, sink, roll)}, 0x7A3A32, null);   // the red bottom
            shipFace(items, new double[][]{shipW(s0[0], 0, s0[1], th, sink, roll), shipW(s0[0], s0[2], s0[1], th, sink, roll), shipW(s1[0], s1[2], s1[1], th, sink, roll), shipW(s1[0], 0, s1[1], th, sink, roll)}, 0x6C757C, null);
        }
        shipSolid(items, sh, new double[]{60, 11.2, -2.6}, new double[]{67.5, 14.2, 2.6}, cGr);   // the forecastle's twin AK-130
        for (double z : new double[]{-.9, .9}) shipTube(items, sh, new double[]{66, 12.8, z}, new double[]{74, 13.3, z}, .25, cDk, false);
        for (int zs = -1; zs <= 1; zs += 2) for (int row = 0; row < 2; row++) for (int col = 0; col < 4; col++) {   // the P-500 banks
            double z = zs * (3.6 + col * 1.9), y0 = 10.6 + row * 2;
            shipTube(items, sh, new double[]{18, y0, z}, new double[]{32, y0 + 2.6, z}, .95, 0x6E777E, true);
        }
        shipSolid(items, sh, new double[]{2, 9.4, -3.2}, new double[]{22, 19, 3.2}, cGr);   // the forward superstructure and the tower foremast
        shipSolid(items, sh, new double[]{4, 19, -2.6}, new double[]{16, 25, 2.6}, cGr);
        shipSolid(items, sh, new double[]{6, 25, -1.8}, new double[]{13, 32, 1.8}, cGr);
        shipSolid(items, sh, new double[]{7.5, 32, -1}, new double[]{11, 37, 1}, cDk);
        shipSolid(items, sh, new double[]{6.8, 37.5, -4}, new double[]{11.8, 42, 4}, cTop);   // Top Pair
        shipSolid(items, sh, new double[]{14, 19, -5.5}, new double[]{16, 21, -3.2}, cDk);   // bridge wings
        shipSolid(items, sh, new double[]{14, 19, 3.2}, new double[]{16, 21, 5.5}, cDk);
        shipSolid(items, sh, new double[]{-22, 9.2, -4.6}, new double[]{-4, 21, 4.6}, cGr);   // the funnel block and its uptakes
        shipSolid(items, sh, new double[]{-20, 21, -3.8}, new double[]{-13, 26, -.6}, cDk);
        shipSolid(items, sh, new double[]{-20, 21, .6}, new double[]{-13, 26, 3.8}, cDk);
        shipSolid(items, sh, new double[]{-31, 9.2, -1.2}, new double[]{-28, 38, 1.2}, cDk);   // the mainmast and Top Steer
        shipSolid(items, sh, new double[]{-33, 38, -2.8}, new double[]{-26, 41, 2.8}, cTop);
        shipSolid(items, sh, new double[]{-52, 9.2, -4.2}, new double[]{-34, 17, 4.2}, cGr);   // the after deckhouse and Top Dome
        shipSolid(items, sh, new double[]{-46, 17, -2.4}, new double[]{-40, 20, 2.4}, cGr);
        shipSolid(items, sh, new double[]{-82, 9, -5.5}, new double[]{-64, 12.5, 5.5}, cGr);   // the hangar
        for (double[] m : new double[][]{{24, -4}, {-6, -4.8}, {24, 4}, {-6, 4.8}}) shipSolid(items, sh, new double[]{m[0], 13, m[1] - .9}, new double[]{m[0] + 1.8, 15, m[1] + .9}, 0x8C949A);   // AK-630 mounts
        for (int i = 1; i < items.size(); i++) for (int j = i; j > 0 && items.get(j)[1] > items.get(j - 1)[1]; j--) { double[] sw = items.get(j); items.set(j, items.get(j - 1)); items.set(j - 1, sw); }
        for (double[] it : items) {
            if (it[0] == 0) {
                int n = (int) it[3];
                double[] q = new double[2 * n];
                for (int k = 0; k < n; k++) { double[] s = shipProj(cx, hz, new double[]{it[4 + 3 * k], it[5 + 3 * k], it[6 + 3 * k]}); q[2 * k] = s[0]; q[2 * k + 1] = s[1]; }
                c.fill(q, (int) it[2], 1f);
                c.stroke(q, true, .25, 0x20262A, .45f);
            } else {
                double[] a = shipProj(cx, hz, new double[]{it[5], it[6], it[7]}), b = shipProj(cx, hz, new double[]{it[8], it[9], it[10]});
                double wd = Math.max(.5, 2 * it[2] * SHIP_F / b[2]);
                c.line(a[0], a[1], b[0], b[1], wd, (int) it[3], 1f);
                c.line(a[0], a[1] - wd * .3, b[0], b[1] - wd * .3, Math.max(.3, wd * .2), 0x9AA3A9, .7f);
                if (it[4] == 1) {
                    double rc = wd * .55;
                    c.fill(ThreatCanvas.circle(b[0], b[1], rc, rc), 0x5A6268, 1f);
                    c.stroke(ThreatCanvas.circle(b[0], b[1], rc, rc), true, .3, 0x2A3034, .8f);
                }
            }
        }
        // boot topping, the deck-edge rail, the ensign on the mainmast
        int n = SHIP_HULL.length;
        double[] boot = new double[4 * n], rail = new double[2 * n];
        for (int i = 0; i < n; i++) {
            double[] s0 = SHIP_HULL[i];
            double[] q = shipProj(cx, hz, shipW(s0[0], 1.4, -s0[1], th, sink, roll)), q2 = shipProj(cx, hz, shipW(SHIP_HULL[n - 1 - i][0], 0, -SHIP_HULL[n - 1 - i][1], th, sink, roll)), q3 = shipProj(cx, hz, shipW(s0[0], s0[2] + 1, -s0[1], th, sink, roll));
            boot[2 * i] = q[0]; boot[2 * i + 1] = q[1]; boot[2 * n + 2 * i] = q2[0]; boot[2 * n + 2 * i + 1] = q2[1];
            rail[2 * i] = q3[0]; rail[2 * i + 1] = q3[1];
        }
        c.fill(boot, 0x24292C, 1f);
        c.stroke(rail, false, .3, 0xC4CCD0, .6f);
        double[] fp = shipProj(cx, hz, shipW(-29.5, 40, 0, th, sink, roll));
        double k0 = SHIP_F / SHIP_Z, fl = 7 * k0, wv = Math.sin(t * 6) * .8;
        c.fill(new double[]{fp[0], fp[1], fp[0] + fl, fp[1] + wv, fp[0] + fl, fp[1] + 4.5 * k0 + wv, fp[0], fp[1] + 4.5 * k0}, 0xE8ECEE, 1f);
        c.line(fp[0], fp[1] + .2, fp[0] + fl, fp[1] + 4.5 * k0 + wv, .5, 0x3A6AB0, 1f);
        c.line(fp[0], fp[1] + 4.5 * k0, fp[0] + fl, fp[1] + wv, .5, 0x3A6AB0, 1f);
    }

    /** Contest-won cut-in; returns its bottom edge while shown. */
    private static int wonCut(GuiGraphics g, Font font, double now, int w, float minPx) {
        double t = now - wonAt, D = WON_LEN;
        if (t < 0 || t > D) return 0;
        double cx = w / 2.0, bw = FRONT_W, bh = 92, y = FRONT_Y, mid = y + bh / 2, gnd = -LOST_CAM;
        double open = outCubic(seg(t, 0, .3)), close = ease(seg(t, D - .4, D)), h = bh * open * (1 - close), top = y + (bh - h) / 2;
        if (h < .5) return 0;
        float al = (float) flicker(t, D - .4, D);
        double amp = .12 + 1.4 * Math.exp(-Math.pow((t - 4.15) / .3, 2));   // the jets roaring over
        double shx = amp * (Math.sin(t * 53) + .6 * Math.sin(t * 71 + 1.1)), shy = amp * (Math.sin(t * 61 + .4) + .6 * Math.sin(t * 79 + 2.6));
        g.enableScissor((int) Math.floor(cx - bw / 2), (int) Math.floor(top), (int) Math.ceil(cx + bw / 2), (int) Math.ceil(top + h));
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        double[] sun;
        c.begin();
        c.alpha = al;
        wonCamAt(t);
        try {
            c.push();
            c.translate(cx + shx, mid + shy); c.rotate(-3 + 2 * ease(seg(t, 0, D))); c.translate(-cx, -mid);   // the roll easing off as the camera settles
            // the dawn: the horizon where the far ground meets the sky, the sun on it with its glow and rays
            double hzS = zoneProj(cx, mid, camX, gnd, camZ + 8000)[1];
            sun = zoneProj(cx, mid, camX + 250, gnd + 40 + 380 * ease(seg(t, 0, D)), camZ + 8000);
            c.fill(rect(cx - 260, hzS - 600, 520, 495), WON_SKY[0], .97f);
            vgrad(c, cx - 260, hzS - 110, 520, 110, WON_SKY);
            for (int k = 5; k >= 1; k--) { double r = 8 + k * 9; c.fill(ThreatCanvas.circle(sun[0], sun[1], r, r), 0xFFCF80, .07f); }
            c.fill(ThreatCanvas.circle(sun[0], sun[1], 8.5, 8.5), 0xFFF2C8, 1f);
            for (int k = 0; k < 9; k++) {
                double a = -Math.PI + (k + .5) / 9 * Math.PI, wob = .04 * Math.sin(t * .7 + k);
                c.fill(new double[]{sun[0], sun[1], sun[0] + Math.cos(a - .05 + wob) * 300, sun[1] + Math.sin(a - .05 + wob) * 300, sun[0] + Math.cos(a + .05 + wob) * 300, sun[1] + Math.sin(a + .05 + wob) * 300}, 0xFFD9A0, .06f);
            }
            double[] ridge = new double[2 * 43];
            for (int k = -20; k <= 20; k++) {
                double[] q = zoneProj(cx, mid, camX + k * 120, gnd + 14 + 9 * Math.abs(Math.sin(k * 1.7)) + (Math.floorMod(k, 4) == 1 ? 8 : 0), camZ + 1500);
                ridge[2 * (k + 20)] = q[0]; ridge[2 * (k + 20) + 1] = q[1];
            }
            ridge[82] = cx + 600; ridge[83] = hzS + 2; ridge[84] = cx - 600; ridge[85] = hzS + 2;
            c.fill(ridge, 0x1C1A22, 1f);   // the treeline against it
            vgrad(c, cx - 260, hzS, 520, 120, WON_GROUND);
            c.fill(rect(cx - 260, hzS + 120, 520, 300), WON_GROUND[WON_GROUND.length - 1], 1f);
            c.fill(ThreatCanvas.circle(sun[0], hzS + 3, 140, 4), 0xE09A60, .18f);   // the light lying along the ground
            for (int i = 0; i < 90; i++) {   // the ground's grass, stones and debris: what gives the move its parallax
                double[] q = zoneProj(cx, mid, -40 + (i * 37) % 80 + .5 * Math.sin(i), gnd, -8 + (i * 53) % 100);
                if (q[2] < 1.5) continue;
                double k = ZONE_F / q[2];
                if (i % 5 == 0) c.fill(ThreatCanvas.circle(q[0], q[1], .35 * k, .12 * k), 0x24222A, .9f);   // a stone
                else if (i % 7 == 0) c.line(q[0] - .5 * k, q[1], q[0] + .4 * k, q[1] - .15 * k, Math.max(.4, .08 * k), 0x1C1A20, .9f);   // twisted debris
                else for (int b = -1; b <= 1; b++) c.line(q[0] + b * .08 * k, q[1], q[0] + b * .14 * k + .05 * k * Math.sin(t * 2 + i), q[1] - (.3 + .1 * b * b) * k, Math.max(.3, .03 * k), 0x1E1C22, .8f);   // a grass tuft
            }
            // the wrecks, far to near: black against the dawn, burning, their smoke leaning off on the wind
            double[][] wrecks = WON_WRECKS.clone();
            if (Math.hypot(wrecks[0][0] - camX, wrecks[0][1] - camZ) < Math.hypot(wrecks[1][0] - camX, wrecks[1][1] - camZ)) { double[] sw = wrecks[0]; wrecks[0] = wrecks[1]; wrecks[1] = sw; }
            for (double[] wr : wrecks) {
                double wx = wr[0], wz = wr[1];
                for (int k = 0; k < 9; k++) {
                    double a2 = (t * .22 + k / 9.0) % 1;
                    double[] q = zoneProj(cx, mid, wx - 1 + 9 * a2, gnd + 3 + 22 * a2, wz);
                    double r = (1.2 + 4 * a2) * ZONE_F / q[2];
                    c.fill(ThreatCanvas.circle(q[0], q[1], r, r), k % 2 == 1 ? 0x2A262C : 0x36303A, (float) (.55 * (1 - a2)));
                }
                pac3(c, wx, wz, wr[2], cx, mid, .8);
                double flare = 1 + .7 * Math.exp(-Math.pow((t - wr[3]) / .25, 2));
                for (int k = 0; k < 3; k++) {   // flames licking up off the wreck: a glow, then tongues from red to white-hot, embers
                    double[] fb = zoneProj(cx, mid, wx - 2 + k * 1.6, gnd + 1.4, wz - 1.4);
                    double kq = ZONE_F / fb[2], fw = .7 * kq * flare, fh = (1.6 + .5 * Math.sin(t * 11 + k * 2.3 + wx)) * kq * flare;
                    c.fill(ThreatCanvas.circle(fb[0], fb[1] - fh * .25, fw * 1.7, fh * .7), 0xFF9A40, .16f);
                    int[] fc = {0xC8401A, 0xFF8A2A, 0xFFD27A};
                    double[] fs = {1, .74, .46};
                    for (int j = 0; j < 3; j++) {
                        double sw = Math.sin(t * 9 + k * 1.7) * fw * .45 * fs[j], sw2 = Math.sin(t * 13 + k * 2.9) * fw * .3 * fs[j], w2 = fw * fs[j], h2 = fh * fs[j];
                        c.fill(new double[]{fb[0] - w2, fb[1], fb[0] - w2 * .85, fb[1] - h2 * .3, fb[0] - w2 * .4 + sw2, fb[1] - h2 * .7, fb[0] + sw * 1.3, fb[1] - h2,
                                fb[0] + w2 * .35 + sw, fb[1] - h2 * .66, fb[0] + w2 * .85, fb[1] - h2 * .3, fb[0] + w2, fb[1], fb[0], fb[1] + h2 * .1}, fc[j], .9f);
                    }
                    for (int e = 0; e < 3; e++) {
                        double a3 = (t * .9 + e / 3.0 + k * .2) % 1, re = Math.max(.3, .08 * kq);
                        c.fill(ThreatCanvas.circle(fb[0] + Math.sin(e * 3 + t * 2) * fw * 1.5, fb[1] - fh * (.8 + 2.4 * a3), re, re), 0xFFC060, (float) (.8 * (1 - a3)));
                    }
                }
            }
            // the flagpole and the flag going up it
            double[] pf = zoneProj(cx, mid, WON_POLE[0], gnd, WON_POLE[1]), ptop = zoneProj(cx, mid, WON_POLE[0], gnd + WON_POLE[2], WON_POLE[1]);
            double pw = Math.max(.6, .1 * ZONE_F / pf[2]);
            c.line(pf[0], pf[1], ptop[0], ptop[1], pw, 0x0E1012, 1f);
            c.fill(ThreatCanvas.circle(ptop[0], ptop[1], pw, pw), 0xE0A050, .9f);
            wonFlag(c, ease(seg(t, WON_RAISE[0], WON_RAISE[1])), t, cx, mid);
            // our jets: in from behind the camera, over, pulling up and away into the sunrise
            double pu = seg(t, WON_PASS[0], WON_PASS[1]);
            if (pu > 0 && pu < 1) {
                double[] jp = wonJetAt(pu), fw = {jp[3], jp[4], jp[5]};
                double hor = Math.max(1e-6, Math.hypot(fw[0], fw[2])), roll = .25 * Math.sin(pu * 3);
                double[] sd = {fw[2] / hor, 0, -fw[0] / hor}, u0 = {-fw[0] * fw[1] / hor, hor, -fw[2] * fw[1] / hor};
                double[] up = {u0[0] * Math.cos(roll) + sd[0] * Math.sin(roll), u0[1] * Math.cos(roll), u0[2] * Math.cos(roll) + sd[2] * Math.sin(roll)};
                double[] sv = {fw[1] * up[2] - fw[2] * up[1], fw[2] * up[0] - fw[0] * up[2], fw[0] * up[1] - fw[1] * up[0]};
                double[][] jets = new double[3][];
                double[][] off = {{0, 0, 0}, {-16, 13, -2}, {-16, -13, -2}};
                for (int i = 0; i < 3; i++) for (int d = 0; d < 3; d++) {
                    if (jets[i] == null) jets[i] = new double[3];
                    jets[i][d] = jp[d] + fw[d] * off[i][0] + sv[d] * off[i][1] + up[d] * off[i][2];
                }
                for (int i = 1; i < 3; i++) for (int j = i; j > 0 && zoneProj(cx, mid, jets[j])[2] > zoneProj(cx, mid, jets[j - 1])[2]; j--) { double[] sw = jets[j]; jets[j] = jets[j - 1]; jets[j - 1] = sw; }
                for (double[] jt : jets) {
                    double ahead = (jt[2] - camZ) * Math.cos(camYaw) + (jt[0] - camX) * Math.sin(camYaw);
                    if (zoneProj(cx, mid, jt)[2] > 3 && ahead > 3) wonJet(c, jt, fw, up, t, cx, mid);
                }
            }
            c.pop();
        } finally {
            camOn = false;
        }
        c.fill(ThreatCanvas.circle(sun[0] + shx, sun[1] + shy, 150, 1.2), 0xFFD090, .25f);   // the sun's streak across the lens
        c.fill(ThreatCanvas.circle(sun[0] + shx, sun[1] + shy, 60, .6), 0xFFF0D0, .35f);
        c.end();
        int pct = (int) Math.round(70 + 30 * ease(seg(t, .8, WON_RAISE[1])));
        if (t > .3) text(g, font, decode("SITE 03", t - .3, .3), cx - 188 + shx, y + 12 + shy, 6, W, al, 0, 1.2);
        if (t > .5) text(g, font, decode("CONTROL " + pct + "%", t - .5, .3), cx - 188 + shx, y + 20 + shy, 6, AMB, al, 0, 1.2);
        if (t > .7) text(g, font, decode("ENEMY AD  DOWN", t - .7, .3), cx + 122 + shx, y + 70 + shy, 6, W2, al, 0, 1.2);
        if (t > WON_RAISE[1]) text(g, font, decode("SITE CAPTURED", t - WON_RAISE[1], .3), cx + 122 + shx, y + 78 + shy, 6, AMB, al, 0, 1.2);
        if (t > WON_RAISE[1] + .4)   // this player's share of the tickets, counting up
            if (wonReward > 0) text(g, font, decode("REWARD  +" + Math.round(wonReward * ease(seg(t, WON_RAISE[1] + .4, WON_RAISE[1] + 1.6))), t - WON_RAISE[1] - .4, .3), cx + 122 + shx, y + 86 + shy, 6, AMB, al, 0, 1.2);
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, open * (1 - close), "CONTEST WON · SITE CAPTURED", "争夺胜利 · 据点已占领", AMB);
        return (int) Math.ceil(y + bh);
    }

    /** Puts the moving camera where it is at t on the contest-won move (a Bezier through WON_CAM, eased; a tilt up after the jets) and turns it on. */
    private static void wonCamAt(double t) {
        double u = ease(seg(t, 0, WON_LEN)), v = 1 - u;
        double[] b = {v * v * v, 3 * v * v * u, 3 * v * u * u, u * u * u}, q = new double[5];
        for (int k = 0; k < 5; k++) for (int i = 0; i < 4; i++) q[k] += b[i] * WON_CAM[i][k];
        q[4] += 4 * Math.exp(-Math.pow((t - 4.35) / .5, 2));   // tilting up after the jets as they go over
        camX = q[0]; camY = q[1]; camZ = q[2]; camYaw = Math.toRadians(q[3]); camPitch = Math.toRadians(q[4]); camOn = true;
    }

    /** The lead jet at u of its pass: {x, y, z, heading x, y, z} (a Bezier through WON_JET). */
    private static double[] wonJetAt(double u) {
        double v = 1 - u;
        double[] b = {v * v * v, 3 * v * v * u, 3 * v * u * u, u * u * u}, d = {-3 * v * v, 3 * v * v - 6 * u * v, 6 * u * v - 3 * u * u, 3 * u * u}, o = new double[6];
        for (int k = 0; k < 3; k++) for (int i = 0; i < 4; i++) { o[k] += b[i] * WON_JET[i][k]; o[3 + k] += d[i] * WON_JET[i][k]; }
        double l = Math.max(1e-6, Math.sqrt(o[3] * o[3] + o[4] * o[4] + o[5] * o[5]));
        o[3] /= l; o[4] /= l; o[5] /= l;
        return o;
    }

    /** A point of the fighter at p (forward f, up up, side f x up) given in its own frame (a along the nose, b to the side, c up), projected. */
    private static double[] jetPt(double[] p, double[] f, double[] up, double[] sd, double a, double b, double cc, double cx, double cy) {
        return zoneProj(cx, cy, p[0] + f[0] * a + sd[0] * b + up[0] * cc, p[1] + f[1] * a + sd[1] * b + up[1] * cc, p[2] + f[2] * a + sd[2] * b + up[2] * cc);
    }

    private static double[] jetFlat(double[] p, double[] f, double[] up, double[] sd, double[][] local, double cx, double cy) {
        double[] o = new double[2 * local.length];
        for (int k = 0; k < local.length; k++) { double[] q = jetPt(p, f, up, sd, local[k][0], local[k][1], local[k][2], cx, cy); o[2 * k] = q[0]; o[2 * k + 1] = q[1]; }
        return o;
    }

    private static double[] jetRing(double[] p, double[] f, double[] up, double[] sd, double a, double rb, double rc, double cc, double cx, double cy) {
        double[] o = new double[24];
        for (int k = 0; k < 12; k++) {
            double q = k / 12.0 * Math.PI * 2;
            double[] s = jetPt(p, f, up, sd, a, rb * Math.cos(q), cc + rc * Math.sin(q), cx, cy);
            o[2 * k] = s[0]; o[2 * k + 1] = s[1];
        }
        return o;
    }

    /**
     * One of our fighters at p flying along f in true perspective, for the moving camera: the far fin, wings and
     * stabilators, the fuselage in rings with its intakes, the canopy, the near fin, the sunrise on its upper edges, two
     * afterburners with their glow and flickering plumes.
     */
    private static void wonJet(ThreatCanvas c, double[] p, double[] f, double[] up, double t, double cx, double cy) {
        double[] sd = {f[1] * up[2] - f[2] * up[1], f[2] * up[0] - f[0] * up[2], f[0] * up[1] - f[1] * up[0]};
        double kz = ZONE_F / jetPt(p, f, up, sd, 0, 0, 0, cx, cy)[2];
        double finFar = jetPt(p, f, up, sd, -8, 1.1, 2, cx, cy)[2] > jetPt(p, f, up, sd, -8, -1.1, 2, cx, cy)[2] ? 1.1 : -1.1;
        List<double[]> parts = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        parts.add(jetFlat(p, f, up, sd, new double[][]{{-5.5, finFar, .6}, {-8.8, finFar * 1.15, 3.6}, {-9.8, finFar * 1.15, 3.6}, {-9, finFar, .6}}, cx, cy)); cols.add(0x2E333A);
        for (int sb = -1; sb <= 1; sb += 2) {   // wings and stabilators
            parts.add(jetFlat(p, f, up, sd, new double[][]{{2, sb, 0}, {-4.5, 6.5 * sb, 0}, {-6.5, 6.5 * sb, 0}, {-5.5, sb, 0}}, cx, cy)); cols.add(0x353A42);
            parts.add(jetFlat(p, f, up, sd, new double[][]{{-6.5, sb, 0}, {-9.5, 3.3 * sb, 0}, {-10, 3.3 * sb, 0}, {-9.2, sb, 0}}, cx, cy)); cols.add(0x353A42);
        }
        for (int i = 0; i <= 18; i++) {   // the fuselage, its intakes
            double a = 9 - 18.4 * i / 18, nose = Math.sqrt(Math.max(.04, 1 - Math.pow((a - 6) / 3.2, 2)));
            double rb = a > 6 ? .7 * nose : a > 2 ? .8 : a > -3 ? 1.45 : a > -7 ? 1.25 : 1.1 - .1 * (-7 - a), rc = a > 6 ? .55 * nose : .75;
            parts.add(jetRing(p, f, up, sd, a, rb, rc, 0, cx, cy)); cols.add(0x3A3F48);
        }
        for (int i = 0; i <= 4; i++) { parts.add(jetRing(p, f, up, sd, 6 - i * .8, .38, .32, .62, cx, cy)); cols.add(0x1A2230); }   // the canopy
        parts.add(jetFlat(p, f, up, sd, new double[][]{{-5.5, -finFar, .6}, {-8.8, -finFar * 1.15, 3.6}, {-9.8, -finFar * 1.15, 3.6}, {-9, -finFar, .6}}, cx, cy)); cols.add(0x2E333A);
        c.push(); c.translate(0, -.5);
        for (double[] pp : parts) c.fill(pp, 0xFFCF90, .3f);   // the sunrise on its upper edges
        c.pop();
        for (int i = 0; i < parts.size(); i++) c.fill(parts.get(i), cols.get(i), 1f);
        for (double sb : new double[]{-.55, .55}) {   // the afterburners: nozzle glow and a flickering plume
            double[] n = jetPt(p, f, up, sd, -9.3, sb, 0, cx, cy), e = jetPt(p, f, up, sd, -9.3 - (4 + 1.5 * Math.sin(t * 41 + sb)), sb, 0, cx, cy);
            double r = Math.max(.6, .42 * kz), rg = r * 2.2;
            c.fill(ThreatCanvas.circle(n[0], n[1], rg, rg), 0xFF9A40, .25f);
            c.line(n[0], n[1], e[0], e[1], Math.max(.6, r * 1.2), 0xFFB050, .7f);
            c.line(n[0], n[1], e[0] + (n[0] - e[0]) * .4, e[1] + (n[1] - e[1]) * .4, Math.max(.4, r * .6), 0xFFF0C0, .9f);
            c.fill(ThreatCanvas.circle(n[0], n[1], r, r), 0xFFF6DC, 1f);
        }
    }

    /** The flag hoisted to up (0..1) up the pole, flying in true perspective: the cloth, its amber band and star, the halyard. */
    private static void wonFlag(ThreatCanvas c, double up, double t, double cx, double cy) {
        double px = WON_POLE[0], pz = WON_POLE[1], gnd = -LOST_CAM, top = gnd + 1 + 4.6 * up, wind = .25 + .75 * up, len = 1.6, hh = 1.05;
        double[][] tp = new double[9][], bt = new double[9][];
        for (int i = 0; i <= 8; i++) {
            double u = i / 8.0, wv = Math.sin(u * 5 - t * 7) * u * .18 * wind, sag = (1 - wind) * u * u * .8, x = px + u * len * (.75 + .25 * wind), z = pz + Math.sin(u * 4 - t * 6) * u * .25 * wind;
            tp[i] = zoneProj(cx, cy, x, top - wv - sag, z);
            bt[i] = zoneProj(cx, cy, x, top - hh - wv * 1.1 - sag, z);
        }
        double[] cloth = new double[36], band = new double[36];
        for (int i = 0; i <= 8; i++) {
            cloth[2 * i] = tp[i][0]; cloth[2 * i + 1] = tp[i][1];
            cloth[34 - 2 * i] = bt[i][0]; cloth[35 - 2 * i] = bt[i][1];
            band[2 * i] = tp[i][0]; band[2 * i + 1] = tp[i][1] + (bt[i][1] - tp[i][1]) * .78;
            band[34 - 2 * i] = bt[i][0]; band[35 - 2 * i] = bt[i][1];
        }
        c.fill(cloth, 0x34422E, 1f);
        c.fill(band, 0xD89A3A, 1f);   // the amber band along its foot
        double k = ZONE_F / tp[4][2];
        c.fill(star(tp[4][0], (tp[4][1] + bt[4][1]) / 2 - .06 * hh * k, .26 * hh * k), 0xE8B04A, 1f);
        c.stroke(cloth, true, .3, 0x1A2018, .6f);
        double[] h1 = zoneProj(cx, cy, px + .05, top - hh, pz), h2 = zoneProj(cx, cy, px + .05, gnd + .8, pz);
        c.line(h1[0], h1[1], h2[0], h2[1], .25, 0xC8C0A8, .7f);   // the halyard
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
    static void vgrad(ThreatCanvas c, double x, double y, double w, double h, int[] pal) {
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
    static void fireball(ThreatCanvas c, double x, double y, double sz, double a, double seed) {
        double k = outCubic(Math.min(1, a / .35)), lift = sz * (.5 * k + .5 * a);
        for (int j = 0; j < 6; j++) {
            double ang = seed + j * 2.4, rr = sz * (.35 + .25 * Math.abs(Math.sin(seed * 1.3 + j))) * (.5 + .9 * k);
            c.fill(ThreatCanvas.circle(x + Math.cos(ang) * sz * .55 * k, y - lift - Math.abs(Math.sin(ang)) * sz * .7 * k, rr, rr), mix(0xFFB347, 0x8A2A0C, a / .8), (float) (.9 * (1 - a / .8)));
        }
        double cr = sz * .5 * (1 - a / .8) * (.6 + .4 * k);
        c.fill(ThreatCanvas.circle(x, y - lift, cr, cr), 0xFFF1B8, (float) (.9 * (1 - a / .8)));
    }

    /** Sky gradient across the cut-in band, fading at both ends. */
    static void skyBand(ThreatCanvas c, double cx, double bw, double y, double bh, int[] pal, float al) {
        int cols = 64, rows = 12;
        for (int i = 0; i < cols; i++) {
            double fa = Math.min(1, (1 - Math.abs((i + .5) / cols * 2 - 1)) * 2.2);
            for (int r = 0; r < rows; r++) c.fill(rect(cx - bw / 2 + bw * i / cols, y + bh * r / rows, bw / cols, bh / rows), sky(pal, (r + .5) / rows), (float) (.97 * fa * al));
        }
    }

    /** Scanlines, the two texts (scissored to the band, steady while the scene shakes), band edges and red ticks. */
    static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh,
                                 double top, double h, float al, double edge, String sub, String title) {
        cutTitle(g, font, c, t, cx, bw, y, bh, top, h, al, edge, sub, title, HOS);
    }

    /** The same, with the small line and the ticks in an accent colour (red for the enemy's moves, amber for ours). */
    static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh,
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
    static void puff(ThreatCanvas c, double x, double y, double r, int col, float al, double seed) {
        for (int i = 0; i < 6; i++) {
            double ox = (i - 2.5) * r * .42 + Math.sin(seed * 7 + i * 2.1) * r * .15, oy = -Math.abs(Math.sin(seed * 3 + i * 1.3)) * r * .35;
            double rr = r * (.45 + .25 * Math.abs(Math.sin(seed + i)));
            c.fill(ThreatCanvas.circle(x + ox, y + oy, rr, rr), col, al);
        }
    }

    /** One hill layer across the band, shifted by the camera pan times depth d. */

    static int sky(int[] pal, double v) {
        double p = v * (pal.length - 1);
        int i = Math.min(pal.length - 2, (int) p);
        return mix(pal[i], pal[i + 1], p - i);
    }

    static int mix(int a, int b, double k) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
        return (r << 16) | (g << 8) | bl;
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
        for (Iterator<ContestIncoming> it = INCOMING.iterator(); it.hasNext(); ) if (now >= it.next().until + .3) it.remove();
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
        int n = 48;   // 16 strips showed as vertical stripes over a bright sky
        for (int i = 0; i < n; i++) {
            double u = (i + .5) / n, a = toRight ? u : 1 - Math.abs(u * 2 - 1);
            c.fill(rect(x0 + (x1 - x0) * i / n, y0, (x1 - x0) / n + .01, y1 - y0), SHADE, (float) (max * a));
        }
    }

    /* ---------------- helpers ---------------- */

    static double outCubic(double x) { return 1 - Math.pow(1 - x, 3); }
    static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    /** Hard on/off at 25 Hz between a and b, 1 elsewhere (no fades). */
    static double flicker(double t, double a, double b) { return t > a && t < b && ((int) Math.floor(t * 25)) % 2 == 1 ? .15 : 1; }
    static double[] rect(double x, double y, double w, double h) { return new double[]{x, y, x + w, y, x + w, y + h, x, y + h}; }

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
    static String decode(String s, double t, double dur) {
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
        if (s == clockSec && clockText != null) return clockText;   // drawn every frame; the text changes once a second
        clockSec = s;
        return clockText = String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }
    private static long clockSec = -1;
    private static String clockText;

    /** Width at a preview pixel size (8 = Minecraft's own), with extra tracking between characters. */
    static double width(Font font, String s, double size, double track) {
        return font.width(s) * fontScale(size) + track * Math.max(0, s.length() - 1);
    }

    /**
     * The font's scale for a preview pixel size, snapped so each font pixel covers a whole number of screen pixels (user 10-24:
     * the wave clock at 13 px was 1.625x the font, 4.875 screen pixels a font pixel at GUI scale 3, its strokes uneven and soft).
     */
    static float fontScale(double size) {
        double gs = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        return (float) (Math.max(1, Math.round(size / 8.0 * gs)) / gs);
    }

    /** Text at a preview pixel size; align 0 left, 1 centre, 2 right; track adds px between characters. */
    static void text(GuiGraphics g, Font font, String s, double x, double y, double size, int rgb, float al, int align, double track) {
        int a = (int) (Math.min(1, al) * 255);
        if (a < 8 || s.isEmpty()) return;   // the font turns alpha < 4 opaque
        float sc = fontScale(size);
        double wpx = width(font, s, size, track), cx = x + (align == 1 ? -wpx / 2 : align == 2 ? -wpx : 0);
        int color = (a << 24) | rgb;
        if (track == 0) { draw(g, font, s, cx, y, sc, color); return; }
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            draw(g, font, ch, cx, y, sc, color);
            cx += font.width(ch) * sc + track;
        }
    }

    static void draw(GuiGraphics g, Font font, String s, double x, double y, float sc, int color) {
        g.pose().pushPose();
        double gs = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        g.pose().translate((float) (Math.round(x * gs) / gs), (float) (Math.round(y * gs) / gs), 0);   // on the screen pixel grid too
        g.pose().scale(sc, sc, 1);
        g.drawString(font, s, 0, 0, color, true);
        g.pose().popPose();
    }
}
