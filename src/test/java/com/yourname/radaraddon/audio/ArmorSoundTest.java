package com.yourname.radaraddon.audio;

import com.yourname.radaraddon.sfx.hit.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;
import org.junit.Test;
import static com.yourname.radaraddon.sfx.hit.HitSfxRules.*;
import static org.junit.Assert.*;

public class ArmorSoundTest {
    private static final HitSfxKind[] CONTACTS = {HitSfxKind.NONPEN, HitSfxKind.PENETRATE, HitSfxKind.RICOCHET};
    private static final HitSfxLayer[] LAYERS = {HitSfxLayer.NEAR, HitSfxLayer.MID, HitSfxLayer.FAR};

    @Test public void allRoutesDecodeAndRotateThreeDistinctMonoTakes() throws Exception {
        var base = Path.of("src/main/resources/assets");
        var bank = new RadarSoundCatalog((ns, file) -> Files.newInputStream(base.resolve(ns).resolve(file)), new Random(42));
        var keys = new HashSet<String>();
        var assets = new HashSet<String>();
        for (int domain : new int[]{GROUND, AIRFRAME}) for (var result : CONTACTS)
            for (var caliber : HitSfxCaliber.values()) for (var layer : LAYERS) {
                String key = armorEvent(domain, result, caliber, layer);
                assertTrue(keys.add(key));
                String previous = "";
                for (int i = 0; i < 6; i++) {
                    var clip = bank.load(key, false);
                    assertNotEquals(previous, clip.asset());
                    previous = clip.asset();
                    if (i >= 3) continue;
                    assertTrue(assets.add(previous));
                    assertTrue(previous.matches("radaraddon:armor/" + key + "_0[123]\\.ogg"));
                    var file = base.resolve("radaraddon/sounds").resolve(previous.substring(previous.indexOf(':') + 1));
                    byte[] header;
                    try (var in = Files.newInputStream(file)) { header = in.readNBytes(44); }
                    int identification = 27 + (header[26] & 255);
                    assertEquals(1, header[identification + 11]);
                    assertEquals(48000, ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(identification + 12));
                    int peak = 0;
                    for (short sample : clip.samples()) peak = Math.max(peak, Math.abs((int) sample));
                    assertTrue(previous, peak > 1000 && peak < 30000);
                }
            }
        assertEquals(54, keys.size());
        assertEquals(162, assets.size());
        try (var paths = Files.list(base.resolve("radaraddon/sounds/armor"))) {
            assertEquals(assets.size(), paths.filter(p -> p.toString().endsWith(".ogg")).count());
        }
        assertTrue(bank.cachedSamples() * 2 < 16 * 1024 * 1024);
    }

    @Test public void originalPacketOriginsAndMergeSeparation() {
        var throttle = new HitSfxThrottle();
        for (int origin = 0; origin <= HitSfxEvent.ORIGIN_SOLDIER; origin++) {
            assertEquals(origin, HitSfxEvent.tag(origin, NONE));
            for (int domain : new int[]{NONE, GROUND, AIRFRAME}) {
                int wire = HitSfxEvent.tag(origin, domain);
                for (int n = 0; n < 3; n++) {
                    var e = new HitSfxEvent(HitSfxKind.PENETRATE, HitSfxMaterial.STEEL, HitSfxCaliber.SMALL,
                            Byte.toUnsignedInt((byte) wire), 1, 0, 65, 5, 1);
                    assertEquals(domain, e.domain);
                    assertEquals(origin, e.origin);
                    assertEquals(wire, e.taggedOrigin());
                    throttle.add(e);
                }
            }
        }
        assertEquals(9, throttle.pending());
        for (var entry : throttle.drain()) assertEquals(3, entry.count());
    }

    @Test public void gateCountsArrivalAndReservesOtherSounds() {
        var gate = new HitSfxClientGate();
        var kind = HitSfxKind.NONPEN;
        assertTrue(gate.allowArmor(GROUND, kind, 1, 2, 3, 50));
        assertFalse(gate.allowArmor(GROUND, kind, 1, 2, 3, 53));
        assertTrue(gate.allowArmor(AIRFRAME, kind, 1, 2, 3, 50));
        assertTrue(gate.allowArmor(GROUND, kind, 1, 2, 3, 54));
        for (int i = 2; i < 1000; i++)
            assertEquals(i < HitSfxClientGate.ARMOR_PER_TICK, gate.allowArmor(GROUND, kind, 8*i, 2, 3, 50));
        for (int i = HitSfxClientGate.ARMOR_PER_TICK; i <= HitSfxClientGate.MAX_PLAY_PER_TICK; i++)
            assertEquals(i < HitSfxClientGate.MAX_PLAY_PER_TICK, gate.allowPlay(HitSfxKind.SURFACE, i*8, 2, 3, 50));
        gate.clear();
        assertTrue(gate.allowArmor(GROUND, kind, 1, 2, 3, 50));
        assertFalse(gate.allowArmor(AIRFRAME, HitSfxKind.FLYBY_SUB, 1, 2, 3, 50));
    }

    @Test public void continuousFalloffAtBothLayerBoundaries() {
        for (var caliber : HitSfxCaliber.values()) {
            var kind = HitSfxKind.RICOCHET;
            double[] bounds = impactBounds(caliber);
            assertEquals(HitSfxLayer.MID, layer(kind, caliber, bounds[0]));
            assertEquals(HitSfxLayer.FAR, layer(kind, caliber, bounds[1]));
            assertEquals(HitSfxLayer.NONE, layer(kind, caliber, bounds[2]));
            for (double edge : bounds) assertEquals(armorGain(caliber, edge, 1), armorGain(caliber, edge - .001, 1), .0001);
            float last = 1;
            for (int i = 0; i <= bounds[2]; i++) {
                float gain = armorGain(caliber, i, 255);
                assertTrue(gain >= 0 && gain < last);
                last = gain;
            }
            assertEquals(0, last, 0);
            assertNull(armorEvent(AIRFRAME, kind, caliber, HitSfxLayer.NONE));
            assertNull(armorEvent(NONE, kind, caliber, HitSfxLayer.NEAR));
            assertNull(armorEvent(AIRFRAME, HitSfxKind.SURFACE, caliber, HitSfxLayer.NEAR));
        }
    }
}
