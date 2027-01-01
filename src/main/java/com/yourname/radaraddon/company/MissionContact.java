package com.yourname.radaraddon.company;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public record MissionContact(long id, String role, double x, double y, double z, long shipId, boolean radiating) {
    public static List<MissionContact> forPlayer(ServerPlayer player) {
        var data = CompanySavedData.get(player.server);
        CompanyProfile p = data.byPlayer(player.getUUID());
        if (p == null || p.activeMissionId == null || player.serverLevel() != player.server.overworld()) return List.of();
        var b = data.ledgers.get(p.activeMissionId);
        if (b == null || b.retired >= 0 || !player.getUUID().equals(b.owner)) return List.of();
        var contacts = new ArrayList<MissionContact>();
        for (var r : b.records) {
            if (r.dead() || r.state == MissionEntityState.PENDING || r.lost || contacts.size() >= 64) continue;
            contacts.add(new MissionContact(r.recordId.getLeastSignificantBits() | Long.MIN_VALUE, r.role,
                    r.pos.x, r.pos.y, r.pos.z, r.shipId, r.radar() && r.memory.getBoolean("emitting")));
        }
        return contacts;
    }
}
