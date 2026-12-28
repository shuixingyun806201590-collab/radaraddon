package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.soldier.SquadCamp;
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
        // A virtual pickup has already closed its lease but still occupies the same radio request.
        return deployed(unit.roster) || (unit.roster.hasUUID(TICKET) && !unit.roster.hasUUID("lease")
                && ("RECALL".equals(unit.state) || !unit.stay && ("WAIT_STOCK".equals(unit.state) || "REARM".equals(unit.state))));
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

    static boolean withinRange(boolean carrier,Vec3 source,Vec3 rally) {
        if(source==null || !Double.isFinite(source.lengthSqr()))return false;
        return !carrier || Math.hypot(source.x-rally.x,source.z-rally.z)<=300;
    }

    private static SupplyPost nearest(ServerPlayer player,SupplyBook book,Vec3 rally) {
        var level=player.serverLevel();
        SupplyPost best=null;
        double distance=Double.POSITIVE_INFINITY;
        for(var candidate:book.posts.values()){
            if(!RadioStock.eligible(level,candidate,player.getUUID(),MODEL)||RadioStock.first(candidate,MODEL)==null)continue;
            var from=candidate.world(level);
            if(!withinRange(candidate.sea(),from,rally))continue;
            double d=from.distanceToSqr(rally);
            if(d<distance){distance=d;best=candidate;}
        }
        return best;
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

    /** A previous sortie must not erase later losses. Only a newly debited deployment consumes a request. */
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
            return retry(player,"§e队包已有增援班组 · 待补员保留，归队后再查");
        }
        // The clear deployment point can be 2–4 blocks to either side of the camp. A blocked doorway
        // must not shorten or extend the carrier's 300-block operating radius.
        var camp=SquadCamp.rally(level,owner);
        var post = nearest(player, book, camp!=null && camp.distanceToSqr(rally)<=36 ? camp : rally);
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
