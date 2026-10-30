package com.yourname.radaraddon.client.lesson;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 播放头：时间轴、显隐、镜头、粒子、控制台、假鼠标。 */
public final class LessonPlayer {
    public final LessonSpec spec;
    public int tick;
    public boolean paused;
    public boolean done;
    public float yaw;
    public float pitch;
    public float zoom;
    public float wantYaw;
    public float wantPitch;
    public float wantZoom;
    public String text = "";
    public int outline = -1;
    public int outlineUntil;
    public boolean masterArm;
    public boolean missileLoaded;
    public boolean fired;
    public boolean strikeHit;
    public float strikeProg;
    public final boolean[] shown;
    public final List<LessonSpark> sparks = new ArrayList<>();
    public final List<LessonActor> actors;
    public final List<LessonContact> contacts = new ArrayList<>();
    public final LessonCursor cursor = new LessonCursor();
    public String gui = "";
    public String band = "L";
    public String mode = "SCAN";
    public boolean powered;
    public boolean scanning;
    public boolean locked;
    public int selected = -1;
    public float sweepDeg;
    public float guiZoom = 1f;
    public float wantGuiZoom = 1f;
    public float guiPanX = 0.5f;
    public float guiPanY = 0.5f;
    public float wantGuiPanX = 0.5f;
    public float wantGuiPanY = 0.5f;
    public float consoleFrac = 0.40f;
    public float wantConsoleFrac = 0.40f;
    public boolean antPage;
    public boolean feedOk;
    public int rangeM = 2000;
    public int aperture = 9;
    public int iffCode;
    public boolean iffBound;
    public boolean dlActive;
    public String dlCallsign = "BRAVO";
    public float dishYaw;
    public float spinX;
    public float spinY;
    public float spinZ;
    public boolean hasSpin;
    public boolean dishBound;
    public boolean antShare;
    public boolean antRemoteRf;
    public boolean fttActive;
    public boolean userZoom;
    public boolean userLook;
    public int vlsFuelPct;
    public boolean vlsFueling;
    public boolean gpsDesignated;
    public boolean gpsManual;
    public boolean gpsActive;
    public int vlsSalvo;
    /** GAL-2 新课的画家状态：cue 里写 {@code 键=值}，多条用 {@code ;} 隔开。 */
    public final Map<String, String> vals = new HashMap<>();
    private int cueIndex;
    private int scanPhase;

    public LessonPlayer(LessonSpec spec) {
        this.spec = spec;
        this.shown = new boolean[spec.cells.size()];
        this.actors = spec.actors;
        this.yaw = spec.yaw;
        this.pitch = spec.pitch;
        this.zoom = spec.zoom;
        this.wantYaw = spec.yaw;
        this.wantPitch = spec.pitch;
        this.wantZoom = spec.zoom;
        this.spinX = spec.spinX;
        this.spinY = spec.spinY;
        this.spinZ = spec.spinZ;
        this.hasSpin = spec.hasSpin;
        for (LessonActor a : actors) {
            if (a == null || a.id.isBlank() || "shot".equals(a.id) || a.own()) continue;
            contacts.add(new LessonContact(a.id, a.air() ? "AIR" : "SURF", a.label, a.friendKind()));
        }
        rewind();
    }

    public void rewind() {
        tick = 0;
        done = false;
        paused = false;
        cueIndex = 0;
        outline = -1;
        outlineUntil = 0;
        masterArm = false;
        missileLoaded = false;
        fired = false;
        strikeHit = false;
        strikeProg = 0f;
        sparks.clear();
        java.util.Arrays.fill(shown, false);
        yaw = spec.yaw;
        pitch = spec.pitch;
        wantYaw = spec.yaw;
        wantPitch = spec.pitch;
        wantZoom = spec.zoom;
        zoom = spec.zoom;
        text = spec.title;
        gui = "";
        band = "L";
        mode = "SCAN";
        powered = false;
        scanning = false;
        locked = false;
        selected = -1;
        sweepDeg = 0f;
        guiZoom = 1f;
        wantGuiZoom = 1f;
        guiPanX = 0.5f;
        guiPanY = 0.5f;
        wantGuiPanX = 0.5f;
        wantGuiPanY = 0.5f;
        consoleFrac = 0.40f;
        wantConsoleFrac = 0.40f;
        antPage = false;
        feedOk = false;
        rangeM = 2000;
        aperture = 9;
        iffCode = 0;
        iffBound = false;
        dlActive = false;
        dishBound = false;
        antShare = false;
        antRemoteRf = false;
        fttActive = false;
        userZoom = false;
        userLook = false;
        vlsFuelPct = 0;
        vlsFueling = false;
        gpsDesignated = false;
        gpsManual = false;
        gpsActive = false;
        vlsSalvo = 0;
        vals.clear();
        dishYaw = 0f;
        cursor.rewind();
        for (LessonActor a : actors) a.reset();
        for (LessonContact c : contacts) {
            c.acquired = false;
            c.locked = false;
            c.iffFriend = false;
            c.glow = 0f;
            c.brg = 0f;
            c.rng = 0f;
        }
        applyDue(0);
    }

