package com.verr1.taov.experimental_ai.config;

import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeNodeDef;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public class AirTreeConfigSchemaExporter {
   private AirTreeConfigSchemaExporter() {
   }

   public static AirTreeConfigSchema export(AirTreeDefinition definition) {
      List<AirTreeConfigField> fields = new ArrayList<>();
      Set<Object> stack = Collections.newSetFromMap(new IdentityHashMap<>());
      collect(definition.root(), definition.root().id(), fields, stack);
      return new AirTreeConfigSchema(definition.typeId(), fields);
   }

   public static AirTreeConfigSchema export(Object definition) {
      if (definition instanceof AirTreeDefinition treeDefinition) {
         return export(treeDefinition);
      } else {
         List<AirTreeConfigField> fields = new ArrayList<>();
         Set<Object> stack = Collections.newSetFromMap(new IdentityHashMap<>());
         Object root = invoke(definition, "root");
         String rootId = stringValue(invoke(root, "id"));
         collectGeneric(root, rootId, fields, stack);
         return new AirTreeConfigSchema(stringValue(invoke(definition, "typeId")), fields);
      }
   }

   private static void collect(AirTreeNodeDef nodeDef, String nodePath, List<AirTreeConfigField> fields, Set<Object> stack) {
      collectObjectFields(nodeDef.node(), nodePath, fields, stack);

      for (AirTreeNodeDef child : nodeDef.children()) {
         collect(child, nodePath + "." + child.id(), fields, stack);
      }
   }

   private static void collectGeneric(Object nodeDef, String nodePath, List<AirTreeConfigField> fields, Set<Object> stack) {
      collectObjectFields(invoke(nodeDef, "node"), nodePath, fields, stack);

      for (Object child : iterableOf(invoke(nodeDef, "children"))) {
         collectGeneric(child, nodePath + "." + stringValue(invoke(child, "id")), fields, stack);
      }
   }

   private static void collectObjectFields(Object target, String currentPath, List<AirTreeConfigField> fields, Set<Object> stack) {
      if (target != null && !stack.contains(target)) {
         stack.add(target);

         try {
            for (Field field : AirConfigReflection.instanceFields(target.getClass())) {
               AIParam marker = field.getAnnotation(AIParam.class);
               if (marker != null) {
                  boolean previous = field.canAccess(target);

                  try {
                     field.setAccessible(true);
                     String fieldKey = resolveFieldKey(field, marker);
                     Object defaultValue = field.get(target);
                     fields.add(
                        new AirTreeConfigField(
                           currentPath + "." + fieldKey,
                           currentPath,
                           field.getName(),
                           field.getType().getSimpleName(),
                           defaultValue,
                           marker.description(),
                           marker.importance(),
                           marker.min(),
                           marker.max()
                        )
                     );
                  } catch (IllegalAccessException var18) {
                  } finally {
                     field.setAccessible(previous);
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
                        collectObjectFields(child, currentPath + "." + segment, fields, stack);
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

   private static String resolveFieldKey(Field field, AIParam marker) {
      return marker.key().isBlank() ? field.getName() : marker.key();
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
}
