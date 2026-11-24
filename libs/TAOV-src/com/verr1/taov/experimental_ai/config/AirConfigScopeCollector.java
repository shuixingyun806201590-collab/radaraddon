package com.verr1.taov.experimental_ai.config;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public class AirConfigScopeCollector {
   private AirConfigScopeCollector() {
   }

   public static List<AirConfigScope> collect(Object root) {
      if (root == null) {
         return List.of();
      } else {
         List<AirConfigScope> scopes = new ArrayList<>();
         Set<Object> stack = Collections.newSetFromMap(new IdentityHashMap<>());
         collectInto(root, null, scopes, stack);
         return List.copyOf(scopes);
      }
   }

   private static void collectInto(Object target, String pathHint, List<AirConfigScope> scopes, Set<Object> stack) {
      if (target != null && !stack.contains(target)) {
         stack.add(target);

         try {
            String selfPath = resolveSelfPath(target.getClass(), pathHint);
            if (!selfPath.isBlank()) {
               scopes.add(new AirConfigScope(selfPath, target));
            }

            for (Field field : AirConfigReflection.instanceFields(target.getClass())) {
               AIModule module = field.getAnnotation(AIModule.class);
               if (module != null) {
                  Object child = readField(target, field);
                  if (child != null) {
                     String segment = module.value().isBlank() ? field.getName() : module.value().trim();
                     if (!segment.isBlank()) {
                        String childPath = selfPath.isBlank() ? segment : selfPath + "." + segment;
                        collectInto(child, childPath, scopes, stack);
                     }
                  }
               }
            }
         } finally {
            stack.remove(target);
         }
      }
   }

   private static String resolveSelfPath(Class<?> type, String pathHint) {
      if (pathHint != null) {
         return pathHint.trim();
      } else {
         AIConfigScope marker = type.getAnnotation(AIConfigScope.class);
         return marker == null ? "" : marker.value().trim();
      }
   }

   private static Object readField(Object target, Field field) {
      boolean previous = field.canAccess(target);

      Object var4;
      try {
         field.setAccessible(true);
         return field.get(target);
      } catch (IllegalAccessException var8) {
         var4 = null;
      } finally {
         field.setAccessible(previous);
      }

      return var4;
   }
}
