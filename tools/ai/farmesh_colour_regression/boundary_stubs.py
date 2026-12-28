"""External API boundaries only; no production colour, geometry or noise algorithms.

GPU entry points fail closed: the CPU probe must never enter texture upload code.
Biome/registry/config values are explicit deterministic fixture inputs.
"""

STUBS = {
    "com/yourname/radaraddon/dhground/client/DhGroundColourStream.java": """
package com.yourname.radaraddon.dhground.client;
final class DhGroundColourStream {
    static int detachUnpack() { return 0; }
    static void restoreUnpack(int binding) {}
    static void begin() {}
    static boolean active() { return false; }
    static boolean put(com.mojang.blaze3d.platform.NativeImage source,int x,int y,int w,int h) { return false; }
    static void finish() {}
    static void clear() {}
}
""",
    "com/mojang/blaze3d/platform/NativeImage.java": """
package com.mojang.blaze3d.platform;
public class NativeImage {
    private static AssertionError gpu() { return new AssertionError("GPU boundary executed"); }
    public int getWidth() { throw gpu(); }
    public int getHeight() { throw gpu(); }
    public int getPixelRGBA(int x, int y) { throw gpu(); }
    public void setPixelRGBA(int x, int y, int c) { throw gpu(); }
    public void upload(int l,int x,int y,int sx,int sy,int w,int h,boolean a,boolean b,boolean c,boolean d) { throw gpu(); }
}
""",
    "com/mojang/blaze3d/systems/RenderSystem.java": """
package com.mojang.blaze3d.systems;
public class RenderSystem {
    public static void setShaderTexture(int unit,int id) { throw new AssertionError("GPU boundary executed"); }
}
""",
    "net/minecraft/client/renderer/texture/DynamicTexture.java": """
package net.minecraft.client.renderer.texture;
import com.mojang.blaze3d.platform.NativeImage;
public class DynamicTexture {
    private static AssertionError gpu() { return new AssertionError("GPU boundary executed"); }
    public DynamicTexture(int w,int h,boolean b) { throw gpu(); }
    public int getId() { throw gpu(); }
    public NativeImage getPixels() { throw gpu(); }
    public void close() { throw gpu(); }
    public void bind() { throw gpu(); }
    public void setFilter(boolean a,boolean b) { throw gpu(); }
}
""",
    "com/yourname/radaraddon/dhground/DhGroundConfig.java": """
package com.yourname.radaraddon.dhground;
public class DhGroundConfig {
    public static volatile boolean art;
    public static boolean meshPolish() { return false; }
    public static boolean meshVisualUpgrade() { return false; }
    public static boolean meshArt() { return art; }
    public static boolean meshTextureSlots() { throw new AssertionError("GPU config boundary executed"); }
    public static boolean meshBatchUpload() { throw new AssertionError("GPU config boundary executed"); }
}
""",
    "net/minecraft/resources/ResourceLocation.java": """
package net.minecraft.resources;
public record ResourceLocation(String name) {}
""",
    "net/minecraft/core/Holder.java": """
package net.minecraft.core;
import java.util.Set;
public class Holder<T> {
    private final Set<Object> tags;
    public Holder(Set<Object> tags) { this.tags=tags; }
    public boolean is(Object tag) { return tags.contains(tag); }
}
""",
    "net/minecraft/core/Registry.java": """
package net.minecraft.core;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
public class Registry<T> {
    private final Map<Integer,T> values=new HashMap<>();
    private final Map<Integer,Holder<T>> holders=new HashMap<>();
    public void add(int id,T value,Object... tags) { values.put(id,value); holders.put(id,new Holder<>(Set.of(tags))); }
    public T byId(int id) { return values.get(id); }
    public ResourceLocation getKey(T value) { return new ResourceLocation("fixture"); }
    public Optional<Holder<T>> getHolder(int id) { return Optional.ofNullable(holders.get(id)); }
}
""",
    "net/minecraft/world/level/biome/Biome.java": """
package net.minecraft.world.level.biome;
public record Biome(float temperature,int water,int grass,int foliage) {
    public float getBaseTemperature() { return temperature; }
    public int getWaterColor() { return water; }
    public int getGrassColor(double x,double z) { return grass; }
    public int getFoliageColor() { return foliage; }
}
""",
    "net/minecraft/tags/BiomeTags.java": """
package net.minecraft.tags;
public class BiomeTags {
    public static final Object IS_OCEAN="ocean",IS_RIVER="river",IS_FOREST="forest",IS_TAIGA="taiga",IS_JUNGLE="jungle",IS_BEACH="beach",IS_BADLANDS="badlands";
}
""",
    "net/minecraftforge/common/Tags.java": """
package net.minecraftforge.common;
public class Tags { public static class Biomes { public static final Object IS_DESERT="desert",IS_PEAK="peak"; } }
""",
    "net/minecraft/world/level/material/MapColor.java": """
package net.minecraft.world.level.material;
public class MapColor {
    public static final MapColor WATER=new MapColor(0x4040FF);
    public final int col;
    private MapColor(int col) { this.col=col; }
}
""",
    "org/slf4j/Logger.java": """
package org.slf4j;
public interface Logger { default void info(String template,Object a,Object b,Object c) {} }
""",
    "com/mojang/logging/LogUtils.java": """
package com.mojang.logging;
public class LogUtils {
    private static final org.slf4j.Logger LOGGER=new org.slf4j.Logger() {};
    public static org.slf4j.Logger getLogger() { return LOGGER; }
}
""",
}
