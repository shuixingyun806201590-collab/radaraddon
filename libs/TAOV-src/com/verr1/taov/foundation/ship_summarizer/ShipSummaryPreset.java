package com.verr1.taov.foundation.ship_summarizer;

import java.util.List;

public final class ShipSummaryPreset {
   public static final String COUNT_KEY = "count";
   public static final String CANNON_KEY = "cannons";
   public static final List<ShipSummaryPreset.Collector> COLLECTORS = List.of(
      new ShipSummaryPreset.Collector(
         "main_cannons",
         "taov_core:ai_big_cannon_controller",
         List.of(
            new ShipSummaryPreset.FieldSpec("saveloads.shoot_range", "shoot_range"),
            new ShipSummaryPreset.FieldSpec("saveloads.base_reload_time", "base_reload_time"),
            new ShipSummaryPreset.FieldSpec("saveloads.charges", "charges"),
            new ShipSummaryPreset.FieldSpec("saveloads.range_left", "range_left"),
            new ShipSummaryPreset.FieldSpec("saveloads.range_right", "range_right"),
            new ShipSummaryPreset.FieldSpec("saveloads.range_up", "max_elevation"),
            new ShipSummaryPreset.FieldSpec("saveloads.fire_mode", "fire_mode"),
            new ShipSummaryPreset.FieldSpec("saveloads.spread constant", "spread_constant"),
            new ShipSummaryPreset.FieldSpec("saveloads.spread coefficient", "spread_coefficient"),
            new ShipSummaryPreset.FieldSpec("saveloads.inventory.Items[0].id", "default_ammo"),
            new ShipSummaryPreset.FieldSpec("saveloads.inventory.Items[0].tag.BlockEntityTag.Fuze.id", "fuze")
         ),
         ShipSummaryPreset.MergeMode.BY_FIELDS,
         List.of("shoot_range", "charges", "default_ammo", "cannons"),
         true
      ),
      new ShipSummaryPreset.Collector(
         "helms",
         "taov_core:ai_helm",
         List.of(
            new ShipSummaryPreset.FieldSpec("saveloads.cruise_max_acc", "cruise_max_acc"),
            new ShipSummaryPreset.FieldSpec("saveloads.cruise_max_omega", "cruise_max_omega")
         ),
         ShipSummaryPreset.MergeMode.ALL_FIELDS,
         List.of(),
         false
      ),
      new ShipSummaryPreset.Collector(
         "navigators",
         "taov_core:naval_navigator",
         List.of(
            new ShipSummaryPreset.FieldSpec("saveloads.cruise_max_v", "cruise_max_speed"),
            new ShipSummaryPreset.FieldSpec("saveloads.cruise_max_w", "cruise_max_turn_rate"),
            new ShipSummaryPreset.FieldSpec("saveloads.min_distance_to_target", "min_distance_to_target")
         ),
         ShipSummaryPreset.MergeMode.ALL_FIELDS,
         List.of(),
         false
      ),
      new ShipSummaryPreset.Collector(
         "ai_managers",
         "taov_core:ai_manager",
         List.of(
            new ShipSummaryPreset.FieldSpec("saveloads.loot_path", "loot_table"),
            new ShipSummaryPreset.FieldSpec("saveloads.loot_nums", "loot_count"),
            new ShipSummaryPreset.FieldSpec("saveloads.mass_deadline", "sink_mass_threshold")
         ),
         ShipSummaryPreset.MergeMode.ALL_FIELDS,
         List.of(),
         false
      )
   );

   private ShipSummaryPreset() {
   }

   public static record Collector(
      String section,
      String matchBlockEntityId,
      List<ShipSummaryPreset.FieldSpec> fields,
      ShipSummaryPreset.MergeMode mergeMode,
      List<String> mergeFields,
      boolean attachCannons
   ) {
   }

   public static record FieldSpec(String path, String outName) {
   }

   public static enum MergeMode {
      NONE,
      ALL_FIELDS,
      BY_FIELDS;
   }
}
