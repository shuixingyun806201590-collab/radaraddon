package com.verr1.controlcraft.ponder.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

public class LocalizationCollector {
   public static boolean ENABLED = false;
   public static final String OUTPUT_PATH_PREFIX = System.getProperty("user.dir") + "\\..\\src\\main\\resources\\assets\\vscontrolcraft\\lang\\ponder\\en_us\\";
   private boolean closed = false;
   List<String> collected = new ArrayList<>();
   int calls = 0;
   final String title;

   public LocalizationCollector(String title) {
      this.title = title;
   }

   public String collect(String newText) {
      this.calls++;
      if (ENABLED) {
         this.collected.add(newText);
         return newText;
      } else {
         return Component.m_237115_(key(this.calls - 1, this.title)).getString();
      }
   }

   public void end() {
      if (ENABLED) {
         if (this.closed) {
            throw new IllegalStateException("LocalizationCollector is already closed for " + this.title);
         } else {
            this.closed = true;

            try {
               this.writeJsonFile(OUTPUT_PATH_PREFIX + this.title + ".json");
            } catch (IOException var2) {
               throw new RuntimeException("Failed to write localization file", var2);
            }
         }
      }
   }

   private static String key(int calls, String title) {
      return "vscontrolcraft.ponder." + title + ".text." + calls;
   }

   private void writeJsonFile(String path) throws IOException {
      Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
      JsonObject jsonObject = new JsonObject();

      for (int i = 0; i < this.collected.size(); i++) {
         jsonObject.addProperty(key(i, this.title), this.collected.get(i));
      }

      try {
         Path parentDir = Paths.get(path).getParent();
         if (parentDir != null) {
            Files.createDirectories(parentDir);
         }
      } catch (IOException var9) {
         throw new RuntimeException("Failed to create directories for path: " + path, var9);
      }

      try (FileWriter writer = new FileWriter(path)) {
         gson.toJson(jsonObject, writer);
      }
   }
}
