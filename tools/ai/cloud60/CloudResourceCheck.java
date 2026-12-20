import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import net.minecraft.resources.ResourceLocation;

/** Run with the mapped client classpath, from the checkout or with one release jar argument.
 * A standalone GL compiler can load names rejected by the actual resource manager. */
public final class CloudResourceCheck {
    private static final String ROOT = "assets/radaraddon/shaders/";
    private static final String SHARED = "include/cloud_prefix.glsl";

    public static void main(String[] args) throws IOException {
        Map<String,String> sources = new HashMap<>();
        if (args.length == 0) {
            Path shader = Path.of("src/main/resources", ROOT);
            try (var paths = Files.list(shader.resolve("cloud"))) {
                for (Path path : paths.filter(Files::isRegularFile).toList())
                    sources.put("cloud/" + path.getFileName(), Files.readString(path));
            }
            sources.put(SHARED, Files.readString(shader.resolve(SHARED)));
        } else {
            try (ZipFile jar = new ZipFile(args[0])) {
                for (var entry : jar.stream().toList()) {
                    String key = entry.getName();
                    if (entry.isDirectory() || !(key.startsWith(ROOT+"cloud/") || key.equals(ROOT+SHARED))) continue;
                    try (var in = jar.getInputStream(entry)) {
                        sources.put(key.substring(ROOT.length()), new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
        for (String name : List.of("cumulus.vert", "cumulus.frag", "composite.frag", "resolve.frag",
                "light_scatter.frag", "light_scene.vert", "light_horizon.frag", "light_blend.frag", "world_lighting.frag"))
            if (!sources.containsKey("cloud/"+name)) throw new AssertionError(name);
        int references = 0;
        for (var source : sources.entrySet()) {
            var id = new ResourceLocation("radaraddon", "shaders/" + source.getKey());
            for (String line : source.getValue().lines().toList()) {
                if (!line.stripLeading().startsWith("#include")) continue;
                String include = line.split("\"")[1];
                String key = include.equals("shared/cloud_prefix.glsl") ? SHARED : "cloud/" + include;
                if (!sources.containsKey(key)) throw new AssertionError(id + " -> " + key);
                references++;
            }
        }
        System.out.println("Validated resources=" + sources.size() + " includes=" + references);
    }
}
