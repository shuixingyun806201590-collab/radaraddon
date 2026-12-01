package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.turret.TurretBearings;
import com.yourname.radaraddon.turret.TurretElevationBlockEntity;
import com.yourname.radaraddon.turret.TurretGunPort;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /radar_crew weapons (user 12-02: missile racks on a turret_elevation turret "当前武器或武器组不可用"): what the crew weapon
 * discovery sees on the player's vehicle - each back end's weapons and whether it is present, each turret ring with its
 * elevation hubs and the contraptions under them, and every block there that looks like a launcher with the rack scan's
 * verdict. Read only. Written to chat and the log. Top-level.
 */
public final class CrewWeaponsDiag {
    private CrewWeaponsDiag() {}

    public static int run(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        if (!(p.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell() == null) {
            p.sendSystemMessage(Component.literal("[crew weapons] sit in a crew seat of the vehicle first"));
            return 0;
        }
        var level = p.serverLevel();
        Object ship = VsPhysics.shipAt(level, seat.seatCell());
        if (ship == null) {
            p.sendSystemMessage(Component.literal("[crew weapons] the seat is not on a VS ship"));
            return 0;
        }
        out.add("ship " + VsPhysics.shipId(ship) + ", seat role " + seat.seatRole());
        for (var b : CrewGun.backends()) {
            try {
                var ws = b.weapons(level, ship);
                out.add(String.format(Locale.ROOT, "backend %s: %d weapon(s)%s", b.getClass().getSimpleName(), ws.size(),
                        ws.isEmpty() ? "" : " " + ws.stream().limit(6).map(w -> w.id() + (w.backend().present(level, ship) ? "" : " [NOT present]")).toList()));
            } catch (RuntimeException e) {
                out.add("backend " + b.getClass().getSimpleName() + ": FAILED " + e);
            }
        }
        var rings = TurretGunPort.all(level, ship);
        out.add("turret rings: " + rings.size());
        for (var ring : rings) {
            var hubs = TurretBearings.bearings(ring).stream().filter(x -> x instanceof TurretElevationBlockEntity).toList();
            out.add(String.format(Locale.ROOT, " ring %s: trunnion gun %s, elevation hubs %d, ring part %s", ring.getBlockPos().toShortString(),
                    TurretGunPort.gun(ring) != null, hubs.size(), ring.part() != null));
            for (var source : CrewRackTurretBackend.sources(ring)) {
                var c = source.getContraption();
                if (c == null || c.getBlocks() == null) { out.add("  contraption (empty)"); continue; }
                out.add(String.format(Locale.ROOT, "  contraption %s: %d blocks", source.getClass().getSimpleName(), c.getBlocks().size()));
                int listed = 0;
                for (var e : c.getBlocks().entrySet()) {
                    var info = e.getValue();
                    if (info == null || info.state() == null || info.state().isAir()) continue;
                    String id = String.valueOf(BuiltInRegistries.BLOCK.getKey(info.state().getBlock()));
                    var be = c.presentBlockEntities.get(e.getKey());
                    var slot = com.yourname.radaraddon.LaserPodRackScan.classify(info.state(), c.anchor.offset(e.getKey()), be);
                    boolean looks = id.contains("missile") || id.contains("rack") || id.contains("launcher") || id.contains("pylon")
                            || id.contains("rocket") || id.contains("bomb") || id.contains("torpedo");
                    if (slot == null && !looks) continue;
                    if (listed++ >= 24) { out.add("   ..."); break; }
                    out.add("   " + id + " -> " + (slot == null ? "NOT a weapon slot" : "kind " + slot.kind() + (slot.loaded() ? " loaded x" + slot.count() : " empty")));
                }
            }
        }
        for (String s : out) p.sendSystemMessage(Component.literal("[crew weapons] " + s));
        com.mojang.logging.LogUtils.getLogger().info("[crew weapons]\n{}", String.join("\n", out));
        return 1;
    }
}
