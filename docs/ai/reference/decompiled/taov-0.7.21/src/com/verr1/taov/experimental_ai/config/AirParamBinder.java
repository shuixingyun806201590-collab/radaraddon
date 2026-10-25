package com.verr1.taov.experimental_ai.config;

import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeNodeDef;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public class AirParamBinder {
   private AirParamBinder() {
   }

   public static void bind(AirTreeDefinition definition, AirTreeConfig config) {
      Set<Object> stack = Collections.newSetFromMap(new IdentityHashMap<>());
      bindNode(definition.root(), definition.root().id(), config, stack);
   }

   public static void bind(Object definition, AirTreeConfig config) {
      if (definition instanceof AirTreeDefinition treeDefinition) {
         bind(treeDefinition, config);
      } else {
         Set<Object> stack = Collections.newSetFromMap(new IdentityHashMap<>());
         Object root = invoke(definition, "root");
         String rootId = stringValue(invoke(root, "id"));
         bindGenericNode(root, rootId, config, stack);
      }
   }

   private static void bindNode(AirTreeNodeDef nodeDef, String nodePath, AirTreeConfig config, Set<Object> stack) {
      applyObjectFields(nodeDef.node(), nodePath, config, stack);

      for (AirTreeNodeDef child : nodeDef.children()) {
         bindNode(child, nodePath + "." + child.id(), config, stack);
      }
   }

   private static void bindGenericNode(Object nodeDef, String nodePath, AirTreeConfig config, Set<Object> stack) {
      applyObjectFields(invoke(nodeDef, "node"), nodePath, config, stack);

      for (Object child : iterableOf(invoke(nodeDef, "children"))) {
         bindGenericNode(child, nodePath + "." + stringValue(invoke(child, "id")), config, stack);
      }
   }

   private static void applyObjectFields(Object target, String currentPath, AirTreeConfig config, Set<Object> stack) {
      if (target != null && !stack.contains(target)) {
         stack.add(target);

         try {
            for (Field field : AirConfigReflection.instanceFields(target.getClass())) {
               AIParam marker = field.getAnnotation(AIParam.class);
               if (marker != null && !Modifier.isFinal(field.getModifiers())) {
                  String fieldKey = marker.key().isBlank() ? field.getName() : marker.key();
                  String configKey = currentPath + "." + fieldKey;
                  Object rawValue = config.get(configKey).orElse(null);
                  if (rawValue != null) {
                     boolean previous = field.canAccess(target);

                     try {
                        field.setAccessible(true);
                        Object converted = convert(rawValue, field.getType());
                        if (converted != null) {
                           field.set(target, converted);
                        }
                     } catch (IllegalAccessException var20) {
                     } finally {
                        field.setAccessible(previous);
                     }
                  }
               }
            }

            for (Field fieldx : AirConfigReflection.instanceFields(target.getClass())) {
               AIModule module = fieldx.getAnnotation(AIModule.class);
               if (module != null) {
                  Object child = readField(target, fieldx);
                  if (child != null) {
                     String segment = resolveModuleSegment(fieldx, module);
                     if (!segment.isBlank()) {
                        applyObjectFields(child, currentPath + "." + segment, config, stack);
                     }
                  }
               }
            }
         } finally {
            stack.remove(target);
         }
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

   private static String resolveModuleSegment(Field field, AIModule marker) {
      return marker.value().isBlank() ? field.getName() : marker.value().trim();
   }

   private static Object invoke(Object target, String methodName) {
      if (target == null) {
         return null;
      } else {
         try {
            return target.getClass().getMethod(methodName).invoke(target);
         } catch (ReflectiveOperationException var3) {
            throw new IllegalStateException("Unable to invoke " + methodName + " on " + target.getClass().getName(), var3);
         }
      }
   }

   private static Iterable<?> iterableOf(Object value) {
      return (Iterable<?>)(value instanceof Iterable<?> iterable ? iterable : List.of());
   }

   private static String stringValue(Object value) {
      return value == null ? "" : String.valueOf(value);
   }

   private static Object convert(Object value, Class<?> targetType) {
      if (value == null) {
         return null;
      } else if (targetType.isInstance(value)) {
         return value;
      } else {
         if (targetType == double.class || targetType == Double.class) {
            if (value instanceof Number number) {
               return number.doubleValue();
            }

            if (value instanceof String text) {
               try {
                  return Double.parseDouble(text);
               } catch (NumberFormatException var4) {
                  return null;
               }
            }
         }

         if (targetType == int.class || targetType == Integer.class) {
            if (value instanceof Number number) {
               return number.intValue();
            }

            if (value instanceof String text) {
               try {
                  return Integer.parseInt(text);
               } catch (NumberFormatException var5) {
                  return null;
               }
            }
         }

         if (targetType == boolean.class || targetType == Boolean.class) {
            if (value instanceof Boolean) {
               return (Boolean)value;
            }

            if (value instanceof Number number) {
               return number.intValue() != 0;
            }

            if (value instanceof String text) {
               return Boolean.parseBoolean(text);
            }
         }

         return targetType == String.class ? String.valueOf(value) : null;
      }
   }
}
