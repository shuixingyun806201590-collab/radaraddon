package com.verr1.controlcraft.registry.datagen;

import com.google.common.hash.Hashing;
import com.google.common.hash.HashingOutputStream;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.verr1.controlcraft.ControlCraft;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.DataProvider;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.NotNull;

public class ControlCraftDataProvider implements DataProvider {
   private final DataGenerator generator;

   public ControlCraftDataProvider(DataGenerator generator) {
      this.generator = generator;
   }

   @NotNull
   public CompletableFuture<?> m_213708_(@NotNull CachedOutput cachedOutput) {
      List<ControlCraftDataProvider.MassEntry> masses = Arrays.stream(VsMasses.values())
         .map(s -> new ControlCraftDataProvider.MassEntry(s.ID, s.mass))
         .toList();
      JsonArray jsonArray = new JsonArray();
      masses.forEach(entry -> {
         JsonObject obj = new JsonObject();
         obj.addProperty("block", "vscontrolcraft:" + entry.block());
         obj.addProperty("mass", entry.mass());
         jsonArray.add(obj);
      });
      Path outputPath = this.generator.getPackOutput().m_245114_().resolve(Path.of("data", "vscontrolcraft", "vs_mass", "masses.json"));
      ControlCraft.LOGGER.info("{}", outputPath.toAbsolutePath());

      try {
         Files.createDirectories(outputPath.getParent());
         saveStable(cachedOutput, jsonArray, outputPath);
         if (Files.exists(outputPath)) {
            ControlCraft.LOGGER.info("file exists");
         } else {
            ControlCraft.LOGGER.info("file not exists");
         }
      } catch (Exception var6) {
         throw new RuntimeException("Failed to save masses.json", var6);
      }

      return CompletableFuture.completedFuture(null);
   }

   static void saveStable(CachedOutput cachedOutput, JsonElement jsonElement, Path path) {
      try {
         ByteArrayOutputStream $$3 = new ByteArrayOutputStream();
         HashingOutputStream $$4 = new HashingOutputStream(Hashing.sha1(), $$3);
         JsonWriter $$5 = new JsonWriter(new OutputStreamWriter($$4, StandardCharsets.UTF_8));

         try {
            $$5.setSerializeNulls(false);
            $$5.setIndent("  ");
            GsonHelper.m_216207_($$5, jsonElement, f_236068_);
         } catch (Throwable var9) {
            try {
               $$5.close();
            } catch (Throwable var8) {
               var9.addSuppressed(var8);
            }

            throw var9;
         }

         $$5.close();
         cachedOutput.m_213871_(path, $$3.toByteArray(), $$4.hash());
      } catch (IOException var101) {
         f_252483_.error("Failed to save file to {}", path, var101);
      }
   }

   @NotNull
   public String m_6055_() {
      return "ControlCraft Mass Data";
   }

   public static record MassEntry(String block, double mass) {
   }
}