    public void tick() {
        if (paused || spec.cells.isEmpty()) return;
        if (tick >= spec.lastTick()) {
            done = true;
            stepSparks();
            cursor.tick();
            return;
        }
        tick++;
        applyDue(tick);
        if (!userLook) {
            yaw += (wantYaw - yaw) * 0.035f;
            pitch += (wantPitch - pitch) * 0.035f;
        }
        if (!userZoom) {
            zoom += (wantZoom - zoom) * 0.04f;
        }
        guiZoom += (wantGuiZoom - guiZoom) * 0.045f;
        guiPanX += (wantGuiPanX - guiPanX) * 0.05f;
        guiPanY += (wantGuiPanY - guiPanY) * 0.05f;
        consoleFrac += (wantConsoleFrac - consoleFrac) * 0.06f;
        if ("iff".equals(spec.id) && wantConsoleFrac > 0.56f) wantConsoleFrac = 0.50f;
        if ("vls".equals(spec.id) && wantConsoleFrac > 0.56f) wantConsoleFrac = 0.52f;
        if (vlsFueling && vlsFuelPct < 100) {
            vlsFuelPct = Math.min(100, vlsFuelPct + 2);
            if (vlsFuelPct >= 100) vlsFueling = false;
        }
        if (hasSpin && (feedOk || scanning)) {
            dishYaw += scanning ? 1.35f : 0.35f;
        }
        stepActors();
        if (fired && !strikeHit) {
            LessonActor shot = liveShot();
            if (shot != null && shot.shown) {
                strikeProg = Math.max(strikeProg, shot.orbitPhase);
                if (shot.orbitPhase >= 0.96f) explodeStrike();
            }
        }
        stepContacts();
        cursor.tick();
        stepSparks();
        if (feedOk && ("scan".equals(activeFx()) || scanning || "detect".equals(activeFx()))) {
            scanPhase++;
            if ((scanPhase % 2) == 0) emitScan();
        }
        if (fttActive && !strikeHit && (tick % 4) == 0) {
            pingActors("bravo", "hostile", 0.22f, 0.82f, 1f, LessonSpark.BEAM);
            pingActors("bravo", "alpha", 0.28f, 0.55f, 1f, LessonSpark.BEAM);
        }
    }

    private void stepActors() {
        for (LessonActor a : actors) {
            if (!a.shown) continue;
            if ("flyby".equals(a.motion)) {
                a.orbitPhase = Math.min(1f, a.orbitPhase + Math.max(0.002f, a.flySpeed));
                float t = a.orbitPhase;
                a.x = a.homeX + (a.endX - a.homeX) * t;
                a.y = a.homeY + (a.endY - a.homeY) * t;
                a.z = a.homeZ + (a.endZ - a.homeZ) * t;
                float dx = a.endX - a.homeX;
                float dz = a.endZ - a.homeZ;
                if (dx * dx + dz * dz > 0.01f) {
                    a.yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
                }
                continue;
            }
            if ("vls".equals(a.motion)) {
                a.orbitPhase = Math.min(1f, a.orbitPhase + Math.max(0.002f, a.flySpeed));
                float t = a.orbitPhase;
                float loft = 0.30f;
                float peak = a.homeY + 8.2f;
                if (t < loft) {
                    float u = t / loft;
                    a.x = a.homeX;
                    a.y = a.homeY + (peak - a.homeY) * u;
                    a.z = a.homeZ;
                } else {
                    float u = (t - loft) / (1f - loft);
                    u = u * u * (3f - 2f * u);
                    a.x = a.homeX + (a.endX - a.homeX) * u;
                    a.y = peak + (a.endY - peak) * u;
                    a.z = a.homeZ + (a.endZ - a.homeZ) * u;
                    float dx = a.endX - a.homeX;
                    float dz = a.endZ - a.homeZ;
                    if (dx * dx + dz * dz > 0.01f) {
                        a.yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
                    }
                }
                continue;
            }
            if (!"orbit".equals(a.motion) || a.orbitR < 0.4f) continue;
            a.orbitPhase += a.orbitSpeed;
            a.x = a.homeX + (float) Math.cos(a.orbitPhase) * a.orbitR;
            a.z = a.homeZ + (float) Math.sin(a.orbitPhase) * a.orbitR;
            if (a.orbitY > 0.1f) a.y = a.orbitY;
            a.yaw = (float) Math.toDegrees(a.orbitPhase) + 90f;
        }
    }

