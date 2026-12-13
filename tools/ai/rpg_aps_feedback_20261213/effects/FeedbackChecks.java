package com.yourname.radaraddon.bread.fx;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.bread.block.SingleUsePanel;
import com.yourname.radaraddon.bread.entity.ShrapnelEntity;
import com.yourname.radaraddon.bread.hardkill.BreadApsEngage;
import com.yourname.radaraddon.bread.hardkill.BreadApsThreats;
import com.yourname.radaraddon.bread.procedures.PortableRpgHeExplode;
import com.yourname.radaraddon.bread.procedures.PortableRpgHeatExplode;
import com.yourname.radaraddon.bread.rpg.BreadRpgBlockBreak;
import com.yourname.radaraddon.bread.rpg.BreadRpgTerminal;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

public final class FeedbackChecks {
    private static int checks;
    private static final Vec3 IMPACT = new Vec3(100.25, 64.5, -300.75);

    private static void check(boolean result, String why) {
        checks++;
        if (!result) throw new AssertionError(why);
    }

    private static ServerPlayer player(ServerLevel level, Vec3 raw, Vec3 actual) {
        ServerPlayer p = new ServerPlayer(level); p.at = raw; p.viewer = actual; level.players.add(p); return p;
    }

    private static long particles(ServerPlayer p) {
        return p.connection.sent.stream().filter(x -> x instanceof ClientboundLevelParticlesPacket).count();
    }

    private static long sounds(ServerPlayer p) {
        return p.connection.sent.stream().filter(x -> x instanceof ClientboundSoundPacket).count();
    }

    private static void reset() {
        BreadMissileVsSafety.own = false; SingleUsePanel.absorb = false; SingleUsePanel.consumed = 0;
        BreadRpgBlockBreak.calls = 0; BlastWorldPoint.missing = false; BlastWorldPoint.transformed = null;
        ActiveMissileIndex.removed = 0; MissileChaseChunkSupport.destroyed = 0; BreadApsThreats.kills = 0;
    }

    private static void transport() {
        reset(); ServerLevel l = new ServerLevel();
        ServerPlayer close = player(l, IMPACT.add(31, 0, 0), null);
        ServerPlayer distant = player(l, IMPACT.add(600, 0, 0), null);
        ServerPlayer edge = player(l, IMPACT.add(768, 0, 0), null);
        ServerPlayer outside = player(l, IMPACT.add(768.01, 0, 0), null);
        ServerPlayer seated = player(l, new Vec3(28_000_000, 64, 28_000_000), IMPACT.add(100, 0, 0));
        ServerPlayer nan = player(l, new Vec3(Double.NaN, 0, 0), null);
        ServerPlayer otherDimension = player(new ServerLevel(), IMPACT, null); l.players.add(otherDimension);
        BreadCombatEffects.particles(l, ParticleTypes.FLASH, IMPACT, 1, 0, 0, 0, 0);
        for (ServerPlayer p : new ServerPlayer[]{close, distant, edge, seated}) {
            check(particles(p) == 1, "bounded long-distance burst must reach real world viewer");
            ClientboundLevelParticlesPacket packet = (ClientboundLevelParticlesPacket) p.connection.sent.get(0);
            check(packet.overrideLimiter(), "client distance limiter must also be bypassed");
            check(packet.x() == IMPACT.x && packet.y() == IMPACT.y && packet.z() == IMPACT.z, "packet must retain exact world burst point");
            check(packet.count() == 1, "particle count must be retained");
        }
        for (ServerPlayer p : new ServerPlayer[]{outside, nan, otherDimension}) check(p.connection.sent.isEmpty(), "invalid/outside/other-world viewer must get nothing");
        BreadCombatEffects.particles(l, ParticleTypes.FLASH, null, 1, 0, 0, 0, 0);
        BreadCombatEffects.particles(l, ParticleTypes.FLASH, new Vec3(Double.NaN, 0, 0), 1, 0, 0, 0, 0);
        BreadCombatEffects.particles(null, ParticleTypes.FLASH, IMPACT, 1, 0, 0, 0, 0);
        l.live = false; BreadCombatEffects.particles(l, ParticleTypes.FLASH, IMPACT, 1, 0, 0, 0, 0);
        check(particles(close) == 1, "invalid points and FakeLevel must not send");

        l = new ServerLevel();
        ServerPlayer nearSound = player(l, IMPACT.add(96, 0, 0), null);
        ServerPlayer seatedSound = player(l, new Vec3(28_000_000, 64, 28_000_000), IMPACT.add(64, 0, 0));
        ServerPlayer tooFar = player(l, IMPACT.add(96.01, 0, 0), null);
        SoundEvent sound = new SoundEvent("new_rocket_explode", 0);
        BreadCombatEffects.sound(l, sound, SoundSource.NEUTRAL, IMPACT, 6, .9F);
        check(sounds(nearSound) == 1 && sounds(seatedSound) == 1 && sounds(tooFar) == 0, "sound uses exact native range and actual seated position");
        ClientboundSoundPacket packet = (ClientboundSoundPacket) seatedSound.connection.sent.get(0);
        check(packet.sound().value() == sound && packet.volume() == 6 && packet.pitch() == .9F, "sound identity/volume/pitch must not change");
        check(packet.x() == IMPACT.x && packet.y() == IMPACT.y && packet.z() == IMPACT.z, "sound origin must retain sub-block coordinates");
        BreadCombatEffects.sound(l, new SoundEvent("fixed", 32), SoundSource.BLOCKS, IMPACT, 24, 1);
        check(sounds(seatedSound) == 1, "fixed-range sounds must not use volume-derived broadcast range");
        BreadCombatEffects.sound(l, sound, SoundSource.BLOCKS, IMPACT, Float.NaN, 1);
        BreadCombatEffects.sound(l, sound, SoundSource.BLOCKS, IMPACT, 1, Float.POSITIVE_INFINITY);
        l.live = false; BreadCombatEffects.sound(l, sound, SoundSource.BLOCKS, IMPACT, 24, 1);
        check(sounds(seatedSound) == 1, "invalid/FakeLevel sounds must not send");
    }

