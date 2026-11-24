package com.verr1.taov.experimental_ai.config;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

public class AirConfigScopeSchemaExporter {
   private AirConfigScopeSchemaExporter() {
   }

   public static List<AirTreeConfigField> export(List<AirConfigScope> scopes) {
      List<AirTreeConfigField> fields = new ArrayList<>();

      for (AirConfigScope scope : scopes) {
         collectScope(scope, fields);
      }

      return fields;
   }

   private static void collectScope(AirConfigScope scope, List<AirTreeConfigField> fields) {
      Object target = scope.target();

      for (Field field : AirConfigReflection.instanceFields(target.getClass())) {
         AIParam marker = field.getAnnotation(AIParam.class);
         if (marker != null) {
            boolean previous = field.canAccess(target);

            try {
               field.setAccessible(true);
               String fieldKey = marker.key().isBlank() ? field.getName() : marker.key();
               String key = scope.path() + "." + fieldKey;
               Object defaultValue = field.get(target);
               fields.add(
                  new AirTreeConfigField(
                     key,
                     scope.path(),
                     field.getName(),
                     field.getType().getSimpleName(),
                     defaultValue,
                     marker.description(),
                     marker.importance(),
                     marker.min(),
                     marker.max()
                  )
               );
            } catch (IllegalAccessException var13) {
            } finally {
               field.setAccessible(previous);
            }
         }
      }
   }
}
