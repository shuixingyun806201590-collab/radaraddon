package com.yourname.radaraddon.ai.ground.ifv;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.PlayLevelSoundEvent;

/** Production hearing logic with explicit stateful player/world/event boundaries; API tested separately with genuine Forge. */
public final class HearingChecks {
    private static int checks, serial;
    private static MinecraftServer server;
    private static ServerLevel level;
    private static ServerPlayer player;
    private static final Vec3 OBSERVER = new Vec3(0, 1, 0);
    private static void expect(boolean yes, String why) { checks++; if (!yes) throw new AssertionError(why); }
    private static UUID id() { return new UUID(93, ++serial); }
    private static ServerPlayer add(ServerLevel world, double x, double z) {
        ServerPlayer p = new ServerPlayer(world, id()); p.pos = new Vec3(x, 0, z); world.add(p); return p;
    }
    private static void reset() {
        GroundIfvHearing.clearAll(); server = new MinecraftServer(); level = new ServerLevel("a", server); level.time = 100;
        player = add(level, 10.25, 3.7);
    }
    private static GroundIfvTarget target(ServerPlayer p) {
        return new GroundIfvTarget(p.shipId == 0 ? "player:"+p.getUUID() : "ship:"+p.shipId, p.getUUID(), p.shipId,
                p.shipId == 0 ? p.getUUID() : null, "", "", p.pos.add(0, .9, 0), Vec3.ZERO, .3);
    }
    private static GroundIfvNoise listen() { return GroundIfvHearing.listen(level, target(player), OBSERVER, level.time); }
    private static void sound(ServerPlayer p, float volume) { GroundIfvHearing.atEntity(new PlayLevelSoundEvent.AtEntity(p, volume)); }