    private void stepContacts() {
        if (scanning && powered) sweepDeg = (sweepDeg + 3.4f) % 360f;
        float ox = originX();
        float oz = originZ();
        for (LessonContact c : contacts) {
            LessonActor a = actor(c.actorId);
            if (a == null || !a.shown) {
                c.glow *= 0.96f;
                continue;
            }
            float dx = a.x - ox;
            float dz = a.z - oz;
            float brg = (float) Math.toDegrees(Math.atan2(dx, -dz));
            if (brg < 0f) brg += 360f;
            c.brg = brg;
            c.rng = (float) Math.hypot(dx, dz) * 92f;
            if (powered && scanning && feedOk) {
                float d = angDiff(sweepDeg, brg);
                if (d < 9f) {
                    boolean fresh = !c.acquired;
                    c.acquired = true;
                    c.glow = 1f;
                    if (fresh) pingActors("bravo", c.actorId, 0.24f, 1f, 0.45f, LessonSpark.PING);
                }
            }
            if (c.acquired) c.glow = Math.max(0.35f, c.glow * 0.985f);
        }
    }

    private static float angDiff(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    public float originX() {
        LessonActor own = actor("bravo");
        return own != null ? own.x : 12f;
    }

    public float originZ() {
        LessonActor own = actor("bravo");
        return own != null ? own.z : 12f;
    }

    public LessonActor actor(String id) {
        if (id == null) return null;
        for (LessonActor a : actors) {
            if (id.equals(a.id)) return a;
        }
        return null;
    }

    private String activeFx() {
        LessonCue last = null;
        for (LessonCue c : spec.cues) {
            if (c.at <= tick) last = c;
        }
        return last == null ? "" : last.fx;
    }

    private void applyDue(int t) {
        while (cueIndex < spec.cues.size() && spec.cues.get(cueIndex).at <= t) {
            apply(spec.cues.get(cueIndex));
            cueIndex++;
        }
    }

    private void apply(LessonCue c) {
        if (!c.text.isBlank()) text = c.text;
        if (!userLook && (c.yaw != 0 || c.pitch != 0)) {
            wantYaw = c.yaw;
            wantPitch = c.pitch;
        }
        for (int i : c.reveal) {
            if (i >= 0 && i < shown.length) shown[i] = true;
        }
        outline = c.outline;
        outlineUntil = c.outline >= 0 ? tick + 58 : 0;
        if (!c.gui.isBlank()) gui = c.gui;
        if (!c.cmd.isBlank()) {
            for (String one : c.cmd.split(";")) {
                String cmd = one.trim();
                int eq = cmd.indexOf('=');
                if (eq > 0) vals.put(cmd.substring(0, eq).trim(), cmd.substring(eq + 1).trim());
                else if (!cmd.isEmpty()) applyCmd(cmd);
            }
        }
        if (c.guiZoom > 0.2f) {
            wantGuiZoom = c.guiZoom;
            wantGuiPanX = c.guiPanX;
            wantGuiPanY = c.guiPanY;
        }
        if (c.consoleFrac > 0.15f) wantConsoleFrac = c.consoleFrac;
        if (c.cursorNx >= 0f) cursor.move(c.cursorNx, c.cursorNy);
        if (c.click) cursor.click();
        if (!c.actor.isBlank()) {
            for (String id : c.actor.split(",")) {
                LessonActor a = actor(id.trim());
                if (a != null) a.shown = true;
            }
        }
        if (scanning && powered && feedOk) {
            for (LessonContact ct : contacts) {
                LessonActor a = actor(ct.actorId);
                if (a != null && a.shown) {
                    ct.acquired = true;
                    ct.glow = 1f;
                }
            }
        }
        if (!c.fx.isBlank()) fireFx(c);
    }

    private void applyCmd(String cmd) {
        switch (cmd) {
            case "search" -> {
                gui = "search";
                powered = true;
            }
            case "track" -> {
                gui = "track";
                powered = true;
                feedOk = true;
                if (!"iff".equals(spec.id) && !"vls".equals(spec.id)) wantConsoleFrac = 0.72f;
            }
            case "combat" -> {
                gui = "combat";
                powered = true;
                scanning = true;
                mode = "SCAN";
            }
            case "overview" -> {
                gui = "search";
                powered = true;
                if (!"iff".equals(spec.id) && !"vls".equals(spec.id)) wantConsoleFrac = 0.72f;
                wantGuiZoom = 1f;
                wantGuiPanX = 0.5f;
                wantGuiPanY = 0.5f;
            }
            case "dock" -> wantConsoleFrac = 0.42f;
            case "power" -> powered = true;
            case "scan" -> {
                scanning = true;
                mode = "SCAN";
                powered = true;
                antPage = false;
                if ("vls".equals(spec.id)) {
                    dishBound = true;
                    feedOk = true;
                } else if (dishBound) {
                    feedOk = true;
                }
            }
            case "band_l" -> band = "L";
            case "band_s" -> band = "S";
            case "band_c" -> band = "C";
            case "range_2k" -> rangeM = 2000;
            case "ant" -> antPage = true;
            case "fcr_ant" -> {
                gui = "track";
                powered = true;
                antPage = true;
                if (dishBound) feedOk = true;
                if (!iffBound) applyIff();
            }
            case "tracks" -> antPage = false;
            case "bind" -> {
                dishBound = true;
                feedOk = true;
                if (!"iff".equals(spec.id)) antPage = false;
            }
            case "share", "shr" -> {
                antPage = true;
                dishBound = true;
                feedOk = true;
                antShare = true;
            }
            case "remote", "ant_remote" -> {
                gui = "track";
                antPage = true;
                dishBound = true;
                feedOk = true;
                antShare = true;
                antRemoteRf = true;
                dlActive = true;
                if (!iffBound) applyIff();
            }
            case "ftt", "guide" -> {
                gui = "track";
                antPage = false;
                fttActive = true;
                antRemoteRf = true;
                dlActive = true;
                dishBound = true;
                feedOk = true;
                missileLoaded = true;
                masterArm = true;
                if (!iffBound) applyIff();
                if (!locked) lockHostile();
            }
            case "lock", "track_row" -> {
                antPage = false;
                lockFirst();
            }
            case "lock_air" -> {
                antPage = false;
                lockKind("AIR");
            }
            case "lock_foe", "lock_hostile" -> {
                antPage = false;
                lockHostile();
            }
            case "lock_friend" -> {
                antPage = false;
                lockAlly();
            }
            case "iff_set", "iff" -> applyIff();
            case "dl_on", "datalink" -> {
                dlActive = true;
                missileLoaded = true;
                masterArm = true;
                if (!iffBound) applyIff();
                if (!locked) lockHostile();
            }
            case "kill_air" -> explodeStrike();
            case "kill_hostile" -> explodeStrike();
            case "handoff" -> {
                antPage = false;
                if (!locked) {
                    boolean coop = false;
                    for (LessonContact c : contacts) {
                        if (c.ally) coop = true;
                    }
                    if (coop) lockHostile();
                    else lockKind("AIR");
                }
            }
            case "search_on" -> {
                gui = "search";
                powered = true;
                if (dishBound) feedOk = true;
                if (!"iff".equals(spec.id) && !"vls".equals(spec.id)) wantConsoleFrac = 0.72f;
                wantGuiZoom = 1f;
                wantGuiPanX = 0.5f;
                wantGuiPanY = 0.5f;
            }
            case "stores" -> {
                gui = "track";
                if (!fired) missileLoaded = true;
                masterArm = true;
                if (!"iff".equals(spec.id) && !"vls".equals(spec.id)) wantConsoleFrac = 0.72f;
                wantGuiZoom = 1.55f;
                wantGuiPanX = 0.58f;
                wantGuiPanY = 0.32f;
            }
            case "load" -> {
                missileLoaded = true;
                setRoleShown("rack_empty", false);
                setRoleShown("rack_loaded", true);
            }
            case "arm" -> masterArm = true;
            case "fueler" -> {
                gui = "fueler";
                powered = true;
                wantConsoleFrac = 0.42f;
                wantGuiZoom = 1f;
                wantGuiPanX = 0.5f;
                wantGuiPanY = 0.5f;
            }
            case "fuel", "fuel_start" -> {
                gui = "fueler";
                vlsFueling = true;
                if (vlsFuelPct <= 0) vlsFuelPct = 1;
            }
            case "fuel_full" -> {
                vlsFuelPct = 100;
                vlsFueling = false;
            }
            case "gps", "designator" -> {
                gui = "gps";
                powered = true;
                wantConsoleFrac = 0.52f;
                wantGuiZoom = 1f;
                wantGuiPanX = 0.5f;
                wantGuiPanY = 0.5f;
            }
            case "designate" -> {
                gui = "gps";
                gpsDesignated = true;
                gpsManual = false;
                lockHostile();
            }
            case "send_fc" -> {
                gui = "track";
                gpsActive = true;
                gpsDesignated = true;
                powered = true;
                feedOk = true;
                dishBound = true;
                missileLoaded = true;
                masterArm = true;
                antPage = false;
                if (vlsFuelPct < 100) vlsFuelPct = 100;
                if (!locked) lockHostile();
            }
            case "respawn_hostile", "reset_target" -> respawnHostile();
            case "fire" -> {
                if (!("vls".equals(spec.id) && vlsFuelPct < 100)) {
                    fired = true;
                    missileLoaded = false;
                    strikeHit = false;
                    strikeProg = 0f;
                    if ("vls".equals(spec.id)) {
                        hideNextVls();
                    } else {
                        setRoleShown("rack_loaded", false);
                        setRoleShown("rack_empty", true);
                        setRoleShown("rack_mount_loaded", false);
                        setRoleShown("rack_mount_empty", true);
                    }
                    LessonActor shot = liveShot();
                    if (shot == null) shot = actor("shot");
                    if (shot != null) {
                        shot.reset();
                        shot.shown = true;
                        if (!userLook) {
                            wantYaw = 62f;
                            wantPitch = "vls".equals(spec.id) ? 28f : 12f;
                        }
                        if (!userZoom) wantZoom = 1.15f;
                    }
                    if ("vls".equals(spec.id)) vlsSalvo++;
                }
            }
            default -> {
            }
        }
    }

    private void setRoleShown(String role, boolean on) {
        if (role == null || role.isBlank()) return;
        for (int i = 0; i < spec.cells.size(); i++) {
            if (role.equals(spec.cells.get(i).role)) shown[i] = on;
        }
    }

    private LessonActor liveShot() {
        if (vlsSalvo >= 1) {
            LessonActor s = actor("shot2");
            if (s != null) return s;
        }
        return actor("shot");
    }

    private void hideNextVls() {
        int seen = 0;
        for (int i = 0; i < spec.cells.size(); i++) {
            if (!"vls".equals(spec.cells.get(i).role) || !shown[i]) continue;
            if (seen == vlsSalvo) {
                shown[i] = false;
                return;
            }
            seen++;
        }
    }

    private void respawnHostile() {
        fired = false;
        strikeHit = false;
        strikeProg = 0f;
        LessonActor h = actor("hostile");
        if (h != null) {
            h.reset();
            h.shown = true;
        }
        LessonActor s1 = actor("shot");
        if (s1 != null) {
            s1.reset();
            s1.shown = false;
        }
        LessonActor s2 = actor("shot2");
        if (s2 != null) {
            s2.reset();
            s2.shown = false;
        }
        lockHostile();
        missileLoaded = true;
    }

    private void gpsSkyBeam(float x, float z) {
        for (int k = 0; k <= 14 && sparks.size() < 280; k++) {
            sparks.add(new LessonSpark(x, 16f - k * 0.95f, z, 0, -0.02f, 0,
                    0.22f, 0.92f, 1f, 0.88f, 0.10f, 14, LessonSpark.BEAM));
        }
        LessonCell gps = null;
        for (int i = 0; i < spec.cells.size(); i++) {
            if ("gps".equals(spec.cells.get(i).role) && shown[i]) {
                gps = spec.cells.get(i);
                break;
            }
        }
        LessonActor t = actor("hostile");
        if (gps == null || t == null || !t.shown) return;
        float x0 = gps.x + 0.5f, y0 = gps.y + 1.15f, z0 = gps.z + 0.5f;
        for (int k = 0; k <= 10 && sparks.size() < 280; k++) {
            float u = k / 10f;
            sparks.add(new LessonSpark(
                    x0 + (t.x - x0) * u, y0 + (t.y + 1.2f - y0) * u, z0 + (t.z - z0) * u,
                    0, 0, 0, 0.2f, 0.85f, 1f, 0.8f, 0.07f, 12, LessonSpark.BEAM));
        }
    }

    private void vlsLoftFx(float x, float y, float z) {
        ring(x, y, z);
        for (int k = 0; k <= 10 && sparks.size() < 220; k++) {
            sparks.add(new LessonSpark(x, y + k * 0.55f, z, 0, 0.04f, 0,
                    1f, 0.62f, 0.18f, 0.92f, 0.11f, 18, LessonSpark.PING));
        }
        LessonActor t = actor("hostile");
        float x1 = t == null ? x + 7f : t.x;
        float y1 = t == null ? y + 0.6f : t.y + 1.1f;
        float z1 = t == null ? z - 5f : t.z;
        float peak = y + 8f;
        for (int k = 0; k <= 12 && sparks.size() < 220; k++) {
            float u = k / 12f;
            float px = x + (x1 - x) * u;
            float py = (1f - u) * (1f - u) * y + 2f * (1f - u) * u * peak + u * u * y1;
            float pz = z + (z1 - z) * u;
            sparks.add(new LessonSpark(px, py, pz, 0, 0.006f, 0,
                    1f, 0.55f, 0.16f, 0.9f, 0.1f, 16, LessonSpark.PING));
        }
    }

    private void explodeAir() {
        explodeStrike();
    }

    private void explodeStrike() {
        LessonActor target = null;
        for (LessonContact c : contacts) {
            if (c.locked) {
                target = actor(c.actorId);
                if (target != null) break;
            }
        }
        if (target == null || !target.shown) target = actor("air");
        if (target == null || !target.shown) target = actor("hostile");
        if (strikeHit) return;
        float x = target == null ? 20f : target.x;
        float y = target == null ? 6f : target.y + 0.4f;
        float z = target == null ? 16f : target.z;
        explode(x, y, z);
        if (target != null) target.shown = false;
        LessonActor shot = actor("shot");
        if (shot != null) shot.shown = false;
        LessonActor shot2 = actor("shot2");
        if (shot2 != null) shot2.shown = false;
        strikeHit = true;
        strikeProg = 1f;
        String dead = target == null ? "" : target.id;
        for (LessonContact c : contacts) {
            if (c.actorId.equals(dead) || ("air".equals(dead) && "AIR".equals(c.kind))) {
                c.acquired = false;
                c.locked = false;
                c.glow = 0f;
            }
        }
        locked = false;
        for (LessonContact c : contacts) {
            if (c.locked) locked = true;
        }
        fttActive = false;
        if (!userLook) {
            wantYaw = 54f;
            wantPitch = 16f;
        }
        if (!userZoom) wantZoom = 0.95f;
    }

    private void explode(float x, float y, float z) {
        for (int k = 0; k < 48 && sparks.size() < 220; k++) {
            float ang = (float) (k * 0.41);
            float sp = 0.08f + (k % 7) * 0.02f;
            float cr = 1f;
            float cg = k % 3 == 0 ? 0.85f : 0.32f;
            float cb = k % 5 == 0 ? 0.12f : 0.05f;
            sparks.add(new LessonSpark(x, y, z,
                    (float) Math.cos(ang) * sp, 0.06f + (k % 4) * 0.02f, (float) Math.sin(ang) * sp,
                    cr, cg, cb, 1f, 0.22f + (k % 4) * 0.06f, 28 + (k % 12), LessonSpark.BURST));
        }
        for (int k = 0; k < 18 && sparks.size() < 220; k++) {
            sparks.add(new LessonSpark(x, y + 0.2f, z,
                    (k % 2 == 0 ? -1 : 1) * 0.03f, 0.04f, (k % 3 - 1) * 0.03f,
                    0.12f, 0.12f, 0.12f, 0.85f, 0.28f, 36, LessonSpark.BURST));
        }
        ring(x, y, z);
    }

    private void applyIff() {
        iffCode = 1234;
        iffBound = true;
        for (LessonContact c : contacts) {
            c.iffFriend = c.ally;
            if (c.ally && c.locked) {
                c.locked = false;
                locked = false;
            }
        }
    }

    private void lockHostile() {
        LessonContact pick = null;
        for (LessonContact c : contacts) {
            LessonActor a = actor(c.actorId);
            if (a == null || !a.shown) continue;
            c.acquired = true;
            c.glow = 1f;
            if (c.ally || c.iffFriend) continue;
            if (pick == null || "hostile".equals(c.actorId)) pick = c;
        }
        if (pick == null) {
            lockFirst();
            return;
        }
        for (LessonContact c : contacts) c.locked = c == pick;
        locked = true;
        selected = 0;
    }

    private void lockAlly() {
        LessonContact pick = null;
        for (LessonContact c : contacts) {
            LessonActor a = actor(c.actorId);
            if (a == null || !a.shown) continue;
            c.acquired = true;
            c.glow = 1f;
            if (c.ally || c.iffFriend) pick = c;
        }
        if (pick == null) return;
        for (LessonContact c : contacts) c.locked = c == pick;
        locked = true;
        selected = 0;
    }

    private void lockKind(String kind) {
        LessonContact pick = null;
        for (LessonContact c : contacts) {
            LessonActor a = actor(c.actorId);
            if (a == null || !a.shown) continue;
            c.acquired = true;
            c.glow = 1f;
            if (kind != null && kind.equals(c.kind)) pick = c;
        }
        if (pick == null) {
            lockFirst();
            return;
        }
        for (LessonContact c : contacts) c.locked = c == pick;
        locked = true;
        selected = 0;
    }

    private void killAir() {
        LessonActor air = actor("air");
        if (air != null) {
            burst(air.x, air.y + 0.35f, air.z, 1f, 0.42f, 0.16f, 28);
            air.shown = false;
        }
        boolean still = false;
        for (LessonContact c : contacts) {
            if ("AIR".equals(c.kind)) {
                c.acquired = false;
                c.locked = false;
                c.glow = 0f;
            } else if (c.locked) {
                still = true;
            }
        }
        if (!still) locked = false;
    }

    private void lockFirst() {
        LessonContact pick = null;
        for (LessonContact c : contacts) {
            LessonActor a = actor(c.actorId);
            if (a == null || !a.shown) continue;
            c.acquired = true;
            c.glow = 1f;
            if (pick == null || !"AIR".equals(c.kind)) pick = c;
        }
        if (pick == null) return;
        for (LessonContact c : contacts) c.locked = c == pick;
        locked = true;
        selected = 0;
    }

    public String val(String key, String fallback) {
        String v = vals.get(key);
        return v == null ? fallback : v;
    }

    public int num(String key, int fallback) {
        String v = vals.get(key);
        if (v == null) return fallback;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean on(String key) {
        return "1".equals(vals.get(key));
    }

    public boolean consoleOpen() {
        return gui != null && !gui.isBlank();
    }

    private void fireFx(LessonCue c) {
        switch (c.fx) {
            case "burst" -> {
                LessonCell cell = cell(c.fxCell);
                if (cell != null) burst(cell.x + 0.5f, cell.y + 0.7f, cell.z + 0.5f, 0.23f, 1f, 0.42f, 18);
            }
            case "scan", "detect" -> emitScan();
            case "ping" -> {
                if (c.fxCell >= 0 && c.pingTo >= 0) ping(c.fxCell, c.pingTo);
                else pingActors("bravo", "hostile", 0.24f, 1f, 0.42f, LessonSpark.PING);
            }
            case "link" -> {
                if (c.fxCell >= 0 && c.pingTo >= 0) ping(c.fxCell, c.pingTo);
                else pingActors("bravo", "alpha", 0.28f, 0.55f, 1f, LessonSpark.BEAM);
            }
            case "ftt", "guide" -> {
                fttActive = true;
                pingActors("bravo", "alpha", 0.28f, 0.55f, 1f, LessonSpark.BEAM);
                pingActors("bravo", "hostile", 0.22f, 0.82f, 1f, LessonSpark.BEAM);
            }
            case "ring" -> {
                LessonActor h = actor("hostile");
                if (h != null && h.shown) ring(h.x, h.y + 0.8f, h.z);
                else {
                    LessonCell cell = cell(c.fxCell);
                    if (cell != null) ring(cell.x + 0.5f, cell.y + 0.7f, cell.z + 0.5f);
                }
            }
            case "shot" -> {
                if ("vls".equals(spec.id)) {
                    LessonActor sh = actor("shot");
                    if (sh == null || !sh.shown) sh = actor("shot2");
                    if (sh != null) vlsLoftFx(sh.x, sh.y, sh.z);
                    else {
                        LessonCell cell = cell(c.fxCell);
                        if (cell != null) vlsLoftFx(cell.x + 0.5f, cell.y + 1.1f, cell.z + 0.5f);
                    }
                } else {
                    LessonActor a = actor("alpha");
                    if (a != null && a.shown) shot(a.x, a.y + 1.6f, a.z);
                    else {
                        LessonCell cell = cell(c.fxCell);
                        if (cell != null) shot(cell.x + 0.5f, cell.y + 0.7f, cell.z + 0.5f);
                    }
                }
            }
            default -> {
            }
        }
    }

    private LessonCell cell(int i) {
        if (i < 0 || i >= spec.cells.size()) return null;
        return spec.cells.get(i);
    }

    private void burst(float x, float y, float z, float r, float g, float b, int n) {
        for (int k = 0; k < n && sparks.size() < 220; k++) {
            float ang = (float) (k * 0.7 + tick * 0.01);
            float sp = 0.04f + (k % 5) * 0.01f;
            sparks.add(new LessonSpark(x, y, z,
                    (float) Math.cos(ang) * sp, 0.03f + (k % 3) * 0.01f, (float) Math.sin(ang) * sp,
                    r, g, b, 0.95f, 0.12f, 16 + (k % 8), LessonSpark.BURST));
        }
    }

    private void emitScan() {
        LessonActor src = actor("bravo");
        if (src != null && src.shown) {
            float ang = (float) Math.toRadians(sweepDeg);
            float dx = (float) Math.sin(ang);
            float dz = (float) -Math.cos(ang);
            float y = src.y + 1.45f;
            for (int k = 1; k <= 10 && sparks.size() < 280; k++) {
                float d = k * 1.15f;
                sparks.add(new LessonSpark(src.x + dx * d, y, src.z + dz * d, 0, 0, 0,
                        0.24f, 1f, 0.45f, 0.72f, 0.11f, 10, LessonSpark.SCAN));
            }
            return;
        }
        LessonCue last = null;
        for (LessonCue c : spec.cues) {
            if (c.at <= tick && "scan".equals(c.fx)) last = c;
        }
        LessonCell cell = last == null ? null : cell(last.fxCell);
        if (cell == null) return;
        float ang = tick * 0.18f;
        float rad = 1.6f + 0.4f * (float) Math.sin(tick * 0.1);
        float x = cell.x + 0.5f + (float) Math.cos(ang) * rad;
        float z = cell.z + 0.5f + (float) Math.sin(ang) * rad;
        sparks.add(new LessonSpark(x, cell.y + 0.9f, z, 0, 0.01f, 0,
                0.24f, 1f, 0.45f, 0.8f, 0.1f, 12, LessonSpark.SCAN));
    }

    private void pingActors(String fromId, String toId, float r, float g, float b, byte kind) {
        LessonActor a = actor(fromId);
        LessonActor t = actor(toId);
        if (a == null || t == null || !a.shown || !t.shown) return;
        float x0 = a.x, y0 = a.y + 1.5f, z0 = a.z;
        float x1 = t.x, y1 = t.y + 1.15f, z1 = t.z;
        int n = kind == LessonSpark.BEAM ? 12 : 14;
        for (int k = 0; k <= n && sparks.size() < 280; k++) {
            float u = k / (float) n;
            sparks.add(new LessonSpark(
                    x0 + (x1 - x0) * u, y0 + (y1 - y0) * u, z0 + (z1 - z0) * u,
                    0, 0, 0,
                    r, g, b, 0.9f, kind == LessonSpark.BEAM ? 0.08f : 0.09f,
                    kind == LessonSpark.BEAM ? 12 : 18, kind));
        }
    }

    private void ping(int from, int to) {
        LessonCell a = cell(from);
        LessonCell b = cell(to);
        if (a == null || b == null) return;
        float x0 = a.x + 0.5f, y0 = a.y + 0.8f, z0 = a.z + 0.5f;
        float x1 = b.x + 0.5f, y1 = b.y + 0.8f, z1 = b.z + 0.5f;
        for (int k = 0; k <= 14 && sparks.size() < 220; k++) {
            float t = k / 14f;
            sparks.add(new LessonSpark(
                    x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t,
                    0, 0.005f, 0,
                    0.25f, 1f, 0.4f, 0.9f, 0.09f, 18, LessonSpark.PING));
        }
        burst(x1, y1, z1, 0.3f, 1f, 0.35f, 10);
    }

    private void ring(float x, float y, float z) {
        for (int k = 0; k < 24 && sparks.size() < 220; k++) {
            float ang = (float) (k / 24.0 * Math.PI * 2);
            sparks.add(new LessonSpark(x, y, z,
                    (float) Math.cos(ang) * 0.07f, 0.01f, (float) Math.sin(ang) * 0.07f,
                    1f, 0.72f, 0.2f, 0.85f, 0.11f, 20, LessonSpark.RING));
        }
    }

    private void shot(float x, float y, float z) {
        ring(x, y, z);
        LessonActor t = actor("hostile");
        float x1 = t == null ? x + 7f : t.x;
        float y1 = t == null ? y + 0.6f : t.y + 1.1f;
        float z1 = t == null ? z - 5f : t.z;
        for (int k = 0; k <= 16 && sparks.size() < 220; k++) {
            float u = k / 16f;
            sparks.add(new LessonSpark(
                    x + (x1 - x) * u, y + (y1 - y) * u, z + (z1 - z) * u,
                    0, 0.008f, 0,
                    1f, 0.55f, 0.18f, 0.92f, 0.1f, 16, LessonSpark.PING));
        }
        burst(x1, y1, z1, 1f, 0.42f, 0.12f, 20);
    }

    private void stepSparks() {
        for (int i = sparks.size() - 1; i >= 0; i--) {
            LessonSpark p = sparks.get(i);
            p.x += p.vx;
            p.y += p.vy;
            p.z += p.vz;
            if (p.kind != LessonSpark.BEAM && p.kind != LessonSpark.SCAN) p.vy -= 0.002f;
            p.life--;
            p.a *= p.kind == LessonSpark.BEAM ? 0.90f : 0.94f;
            if (p.life <= 0 || p.a < 0.04f) sparks.remove(i);
        }
    }

    public float progress() {
        int last = Math.max(1, spec.lastTick());
        return Math.min(1f, tick / (float) last);
    }
}
