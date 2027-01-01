package com.yourname.radaraddon.client.radio;

import com.google.gson.JsonParser;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class RadioAmbientProgramTest {
    @Test public void everyClipOncePerRoundAndNoBoundaryRepeat() {
        var program = new RadioAmbientProgram(new Random(79));
        int last = -1;
        boolean min = false, max = false;
        for (int round = 0; round < 300; round++) {
            boolean[] played = new boolean[RadioAmbientProgram.CLIPS];
            for (int i = 0; i < played.length; i++) {
                int clip = program.take();
                assertNotEquals(last, clip);
                assertFalse(played[clip]);
                played[clip] = true;
                last = clip;
                int gap = program.pauseTicks();
                assertTrue(gap >= 80 && gap <= 240);
                min |= gap == 80;
                max |= gap == 240;
            }
        }
        assertTrue(min && max);
    }

    @Test public void onlyCallRadioDucksAndItsFalloffEndsAtTen() {
        assertEquals(.80f, RadioAmbientProgram.gain(false, false, false, 0), 0);
        assertEquals(.80f, RadioAmbientProgram.gain(false, true, false, 0), 0);
        assertEquals(.35f, RadioAmbientProgram.gain(true, false, false, 0), 0);
        assertEquals(.13f, RadioAmbientProgram.gain(true, true, false, 0), 0);
        assertEquals(.175, RadioAmbientProgram.gain(true, false, false, 5) * (1 - 5 / 16.), .0001);
        assertTrue(RadioAmbientProgram.gain(false, false, true, 0) < .20f);
        assertEquals(0, RadioAmbientProgram.gain(true, false, false, 10), 0);
        assertEquals(0, RadioAmbientProgram.gain(false, false, false, 16), 0);
    }

    @Test public void allIndexedClipsAndBothKeysAreMonoVorbis() throws Exception {
        Path root = Path.of("src/main/resources/assets/radaraddon");
        var json = JsonParser.parseString(Files.readString(root.resolve("sounds.json"))).getAsJsonObject();
        for (int i = -1; i <= RadioAmbientProgram.CLIPS; i++) {
            String id = i < 0 ? "radio_ptt_on" : i == 0 ? "radio_ptt_off"
                    : String.format(Locale.ROOT, "radio_ambient.contact_%02d", i);
            var event = json.getAsJsonObject(id);
            assertFalse(event.has("loop"));
            var sounds = event.getAsJsonArray("sounds");
            assertEquals(1, sounds.size());
            var asset = sounds.get(0).getAsJsonObject();
            String file = id.replace('.', '/');
            assertEquals("radaraddon:" + file, asset.get("name").getAsString());
            byte[] data = Files.readAllBytes(root.resolve("sounds/" + file + ".ogg"));
            var header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals("OggS", new String(data, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals("vorbis", new String(data, 29, 6, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals(1, data[39]);
            assertEquals(44100, header.getInt(40));
        }
    }
}
