package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.AiFeud;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.FilmMode;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierBody;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.Team;

import static com.yourname.radaraddon.ai.ground.ifv.GroundRelation.*;

/** A server-thread observer for one query only. Never cache a decision between sensing and firing. */
public final class GroundIff {
    static final UUID CONFLICT = new UUID(0, 0);
    final ServerLevel level;
    final long own;
    private final ServerPlayer commander;
    private final int side;
    private final Team team;
    private final ArenaSide arena;
    private java.util.Map<Long, UUID> pilots;
    private java.util.Set<Long> protectedSeats;

    private GroundIff(ServerLevel level, GroundHull hull, ServerPlayer commander) {
        this.level = level;
        this.own = hull.id();
        this.commander = commander;
        side = hull.side() != 0 ? hull.side() : commander != null ? 1 : 0;
        team = commander != null && commander.getTeam() != null ? commander.getTeam() : scoreboard(level, hull);
        arena = arena(own, commander);
    }

    static GroundIff observer(ServerLevel level, long own, UUID owner) {
        if (!VsPhysics.isLiveLevel(level) || own <= 0 || CONFLICT.equals(owner)) return null;
        GroundHull hull = GroundHull.read(level, own);
        ServerPlayer player = connected(level, owner);
        if (hull == null || owner != null && !assetOwner(level, player, own)) return null;
        return new GroundIff(level, hull, player);
    }

    public static GroundRelation entity(ServerLevel level, long own, LivingEntity entity) {
        return entity(level, own, GroundIfvTargets.sourceOwner(level, own), entity);
    }

    public static GroundRelation entity(ServerLevel level, long own, UUID owner, LivingEntity entity) {
        GroundIff iff = observer(level, own, owner);
        if (iff == null || entity == null || entity.level() != level) return NEUTRAL;
        Object ship = VsPhysics.entityShip(entity);
        if (ship != null) return VsPhysics.shipId(ship) == own ? FRIENDLY : NEUTRAL;
        return iff.entity(entity, null);
    }

    public static GroundRelation ship(ServerLevel level, long own, long other) {
        return ship(level, own, GroundIfvTargets.sourceOwner(level, own), other);
    }

    public static GroundRelation ship(ServerLevel level, long own, UUID owner, long other) {
        if (own > 0 && own == other) return FRIENDLY;
        GroundIff iff = observer(level, own, owner);
        return iff == null ? NEUTRAL : iff.ship(other);
    }

    GroundRelation ship(long other) {
        GroundHull hull = GroundHull.read(level, other);
        return hull == null ? NEUTRAL : ship(hull, owner(hull, null));
    }

    static UUID nativeOwner(LivingEntity entity) {
        if (entity instanceof Player) return entity.getUUID();
        // A front platoon id is not a player UUID.
        if (entity instanceof FriendlySoldier soldier) return soldier.onFront() ? null : soldier.owner();
        return entity instanceof OwnableEntity owned ? owned.getOwnerUUID() : null;
    }

    GroundRelation entity(LivingEntity entity, UUID claim) {
        if (entity.level() != level || !entity.isAlive() || entity.isRemoved()) return NEUTRAL;
        if (entity == commander) return FRIENDLY;
        if (entity instanceof Player && (!(entity instanceof ServerPlayer player)
                || !targetablePlayer(level, player))) return NEUTRAL;
        UUID owner = nativeOwner(entity);
        if (claim != null && owner != null && !claim.equals(owner)) return NEUTRAL;
        ServerPlayer player = connected(level, owner != null ? owner : claim);
        if (allied(entity) || player != entity && allied(player)) return FRIENDLY;
        if ((owner != null || claim != null) && !assetOwner(level, player, 0)) return NEUTRAL;
        if (entity instanceof FriendlySoldier soldier && !soldier.onFront() && owner == null) return NEUTRAL;
        int other = 0;
        if (entity instanceof SoldierBody unit) {
            other = switch (unit.side()) {
                case SoldierSide.FRIENDLY -> 1;
                case SoldierSide.ENEMY -> -1;
                default -> 0;
            };
        }
        return decide(other, entity.getTeam(), player, 0, claim != null && !(entity instanceof Player), false, entity instanceof Player);
    }

    /** Ownership metadata and actual pilots can identify an otherwise unmarked ship.
     * A nearby player inside an inflated world box cannot claim a neutral building. */
    UUID owner(GroundHull hull, UUID claim) {
        UUID owner = GroundIfvTargets.sourceOwner(level, hull.id());
        if (owner != null && claim != null && !owner.equals(claim)) return CONFLICT;
        // A seat can protect its occupant's vehicle even when a core already supplies its identity.
        if (pilots == null) {
            pilots = new java.util.HashMap<>();
            var players = level.players();
            if (players.size() <= GroundIfvTargets.MAX_PLAYER_CHECKS) for (var rider : players) {
                if (!rider.isPassenger() || !assetOwner(level, rider, 0)) continue;
                long id = VsPhysics.shipId(VsPhysics.seatedShip(rider));
                if (id <= 0) continue;
                pilots.merge(id, rider.getUUID(), (a, b) -> CONFLICT);
                if (rider.isCreative() && !CampaignIntel.engageCreative(level)) {
                    if (protectedSeats == null) protectedSeats = new java.util.HashSet<>();
                    protectedSeats.add(id);
                }
            }
        }
        if (owner != null || claim != null) return owner != null ? owner : claim;
        return hull.side() == 0 ? pilots.get(hull.id()) : null;
    }

