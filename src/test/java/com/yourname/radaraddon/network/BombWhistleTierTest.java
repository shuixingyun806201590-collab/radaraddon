package com.yourname.radaraddon.network;

import com.google.gson.JsonParser;
import com.yourname.radaraddon.bread.BombWhistleTier;
import com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy;
import com.yourname.radaraddon.munitions.heavy.HeavyBombType;
import com.yourname.radaraddon.munitions.kg.KgBombType;
import com.yourname.radaraddon.weaponecho.WeaponEchoPacket;
import com.yourname.radaraddon.weaponecho.WeaponEchoRow;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static com.yourname.radaraddon.bread.BombWhistleTier.*;
import static org.junit.Assert.*;

public class BombWhistleTierTest {
    @Test public void twoLatchSoundsKeepFourFlightTiers() throws Exception {
        assertFalse(LIGHT.heavyLatch());
        assertFalse(MEDIUM.heavyLatch());
        assertTrue(HEAVY.heavyLatch());
        assertTrue(SUPER_HEAVY.heavyLatch());
        assertEquals(4, BombWhistleTier.values().length);
        var assets = Path.of("src/main/resources/assets/radaraddon");
        var events = JsonParser.parseString(Files.readString(assets.resolve("sounds.json"))).getAsJsonObject();
        var clips = new HashSet<Path>();
        for (String id : List.of("rack_unlatch_light", "rack_unlatch_heavy")) {
            var layers = events.getAsJsonObject(id).getAsJsonArray("sounds");
            assertEquals(1, layers.size());
            var sound = layers.get(0).getAsJsonObject();
            assertEquals("radaraddon:" + id, sound.get("name").getAsString());
            assertEquals(40, sound.get("attenuation_distance").getAsInt());
            assertFalse(sound.has("pitch"));
            var file = assets.resolve("sounds/" + id + ".ogg");
            assertTrue(Files.size(file) > 0);
            assertTrue(clips.add(file));
        }
        var pair = List.copyOf(clips);
        assertNotEquals(-1L, Files.mismatch(pair.get(0), pair.get(1)));
    }

    @Test public void registeredBodiesAndPayloads() throws Exception {
        var listed = new HashSet<String>();
        var tag = Path.of("src/main/resources/data/radaraddon/tags/entity_types/fall_whistle_bombs.json");
        var values = JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values");
        for (var value : values) assertTrue(listed.add(value.getAsString()));
        assertEquals(22, listed.size());
        for (var id : listed) assertNotNull(id, byId(id));
        for (var type : KgBombType.values()) {
            var expected = type.massClassKg <= 250 ? LIGHT : type.massClassKg <= 540 ? MEDIUM : HEAVY;
            assertSame(type.id, expected, byId(type.id + "_bomb"));
            if (type.bay) assertSame(expected, byId(type.id + "_bomb_compact"));
        }
        for (var id : List.of("bombtanshe","highresistancebombtanshe","fire_bombtanshe")) assertSame(id, LIGHT, byId(id));
        for (var id : List.of("medium_bombtanshe","jdam_1tanshe","glidebombtanshe","clusterbombtanshe")) assertSame(id, MEDIUM, byId(id));
        for (var id : List.of("jdam_2_tanshe","earthpenetratorbombtanshe","heavy_bomb")) assertSame(id, HEAVY, byId(id));
        assertSame(SUPER_HEAVY, byId("nuclearbombtanshe"));
        assertSame(HEAVY, byId("heavy_bomb",2999));
        assertSame(SUPER_HEAVY, byId("heavy_bomb",3000));
        for (var type : HeavyBombType.values()) assertSame(SUPER_HEAVY, byId("heavy_bomb",type.massKg));
        for (var id : List.of("gasbombtanshe","littlebombtanshe","other:heavy_bomb","none")) assertNull(byId(id));
        assertNull(of(null));
    }

    @Test public void distanceGainAndWireValues() {
        int i=0;
        for (var tier : BombWhistleTier.values()) {
            assertEquals(new int[]{420,640,820,1050}[i], tier.range);
            assertEquals(new float[]{.64f,.76f,.88f,1f}[i], tier.gain, 0);
            assertEquals(++i, tier.wire);
            assertSame(tier, fromWire(tier.wire));
            double overhead = new Vec3(0,tier.range,0).distanceToSqr(Vec3.ZERO);
            assertTrue(MunitionSyncPolicy.interval(overhead,false) > 0);
            assertTrue(MunitionSyncPolicy.interval(overhead,true) > 0);
        }
        assertNull(fromWire(0));
        assertThrows(IllegalArgumentException.class, () -> fromWire(5));
        assertThrows(IllegalArgumentException.class, () -> fromWire(-1));
    }

    @Test public void releaseAndDistantEchoShareIdentityAndTier() {
        var dim = new ResourceLocation("radaraddon", "test");
        for (byte code=0;code<=4;code++) {
            var id = UUID.randomUUID();
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var drop = new RackDropVisualPacket(dim,id,1,Vec3.ZERO,new Vec3(0,-1,1),fromWire(code));
                RackDropVisualPacket.encode(drop,buffer);
                assertEquals(code,buffer.getByte(buffer.writerIndex()-1));
                assertEquals(drop,RackDropVisualPacket.decode(buffer));
                assertFalse(buffer.isReadable());
                buffer.clear();
                var row = new WeaponEchoRow(id,1,1050,12,-10,0,-3,0,0,0,(byte)0,code);
                var echo = new WeaponEchoPacket(dim,1,List.of(row),List.of());
                WeaponEchoPacket.encode(echo,buffer);
                var received = WeaponEchoPacket.decode(buffer).rows().get(0).snapshot();
                assertEquals(drop.id(),received.id());
                assertSame(drop.whistleTier(),fromWire(received.whistleTier()));
                assertFalse(buffer.isReadable());
                buffer.clear();
                var stop = new WeaponEchoPacket(dim,2,List.of(),List.of(id));
                WeaponEchoPacket.encode(stop,buffer);
                assertEquals(List.of(drop.id()),WeaponEchoPacket.decode(buffer).removed());
                assertFalse(buffer.isReadable());
            } finally {
                buffer.release();
            }
        }
    }
}
