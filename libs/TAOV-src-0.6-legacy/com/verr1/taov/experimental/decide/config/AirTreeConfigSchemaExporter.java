package com.verr1.taov.experimental.decide.config;

import com.verr1.taov.experimental.decide.tree.AirTreeDefinition;
import com.verr1.taov.experimental.decide.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

public class AirTreeConfigSchemaExporter {
   private AirTreeConfigSchemaExporter() {
   }

   public static AirTreeConfigSchema export(AirTreeDefinition definition) {
      List<AirTreeConfigField> fields = new ArrayList<>();
      collect(definition.root(), definition.root().id(), fields);
      return new AirTreeConfigSchema(definition.typeId(), fields);
   }

   private static void collect(AirTreeNodeDef nodeDef, String nodePath, List<AirTreeConfigField> fields) {
      collectNodeFields(nodeDef.node(), nodePath, fields);

      for (AirTreeNodeDef child : nodeDef.children()) {
         collect(child, nodePath + "." + child.id(), fields);
      }
   }

   private static void collectNodeFields(Node node, String nodePath, List<AirTreeConfigField> fields) {
      for (Field field : node.getClass().getDeclaredFields()) {
         AIParam marker = field.getAnnotation(AIParam.class);
         if (marker != null) {
            boolean previous = field.canAccess(node);

            try {
               field.setAccessible(true);
               String fieldKey = resolveFieldKey(field, marker);
               Object defaultValue = field.get(node);
               fields.add(
                  new AirTreeConfigField(
                     nodePath + "." + fieldKey,
                     nodePath,
                     field.getName(),
                     field.getType().getSimpleName(),
                     defaultValue,
                     marker.description(),
                     marker.min(),
                     marker.max()
                  )
               );
            } catch (IllegalAccessException var14) {
            } finally {
               field.setAccessible(previous);
            }
         }
      }
   }

   private static String resolveFieldKey(Field field, AIParam marker) {
      return marker.key().isBlank() ? field.getName() : marker.key();
   }
}