    public static void main(String[] args) {
        reset();
        expect(listen() == null, "quiet never-seen player revealed");
        sound(player, .79f); expect(listen() == null, "quiet sound reveals player");
        sound(player, Float.NaN); sound(player, Float.POSITIVE_INFINITY); sound(player, -1);
        expect(listen() == null, "non-finite or negative volume creates contact");
        PlayLevelSoundEvent.AtEntity canceled = new PlayLevelSoundEvent.AtEntity(player, 1);
        canceled.cancel = true; GroundIfvHearing.atEntity(canceled);
        expect(listen() == null, "canceled sound creates contact");
        PlayLevelSoundEvent.AtEntity silent = new PlayLevelSoundEvent.AtEntity(player, 1);
        silent.silent = true; GroundIfvHearing.atEntity(silent);
        expect(listen() == null, "event with removed sound creates contact");
        LivingEntity nearby = new LivingEntity(level, id()); nearby.pos = player.pos;
        GroundIfvHearing.atEntity(new PlayLevelSoundEvent.AtEntity(nearby, 5));
        expect(listen() == null, "nearby non-player sound attributed to player");
        sound(player, 1);
        GroundIfvNoise noise = listen();
        expect(noise != null, "explicit player's loud sound was not heard");
        expect(noise.point().equals(new Vec3(11, .5, 3)), "sound location is not the fixed two-metre grid snapshot");
        expect(noise.heardAt() == 100 && noise.radius() == 24 && noise.shipId() == 0, "wrong event-time/radius/identity");
        player.pos = new Vec3(16.9, 0, 9.1); level.time = 110; sound(player, 2);
        expect(listen().equals(noise), "rate-limited source moved/refreshed prior sound");
        level.time = 119; expect(listen().equals(noise), "polling reads hidden player position");
        level.time = 120; sound(player, 2);
        expect(listen().heardAt() == 120 && listen().point().equals(new Vec3(17, .5, 9)), "fresh sound after throttle not captured");
        expect(listen().radius() == 48, "volume-scaled finite radius wrong");
        level.time = 159; expect(listen() != null, "sound expires before 40 ticks");
        level.time = 160; expect(listen() == null, "sound persists at 40 ticks");

        reset(); sound(player, 100);
        noise = listen(); expect(noise != null && noise.radius() == 64, "loud sound radius unbounded");
        expect(GroundIfvHearing.listen(level, target(player), noise.point().add(64.01, 0, 0), level.time) == null,
                "sound heard beyond capped radius");
        expect(GroundIfvHearing.listen(level, target(player), noise.point().add(64, 0, 0), level.time) != null,
                "sound at radius boundary lost");
        GroundIfvTarget npc = new GroundIfvTarget("infantry:"+id(), player.getUUID(), 0, id(), "", "", player.pos, Vec3.ZERO, .3);
        expect(GroundIfvHearing.listen(level, npc, OBSERVER, level.time) == null, "player sound attributed to nearby infantry");
        GroundIfvTarget external = new GroundIfvTarget("provider:test:x", player.getUUID(), 0, id(), "test:units", "x", player.pos, Vec3.ZERO, .3);
        expect(GroundIfvHearing.listen(level, external, OBSERVER, level.time) == null, "player sound attributed to provider NPC");
        player.shipId = 17;
        expect(listen() == null, "old foot sound follows player boarding a hull");
        level.time = 120; sound(player, 1); expect(listen() != null && listen().shipId() == 17, "hull sound lost identity");
        player.shipId = 0; expect(listen() == null, "old hull sound follows dismounted player");

        for (GameType mode : new GameType[]{GameType.CREATIVE, GameType.SPECTATOR, GameType.ADVENTURE}) {
            reset(); sound(player, 1); expect(listen() != null, "precondition: valid sound");
            player.gameMode.mode = mode; expect(listen() == null, mode+" still uses old sound");
            GroundIfvHearing.clearAll(); sound(player, 1); player.gameMode.mode = GameType.SURVIVAL;
            expect(listen() == null, mode+" recorded an exempt sound");
        }
        reset(); sound(player, 1); player.alive = false; expect(listen() == null, "dead player retains sound contact");
        reset(); sound(player, 1); player.removed = true; expect(listen() == null, "removed player retains sound contact");
        reset(); sound(player, 1); level.remove(player); expect(listen() == null, "offline player retains sound contact");
        reset(); sound(player, 1); player.world = new ServerLevel("b", server); expect(listen() == null, "other-world player retains sound contact");
        reset(); FakePlayer fake = new FakePlayer(level, id()); fake.pos = player.pos; level.add(fake); sound(fake, 1);
        expect(GroundIfvHearing.listen(level, target(fake), OBSERVER, level.time) == null, "fake-player pilot heard as real player");
        reset(); level.live = false; sound(player, 1); expect(listen() == null, "fake level produced sound contact");

        reset(); player.sprinting = true; player.grounded = true;
        for (long tick = 100; tick < 140; tick += 4) { level.time = tick; expect(listen() == null, "stationary sprint flag reveals through wall"); }
        reset(); player.sprinting = true; player.grounded = true;
        expect(listen() == null, "first sample reveals running without actual displacement");
        level.time = 104; player.pos = player.pos.add(.4, 0, 0);
        expect(listen() != null, "nearby grounded running displacement was not heard");
        noise = listen(); player.pos = player.pos.add(2, 0, 0); level.time = 108;
        expect(listen().equals(noise), "running polls bypass per-source sound rate limit");
        reset(); player.sprinting = true; player.grounded = true; expect(listen() == null, "first motion sample");
        level.time = 104; player.pos = player.pos.add(50, 0, 0); expect(listen() == null, "teleport produced nearby footsteps");
        reset(); player.sprinting = true; player.grounded = true; player.crouching = true;
        expect(listen() == null, "crouching baseline"); level.time = 104; player.pos = player.pos.add(1, 0, 0);
        expect(listen() == null, "crouching motion revealed player");
        reset(); player.sprinting = true; player.grounded = false;
        expect(listen() == null, "airborne baseline"); level.time = 104; player.pos = player.pos.add(1, 0, 0);
        expect(listen() == null, "airborne motion produced footsteps");
        reset(); player.sprinting = true; player.grounded = true; player.pos = new Vec3(30, 0, 0);
        expect(listen() == null, "far-running baseline"); level.time = 104; player.pos = player.pos.add(1, 0, 0);
        expect(listen() == null, "running cue heard beyond 24 metres");

        reset(); player.sprinting = true; player.grounded = true;
        Vec3 farObserver = new Vec3(100, 1, 0);
        expect(listen() == null, "near listener's first running sample");
        expect(GroundIfvHearing.listen(level, target(player), farObserver, 100) == null, "distant listener hears first sample");
        level.time = 104; player.pos = player.pos.add(.4, 0, 0);
        expect(listen() != null, "distant listener erased near listener's running sample");
        expect(GroundIfvHearing.listen(level, target(player), farObserver, 104) == null, "motion sampled globally became globally audible");
        reset(); player.sprinting = true; player.grounded = true;
        GroundIfvHearing.listen(level, target(player), farObserver, 100); listen();
        level.time = 104; player.pos = player.pos.add(.4, 0, 0);
        expect(GroundIfvHearing.listen(level, target(player), farObserver, 104) == null, "far-first observer hears near cue");
        expect(listen() != null, "far-first polling breaks near running detection");
        reset(); player.sprinting = true; player.grounded = true; listen();
        level.time = 104; player.pos = player.pos.add(.4, 20, 0);
        expect(listen() == null, "vertical teleport accepted as a near running cue");

        reset(); sound(player, 1); level.time = 99;
        expect(listen() == null, "world time rollback retains future sound");
        reset(); sound(player, 1); GroundIfvHearing.clear(level); expect(listen() == null, "world unload retains hearing cache");
        sound(player, 1); GroundIfvHearing.clearAll(); expect(listen() == null, "server stop retains hearing cache");
        reset(); sound(player, 1); ServerLevel second = new ServerLevel("b", server); second.time = 100;
        ServerPlayer other = add(second, 12, 0); sound(other, 1); GroundIfvHearing.clear(level);
        expect(GroundIfvHearing.listen(second, target(other), OBSERVER, 100) != null, "clearing one world discarded another's sound");

        reset(); ServerPlayer first = player; sound(first, 1); ServerPlayer last = null;
        for (int i = 1; i <= 128; i++) { last = add(level, 10, 0); sound(last, 1); }
        expect(GroundIfvHearing.listen(level, target(first), OBSERVER, 100) != null, "source-cap overflow removed existing sound");
        expect(GroundIfvHearing.listen(level, target(last), OBSERVER, 100) == null, "source cache exceeds 128 entries");
        level.time = 140; sound(last, 1);
        expect(GroundIfvHearing.listen(level, target(last), OBSERVER, 140) != null, "expired entries prevented new real sound");
        System.out.println("{\"suite\":\"production-hearing-policy\",\"checks\":"+checks+",\"status\":\"PASS\"}");
    }
}
