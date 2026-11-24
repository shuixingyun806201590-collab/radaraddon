package com.verr1.taov.experimental.decide.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record AirTreeConfigSchema(String typeId, List<AirTreeConfigField> fields) {
   public AirTreeConfigSchema(String typeId, List<AirTreeConfigField> fields) {
      fields = List.copyOf(fields);
      this.typeId = typeId;
      this.fields = fields;
   }

   public AirTreeConfig toDefaultConfig() {
      Map<String, Object> defaults = new LinkedHashMap<>();

      for (AirTreeConfigField field : this.fields) {
         defaults.put(field.key(), field.defaultValue());
      }

      AirTreeConfig config = new AirTreeConfig();
      defaults.forEach(config::set);
      return config;
   }
}