    private static void audience() {
        reset(); ServerLevel l = new ServerLevel();
        ServerPlayer real = player(l, IMPACT.add(16, 0, 0), null);
        ServerPlayer seated = player(l, new Vec3(28_000_000, 64, 28_000_000), IMPACT.add(16, 0, 0));
        FakePlayer fake = new FakePlayer(l); fake.at = IMPACT; l.players.add(fake);
        FakePlayer fakeWithoutListener = new FakePlayer(l); fakeWithoutListener.at = IMPACT;
        fakeWithoutListener.connection = null; l.players.add(fakeWithoutListener);
        ServerPlayer noListener = player(l, IMPACT, null); noListener.connection = null;
        ServerPlayer noTransport = player(l, IMPACT, null); noTransport.connection.connection = null;
        ServerPlayer noChannel = player(l, IMPACT, null); noChannel.connection.connection.channel = null;
        ServerPlayer inactive = player(l, IMPACT, null); inactive.connection.connection.active = false;
        l.players.add(null);
        BreadCombatEffects.particles(l, ParticleTypes.FLASH, IMPACT, 1, 0, 0, 0, 0);
        BreadCombatEffects.sound(l, new SoundEvent("aps_fire", 0), SoundSource.BLOCKS, IMPACT, 3, 1);
        check(particles(real) == 1 && sounds(real) == 1, "real client must retain particle and sound delivery");
        check(particles(seated) == 1 && sounds(seated) == 1, "real seated client must retain world-space delivery");
        for (ServerPlayer p : new ServerPlayer[]{fake, noTransport, noChannel, inactive})
            check(p.connection.sent.isEmpty(), "fake/null/inactive client must not receive feedback");
        check(noListener.connection == null && fakeWithoutListener.connection == null, "feedback must not invent connections for AI or unavailable clients");
    }

    private static void ordinary(boolean heat, double distance) {
        reset(); ServerLevel l = new ServerLevel(); ServerPlayer observer = player(l, IMPACT.add(distance, 0, 0), null);
        LivingEntity mob = new LivingEntity(l); mob.at = IMPACT; l.mobs.add(mob);
        AbstractArrow rocket = new AbstractArrow(l); rocket.at = IMPACT.add(-12, 0, 0);
        BlockHitResult hit = new BlockHitResult(new Vec3(28_000_000.2, 15.5, 28_000_010.3));
        BlastWorldPoint.transformed = IMPACT;
        if (heat) PortableRpgHeatExplode.execute(rocket, hit); else PortableRpgHeExplode.execute(rocket, hit);
        check(particles(observer) == 3, "ordinary RPG impact beyond 32 m must deliver flash/fire/sparks");
        check(sounds(observer) == 2, "ordinary RPG retains two existing sounds");
        check(rocket.isRemoved(), "ordinary terminal removes rocket");
        check(BreadRpgBlockBreak.calls == 1 && BreadRpgBlockBreak.heat == heat && BreadRpgBlockBreak.hit == hit, "one unchanged native block-damage invocation");
        check(mob.hurts == 1 && mob.damage == (heat ? 20 : 35), "HEAT/HE living damage remains unchanged");
        int count = 0;
        for (var p : observer.connection.sent) if (p instanceof ClientboundLevelParticlesPacket b) {
            check(b.x() == IMPACT.x && b.y() == IMPACT.y && b.z() == IMPACT.z, "ship storage contact converts to world exactly once"); count += b.count();
        }
        check(count == 45, "existing 24 fire/20 spark cap plus one brief flash");
        if (heat) PortableRpgHeatExplode.execute(rocket, hit); else PortableRpgHeExplode.execute(rocket, hit);
        check(particles(observer) == 3 && sounds(observer) == 2 && mob.hurts == 1 && BreadRpgBlockBreak.calls == 1, "repeat terminal produces no second damage or effects");
    }

