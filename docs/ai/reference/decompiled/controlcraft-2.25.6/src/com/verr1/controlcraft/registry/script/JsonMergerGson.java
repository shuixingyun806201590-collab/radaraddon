package com.verr1.controlcraft.registry.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;

public class JsonMergerGson {
   private static final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

   public static void main(String[] args) {
      String inputDirPath = System.getProperty("user.dir") + "\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\ponder\\en_us";
      String outputFilePath = System.getProperty("user.dir") + "\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\ponder\\all.json";

      try {
         mergeJsonFiles(inputDirPath, outputFilePath);
         System.out.println("JSON files merged successfully!");
         System.out.println("Output: " + new File(outputFilePath).getAbsolutePath());
      } catch (Exception var4) {
         System.err.println("Error: " + var4.getMessage());
         var4.printStackTrace();
      }
   }

   public static void mergeJsonFiles(String inputDirPath, String outputFilePath) throws IOException {
      Path inputDir = Paths.get(inputDirPath);
      if (!Files.isDirectory(inputDir)) {
         throw new IOException("Input path is not a directory: " + inputDirPath);
      } else {
         Path outputPath = Paths.get(outputFilePath);
         if (outputPath.getParent() != null) {
            Files.createDirectories(outputPath.getParent());
         }

         JsonObject mergedJson = new JsonObject();
         Files.walk(inputDir)
            .filter(x$0 -> Files.isRegularFile(x$0))
            .filter(path -> path.toString().toLowerCase().endsWith(".json"))
            .sorted(Comparator.comparing(Path::getFileName))
            .forEach(path -> {
               try {
                  String content = Files.readString(path);
                  JsonObject json = JsonParser.parseString(content).getAsJsonObject();
                  json.entrySet().forEach(entry -> mergedJson.add((String)entry.getKey(), (JsonElement)entry.getValue()));
                  System.out.println("Processed: " + path.getFileName());
               } catch (Exception var4x) {
                  System.err.println("Error processing " + path + ": " + var4x.getMessage());
               }
            });
         if (mergedJson.size() == 0) {
            throw new IOException("No valid JSON files found in directory: " + inputDirPath);
         } else {
            Files.writeString(outputPath, gson.toJson(mergedJson));
         }
      }
   }
}
