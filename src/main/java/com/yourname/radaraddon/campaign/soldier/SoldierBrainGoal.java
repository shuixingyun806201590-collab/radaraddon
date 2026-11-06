package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.campaign.CampaignCiws;
import com.yourname.radaraddon.campaign.CampaignGepardGun;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.guidance.ir.IrCue;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * PL-016 S8: the soldier's one goal. Each tick it fills SoldierSense, steps SoldierBrain and carries out the result: the pose
 * (entity data), a path (vanilla GroundPathNavigation through streets, doors, stairs and steps; water and drops avoided by the
 * soldier's path maluses), the look, and the shot (SoldierFire). Expensive looks - target pick with line-of-sight rays, the
 * friendly-in-line check, cover search - run on SoldierPathBudget's distance cadence; path searches take from its per-tick budget;
 * a soldier far from every player does nothing. Top-level class (tick path); server thread.
 */
public final class SoldierBrainGoal extends Goal {
    /** A squad member counts as "at its point" this close (blocks, horizontal). */
    static final double AT_GOAL = 4.0;
    /** A goal farther than this is walked to through waypoints (the path search covers about the follow range). */
    static final double LEG = 40.0;
    static final double WALK = 1.0, RUN = 1.25;

    private final SiegeSoldier s;
    private SoldierBrain brain;
    private final SoldierSense sense = new SoldierSense();
    private Random rng;
    private SoldierWorld world;
    private long nextLook, nextPath;
    private int lastGo = -1;
    // target as of the last look
    private UUID person;
    private long ship;
    private Vec3 aim, lastSeen, shipRef;
    private int[] cover;
    private IrCue cue;

    public SoldierBrainGoal(SiegeSoldier s) {
        this.s = s;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return s.isAlive() && !s.level().isClientSide;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(s.level() instanceof ServerLevel l)) return;
        if (brain == null) {
            brain = new SoldierBrain(s.kind());
            rng = new Random(s.getUUID().getLeastSignificantBits() ^ s.getUUID().getMostSignificantBits());
            world = new SoldierWorld(l);
        }
        long now = l.getGameTime();
        double near = nearestPlayer(l);
        if (SoldierPathBudget.asleep(near)) {
            s.getNavigation().stop();
            s.setSoldierPose(SoldierPose.HOLD);
            return;
        }
        if (s.isInWater() && rng.nextFloat() < 0.8f) s.getJumpControl().jump();
        if (now >= nextLook) {
            nextLook = now + SoldierPathBudget.look(near);
            look(l);
        } else {
            follow(l);
        }
        boolean anti = SoldierKind.antiAir(brain.kind);
        if (anti && aim != null && brain.state == SoldierBrain.ENGAGE && brain.gun.shouldered() && now % 2 == 0) cue = SoldierFire.seek(l, s, aim, ship);
        if (aim == null) cue = null;

        sense.target = aim != null;
        sense.targetDist = aim == null ? 0 : s.getEyePosition().distanceTo(aim);
        sense.locked = cue != null;
        sense.goal = s.hasGoal;
        sense.atGoal = s.hasGoal && Math.hypot(s.getX() - s.goalX, s.getZ() - s.goalZ) <= AT_GOAL;
        sense.hurt = s.recentlyHurt();
        sense.coverNear = cover != null;
        Vec3 threat = aim != null ? aim : lastSeen;
        sense.inCover = threat != null && SoldierCover.covered(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), threat.x, threat.z);
        double[] aside = SiegeInfantry.aside(s);
        sense.yieldTank = aside != null;
        sense.moving = !s.getNavigation().isDone();
        brain.step(sense, rng);

        s.setSoldierPose(brain.pose);
        move(l, now, near, aside);
        face(threat);
        if (brain.fire) {
            Vec3 at = brain.suppress ? lastSeen : aim;
            if (at != null) {
                if (anti) {
                    if (!SoldierFire.launch(l, s, at, cue)) brain.gun.reload();
                    cue = null;
                } else {
                    SoldierFire.shoot(l, s, at, sense.moving, rng);
                }
            }
        }
        openDoor(l);
    }

    // ---------------- looking ----------------

    /** Target pick (SoldierTargets), friendly-in-line and cover, on the look cadence. */
    private void look(ServerLevel l) {
        int kind = brain.kind;
        double range = SoldierKind.RANGE[kind];
        Vec3 eye = s.getEyePosition();
        CampaignSavedData d = CampaignSavedData.get(l);
        List<SoldierContact> contacts = new ArrayList<>();
        List<Object> refs = new ArrayList<>();
        List<Vec3> points = new ArrayList<>();
        long keep = person != null ? bits(person) : ship;
        if (SoldierKind.antiAir(kind)) {
            CiwsVsTargeting.Aim a = CampaignCiws.pickAir(l, eye, ship, range);
            if (a != null) add(contacts, refs, points, new SoldierContact(SoldierContact.AIR, a.shipId(), a.dist(), clear(l, eye, a.pos(), a.shipId()), false), a.shipId(), a.pos());
        } else {
            for (ServerPlayer p : SoldierPlayers.of(l)) {
                if (!p.isAlive() || p.isSpectator() || CampaignIntel.playerShip(p) != 0) continue;
                Vec3 chest = chest(p);
                double dist = eye.distanceTo(chest);
                if (dist > range) continue;
                boolean prot = CampaignIntel.exempt(d, p);
                add(contacts, refs, points, new SoldierContact(SoldierContact.PERSON, bits(p.getUUID()), dist, !prot && clear(l, eye, chest, 0L), prot), p.getUUID(), chest);
            }
            CiwsVsTargeting.Aim a = CampaignCiws.pickGround(l, eye, ship, range * SoldierTargets.VEHICLE_SHARE);
            if (a != null) add(contacts, refs, points, new SoldierContact(SoldierContact.GROUND, a.shipId(), a.dist(), clear(l, eye, a.pos(), a.shipId()), false), a.shipId(), a.pos());
        }
        int pick = SoldierTargets.pick(kind, contacts, keep);
        person = null;
        ship = 0;
        aim = null;
        if (pick >= 0) {
            Object ref = refs.get(pick);
            aim = points.get(pick);
            lastSeen = aim;
            if (ref instanceof UUID u) person = u;
            else {
                ship = (Long) ref;
                var c = VsShipCache.get(l, ship);
                shipRef = c.isPresent() ? c.get().pos() : null;
            }
        }
        sense.friendlyInLine = aim != null && (soldierInLine(eye, aim) || CampaignGepardGun.friendlyInLine(l, eye, aim, ship > 0 ? ship : -1L));
        Vec3 threat = aim != null ? aim : lastSeen;
        boolean needCover = threat != null && !SoldierKind.antiAir(kind) && (s.recentlyHurt() || brain.gun.reloading());
        cover = needCover ? SoldierCover.find(world, s.getBlockX(), s.getBlockY(), s.getBlockZ(), threat.x, threat.z, s.hasGoal, s.goalX, s.goalZ) : null;
    }

    private static void add(List<SoldierContact> contacts, List<Object> refs, List<Vec3> points, SoldierContact c, Object ref, Vec3 at) {
        contacts.add(c);
        refs.add(ref);
        points.add(at);
    }

    /** Between looks: keep the chosen target's aim point current (a person who died or left, a hull gone, is dropped). */
    private void follow(ServerLevel l) {
        if (ship > 0) {
            var c = VsShipCache.get(l, ship);
            if (c.isEmpty() || c.get().pos() == null) { ship = 0; aim = null; return; }
            // keep the offset from the hull centre the look chose (closest point for a vehicle, centre for an aircraft)
            Vec3 now = c.get().pos();
            if (shipRef != null && aim != null) aim = aim.add(now.subtract(shipRef));
            shipRef = now;
            lastSeen = aim;
            return;
        }
        if (person == null) return;
        ServerPlayer p = l.getServer().getPlayerList().getPlayer(person);
        if (p == null || !p.isAlive() || p.level() != l || CampaignIntel.playerShip(p) != 0) { person = null; aim = null; return; }
        aim = chest(p);
        lastSeen = aim;
    }

    private static Vec3 chest(ServerPlayer p) {
        return p.position().add(0, p.getBbHeight() * 0.62, 0);
    }

    private static long bits(UUID u) {
        long b = u.getMostSignificantBits() ^ u.getLeastSignificantBits();
        return b == 0 ? 1 : b;
    }

    /** Clear line from eye to point: blocks and other hulls in between block it (the target's own hull does not). */
    private static boolean clear(ServerLevel l, Vec3 from, Vec3 to, long skipShip) {
        WorldShipRayHit hit = WorldShipRayClip.clip(l, from, to, skipShip);
        return hit == null || hit.miss() || hit.location() == null || hit.location().distanceToSqr(from) >= from.distanceToSqr(to) - 0.25;
    }

    /** Another soldier of the town stands within a metre of the line of fire, short of the target. */
    private boolean soldierInLine(Vec3 eye, Vec3 aim) {
        Vec3 d = aim.subtract(eye);
        double len = d.length();
        if (len < 1) return false;
        Vec3 u = d.scale(1 / len);
        for (SiegeSoldier o : SiegeInfantry.of(s.town())) {
            if (o == s || !o.isAlive()) continue;
            Vec3 r = o.position().add(0, 1, 0).subtract(eye);
            double along = r.dot(u);
            if (along < 0.5 || along > len) continue;
            if (r.subtract(u.scale(along)).lengthSqr() < 1.0) return true;
        }
        return false;
    }

    private double nearestPlayer(ServerLevel l) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (p.isSpectator()) continue;
            best = Math.min(best, Math.hypot(p.getX() - s.getX(), p.getZ() - s.getZ()));
        }
        return best;
    }

    // ---------------- moving ----------------

    private void move(ServerLevel l, long now, double near, double[] aside) {
        int go = brain.go;
        if (go == SoldierBrain.GO_NONE) {
            if (!s.getNavigation().isDone()) s.getNavigation().stop();
            lastGo = go;
            return;
        }
        boolean fresh = go != lastGo;
        if (!fresh && now < nextPath && !s.getNavigation().isDone()) return;
        if (!SoldierPathBudget.take(now)) return;
        double tx, ty, tz, speed;
        switch (go) {
            case SoldierBrain.GO_ASIDE:
                tx = aside[0]; tz = aside[1]; ty = s.getY(); speed = RUN;
                break;
            case SoldierBrain.GO_COVER:
                if (cover == null) { lastGo = -1; return; }
                tx = cover[0] + .5; ty = cover[1]; tz = cover[2] + .5; speed = RUN;
                break;
            default: {
                double dx = s.goalX - s.getX(), dz = s.goalZ - s.getZ(), dist = Math.hypot(dx, dz);
                double f = dist > LEG ? LEG / dist : 1;
                tx = s.getX() + dx * f; tz = s.getZ() + dz * f;
                ty = groundY(l, tx, tz);
                speed = dist > LEG ? RUN : WALK;
            }
        }
        nextPath = now + SoldierPathBudget.repath(near);
        lastGo = go;
        s.getNavigation().moveTo(tx, ty, tz, speed);
    }

    /** Ground under a point if its chunk is loaded and it is not a roof well above the soldier; else the soldier's own height. */
    private double groundY(ServerLevel l, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (l.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return s.getY();
        int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        return y > s.getY() + 6 ? s.getY() : y;
    }

    /** Turn the body to the threat while fighting (the art bakes the aim into the body; there is no separate head turn). */
    private void face(Vec3 threat) {
        boolean fighting = brain.state == SoldierBrain.ENGAGE || brain.state == SoldierBrain.RELOAD && threat != null && !sense.moving;
        if (!fighting || threat == null) return;
        s.getLookControl().setLookAt(threat.x, threat.y, threat.z, 30f, 30f);
        float yaw = (float) (Mth.atan2(threat.z - s.getZ(), threat.x - s.getX()) * Mth.RAD_TO_DEG) - 90f;
        s.setYRot(Mth.approachDegrees(s.getYRot(), yaw, 20f));
        s.yBodyRot = s.getYRot();
        s.yHeadRot = s.getYRot();
    }

    /** Opens a wooden door on the next path node (the path's door nodes; iron doors stay shut). */
    private void openDoor(ServerLevel l) {
        Path path = s.getNavigation().getPath();
        if (path == null || path.isDone()) return;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2); i++) {
            Node n = path.getNode(i);
            BlockPos at = new BlockPos(n.x, n.y + 1, n.z);
            if (s.distanceToSqr(at.getX() + .5, s.getY(), at.getZ() + .5) > 2.25) continue;
            for (BlockPos p : new BlockPos[]{at, at.below()}) {
                BlockState st = l.getBlockState(p);
                if (st.getBlock() instanceof DoorBlock door && DoorBlock.isWoodenDoor(st) && !st.getValue(DoorBlock.OPEN)) door.setOpen(s, l, st, p, true);
            }
        }
    }
}
