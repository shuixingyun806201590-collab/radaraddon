package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** One clock per operator. All players share the current client resource pack's textures. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SpriteSheetPlayer {
    enum Action {
        IDLE("idle", true), TALK("talk", true), FOCUS_LEFT("focus_left", false),
        FOCUS_MAP("focus_map", false), ALERT("alert", true);

        final String sheet;
        final boolean loop;

        Action(String name, boolean loop) {
            this.sheet = "milu_anim_" + name;
            this.loop = loop;
        }
    }

    private static final String DIRECTORY = "textures/gui/company_hall/";
    private static final Library LIBRARY = new Library();
    private Action current;
    private long started;

    void update(Action action, long now) {
        if (action == null) action = Action.IDLE;
        if (current != action || now < started) {
            current = action;
            started = now;
        }
    }

    int frame(Sheet sheet, long now) {
        if (sheet.frames == 1 || now <= started) return 0;
        long index = (long) ((now - started) * sheet.fps / 1000.0);
        return current.loop ? (int) (index % sheet.frames) : (int) Math.min(index, sheet.frames - 1);
    }

    void draw(GuiGraphics g, long now) {
        if (current == null) update(Action.IDLE, now);
        Sheet sheet = LIBRARY.resolve(current, Minecraft.getInstance().getResourceManager(), SpriteSheetPlayer::upload);
        if (sheet == null) return;
        // Animate the supplied pair of normal stills while no talking strip is installed.
        if (current == Action.TALK && sheet.frames == 1 && ((now-started)/180 & 1) != 0) {
            Sheet idle = LIBRARY.find("milu_idle", false, Minecraft.getInstance().getResourceManager(), SpriteSheetPlayer::upload);
            if (idle != null) sheet = idle;
        }
        int index = frame(sheet, now);
        g.blit(sheet.texture, 0, 0, 768, 1024, (float) sheet.u(index), (float) sheet.v(index),
                sheet.cellWidth, sheet.cellHeight, sheet.width(), sheet.height());
    }

    record Sheet(ResourceLocation texture, int frames, int cols, int rows, int cellWidth, int cellHeight, double fps) {
        Sheet {
            if (frames <= 0 || cols <= 0 || rows <= 0 || frames > (long) cols * rows
                    || cellWidth <= 0 || cellHeight <= 0 || 4L * cellWidth != 3L * cellHeight
                    || (long) cols * cellWidth > 16384 || (long) rows * cellHeight > 16384
                    || !Double.isFinite(fps) || fps <= 0) throw new IllegalArgumentException("Invalid operator sheet");
        }

        int width() { return cols * cellWidth; }
        int height() { return rows * cellHeight; }
        int u(int index) { return index % cols * cellWidth; }
        int v(int index) { return index / cols * cellHeight; }

        private static double number(JsonObject json, String key) {
            var value = json.get(key);
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
                throw new IllegalArgumentException(key);
            return value.getAsDouble();
        }

        private static int integer(JsonObject json, String key) {
            double value = number(json, key);
            if (value != (int) value) throw new IllegalArgumentException(key);
            return (int) value;
        }

        static Sheet parse(ResourceLocation texture, JsonObject json) {
            return new Sheet(texture, integer(json, "frames"), integer(json, "cols"), integer(json, "rows"),
                    integer(json, "cellWidth"), integer(json, "cellHeight"), number(json, "fps"));
        }
    }

    interface Upload {
        void install(Sheet sheet, InputStream png) throws IOException;
    }

    /** Cache both successes and misses, including when more than one action uses the same still. */
    static final class Library {
        private final Map<String, Optional<Sheet>> cache = new HashMap<>();

        Sheet resolve(Action action, ResourceProvider resources, Upload upload) {
            Sheet sheet = find(action.sheet, true, resources, upload);
            if (sheet == null && action == Action.TALK) sheet = find("milu_talk", false, resources, upload);
            return sheet != null ? sheet : find("milu_idle", false, resources, upload);
        }

        void clear(Consumer<ResourceLocation> release) {
            for (var value : cache.values()) value.ifPresent(sheet -> release.accept(sheet.texture));
            cache.clear();
        }

        private Sheet find(String name, boolean animated, ResourceProvider resources, Upload upload) {
            var cached = cache.get(name);
            if (cached == null) {
                cached = Optional.ofNullable(load(name, animated, resources, upload));
                cache.put(name, cached);
            }
            return cached.orElse(null);
        }
    }

    private static Sheet load(String name, boolean animated, ResourceProvider resources, Upload upload) {
        var png = resources.getResource(new ResourceLocation("radaraddon", DIRECTORY + name + ".png"));
        if (png.isEmpty()) return null;
        var texture = new ResourceLocation("radaraddon", "dynamic/company_hall/" + name);
        try (var input = new DataInputStream(new BufferedInputStream(png.get().open()))) {
            // Check the PNG dimensions before allocating the decoded pixels.
            input.mark(24);
            if (input.readLong() != 0x89504e470d0a1a0aL || input.readInt() != 13 || input.readInt() != 0x49484452)
                return null;
            int width = input.readInt(), height = input.readInt();
            input.reset();
            Sheet sheet;
            if (animated) {
                var meta = resources.getResource(new ResourceLocation("radaraddon", DIRECTORY + name + ".json"));
                if (meta.isEmpty()) return null;
                try (var reader = meta.get().openAsReader()) {
                    var json = JsonParser.parseReader(reader);
                    if (!json.isJsonObject()) return null;
                    sheet = Sheet.parse(texture, json.getAsJsonObject());
                }
                if (width != sheet.width() || height != sheet.height()) return null;
            } else sheet = new Sheet(texture, 1, 1, 1, width, height, 1);
            upload.install(sheet, input);
            return sheet;
        } catch (IOException | JsonParseException | IllegalArgumentException invalidAsset) {
            // Optional pack entries can be incomplete. Use the same fallback as a missing entry.
            return null;
        }
    }

    // This texture holds only the uploaded GPU image. Reloading the pack invalidates the entire library.
    private static final class OperatorTexture extends AbstractTexture {
        @Override public void load(ResourceManager resources) {}
    }

    private static void upload(Sheet sheet, InputStream png) throws IOException {
        try (var image = NativeImage.read(png)) {
            var texture = new OperatorTexture();
            TextureUtil.prepareImage(texture.getId(), image.getWidth(), image.getHeight());
            image.upload(0, 0, 0, false);
            texture.setFilter(true, false);
            Minecraft.getInstance().getTextureManager().register(sheet.texture, texture);
        }
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources ->
                LIBRARY.clear(id -> Minecraft.getInstance().getTextureManager().release(id)));
    }
}
