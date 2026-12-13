package com.yourname.radaraddon.ai.ground.ifv;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Opt-in bridge for other player-owned AI. Native FriendlySoldier/campaign infantry is already connected internally;
 * it does not consume a provider slot. No ambient TAOV fleet is scanned.
 * Register separately for each live ServerLevel; re-register after loading a world. All calls are on the server thread.
 * Implementations must read their existing ownership index only: no chunk loads, world scans, IO or spawning.
 * Ownership must describe a real player-owned unit, not merely an AI that happens to share a name/team.
 */
public interface GroundIfvTargetProvider {
    /** Stable namespaced id, e.g. "radaraddon:player_soldiers". */
    String id();

    /** Fill at most out.length identities near center and return the count; return -1 when more nearby units exist than fit.
     * A saturated/incomplete feed withholds fire instead of silently omitting a protected unit.
     * The caller clears and reuses this array.
     * Must include friendly/protected units too: the same feed supplies the per-shot friendly-fire veto.
     * Never retain the array or re-enter GroundIfvTargets from a callback. */
    int collect(ServerLevel level, Vec3 center, double reach, GroundIfvTargetRef[] out);

    /** Resolve current ownership/identity from the integration's index. Return null after removal, pooling or ownership loss. */
    GroundIfvTargetRef resolve(ServerLevel level, String key);

    /** Campaign support only. Ids and incarnation keys come from the campaign roster, never ambient hulls. */
    default long[] campaignHulls(ServerLevel level) { return new long[0]; }
    default String campaignKey(ServerLevel level, long shipId) { return null; }

    /** Null means this provider has no ownership claim. */
    default UUID ownerOfShip(ServerLevel level, long shipId) { return null; }
}
