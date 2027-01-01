package com.yourname.radaraddon.dhground.client;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class DhGroundTierBindingTest {
    private static final Path CORE = Path.of("src/main/resources/assets/radaraddon/shaders/core");

    @Test public void fixedTerrainUnitsAndPerTierUniformsMatchFarMesh() throws IOException {
        var shader = JsonParser.parseString(Files.readString(CORE.resolve("far_mesh.json"))).getAsJsonObject();
        var samplers = shader.getAsJsonArray("samplers");
        // ShaderInstance assigns units in linked sampler order. The tier upload
        // switches only the first two and must leave depth/coverage intact.
        String[] names = {"Sampler0", "Sampler1", "Sampler2", "DhDepth", "McDepth", "MacroMap",
                "FarDhCoverage", "FarObjectShadow", "FarObjectLightmap"};
        for (int unit = 0; unit < names.length; ++unit) {
            assertEquals("texture unit " + unit, names[unit],
                    samplers.get(unit).getAsJsonObject().get("name").getAsString());
        }
        var bindings = new HashMap<String, String>();
        for (var entry : shader.getAsJsonArray("uniforms")) {
            var u = entry.getAsJsonObject();
            bindings.put(u.get("name").getAsString(), u.get("type").getAsString() + "/" + u.get("count").getAsInt());
        }
        assertEquals("matrix4x4/16", bindings.get("ProjMat"));
        assertEquals("matrix4x4/16", bindings.get("ModelViewMat"));
        assertEquals("float/3", bindings.get("FarOrigin"));
        assertEquals("float/1", bindings.get("FarRing"));
        assertEquals("float/3", bindings.get("FarFade"));
    }
}
