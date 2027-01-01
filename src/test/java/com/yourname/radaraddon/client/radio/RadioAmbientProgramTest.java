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
    @Test public void callsAndRepliesStayTogetherAcrossFourOriginalReels() {
        var program = new RadioAmbientProgram(new Random(79));
        var firstInGroup = java.util.Set.of(1, 9, 13, 18);
        var firstInExchange = java.util.Set.of(1, 4, 7, 9, 10, 11, 12, 13, 14, 15, 16, 18, 19, 21);
        assertEquals(23, RadioAmbientProgram.CLIPS);
        for (int round = 0; round < 100; round++) {
            for (int id = 1; id <= RadioAmbientProgram.CLIPS; id++) {
                assertEquals(id, program.current() + 1);
                assertEquals(firstInGroup.contains(id), program.atBoundary());
                assertEquals(firstInExchange.contains(id), program.startsExchange());
                int gap = program.pauseTicks();
                if (firstInGroup.contains(id)) assertTrue(gap >= 80 && gap <= 120);
                else if (firstInExchange.contains(id)) assertTrue(gap >= 26 && gap <= 52);
                else assertTrue(gap >= 4 && gap <= 7);
                program.advance();
            }
        }
    }

    @Test public void interruptedCallKeepsItsPlaceUntilFinished() {
        var program = new RadioAmbientProgram(new Random(13));
        program.advance();
        int reply = program.current();
        assertFalse(program.startsExchange());
        for (int i = 0; i < 4; i++) {
            program.pauseTicks();
            assertEquals(reply, program.current());
        }
        program.advance();
        assertNotEquals(reply, program.current());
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
        assertEquals(RadioAmbientProgram.CLIPS, json.keySet().stream()
                .filter(key -> key.startsWith("radio_ambient.")).count());
        try (var entries = Files.list(root.resolve("sounds/radio_ambient"))) {
            assertEquals(RadioAmbientProgram.CLIPS,
                    entries.filter(path -> path.toString().endsWith(".ogg")).count());
        }
        var digests = new java.util.HashSet<String>();
        var sha = java.security.MessageDigest.getInstance("SHA-256");
        for (int i = -1; i <= RadioAmbientProgram.CLIPS; i++) {
            String id = i < 0 ? "radio_ptt_on" : i == 0 ? "radio_ptt_off"
                    : String.format(Locale.ROOT, "radio_ambient.contact_%02d", i);
            var event = json.getAsJsonObject(id);
            assertFalse(event.has("loop"));
            var sounds = event.getAsJsonArray("sounds");
            assertEquals(1, sounds.size());
            var asset = sounds.get(0).getAsJsonObject();
            if (i > 0) assertTrue(id, asset.get("stream").getAsBoolean());
            String file = id.replace('.', '/');
            assertEquals("radaraddon:" + file, asset.get("name").getAsString());
            byte[] data = Files.readAllBytes(root.resolve("sounds/" + file + ".ogg"));
            assertTrue(id, digests.add(java.util.HexFormat.of().formatHex(sha.digest(data))));
            var header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals("OggS", new String(data, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals("vorbis", new String(data, 29, 6, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals(1, data[39]);
            assertEquals(44100, header.getInt(40));
        }
    }
}
