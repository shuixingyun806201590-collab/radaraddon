package com.yourname.radaraddon.client.vsr;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * VSR-1: ship chunks that stay invisible after an AI ship spawns (blocks present, F3+A fixes it). The client
 * re-marks only that ship's non-empty shipyard sections dirty 1 s / 3 s / 10 s after the ship first appears,
 * then (Embeddium only) re-checks at 20 s / 40 s and re-marks sections still missing or meshed empty.
 * Missing render sections of a client-loaded chunk are recreated through Embeddium's own load path; sections
 * still queued without a build job are only counted (pending=) — the rebuild-order backport
 * ({@code MixinEmbeddiumShipRebuildOrder}) is what gets them built.
 * Marks only: the renderer rebuilds on its own worker threads. No server, network or saved-data change.
 * Top-level client class (tick handler); VS access goes through {@link VsPhysics}.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ShipRenderHealClient {
    /** Ship-list poll period (ticks); the VS ship index is cached, this only diffs ids. */
    static final int POLL_TICKS = 10;
    /** Heal log lines per minute. */
    static final int LOG_PER_MINUTE = 40;
    public static final int PASS_MANUAL = 0;

    private static final ShipRenderHealPlan PLAN = new ShipRenderHealPlan();
    private static final long[] IDS = new long[ShipRenderHealPlan.MAX_TRACKED];
    private static final long[] DUE_IDS = new long[ShipRenderHealPlan.MAX_SHIPS_PER_TICK];
    private static final int[] DUE_STEPS = new int[ShipRenderHealPlan.MAX_SHIPS_PER_TICK];
    private static final int[] BOX = new int[6];

    private static ClientLevel lastLevel;
    private static long tick;
    private static long logWindowStart;
    private static int logInWindow;
    private static boolean warned;

    private ShipRenderHealClient() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        try {
            tickInner();
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                RadarAddonLog.warn("[VSR] ship render heal tick failed (logged once)", t);
            }
        }
    }

    private static void tickInner() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            if (lastLevel != null) { PLAN.reset(); lastLevel = null; }
            return;
        }
        if (level != lastLevel) {
            PLAN.reset();
            lastLevel = level;
            tick = 0;
        }
        tick++;
        if (!ShipRenderHealConfig.get(ShipRenderHealConfig.AUTO_HEAL, true)) return;
        if (!VsPhysics.isLiveLevel(level)) return;
        if (tick % POLL_TICKS == 0) {
            List<Object> ships = VsPhysics.allShips(level);
            int n = 0;
            for (Object ship : ships) {
                if (n >= IDS.length) break;
                if (VsPhysics.knownElsewhere(level, ship)) continue;
                long id = VsPhysics.shipId(ship);
                if (id != 0L) IDS[n++] = id;
            }
            PLAN.observe(tick, IDS, n);
        }
        int due = PLAN.due(tick, DUE_IDS, DUE_STEPS);
        if (due == 0) return;
        List<Object> ships = VsPhysics.allShips(level);
        for (int i = 0; i < due; i++) {
            Object ship = find(ships, DUE_IDS[i]);
            if (ship == null) continue;
            int step = DUE_STEPS[i];
            ShipRenderHealResult h = heal(level, ship, ShipRenderHealPlan.isVerify(step));
            if (h != null && (h.sections() > 0 || h.recreatedChunks() > 0 || h.pending() > 0)) log(DUE_IDS[i], h, step + 1);
        }
    }

    private static Object find(List<Object> ships, long id) {
        for (Object ship : ships) {
            if (VsPhysics.shipId(ship) == id) return ship;
        }
        return null;
    }

    /**
     * Marks the ship's loaded, non-empty shipyard sections dirty (verifyOnly: only sections Embeddium reports
     * missing or meshed empty). Returns null when the ship has no shipyard bounds.
     */
    static ShipRenderHealResult heal(ClientLevel level, Object ship, boolean verifyOnly) {
        AABB yard = VsPhysics.localBounds(ship);
        if (yard == null) return null;
        long total = ShipRenderHealPlan.sectionBox(yard.minX, yard.minY, yard.minZ, yard.maxX, yard.maxY, yard.maxZ,
                level.getMinSection(), level.getMaxSection(), BOX);
        if (total <= 0) return new ShipRenderHealResult(0, 0, 0, 0);
        LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
        boolean probe = EmbeddiumSectionProbe.available();
        boolean repair = probe && ShipRenderHealConfig.get(ShipRenderHealConfig.REPAIR_MISSING, true);
        int marked = 0, recreated = 0, pending = 0, scanned = 0;
        outer:
        for (int cx = BOX[0]; cx <= BOX[3]; cx++) {
            for (int cz = BOX[2]; cz <= BOX[5]; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) continue;
                boolean chunkRepaired = false;
                for (int sy = BOX[1]; sy <= BOX[4]; sy++) {
                    if (scanned >= ShipRenderHealPlan.MAX_SECTIONS_PER_SHIP) break outer;
                    scanned++;
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section == null || section.hasOnlyAir()) continue;
                    int state = probe ? EmbeddiumSectionProbe.state(level, cx, sy, cz) : EmbeddiumSectionProbe.UNKNOWN;
                    if (state == EmbeddiumSectionProbe.PENDING) pending++;
                    if (!ShipRenderHealPlan.shouldMark(verifyOnly, state)) continue;
                    if (ShipRenderHealPlan.isMissing(state) && repair && !chunkRepaired) {
                        chunkRepaired = true;
                        if (EmbeddiumSectionProbe.ensureChunkSections(level, cx, cz)) recreated++;
                    }
                    renderer.setSectionDirty(cx, sy, cz);
                    marked++;
                }
            }
        }
        return new ShipRenderHealResult(marked, recreated, pending, scanned);
    }

    /** Manual redraw: every ship whose world box is within {@code radius} blocks of the player. */
    public static int[] redrawNear(double radius) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !VsPhysics.isLiveLevel(level)) return new int[]{0, 0};
        Vec3 p = mc.player.position();
        int shipCount = 0, sections = 0;
        for (Object ship : VsPhysics.allShips(level)) {
            if (VsPhysics.knownElsewhere(level, ship)) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null) {
                Vec3 c = VsPhysics.worldPos(ship);
                if (c == null) continue;
                box = new AABB(c, c);
            }
            if (!ShipRenderHealPlan.withinRadius(p.x, p.y, p.z, box.minX, box.minY, box.minZ,
                    box.maxX, box.maxY, box.maxZ, radius)) continue;
            ShipRenderHealResult h = heal(level, ship, false);
            if (h == null) continue;
            shipCount++;
            sections += h.sections();
            log(VsPhysics.shipId(ship), h, PASS_MANUAL);
        }
        return new int[]{shipCount, sections};
    }

    private static void log(long id, ShipRenderHealResult h, int pass) {
        if (!ShipRenderHealConfig.get(ShipRenderHealConfig.LOG_HEALS, true)) return;
        if (tick - logWindowStart >= 1200 || tick < logWindowStart) { logWindowStart = tick; logInWindow = 0; }
        if (logInWindow >= LOG_PER_MINUTE) return;
        logInWindow++;
        RadarAddonLog.info("[VSR] heal ship " + id + " sections=" + h.sections() + " pass=" + pass
                + (h.recreatedChunks() > 0 ? " recreatedChunks=" + h.recreatedChunks() : "")
                + (h.pending() > 0 ? " pending=" + h.pending() : "")
                + " scanned=" + h.scanned());
    }
}
