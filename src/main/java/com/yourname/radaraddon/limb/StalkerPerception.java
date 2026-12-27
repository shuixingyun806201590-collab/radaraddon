package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.FilmMode;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.BionicSignals;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.WeatherSample;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** One loaded hull, one transient sensor. Scans are staggered. Only verified, visible bodies reach the claw. */
final class StalkerPerception {
    private static final EntityTypeTest<net.minecraft.world.entity.Entity,SoldierMob> SOLDIERS =
            EntityTypeTest.forClass(SoldierMob.class);
    private final java.util.function.Predicate<SoldierMob> infantry = this::infantry;
    private static final int SCAN = 6, CANDIDATES = 12, MAX_SIGHT = 6, MAX_HULLS = 16;
    private final GroundIfvTarget[] feed = new GroundIfvTarget[CANDIDATES];
    private final ArrayList<SoldierMob> soldiers = new ArrayList<>(24);
    private final ArrayList<LivingEntity> squad = new ArrayList<>(3);
    private final ArrayList<WorldShipRayTarget> blockers = new ArrayList<>();
    private final WeatherSample weather = new WeatherSample();
    private ServerLevel world;
    private long last = Long.MIN_VALUE, own, hull;
    private UUID seated;
    private boolean team, isolated;
    private double rain, storm, haze, limit, best;
    private int sight, cursor, infantryCursor, playerCursor;
    private GroundIfvTarget contact;

    Vec3 target;
    LivingEntity prey;
    UUID marked, tracking;
    boolean bionic;
    private final boolean armorOnly;

    StalkerPerception() { this(false); }
    StalkerPerception(boolean armorOnly) {
        this.armorOnly=armorOnly;
        this.bionic=armorOnly;
    }

    void update(ServerLevel level, Object ship, Vec3 origin, boolean friendly, StalkerSense s) {
        long id = VsPhysics.shipId(ship);
        s.visible = s.player = s.heavy = s.frontFire = s.covered = s.isolated = s.priority = s.infantry = false;
        s.targetId = -1;
        s.range = Double.POSITIVE_INFINITY;
        s.rain = s.storm = s.nukeHaze = 0;
        if (!VsPhysics.isLiveLevel(level) || id <= 0 || origin == null || !Double.isFinite(origin.lengthSqr())) {
            clear();
            world = null;
            return;
        }
        long now = level.getGameTime();
        boolean reset = level != world || own != id || team != friendly || now != last+1;
        if (reset) clear();
        world = level; own = id; team = friendly; last = now;
        boolean scan = reset || Math.floorMod(now+own,SCAN)==0;
        if (!armorOnly && (reset || Math.floorMod(now+own,20)==0)) weather(level,origin);
        s.rain = rain; s.storm = storm; s.nukeHaze = haze;
        limit = armorOnly ? StalkerGunAim.SEARCH : StalkerSensorRules.vision(rain,storm,haze);

        LivingEntity previous = prey;
        long previousHull = hull;
        GroundIfvTarget ref = contact;
        UUID rider=seated;
        clear();
        best = Double.POSITIVE_INFINITY;
        sight = MAX_SIGHT;
        // Refresh all ownership, game mode and line-of-sight permissions even between searches.
        // A nearer soldier stepping out must not redirect the claw mid-grab. Never keep a stale
        // position. Range, LOS, side and player protections are tested from scratch each tick.
        UUID focus=tracking!=null ? tracking : marked;
        if (focus!=null && level.getEntity(focus) instanceof LivingEntity live)
            body(level,ship,origin,live,null,s);
        if (prey==null && rider!=null && level.getEntity(rider) instanceof ServerPlayer p) {
            mounted(level,ship,origin,p,s);
        } else if (prey==null && ref != null) {
            GroundIfvTarget fresh = GroundIfvTargets.refresh(level,own,origin,limit,ref);
            if (fresh != null) consider(level,ship,origin,fresh,s);
        } else if (prey==null && previous != null && !previous.getUUID().equals(focus)) {
            body(level,ship,origin,previous,null,s);
        } else if (prey==null && previousHull > 0) {
            armor(level,origin,previousHull,null,s);
        }
        if (scan && (prey==null || !prey.getUUID().equals(focus))) {
            if (best>=0) best *= .65; // keep a clear contact unless another is substantially closer
            search(level,ship,origin,s);
        }
        if (target == null) return;
        s.range = origin.distanceTo(target);
        s.visible = true;
        s.heavy = hull > 0;
        s.player = prey instanceof ServerPlayer;
        s.infantry = prey instanceof SoldierMob;
        s.priority = bionic && prey!=null && (prey.getUUID().equals(marked) || BionicSignals.shaken(prey));
        s.targetId = prey != null ? prey.getId() : -2-Math.floorMod(Long.hashCode(hull),Integer.MAX_VALUE-1);
        s.frontFire = s.heavy || facingFire(origin,prey);
        if (prey != null && (scan || prey != previous)) isolated = alone(level,origin,prey);
        s.isolated = prey != null && isolated;
    }

