package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Controlled boundary tests, not a booted game. All throw/attack decisions are production code. */
public final class GrenadeAdapterChecks {
    private static int checks, scenarios;
    private static final List<String> failures = new ArrayList<>();

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static void scenario(String name, Runnable test) {
        scenarios++;
        try { test.run(); System.out.println("PASS " + name); }
        catch (Throwable failure) {
            failures.add(name + ": " + failure);
            System.out.println("FAIL " + name + ": " + failure);
            failure.printStackTrace(System.out);
        }
    }

    private static final class Fixture {
        final ServerLevel level = new ServerLevel();
        final SoldierMob thrower = new SoldierMob(level);
        final ServerPlayer enemy = new ServerPlayer(level);
        final SoldierSquad squad = new SoldierSquad();
        final SoldierGrenadeAttack attack = new SoldierGrenadeAttack(thrower);

        Fixture(double range) {
            SoldierPathBudget.allowed = true;
            SoldierContent.GRENADE = new Object();
            thrower.setPos(0, 0, 0);
            enemy.setPos(0, 0, range);
            level.add(thrower); level.add(enemy);
            level.solids.add(new AABB(-200, -1, -200, 200, 0, 200));
        }

        Vec3 chest() { return enemy.position().add(0, enemy.getBbHeight() * 0.62, 0); }
        SoldierGrenadePlan plan() { return SoldierGrenadeThrow.plan(level, thrower, enemy, chest()); }
        void start(long now) {
            attack.observe(enemy.getUUID(), chest(), now);
            attack.tick(level, squad, now, true, false);
            require(thrower.grenadeState().active(), "normal action must begin at " + now);
            require(level.spawned.isEmpty(), "windup does not spawn");
        }
        void step(long now) { attack.tick(level, squad, now, true, false); }
        SoldierMob friend(double x, double y, double z) {
            SoldierMob friend = new SoldierMob(level);
            friend.setPos(x,y,z); level.add(friend); return friend;
        }
    }

    private static void released(Fixture f) {
        require(f.level.spawned.size() == 1, "one grenade spawned at release");
        require(f.thrower.grenadeState().ammo() == 1, "one grenade spent only after spawn");
        require(f.thrower.grenadeState().released(), "authoritative released state");
        require(((SoldierGrenadeEntity) f.level.spawned.get(0)).owner == f.thrower, "real thrower is owner");
    }

    private static void cancelBeforeRelease(String name, Consumer<Fixture> mutate) {
        scenario(name, () -> {
            Fixture f = new Fixture(20);
            f.start(0);
            f.step(17);
            require(f.level.spawned.isEmpty(), "no early release");
            mutate.accept(f);
            f.step(18);
            require(!f.thrower.grenadeState().active(), "invalid release cancels action");
            require(f.thrower.grenadeState().ammo() == 2, "cancel preserves inventory");
            require(f.level.spawned.isEmpty(), "cancel spawns nothing");
            require(!f.squad.grenades.busy(18), "cancel returns squad reservation");
        });
    }

