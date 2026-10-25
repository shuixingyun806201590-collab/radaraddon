package com.verr1.taov.foundation.ui;

import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIView;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.StringUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.general.UnitUIPanel;
import com.verr1.controlcraft.content.gui.layouts.element.general.Vector3dUIField;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen.builder;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum;
import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_naval.weapon.big_cannon.ExperimentalBigCannonControllerBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.type.descriptive.FireMode;
import com.verr1.taov.foundation.type.descriptive.ReloadMode;
import com.verr1.taov.foundation.type.descriptive.VehiclePositioningMode;
import com.verr1.taov.foundation.type.descriptive.VehicleSpawnMode;
import com.verr1.taov.foundation.ui.element.IntUIField;
import com.verr1.taov.foundation.ui.element.IntUIView;
import com.verr1.taov.foundation.ui.element.KnotsUIView;
import com.verr1.taov.foundation.ui.element.ResponsiveUnitUIPanel;
import com.verr1.taov.foundation.ui.element.StringUIView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class TaovUI {
   public static final String MAIN_SETTINGS = "Settings";
   public static final String SUB_SETTINGS = "Sub Settings";
   public static final String REAL_TIME_METRIC = "Metrics";
   public static final String BALLISTIC_SETTINGS = "Ballistic Settings";
   public static final String FIRE_SETTINGS = "Fire Settings";
   public static final String SPREAD_SETTINGS = "Spread Settings";
   public static final String SPAWN_SETTINGS = "Spawn Settings";

   public static GenericSettingScreen createAutoLoaderScreen(BlockPos pos) {
      DoubleUIField range = new DoubleUIField(pos, TaovNetKeys.LOAD_RANGE, TaovUIContents.LOAD_RANGE.title());
      DoubleUIField trigger = new DoubleUIField(pos, TaovNetKeys.TRIGGER_RANGE, TaovUIContents.TRIGGER_RANGE.title());
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{range, trigger});
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{range, trigger})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createCannonControllerScreen(BlockPos pos) {
      DoubleUIField yaw = new DoubleUIField(pos, TaovNetKeys.TARGET_YAW, TaovUIContents.TARGET_YAW.title());
      DoubleUIField pitch = new DoubleUIField(pos, TaovNetKeys.TARGET_PITCH, TaovUIContents.TARGET_PITCH.title());
      DoubleUIField speed = new DoubleUIField(pos, TaovNetKeys.ROTATION_SPEED, TaovUIContents.ROTATION_SPEED.title());
      DoubleUIField smooth = new DoubleUIField(pos, TaovNetKeys.SMOOTH_ANGLE, TaovUIContents.SMOOTH_ANGLE.title());
      DoubleUIField range_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LEFT, TaovUIContents.RANGE_L.title());
      DoubleUIField range_r = new DoubleUIField(pos, TaovNetKeys.RANGE_RIGHT, TaovUIContents.RANGE_R.title());
      DoubleUIField range_lock_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_LEFT, TaovUIContents.RANGE_LOCK_L.title());
      DoubleUIField range_lock_r = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_RIGHT, TaovUIContents.RANGE_LOCK_R.title());
      DoubleUIField gravity = new DoubleUIField(pos, TaovNetKeys.GRAVITY, TaovUIContents.GRAVITY.title());
      DoubleUIField charges = new DoubleUIField(pos, TaovNetKeys.CHARGES, TaovUIContents.CHARGES.title());
      DoubleUIField cd = new DoubleUIField(pos, TaovNetKeys.CD, TaovUIContents.CD.title());
      DoubleUIField base_reload_time = new DoubleUIField(pos, TaovNetKeys.BASE_RELOAD_TIME, TaovUIContents.BASE_RELOAD_TIME.title());
      DoubleUIField max_reload_time = new DoubleUIField(pos, TaovNetKeys.MAX_RELOAD_TIME, TaovUIContents.MAX_RELOAD_TIME.title());
      DoubleUIField max_reload_distance = new DoubleUIField(pos, TaovNetKeys.MAX_RELOAD_RANGE, TaovUIContents.MAX_RELOAD_DISTANCE.title());
      DoubleUIField min_reload_distance = new DoubleUIField(pos, TaovNetKeys.MIN_RELOAD_RANGE, TaovUIContents.MIN_RELOAD_DISTANCE.title());
      DoubleUIField shoot_range = new DoubleUIField(pos, TaovNetKeys.SHOOT_RANGE, TaovUIContents.SHOOT_RANGE.title());
      DoubleUIField sigma = new DoubleUIField(pos, TaovNetKeys.SIGMA, TaovUIContents.SIGMA.title());
      DoubleUIField spread_coefficient = new DoubleUIField(pos, TaovNetKeys.SPREAD_COEFFICIENT, TaovUIContents.SPREAD_COEFFICIENT.title());
      DoubleUIField spread_constant = new DoubleUIField(pos, TaovNetKeys.SPREAD_CONSTANT, TaovUIContents.SPREAD_CONSTANT.title());
      BooleanUIField start = new BooleanUIField(pos, TaovNetKeys.RUNNING, TaovUIContents.RUNNING.title());
      DoubleUIField range_up = new DoubleUIField(pos, TaovNetKeys.RANGE_UP, TaovUIContents.RANGE_UP.title());
      DoubleUIField range_down = new DoubleUIField(pos, TaovNetKeys.RANGE_DOWN, TaovUIContents.RANGE_DOWN.title());
      OptionUIField<FireMode> fire_mode = new OptionUIField(
         pos, TaovNetKeys.FIRE_MODE, FireMode.class, Converter.convert(TaovUIContents.FIRE_MODE, Converter::titleStyle)
      );
      OptionUIField<ReloadMode> reload_mode = new OptionUIField(
         pos, TaovNetKeys.RELOAD_MODE, ReloadMode.class, Converter.convert(TaovUIContents.RELOAD_MODE, Converter::titleStyle)
      );
      UnitUIPanel fire = new UnitUIPanel(pos, TaovNetKeys.FIRE, TaovUIContents.FIRE.title());
      DoubleUIField aimYOffset = new DoubleUIField(pos, TaovNetKeys.AIM_Y_OFFSET, TaovUIContents.AIM_Y_OFFSET);
      Runnable alignLabels = () -> {
         Converter.alignLabel(
            new TitleLabelProvider[]{yaw, pitch, speed, smooth, range_r, range_l, range_lock_l, range_lock_r, range_up, range_down, start, fire}
         );
         Converter.alignLabel(new TitleLabelProvider[]{fire_mode, gravity, charges, cd, aimYOffset});
         Converter.alignLabel(new TitleLabelProvider[]{reload_mode, shoot_range, base_reload_time, max_reload_time, max_reload_distance, min_reload_distance});
         Converter.alignLabel(new TitleLabelProvider[]{spread_coefficient, spread_constant, sigma});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{yaw, pitch, speed, smooth, range_r, range_l, range_lock_l, range_lock_r, range_up, range_down, start})
               .withPort(new UnitUIPanel[]{fire})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Ballistic Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{fire_mode, gravity, charges, cd, aimYOffset})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Fire Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{reload_mode, shoot_range, base_reload_time, max_reload_time, max_reload_distance, min_reload_distance})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Spread Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{spread_coefficient, spread_constant, sigma})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createExperimentalBigCannonControllerScreen(BlockPos pos) {
      StringUIField debugTarget = new StringUIField(
         pos, ExperimentalBigCannonControllerBlockEntity.EXP_DEBUG_TARGET, TaovUIContents.EXP_DEBUG_TARGETING.title()
      );
      DoubleUIField yaw = new DoubleUIField(pos, TaovNetKeys.TARGET_YAW, TaovUIContents.TARGET_YAW.title());
      DoubleUIField pitch = new DoubleUIField(pos, TaovNetKeys.TARGET_PITCH, TaovUIContents.TARGET_PITCH.title());
      DoubleUIField speed = new DoubleUIField(pos, TaovNetKeys.ROTATION_SPEED, TaovUIContents.ROTATION_SPEED.title());
      DoubleUIField smooth = new DoubleUIField(pos, TaovNetKeys.SMOOTH_ANGLE, TaovUIContents.SMOOTH_ANGLE.title());
      DoubleUIField range_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LEFT, TaovUIContents.RANGE_L.title());
      DoubleUIField range_r = new DoubleUIField(pos, TaovNetKeys.RANGE_RIGHT, TaovUIContents.RANGE_R.title());
      DoubleUIField range_lock_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_LEFT, TaovUIContents.RANGE_LOCK_L.title());
      DoubleUIField range_lock_r = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_RIGHT, TaovUIContents.RANGE_LOCK_R.title());
      DoubleUIField gravity = new DoubleUIField(pos, TaovNetKeys.GRAVITY, TaovUIContents.GRAVITY.title());
      DoubleUIField charges = new DoubleUIField(pos, TaovNetKeys.CHARGES, TaovUIContents.CHARGES.title());
      DoubleUIField cd = new DoubleUIField(pos, TaovNetKeys.CD, TaovUIContents.DRAG_C.title());
      Vector3dUIField cannonCenterOffset = new Vector3dUIField(pos, TaovNetKeys.CANNON_CENTER_OFFSET, TaovUIContents.CANNON_CENTER_OFFSET.title(), 3);
      DoubleUIField barrelLength = new DoubleUIField(pos, TaovNetKeys.BARREL_LENGTH, TaovUIContents.BARREL_LENGTH.title());
      DoubleUIField base_reload_time = new DoubleUIField(pos, TaovNetKeys.BASE_RELOAD_TIME, TaovUIContents.BASE_RELOAD_TIME.title());
      DoubleUIField max_reload_time = new DoubleUIField(pos, TaovNetKeys.MAX_RELOAD_TIME, TaovUIContents.MAX_RELOAD_TIME.title());
      DoubleUIField max_reload_distance = new DoubleUIField(pos, TaovNetKeys.MAX_RELOAD_RANGE, TaovUIContents.MAX_RELOAD_DISTANCE.title());
      DoubleUIField min_reload_distance = new DoubleUIField(pos, TaovNetKeys.MIN_RELOAD_RANGE, TaovUIContents.MIN_RELOAD_DISTANCE.title());
      DoubleUIField shoot_range = new DoubleUIField(pos, TaovNetKeys.SHOOT_RANGE, TaovUIContents.SHOOT_RANGE.title());
      DoubleUIField sigma = new DoubleUIField(pos, TaovNetKeys.SIGMA, TaovUIContents.SIGMA.title());
      DoubleUIField spread_coefficient = new DoubleUIField(pos, TaovNetKeys.SPREAD_COEFFICIENT, TaovUIContents.SPREAD_COEFFICIENT.title());
      DoubleUIField spread_constant = new DoubleUIField(pos, TaovNetKeys.SPREAD_CONSTANT, TaovUIContents.SPREAD_CONSTANT.title());
      BooleanUIField start = new BooleanUIField(pos, TaovNetKeys.RUNNING, TaovUIContents.RUNNING.title());
      DoubleUIField range_up = new DoubleUIField(pos, TaovNetKeys.RANGE_UP, TaovUIContents.RANGE_UP.title());
      DoubleUIField range_down = new DoubleUIField(pos, TaovNetKeys.RANGE_DOWN, TaovUIContents.RANGE_DOWN.title());
      OptionUIField<FireMode> fire_mode = new OptionUIField(
         pos, TaovNetKeys.FIRE_MODE, FireMode.class, Converter.convert(TaovUIContents.FIRE_MODE, Converter::titleStyle)
      );
      OptionUIField<ReloadMode> reload_mode = new OptionUIField(
         pos, TaovNetKeys.RELOAD_MODE, ReloadMode.class, Converter.convert(TaovUIContents.RELOAD_MODE, Converter::titleStyle)
      );
      UnitUIPanel fire = new UnitUIPanel(pos, TaovNetKeys.FIRE, TaovUIContents.FIRE.title());
      DoubleUIField aimYOffset = new DoubleUIField(pos, TaovNetKeys.AIM_Y_OFFSET, TaovUIContents.AIM_Y_OFFSET);
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{debugTarget});
         Converter.alignLabel(
            new TitleLabelProvider[]{yaw, pitch, speed, smooth, range_r, range_l, range_lock_l, range_lock_r, range_up, range_down, start, fire}
         );
         Converter.alignLabel(new TitleLabelProvider[]{fire_mode, gravity, charges, cd, aimYOffset, cannonCenterOffset, barrelLength});
         Converter.alignLabel(new TitleLabelProvider[]{reload_mode, shoot_range, base_reload_time, max_reload_time, max_reload_distance, min_reload_distance});
         Converter.alignLabel(new TitleLabelProvider[]{spread_coefficient, spread_constant, sigma});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{debugTarget})
               .withPort(new TypedUIPort[]{yaw, pitch, speed, smooth, range_r, range_l, range_lock_l, range_lock_r, range_up, range_down, start})
               .withPort(new UnitUIPanel[]{fire})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Ballistic Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{fire_mode, gravity, charges, cd, aimYOffset})
               .withPort(new TypedUIPort[]{cannonCenterOffset, barrelLength})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Fire Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{reload_mode, shoot_range, base_reload_time, max_reload_time, max_reload_distance, min_reload_distance})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Spread Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{spread_coefficient, spread_constant, sigma})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAIHelmScreen(BlockPos pos) {
      DoubleUIField thrust = new DoubleUIField(pos, TaovNetKeys.THRUST, TaovUIContents.THRUST.title());
      DoubleUIField pivot = new DoubleUIField(pos, TaovNetKeys.PIVOT, TaovUIContents.PIVOT.title());
      DoubleUIView thrust_view = new DoubleUIView(pos, TaovNetKeys.THRUST, TaovUIContents.THRUST.title());
      DoubleUIView pivot_view = new DoubleUIView(pos, TaovNetKeys.PIVOT, TaovUIContents.PIVOT.title());
      DoubleUIView coupled_pivot_view = new DoubleUIView(pos, TaovNetKeys.COUPLED_PIVOT, TaovUIContents.COUPLED_PIVOT.title());
      DoubleUIView lerped_thrust_view = new DoubleUIView(pos, TaovNetKeys.LERPED_THRUST, TaovUIContents.LERPED_THRUST.title());
      DoubleUIView lerped_pivot_view = new DoubleUIView(pos, TaovNetKeys.LERPED_PIVOT, TaovUIContents.LERPED_PIVOT.title());
      DoubleUIView fwd_view = new DoubleUIView(pos, TaovNetKeys.FWD, TaovUIContents.FWD.title());
      DoubleUIView pvt_view = new DoubleUIView(pos, TaovNetKeys.PVT, TaovUIContents.PVT.title());
      DoubleUIField rotDamp = new DoubleUIField(pos, TaovNetKeys.ROT_DAMP, TaovUIContents.ROT_DAMP.title());
      DoubleUIField pivotDrive = new DoubleUIField(pos, TaovNetKeys.ROT_PIVOT_DRIVE, TaovUIContents.ROT_PIVOT_DRIVE.title());
      DoubleUIField rotStabDrive = new DoubleUIField(pos, TaovNetKeys.ROT_STAB_DRIVE, TaovUIContents.ROT_STAB_DRIVE.title());
      DoubleUIField fwdDriveDrive = new DoubleUIField(pos, TaovNetKeys.FWD_DRIVE_DRIVE, TaovUIContents.FWD_DRIVE_DRIVE.title());
      DoubleUIField fwdDamp = new DoubleUIField(pos, TaovNetKeys.FWD_DAMP, TaovUIContents.FWD_DAMP.title());
      DoubleUIField fwdCoupleRatio = new DoubleUIField(pos, TaovNetKeys.FWD_COUPLE_RATIO, TaovUIContents.FWD_COUPLE_RATIO.title());
      DoubleUIField accelerationRate = new DoubleUIField(pos, TaovNetKeys.CRUISE_ACC_RATE, TaovUIContents.CRUISE_ACC_RATE.title());
      DoubleUIField maxAcceleration = new DoubleUIField(pos, TaovNetKeys.CRUISE_MAX_ACC, TaovUIContents.CRUISE_MAX_ACC.title());
      DoubleUIField omegaRate = new DoubleUIField(pos, TaovNetKeys.CRUISE_OMEGA_RATE, TaovUIContents.CRUISE_OMEGA_RATE.title());
      DoubleUIField maxOmega = new DoubleUIField(pos, TaovNetKeys.CRUISE_MAX_OMEGA, TaovUIContents.CRUISE_MAX_OMEGA.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{thrust, pivot});
         Converter.alignLabel(
            new TitleLabelProvider[]{
               rotDamp, pivotDrive, rotStabDrive, fwdDriveDrive, fwdDamp, fwdCoupleRatio, accelerationRate, maxAcceleration, omegaRate, maxOmega
            }
         );
         Converter.alignLabel(new TitleLabelProvider[]{thrust_view, pivot_view, coupled_pivot_view, lerped_thrust_view, lerped_pivot_view, fwd_view, pvt_view});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{thrust, pivot})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Sub Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{rotDamp, pivotDrive, rotStabDrive})
               .withPort(new TypedUIPort[]{fwdDriveDrive, fwdDamp, fwdCoupleRatio})
               .withPort(new TypedUIPort[]{accelerationRate, maxAcceleration, omegaRate, maxOmega})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Metrics",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(SharedKeys.PLACE_HOLDER, thrust_view)
               .withPort(new TypedUIPort[]{lerped_thrust_view, fwd_view})
               .withPort(SharedKeys.PLACE_HOLDER, pivot_view)
               .withPort(new TypedUIPort[]{lerped_pivot_view, coupled_pivot_view, pvt_view})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTickTask(
            GenericUIFactory.createSyncTasks(
               pos,
               new NetworkKey[]{
                  TaovNetKeys.THRUST,
                  TaovNetKeys.PIVOT,
                  TaovNetKeys.COUPLED_PIVOT,
                  TaovNetKeys.LERPED_THRUST,
                  TaovNetKeys.LERPED_PIVOT,
                  TaovNetKeys.FWD,
                  TaovNetKeys.PVT
               }
            )
         )
         .build();
   }

   public static GenericSettingScreen createNavigatorScreen(BlockPos pos) {
      DoubleUIField cruiseMaxVel = new DoubleUIField(pos, TaovNetKeys.CRUISE_MAX_VEL, TaovUIContents.CRUISE_MAX_VEL.title());
      DoubleUIField cruiseMaxAng = new DoubleUIField(pos, TaovNetKeys.CRUISE_MAX_ANG, TaovUIContents.CRUISE_MAX_ANG.title());
      DoubleUIField shootRange = new DoubleUIField(pos, TaovNetKeys.SHOOT_RANGE, TaovUIContents.SHOOT_RANGE.title());
      IntUIField clearanceInflate = new IntUIField(pos, TaovNetKeys.CLEARANCE_INFLATE, TaovUIContents.CLEARANCE_INFLATE.title());
      IntUIField depthTolerant = new IntUIField(pos, TaovNetKeys.DEPTH_TOL, TaovUIContents.DEPTH_TOLERANT.title());
      DoubleUIField minDistToTar = new DoubleUIField(pos, TaovNetKeys.MIN_D_TO_TAR, TaovUIContents.MIN_D_TO_TAR.title());
      DoubleUIField tryMinDistToTar = new DoubleUIField(pos, TaovNetKeys.TRY_MIN_D_TO_TAR, TaovUIContents.TRY_MIN_D_TO_TAR.title());
      DoubleUIField tryMaxDistToTar = new DoubleUIField(pos, TaovNetKeys.TRY_MAX_D_TO_TAR, TaovUIContents.TRY_MAX_D_TO_TAR.title());
      DoubleUIField safeCollideDistance = new DoubleUIField(pos, TaovNetKeys.FRONTAL_CHECK_DISTANCE, TaovUIContents.FRONTAL_CHECK_DISTANCE);
      DoubleUIField frontDist = new DoubleUIField(pos, TaovNetKeys.FRONT_DIST, TaovUIContents.FRONT_DISTANCE);
      Runnable alignLabels = () -> Converter.alignLabel(
            new TitleLabelProvider[]{
               cruiseMaxVel,
               cruiseMaxAng,
               shootRange,
               clearanceInflate,
               depthTolerant,
               minDistToTar,
               tryMaxDistToTar,
               tryMinDistToTar,
               safeCollideDistance,
               frontDist
            }
         );
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(
                  new TypedUIPort[]{
                     cruiseMaxVel,
                     cruiseMaxAng,
                     shootRange,
                     clearanceInflate,
                     depthTolerant,
                     minDistToTar,
                     tryMaxDistToTar,
                     tryMinDistToTar,
                     safeCollideDistance,
                     frontDist
                  }
               )
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAIFlightScreen(BlockPos pos) {
      DoubleUIField generalGain = new DoubleUIField(pos, TaovNetKeys.GENERAL_GAIN, TaovUIContents.GENERAL_GAIN.title());
      DoubleUIField gainYaw = new DoubleUIField(pos, TaovNetKeys.GAIN_YAW, TaovUIContents.GAIN_YAW.title());
      DoubleUIField gainPitch = new DoubleUIField(pos, TaovNetKeys.GAIN_PITCH, TaovUIContents.GAIN_PITCH.title());
      DoubleUIField gainAggressiveRoll = new DoubleUIField(pos, TaovNetKeys.GAIN_AGGRESSIVE_ROLL, TaovUIContents.GAIN_AGGRESSIVE_ROLL.title());
      DoubleUIField gainLevelingRoll = new DoubleUIField(pos, TaovNetKeys.GAIN_LEVELING_ROLL, TaovUIContents.GAIN_LEVELING_ROLL.title());
      DoubleUIField angleTolerance = new DoubleUIField(pos, TaovNetKeys.ANGLE_TOLERANCE, TaovUIContents.ANGLE_TOLERANCE.title());
      DoubleUIField maxTwistOmega = new DoubleUIField(pos, TaovNetKeys.MAX_TWIST_OMEGA, TaovUIContents.MAX_TWIST_OMEGA.title());
      DoubleUIField maxYawOmega = new DoubleUIField(pos, TaovNetKeys.MAX_YAW_OMEGA, TaovUIContents.MAX_YAW_OMEGA.title());
      DoubleUIField radius = new DoubleUIField(pos, TaovNetKeys.MAX_PITCH_OMEGA, TaovUIContents.MAX_PITCH_OMEGA.title());
      DoubleUIField speed = new DoubleUIField(pos, TaovNetKeys.IDEAL_SPEED, TaovUIContents.SPEED.title());
      DoubleUIField maxDeltaVel = new DoubleUIField(pos, TaovNetKeys.MAX_DELTA_VELOCITY, TaovUIContents.MAX_DELTA_VELOCITY.title());
      DoubleUIField gainVelocity = new DoubleUIField(pos, TaovNetKeys.GAIN_VELOCITY, TaovUIContents.GAIN_VELOCITY.title());
      DoubleUIField w2vExtraDrag = new DoubleUIField(pos, TaovNetKeys.W2V_EXTRA_DRAG, TaovUIContents.W2V_EXTRA_DRAG.title());
      DoubleUIField basicFwdDrag = new DoubleUIField(pos, TaovNetKeys.BASIC_FWD_DRAG, TaovUIContents.BASIC_FWD_DRAG.title());
      BooleanUIField manual = new BooleanUIField(pos, TaovNetKeys.MANUAL, TaovUIContents.MANUAL_CONTROL.title());
      UnitUIPanel crash = new UnitUIPanel(pos, TaovNetKeys.CRASH, TaovUIContents.CRASH.title());
      UnitUIPanel un_crash = new UnitUIPanel(pos, TaovNetKeys.UN_CRASH, TaovUIContents.UN_CRASH.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{generalGain, gainYaw, gainPitch, gainAggressiveRoll, gainLevelingRoll, angleTolerance});
         Converter.alignLabel(new TitleLabelProvider[]{maxTwistOmega, maxYawOmega, radius, speed});
         Converter.alignLabel(new TitleLabelProvider[]{maxDeltaVel, gainVelocity});
         Converter.alignLabel(new TitleLabelProvider[]{w2vExtraDrag, basicFwdDrag, manual});
         Converter.alignLabel(new TitleLabelProvider[]{crash, un_crash});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{generalGain, gainYaw, gainPitch, gainAggressiveRoll, gainLevelingRoll, angleTolerance})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{maxTwistOmega, maxYawOmega, radius, speed})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{maxDeltaVel, gainVelocity})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{w2vExtraDrag, basicFwdDrag, manual})
               .withPort(new UnitUIPanel[]{crash, un_crash})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAIManagerScreen(BlockPos pos) {
      DoubleUIField massDamageThreshold = new DoubleUIField(pos, TaovNetKeys.MASS_DAMAGE_THRESHOLD, TaovUIContents.MASS_DAMAGE_THRESHOLD.title());
      DoubleUIField massDeadline = new DoubleUIField(pos, TaovNetKeys.MASS_DEADLINE, TaovUIContents.MASS_DEADLINE.title());
      DoubleUIField buoyancyFactor = new DoubleUIField(pos, TaovNetKeys.BUOYANCY_FACTOR, TaovUIContents.BUOYANCY_FACTOR.title());
      DoubleUIField expireDistance = new DoubleUIField(pos, TaovNetKeys.EXPIRE_DISTANCE, TaovUIContents.EXPIRE_DISTANCE.title());
      DoubleUIField nerf = new DoubleUIField(pos, TaovNetKeys.NERF_ER, TaovUIContents.ER_NERF.title());
      UnitUIPanel nerf_op = new UnitUIPanel(pos, TaovNetKeys.NERF_ER_OP, TaovUIContents.ER_NERF.title());
      DoubleUIField nerfAR = new DoubleUIField(pos, TaovNetKeys.NERF_AR, TaovUIContents.AR_NERF.title());
      UnitUIPanel nerfAR_op = new UnitUIPanel(pos, TaovNetKeys.NERF_AR_OP, TaovUIContents.AR_NERF.title());
      BooleanUIField shouldGenerateLoot = new BooleanUIField(pos, TaovNetKeys.SHOULD_GENERATE_LOOT, TaovUIContents.SHOULD_GENERATE_LOOT.title());
      BooleanUIField shouldAddProtection = new BooleanUIField(pos, TaovNetKeys.SHOULD_ADD_PROTECTION, TaovUIContents.SHOULD_ADD_PROTECTION.title());
      BooleanUIField shouldTrackStuck = new BooleanUIField(pos, TaovNetKeys.SHOULD_TRACK_STUCK, TaovUIContents.SHOULD_TRACK_STUCK);
      StringUIField lootNamespace = new StringUIField(pos, TaovNetKeys.LOOT_NAMESPACE, TaovUIContents.LOOT_NAMESPACE.title());
      IntUIField lootNums = new IntUIField(pos, TaovNetKeys.LOOT_NUMS, TaovUIContents.LOOT_NUMS.title());
      IntUIField lifetime = new IntUIField(pos, TaovNetKeys.LIFETIME, TaovUIContents.LIFETIME.title());
      IntUIField protectionDuration = new IntUIField(pos, TaovNetKeys.PROTECTION_DURATION, TaovUIContents.PROTECTION_DURATION.title());
      DoubleUIView mass = new DoubleUIView(pos, TaovNetKeys.SYNC_0, simple("Mass"));
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{massDamageThreshold, massDeadline, buoyancyFactor, expireDistance, lifetime});
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(
                  new TypedUIPort[]{
                     massDamageThreshold,
                     massDeadline,
                     buoyancyFactor,
                     expireDistance,
                     lifetime,
                     shouldGenerateLoot,
                     lootNamespace,
                     lootNums,
                     shouldAddProtection,
                     shouldTrackStuck,
                     protectionDuration,
                     mass
                  }
               )
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{nerf})
               .withPort(new UnitUIPanel[]{nerf_op})
               .withPort(new TypedUIPort[]{nerfAR})
               .withPort(new UnitUIPanel[]{nerfAR_op})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createSafeHarborScreen(BlockPos pos) {
      StringUIField name = new StringUIField(pos, TaovNetKeys.NAME, TaovUIContents.NAME.title());
      UnitUIPanel setHarbor = new UnitUIPanel(pos, TaovNetKeys.SET_HARBOR, TaovUIContents.SET_HARBOR.title());
      IntUIView safe_range = new IntUIView(pos, TaovNetKeys.SAFE_RANGE, TaovUIContents.SAFE_RANGE);
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{name, setHarbor, safe_range});
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{name})
               .withPort(new UnitUIPanel[]{setHarbor})
               .withPort(new TypedUIPort[]{safe_range})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAIAir(BlockPos pos) {
      StringUIField name = new StringUIField(pos, TaovNetKeys.DB_TARGET, TaovUIContents.EXP_DEBUG_TARGETING.title());
      StringUIField threatDebugTarget = new StringUIField(pos, AiAirBlockEntity.EXP_DEBUG_THREAT_TARGET, TaovUIContents.EXP_DEBUG_THREAT_TARGETING.title());
      DoubleUIField idealSpeed = new DoubleUIField(pos, TaovNetKeys.IDEAL_SPEED, TaovUIContents.IDEAL_SPEED.title());
      BooleanUIField dive = new BooleanUIField(pos, TaovNetKeys.DIVE, TaovUIContents.DIVE.title());
      DoubleUIField leaveDistance = new DoubleUIField(pos, TaovNetKeys.LEAVE_DISTANCE, TaovUIContents.LEAVE_DISTANCE.title());
      DoubleUIField closeFlatRate = new DoubleUIField(pos, TaovNetKeys.CLOSE_FLAT_RATE, TaovUIContents.CLOSE_FLAT_RATE.title());
      DoubleUIField closeDiveRate = new DoubleUIField(pos, TaovNetKeys.CLOSE_DIVE_RATE, TaovUIContents.CLOSE_DIVE_RATE.title());
      DoubleUIField leaveHeight = new DoubleUIField(pos, TaovNetKeys.LEAVE_HEIGHT, TaovUIContents.LEAVE_HEIGHT.title());
      DoubleUIField closeFlatHeight = new DoubleUIField(pos, TaovNetKeys.CLOSE_FLAT_HEIGHT, TaovUIContents.CLOSE_FLAT_HEIGHT.title());
      DoubleUIField closeDiveHeight = new DoubleUIField(pos, TaovNetKeys.CLOSE_DIVE_HEIGHT, TaovUIContents.CLOSE_DIVE_HEIGHT.title());
      DoubleUIField finalHeight = new DoubleUIField(pos, TaovNetKeys.FINAL_HEIGHT, TaovUIContents.FINAL_HEIGHT.title());
      DoubleUIField diveAimHeight = new DoubleUIField(pos, TaovNetKeys.DIVE_AIM_HEIGHT, TaovUIContents.DIVE_AIM_HEIGHT.title());
      DoubleUIField diveLowHeight = new DoubleUIField(pos, TaovNetKeys.DIVE_LOW_HEIGHT, TaovUIContents.DIVE_LOW_HEIGHT.title());
      DoubleUIField diveLoweringStart = new DoubleUIField(pos, TaovNetKeys.DIVE_LOWERING_START, TaovUIContents.DIVE_LOWERING_START.title());
      DoubleUIField diveCloseRange = new DoubleUIField(pos, TaovNetKeys.DIVE_CLOSE_RANGE, TaovUIContents.DIVE_CLOSE_RANGE.title());
      DoubleUIField diveClosingStart = new DoubleUIField(pos, TaovNetKeys.DIVE_CLOSING_START, TaovUIContents.DIVE_CLOSING_START.title());
      DoubleUIField attackSafeHeight = new DoubleUIField(pos, TaovNetKeys.ATTACK_SAFE_HEIGHT, TaovUIContents.ATTACK_SAFE_HEIGHT.title());
      DoubleUIField escapeSafeHeight = new DoubleUIField(pos, TaovNetKeys.ESCAPE_SAFE_HEIGHT, TaovUIContents.ESCAPE_SAFE_HEIGHT.title());
      DoubleUIField attackAggressiveStart = new DoubleUIField(pos, TaovNetKeys.ATTACK_AGGRESSIVE_START, TaovUIContents.ATTACK_AGGRESSIVE_START.title());
      DoubleUIField attackPassiveStart = new DoubleUIField(pos, TaovNetKeys.ATTACK_PASSIVE_START, TaovUIContents.ATTACK_PASSIVE_START.title());
      DoubleUIField attackAggressivePivot = new DoubleUIField(pos, TaovNetKeys.ATTACK_AGGRESSIVE_PIVOT, TaovUIContents.ATTACK_AGGRESSIVE_PIVOT.title());
      DoubleUIField attackPassivePivot = new DoubleUIField(pos, TaovNetKeys.ATTACK_PASSIVE_PIVOT, TaovUIContents.ATTACK_PASSIVE_PIVOT.title());
      DoubleUIField escapeAggressiveStart = new DoubleUIField(pos, TaovNetKeys.ESCAPE_AGGRESSIVE_START, TaovUIContents.ESCAPE_AGGRESSIVE_START.title());
      DoubleUIField escapePassiveStart = new DoubleUIField(pos, TaovNetKeys.ESCAPE_PASSIVE_START, TaovUIContents.ESCAPE_PASSIVE_START.title());
      DoubleUIField escapeMaxAggressivePivot = new DoubleUIField(
         pos, TaovNetKeys.ESCAPE_MAX_AGGRESSIVE_PIVOT, TaovUIContents.ESCAPE_MAX_AGGRESSIVE_PIVOT.title()
      );
      DoubleUIField escapeMinAggressivePivot = new DoubleUIField(
         pos, TaovNetKeys.ESCAPE_MIN_AGGRESSIVE_PIVOT, TaovUIContents.ESCAPE_MIN_AGGRESSIVE_PIVOT.title()
      );
      DoubleUIField escapePassivePivot = new DoubleUIField(pos, TaovNetKeys.ESCAPE_PASSIVE_PIVOT, TaovUIContents.ESCAPE_PASSIVE_PIVOT.title());
      DoubleUIField evadeOmegaMin = new DoubleUIField(pos, TaovNetKeys.EVADE_OMEGA_MIN, TaovUIContents.EVADE_OMEGA_MIN.title());
      DoubleUIField evadeOmegaMax = new DoubleUIField(pos, TaovNetKeys.EVADE_OMEGA_MAX, TaovUIContents.EVADE_OMEGA_MAX.title());
      DoubleUIField evadeChangeChance = new DoubleUIField(pos, TaovNetKeys.EVADE_CHANGE_CHANCE, TaovUIContents.EVADE_CHANGE_CHANCE.title());
      DoubleUIField aimExtrapolate = new DoubleUIField(pos, TaovNetKeys.AIM_EXTRAPOLATE, TaovUIContents.AIM_EXTRAPOLATE.title());
      DoubleUIField heuristicDist = new DoubleUIField(pos, TaovNetKeys.HEURISTIC_DIST, TaovUIContents.HEURISTIC_DIST.title());
      DoubleUIField closingSoftenPower = new DoubleUIField(pos, TaovNetKeys.CLOSING_SOFTEN_POWER, TaovUIContents.CLOSING_SOFTEN_POWER.title());
      DoubleUIField minRw = new DoubleUIField(pos, TaovNetKeys.MIN_RW, TaovUIContents.MIN_RW.title());
      DoubleUIField maxRw = new DoubleUIField(pos, TaovNetKeys.MAX_RW, TaovUIContents.MAX_RW.title());
      DoubleUIField pvtDegree = new DoubleUIField(pos, TaovNetKeys.PVT_DEGREE, TaovUIContents.PVT_DEGREE.title());
      DoubleUIField axisTol = new DoubleUIField(pos, TaovNetKeys.AXIS_TOL, TaovUIContents.AXIS_TOL);
      DoubleUIField perpTol = new DoubleUIField(pos, TaovNetKeys.PERP_TOL, TaovUIContents.PERP_TOL);
      DoubleUIField trpT = new DoubleUIField(pos, TaovNetKeys.TORPEDO_TIME, TaovUIContents.TORPEDO_TIME);
      DoubleUIField bncT = new DoubleUIField(pos, TaovNetKeys.BOUNCER_TIME, TaovUIContents.BOUNCER_TIME);
      DoubleUIField chaseSafeDistance = new DoubleUIField(pos, TaovNetKeys.CHASE_SAFE_DISTANCE, TaovUIContents.CHASE_SAFE_DISTANCE.title());
      DoubleUIField evadeUpHeight = new DoubleUIField(pos, TaovNetKeys.EVADE_UP_HEIGHT, TaovUIContents.EVADE_UP_HEIGHT.title());
      DoubleUIField evadeChaseHeight = new DoubleUIField(pos, TaovNetKeys.EVADE_CHASE_HEIGHT, TaovUIContents.EVADE_CHASE_HEIGHT.title());
      DoubleUIField evadeEnterHeight = new DoubleUIField(pos, TaovNetKeys.EVADE_ENTER_HEIGHT, TaovUIContents.EVADE_ENTER_HEIGHT.title());
      DoubleUIField chaseLeaveHeight = new DoubleUIField(pos, TaovNetKeys.CHASE_LEAVE_HEIGHT, TaovUIContents.CHASE_LEAVE_HEIGHT.title());
      DoubleUIField chaseLeaveDistance = new DoubleUIField(pos, TaovNetKeys.CHASE_LEAVE_DISTANCE, TaovUIContents.CHASE_LEAVE_DISTANCE.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(
            new TitleLabelProvider[]{
               name,
               threatDebugTarget,
               idealSpeed,
               dive,
               leaveDistance,
               leaveHeight,
               closeFlatRate,
               closeDiveRate,
               closeFlatHeight,
               closeDiveHeight,
               finalHeight
            }
         );
         Converter.alignLabel(new TitleLabelProvider[]{diveAimHeight, diveLowHeight, diveLoweringStart, diveCloseRange, diveClosingStart});
         Converter.alignLabel(
            new TitleLabelProvider[]{
               attackSafeHeight,
               escapeSafeHeight,
               attackAggressiveStart,
               attackPassiveStart,
               attackAggressivePivot,
               attackPassivePivot,
               escapeAggressiveStart,
               escapePassiveStart,
               escapeMaxAggressivePivot,
               escapeMinAggressivePivot,
               escapePassivePivot
            }
         );
         Converter.alignLabel(new TitleLabelProvider[]{evadeOmegaMin, evadeOmegaMax, evadeChangeChance, aimExtrapolate});
         Converter.alignLabel(new TitleLabelProvider[]{heuristicDist, closingSoftenPower, minRw, maxRw, pvtDegree});
         Converter.alignLabel(new TitleLabelProvider[]{axisTol, perpTol, trpT, bncT});
         Converter.alignLabel(
            new TitleLabelProvider[]{chaseSafeDistance, evadeUpHeight, evadeChaseHeight, evadeEnterHeight, chaseLeaveDistance, chaseLeaveHeight}
         );
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(
                  new TypedUIPort[]{
                     name,
                     threatDebugTarget,
                     idealSpeed,
                     dive,
                     leaveDistance,
                     leaveHeight,
                     closeFlatRate,
                     closeDiveRate,
                     closeFlatHeight,
                     closeDiveHeight,
                     finalHeight
                  }
               )
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(
                  new TypedUIPort[]{
                     attackSafeHeight,
                     escapeSafeHeight,
                     attackAggressiveStart,
                     attackPassiveStart,
                     attackAggressivePivot,
                     attackPassivePivot,
                     escapeAggressiveStart,
                     escapePassiveStart,
                     escapeMaxAggressivePivot,
                     escapeMinAggressivePivot,
                     escapePassivePivot
                  }
               )
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(
                  new TypedUIPort[]{
                     evadeOmegaMin, evadeOmegaMax, evadeChangeChance, aimExtrapolate, heuristicDist, closingSoftenPower, minRw, maxRw, pvtDegree
                  }
               )
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos).withPort(new TypedUIPort[]{axisTol, perpTol, trpT, bncT}).build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{chaseSafeDistance, evadeUpHeight, evadeChaseHeight, evadeEnterHeight, chaseLeaveDistance, chaseLeaveHeight})
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAIWeapon(BlockPos pos) {
      BooleanUIField add_ship_vel = new BooleanUIField(pos, TaovNetKeys.ADD_SHIP_VEL, TaovUIContents.ADD_SHIP_VEL.title());
      BooleanUIField add_ship_omg = new BooleanUIField(pos, TaovNetKeys.ADD_SHIP_OMG, TaovUIContents.ADD_SHIP_OMG.title());
      BooleanUIField no_gravity = new BooleanUIField(pos, TaovNetKeys.NO_GRAVITY, TaovUIContents.NO_GRAVITY.title());
      IntUIField life_time = new IntUIField(pos, TaovNetKeys.LIFE_TIME, TaovUIContents.LIFE_TIME.title());
      DoubleUIField muzzle = new DoubleUIField(pos, TaovNetKeys.MUZZLE, TaovUIContents.MUZZLE.title());
      DoubleUIField spread = new DoubleUIField(pos, TaovNetKeys.SPREAD, TaovUIContents.SPREAD.title());
      OptionUIField<AIWeaponEnum> weapon = new OptionUIField(
         pos, TaovNetKeys.WEAPON_TYPE, AIWeaponEnum.class, Converter.convert(TaovUIContents.WEAPON_TYPE, Converter::titleStyle)
      );
      Vector3dUIField offset = new Vector3dUIField(pos, TaovNetKeys.TOSS_OFFSET, TaovUIContents.TOSS_OFFSET_GUN.title(), 25);
      IntUIField remain = new IntUIField(pos, TaovNetKeys.REMAIN, TaovUIContents.REMAIN.title());
      IntUIField fire_cooldown = new IntUIField(pos, TaovNetKeys.FIRE_COOLDOWN, TaovUIContents.FIRE_COOLDOWN.title());
      IntUIField reload_cooldown = new IntUIField(pos, TaovNetKeys.RELOAD_COOLDOWN, TaovUIContents.RELOAD_COOLDOWN.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{life_time, muzzle, spread, weapon, offset, remain, fire_cooldown, reload_cooldown});
         Converter.alignLabel(new TitleLabelProvider[]{add_ship_vel, add_ship_omg, no_gravity});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{life_time, muzzle, spread, weapon, offset, remain, fire_cooldown, reload_cooldown})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{add_ship_vel, add_ship_omg, no_gravity})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createHarborOfficeScreen(BlockPos pos) {
      StringUIField name = new StringUIField(pos, TaovNetKeys.NAME, TaovUIContents.NAME.title());
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{name});
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos).withPort(new TypedUIPort[]{name}).withPreDoLayout(alignLabels).build()
         )
         .build();
   }

   public static GenericSettingScreen createAISpawnerScreen(BlockPos pos) {
      OptionUIField<VehicleSpawnMode> spawn_mode = new OptionUIField(
         pos, TaovNetKeys.SPAWN_MODE, VehicleSpawnMode.class, Converter.convert(TaovUIContents.SPAWN_MODE, Converter::titleStyle)
      );
      OptionUIField<VehiclePositioningMode> positioning_mode = new OptionUIField(
         pos, TaovNetKeys.POSITIONING_MODE, VehiclePositioningMode.class, Converter.convert(TaovUIContents.POSITIONING_MODE, Converter::titleStyle)
      );
      StringUIField namespece = new StringUIField(pos, TaovNetKeys.NAMESPACE, TaovUIContents.NAMESPACE.title());
      StringUIField vehicle_name = new StringUIField(pos, TaovNetKeys.VEHICLE_NAME, TaovUIContents.VEHICLE_NAME.title());
      DoubleUIField available_range = new DoubleUIField(pos, TaovNetKeys.AVAILABLE_RANGE, TaovUIContents.AVAILABLE_RANGE.title());
      DoubleUIField spawn_range = new DoubleUIField(pos, TaovNetKeys.SPAWN_RANGE, TaovUIContents.SPAWN_RANGE.title());
      DoubleUIField spawn_height = new DoubleUIField(pos, TaovNetKeys.SPAWN_HEIGHT, TaovUIContents.SPAWN_HEIGHT.title());
      IntUIField spawn_duration = new IntUIField(pos, TaovNetKeys.SPAWN_DURATION, TaovUIContents.SPAWN_DURATION.title());
      IntUIField min_strength = new IntUIField(pos, TaovNetKeys.MIN_STRENGTH, TaovUIContents.MIN_STRENGTH.title());
      IntUIField max_strength = new IntUIField(pos, TaovNetKeys.MAX_STRENGTH, TaovUIContents.MAX_STRENGTH.title());
      BooleanUIField activate = new BooleanUIField(pos, TaovNetKeys.ACTIVATE, TaovUIContents.ACTIVATE.title());
      IntUIField max_ai_count = new IntUIField(pos, TaovNetKeys.MAX_AI_COUNT, TaovUIContents.MAX_AI_COUNT.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(
            new TitleLabelProvider[]{spawn_mode, namespece, vehicle_name, spawn_duration, available_range, min_strength, max_strength, activate, max_ai_count}
         );
         Converter.alignLabel(new TitleLabelProvider[]{positioning_mode, spawn_range, spawn_height});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(
                  new TypedUIPort[]{spawn_mode, namespece, vehicle_name, spawn_duration, available_range, min_strength, max_strength, max_ai_count, activate}
               )
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Spawn Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{positioning_mode, spawn_range, spawn_height})
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createPlayerCannonControllerScreen(BlockPos pos) {
      BooleanUIField start = new BooleanUIField(pos, TaovNetKeys.RUNNING, TaovUIContents.RUNNING.title());
      UnitUIPanel scanPlayersAround = new ResponsiveUnitUIPanel(pos, TaovNetKeys.SCAN_PLAYERS_AROUND, TaovUIContents.SCAN_PLAYERS_AROUND.title());
      UnitUIPanel switchPlayerInControl = new ResponsiveUnitUIPanel(pos, TaovNetKeys.SWITCH_PLAYER_IN_CONTROL, TaovUIContents.SWITCH_PLAYER_IN_CONTROL.title());
      UnitUIPanel setSelfInControl = new ResponsiveUnitUIPanel(pos, TaovNetKeys.SET_SELF_IN_CONTROL, TaovUIContents.SET_SELF_IN_CONTROL.title());
      StringUIView playerName = new StringUIView(pos, TaovNetKeys.PLAYER_NAME, TaovUIContents.PLAYER_NAME.title());
      DoubleUIField range_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LEFT, TaovUIContents.RANGE_L.title());
      DoubleUIField range_r = new DoubleUIField(pos, TaovNetKeys.RANGE_RIGHT, TaovUIContents.RANGE_R.title());
      DoubleUIField range_lock_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_LEFT, TaovUIContents.RANGE_LOCK_L.title());
      DoubleUIField range_lock_r = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_RIGHT, TaovUIContents.RANGE_LOCK_R.title());
      DoubleUIField pitch_offset = new DoubleUIField(pos, TaovNetKeys.PITCH_OFFSET, TaovUIContents.PITCH_OFFSET.title());
      BooleanUIField horizontal_mode = new BooleanUIField(pos, TaovNetKeys.HORIZONTAL_MODE, TaovUIContents.HORIZONTAL_MODE.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{start, setSelfInControl, scanPlayersAround, switchPlayerInControl});
         Converter.alignLabel(new TitleLabelProvider[]{range_l, range_r, range_lock_l, range_lock_r, pitch_offset});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{playerName, start})
               .withPort(new UnitUIPanel[]{setSelfInControl, scanPlayersAround, switchPlayerInControl})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{range_l, range_r, range_lock_l, range_lock_r, pitch_offset})
               .withPort(new TypedUIPort[]{horizontal_mode})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createPlayerHelmScreen(BlockPos pos) {
      KnotsUIView thrust_view = new KnotsUIView(pos, TaovNetKeys.THRUST, TaovUIContents.KNOT_THRUST.title());
      DoubleUIView pivot_view = new DoubleUIView(pos, TaovNetKeys.PIVOT, TaovUIContents.PIVOT.title());
      DoubleUIView coupled_pivot_view = new DoubleUIView(pos, TaovNetKeys.COUPLED_PIVOT, TaovUIContents.COUPLED_PIVOT.title());
      DoubleUIView lerped_thrust_view = new DoubleUIView(pos, TaovNetKeys.LERPED_THRUST, TaovUIContents.LERPED_THRUST.title());
      DoubleUIView lerped_pivot_view = new DoubleUIView(pos, TaovNetKeys.LERPED_PIVOT, TaovUIContents.LERPED_PIVOT.title());
      DoubleUIView fwd_view = new DoubleUIView(pos, TaovNetKeys.FWD, TaovUIContents.FWD.title());
      DoubleUIView pvt_view = new DoubleUIView(pos, TaovNetKeys.PVT, TaovUIContents.PVT.title());
      BooleanUIField thrustShiftMode = new BooleanUIField(pos, TaovNetKeys.THRUST_SHIFT_MODE, TaovUIContents.THRUST_SHIFT_MODE.title());
      DoubleUIView accelerationRate = new DoubleUIView(pos, TaovNetKeys.CRUISE_ACC_RATE, TaovUIContents.CRUISE_ACC_RATE.title());
      DoubleUIView maxAcceleration = new DoubleUIView(pos, TaovNetKeys.CRUISE_MAX_ACC, TaovUIContents.CRUISE_MAX_ACC.title());
      DoubleUIView omegaRate = new DoubleUIView(pos, TaovNetKeys.CRUISE_OMEGA_RATE, TaovUIContents.CRUISE_OMEGA_RATE.title());
      DoubleUIView maxOmega = new DoubleUIView(pos, TaovNetKeys.CRUISE_MAX_OMEGA, TaovUIContents.CRUISE_MAX_OMEGA.title());
      KnotsUIView maxThrust = new KnotsUIView(pos, TaovNetKeys.MAX_THRUST, TaovUIContents.MAX_THRUST.title());
      DoubleUIView maxPivot = new DoubleUIView(pos, TaovNetKeys.MAX_PIVOT, TaovUIContents.MAX_PIVOT.title());
      UnitUIPanel updateShipStats = new UnitUIPanel(pos, TaovNetKeys.UPDATE_SHIP_STATS, TaovUIContents.UPDATE_SHIP_STATS.title());
      UnitUIPanel refreshFloater = new UnitUIPanel(pos, TaovNetKeys.REFRESH_FLOATER, TaovUIContents.REFRESH_FLOATER.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(
            new TitleLabelProvider[]{updateShipStats, thrustShiftMode, maxThrust, maxPivot, accelerationRate, maxAcceleration, omegaRate, maxOmega}
         );
         Converter.alignLabel(
            new TitleLabelProvider[]{refreshFloater, thrust_view, pivot_view, coupled_pivot_view, lerped_thrust_view, lerped_pivot_view, fwd_view, pvt_view}
         );
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new UnitUIPanel[]{updateShipStats})
               .withPort(new TypedUIPort[]{thrustShiftMode})
               .withPort(new TypedUIPort[]{maxThrust, maxPivot})
               .withPort(new TypedUIPort[]{accelerationRate, maxAcceleration, omegaRate, maxOmega})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Metrics",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new UnitUIPanel[]{refreshFloater})
               .withPort(SharedKeys.PLACE_HOLDER, thrust_view)
               .withPort(new TypedUIPort[]{lerped_thrust_view, fwd_view})
               .withPort(SharedKeys.PLACE_HOLDER, pivot_view)
               .withPort(new TypedUIPort[]{lerped_pivot_view, coupled_pivot_view, pvt_view})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTickTask(
            GenericUIFactory.createSyncTasks(
               pos,
               new NetworkKey[]{
                  TaovNetKeys.THRUST,
                  TaovNetKeys.PIVOT,
                  TaovNetKeys.COUPLED_PIVOT,
                  TaovNetKeys.LERPED_THRUST,
                  TaovNetKeys.LERPED_PIVOT,
                  TaovNetKeys.FWD,
                  TaovNetKeys.PVT
               }
            )
         )
         .build();
   }

   public static GenericSettingScreen createRadarScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, UIContents.NAME);
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{name});
      return new builder(boundPos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos)
               .withPort(new TypedUIPort[]{name})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAntennaScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, UIContents.NAME);
      DoubleUIField w = new DoubleUIField(boundPos, TaovNetKeys.ROTATION_SPEED_A, UIContents.TARGET_VELOCITY);
      UnitUIPanel asm = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, UIContents.ASSEMBLY);
      UnitUIPanel dissasm = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, UIContents.DISASSEMBLY);
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{name, w, asm, dissasm});
      return new builder(boundPos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos)
               .withPort(new TypedUIPort[]{name, w})
               .withPort(new UnitUIPanel[]{asm, dissasm})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createSchematicCannonScreen(BlockPos boundPos) {
      UnitUIPanel startRoutine = new UnitUIPanel(boundPos, TaovNetKeys.START_ROUTINE, TaovUIContents.START_ROUTINE.title());
      IntUIField cd = new IntUIField(boundPos, TaovNetKeys.REPAIR_CD, TaovUIContents.REPAIR_CD.title());
      IntUIField batch = new IntUIField(boundPos, TaovNetKeys.REPAIR_BATCH, TaovUIContents.REPAIR_BATCH.title());
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{startRoutine, cd, batch});
      return new builder(boundPos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos)
               .withPort(new UnitUIPanel[]{startRoutine})
               .withPort(new TypedUIPort[]{cd, batch})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createRocketRackScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, UIContents.NAME);
      BooleanUIField rocket = new BooleanUIField(boundPos, TaovNetKeys.CAN_ROCKET, TaovUIContents.CAN_ROCKET);
      BooleanUIField bomb = new BooleanUIField(boundPos, TaovNetKeys.CAN_BOMB, TaovUIContents.CAN_BOMB);
      BooleanUIField torp = new BooleanUIField(boundPos, TaovNetKeys.CAN_TORPEDO, TaovUIContents.CAN_TORP);
      BooleanUIField bonc = new BooleanUIField(boundPos, TaovNetKeys.CAN_BOUNCER, TaovUIContents.CAN_BONCER);
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{rocket, bomb, torp, bonc});
      return new builder(boundPos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos)
               .withPort(new TypedUIPort[]{name, rocket, bomb, torp, bonc})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createSchematicAnchorScreen(BlockPos boundPos) {
      UnitUIPanel snap = new UnitUIPanel(boundPos, TaovNetKeys.MAKE_SCHEMATIC, TaovUIContents.MAKE_SCHEMATIC.title());
      UnitUIPanel clear = new UnitUIPanel(boundPos, TaovNetKeys.CLEAR_SCHEMATIC, TaovUIContents.CLEAR_SCHEMATIC.title());
      return new builder(boundPos)
         .withTab("Settings", new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(new UnitUIPanel[]{snap}).build())
         .withTab("Settings", new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(new UnitUIPanel[]{clear}).build())
         .build();
   }

   public static GenericSettingScreen createAutomaticCannonControllerScreen(BlockPos pos) {
      DoubleUIField range_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LEFT, TaovUIContents.RANGE_L.title());
      DoubleUIField range_r = new DoubleUIField(pos, TaovNetKeys.RANGE_RIGHT, TaovUIContents.RANGE_R.title());
      DoubleUIField range_lock_l = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_LEFT, TaovUIContents.RANGE_LOCK_L.title());
      DoubleUIField range_lock_r = new DoubleUIField(pos, TaovNetKeys.RANGE_LOCK_RIGHT, TaovUIContents.RANGE_LOCK_R.title());
      DoubleUIField gravity = new DoubleUIField(pos, TaovNetKeys.GRAVITY, TaovUIContents.GRAVITY.title());
      DoubleUIField charges = new DoubleUIField(pos, TaovNetKeys.CHARGES, TaovUIContents.CHARGES.title());
      DoubleUIField cd = new DoubleUIField(pos, TaovNetKeys.CD, TaovUIContents.CD.title());
      BooleanUIField start = new BooleanUIField(pos, TaovNetKeys.RUNNING, TaovUIContents.RUNNING.title());
      DoubleUIField range_up = new DoubleUIField(pos, TaovNetKeys.RANGE_UP, TaovUIContents.RANGE_UP.title());
      DoubleUIField range_down = new DoubleUIField(pos, TaovNetKeys.RANGE_DOWN, TaovUIContents.RANGE_DOWN.title());
      BooleanUIField antiairMode = new BooleanUIField(pos, TaovNetKeys.ANTIAIR_MODE, TaovUIContents.ANTIAIR_MODE.title());
      DoubleUIField aimYOffset = new DoubleUIField(pos, TaovNetKeys.AIM_Y_OFFSET, TaovUIContents.AIM_Y_OFFSET);
      DoubleUIView shootRange = new DoubleUIView(pos, TaovNetKeys.SHOOT_RANGE, TaovUIContents.SHOOT_RANGE);
      DoubleUIView reloadTime = new DoubleUIView(pos, TaovNetKeys.RELOAD_COOLDOWN, TaovUIContents.RELOAD_COOLDOWN);
      DoubleUIField axialOffsetX = new DoubleUIField(pos, TaovNetKeys.AXIAL_OFFSET_X, TaovUIContents.AXIAL_OFFSET_X);
      DoubleUIField axialOffsetZ = new DoubleUIField(pos, TaovNetKeys.AXIAL_OFFSET_Z, TaovUIContents.AXIAL_OFFSET_Z);
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{antiairMode, range_r, range_l, range_lock_l, range_lock_r, range_up, range_down, start});
         Converter.alignLabel(new TitleLabelProvider[]{gravity, charges, cd, aimYOffset, axialOffsetX, axialOffsetZ});
      };
      return new builder(pos)
         .withTab(
            "Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{antiairMode, range_r, range_l, range_lock_l, range_lock_r, range_up, range_down, start})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Ballistic Settings",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{gravity, charges, cd, aimYOffset, axialOffsetX, axialOffsetZ, shootRange, reloadTime})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static LabelProvider simple(final String title) {
      return new LabelProvider() {
         public FormattedLabel toDescriptiveLabel() {
            FormattedLabel v = new FormattedLabel(0, 0, Component.m_237113_(title));
            v.setText(Component.m_237113_(title));
            return v;
         }

         public FormattedLabel toUILabel() {
            return this.toDescriptiveLabel();
         }
      };
   }
}
