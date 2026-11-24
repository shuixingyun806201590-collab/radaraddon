package com.verr1.taov.unstable.commands;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.verr1.taov.unstable.AIServer;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;

public class SchematicSuggestion {
   public static final SuggestionProvider<CommandSourceStack> NAMESPACE_SUGGESTIONS = (context, builder) -> {
      for (String namespace : getNamespaces()) {
         builder.suggest(namespace);
      }

      return builder.buildFuture();
   };
   public static final SuggestionProvider<CommandSourceStack> NAME_SUGGESTIONS = (context, builder) -> {
      String namespace = (String)context.getArgument("namespace", String.class);

      for (String name : getNames(namespace)) {
         builder.suggest(name);
      }

      return builder.buildFuture();
   };

   private static List<String> getNamespaces() {
      return AIServer.SCHEMATICS_MANAGER.getAvailableNamespaces();
   }

   private static List<String> getNames(String namespace) {
      return AIServer.SCHEMATICS_MANAGER.getAvailableNames(namespace);
   }
}
