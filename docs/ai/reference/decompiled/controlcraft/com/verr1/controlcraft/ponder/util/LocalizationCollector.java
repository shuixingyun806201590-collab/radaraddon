/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.gson.Gson
 *  com.google.gson.GsonBuilder
 *  com.google.gson.JsonElement
 *  com.google.gson.JsonObject
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.ponder.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

public class LocalizationCollector {
    public static boolean ENABLED = false;
    public static final String OUTPUT_PATH_PREFIX = System.getProperty("user.dir") + "\\..\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\ponder\\en_us\\";
    private boolean closed = false;
    List<String> collected = new ArrayList<String>();
    int calls = 0;
    final String title;

    public LocalizationCollector(String title) {
        this.title = title;
    }

    public String collect(String newText) {
        ++this.calls;
        if (ENABLED) {
            this.collected.add(newText);
            return newText;
        }
        return Component.m_237115_((String)LocalizationCollector.key(this.calls - 1, this.title)).getString();
    }

    public void end() {
        if (!ENABLED) {
            return;
        }
        if (this.closed) {
            throw new IllegalStateException("LocalizationCollector is already closed for " + this.title);
        }
        this.closed = true;
        try {
            this.writeJsonFile(OUTPUT_PATH_PREFIX + this.title + ".json");
        }
        catch (IOException e) {
            throw new RuntimeException("Failed to write localization file", e);
        }
    }

    private static String key(int calls, String title) {
        return "vscontrolcraft.ponder." + title + ".text." + calls;
    }

    private void writeJsonFile(String path) throws IOException {
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        JsonObject jsonObject = new JsonObject();
        for (int i = 0; i < this.collected.size(); ++i) {
            jsonObject.addProperty(LocalizationCollector.key(i, this.title), this.collected.get(i));
        }
        try {
            Path parentDir = Paths.get(path, new String[0]).getParent();
            if (parentDir != null) {
                Files.createDirectories(parentDir, new FileAttribute[0]);
            }
        }
        catch (IOException e) {
            throw new RuntimeException("Failed to create directories for path: " + path, e);
        }
        try (FileWriter writer = new FileWriter(path);){
            gson.toJson((JsonElement)jsonObject, (Appendable)writer);
        }
    }
}

