/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.server.packs.resources.Resource
 *  net.minecraft.server.packs.resources.ResourceManager
 *  net.minecraft.server.packs.resources.SimplePreparableReloadListener
 *  net.minecraft.util.profiling.ProfilerFiller
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.verr1.controlcraft.ControlCraft;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.NotNull;

public class LuaScriptLoader
extends SimplePreparableReloadListener<Map<String, String>> {
    private static final String LUA_PATH = "lua";
    private static final Predicate<ResourceLocation> LUA_FILTER = rl -> rl.m_135815_().endsWith(".lua");
    public static final Map<String, String> LUA_SCRIPTS = new ConcurrentHashMap<String, String>();

    @NotNull
    protected Map<String, String> prepare(ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
        HashMap<String, String> scripts = new HashMap<String, String>();
        Map resources = resourceManager.m_214159_(LUA_PATH, LUA_FILTER);
        for (Map.Entry entry : resources.entrySet()) {
            ResourceLocation loc = (ResourceLocation)entry.getKey();
            if (!loc.m_135827_().equals("vscontrolcraft")) continue;
            Resource res = (Resource)entry.getValue();
            try {
                InputStream is = res.m_215507_();
                try {
                    String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    String fileName = loc.m_135815_().substring(loc.m_135815_().lastIndexOf(47) + 1);
                    scripts.put(fileName, content);
                }
                finally {
                    if (is == null) continue;
                    is.close();
                }
            }
            catch (IOException e) {
                System.err.println("Failed to load Lua script: " + String.valueOf(loc) + " - " + e.getMessage());
            }
        }
        return scripts;
    }

    protected void apply(@NotNull Map<String, String> scripts, @NotNull ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
        LUA_SCRIPTS.clear();
        LUA_SCRIPTS.putAll(scripts);
        ControlCraft.LOGGER.info("Loaded {} Lua scripts.", (Object)LUA_SCRIPTS.size());
    }

    public static String getScript(String fileName) {
        String cached = LUA_SCRIPTS.get(fileName);
        if (cached != null) {
            return cached;
        }
        String bundled = LuaScriptLoader.loadBundledScript(fileName);
        if (bundled != null) {
            LUA_SCRIPTS.put(fileName, bundled);
        }
        return bundled;
    }

    /*
     * Enabled aggressive block sorting
     * Enabled unnecessary exception pruning
     * Enabled aggressive exception aggregation
     */
    private static String loadBundledScript(String fileName) {
        String resourcePath = "data/vscontrolcraft/lua/" + fileName;
        try (InputStream is = LuaScriptLoader.class.getClassLoader().getResourceAsStream(resourcePath);){
            if (is == null) {
                String string2 = null;
                return string2;
            }
            String string = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            return string;
        }
        catch (IOException e) {
            ControlCraft.LOGGER.warn("Failed to read bundled Lua script {}: {}", (Object)resourcePath, (Object)e.getMessage());
            return null;
        }
    }
}

