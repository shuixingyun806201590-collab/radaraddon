package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.crew.CrewGun;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SCOPE-M1 (card 3.1.2 / 3.1.3): the glue of {@link ScopeAloneRules} for the lone scope packets ({@code CannonScopeFirePacket},
 * {@code CannonScopeSteerPacket}, {@code CannonScopeRangeZeroPacket}, {@code ModernCannonScopeActionPacket OP_LASE}; main
 * channel unchanged). The entry anchor is noted when a lone entry occupies a scope ({@link #anchor}); positions on a ship are
 * kept in shipyard coordinates and taken to the world at each check (TK-018 #10). A refusal drops the packet and logs one
 * line per player per 5 s. Server thread. Top-level.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE)
public final class ScopeAloneGuard {
    private ScopeAloneGuard() {}

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e) {
        clear();
    }

    private static final ScopeAloneRules RULES = new ScopeAloneRules();
    private static final Map<UUID, long[]> LOGGED = new ConcurrentHashMap<>();       // {tick of the last line, dropped since}
    static final long LOG_TICKS = 100;

    /**
     * A lone entry occupied the scope of {@code mount} from {@code anchor} (the scope block, or the mount for an item /
     * gunner-seat entry) - kept per (player, mount), review 8.6 C1.
     */
    public static void anchor(UUID player, BlockPos mount, BlockPos anchor) {
        if (player != null && mount != null && anchor != null) RULES.anchor(player, mount.asLong(), anchor.asLong());
    }

    /** One scope of the player released (an exit naming its position): that mount's anchor goes. */
    public static void release(UUID player, BlockPos mount) {
        if (player != null && mount != null) RULES.release(player, mount.asLong());
    }

    /** True = let the packet through. */
    public static boolean allow(ServerPlayer p, ServerLevel level, BlockPos mount, int kind) {
        if (p == null || level == null || mount == null) return false;
        UUID u = p.getUUID();
        boolean occupied = CannonScopeOccupancy.isOccupiedBy(level, mount, u);
        double dist = Double.NaN;
        Long ak = RULES.anchorFor(u, mount.asLong());                  // this gun's own anchor (C1)
        BlockPos a = ak == null ? null : BlockPos.of(ak);
        if (a != null) {
            Vec3 at = CannonScopeAttachments.ensureWorldCoords(level, a, Vec3.atCenterOf(a));
            Vec3 me = CampaignIntel.playerPos(p);
            if (at != null && me != null && !CannonScopeAttachments.looksShipyard(at) && !CannonScopeAttachments.looksShipyard(me)) dist = at.distanceTo(me);
        }
        int v = RULES.check(u, kind, level.getGameTime(), occupied, p.isAlive(), CrewGun.crewHolds(level, mount), dist);
        if (v == ScopeAloneRules.OK) return true;
        long now = level.getGameTime();
        long[] lg = LOGGED.computeIfAbsent(u, k -> new long[]{Long.MIN_VALUE / 2, 0});
        if (now - lg[0] >= LOG_TICKS || now < lg[0]) {
            RadarAddonMod.LOGGER.info("[ScopeGuard] drop {} why {} player {} mount {} dist {}{}", ScopeAloneRules.name(kind), v,
                    p.getGameProfile().getName(), mount.toShortString(), Double.isNaN(dist) ? "?" : String.format(java.util.Locale.ROOT, "%.1f", dist),
                    lg[1] > 0 ? " (" + lg[1] + " more dropped since)" : "");
            lg[0] = now;
            lg[1] = 0;
        } else {
            lg[1]++;
        }
        return false;
    }

    /**
     * Container run 11-18: a lone packet refused by its own occupancy check before reaching {@link #allow} (zero / lase from a
     * player who occupies nothing there) still logs its {@code [ScopeGuard] drop} line (acceptance 4.2 #2b).
     */
    public static void dropUnoccupied(ServerPlayer p, ServerLevel level, @Nullable BlockPos mount, int kind) {
        if (p == null || level == null) return;
        UUID u = p.getUUID();
        long now = level.getGameTime();
        long[] lg = LOGGED.computeIfAbsent(u, k -> new long[]{Long.MIN_VALUE / 2, 0});
        if (now - lg[0] >= LOG_TICKS || now < lg[0]) {
            RadarAddonMod.LOGGER.info("[ScopeGuard] drop {} why {} player {} mount {}{}", ScopeAloneRules.name(kind), ScopeAloneRules.NOT_OCCUPIED,
                    p.getGameProfile().getName(), mount == null ? "-" : mount.toShortString(), lg[1] > 0 ? " (" + lg[1] + " more dropped since)" : "");
            lg[0] = now;
            lg[1] = 0;
        } else {
            lg[1]++;
        }
    }

    /** Release / logout: the player's anchor and rates go. */
    public static void forget(@Nullable UUID player) {
        if (player == null) return;
        LOGGED.remove(player);
        RULES.forget(player);
    }

    /** Server stopping. */
    public static void clear() {
        LOGGED.clear();
        RULES.clear();
    }
}
