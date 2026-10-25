package com.verr1.controlcraft.registry;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.simibubi.create.foundation.utility.FilesHelper;
import com.tterrag.registrate.providers.ProviderType;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.AnalogTypes;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.FFTypes;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.SensorTypes;
import com.verr1.controlcraft.foundation.type.descriptive.CameraClipType;
import com.verr1.controlcraft.foundation.type.descriptive.CameraViewType;
import com.verr1.controlcraft.foundation.type.descriptive.CheatMode;
import com.verr1.controlcraft.foundation.type.descriptive.ControlChairRotationMode;
import com.verr1.controlcraft.foundation.type.descriptive.GroupPolicy;
import com.verr1.controlcraft.foundation.type.descriptive.LerpType;
import com.verr1.controlcraft.foundation.type.descriptive.LockMode;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.TabType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.foundation.type.descriptive.WandGUIModesType;
import com.verr1.controlcraft.registry.datagen.ControlCraftDataProvider;
import java.util.HashMap;
import java.util.Map.Entry;
import java.util.function.BiConsumer;
import net.minecraftforge.data.event.GatherDataEvent;

public class ControlCraftDataGen {
   private static final HashMap<String, String> EXTRA_DESCRIPTIONS = new HashMap<>();

   public static void gatherData(GatherDataEvent event) {
      event.getGenerator().addProvider(event.includeServer(), new ControlCraftDataProvider(event.getGenerator()));
      ControlCraft.REGISTRATE.addDataGenerator(ProviderType.LANG, provider -> {
         BiConsumer<String, String> langConsumer = provider::add;
         provideDefaultLang(langConsumer);
         providePonderLang(langConsumer);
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
      String path = "assets/vscontrolcraft/lang/default/vscontrolcraft.json";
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
      String path = "assets/vscontrolcraft/lang/ponder/all.json";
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
      CheatMode.register();
      WandGUIModesType.register();
      LockMode.register();
      SlotType.register();
      SlotDirection.register();
      MiscDescription.register();
      UIContents.register();
      TargetMode.register();
      CameraClipType.register();
      CameraViewType.register();
      ControlChairRotationMode.register();
      TabType.register();
      GroupPolicy.register();
      LerpType.register();
      GateTypes.register();
      FFTypes.register();
      AnalogTypes.register();
      SensorTypes.register();
   }
}
