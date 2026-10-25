/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.gson.Gson
 *  com.google.gson.GsonBuilder
 *  com.google.gson.JsonElement
 *  com.google.gson.JsonObject
 *  com.google.gson.JsonParser
 *  com.google.gson.JsonSyntaxException
 */
package com.verr1.controlcraft.registry.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.TreeMap;

public class JsonKeySynchronizer {
    public static void main(String[] args) {
        String zhCnPath = System.getProperty("user.dir") + "\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\zh_cn.json";
        String enUsPath = System.getProperty("user.dir") + "\\src\\generated\\resources\\assets\\vscontrolcraft\\lang\\en_us.json";
        try {
            JsonObject zhCnJson = JsonKeySynchronizer.readJsonFile(zhCnPath);
            JsonObject enUsJson = JsonKeySynchronizer.readJsonFile(enUsPath);
            JsonObject updatedZhCn = JsonKeySynchronizer.synchronizeKeys(zhCnJson, enUsJson);
            JsonObject sortedJson = JsonKeySynchronizer.sortJsonKeys(updatedZhCn);
            JsonKeySynchronizer.writeJsonFile(zhCnPath, sortedJson);
            System.out.println("\u540c\u6b65\u5b8c\u6210\uff01\u66f4\u65b0\u540e\u7684\u6587\u4ef6: " + zhCnPath);
        }
        catch (IOException e) {
            System.err.println("\u6587\u4ef6\u9519\u8bef: " + e.getMessage());
        }
        catch (JsonSyntaxException e) {
            System.err.println("JSON\u89e3\u6790\u9519\u8bef: " + e.getMessage());
        }
    }

    private static JsonObject readJsonFile(String path) throws IOException {
        String content = new String(Files.readAllBytes(Paths.get(path, new String[0])));
        return JsonParser.parseString((String)content).getAsJsonObject();
    }

    private static JsonObject synchronizeKeys(JsonObject zhCn, JsonObject enUs) {
        JsonObject result = zhCn.deepCopy();
        for (Map.Entry entry : enUs.entrySet()) {
            String key = (String)entry.getKey();
            JsonElement value = (JsonElement)entry.getValue();
            if (zhCn.has(key)) continue;
            result.add(key, value);
            System.out.println("\u6dfb\u52a0\u7f3a\u5931\u952e: " + key);
        }
        return result;
    }

    private static JsonObject sortJsonKeys(JsonObject json) {
        TreeMap<String, JsonElement> sortedMap = new TreeMap<String, JsonElement>();
        for (Map.Entry entry : json.entrySet()) {
            sortedMap.put((String)entry.getKey(), (JsonElement)entry.getValue());
        }
        JsonObject sortedJson = new JsonObject();
        sortedMap.forEach((arg_0, arg_1) -> ((JsonObject)sortedJson).add(arg_0, arg_1));
        return sortedJson;
    }

    private static void writeJsonFile(String path, JsonObject json) throws IOException {
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        try (FileWriter writer = new FileWriter(path);){
            gson.toJson((JsonElement)json, (Appendable)writer);
        }
    }
}

