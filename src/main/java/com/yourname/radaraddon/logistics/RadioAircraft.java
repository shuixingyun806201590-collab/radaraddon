package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.radionet.AirSupportOps;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Server thread only. The caller supplies the requested loadout, never a roster ID or a pad. */
public final class RadioAircraft {
    private RadioAircraft() {}

    @FunctionalInterface
    public interface Launch {
        long start(UUID unit, UUID base, Vec3 pad);
    }

    public record Result(long sortie, String reason) {}

    public static Result dispatch(ServerPlayer player, String model, Vec3 target, Launch launch) {
        var post = RadioStock.nearest(player, model);
        var unit = RadioStock.first(post, model);
        if (unit == null) return new Result(0, "§e缺机，名下可用基地没有该型号的在库飞机");
        var level = player.serverLevel();
        var owner = player.getUUID();
        var book = SupplyBook.get(level);
        if (book.locked() || book.posts.get(post.id) != post || !RadioStock.eligible(level, post, owner, model)
                || unit.type() != 2 || post.pool.get(unit.id) != unit || !RadioStock.available(unit, model)
                || AirSupportOps.hull(level, owner, unit.id) != 0)
            return new Result(0, "§e基地或编制状态已变化，请重新选择");
        var pad = post.world(level, post.point(2));
        if (pad == null || !Double.isFinite(pad.lengthSqr())) return new Result(0, "§e基地起飞点不可用");

        // Reserve before invoking TAOV. A nested request must not see this aircraft as parked.
        unit.state = "ACTIVE";
        long sortie = 0;
        try {
            sortie = launch.start(unit.id, post.id, pad);
            if (sortie <= 0) return new Result(0, "§e基地起飞失败，请检查跑道上空和蓝图");
            Supplies.bindFlight(level, post, unit, sortie);
            unit.target = target;
            unit.stay = true;
            book.setDirty();
            return new Result(sortie, "");
        } finally {
            if (sortie <= 0 && AirSupportOps.hull(level, owner, unit.id) == 0) unit.state = "PARK";
        }
    }

    /** Use the owner of the exact slot, including a valid diversion after destruction of its home. */
    public static boolean recall(ServerPlayer player, UUID id, long sortie) {
        var book = SupplyBook.get(player.serverLevel());
        if (book.locked()) return false;
        var slot = AirSlot.find(book, player.getUUID(), id);
        if (slot == null) return false;
        var post = book.posts.get(slot.id());
        var unit = slot.pool().get(id);
        return post != null && unit != null && post.pool.get(id) == unit && post.owner.equals(player.getUUID())
                && unit.type() == 2 && unit.roster.getLong("sortie") == sortie
                && Supplies.order(player, book, post, "recall", id.toString()).isEmpty();
    }
}
