package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.MinecraftServer;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): which zones of this world have had the one-time seam pass (roads built before
 * RD-8 lay the band where they meet another road again, CampaignRoadBuilder#sweepSeams). Kept beside the road journals
 * (world/data/radaraddon_campaign_roads/seams.bin) so the road SavedData format does not change; a zone is recorded once its queued
 * seam passes are all laid, so a server stopped half way runs the pass again (it is idempotent).
 */
final class CampaignRoadSeamPass {
    private static final int MAGIC = 0x52443953, VERSION = 1;   // "RD9S"
    private static int doneZones;
    private static boolean loaded;
    /** Zones whose pass was queued this session and is waiting to be recorded. */
    private static int sweeping;

    private CampaignRoadSeamPass() {}

    private static Path file(MinecraftServer server) {
        return CampaignRoadJournal.dir(server).resolve("seams.bin");
    }

    private static void ensureLoaded(MinecraftServer server) {
        if (loaded || server == null) return;
        loaded = true;
        doneZones = 0;
        Path f = file(server);
        if (!Files.exists(f)) return;
        try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) {
            if (in.readInt() == MAGIC && in.readInt() == VERSION) doneZones = in.readInt();
        } catch (IOException | RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("Campaign roads: seam pass record unreadable, the pass runs again ({})", ex.toString());
            doneZones = 0;
        }
    }

    static boolean done(MinecraftServer server, int zone) {
        ensureLoaded(server);
        return (doneZones & (1 << zone)) != 0;
    }

    /** The zone's pass was queued (or had nothing to do): recorded once its builder has no seam pass left. */
    static void started(int zone) {
        sweeping |= 1 << zone;
    }

    /** Called each tick for a zone: records the pass once nothing of it is queued any more. */
    static void check(MinecraftServer server, int zone, CampaignRoadBuilder b) {
        if ((sweeping & (1 << zone)) == 0 || b.seamsPending() > 0) return;
        sweeping &= ~(1 << zone);
        ensureLoaded(server);
        doneZones |= 1 << zone;
        save(server);
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} seams laid again where its roads meet (one-time pass)", zone);
    }

    private static void save(MinecraftServer server) {
        if (server == null) return;
        Path f = file(server);
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("seams.bin.tmp");
            try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) {
                out.writeInt(MAGIC); out.writeInt(VERSION); out.writeInt(doneZones);
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            RadarAddonMod.LOGGER.warn("Campaign roads: seam pass record not saved ({})", ex.toString());
        }
    }

    static void clear() {
        loaded = false;
        doneZones = 0;
        sweeping = 0;
    }
}
