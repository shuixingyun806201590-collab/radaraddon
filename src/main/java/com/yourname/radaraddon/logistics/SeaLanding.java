package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.campaign.LandingRules;
import com.yourname.radaraddon.campaign.LogisticsRoster;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import static com.yourname.radaraddon.campaign.LandingRules.WAVE_TICKS;

/** One server-owned deployment per carrier wave. The supply pool remains the only ledger. */
public final class SeaLanding {
    private SeaLanding() {}
    private static final String PICKUP = "seaPickup";
    private static final int[][] PADS = {{0,0},{12,0},{-12,0},{0,12},{0,-12},
            {12,12},{-12,12},{12,-12},{-12,-12},{24,0},{-24,0},{0,24},{0,-24}};

    public static boolean tick(ServerLevel level, UUID sponsor, int x, int z, int radius, int sx, int sz) {
        return scan(level, sponsor, x, z, radius, sx, sz, true);
    }

    /** Also covers a carrier cooling down with its last squad still fighting on this beach. */
    public static boolean participating(ServerLevel level, UUID sponsor, int x, int z, int radius, int sx, int sz) {
        return scan(level, sponsor, x, z, radius, sx, sz, false);
    }

    private static boolean friendly(ServerLevel level, SupplyPost post, UUID sponsor) {
        if (post.owner.equals(sponsor)) return true;
        if (!(level.getPlayerByUUID(sponsor) instanceof ServerPlayer commander)
                || !commander.isAlive() || commander.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(commander)) return false;
        return level.getPlayerByUUID(post.owner) instanceof ServerPlayer owner && commander.isAlliedTo(owner)
                || TaovAllyIff.isFriendlyPlayer(level, post.ship, commander);
    }

    static boolean available(SupplyPost p, SupplyUnit u) {
        return u.parked() && (u.type() == 0 || u.type() == 1) && SupplyRules.carrierAllows(u.model, true)
                && !u.roster.hasUUID("lease") && !u.roster.getBoolean("lost")
                && (!u.roster.hasUUID("unit") || (u.id.equals(u.roster.getUUID("unit"))
                && u.roster.hasUUID("owner") && p.owner.equals(u.roster.getUUID("owner"))
                && u.model.equals(u.roster.getString("model"))));
    }

    private static boolean scan(ServerLevel level, UUID sponsor, int x, int z, int radius, int sx, int sz, boolean launch) {
        if (sponsor == null || !PostSites.live(level) || !level.getServer().isSameThread()) return false;
        var book = SupplyBook.get(level);
        if (book.locked()) return false;
        long now = level.getGameTime();
        for (var post : book.posts.values()) {
            if (!post.sea() || post.pool.isEmpty() || !PostSites.carrierReady(level, post, true)) continue;
            Vec3 at = post.world(level);
            if (at == null || !LandingRules.inRange(at.x, at.z, x, z, radius, sx, sz) || !friendly(level, post, sponsor)) continue;
            if (launch && now < FastCd.deadline(level, post.nextLanding, WAVE_TICKS)) continue;
            int count = 0;
            for (var u : post.pool.values()) {
                if (available(post,u)) count++;
                if (!launch && (count > 0 || onBeach(u, sx, sz))) return true;
            }
            if (!launch || count == 0) continue;
            // Rotate failed candidates and pads. Never retry a whole stockpile of blueprints in one tick.
            int attempt = post.landingAttempt++;
            int index = Math.floorMod(attempt, count);
            for (var u : post.pool.values()) {
                if (!available(post,u) || index-- != 0) continue;
                Vec3 from = pad(level, sx, sz, attempt / count);
                if (from == null || !Supplies.launch(level, post, u, from, new Vec3(x + .5, from.y, z + .5))) break;
                launched(book, post, u, from, sx, sz, now);
                return true;
            }
        }
        return false;
    }

    static void launched(SupplyBook book, SupplyPost post, SupplyUnit u, Vec3 from, int sx, int sz, long now) {
        bind(u, from);
        var pickup = u.roster.getCompound(PICKUP);
        pickup.putInt("shoreX", sx);
        pickup.putInt("shoreZ", sz);
        // Several pairs of terminals may share one hull.
        for (var same : book.posts.values()) if (same.ship == post.ship) same.nextLanding = now + WAVE_TICKS;
        post.landingAttempt = 0;
        book.setDirty();
    }

    private static Vec3 pad(ServerLevel level, int sx, int sz, int attempt) {
        // Armor's exact footprint is checked by FriendlyArmorPad, foot squads by RemoteSquads.
        for (int i = 0; i < PADS.length; i++) {
            int[] offset = PADS[Math.floorMod(attempt + i, PADS.length)];
            int x = sx + offset[0], z = sz + offset[1];
            var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) continue;
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
            if (y < level.getMinBuildHeight() || y + 2 >= level.getMaxBuildHeight()) continue;
            BlockPos ground = new BlockPos(x, y, z);
            if (!level.getWorldBorder().isWithinBounds(ground) || !chunk.getFluidState(ground).isEmpty()
                    || chunk.getBlockState(ground).is(BlockTags.LEAVES) || !chunk.getBlockState(ground.above()).isAir()
                    || !chunk.getBlockState(ground.above(2)).isAir()) continue;
            return Vec3.atBottomCenterOf(ground.above());
        }
        return null;
    }

    // A pickup belongs to one sortie, never to a recycled slot or a subsequent radio order.
    static void bind(SupplyUnit u, Vec3 from) {
        var tag = new CompoundTag();
        tag.putUUID("lease", u.roster.getUUID("lease"));
        LogisticsRoster.position(tag, from);
        u.roster.put(PICKUP, tag);
        u.stay = true;
    }

    public static boolean deployed(CompoundTag state) {
        if (!state.hasUUID("lease")) return false;
        var tag = state.getCompound(PICKUP);
        return tag.hasUUID("lease") && state.getUUID("lease").equals(tag.getUUID("lease"));
    }

    static boolean onBeach(SupplyUnit u, int sx, int sz) {
        if (!deployed(u.roster) || !("ACTIVE".equals(u.state) || "RECALL".equals(u.state))) return false;
        var tag = u.roster.getCompound(PICKUP);
        return tag.contains("shoreX") && tag.contains("shoreZ") && tag.getInt("shoreX") == sx && tag.getInt("shoreZ") == sz;
    }

    static Vec3 pickup(SupplyPost p, SupplyUnit u) {
        var state = u.roster;
        if (!p.sea() || !deployed(state) || !state.hasUUID("owner") || !p.owner.equals(state.getUUID("owner"))
                || !state.hasUUID("unit") || !u.id.equals(state.getUUID("unit"))) return null;
        return LogisticsRoster.position(state.getCompound(PICKUP));
    }
}
