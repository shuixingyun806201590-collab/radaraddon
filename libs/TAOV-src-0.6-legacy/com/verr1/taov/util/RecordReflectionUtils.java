package com.verr1.taov.util;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public final class RecordReflectionUtils {
   private RecordReflectionUtils() {
   }

   public static Optional<BallisticPropertiesComponent> findBallistics(Object recordInstance) {
      if (recordInstance == null) {
         return Optional.empty();
      } else {
         Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
         return findBallisticsRec(recordInstance, visited, 6);
      }
   }

   private static Optional<BallisticPropertiesComponent> findBallisticsRec(Object obj, Set<Object> visited, int depth) {
      if (obj != null && depth > 0) {
         if (!isPrimitiveOrWrapper(obj.getClass()) && !visited.add(obj)) {
            return Optional.empty();
         } else if (obj instanceof BallisticPropertiesComponent b) {
            return Optional.of(b);
         } else {
            Class<?> cls = obj.getClass();
            if (cls.isRecord()) {
               try {
                  for (RecordComponent rc : cls.getRecordComponents()) {
                     Method acc = rc.getAccessor();
                     acc.setAccessible(true);
                     Object val = acc.invoke(obj);
                     Optional<BallisticPropertiesComponent> found = findBallisticsRec(val, visited, depth - 1);
                     if (found.isPresent()) {
                        return found;
                     }
                  }
               } catch (ReflectiveOperationException var12) {
                  return Optional.empty();
               }

               return Optional.empty();
            } else if (obj.getClass().isArray()) {
               int len = Array.getLength(obj);

               for (int i = 0; i < len; i++) {
                  Object e = Array.get(obj, i);
                  Optional<BallisticPropertiesComponent> found = findBallisticsRec(e, visited, depth - 1);
                  if (found.isPresent()) {
                     return found;
                  }
               }

               return Optional.empty();
            } else if (obj instanceof Iterable) {
               for (Object e : (Iterable)obj) {
                  Optional<BallisticPropertiesComponent> found = findBallisticsRec(e, visited, depth - 1);
                  if (found.isPresent()) {
                     return found;
                  }
               }

               return Optional.empty();
            } else if (obj instanceof Map<?, ?> map) {
               for (Object v : map.values()) {
                  Optional<BallisticPropertiesComponent> found = findBallisticsRec(v, visited, depth - 1);
                  if (found.isPresent()) {
                     return found;
                  }
               }

               return Optional.empty();
            } else if (obj instanceof Optional<?> opt) {
               return opt.isPresent() ? findBallisticsRec(opt.get(), visited, depth - 1) : Optional.empty();
            } else {
               for (Method m : cls.getMethods()) {
                  if (m.getParameterCount() == 0 && m.getReturnType() != void.class) {
                     String name = m.getName();
                     if (name.startsWith("get") && name.length() > 3 || name.startsWith("is")) {
                        try {
                           Object val = m.invoke(obj);
                           Optional<BallisticPropertiesComponent> found = findBallisticsRec(val, visited, depth - 1);
                           if (found.isPresent()) {
                              return found;
                           }
                        } catch (ReflectiveOperationException var11) {
                        }
                     }
                  }
               }

               return Optional.empty();
            }
         }
      } else {
         return Optional.empty();
      }
   }

   private static boolean isPrimitiveOrWrapper(Class<?> c) {
      return c.isPrimitive()
         || c == String.class
         || c == Boolean.class
         || c == Byte.class
         || c == Character.class
         || c == Short.class
         || c == Integer.class
         || c == Long.class
         || c == Float.class
         || c == Double.class
         || c == Void.class;
   }
}
