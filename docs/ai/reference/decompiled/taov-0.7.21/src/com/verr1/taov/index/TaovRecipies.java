package com.verr1.taov.index;

import com.google.gson.JsonObject;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeSerializer;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeBuilder.ProcessingRecipeFactory;
import com.simibubi.create.foundation.recipe.IRecipeTypeInfo;
import com.simibubi.create.foundation.utility.Lang;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.taov.TaovMod;
import com.verr1.taov.recipes.OldEconomyDailyRecipe;
import com.verr1.taov.recipes.StockRefreshRecipe;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

public enum TaovRecipies implements IRecipeTypeInfo {
   STOCK_REFRESH(noSerializer(StockRefreshRecipe::new)),
   OLD_ECONOMY_DAILY(noSerializer(OldEconomyDailyRecipe::new));

   private final ResourceLocation id;
   private final Supplier<RecipeSerializer<?>> serializerObject;
   @Nullable
   private final RecipeType<?> typeObject;
   private final NonNullSupplier<RecipeType<?>> type;

   private TaovRecipies(NonNullSupplier<RecipeSerializer<?>> serializerSupplier, NonNullSupplier<RecipeType<?>> typeSupplier, boolean registerType) {
      String name = Lang.asId(this.name());
      this.id = TaovMod.asResource(name);
      this.serializerObject = registerRecipeSerializer(this.id, serializerSupplier);
      if (registerType) {
         this.typeObject = (RecipeType<?>)typeSupplier.get();
         registerRecipeType(this.id, typeSupplier);
         this.type = typeSupplier;
      } else {
         this.typeObject = null;
         this.type = typeSupplier;
      }
   }

   private TaovRecipies(NonNullSupplier<RecipeSerializer<?>> serializerSupplier) {
      String name = Lang.asId(this.name());
      this.id = TaovMod.asResource(name);
      this.serializerObject = registerRecipeSerializer(this.id, serializerSupplier);
      this.typeObject = simpleType(this.id);
      this.type = () -> this.typeObject;
      registerRecipeType(this.id, this.type);
   }

   private TaovRecipies(ProcessingRecipeFactory<?> processingFactory) {
      this((NonNullSupplier<RecipeSerializer<?>>)(() -> new ProcessingRecipeSerializer(processingFactory)));
   }

   public static <T extends Recipe<?>> RecipeType<T> simpleType(ResourceLocation id) {
      final String stringId = id.toString();
      return new RecipeType<T>() {
         @Override
         public String toString() {
            return stringId;
         }
      };
   }

   public ResourceLocation getId() {
      return this.id;
   }

   public <T extends RecipeSerializer<?>> T getSerializer() {
      return (T)this.serializerObject.get();
   }

   public <T extends RecipeType<?>> T getType() {
      return (T)this.type.get();
   }

   public static void register() {
   }

   private static <T extends Recipe<?>> NonNullSupplier<RecipeSerializer<?>> noSerializer(Function<ResourceLocation, T> prov) {
      return () -> new TaovRecipies.SimpleRecipeSerializer<>(prov);
   }

   public static Supplier<RecipeSerializer<?>> registerRecipeSerializer(ResourceLocation id, NonNullSupplier<RecipeSerializer<?>> sup) {
      return TaovMod.RECIPE_SERIALIZER_REGISTER.register(id.m_135815_(), sup);
   }

   public static void registerRecipeType(ResourceLocation id, Supplier<RecipeType<?>> type) {
      TaovMod.RECIPE_TYPE_REGISTER.register(id.m_135815_(), type);
   }

   private static class SimpleRecipeSerializer<T extends Recipe<?>> implements RecipeSerializer<T> {
      private final Function<ResourceLocation, T> constructor;

      public SimpleRecipeSerializer(Function<ResourceLocation, T> constructor) {
         this.constructor = constructor;
      }

      public T m_6729_(ResourceLocation recipeId, JsonObject serializedRecipe) {
         return this.constructor.apply(recipeId);
      }

      public T m_8005_(ResourceLocation recipeId, FriendlyByteBuf buffer) {
         return this.constructor.apply(recipeId);
      }

      public void m_6178_(FriendlyByteBuf buffer, T recipe) {
      }
   }
}