    private static void era() {
        reset(); ServerLevel l = new ServerLevel(); ServerPlayer observer = player(l, IMPACT.add(10, 0, 0), null);
        LivingEntity mob = new LivingEntity(l); mob.at = IMPACT; l.mobs.add(mob);
        AbstractArrow rocket = new AbstractArrow(l); rocket.at = IMPACT;
        BlockHitResult hit = new BlockHitResult(IMPACT); SingleUsePanel.absorb = true;
        PortableRpgHeatExplode.execute(rocket, hit);
        check(particles(observer) == 3 && sounds(observer) == 2, "ERA absorption must retain cosmetic impact feedback");
        check(rocket.isRemoved() && SingleUsePanel.consumed == 1, "one ERA panel is consumed");
        check(BreadRpgBlockBreak.calls == 0 && mob.hurts == 0, "ERA must still absorb the damaging terminal");
        PortableRpgHeatExplode.execute(rocket, hit);
        check(particles(observer) == 3 && SingleUsePanel.consumed == 1, "ERA duplicate terminal remains idempotent");
    }

    private static void suppressed() {
        reset(); ServerLevel l = new ServerLevel(); ServerPlayer p = player(l, IMPACT, null);
        AbstractArrow own = new AbstractArrow(l); own.at = IMPACT; BreadMissileVsSafety.own = true;
        PortableRpgHeatExplode.execute(own, new BlockHitResult(IMPACT));
        check(own.isRemoved() && p.connection.sent.isEmpty() && BreadRpgBlockBreak.calls == 0, "own-hull safety remains silent");
        BreadMissileVsSafety.own = false; BlastWorldPoint.missing = true;
        AbstractArrow unavailable = new AbstractArrow(l); unavailable.at = IMPACT;
        PortableRpgHeExplode.execute(unavailable, new BlockHitResult(IMPACT));
        check(unavailable.isRemoved() && p.connection.sent.isEmpty() && BreadRpgBlockBreak.calls == 0, "unavailable transform must not invent an effect origin");
        BlastWorldPoint.missing = false; AbstractArrow air = new AbstractArrow(l); air.at = IMPACT;
        PortableRpgHeExplode.execute(air, null);
        check(particles(p) == 3 && BreadRpgBlockBreak.hit == null, "air timeout still uses native no-block terminal");
    }

    private static void aps() {
        reset(); ServerLevel l = new ServerLevel(); ServerPlayer p = player(l, IMPACT.add(10, 0, 0), null);
        Entity threat = new Entity(l); threat.at = IMPACT; threat.v = new Vec3(6, 1, 0);
        BreadApsEngage.kill(l, threat); int count = p.connection.sent.size();
        BreadApsEngage.kill(l, threat);
        check(p.connection.sent.size() == count && l.spawned.size() == 3, "repeated APS kill must not duplicate feedback or fragments");
        check(threat.isRemoved() && ActiveMissileIndex.removed == 1 && MissileChaseChunkSupport.destroyed == 1 && BreadApsThreats.kills == 1, "one CIWS-style termination");
        check(particles(p) == 3 && sounds(p) == 2, "APS retains smoke/fire/spark feedback with brief flash");
        check(BreadRpgBlockBreak.calls == 0 && !threat.data.getBoolean(BreadRpgTerminal.NBT_TERMINAL), "interception must never invoke RPG's damaging terminal");
        for (Entity e : l.spawned) {
            ShrapnelEntity s = (ShrapnelEntity) e;
            check(s.damage == 0 && s.silent, "intercept fragments remain harmless");
            check(s.position().distanceToSqr(IMPACT) == 0, "threat world point must not get launcher transform again");
        }
        BreadApsEngage.kill(l, new Entity(new ServerLevel())); BreadApsEngage.kill(l, null);
        check(l.spawned.size() == 3, "null/other-dimension kill must do nothing");
    }

    public static void main(String[] args) {
        String mode = args.length == 0 ? "all" : args[0];
        switch (mode) {
            case "delivery" -> ordinary(true, 64);
            case "era" -> era();
            case "aps" -> aps();
            case "audience" -> audience();
            default -> { transport(); audience(); ordinary(true, 10); ordinary(true, 64); ordinary(false, 64); era(); suppressed(); aps(); }
        }
        System.out.println(mode + ": " + checks + " assertions passed (explicit engine facades; not game runtime)");
    }
}
