package com.yourname.radaraddon.ai.ground.core;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ground.GroundOpticalSight;
import com.yourname.radaraddon.ai.ground.guards.NativeGunBoundary;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargetProvider;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargetRef;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.campaign.FilmMode;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import static com.yourname.radaraddon.ai.ground.core.GuardRetargetChecks.*;

/** Drives the actual core tick. Only the loaded world, ray and native turret are simulated. */
public final class FrontArmorChecks {
    private static final String ALLY = "provider:radaraddon:armor_support:h81";
    private static final String ENEMY = "campaignTank:h81:81";

    private static void setup(boolean home) {
        reset("n54");
        FilmMode.filming = false;
        FriendlyArmor.ally = home ? SELF : 81;
        GroundOpticalSight.cover = GroundOpticalSight.trench = GroundOpticalSight.low = false;
        GroundOpticalSight.missing = GroundOpticalSight.other = false;
        GroundOpticalSight.firstShot = 1000;
        UUID owner = player(-25, 20).getUUID();
        if (home) core.getPersistentData().values.put("SupportOwner", owner);
        core.getPersistentData().values.put("FrontSpawn", id());
        GroundIfvTargets.register(world, new GroundIfvTargetProvider() {
            public String id() { return "radaraddon:armor_support"; }
            public UUID ownerOfShip(ServerLevel level, long hull) {
                return (home ? hull == SELF : hull == 81) ? owner : null;
            }
            public long[] campaignHulls(ServerLevel l) { return home ? new long[]{81} : new long[0]; }
            public String campaignKey(ServerLevel l, long hull) { return home && hull == 81 ? "h81" : null; }
            public int collect(ServerLevel l, Vec3 p, double r, GroundIfvTargetRef[] out) {
                if (home) return 0;
                out[0] = GroundIfvTargetRef.ship("h81", owner, 81);
                return 1;
            }
            public GroundIfvTargetRef resolve(ServerLevel l, String key) {
                return home ? null : GroundIfvTargetRef.ship(key, owner, 81);
            }
        });
    }
    private static void expect(String key) {
        check(NativeGunBoundary.shotTargets.contains(key), "no authorized shot at "+key+" / "+NativeGunBoundary.shotTargets);
    }
    public static void main(String[] args) {
        for (boolean home : new boolean[]{true, false}) {
            String key = home ? ENEMY : ALLY;
            scenario(key+" close armor through infantry crowd", () -> {
                setup(home); hull(81, 46, 0);
                if (!home) {
                    var p = player(0, 18);
                    for (int i=0; i<48; i++) soldier(p, 4+(i%20), i%8);
                }
                run(0, 42); expect(key);
                check(NativeGunBoundary.shotTargets.stream().allMatch(key::equals), "person displaced armor");
            });
            scenario(key+" depressed parked gun sees from vehicle, waits for muzzle", () -> {
                setup(home); hull(81, 46, 0); GroundOpticalSight.trench = true;
                GroundOpticalSight.firstShot = 34;
                run(0, 33); aimed(key); check(NativeGunBoundary.fires==0, "fired through lip");
                tick(34); expect(key);
            });
            scenario(key+" hull centre masked, upper hull exposed", () -> {
                setup(home); hull(81, 46, 0); GroundOpticalSight.cover = true;
                run(0, 40); expect(key);
            });
            scenario(key+" too close to depress at low point, recovers on same hull", () -> {
                setup(home); hull(81, 24, 0); GroundOpticalSight.low = true;
                run(0, 42); expect(key);
            });
            scenario(key+" person blocking lane remains protected", () -> {
                setup(home); hull(81, 46, 0);
                var bystander = player(18, 0);
                run(0, 42); check(NativeGunBoundary.fires==0, "fired past protected bystander");
                bystander.pos = new Vec3(18, 12, 0);
                run(43, 49); expect(key);
            });
            scenario(key+" intermittent hull feed preserves native reload", () -> {
                setup(home); hull(81, 46, 0);
                NativeGunBoundary.cooldownTicks = 110;
                run(0, 42); expect(key); long due = NativeGunBoundary.lastShotAt + 110;
                world.visible = false; tick(43); world.visible = true; run(44, due-1);
                check(NativeGunBoundary.fires==1, "cooldown reset");
                tick(due); check(NativeGunBoundary.fires==2, "held despite complete reload");
            });
            scenario(key+" masked empty upper box, unrelated hull and full cover", () -> {
                setup(home); hull(81, 46, 0); GroundOpticalSight.cover = GroundOpticalSight.missing = true;
                run(0, 40); check(NativeGunBoundary.fires==0, "empty box");
                GroundOpticalSight.missing = false; GroundOpticalSight.other = true;
                run(41, 62); check(NativeGunBoundary.fires==0, "intervening hull");
                world.visible = false; GroundOpticalSight.other = false;
                run(63, 92); check(NativeGunBoundary.fires==0, "occluded");
            });
            scenario(key+" target turns allied just before release", () -> {
                setup(home); hull(81, 46, 0);
                NativeGunBoundary.onReady = () -> IffRegistry.FRIENDS.add(81L);
                run(0, 41); check(NativeGunBoundary.fires==0, "IFF changed");
            });
            scenario(key+" film observer remains hidden, front still engages", () -> {
                setup(home); FilmMode.filming = true;
                var viewer = player(5, 10);
                viewer.gameMode.mode = net.minecraft.world.level.GameType.SURVIVAL;
                run(0, 35); check(NativeGunBoundary.fires==0, "camera operator exposed");
                hull(81, 46, 0); run(36, 61); expect(key);
            });
            scenario(key+" hidden personal vehicle remains protected", () -> {
                setup(home); FilmMode.filming = true; FriendlyArmor.ally = 0;
                hull(81, 46, 0); run(0, 60);
                check(NativeGunBoundary.fires==0, "personal vehicle exposed");
            });
        }
        scenario("review progresses past three occluded hulls while tracking infantry", () -> {
            setup(false); var p=player(10, 12); soldier(p, 4, 0);
            run(0, 33); check(NativeGunBoundary.fires>0, "setup");
            for(int i=0;i<4;i++) {
                ship(91+i, 40+i*10, i<3 ? 15 : 0);
                if(i<3)world.blockedEnds.add(40+i*10);
            }
            run(34, 65); expect("ship:94");
        });
        scenario("refuse stationary alignment through a blocked muzzle", () -> {
            setup(false); hull(81, 46, 0);
            GroundOpticalSight.trench = true; run(0, 105);
            check(NativeGunBoundary.fires==0, "unobstructed roof sensor must not authorize a shot");
        });
        scenario("working infantry review does not repeat infantry broadphase", () -> {
            setup(false); var p=player(10, 12); soldier(p, 4, 0);
            NativeGunBoundary.ready = false;
            run(0, 33); int before = world.spatialQueries;
            run(34, 68); check(world.spatialQueries==before, "repeated infantry scan on armor review");
        });
        System.out.println("FrontArmorChecks scenarios="+scenarios+" assertions="+assertions+" failed="+failures);
        if (failures!=0) throw new AssertionError(failures);
    }
}