    public static void main(String[] args) {
        scenario("ordinary air and solid ground range sweep", () -> {
            List<Double> rejected = new ArrayList<>();
            for (double range = 8; range <= 28; range += 0.5) {
                Fixture f = new Fixture(range);
                SoldierGrenadePlan plan = f.plan();
                if (plan == null) rejected.add(range);
                else {
                    require(plan.from.distanceToSqr(SoldierGrenadeThrow.releasePoint(f.thrower)) < 1e-12, "same hand origin");
                    require(Math.hypot(plan.landing.x-plan.aim.x, plan.landing.z-plan.aim.z) <= 2.5, "landing within tolerance");
                }
            }
            System.out.println("RANGE rejected=" + rejected);
            // A 0.6m target capsule can be hit before a center exactly 8m away;
            // retain the production conservative safety decision at that edge.
            for (double range : rejected) require(range < 9, "clear stationary ground target rejected at " + range);
            for (int range : new int[]{10,16,20,24,28}) require(new Fixture(range).plan() != null, "normal plan exists at " + range);
        });

        scenario("low arc selected first on clear ground", () -> {
            SoldierGrenadePlan plan = new Fixture(20).plan();
            require(plan != null, "clear plan exists");
            double angle = Math.toDegrees(Math.atan2(plan.velocity.y, Math.hypot(plan.velocity.x, plan.velocity.z)));
            require(Math.abs(angle - 35) < 1e-8, "default is 35 degree arc");
        });

        scenario("high arc clears a wall blocking low arc", () -> {
            Fixture f = new Fixture(20);
            f.level.solids.add(new AABB(-2,0,9,2,6,10));
            SoldierGrenadePlan plan = f.plan();
            require(plan != null, "55 degree arc clears six meter wall");
            double angle = Math.toDegrees(Math.atan2(plan.velocity.y, Math.hypot(plan.velocity.x, plan.velocity.z)));
            require(Math.abs(angle-55) < 1e-8, "fallback arc is high");
        });

        scenario("tall early wall rejects both arcs", () -> {
            Fixture f = new Fixture(20);
            f.level.solids.add(new AABB(-3,0,8,3,30,9));
            require(f.plan() == null, "early wall does not count as a safe landing");
        });

        scenario("fluid crossing refuses unchanged air solve", () -> {
            Fixture f = new Fixture(20);
            f.level.fluids.add(new AABB(-3,0,8,3,30,9));
            require(f.plan() == null, "water/lava cannot use air arc");
            require(f.level.fluidRays > 0, "fluid boundary was evaluated");
        });

        scenario("unloaded path and blast boundary fail closed", () -> {
            Fixture bounds = new Fixture(20);
            Vec3 normal = new Vec3(160, 64, -320);
            require(SoldierGrenadeWorld.finite(normal), "ordinary finite world position accepted");
            require(SoldierGrenadeWorld.loaded(bounds.level,normal,normal.add(0,0,20),1), "loaded ordinary world segment accepted");
            Vec3 shipyard = new Vec3(2.8e7, 64, 0);
            require(!SoldierGrenadeWorld.finite(shipyard), "VS shipyard coordinates rejected at initial boundary");
            require(!SoldierGrenadeWorld.loaded(bounds.level,shipyard,shipyard.add(0,0,20),1), "VS shipyard segment rejected even with present facade chunks");
            Fixture path = new Fixture(20);
            path.level.getChunkSource().missing.add("0,0");
            require(path.plan() == null, "unloaded path rejects");
            require(path.level.solidRays == 0, "loaded guard runs before solid world clip");
            Fixture blast = new Fixture(20);
            blast.level.getChunkSource().missing.add("-1,1");
            require(blast.plan() == null, "missing edge beside blast rejects");
            require(blast.level.spawnAttempts == 0, "unavailable geometry never spawns");
            Fixture fake = new Fixture(20);
            fake.level.live = false;
            require(fake.plan() == null, "non-live world refuses access");
        });

        scenario("solid hand obstruction refuses release", () -> {
            Fixture f = new Fixture(20);
            Vec3 hand = SoldierGrenadeThrow.releasePoint(f.thrower);
            f.level.solids.add(new AABB(hand.x-.13,hand.y-.13,hand.z-.13,hand.x+.13,hand.y+.13,hand.z+.13));
            require(f.plan() == null, "grenade cannot originate inside wall");
        });

        scenario("target and protected identities", () -> {
            Fixture f = new Fixture(20);
            require(SoldierGrenadeThrow.target(f.level,f.thrower,f.enemy.getUUID()) == f.enemy, "hostile real player accepted");
            f.enemy.creative = true;
            require(SoldierGrenadeThrow.target(f.level,f.thrower,f.enemy.getUUID()) == null, "creative rejected");
            f.enemy.creative = false; f.enemy.ship = 1;
            require(SoldierGrenadeThrow.target(f.level,f.thrower,f.enemy.getUUID()) == null, "ship player rejected");
            f.enemy.ship = 0; f.enemy.exempt = true;
            require(SoldierGrenadeThrow.target(f.level,f.thrower,f.enemy.getUUID()) == null, "campaign exemption rejected");
            f.enemy.exempt = false;
            SoldierMob friend = f.friend(0,0,20);
            require(SoldierGrenadeThrow.target(f.level,f.thrower,friend.getUUID()) == null, "same side rejected");
            friend.side = SoldierSide.FRIENDLY;
            require(SoldierGrenadeThrow.target(f.level,f.thrower,friend.getUUID()) == friend, "opposite soldier accepted");
            LivingEntity pet = new LivingEntity(f.level); pet.setPos(0,0,20); f.level.add(pet);
            require(SoldierGrenadeThrow.target(f.level,f.thrower,pet.getUUID()) == null, "pet/crew/noncombatant rejected");
            var fake = new net.minecraftforge.common.util.FakePlayer(f.level); f.level.add(fake);
            require(SoldierGrenadeThrow.target(f.level,f.thrower,fake.getUUID()) == null, "fake player rejected");
            f.thrower.side = SoldierSide.FRIENDLY;
            require(SoldierGrenadeThrow.target(f.level,f.thrower,f.enemy.getUUID()) == null, "friendly soldier protects player");
        });

        scenario("friendly in blast area blocks both arcs", () -> {
            Fixture f = new Fixture(20);
            require(f.plan() != null, "initial clear plan");
            f.friend(0,0,17);
            require(f.plan() == null, "friendly near destination rejects");
        });

        scenario("moving friendly sweeps across mid-flight arc", () -> {
            Fixture f = new Fixture(20);
            SoldierMob friend = f.friend(5,3,9);
            // A narrow ceiling disables high arc so this isolates the low arc's
            // moving-body check, away from the blast safety area.
            f.level.solids.add(new AABB(-2,6,0,2,7,18));
            SoldierGrenadePlan stationary = f.plan();
            require(stationary != null, "stationary friendly off the arc is safe");
            friend.setDeltaMovement(new Vec3(-.4,0,0));
            Vec3 at = stationary.from, velocity = stationary.velocity;
            for (int tick=1; tick<11; tick++) {
                at = at.add(velocity);
                velocity = velocity.scale(SoldierGrenadeBallistics.DRAG).add(0,-SoldierGrenadeBallistics.GRAVITY,0);
            }
            AABB swept = friend.getBoundingBox().inflate((double)0.3F)
                    .expandTowards(friend.getDeltaMovement().scale(11)).inflate(.2);
            require(swept.contains(at), "tick 11 swept friendly bounds contain segment origin");
            require(swept.clip(at,at.add(velocity)).isEmpty(), "real MC AABB clip has no entry hit when segment starts inside");
            require(f.plan() == null, "predicted crossing blocks the path");
        });

        scenario("authoritative release at tick 18, never twice, recovery owns gate", () -> {
            Fixture f = new Fixture(20); f.start(0);
            for (int tick=1;tick<18;tick++) f.step(tick);
            require(f.level.spawned.isEmpty(), "17 ticks still in hand");
            f.step(18); released(f);
            require(f.squad.grenades.owns(f.thrower.getUUID(),18), "successful release retains owner during follow-through");
            for (int tick=18;tick<32;tick++) f.step(tick);
            require(f.level.spawned.size() == 1, "duplicate callback and recovery never duplicate projectile");
            require(f.squad.grenades.busy(31), "smoke remains blocked during recovery");
            f.step(32);
            require(!f.thrower.grenadeState().active(), "action recovers at 32 ticks");
            require(!f.squad.grenades.busy(32), "reservation released after recovery");
            require(!f.squad.grenades.reserve(java.util.UUID.randomUUID(),40), "actual toss preserves squad cooldown after clear");
        });

        cancelBeforeRelease("target died before release", f -> f.enemy.alive = false);
        cancelBeforeRelease("target vanished before release", f -> f.level.entities.remove(f.enemy.getUUID()));
        cancelBeforeRelease("target became creative before release", f -> f.enemy.creative = true);
        cancelBeforeRelease("target became passenger before release", f -> f.enemy.passenger = true);
        cancelBeforeRelease("target became exempt before release", f -> f.enemy.exempt = true);
        cancelBeforeRelease("target moved to another world before release", f -> f.enemy.changeWorld(new ServerLevel()));
        cancelBeforeRelease("target became allied before release", f -> f.enemy.allied = true);
        cancelBeforeRelease("target boarded ship before release", f -> f.enemy.ship = 1);
        cancelBeforeRelease("friend enters landing area during preparation", f -> f.friend(0,0,18));
        cancelBeforeRelease("wall appears during preparation", f -> f.level.solids.add(new AABB(-3,0,8,3,30,9)));
        cancelBeforeRelease("water appears during preparation", f -> f.level.fluids.add(new AABB(-3,0,8,3,30,9)));
        cancelBeforeRelease("required chunk unloads during preparation", f -> f.level.getChunkSource().missing.add("0,1"));
        cancelBeforeRelease("kit removed before release", f -> f.thrower.kit = false);

        scenario("spawn failure does not spend inventory or charge squad cooldown", () -> {
            Fixture f = new Fixture(20); f.start(0); f.level.spawnAllowed = false; f.step(18);
            require(f.level.spawnAttempts == 1 && f.level.spawned.isEmpty(), "single rejected spawn attempt");
            require(f.thrower.grenadeState().ammo() == 2, "failed insertion preserves ammunition");
            require(!f.thrower.grenadeState().active(), "failed insertion cancels pose");
            require(f.level.sounds == 0, "no throw sound for failed insertion");
            require(f.squad.grenades.reserve(java.util.UUID.randomUUID(),19), "failed throw does not start squad cooldown");
        });

        scenario("inventory empties after two successful throws", () -> {
            Fixture f = new Fixture(20); f.start(0); f.step(18); released(f); f.step(32);
            f.attack.observe(f.enemy.getUUID(),f.chest(),260);
            f.step(260);
            require(f.thrower.grenadeState().active(), "second throw after personal cooldown begins");
            f.step(278); f.step(292);
            require(f.level.spawned.size() == 2 && f.thrower.grenadeState().ammo() == 0, "exactly two grenade inventory");
            f.attack.observe(f.enemy.getUUID(),f.chest(),600); f.step(600); f.step(618);
            require(f.level.spawned.size() == 2 && !f.thrower.grenadeState().active(), "exhausted kit never starts or spawns");
        });

        scenario("same squad blocks another carrier until shared cooldown expires", () -> {
            Fixture f = new Fixture(20); f.start(0); f.step(18); f.step(32);
            SoldierMob second = f.friend(3,0,0);
            SoldierGrenadeAttack attack = new SoldierGrenadeAttack(second);
            attack.observe(f.enemy.getUUID(),f.chest(),40);
            attack.tick(f.level,f.squad,40,true,false);
            require(!second.grenadeState().active(), "another carrier cannot bypass 120 tick squad gap");
            attack.observe(f.enemy.getUUID(),f.chest(),140);
            attack.tick(f.level,f.squad,140,true,false);
            require(second.grenadeState().active(), "squad becomes available after actual release cooldown");
            attack.tick(f.level,f.squad,158,true,false);
            require(f.level.spawned.size() == 2, "second carrier eventually throws");
        });

        scenario("no stale observation, budget denial or smoke overlap", () -> {
            Fixture stale = new Fixture(20);
            stale.attack.observe(stale.enemy.getUUID(),stale.chest(),0); stale.step(80);
            require(!stale.thrower.grenadeState().active(), "expired own observation cannot start");
            Fixture budget = new Fixture(20);
            SoldierPathBudget.allowed = false;
            budget.attack.observe(budget.enemy.getUUID(),budget.chest(),0); budget.step(0);
            require(!budget.thrower.grenadeState().active() && !budget.squad.grenades.busy(0), "budget denial returns reservation");
            Fixture smoke = new Fixture(20);
            smoke.attack.observe(smoke.enemy.getUUID(),smoke.chest(),0);
            smoke.attack.tick(smoke.level,smoke.squad,0,true,true);
            require(!smoke.thrower.grenadeState().active(), "smoke excludes grenade start");
            Fixture interrupted = new Fixture(20); interrupted.start(0);
            interrupted.attack.tick(interrupted.level,interrupted.squad,18,false,false);
            require(interrupted.level.spawned.isEmpty() && interrupted.thrower.grenadeState().ammo() == 2, "permission interruption does not release");
        });

        System.out.println("RESULT scenarios="+scenarios+" assertions="+checks+" failures="+failures.size());
        if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
    }
}
