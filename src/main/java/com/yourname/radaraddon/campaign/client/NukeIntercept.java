package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client state of the stronghold's nuke-intercept side mission (CZ-1, user 10-25 "拦截敌方核弹机 ... 专门画动画和UI ... 核弹防空警报"),
 * from the campaign snapshot's site "nk" (CampaignSiegeView): the mission state (NukeMission codes), the bomber, the bomb's impact
 * countdown, the rebuild countdown after a detonation. It starts the cut-ins (NukeInterceptCut: the opening when the mission starts,
 * the win when it is won, the failure when the bomb goes off), the siren towers round the node (NukeSirenSound) and the fall clock
 * (tick / tock each second, every half second in the last HALF_TICK s: user 10-25 "时钟的滴答滴答或者节拍器", "剩下10秒就变成半秒一次").
 * NukeInterceptHud draws from here. /nukehud demo | win | fail | stop plays it on this client alone. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class NukeIntercept {
    /** NukeMission states (server codes). */
    public static final int NONE = 0, INBOUND = 1, RUNIN = 2, TOSS = 3, AWAY = 4, DONE = 5, FAILED = 6;
    /** The fall clock ticks every half second from here on (s left). */
    static final double HALF_TICK = 10;
    /** Bomb flight time (NukeMission.TOF) for the dial when the snapshot has none. */
    static final double TOF = 22;

    /** The followed site's mission: state, site id and centre, whether it was won. */
    static int state, site;
    static boolean won;
    static double siteX, siteY, siteZ;
    /** The bomber: in the air, where (interpolated between snapshots), its velocity estimate, distance to the node, height over it, ETA (s). */
    static boolean up;
    static double bx, by, bz, vx, vy, vz, dist, agl;
    static int eta = -1;
    /** Impact / rebuild countdowns (s) at {@link #at} (wall seconds, ContestHud.now). */
    static double impact = -1, rebuild = -1, at = -99, missionT;
    /** Wall time the current state began (the HUD's phase banners, the dial pop). */
    static double stateAt = -99;
    /** Cut-in starts (wall seconds): opening, win, failure. */
    static double openAt = -99, winAt = -99, failAt = -99;
    private static double lastSnap = -99;
    /** The fall clock: last countdown slot played, ticks so far, the last tick's wall time (the dial pulse). */
    private static int tickKey = Integer.MIN_VALUE, ticks;
    static double tickAt = -99;

    private NukeIntercept() {}

    static boolean active() { return state >= INBOUND && state <= AWAY; }

    /** Seconds to impact now (AWAY), or -1. */
    static double impactLeft() { return state == AWAY && impact >= 0 ? Math.max(0, impact - (ContestHud.now() - at)) : -1; }

    /** Seconds to the node's rebuild now (FAILED), or -1. */
    static double rebuildLeft() { return state == FAILED && rebuild >= 0 ? Math.max(0, rebuild - (ContestHud.now() - at)) : -1; }

    /** The bomber's position now, run on from the last snapshot at its velocity (at most 2 s). */
    static double[] bomberNow() {
        double dt = Math.min(2, Math.max(0, ContestHud.now() - at));
        return new double[]{bx + vx * dt, by + vy * dt, bz + vz * dt};
    }

    /** The mission panel is up: ContestHud and CampaignFrontHud leave the top centre to it. */
    public static boolean showing() {
        double now = ContestHud.now();
        return active() || state == FAILED || now - winAt < NukeInterceptCut.WIN_D || now - openAt < NukeInterceptCut.OPEN_D;
    }

    /** A site row in a new snapshot against the one before (CampaignFrontHud.onSnapshot): cut-ins and the siren on the transitions. */
    static void onSite(CompoundTag was, CompoundTag s, boolean hud) {
        if (demo >= 0) return;
        int ws = was != null && was.contains("nk") ? was.getCompound("nk").getInt("s") : NONE;
        int ns = s.contains("nk") ? s.getCompound("nk").getInt("s") : NONE;
        if (ws == ns || !hud) return;
        site = s.getInt("id");   // follow() runs after this, in the same snapshot: the siren needs the node now
        siteX = s.getDouble("x");
        siteZ = s.getDouble("z");
        siteY = groundY(siteX, siteZ);
        enter(ws, ns, s.contains("nk") && s.getCompound("nk").getBoolean("won"));
    }

    /** The site the HUD follows now (CampaignFrontHud.contestSync), or null: the live numbers. */
    static void follow(CompoundTag s) {
        if (demo >= 0) return;
        if (s == null || !s.contains("nk")) {
            if (state != NONE) { if (state != DONE) NukeSirenSound.stopAll(); state = NONE; }   // after a win the wind-down plays out
            return;
        }
        CompoundTag nk = s.getCompound("nk");
        int ns = nk.getInt("s");
        if (state == NONE && ns != NONE) stateAt = ContestHud.now();   // joined mid-mission (login, flew in): no cut-in, the HUD and the siren only
        site = s.getInt("id");
        siteX = s.getDouble("x");
        siteZ = s.getDouble("z");
        siteY = groundY(siteX, siteZ);
        if (state == NONE && active(ns)) NukeSirenSound.start(siteX, siteY, siteZ, site, 0);
        state = ns;
        won = nk.getBoolean("won");
        missionT = nk.getLong("t") / 20.0;
        double now = ContestHud.now();
        up = nk.getBoolean("up");
        if (up) {
            double x = nk.getDouble("px"), y = nk.getDouble("py"), z = nk.getDouble("pz");
            double dt = now - lastSnap;
            if (dt > .05 && dt < 3) { vx = (x - bx) / dt; vy = (y - by) / dt; vz = (z - bz) / dt; } else vx = vy = vz = 0;
            bx = x; by = y; bz = z;
            dist = nk.getDouble("d");
            agl = nk.getDouble("agl");
            eta = nk.getInt("eta");
        }
        lastSnap = now;
        long imp = nk.getLong("impact");
        impact = imp >= 0 ? imp / 20.0 : -1;
        long rep = s.getLong("repairLeft");
        rebuild = rep >= 0 ? rep / 20.0 : -1;
        at = now;
    }

    private static boolean active(int s) { return s >= INBOUND && s <= AWAY; }

    /** A state change: the opening and the siren on the start, the win (and the siren's wind-down), the failure (the siren cut off). */
    static void enter(int from, int to, boolean wonIt) {
        double now = ContestHud.now();
        state = to;
        won = wonIt;
        stateAt = now;
        if (from == NONE && active(to)) {
            openAt = now;
            NukeSirenSound.start(siteX, siteY, siteZ, site, 0);
        } else if (to == DONE) {
            if (wonIt) winAt = now;
            NukeSirenSound.end();
        } else if (to == FAILED) {
            failAt = now;
            NukeSirenSound.stopAll();
        } else if (to == AWAY) {
            tickKey = Integer.MIN_VALUE;
            ticks = 0;
        }
        if (to == NONE) NukeSirenSound.stopAll();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { if (state != NONE || demo >= 0) clear(); return; }
        if (demo >= 0) demoStep();
        NukeSirenSound.schedule();
        // the fall clock: the countdown's slot changes once a second, twice a second in the last HALF_TICK s
        double left = impactLeft();
        if (left < 0) { tickKey = Integer.MIN_VALUE; return; }
        int key = left > HALF_TICK ? (int) Math.ceil(left) : 1000 + (int) Math.ceil(left * 2);
        if (tickKey != Integer.MIN_VALUE && key != tickKey && left > 0) {
            ticks++;
            tickAt = ContestHud.now();
            boolean urgent = left <= HALF_TICK;
            mc.getSoundManager().play(SimpleSoundInstance.forUI((ticks % 2 == 1 ? ModSounds.NUKE_FALL_TICK : ModSounds.NUKE_FALL_TOCK).get(), urgent ? 1.12f : 1f, urgent ? .9f : .6f));
        }
        tickKey = key;
    }

    /** Loaded ground height at x, z (MOTION_BLOCKING), else the player's own height. */
    static double groundY(double x, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 64;
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        if (mc.level.getChunkSource().hasChunk(ix >> 4, iz >> 4)) return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
        return mc.player != null ? mc.player.getY() : 64;
    }

    /** Logout: everything off. */
    public static void clear() {
        NukeSirenSound.stopAll();
        state = NONE;
        site = 0;
        up = false;
        impact = rebuild = -1;
        openAt = winAt = failAt = stateAt = -99;
        tickKey = Integer.MIN_VALUE;
        demo = -1;
    }

    /* ---------------- /nukehud: the whole mission on this client alone ---------------- */

    /** Demo start (wall s) or -1; its ending: 0 the bomb goes off, 1 shot down before the toss. */
    private static double demo = -1;
    private static int demoEnd;
    /** Demo timeline (s): run-in, pull-up, bomb away; the kill (win ending) or the detonation (AWAY + TOF). */
    private static final double D_RUNIN = 12, D_TOSS = 27, D_AWAY = 29.2, D_KILL = 20;

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("nukehud")
                .then(Commands.literal("demo").executes(ctx -> demo(0)))
                .then(Commands.literal("fail").executes(ctx -> demo(0)))
                .then(Commands.literal("win").executes(ctx -> demo(1)))
                .then(Commands.literal("stop").executes(ctx -> {
                    clear();
                    ctx.getSource().sendSuccess(() -> Component.literal("核弹机拦截 HUD 演示已停止"), false);
                    return 1;
                })));
    }

    private static int demo(int end) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        clear();
        demo = ContestHud.now();
        demoEnd = end;
        site = 3;
        siteX = mc.player.getX();
        siteZ = mc.player.getZ();
        siteY = groundY(siteX, siteZ);
        double a = Math.toRadians(38);
        bx = siteX + Math.sin(a) * 6000;
        bz = siteZ - Math.cos(a) * 6000;
        by = siteY + 220;
        up = true;
        at = demo;
        enter(NONE, INBOUND, false);
        mc.gui.getChat().addMessage(Component.literal("§6[战役] 核弹机拦截 HUD 演示（只在本机播放，" + (end == 0 ? "核爆结局" : "击落结局") + "；/nukehud stop 停止）"));
        return 1;
    }

    /** One client tick of the demo: the bomber flies the GA-7 profile at the player's position; the states as the server would send them. */
    private static void demoStep() {
        double t = ContestHud.now() - demo, now = ContestHud.now();
        if (state == FAILED || state == DONE) {
            if (state == FAILED && rebuild >= 0) {
                if (t > D_AWAY + TOF + 14) clear();
            } else if (t > (demoEnd == 1 ? D_KILL : D_AWAY) + 8) clear();
            return;
        }
        if (now - openAt < NukeInterceptCut.OPEN_D) { at = now; return; }   // the server holds nothing for the cut-in; the demo waits so it is seen
        double t2 = t - NukeInterceptCut.OPEN_D;
        // inbound time-lapsed (6 km to the 1.5 km run-in in D_RUNIN s, the preview's WARP), then the run-in at 100 m/s
        double speed = t2 < D_RUNIN ? 4500 / D_RUNIN : 100;
        dist = t2 < D_RUNIN ? 6000 - speed * t2 : Math.max(0, 1500 - 100 * (t2 - D_RUNIN));
        double a = Math.toRadians(38), hx = -Math.sin(a), hz = Math.cos(a);   // the bomber's heading: from the bearing it came in on, at the node
        vx = hx * speed; vz = hz * speed; vy = 0;
        bx = siteX - hx * dist; bz = siteZ - hz * dist; by = siteY + (t2 < D_RUNIN ? 220 : 100);
        agl = by - siteY;
        eta = (int) Math.round(dist / Math.max(1, speed));
        missionT = t;
        at = now;
        int want = t2 < D_RUNIN ? INBOUND : t2 < D_TOSS ? RUNIN : t2 < D_AWAY ? TOSS : AWAY;
        if (demoEnd == 1 && t2 >= D_KILL) { up = false; enter(state, DONE, true); return; }
        if (want != state) {
            enter(state, want, false);
            if (want == AWAY) impact = TOF;
        }
        if (state == AWAY) {
            impact = Math.max(0, TOF - (t2 - D_AWAY));
            at = now;
            if (impact <= 0) { up = false; enter(AWAY, FAILED, false); rebuild = 900; at = now; }
        }
    }
}
