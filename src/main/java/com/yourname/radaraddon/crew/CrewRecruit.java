package com.yourname.radaraddon.crew;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * CREW-P1: recruiting and dismissing our crew (card 3.2-1). The roster ({@link CrewRoster}) is updated in the same call as the
 * entity, so the two never disagree. Server thread only. Top-level.
 */
public final class CrewRecruit {
    private CrewRecruit() {}

    public static void recruit(ServerLevel level, ServerPlayer player) {
        CrewRoster roster = CrewRoster.get(level.getServer());
        long now = level.getGameTime();
        int code = CrewRules.recruitCode(now, roster.lastRecruit(player.getUUID()), roster.count(player.getUUID()));
        if (code != CrewRules.RECRUIT_OK) CrewSeats.log("recruit for %s refused: %s", player.getGameProfile().getName(), code == CrewRules.RECRUIT_FULL ? "full" : "cooldown");
        if (code == CrewRules.RECRUIT_FULL) {
            player.displayClientMessage(Component.translatable("crew.radaraddon.recruit_full", CrewRules.MAX_CREW_PER_PLAYER), true);
            return;
        }
        if (code == CrewRules.RECRUIT_COOLDOWN) {
            long left = (CrewRules.RECRUIT_COOLDOWN_TICKS - (now - roster.lastRecruit(player.getUUID())) + 19) / 20;
            player.displayClientMessage(Component.translatable("crew.radaraddon.recruit_cooldown", left), true);
            return;
        }
        Vec3 w = CrewSeats.worldPos(player);
        Vec3 at = w == null ? null : CrewSeats.stand(level, w.x + 1.5, w.y, w.z + 1.5);
        if (at == null && w != null) at = CrewSeats.stand(level, w.x - 1.5, w.y, w.z - 1.5);
        if (at == null) {
            CrewSeats.log("recruit for %s refused: no room", player.getGameProfile().getName());
            player.displayClientMessage(Component.translatable("crew.radaraddon.recruit_no_room"), true);
            return;
        }
        CrewMember m = CrewContent.CREW_MEMBER.create(level);
        if (m == null) return;
        m.setOwner(player.getUUID());
        m.moveTo(at.x, at.y, at.z, player.getYRot(), 0);
        int n = roster.add(player.getUUID(), m.getUUID(), now);
        m.setCustomName(Component.translatable("crew.radaraddon.name", n));
        level.addFreshEntity(m);
        CrewSeats.log("recruited %s for %s", m.getStringUUID(), player.getGameProfile().getName());
        player.displayClientMessage(Component.translatable("crew.radaraddon.recruited", m.getDisplayName()), true);
    }

    public static void dismiss(ServerPlayer owner, CrewMember m) {
        CrewRoster.get(owner.getServer()).remove(owner.getUUID(), m.getUUID());
        CrewVehicleData.get(owner.server).removeNpc(m.getUUID());
        if (m.level() instanceof ServerLevel level) CrewBoarding.end(level, m, null);
        owner.displayClientMessage(Component.translatable("crew.radaraddon.dismissed", m.getDisplayName()), true);
        m.discard();
    }
}
