package com.verr1.taov.index;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.simibubi.create.foundation.utility.FilesHelper;
import com.tterrag.registrate.providers.ProviderType;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.type.descriptive.FireMode;
import com.verr1.taov.foundation.type.descriptive.ReloadMode;
import com.verr1.taov.foundation.type.descriptive.VehiclePositioningMode;
import com.verr1.taov.foundation.type.descriptive.VehicleSpawnMode;
import com.verr1.taov.foundation.ui.TaovUIContents;
import com.verr1.taov.index.datagen.TaovDataProvider;
import java.util.HashMap;
import java.util.Map.Entry;
import java.util.function.BiConsumer;
import net.minecraftforge.data.event.GatherDataEvent;

public class TaovDataGen {
   private static final HashMap<String, String> EXTRA_DESCRIPTIONS = new HashMap<>();

   public static void gatherData(GatherDataEvent event) {
      event.getGenerator().addProvider(event.includeServer(), new TaovDataProvider(event.getGenerator()));
      TaovMod.REGISTRATE.addDataGenerator(ProviderType.LANG, provider -> {
         BiConsumer<String, String> langConsumer = provider::add;
         provideDefaultLang(langConsumer);
         provideExtra(langConsumer);
      });
   }

   public static void registerExtraDescriptions(String key, String value) {
      EXTRA_DESCRIPTIONS.put(key, value);
   }

   public static void provideExtra(BiConsumer<String, String> consumer) {
      for (Entry<String, String> entry : EXTRA_DESCRIPTIONS.entrySet()) {
         String key = entry.getKey();
         String value = entry.getValue();
         consumer.accept(key, value);
      }
   }

   private static void provideDefaultLang(BiConsumer<String, String> consumer) {
      String path = "assets/taov_core/lang/default/taov_core.json";
      JsonElement jsonElement = FilesHelper.loadJsonResource(path);
      if (jsonElement == null) {
         throw new IllegalStateException(String.format("Could not find default lang file: %s", path));
      } else {
         JsonObject jsonObject = jsonElement.getAsJsonObject();

         for (Entry<String, JsonElement> entry : jsonObject.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue().getAsString();
            consumer.accept(key, value);
         }
      }
   }

   private static void providePonderLang(BiConsumer<String, String> consumer) {
      String path = "assets/taov_core/lang/ponder/all.json";
      JsonElement jsonElement = FilesHelper.loadJsonResource(path);
      if (jsonElement == null) {
         throw new IllegalStateException(String.format("Could not find default lang file: %s", path));
      } else {
         JsonObject jsonObject = jsonElement.getAsJsonObject();

         for (Entry<String, JsonElement> entry : jsonObject.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue().getAsString();
            consumer.accept(key, value);
         }
      }
   }

   public static void registerEnumDescriptions() {
      TaovUIContents.register();
      FireMode.register();
      ReloadMode.register();
      VehiclePositioningMode.register();
      VehicleSpawnMode.register();
   }
}