    private void clear() {
        target = null;
        prey = null;
        contact = null;
        seated = null;
        hull = 0;
    }

    /** A distant marked target must not mask a soldier directly under the front pads. */
    boolean beneath(ServerLevel level,Object ship,Vec3 origin) {
        if (prey!=null && below(level,ship,origin,prey)) return true;
        if (Math.floorMod(last+own,3)!=0) return false;
        squad.clear();
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class),new AABB(origin,origin).inflate(6,14,6),
                e->e.isAlive() && !e.isPassenger() && (e instanceof ServerPlayer || e instanceof SoldierMob),squad,12);
        boolean found=false;
        for (var e:squad) if (e!=prey && below(level,ship,origin,e)) { found=true; break; }
        squad.clear();
        return found;
    }

    private boolean below(ServerLevel level,Object ship,Vec3 origin,LivingEntity e) {
        return Math.abs(origin.y-e.getY())<=13 && e.position().subtract(origin).horizontalDistanceSqr()<36
                && mayHold(level,ship,team,e) && clearTo(level,origin,e.getBoundingBox().getCenter(),0);
    }

    private boolean infantry(SoldierMob mob) {
        return mob.isAlive() && StalkerSensorRules.infantry(bionic,team,mob.side(),
                !bionic && mob instanceof FriendlySoldier && mob.onFront());
    }

    private void search(ServerLevel level, Object ship, Vec3 origin, StalkerSense s) {
        if (!team) {
            // The IFV's distant-vehicle policy can classify a pedestrian beside a moving limb
            // as a rider for 100 ticks. For a melee grab, require actual seat/deck contact instead.
            var players = level.players();
            int n = players.size();
            if (level.getServer().isPvpAllowed() && n>0) {
                int checks = Math.min(n,GroundIfvTargets.MAX_PLAYER_CHECKS);
                int i=0;
                for (; i<checks && sight>4; i++) {
                    var p=players.get((playerCursor+i)%n);
                    if (bionic && p.isPassenger()) mounted(level,ship,origin,p,s);
                    else if (!armorOnly) body(level,ship,origin,p,null,s);
                }
                playerCursor = (playerCursor+i)%n;
            }
            int count = GroundIfvTargets.gatherNearest(level,own,origin,limit,feed);
            // Rotate past a row of hidden units instead of spending every sight ray on the same wall.
            int start = count == 0 ? 0 : Math.floorMod(cursor,count);
            for (int i=0; i<count && sight>2; i++) consider(level,ship,origin,feed[(start+i)%count],s);
            cursor = start+3;
            Arrays.fill(feed,null);
        }
        if (!armorOnly) searchInfantry(level,ship,origin,s);
        searchHulls(level,origin,s);
    }

    private void searchInfantry(ServerLevel level,Object ship,Vec3 origin,StalkerSense s) {
        // A support spider has no IFV owner lease. Front soldiers also use platoon ids instead of player ids.
        // Limit this second feed to the opposite native side and never reinterpret an arbitrary mob as infantry.
        AABB area = new AABB(origin,origin).inflate(limit);
        soldiers.clear();
        level.getEntities(SOLDIERS,area,infantry,soldiers,24);
        int count = soldiers.size();
        for (int i=0; i<count && sight>1; i++) {
            body(level,ship,origin,soldiers.get((infantryCursor+i)%count),null,s);
        }
        infantryCursor = count==0 ? 0 : (infantryCursor+4)%count;
        soldiers.clear();
    }

    private void searchHulls(ServerLevel level,Vec3 origin,StalkerSense s) {
        // The explicit front/campaign armor index also knows driverless active tanks.
        int checks = 0;
        for (Object other : VsPhysics.rayShips(level,origin.add(-limit,-limit,-limit),origin.add(limit,limit,limit))) {
            if (checks++>=MAX_HULLS || sight<=0) break;
            long id = VsPhysics.shipId(other);
            if (id>0 && id!=own && id!=hull) armor(level,origin,id,null,s);
        }
    }

    private void consider(ServerLevel level, Object ship, Vec3 origin, GroundIfvTarget ref, StalkerSense s) {
        if (ref.shipId()>0) {
            if (!ref.fromProvider()) {
                var rider = ref.owner()==null ? null : level.getServer().getPlayerList().getPlayer(ref.owner());
                if (!level.getServer().isPvpAllowed() || !survival(level,rider)
                        || VsPhysics.shipId(VsPhysics.entityShip(rider))!=ref.shipId()) return;
            }
            armor(level,origin,ref.shipId(),ref,s);
        } else if (!armorOnly && ref.entityUuid()!=null && level.getEntity(ref.entityUuid()) instanceof SoldierMob entity) {
            body(level,ship,origin,entity,bionic ? null : ref,s);
        }
    }

    private void mounted(ServerLevel level,Object ship,Vec3 origin,ServerPlayer p,StalkerSense s) {
        if (p.distanceToSqr(origin)>limit*limit || !p.isPassenger() || !hostileBody(level,ship,team,p)) return;
        long id=VsPhysics.shipId(VsPhysics.seatedShip(p));
        if (id>0) armor(level,origin,id,null,s,p.getUUID());
    }

    long hull() { return hull; }
    UUID rider() { return seated; }
    GroundIfvTarget contact() { return contact; }

    // Unknown ships stay neutral. Only a current seat, an IFV lease or a registered faction is authority.
    boolean hostile(ServerLevel level,long id,GroundIfvTarget ref,UUID rider) {
        if (id<=0 || id==own || TaovAllyIff.isAircraft(level,id)) return false;
        if (bionic) return com.yourname.radaraddon.ai.ground.ifv.GroundIff.ship(level,own,id)
                ==com.yourname.radaraddon.ai.ground.ifv.GroundRelation.HOSTILE;
        int side=FriendlyArmor.armorSide(level,id);
        return StalkerSensorRules.armor(team,side,rider!=null || ref!=null && ref.shipId()==id,
                IffRegistry.isFriend(level,own,id) || TaovAllyIff.isSameTeamOrAlly(level,own,id));
    }

    private void armor(ServerLevel level, Vec3 origin, long id, GroundIfvTarget ref, StalkerSense s) {
        armor(level,origin,id,ref,s,null);
    }

    private void armor(ServerLevel level,Vec3 origin,long id,GroundIfvTarget ref,StalkerSense s,UUID rider) {
        if (!hostile(level,id,ref,rider)) return;
        Object other = VsPhysics.loadedShipById(level,id);
        AABB box = other == null ? null : VsPhysics.worldBounds(other);
        if (box==null || box.distanceToSqr(origin)>Math.min(best,limit*limit) || sight--<=0) return;
        Vec3 delta=box.getCenter().subtract(origin);
        Vec3 end=origin.add(delta.normalize().scale(Math.min(limit,delta.length()+2)));
        WorldShipRayHit hit=trace(level,origin,end);
        if (hit==null || hit.shipId()!=id || hit.miss()) return;
        Vec3 pos=bionic ? hit.location() : box.getCenter();
        double d=pos.distanceToSqr(origin);
        if (!(d<best && d<=limit*limit)) return;
        best = d; hull = id; seated=rider; contact = ref; prey = null; target = pos;
        s.covered = false;
    }

    private void body(ServerLevel level, Object ship, Vec3 origin, LivingEntity entity, GroundIfvTarget ref, StalkerSense s) {
        Vec3 center = entity.getBoundingBox().getCenter();
        double d = center.distanceToSqr(origin);
        if (!(d<=limit*limit) || !mayHold(level,ship,team,entity)) return;
        double score=StalkerSensorRules.priority(d,entity.getUUID().equals(marked),bionic && BionicSignals.shaken(entity));
        if (!(score<best) || sight--<=0) return;
        boolean covered = !clearTo(level,origin,center,0);
        if (covered && !clearTo(level,origin,entity.getEyePosition(),0)) return;
        best = score; hull = 0; seated=null; contact = ref; prey = entity; target = covered ? entity.getEyePosition() : center;
        s.covered = covered;
    }

    /** Check again while carrying. A change of seat, team or player mode revokes the grip. */
    static boolean mayHold(ServerLevel level, Object ship, boolean friendly, LivingEntity entity) {
        return entity!=null && !entity.isPassenger() && VsPhysics.entityShip(entity)==null
                && hostileBody(level,ship,friendly,entity);
    }

    static boolean mayExtract(ServerLevel level,Object ship,boolean friendly,LivingEntity entity,long victim) {
        return victim>0 && entity!=null && entity.isPassenger() && VsPhysics.shipId(VsPhysics.seatedShip(entity))==victim
                && hostileBody(level,ship,friendly,entity);
    }

    private static boolean hostileBody(ServerLevel level,Object ship,boolean friendly,LivingEntity entity) {
        if (!VsPhysics.isLiveLevel(level) || ship==null || entity.level()!=level
                || !entity.isAlive() || entity.isRemoved() || entity.isSpectator() || entity.isInvulnerable()) return false;
        long own = VsPhysics.shipId(ship);
        ServerPlayer player = entity instanceof ServerPlayer p ? p : null;
        int side = entity instanceof SoldierMob mob ? mob.side() : SoldierSide.NONE;
        if (own<=0 || player==null && side==SoldierSide.NONE) return false;
        UUID owner = ShipCores.ownerOf(level,own);
        ServerPlayer commander = owner==null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (owner!=null && (owner.equals(entity.getUUID()) || commander!=null && commander.isAlliedTo(entity)
                || entity instanceof FriendlySoldier soldier && owner.equals(soldier.owner()))) return false;
        // The native S50 infantry search does not require an IFV vehicle lease. Preserve the
        // employer's IFF veto for regular squads. A trench platoon has no player employer.
        if (!friendly && entity instanceof FriendlySoldier unit && !unit.onFront()
                && unit.owner()!=null && StalkerCore.bound(own)!=null) {
            ServerPlayer leader=level.getServer().getPlayerList().getPlayer(unit.owner());
            if (leader!=null && leader.serverLevel()==level && (TaovAllyIff.isFriendlyPlayer(level,own,leader)
                    || commander!=null && commander.isAlliedTo(leader))) return false;
        }
        boolean protectedBody = player!=null && (!survival(level,player) || TaovAllyIff.isFriendlyPlayer(level,own,player));
        boolean mayHarm = player==null || owner==null || commander!=null && commander.serverLevel()==level
                && commander.isAlive() && !commander.isSpectator() && commander.canHarmPlayer(player);
        return StalkerSensorRules.person(friendly,player!=null,side,protectedBody,
                entity.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES),
                level.getServer().isPvpAllowed(),mayHarm);
    }

    private static boolean survival(ServerLevel level, ServerPlayer p) {
        return p!=null && p.serverLevel()==level && p.isAlive() && !p.isRemoved() && !(p instanceof FakePlayer)
                && level.getServer().getPlayerList().getPlayer(p.getUUID())==p
                && !p.isCreative() && !p.isSpectator() && !FilmMode.hidden(p)
                && p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL;
    }

    private boolean alone(ServerLevel level, Vec3 origin, LivingEntity entity) {
        if (!(entity instanceof SoldierMob soldier)) return false; // players always get the separate feint
        squad.clear();
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class),entity.getBoundingBox().inflate(5),
                e -> e!=entity && e.isAlive() && !e.isPassenger() && (e instanceof SoldierMob mob && mob.side()==soldier.side()
                        || soldier.side()==SoldierSide.FRIENDLY && e instanceof ServerPlayer p && survival(level,p)),squad,3);
        boolean alone = true;
        for (LivingEntity mob : squad) {
            if (clearTo(level,origin,mob.getEyePosition(),0)) { alone=false; break; }
        }
        squad.clear();
        return alone;
    }

    private static boolean facingFire(Vec3 origin, LivingEntity body) {
        boolean armed = body instanceof SoldierMob soldier ? soldier.burstPending() || soldier.grenadeThrowActive()
                : body.isUsingItem() || body.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
        if (!armed) return false;
        Vec3 line = origin.subtract(body.getEyePosition());
        return body.getLookAngle().dot(line) > .85*line.length();
    }

    /** The same chunk-grid and strict shipyard completeness checks as GroundTacSight.
     * Skip the spider's own voxels only. Trimming to its full AABB can erase a wall beside a bent limb. */
    boolean clearTo(ServerLevel level, Vec3 from, Vec3 to, long intended) {
        var hit=trace(level,from,to);
        return hit!=null && StalkerSensorRules.clear(true,hit.miss(),hit.shipId(),intended);
    }

    WorldShipRayHit trace(ServerLevel level, Vec3 from, Vec3 to) {
        if (!ChunkLineLoaded.all(from.x,from.z,to.x,to.z,(x,z) -> level.getChunkSource().getChunkNow(x,z)!=null)) return null;
        blockers.clear();
        for (var ship : VsPhysics.rayShips(level,from,to)) {
            long id = VsPhysics.shipId(ship);
            if (id==own) continue;
            if (blockers.size()>=MAX_HULLS) {
                blockers.clear();
                return null;
            }
            blockers.add(new WorldShipRayTarget(ship,id,VsPhysics.worldBounds(ship)));
        }
        try (ShipRayQuery ignored = ShipRayQuery.open()) {
            var result = WorldShipRayClip.clipMunition(level,from,to,own,blockers);
            return result.complete() ? result.hit() : null;
        } finally {
            blockers.clear();
        }
    }

    private void weather(ServerLevel level, Vec3 at) {
        if (RegionalWeatherAccess.enabled(level)) {
            RegionalWeatherAccess.sample(level,0,at.x,at.z,weather);
            rain = StalkerSensorRules.unit(weather.rain);
            storm = StalkerSensorRules.unit(weather.storm)*rain;
        } else {
            rain = StalkerSensorRules.unit(level.getRainLevel(1));
            storm = StalkerSensorRules.unit(level.getThunderLevel(1));
        }
        haze = 0;
        if (level.dimension()!=Level.OVERWORLD) return;
        var data = CampaignSavedData.get(level);
        if (!data.enabled) return;
        // Mirror the client's strongest active disc, not the permanent tactical exclusion zones.
        for (int i=0; i<Math.min(data.ruins.size(),data.ruinUntil.size()); i++) {
            Vec3 disc = data.ruins.get(i);
            haze = Math.max(haze,StalkerSensorRules.fallout(at.x-disc.x,at.z-disc.z,disc.y,data.ruinUntil.get(i)-data.clock));
        }
    }
}
