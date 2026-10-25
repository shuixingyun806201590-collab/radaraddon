package com.verr1.taov.foundation.ui.element.item;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedRocketProjectileProperties;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.Vector3dUIField;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen.builder;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.experimental_ai.navigation.debug.AirSamplingDebugItem;
import com.verr1.taov.foundation.ui.TaovUIContents;
import com.verr1.taov.foundation.ui.element.DirectionEnum;
import com.verr1.taov.items.AirHybridPlannerDebugItem;
import com.verr1.taov.items.ballistic_helmet.BallisticHelmet;
import com.verr1.taov.items.master_goggle.MasterGoggleItem;
import com.verr1.taov.util.RecordReflectionUtils;
import java.util.Optional;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class TaovItemUI {
   private static Pair<Double, Double> fetchBallistic(AIWeaponEnum type) {
      Object property = type.factory().property();
      Optional<BallisticPropertiesComponent> ballisticOpt = RecordReflectionUtils.findBallistics(property);
      double _c = 0.0;
      double _g = 0.0;
      if (ballisticOpt.isPresent()) {
         BallisticPropertiesComponent ballistic = ballisticOpt.get();
         _c = ballistic.drag();
         _g = ballistic.gravity();
      }

      return new Pair(_c, _g);
   }

   private static Pair<Double, Double> fetchRkt(AIWeaponEnum type) {
      Object property = type.factory().property();
      Optional<BallisticPropertiesComponent> ballisticOpt = RecordReflectionUtils.findBallistics(property);
      double _tht = 0.0;
      double _vss = 0.0;
      boolean _isRocket = false;
      if (property instanceof RackedRocketProjectileProperties rocket) {
         _tht = (double)rocket.thrustTime();
         _vss = (double)rocket.steadyStateVel();
      }

      return new Pair(_tht, _vss);
   }

   public static GenericSettingScreen createMasterGoggle() {
      DoubleUIField c_bmb = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_C_BMB, TaovUIContents.DRAG_RATIO);
      DoubleUIField g_bmb = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_G_BMB, TaovUIContents.GRAVITY_RATIO);
      DoubleUIField vt_bmb = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_TV_BMB, TaovUIContents.V_TOSS);
      BooleanUIField en_bmb = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_EN_BMB, TaovUIContents.ENABLED);
      BooleanUIField abs_bmb = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_ABS_BMB, TaovUIContents.ABSOLUTE);
      OptionUIField<AIWeaponEnum> bmb_type = new OptionUIField(
            BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, AIWeaponEnum.class, WeaponGroup.BOMB.members(), TaovUIContents.WEAPON.title()
         )
         .onOptionSwitch((self, type) -> {
            Pair<Double, Double> cg = fetchBallistic(type);
            c_bmb.writeGUI((Double)cg.getFirst());
            g_bmb.writeGUI((Double)cg.getSecond());
         });
      DoubleUIField c_gun = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_C_GUN, TaovUIContents.DRAG_RATIO);
      DoubleUIField g_gun = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_G_GUN, TaovUIContents.GRAVITY_RATIO);
      DoubleUIField vt_gun = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_TV_GUN, TaovUIContents.V_TOSS);
      BooleanUIField en_gun = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_EN_GUN, TaovUIContents.ENABLED);
      BooleanUIField abs_gun = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_ABS_GUN, TaovUIContents.ABSOLUTE);
      OptionUIField<AIWeaponEnum> gun_type = new OptionUIField(
            BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, AIWeaponEnum.class, WeaponGroup.AUTOCANNON.members(), TaovUIContents.WEAPON.title()
         )
         .onOptionSwitch((self, type) -> {
            Pair<Double, Double> cg = fetchBallistic(type);
            c_gun.writeGUI((Double)cg.getFirst());
            g_gun.writeGUI((Double)cg.getSecond());
         });
      DoubleUIField c_rkt = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_C_RKT, TaovUIContents.DRAG_RATIO);
      DoubleUIField g_rkt = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_G_RKT, TaovUIContents.GRAVITY_RATIO);
      DoubleUIField vt_rkt = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_TV_RKT, TaovUIContents.V_TOSS);
      DoubleUIField vss_rkt = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_VSS_RKT, TaovUIContents.VSS);
      DoubleUIField tht_rkt = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_THT_RKT, TaovUIContents.THT);
      BooleanUIField en_rkt = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_EN_RKT, TaovUIContents.ENABLED);
      BooleanUIField abs_rkt = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_ABS_RKT, TaovUIContents.ABSOLUTE);
      OptionUIField<AIWeaponEnum> rkt_type = new OptionUIField(
            BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, AIWeaponEnum.class, WeaponGroup.ROCKET.members(), TaovUIContents.WEAPON.title()
         )
         .onOptionSwitch((self, type) -> {
            Pair<Double, Double> cg = fetchBallistic(type);
            Pair<Double, Double> rg = fetchRkt(type);
            c_rkt.writeGUI((Double)cg.getFirst());
            g_rkt.writeGUI((Double)cg.getSecond());
            tht_rkt.writeGUI((Double)rg.getFirst());
            vss_rkt.writeGUI((Double)rg.getSecond());
         });
      Vector3dUIField off_gun = ItemLayoutFactory.createAsVector3dc(MasterGoggleItem.K_OFF_GUN, TaovUIContents.TOSS_OFFSET_GUN, 35);
      OptionUIField<DirectionEnum> dir_gun = ItemLayoutFactory.createAsOption(
         MasterGoggleItem.K_DIR_GUN, TaovUIContents.TOSS_DIRECTION_GUN, DirectionEnum.class, DirectionEnum.SOUTH
      );
      BooleanUIField lock_gun = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_LOCK_OFF_GUN, TaovUIContents.ENABLED);
      Vector3dUIField off_bmb = ItemLayoutFactory.createAsVector3dc(MasterGoggleItem.K_OFF_BMB, TaovUIContents.TOSS_OFFSET_BMB, 35);
      OptionUIField<DirectionEnum> dir_bmb = ItemLayoutFactory.createAsOption(
         MasterGoggleItem.K_DIR_BMB, TaovUIContents.TOSS_DIRECTION_BMB, DirectionEnum.class, DirectionEnum.SOUTH
      );
      BooleanUIField lock_bmb = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_LOCK_OFF_BMB, TaovUIContents.ENABLED);
      Vector3dUIField off_rkt = ItemLayoutFactory.createAsVector3dc(MasterGoggleItem.K_OFF_RKT, TaovUIContents.TOSS_OFFSET_RKT, 35);
      OptionUIField<DirectionEnum> dir_rkt = ItemLayoutFactory.createAsOption(
         MasterGoggleItem.K_DIR_RKT, TaovUIContents.TOSS_DIRECTION_RKT, DirectionEnum.class, DirectionEnum.SOUTH
      );
      BooleanUIField lock_rkt = ItemLayoutFactory.createAsBoolean(MasterGoggleItem.K_LOCK_OFF_RKT, TaovUIContents.ENABLED);
      DoubleUIField rad = ItemLayoutFactory.createAsDouble(MasterGoggleItem.K_RADIUS, TaovUIContents.RADIUS);
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{bmb_type, c_bmb, g_bmb, vt_bmb, en_bmb, abs_bmb});
         Converter.alignLabel(new TitleLabelProvider[]{gun_type, c_gun, g_gun, vt_gun, en_gun, abs_gun});
         Converter.alignLabel(new TitleLabelProvider[]{rkt_type, c_rkt, g_rkt, vt_rkt, vss_rkt, tht_rkt, en_rkt, abs_rkt});
         Converter.alignLabel(new TitleLabelProvider[]{dir_gun, dir_bmb, dir_rkt, rad});
         Converter.alignLabel(new TitleLabelProvider[]{off_gun, off_bmb, off_rkt});
         Converter.alignLabel(new TitleLabelProvider[]{lock_gun, lock_bmb, lock_rkt});
      };
      return new builder(BlockPos.f_121853_)
         .withTab(
            "main",
            new VerticalItemFlow.builder()
               .withKeys(
                  MasterGoggleItem.K_C_RKT,
                  MasterGoggleItem.K_G_RKT,
                  MasterGoggleItem.K_TV_RKT,
                  MasterGoggleItem.K_VSS_RKT,
                  MasterGoggleItem.K_THT_RKT,
                  MasterGoggleItem.K_EN_RKT,
                  MasterGoggleItem.K_ABS_RKT
               )
               .withPorts(rkt_type, c_rkt, g_rkt, vt_rkt, vss_rkt, tht_rkt, en_rkt, abs_rkt)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "main",
            new VerticalItemFlow.builder()
               .withKeys(MasterGoggleItem.K_C_BMB, MasterGoggleItem.K_G_BMB, MasterGoggleItem.K_TV_BMB, MasterGoggleItem.K_EN_BMB, MasterGoggleItem.K_ABS_BMB)
               .withPorts(bmb_type, c_bmb, g_bmb, vt_bmb, en_bmb, abs_bmb)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "main",
            new VerticalItemFlow.builder()
               .withKeys(MasterGoggleItem.K_C_GUN, MasterGoggleItem.K_G_GUN, MasterGoggleItem.K_TV_GUN, MasterGoggleItem.K_EN_GUN, MasterGoggleItem.K_ABS_GUN)
               .withPorts(gun_type, c_gun, g_gun, vt_gun, en_gun, abs_gun)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "main",
            new VerticalItemFlow.builder()
               .withKeys(
                  MasterGoggleItem.K_DIR_GUN,
                  MasterGoggleItem.K_OFF_GUN,
                  MasterGoggleItem.K_LOCK_OFF_GUN,
                  MasterGoggleItem.K_DIR_BMB,
                  MasterGoggleItem.K_OFF_BMB,
                  MasterGoggleItem.K_LOCK_OFF_BMB,
                  MasterGoggleItem.K_DIR_RKT,
                  MasterGoggleItem.K_OFF_RKT,
                  MasterGoggleItem.K_LOCK_OFF_RKT,
                  MasterGoggleItem.K_RADIUS
               )
               .withPorts(dir_gun, off_gun, lock_gun, dir_bmb, off_bmb, lock_bmb, dir_rkt, off_rkt, lock_rkt, rad)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createBallisticHelmet() {
      DoubleUIField c = ItemLayoutFactory.createAsDouble(BallisticHelmet.K_C, TaovUIContents.DRAG_RATIO);
      DoubleUIField g = ItemLayoutFactory.createAsDouble(BallisticHelmet.K_G, TaovUIContents.GRAVITY_RATIO);
      DoubleUIField vt = ItemLayoutFactory.createAsDouble(BallisticHelmet.K_TV, TaovUIContents.V_TOSS);
      DoubleUIField vss = ItemLayoutFactory.createAsDouble(BallisticHelmet.K_VSS, TaovUIContents.VSS);
      DoubleUIField tht = ItemLayoutFactory.createAsDouble(BallisticHelmet.K_THT, TaovUIContents.THT);
      BooleanUIField rkt = ItemLayoutFactory.createAsBoolean(BallisticHelmet.K_ROCKET, TaovUIContents.ROCKET);
      OptionUIField<AIWeaponEnum> weaponTypes = new OptionUIField(
            BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, AIWeaponEnum.class, TaovUIContents.WEAPON.title()
         )
         .onOptionSwitch((self, type) -> {
            Object property = type.factory().property();
            Optional<BallisticPropertiesComponent> ballisticOpt = RecordReflectionUtils.findBallistics(property);
            double _c = 0.0;
            double _g = 0.0;
            if (ballisticOpt.isPresent()) {
               BallisticPropertiesComponent ballistic = ballisticOpt.get();
               _c = ballistic.drag();
               _g = ballistic.gravity();
            }

            double _tht = 0.0;
            double _vss = 0.0;
            boolean _isRocket = false;
            if (property instanceof RackedRocketProjectileProperties rocket) {
               _tht = (double)rocket.thrustTime();
               _vss = (double)rocket.steadyStateVel();
               _isRocket = true;
            }

            c.writeGUI(_c);
            g.writeGUI(_g);
            vss.writeGUI(_vss);
            tht.writeGUI(_tht);
            rkt.writeGUI(_isRocket);
         });
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{weaponTypes, c, g, vt, vss, tht, rkt});
      return new builder(BlockPos.f_121853_)
         .withTab(
            "main",
            new VerticalItemFlow.builder()
               .withKeys(BallisticHelmet.K_C, BallisticHelmet.K_G, BallisticHelmet.K_TV, BallisticHelmet.K_VSS, BallisticHelmet.K_THT, BallisticHelmet.K_ROCKET)
               .withPorts(weaponTypes, c, g, vt, vss, tht, rkt)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAirHybridPlannerDebugger() {
      Vector3dUIField start = ItemLayoutFactory.createAsVector3dc(AirHybridPlannerDebugItem.K_START, TaovUIContents.PLANNER_START, 42);
      Vector3dUIField goal = ItemLayoutFactory.createAsVector3dc(AirHybridPlannerDebugItem.K_GOAL, TaovUIContents.PLANNER_GOAL, 42);
      DoubleUIField startYaw = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_START_YAW_DEG, TaovUIContents.PLANNER_START_YAW);
      DoubleUIField goalYaw = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_GOAL_YAW_DEG, TaovUIContents.PLANNER_GOAL_YAW);
      DoubleUIField preferredAltitude = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_PREFERRED_ALTITUDE, TaovUIContents.PREFERRED_ALTITUDE);
      DoubleUIField cellSize = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_CELL_SIZE, TaovUIContents.PLANNER_CELL_SIZE);
      DoubleUIField yawBins = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_YAW_BINS, TaovUIContents.PLANNER_YAW_BINS);
      DoubleUIField padding = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_EXTRA_PADDING_CELLS, TaovUIContents.PLANNER_PADDING_CELLS);
      DoubleUIField levelCount = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_LEVEL_COUNT, TaovUIContents.PLANNER_LEVEL_COUNT);
      DoubleUIField levelStep = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_LEVEL_STEP, TaovUIContents.PLANNER_LEVEL_STEP);
      DoubleUIField primitiveLength = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_PRIMITIVE_LENGTH, TaovUIContents.PLANNER_PRIMITIVE_LENGTH);
      DoubleUIField minTurnRadius = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_MIN_TURN_RADIUS, TaovUIContents.PLANNER_TURN_RADIUS);
      DoubleUIField minAgl = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_MIN_AGL, TaovUIContents.PLANNER_MIN_AGL);
      DoubleUIField safeClearance = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_SAFE_CLEARANCE, TaovUIContents.PLANNER_SAFE_CLEARANCE);
      DoubleUIField targetTolerance = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_TARGET_TOLERANCE, TaovUIContents.PLANNER_TARGET_TOLERANCE);
      DoubleUIField analyticDistance = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_ANALYTIC_DISTANCE, TaovUIContents.PLANNER_ANALYTIC_DISTANCE);
      DoubleUIField maxExpandedNodes = ItemLayoutFactory.createAsDouble(
         AirHybridPlannerDebugItem.K_MAX_EXPANDED_NODES, TaovUIContents.PLANNER_MAX_EXPANDED_NODES
      );
      DoubleUIField primitiveSamples = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_PRIMITIVE_SAMPLES, TaovUIContents.PLANNER_PRIMITIVE_SAMPLES);
      DoubleUIField turnPenalty = ItemLayoutFactory.createAsDouble(AirHybridPlannerDebugItem.K_TURN_PENALTY, TaovUIContents.PLANNER_TURN_PENALTY);
      DoubleUIField levelPenalty = ItemLayoutFactory.createAsDouble(
         AirHybridPlannerDebugItem.K_LEVEL_CHANGE_PENALTY, TaovUIContents.PLANNER_LEVEL_CHANGE_PENALTY
      );
      DoubleUIField lowClearancePenalty = ItemLayoutFactory.createAsDouble(
         AirHybridPlannerDebugItem.K_LOW_CLEARANCE_PENALTY, TaovUIContents.PLANNER_LOW_CLEARANCE_PENALTY
      );
      DoubleUIField surfaceSamples = ItemLayoutFactory.createAsDouble(
         AirHybridPlannerDebugItem.K_SURFACE_SAMPLES_PER_CELL, TaovUIContents.PLANNER_SURFACE_SAMPLES
      );
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{start, goal, startYaw, goalYaw, preferredAltitude});
         Converter.alignLabel(
            new TitleLabelProvider[]{cellSize, yawBins, padding, levelCount, levelStep, primitiveLength, minTurnRadius, minAgl, safeClearance}
         );
         Converter.alignLabel(
            new TitleLabelProvider[]{
               targetTolerance, analyticDistance, maxExpandedNodes, primitiveSamples, turnPenalty, levelPenalty, lowClearancePenalty, surfaceSamples
            }
         );
      };
      return new builder(BlockPos.f_121853_)
         .withTab(
            "points",
            new VerticalItemFlow.builder()
               .withKeys(
                  AirHybridPlannerDebugItem.K_START,
                  AirHybridPlannerDebugItem.K_GOAL,
                  AirHybridPlannerDebugItem.K_START_YAW_DEG,
                  AirHybridPlannerDebugItem.K_GOAL_YAW_DEG,
                  AirHybridPlannerDebugItem.K_PREFERRED_ALTITUDE
               )
               .withPorts(start, goal, startYaw, goalYaw, preferredAltitude)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "shape",
            new VerticalItemFlow.builder()
               .withKeys(
                  AirHybridPlannerDebugItem.K_CELL_SIZE,
                  AirHybridPlannerDebugItem.K_YAW_BINS,
                  AirHybridPlannerDebugItem.K_EXTRA_PADDING_CELLS,
                  AirHybridPlannerDebugItem.K_LEVEL_COUNT,
                  AirHybridPlannerDebugItem.K_LEVEL_STEP,
                  AirHybridPlannerDebugItem.K_PRIMITIVE_LENGTH,
                  AirHybridPlannerDebugItem.K_MIN_TURN_RADIUS,
                  AirHybridPlannerDebugItem.K_MIN_AGL,
                  AirHybridPlannerDebugItem.K_SAFE_CLEARANCE
               )
               .withPorts(cellSize, yawBins, padding, levelCount, levelStep, primitiveLength, minTurnRadius, minAgl, safeClearance)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "search",
            new VerticalItemFlow.builder()
               .withKeys(
                  AirHybridPlannerDebugItem.K_TARGET_TOLERANCE,
                  AirHybridPlannerDebugItem.K_ANALYTIC_DISTANCE,
                  AirHybridPlannerDebugItem.K_MAX_EXPANDED_NODES,
                  AirHybridPlannerDebugItem.K_PRIMITIVE_SAMPLES,
                  AirHybridPlannerDebugItem.K_TURN_PENALTY,
                  AirHybridPlannerDebugItem.K_LEVEL_CHANGE_PENALTY,
                  AirHybridPlannerDebugItem.K_LOW_CLEARANCE_PENALTY,
                  AirHybridPlannerDebugItem.K_SURFACE_SAMPLES_PER_CELL
               )
               .withPorts(targetTolerance, analyticDistance, maxExpandedNodes, primitiveSamples, turnPenalty, levelPenalty, lowClearancePenalty, surfaceSamples)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAirSamplingDebugger() {
      DoubleUIField probeDistance = ItemLayoutFactory.createAsDouble(AirSamplingDebugItem.K_PROBE_DISTANCE, TaovUIContents.SAMPLING_PROBE_DISTANCE);
      DoubleUIField terrainWidth = ItemLayoutFactory.createAsDouble(AirSamplingDebugItem.K_TERRAIN_CORRIDOR_HALF_WIDTH, TaovUIContents.SAMPLING_TERRAIN_WIDTH);
      DoubleUIField avoidanceWidth = ItemLayoutFactory.createAsDouble(
         AirSamplingDebugItem.K_AVOIDANCE_CORRIDOR_HALF_WIDTH, TaovUIContents.SAMPLING_AVOIDANCE_WIDTH
      );
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{probeDistance, terrainWidth, avoidanceWidth});
      return new builder(BlockPos.f_121853_)
         .withTab(
            "sampling",
            new VerticalItemFlow.builder()
               .withKeys(
                  AirSamplingDebugItem.K_PROBE_DISTANCE,
                  AirSamplingDebugItem.K_TERRAIN_CORRIDOR_HALF_WIDTH,
                  AirSamplingDebugItem.K_AVOIDANCE_CORRIDOR_HALF_WIDTH
               )
               .withPorts(probeDistance, terrainWidth, avoidanceWidth)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }
}
