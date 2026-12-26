package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.screen.SpriteSheetPlayer.Action;
import com.yourname.radaraddon.client.screen.SpriteSheetPlayer.Library;
import com.yourname.radaraddon.client.screen.SpriteSheetPlayer.Sheet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** No game or GL context. Use the normal portraits as in-memory PNG fixtures for a 2 x 2 sheet. */
public final class SpriteSheetChecks implements ResourceProvider, SpriteSheetPlayer.Upload {
    private static final String META = """
            {"frames":3, "cols":2, "rows":2, "cellWidth":384, "cellHeight":512, "fps":12.0}
            """;
    private static final String DIR = "textures/gui/company_hall/";
    private final Library library = new Library();
    private final Map<String, byte[]> files = new HashMap<>();
    private final Set<ResourceLocation> textures = new HashSet<>();
    private int lookups;

    private static void check(boolean result, String what) {
        if (!result) throw new AssertionError(what);
    }

    @Override public Optional<Resource> getResource(ResourceLocation id) {
        lookups++;
        check(id.getNamespace().equals("radaraddon") && id.getPath().startsWith(DIR), "resource directory");
        String path = id.getPath().substring(DIR.length());
        check(path.startsWith("milu_anim_") || path.equals("milu_idle.png") || path.equals("milu_talk.png"),
                "only normal portraits may be used");
        byte[] data = files.get(path);
        if (data == null) return Optional.empty();
        return Optional.of(new Resource(null, () -> new ByteArrayInputStream(data)));
    }

    @Override public void install(Sheet sheet, InputStream png) throws IOException {
        var image = ImageIO.read(png);
        check(image != null && image.getWidth() == sheet.width() && image.getHeight() == sheet.height(),
                "PNG dimensions and rewound input");
        check(textures.add(sheet.texture()), "duplicate upload");
    }

    private void reload() {
        library.clear(id -> check(textures.remove(id), "unknown released texture"));
        check(textures.isEmpty(), "all textures released");
    }

    private Sheet expect(Action action, String name) {
        var sheet = library.resolve(action, this, this);
        check(sheet != null && sheet.texture().getPath().equals("dynamic/company_hall/" + name), name);
        return sheet;
    }

    private void run(Path folder) throws IOException {
        check(library.resolve(Action.TALK, this, this) == null, "no asset pack");
        reload();
        var idle = Files.readAllBytes(folder.resolve("milu_idle.png"));
        files.put("milu_idle.png", idle);
        check(expect(Action.TALK, "milu_idle").frames() == 1, "missing talk");
        reload();
        files.put("milu_talk.png", Files.readAllBytes(folder.resolve("milu_talk.png")));
        for (Action a : Action.values()) expect(a, a == Action.TALK ? "milu_talk" : "milu_idle");
        int reads = lookups;
        for (int i = 0; i < 1000; i++) for (Action a : Action.values()) library.resolve(a, this, this);
        check(lookups == reads && textures.size() == 2, "no repeated I/O or duplicate textures");

        String[] slots = {"idle", "talk", "focus_left", "focus_map", "alert"};
        for (String slot : slots) {
            files.put("milu_anim_" + slot + ".png", idle);
            files.put("milu_anim_" + slot + ".json", META.getBytes(StandardCharsets.UTF_8));
        }
        expect(Action.IDLE, "milu_idle");
        reload();
        var player = new SpriteSheetPlayer();
        long start = 100_000;
        for (Action a : Action.values()) {
            var sheet = expect(a, "milu_anim_" + slots[a.ordinal()]);
            check(sheet.u(1) == 384 && sheet.v(1) == 0 && sheet.u(2) == 0 && sheet.v(2) == 512, "row-major UV");
            player.update(a, start);
            check(player.frame(sheet, start + 83) == 0 && player.frame(sheet, start + 84) == 1, "12 fps");
            player.update(a, start + 150);
            check(player.frame(sheet, start + 167) == 2, "no per-frame restart");
            int last = a == Action.FOCUS_LEFT || a == Action.FOCUS_MAP ? 2 : 0;
            check(player.frame(sheet, start + 250) == last && player.frame(sheet, start + 60_000) == last,
                    "loop or hold last frame, skip padding");
            start += 60_100;
        }
        check(textures.size() == 5, "all five actions");
        reload();
        files.put("milu_anim_idle.json", META.replace("12.0", "12.5").getBytes(StandardCharsets.UTF_8));
        var fractional = expect(Action.IDLE, "milu_anim_idle");
        player.update(Action.IDLE, start);
        check(player.frame(fractional, start + 79) == 0 && player.frame(fractional, start + 80) == 1, "fractional fps");
        player.update(Action.IDLE, 100);
        check(player.frame(fractional, 100) == 0, "clock reset");
        files.remove("milu_anim_talk.json");
        expect(Action.TALK, "milu_talk");
        files.put("milu_anim_alert.png", new byte[]{1, 2, 3});
        expect(Action.ALERT, "milu_idle");
        for (String bad : new String[]{"{", "[]", "{}", META.replace("384", "385"),
                META.replace("384", "192").replace("512", "256"), META.replace("3,", "5,"),
                META.replace("3,", "1.5,"), META.replace("12.0", "0"), META.replace("12.0", "1e999"),
                META.replace("384", "2147483647")}) {
            reload();
            files.put("milu_anim_idle.json", bad.getBytes(StandardCharsets.UTF_8));
            expect(Action.IDLE, "milu_idle");
        }
        reload();
        files.clear();
        check(library.resolve(Action.ALERT, this, this) == null, "removed pack");
    }

    public static void main(String[] args) throws IOException {
        ImageIO.setUseCache(false);
        Path dir = Path.of(args.length > 0 ? args[0] : "src/main/resources/assets/radaraddon/textures/gui/company_hall");
        new SpriteSheetChecks().run(dir);
        System.out.println("PASS SpriteSheetChecks: 5 slots, UV, fps, LOOP/ONCE, reload, malformed assets and still fallback");
    }
}
