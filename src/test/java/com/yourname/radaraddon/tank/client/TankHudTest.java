package com.yourname.radaraddon.tank.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.tank.client.TankHud.Layout;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class TankHudTest {
    @Test public void compassKeepsBothSidesOutOfTheCurrentBearing() {
        assertEquals(255, Layout.HEADING_BG >>> 24);
        // 185° with the 195 label at +20px, and its mirror on the other side of north.
        assertFalse(Layout.clearOfHeading(20, 18, Layout.headingHalfWidth(23)));
        assertFalse(Layout.clearOfHeading(-20, 18, Layout.headingHalfWidth(23)));
        assertTrue(Layout.clearOfHeading(30, 18, Layout.headingHalfWidth(23)));
        for (int bearing = 0; bearing < 360; bearing++) {
            for (int digit = 5; digit <= 8; digit++) {
                int half = Layout.headingHalfWidth(3 * digit + 5);
                int visible = 0;
                for (int d = -45; d <= 45; d++) {
                    if (Math.floorMod(bearing + d, 15) != 0) continue;
                    if (!Layout.clearOfHeading(2 * d, 3 * digit, half)) continue;
                    int left = 2 * d - 3 * digit / 2;
                    assertTrue(left > half || left + 3 * digit + 1 < -half);
                    visible++;
                }
                assertTrue(visible >= 3);
            }
        }
    }

    @Test public void fullTracksFitAtMinimumGuiWidth() {
        assertEquals(113 + 16, Layout.DRIVE_WIDTH);
        int edge = Layout.DRIVE_X + Layout.DRIVE_WIDTH;
        assertTrue(edge < 320 - 182);
        int labelWidth = 4 * 6 + 4; // L or R, a space and three digits.
        assertTrue(Layout.READOUT_X + labelWidth + 1 < Layout.READOUT_RIGHT - labelWidth);
        assertTrue(Layout.READOUT_RIGHT + 1 < edge);
    }

    @Test public void blackHotIsNeutralWithSeventyPercentGainAndUnchangedDepthInputs() throws IOException {
        JsonObject tank = pass("flir_tank_bhot");
        JsonObject pod = pass("flir_bhot");
        assertEquals(pod.get("name"), tank.get("name"));
        assertEquals(pod.get("auxtargets"), tank.get("auxtargets"));
        assertEquals(1f, values(tank, "Polarity").get(0).getAsFloat(), 0f);
        assertEquals(0f, values(pass("flir"), "Polarity").get(0).getAsFloat(), 0f);
        JsonArray tint = values(tank, "Tint");
        assertEquals(3, tint.size());
        for (int i = 0; i < 3; i++) assertEquals(.70f, tint.get(i).getAsFloat(), 1e-6f);
        assertEquals(2, tank.getAsJsonArray("uniforms").size());
        assertFalse(tank.equals(pass("flir_m1_bhot")));
    }

    private static JsonObject pass(String name) throws IOException {
        Path file = Path.of("src/main/resources/assets/radaraddon/shaders/post", name + ".json");
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject()
                .getAsJsonArray("passes").get(0).getAsJsonObject();
    }

    private static JsonArray values(JsonObject pass, String name) {
        for (var e : pass.getAsJsonArray("uniforms")) {
            JsonObject uniform = e.getAsJsonObject();
            if (name.equals(uniform.get("name").getAsString())) return uniform.getAsJsonArray("values");
        }
        throw new AssertionError("Missing uniform " + name);
    }
}
