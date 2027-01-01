package com.yourname.radaraddon.client;

import com.yourname.radaraddon.arena.ArenaState;
import com.yourname.radaraddon.client.screen.ArenaLobbyScreen;
import com.yourname.radaraddon.client.screen.ArenaMatchScreen;
import com.yourname.radaraddon.client.screen.ArenaResultScreen;
import com.yourname.radaraddon.client.screen.ArenaSpectateScreen;
import com.yourname.radaraddon.client.screen.AiIslandEditorScreen;
import com.yourname.radaraddon.client.screen.RecycleBinScreen;
import com.yourname.radaraddon.client.screen.RouteBoardScreen;
import com.yourname.radaraddon.client.screen.CompanyHallScreen;
import com.yourname.radaraddon.client.screen.GalEditorScreen;
import com.yourname.radaraddon.client.screen.GalPlayScreen;
import com.yourname.radaraddon.client.screen.ShipYardScreen;
import com.yourname.radaraddon.network.ArenaMatchHudPacket;
import com.yourname.radaraddon.network.ArenaMatchOpenPacket;
import com.yourname.radaraddon.network.ArenaOpenPacket;
import com.yourname.radaraddon.network.ArenaResultPacket;
import com.yourname.radaraddon.network.ArenaSyncPacket;
import com.yourname.radaraddon.network.OpenMocapStudioPacket;
import com.yourname.radaraddon.network.RecycleBinOpenPacket;
import com.yourname.radaraddon.network.RecycleBinSyncPacket;
import com.yourname.radaraddon.network.RouteBoardOpenPacket;
import com.yourname.radaraddon.network.RouteBoardSyncPacket;
import com.yourname.radaraddon.network.CompanyHallOpenPacket;
import com.yourname.radaraddon.network.CompanyHallSyncPacket;
import com.yourname.radaraddon.client.screen.BlueprintSchematicPainter;
import com.yourname.radaraddon.network.ShipYardMeshPacket;
import com.yourname.radaraddon.network.ShipYardOpenPacket;
import com.yourname.radaraddon.network.ShipYardPreviewPacket;
import com.yourname.radaraddon.network.ShipYardSectionPacket;
import com.yourname.radaraddon.network.ShipYardSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * 船坞/回收站/对战 GUI 包的客户端处理。
 * packet 类通过反射调用，避免专用服常量池出现 {@code Screen}。
 */
public final class GuiPacketClientHooks {

    private GuiPacketClientHooks() {}

    public static void shipYardOpen(ShipYardOpenPacket pkt) {
        Minecraft.getInstance().setScreen(new ShipYardScreen(pkt.snapshot));
    }

