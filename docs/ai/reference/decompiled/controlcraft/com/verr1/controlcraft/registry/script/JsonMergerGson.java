/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.gson.Gson
 *  com.google.gson.GsonBuilder
 *  com.google.gson.JsonElement
 *  com.google.gson.JsonObject
 *  com.google.gson.JsonParser
 */
package com.verr1.controlcraft.registry.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileAttribute;
import java.util.Comparator;

public class JsonMergerGson {
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static void main(String[] args) {
        String inputDirPath = System.getProperty("user.dir") + "\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\ponder\\en_us";
        String outputFilePath = System.getProperty("user.dir") + "\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\ponder\\all.json";
        try {
            JsonMergerGson.mergeJsonFiles(inputDirPath, outputFilePath);
            System.out.println("JSON files merged successfully!");
            System.out.println("Output: " + new File(outputFilePath).getAbsolutePath());
        }
        catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static void mergeJsonFiles(String inputDirPath, String outputFilePath) throws IOException {
        Path inputDir = Paths.get(inputDirPath, new String[0]);
        if (!Files.isDirectory(inputDir, new LinkOption[0])) {
            throw new IOException("Input path is not a directory: " + inputDirPath);
        }
        Path outputPath = Paths.get(outputFilePath, new String[0]);
        if (outputPath.getParent() != null) {
            Files.createDirectories(outputPath.getParent(), new FileAttribute[0]);
        }
        JsonObject mergedJson = new JsonObject();
        Files.walk(inputDir, new FileVisitOption[0]).filter(x$0 -> Files.isRegularFile(x$0, new LinkOption[0])).filter(path -> path.toString().toLowerCase().endsWith(".json")).sorted(Comparator.comparing(Path::getFileName)).forEach(path -> {
            try {
                String content = Files.readString(path);
                JsonObject json = JsonParser.parseString((String)content).getAsJsonObject();
                json.entrySet().forEach(entry -> mergedJson.add((String)entry.getKey(), (JsonElement)entry.getValue()));
                System.out.println("Processed: " + String.valueOf(path.getFileName()));
            }
            catch (Exception e) {
                System.err.println("Error processing " + String.valueOf(path) + ": " + e.getMessage());
            }
        });
        if (mergedJson.size() == 0) {
            throw new IOException("No valid JSON files found in directory: " + inputDirPath);
        }
        Files.writeString(outputPath, (CharSequence)gson.toJson((JsonElement)mergedJson), new OpenOption[0]);
    }
}

