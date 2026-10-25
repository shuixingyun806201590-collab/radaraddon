/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.hash.Hashing
 *  com.google.common.hash.HashingOutputStream
 *  com.google.gson.JsonArray
 *  com.google.gson.JsonElement
 *  com.google.gson.JsonObject
 *  com.google.gson.stream.JsonWriter
 *  net.minecraft.data.CachedOutput
 *  net.minecraft.data.DataGenerator
 *  net.minecraft.data.DataProvider
 *  net.minecraft.util.GsonHelper
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.registry.datagen;

import com.google.common.hash.Hashing;
import com.google.common.hash.HashingOutputStream;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.registry.datagen.VsMasses;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.DataProvider;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.NotNull;

public class ControlCraftDataProvider
implements DataProvider {
    private final DataGenerator generator;

    public ControlCraftDataProvider(DataGenerator generator) {
        this.generator = generator;
    }

    @NotNull
    public CompletableFuture<?> m_213708_(@NotNull CachedOutput cachedOutput) {
        List<MassEntry> masses = Arrays.stream(VsMasses.values()).map(s -> new MassEntry(s.ID, s.mass)).toList();
        JsonArray jsonArray = new JsonArray();
        masses.forEach(entry -> {
            JsonObject obj = new JsonObject();
            obj.addProperty("block", "vscontrolcraft:" + entry.block());
            obj.addProperty("mass", (Number)entry.mass());
            jsonArray.add((JsonElement)obj);
        });
        Path outputPath = this.generator.getPackOutput().m_245114_().resolve(Path.of("data", "vscontrolcraft", "vs_mass", "masses.json"));
        ControlCraft.LOGGER.info("{}", (Object)outputPath.toAbsolutePath());
        try {
            Files.createDirectories(outputPath.getParent(), new FileAttribute[0]);
            ControlCraftDataProvider.saveStable(cachedOutput, (JsonElement)jsonArray, outputPath);
            if (Files.exists(outputPath, new LinkOption[0])) {
                ControlCraft.LOGGER.info("file exists");
            } else {
                ControlCraft.LOGGER.info("file not exists");
            }
        }
        catch (Exception e) {
            throw new RuntimeException("Failed to save masses.json", e);
        }
        return CompletableFuture.completedFuture(null);
    }

    static void saveStable(CachedOutput cachedOutput, JsonElement jsonElement, Path path) {
        try {
            ByteArrayOutputStream $$3 = new ByteArrayOutputStream();
            HashingOutputStream $$4 = new HashingOutputStream(Hashing.sha1(), (OutputStream)$$3);
            try (JsonWriter $$5 = new JsonWriter((Writer)new OutputStreamWriter((OutputStream)$$4, StandardCharsets.UTF_8));){
                $$5.setSerializeNulls(false);
                $$5.setIndent("  ");
                GsonHelper.m_216207_((JsonWriter)$$5, (JsonElement)jsonElement, (Comparator)f_236068_);
            }
            cachedOutput.m_213871_(path, $$3.toByteArray(), $$4.hash());
        }
        catch (IOException var10) {
            IOException $$6 = var10;
            f_252483_.error("Failed to save file to {}", (Object)path, (Object)$$6);
        }
    }

    @NotNull
    public String m_6055_() {
        return "ControlCraft Mass Data";
    }

    public record MassEntry(String block, double mass) {
    }
}

