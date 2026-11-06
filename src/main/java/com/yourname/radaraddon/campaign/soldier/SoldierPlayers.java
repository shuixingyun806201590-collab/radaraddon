package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S8: the real players of a level for the soldiers - spawn distance and reach, squad size, targets, contact, effects.
 * Fake players are left out (FarCoordEntityGuard.isForgeFakePlayer: Forge FakePlayer, TAOV's AiBoundFakePlayer seated on every
 * AI hull; user 11-06 log: "5 players near" in a one-player world turned a squad's spawn down). Top-level; server thread.
 */
public final class SoldierPlayers {
    private SoldierPlayers() {}

    public static List<ServerPlayer> of(ServerLevel l) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) if (!FarCoordEntityGuard.isForgeFakePlayer(p)) out.add(p);
        return out;
    }
}