    GroundRelation ship(GroundHull hull, UUID owner) {
        long id = hull.id();
        if (id == own) return FRIENDLY;
        boolean allied = IffRegistry.isFriend(level, own, id) || TaovAllyIff.isSameTeamOrAlly(level, own, id);
        ServerPlayer player = connected(level, owner);
        Team otherTeam = scoreboard(level, hull);
        allied = allied || allied(player) || team != null && team.isAlliedTo(otherTeam);
        if (!allied && (protectedSeats != null && protectedSeats.contains(id)
                || owner != null && (!assetOwner(level, player, id)
                    || player.isCreative() && !CampaignIntel.engageCreative(level)))) return NEUTRAL;
        return decide(hull.side(), otherTeam, player, id, owner != null && owner.equals(GroundIfvTargets.sourceOwner(level, id)), allied, true);
    }

    private GroundRelation decide(int otherSide, Team otherTeam, ServerPlayer player, long id, boolean asset, boolean allied, boolean playerOrHull) {
        ArenaSide opponent = arena(id, player);
        allied = allied || ArenaTeamRegistry.isAlly(arena, opponent);
        if (!allied && (arena == ArenaSide.SPEC || opponent == ArenaSide.SPEC)) return NEUTRAL;
        GroundRelation faction = sides(side, otherSide, allied);
        if (faction != NEUTRAL) return faction;
        if (ArenaTeamRegistry.isEnemy(arena, opponent) || id > 0 && AiFeud.active(level, own, id)) return HOSTILE;
        // Both ends must actually belong to teams. A failed ally lookup alone is never hostility.
        if (team != null && (otherTeam != null || player != null && player.getTeam() != null)) return HOSTILE;
        if (player != null) {
            // A hostile, uncommanded unit needs no campaign or player team. Do not extend this to pets.
            if (playerOrHull && side < 0 && commander == null && arena == ArenaSide.NONE && opponent == ArenaSide.NONE)
                return HOSTILE;
            String key = TaovFactionBridge.teamKey(player);
            boolean assigned = player.getTeam() != null || key != null && !key.isBlank() && !key.equals(player.getUUID().toString());
            boolean participant = FriendlyArmor.armorSide(level, own) != 0
                    && com.yourname.radaraddon.campaign.CampaignRuntime.enabled(level)
                    && !CampaignIntel.exempt(
                            com.yourname.radaraddon.campaign.CampaignSavedData.get(level),player);
            if (assigned || asset || participant) return sides(side, 1);
        }
        return NEUTRAL;
    }

    boolean allied(LivingEntity entity) {
        if (entity == null) return false;
        if (commander != null && (commander == entity || commander.isAlliedTo(entity))) return true;
        if (team != null && team.isAlliedTo(entity.getTeam())) return true;
        return entity instanceof ServerPlayer player && TaovAllyIff.isFriendlyPlayer(level, own, player);
    }

    private static Team scoreboard(ServerLevel level, GroundHull hull) {
        return hull.team().isBlank() ? null : level.getScoreboard().getPlayerTeam(hull.team());
    }

    private static ArenaSide arena(long ship, ServerPlayer player) {
        if (!ArenaTeamRegistry.isActive()) return ArenaSide.NONE;
        ArenaSide side = ArenaTeamRegistry.sideOfShipRaw(ship);
        return side != ArenaSide.NONE || player == null ? side : ArenaTeamRegistry.sideOfPlayerRaw(player.getUUID());
    }

    static ServerPlayer connected(ServerLevel level, UUID uuid) {
        if (uuid == null || CONFLICT.equals(uuid) || level.getServer() == null) return null;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(uuid);
        return player != null && player.serverLevel() == level ? player : null;
    }

    static boolean targetablePlayer(ServerLevel level, ServerPlayer player) {
        return assetOwner(level, player, 0) && (!player.isCreative() || CampaignIntel.engageCreative(level));
    }

    static boolean assetOwner(ServerLevel level, ServerPlayer player, long ship) {
        return player != null && !com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(player) && player.isAlive() && !player.isRemoved()
                && connected(level, player.getUUID()) == player && !player.isSpectator()
                && (!FilmMode.hidden(player) || ship > 0 && FriendlyArmor.frontAlly(level, ship))
                && (player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    || player.gameMode.getGameModeForPlayer() == GameType.CREATIVE);
    }
}