    public static void shipYardSync(ShipYardSyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof ShipYardScreen screen) {
            screen.applySnapshot(pkt.snapshot);
        }
    }

    public static void recycleBinOpen(RecycleBinOpenPacket pkt) {
        Minecraft.getInstance().setScreen(new RecycleBinScreen(pkt.snapshot));
    }

    public static void recycleBinSync(RecycleBinSyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof RecycleBinScreen screen) {
            screen.applySnapshot(pkt.snapshot);
        }
    }

    public static void routeBoardOpen(RouteBoardOpenPacket pkt) {
        Minecraft.getInstance().setScreen(new RouteBoardScreen(pkt.snapshot, pkt.boardPos));
    }

    public static void routeBoardSync(RouteBoardSyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof RouteBoardScreen screen) {
            screen.applySnapshot(pkt.snapshot);
        }
    }

    private static com.yourname.radaraddon.company.tech.TechSnapshot pendingTech;

    public static void companyHallOpen(CompanyHallOpenPacket pkt) {
        DailyMissionHudCue.accept(pkt.snapshot);
        StrikeTargetClient.accept(pkt.snapshot);   // user 11-10: the bombing target on the Xaero map
        CompanyHallScreen screen = new CompanyHallScreen(pkt.snapshot, pkt.hallPos);
        Minecraft.getInstance().setScreen(screen);
        if (pendingTech != null) {
            screen.applyTech(pendingTech);
            pendingTech = null;
        }
    }

    public static void companyHallSync(CompanyHallSyncPacket pkt) {
        DailyMissionHudCue.accept(pkt.snapshot);
        StrikeTargetClient.accept(pkt.snapshot);   // also pushed on login / accept / settle with the radio closed
        if (Minecraft.getInstance().screen instanceof CompanyHallScreen screen) {
            screen.applySnapshot(pkt.snapshot);
        }
    }

    public static void techSync(com.yourname.radaraddon.network.TechSyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof CompanyHallScreen screen) {
            screen.applyTech(pkt.snapshot);
            pendingTech = null;
            return;
        }
        pendingTech = pkt.snapshot;
    }

    public static void galOpen(com.yourname.radaraddon.network.GalOpenPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (pkt.editor) {
            String payload = pkt.payload == null ? "" : pkt.payload;
            if (payload.contains("\"kind\":\"news_read\"")) {
                return;
            }
            if (payload.contains("\"kind\":\"news\"")) {
                mc.setScreen(new com.yourname.radaraddon.client.screen.NewsPaperEditorScreen(payload));
                return;
            }
            if (payload.contains("\"kind\":\"factory\"")) {
                mc.setScreen(new com.yourname.radaraddon.client.screen.FactoryEditorScreen(payload));
                return;
            }
            if (payload.contains("\"kind\":\"tech\"")) {
                mc.setScreen(new com.yourname.radaraddon.client.screen.TechEditorScreen(payload));
                return;
            }
            mc.setScreen(new GalEditorScreen(payload));
            return;
        }
        com.yourname.radaraddon.gal.GalScript script = com.yourname.radaraddon.gal.GalScript.fromJson(pkt.payload);
        Screen cur = mc.screen;
        if (script != null && cur instanceof GalPlayScreen play && play.sameLive(script.id, pkt.startNode)) {
            return;
        }
        Screen parent = cur instanceof GalPlayScreen play ? play.parentScreen() : cur;
        mc.setScreen(new GalPlayScreen(parent, script, pkt.startNode, true));
    }

    public static void arenaOpen(ArenaOpenPacket pkt) {
        Minecraft.getInstance().setScreen(new ArenaLobbyScreen(pkt.snapshot));
    }

    public static void arenaSync(ArenaSyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof ArenaLobbyScreen screen) {
            screen.applySnapshot(pkt.snapshot);
        }
    }

    public static void arenaMatchOpen(ArenaMatchOpenPacket pkt) {
        if (pkt.hud.state != ArenaState.COUNTDOWN && pkt.hud.state != ArenaState.LIVE
                && pkt.hud.state != ArenaState.LOCKING) {
            ArenaMatchClient.clear();
            return;
        }
        ArenaMatchClient.applyHud(pkt.hud);
        Minecraft mc = Minecraft.getInstance();
        if (pkt.hud.spectatorView) {
            mc.setScreen(new ArenaSpectateScreen(pkt.hud));
        } else {
            mc.setScreen(new ArenaMatchScreen(pkt.hud));
        }
    }

    public static void arenaMatchHud(ArenaMatchHudPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (pkt.hud.state != ArenaState.COUNTDOWN && pkt.hud.state != ArenaState.LIVE
                && pkt.hud.state != ArenaState.LOCKING) {
            ArenaMatchClient.clear();
            if (mc.screen instanceof ArenaMatchScreen || mc.screen instanceof ArenaSpectateScreen) {
                mc.setScreen(null);
            }
            return;
        }
        ArenaMatchClient.applyHud(pkt.hud);
        if (mc.screen instanceof ArenaMatchScreen match) {
            match.applyHud(pkt.hud);
        } else if (mc.screen instanceof ArenaSpectateScreen spec) {
            spec.applyHud(pkt.hud);
        }
    }

    public static void arenaResult(ArenaResultPacket pkt) {
        Minecraft.getInstance().setScreen(new ArenaResultScreen(pkt.result));
    }

    public static void shipYardMeshApply(ShipYardMeshPacket pkt) {
        ShipYardMeshClient.apply(pkt);
    }

    public static void shipYardSectionApply(ShipYardSectionPacket pkt) {
        BlueprintSchematicPainter.applyServerSection(pkt.storageId, pkt.axis, pkt.pos, pkt.rgb, pkt.layer);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            mc.screen.tick();
        }
    }

    public static void shipYardPreviewApply(ShipYardPreviewPacket pkt) {
        ShipYardPreviewClient.apply(pkt);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ShipYardScreen screen) {
            screen.onPreviewLoaded(pkt.storageId);
        } else if (mc.screen instanceof RecycleBinScreen screen) {
            screen.onPreviewLoaded(pkt.storageId);
        }
    }

    public static void blueprintTransfer(com.yourname.radaraddon.network.BlueprintTransferPacket pkt) {
        BlueprintImportClient.onTransfer(pkt);
    }

    public static void blueprintImportResult(com.yourname.radaraddon.network.BlueprintImportResultPacket pkt) {
        BlueprintImportClient.onResult(pkt);
    }

    public static void mocapStudioOpen(OpenMocapStudioPacket pkt) {
        String k = pkt.kind == null ? "attack" : pkt.kind.toLowerCase();
        var kind = "land".equals(k)
                ? com.yourname.radaraddon.carrier.CarrierMocapStudio.ClipKind.LAND
                : com.yourname.radaraddon.carrier.CarrierMocapStudio.ClipKind.ATTACK;
        com.yourname.radaraddon.carrier.CarrierMocapStudio.get().open(kind);
        Minecraft.getInstance().setScreen(new com.yourname.radaraddon.client.screen.CarrierMocapStudioScreen());
    }

    /** The mocap hot keys went with /carrier rec (10-25 cleanup); the packet stays registered (protocol ids unchanged). */
    public static void mocapHotkeysArm(com.yourname.radaraddon.network.CarrierMocapActionPacket pkt) {
    }

    public static void aiIslandSnapshot(com.yourname.radaraddon.network.AiIslandSnapshotPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (pkt.open || !(mc.screen instanceof AiIslandEditorScreen)) {
            mc.setScreen(new AiIslandEditorScreen(pkt.snapshot));
        } else {
            ((AiIslandEditorScreen) mc.screen).applySnapshot(pkt.snapshot);
        }
    }

    public static void rackTuneOpen(com.yourname.radaraddon.network.RackTuneSyncPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.AamRackConfigScreen) return;
        mc.setScreen(new com.yourname.radaraddon.client.screen.AamRackConfigScreen(
                pkt.pos, pkt.bomb, pkt.mine, pkt.igniteTicks, pkt.fuseTicks, pkt.pitchDeg, pkt.scatterAgl,
                pkt.uncageTicks, pkt.finalFovDeg, pkt.call));
    }

    public static void radioNetSync(com.yourname.radaraddon.network.RadioNetSyncPacket pkt) {
        if (pkt == null) return;
        com.yourname.radaraddon.client.RadioNetClient.apply(
                pkt.radio, pkt.self, pkt.stations, pkt.marks, pkt.calls);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.TacticalRadioScreen screen) {
            screen.applySync();
            return;
        }
        if (pkt.openGui) {
            net.minecraft.client.gui.screens.Screen cur = mc.screen;
            if (cur instanceof com.yourname.radaraddon.client.screen.AirborneFcrScreen fcr) {
                fcr.markOpeningNested();
            }
            mc.setScreen(new com.yourname.radaraddon.client.screen.TacticalRadioScreen(pkt.radio, cur));
        }
    }
}
