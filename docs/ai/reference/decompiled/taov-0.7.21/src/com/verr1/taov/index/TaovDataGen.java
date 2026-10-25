package com.verr1.taov.index;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.simibubi.create.foundation.utility.FilesHelper;
import com.tterrag.registrate.providers.ProviderType;
import com.tterrag.registrate.providers.RegistrateLangProvider;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.loader.ReloaderMode;
import com.verr1.taov.foundation.type.descriptive.FireMode;
import com.verr1.taov.foundation.type.descriptive.ReloadMode;
import com.verr1.taov.foundation.type.descriptive.VehiclePositioningMode;
import com.verr1.taov.foundation.type.descriptive.VehicleSpawnMode;
import com.verr1.taov.foundation.ui.TaovUIContents;
import com.verr1.taov.index.datagen.TaovDataProvider;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Map.Entry;
import java.util.function.BiConsumer;
import net.minecraftforge.common.data.LanguageProvider;
import net.minecraftforge.data.event.GatherDataEvent;

public class TaovDataGen {
   private static final HashMap<String, String> EXTRA_DESCRIPTIONS = new HashMap<>();
   private static final TaovDataGen.DuplicateLangPolicy DEFAULT_LANG_DUPLICATE_POLICY = TaovDataGen.DuplicateLangPolicy.REPLACE_EXISTING;

   public static void gatherData(GatherDataEvent event) {
      event.getGenerator().addProvider(event.includeServer(), new TaovDataProvider(event.getGenerator()));
      TaovMod.REGISTRATE.addDataGenerator(ProviderType.LANG, provider -> {
         Objects.requireNonNull(provider);
         BiConsumer<String, String> langConsumer = createLangConsumer(provider, DEFAULT_LANG_DUPLICATE_POLICY);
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
      ReloaderMode.register();
   }

   private static BiConsumer<String, String> createLangConsumer(RegistrateLangProvider provider, TaovDataGen.DuplicateLangPolicy duplicateLangPolicy) {
      return (key, value) -> addLang(provider, key, value, duplicateLangPolicy);
   }

   private static void addLang(RegistrateLangProvider provider, String key, String value, TaovDataGen.DuplicateLangPolicy duplicateLangPolicy) {
      String existingValue = TaovDataGen.LangReflection.getTranslations(provider).get(key);
      if (existingValue == null) {
         provider.add(key, value);
      } else if (!Objects.equals(existingValue, value)) {
         switch (duplicateLangPolicy) {
            case REPLACE_EXISTING:
               TaovDataGen.LangReflection.replaceTranslation(provider, key, value);
            case KEEP_EXISTING:
            default:
               return;
            case FAIL_ON_CONFLICT:
               throw new IllegalStateException(
                  "Duplicate translation key " + key + " with conflicting values: existing=\"" + existingValue + "\", incoming=\"" + value + "\""
               );
         }
      }
   }

   private static enum DuplicateLangPolicy {
      KEEP_EXISTING,
      REPLACE_EXISTING,
      FAIL_ON_CONFLICT;
   }

   private static final class LangReflection {
      private static Map<String, String> getTranslations(LanguageProvider provider) {
         try {
            return getDataField().get(provider);
         } catch (IllegalAccessException var2) {
            throw new IllegalStateException("Failed to access language provider translations", var2);
         }
      }

      private static void replaceTranslation(RegistrateLangProvider provider, String key, String value) {
         getTranslations(provider).put(key, value);
         getTranslations(getUpsideDownProvider(provider)).put(key, toUpsideDown(provider, value));
      }

      private static LanguageProvider getUpsideDownProvider(RegistrateLangProvider provider) {
         try {
            return (LanguageProvider)getUpsideDownField().get(provider);
         } catch (IllegalAccessException var2) {
            throw new IllegalStateException("Failed to access upside-down language provider", var2);
         }
      }

      private static String toUpsideDown(RegistrateLangProvider provider, String value) {
         try {
            return (String)getUpsideDownMethod().invoke(provider, value);
         } catch (ReflectiveOperationException var3) {
            throw new IllegalStateException("Failed to convert translation to upside-down text", var3);
         }
      }

      private static TaovDataGen.LangReflection.FieldMapAccessor getDataField() {
         return TaovDataGen.LangReflection.Holder.DATA_FIELD;
      }

      private static Field getUpsideDownField() {
         return TaovDataGen.LangReflection.Holder.UPSIDE_DOWN_FIELD;
      }

      private static Method getUpsideDownMethod() {
         return TaovDataGen.LangReflection.Holder.TO_UPSIDE_DOWN_METHOD;
      }

      private static Field findField(Class<?> owner, String name) {
         try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
         } catch (ReflectiveOperationException var3) {
            throw new IllegalStateException("Failed to find field " + owner.getName() + "#" + name, var3);
         }
      }

      private static Method findMethod(Class<?> owner, String name, Class<?>... parameterTypes) {
         try {
            Method method = owner.getDeclaredMethod(name, parameterTypes);
            method.setAccessible(true);
            return method;
         } catch (ReflectiveOperationException var4) {
            throw new IllegalStateException("Failed to find method " + owner.getName() + "#" + name, var4);
         }
      }

      private static final class FieldMapAccessor {
         private final Field field;

         private FieldMapAccessor(Field field) {
            this.field = field;
         }

         private Map<String, String> get(Object owner) throws IllegalAccessException {
            return (Map<String, String>)this.field.get(owner);
         }
      }

      private static final class Holder {
         private static final TaovDataGen.LangReflection.FieldMapAccessor DATA_FIELD = new TaovDataGen.LangReflection.FieldMapAccessor(
            TaovDataGen.LangReflection.findField(LanguageProvider.class, "data")
         );
         private static final Field UPSIDE_DOWN_FIELD = TaovDataGen.LangReflection.findField(RegistrateLangProvider.class, "upsideDown");
         private static final Method TO_UPSIDE_DOWN_METHOD = TaovDataGen.LangReflection.findMethod(RegistrateLangProvider.class, "toUpsideDown", String.class);
      }
   }
}
