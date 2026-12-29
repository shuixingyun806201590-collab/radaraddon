package com.yourname.radaraddon.logistics;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Shared read path for the HUD and the authoritative server-side dispatchers.
 * No reservation is made by viewing a radio. Callers must recheck at dispatch. */
public final class RadioStock {
    private RadioStock() {}

    static boolean eligible(ServerLevel level, SupplyPost p, UUID owner, String model) {
        if (p == null || owner == null || model == null || !owner.equals(p.owner) || !p.online()
                || !PostSites.live(level)) return false;
        int kind = SupplyRules.group(model);
        if (kind < 0 || kind == 2 && !p.airfield()) return false;
        if (p.sea()) return SupplyRules.carrierAllows(model, p.barracks != null)
                && (kind==2?PostSites.carrierReady(level,p,false):PostSites.groundReady(level,p));
        return kind==2||PostSites.groundReady(level,p);
    }

    static boolean available(SupplyUnit unit, String model) {
        return unit.parked() && !unit.roster.getBoolean("lost") && !unit.roster.hasUUID("lease")
                && (unit.model.equals(model) || "infantry".equals(model) && unit.type() == 0);
    }

    static SupplyUnit first(SupplyPost post, String model) {
        if (post != null) for (var u : post.pool.values()) if (available(u, model)) return u;
        return null;
    }

    private static SupplyBook book(ServerPlayer player) {
        if (player == null || player.isSpectator() || !player.isAlive()) return null;
        var level = player.serverLevel();
        if (!PostSites.live(level) || !level.getServer().isSameThread()) return null;
        var book = SupplyBook.get(level);
        return book.locked() ? null : book;
    }

    static SupplyPost nearest(ServerPlayer player, String model) {
        var book = book(player);
        if (book == null) return null;
        var level = player.serverLevel();
        SupplyPost best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var post : book.posts.values()) {
            if (!eligible(level, post, player.getUUID(), model) || first(post, model) == null) continue;
            var point = post.world(level);
            if (point == null) continue;
            double d = point.distanceToSqr(player.position());
            if (d < distance) {
                best = post;
                distance = d;
            }
        }
        return best;
    }

    /** Net order is fixed. One pass per refresh, never per render frame. */
    public static int[] counts(ServerPlayer player) {
        var totals = new int[7];
        var book = book(player);
        if (book == null) return totals;
        var level = player.serverLevel();
        for (var post : book.posts.values()) {
            if (!post.owner.equals(player.getUUID()) || !post.online()) continue;
            var point = post.world(level);
            if (point == null || !Double.isFinite(point.lengthSqr())) continue;
            boolean air = eligible(level, post, player.getUUID(), "ch53");
            boolean land = eligible(level, post, player.getUUID(), "infantry");
            for (var unit : post.pool.values()) {
                if (!available(unit, unit.model)) continue;
                int index = switch (unit.model) {
                    case "attack" -> 0;
                    case "fighter" -> 1;
                    case "rseji" -> 2;
                    case "ch53" -> 3;
                    case "infantry", "squad" -> 4;
                    case "n90m" -> 5;
                    case "il76" -> 6;
                    default -> -1;
                };
                if (index >= 0 && (index == 4 || index == 5 ? land : air
                        && (!post.sea() || SupplyRules.carrierAllows(unit.model, post.barracks != null)))) {
                    totals[index]++;
                }
            }
        }
        return totals;
    }

    public static int count(ServerPlayer player, String model) {
        var book = book(player);
        if (book == null) return 0;
        var level = player.serverLevel();
        int count = 0;
        for (var post : book.posts.values()) {
            if (!eligible(level, post, player.getUUID(), model)) continue;
            var point = post.world(level);
            if (point == null || !Double.isFinite(point.lengthSqr())) continue;
            for (var u : post.pool.values()) if (available(u, model)) count++;
        }
        return count;
    }
}
