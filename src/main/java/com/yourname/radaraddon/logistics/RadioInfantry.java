package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** A camp requests one existing unit. The stock ledger owns the deployment and its survivors. */
public final class RadioInfantry {
    private static final String MODEL = "infantry";
    private static final String TICKET = "radioInfantryLease";
    private static final String EMPTY = "§c附近 FOB/航母军营无可用步兵班组";

    private RadioInfantry() {}

    public static boolean deployed(CompoundTag roster) {
        return roster.hasUUID(TICKET) && roster.hasUUID("lease")
                && roster.getUUID(TICKET).equals(roster.getUUID("lease"));
    }

    private static boolean busy(SupplyUnit unit) {
        if (unit.type() != 0 || unit.parked()) return false;
        return deployed(unit.roster) || (!unit.stay && "REARM".equals(unit.state) && unit.roster.hasUUID(TICKET));
    }

    static boolean pending(SupplyBook book, UUID owner) {
        for (var post : book.posts.values()) {
            if (!owner.equals(post.owner)) continue;
            for (var unit : post.pool.values()) if (busy(unit)) return true;
        }
        for (var unit : book.stranded.values()) {
            if (busy(unit) && unit.roster.hasUUID("owner") && owner.equals(unit.roster.getUUID("owner"))) return true;
        }
        return false;
    }

    // Automatic service keeps the mission, while a new manual sortie has its own identity.
    static void launched(SupplyUnit unit) {
        if (unit.type() != 0 || !unit.roster.hasUUID(TICKET)) return;
        if (unit.stay) unit.roster.remove(TICKET);
        else unit.roster.putUUID(TICKET, unit.roster.getUUID("lease"));
    }

    static int members(SupplyUnit unit) {
        return unit.roster.contains("resting") ? unit.roster.getList("resting", 10).size()
                : SquadTemplate.common(unit.roster.getInt("squadLot")).size();
    }

    private static boolean retry(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.literal(reason), true);
        return false;
    }

    /** True once this batch of camp losses has been covered by a new or existing sortie. */
    public static boolean reinforce(ServerPlayer player, Vec3 rally, int room) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        var level = player.serverLevel();
        if (!PostSites.live(level) || !level.getServer().isSameThread() || rally == null
                || !Double.isFinite(rally.lengthSqr()) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(rally)))
            return false;
        var book = SupplyBook.get(level);
        if (book.locked()) return retry(player, EMPTY);
        var owner = player.getUUID();
        if (pending(book, owner)) {
            player.displayClientMessage(Component.literal("§a队包已有增援班组，未重复派出"), true);
            return true;
        }
        var post = RadioStock.nearest(player, MODEL);
        if (post == null || book.posts.get(post.id) != post || !RadioStock.eligible(level, post, owner, MODEL)) return retry(player, EMPTY);
        var unit = RadioStock.first(post, MODEL);
        if (unit == null || post.pool.get(unit.id) != unit || !RadioStock.available(unit, MODEL)
                || unit.roster.hasUUID("lease") || unit.roster.getBoolean("lost")) return retry(player, EMPTY);
        int size = members(unit);
        if (size == 0) return retry(player, EMPTY);
        if (room < size) return retry(player, "§e队包待命 · 没有足够的步兵编制空位");
        // Land units march from the barracks. A carrier supplies the safe shore rendezvous.
        Vec3 from = post.sea() ? rally : post.world(level, post.point(0));
        if (from == null || !Double.isFinite(from.lengthSqr()) || !Supplies.launch(level, post, unit, from, rally))
            return retry(player, "§e队包待命 · 班组暂时无法出营");
        unit.stay = true;
        unit.roster.putUUID(TICKET, unit.roster.getUUID("lease"));
        if (post.sea()) SeaLanding.bind(unit, from);
        book.setDirty();
        player.displayClientMessage(Component.literal("§a队包增援 · " + post.name() + " 已派出 1 班（" + size + " 人）"), true);
        return true;
    }
}
