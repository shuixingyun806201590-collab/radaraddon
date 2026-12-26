package com.yourname.radaraddon.client.vsr;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.FlightFramePressure;
import me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.map.ChunkTrackerHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.TickEvent;

public class MeshChecks {
    static final Minecraft MC = Minecraft.getInstance();

    static void check(int expected) {
        MC.levelRenderer.dirty.clear();
        var h = ShipRenderHealClient.heal(MC.level, VsPhysics.ship, true);
        assert h.sections() == expected && h.recreatedChunks() == 0;
        assert MC.levelRenderer.dirty.size() == expected;
        assert ShipRenderHealClient.redrawNear(64)[1] == expected;
    }

    public static void main(String[] args) {
        LevelChunkSection.air = true;
        check(0);
        var mgr = (SodiumWorldRenderer.INSTANCE = new SodiumWorldRenderer()).mgr();
        var tracker = ChunkTrackerHolder.TRACKER;
        var mesh = new RenderSection();
        mgr.sections.put("1,4,0", mesh);
        mesh.flags = 1;
        mesh.built = true;
        check(0);
        tracker.ready.add(1L);
        check(1);
        for (int flags = 0; flags < 32; flags++) {
            mesh.flags = flags;
            check(flags % 2);
        }
        mesh.flags = 1;
        mesh.built = false; check(0);
        mesh.built = true;
        mesh.pending = mesh; check(0);
        mesh.pending = null;
        mesh.token = mesh; check(0);
        mesh.token = null;
        VsPhysics.claim = false; check(0);
        VsPhysics.claim = true;
        LevelChunk.count = 23; check(0);
        LevelChunk.count = 24;
        ClientLevel.mode = 1; check(0);
        ClientLevel.mode = 2; check(0);
        ClientLevel.mode = 0; check(1);
        mesh.flags = 0; check(0);
        assert mgr.added.isEmpty() && tracker.merged.isEmpty();
        mesh.flags = 1;
        for (int y = -4; y < 20; y++) mgr.sections.put("1," + y + ",0", mesh);
        for (int pressure = 0; pressure <= 1; pressure++) {
            FlightFramePressure.pressure = pressure;
            MC.level = new ClientLevel();
            MC.levelRenderer.dirty.clear();
            for (int tick = 0; tick < 69; tick++) {
                int before = MC.levelRenderer.dirty.size();
                ShipRenderHealClient.onClientTick(new TickEvent.ClientTickEvent());
                assert MC.levelRenderer.dirty.size() - before <= (pressure == 0 ? 8 : 4);
            }
            assert MC.levelRenderer.dirty.size() == 24;
        }
        System.out.println("PASS stale mesh: all flags, readiness, ownership, pending, token, redraw, per-tick caps");
    }
}
