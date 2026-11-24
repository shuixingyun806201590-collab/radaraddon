package com.verr1.taov.unstable.ai.ui;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.StringUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.general.UnitUIPanel;
import com.verr1.controlcraft.content.gui.layouts.element.general.Vector3dUIField;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen.builder;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.weapon.ui.ExperimentalAirWeaponType;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.ui.TaovUIContents;
import com.verr1.taov.foundation.ui.element.IntUIField;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.blocks.schematic.SchematicBlockEntity;
import net.minecraft.core.BlockPos;

public class AIUIFactory {
   public static GenericSettingScreen createExperimentalAIWeaponScreen(BlockPos pos) {
      BooleanUIField addShipVel = new BooleanUIField(pos, TaovNetKeys.ADD_SHIP_VEL, TaovUIContents.ADD_SHIP_VEL.title());
      BooleanUIField addShipOmega = new BooleanUIField(pos, TaovNetKeys.ADD_SHIP_OMG, TaovUIContents.ADD_SHIP_OMG.title());
      BooleanUIField noGravity = new BooleanUIField(pos, TaovNetKeys.NO_GRAVITY, TaovUIContents.NO_GRAVITY.title());
      IntUIField lifeTime = new IntUIField(pos, TaovNetKeys.LIFE_TIME, TaovUIContents.LIFE_TIME.title());
      DoubleUIField muzzle = new DoubleUIField(pos, TaovNetKeys.MUZZLE, TaovUIContents.MUZZLE.title());
      DoubleUIField spread = new DoubleUIField(pos, TaovNetKeys.SPREAD, TaovUIContents.SPREAD.title());
      OptionUIField<ExperimentalAirWeaponType> weapon = new OptionUIField(
         pos, TaovNetKeys.WEAPON_TYPE, ExperimentalAirWeaponType.class, Converter.convert(TaovUIContents.WEAPON_TYPE, Converter::titleStyle)
      );
      Vector3dUIField offset = new Vector3dUIField(pos, TaovNetKeys.TOSS_OFFSET, TaovUIContents.TOSS_OFFSET_GUN.title(), 25);
      IntUIField remain = new IntUIField(pos, TaovNetKeys.REMAIN, TaovUIContents.REMAIN.title());
      IntUIField fireCooldown = new IntUIField(pos, TaovNetKeys.FIRE_COOLDOWN, TaovUIContents.FIRE_COOLDOWN.title());
      IntUIField reloadCooldown = new IntUIField(pos, TaovNetKeys.RELOAD_COOLDOWN, TaovUIContents.RELOAD_COOLDOWN.title());
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{lifeTime, muzzle, spread, weapon, offset, remain, fireCooldown, reloadCooldown});
         Converter.alignLabel(new TitleLabelProvider[]{addShipVel, addShipOmega, noGravity});
      };
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{lifeTime, muzzle, spread, weapon, offset, remain, fireCooldown, reloadCooldown})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            "Flags",
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{addShipVel, addShipOmega, noGravity})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createExperimentalAIAirScreen(BlockPos pos) {
      StringUIField treeType = new StringUIField(pos, AiAirBlockEntity.EXP_TREE_TYPE, TaovUIContents.EXP_TREE_TYPE.title());
      StringUIField debugTarget = new StringUIField(pos, AiAirBlockEntity.EXP_DEBUG_TARGET, TaovUIContents.EXP_DEBUG_TARGETING.title());
      StringUIField debugThreatTarget = new StringUIField(pos, AiAirBlockEntity.EXP_DEBUG_THREAT_TARGET, TaovUIContents.EXP_DEBUG_THREAT_TARGETING.title());
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{treeType, debugTarget, debugThreatTarget});
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{treeType, debugTarget, debugThreatTarget})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createCruiserScreen(BlockPos pos) {
      StringUIField tar = new StringUIField(pos, SharedAIKeys.TAR, UIContents.AI_TAR.convertTo(Converter::titleStyle));
      DoubleUIField vel = new DoubleUIField(pos, SharedAIKeys.VEL, UIContents.AI_VEL.convertTo(Converter::titleStyle));
      DoubleUIField twi = new DoubleUIField(pos, SharedAIKeys.TWI, UIContents.AI_TWI.convertTo(Converter::titleStyle));
      DoubleUIField tol = new DoubleUIField(pos, SharedAIKeys.TOL, UIContents.AI_TOL.convertTo(Converter::titleStyle));
      DoubleUIField e_rad = new DoubleUIField(pos, SharedAIKeys.E_RAD, UIContents.AI_RAD.convertTo(Converter::titleStyle));
      DoubleUIField yaw = new DoubleUIField(pos, SharedAIKeys.YAW, UIContents.AI_YAW.convertTo(Converter::titleStyle));
      BooleanUIField flight = new BooleanUIField(pos, SharedAIKeys.ACTUAL_FLIGHT, UIContents.AI_FLIGHT.convertTo(Converter::titleStyle));
      BooleanUIField weapon = new BooleanUIField(pos, SharedAIKeys.ACTUAL_WEAPON, UIContents.AI_WEAPON.convertTo(Converter::titleStyle));
      DoubleUIField p_common = new DoubleUIField(pos, SharedAIKeys.P_COMMON, UIContents.AI_P_COMMON.convertTo(Converter::titleStyle));
      DoubleUIField p_pitch = new DoubleUIField(pos, SharedAIKeys.P_PITCH, UIContents.AI_P_PITCH.convertTo(Converter::titleStyle));
      DoubleUIField p_yaw = new DoubleUIField(pos, SharedAIKeys.P_YAW, UIContents.AI_P_YAW.convertTo(Converter::titleStyle));
      DoubleUIField p_ag_roll = new DoubleUIField(pos, SharedAIKeys.P_AG_ROLL, UIContents.AI_P_AG_ROLL.convertTo(Converter::titleStyle));
      DoubleUIField p_lv_roll = new DoubleUIField(pos, SharedAIKeys.P_LV_ROLL, UIContents.AI_P_LV_ROLL.convertTo(Converter::titleStyle));
      DoubleUIField p_drive = new DoubleUIField(pos, SharedAIKeys.P_DRIVE, UIContents.AI_P_DRIVE.convertTo(Converter::titleStyle));
      DoubleUIField i_drive = new DoubleUIField(pos, SharedAIKeys.I_DRIVE, UIContents.AI_I_DRIVE.convertTo(Converter::titleStyle));
      DoubleUIField turn = new DoubleUIField(pos, SharedAIKeys.TURN_RESIST, UIContents.AI_TURN_RESIST.convertTo(Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{tar, vel, tol, e_rad, twi, yaw});
         Converter.alignLabel(new TitleLabelProvider[]{p_common, p_yaw, p_lv_roll, p_ag_roll, p_pitch, p_drive, i_drive, turn});
         Converter.alignLabel(new TitleLabelProvider[]{flight, weapon});
      };
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{tar, vel, tol, e_rad, twi, yaw})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            GenericUIFactory.CONTROLLER_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{p_common, p_yaw, p_lv_roll, p_ag_roll, p_pitch, p_drive, i_drive, turn})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createJetScreen(BlockPos pos) {
      StringUIField tar = new StringUIField(pos, SharedAIKeys.TAR, UIContents.AI_TAR.convertTo(Converter::titleStyle));
      DoubleUIField vel = new DoubleUIField(pos, SharedAIKeys.VEL, UIContents.AI_VEL.convertTo(Converter::titleStyle));
      DoubleUIField twi = new DoubleUIField(pos, SharedAIKeys.TWI, UIContents.AI_TWI.convertTo(Converter::titleStyle));
      DoubleUIField tol = new DoubleUIField(pos, SharedAIKeys.TOL, UIContents.AI_TOL.convertTo(Converter::titleStyle));
      DoubleUIField rad = new DoubleUIField(pos, SharedAIKeys.RAD, UIContents.AI_RAD.convertTo(Converter::titleStyle));
      DoubleUIField yaw = new DoubleUIField(pos, SharedAIKeys.YAW, UIContents.AI_YAW.convertTo(Converter::titleStyle));
      DoubleUIField e_rad = new DoubleUIField(pos, SharedAIKeys.E_RAD, UIContents.AI_E_RAD.convertTo(Converter::titleStyle));
      DoubleUIField p_common = new DoubleUIField(pos, SharedAIKeys.P_COMMON, UIContents.AI_P_COMMON.convertTo(Converter::titleStyle));
      DoubleUIField p_pitch = new DoubleUIField(pos, SharedAIKeys.P_PITCH, UIContents.AI_P_PITCH.convertTo(Converter::titleStyle));
      DoubleUIField p_yaw = new DoubleUIField(pos, SharedAIKeys.P_YAW, UIContents.AI_P_YAW.convertTo(Converter::titleStyle));
      DoubleUIField p_ag_roll = new DoubleUIField(pos, SharedAIKeys.P_AG_ROLL, UIContents.AI_P_AG_ROLL.convertTo(Converter::titleStyle));
      DoubleUIField p_lv_roll = new DoubleUIField(pos, SharedAIKeys.P_LV_ROLL, UIContents.AI_P_LV_ROLL.convertTo(Converter::titleStyle));
      DoubleUIField p_drive = new DoubleUIField(pos, SharedAIKeys.P_DRIVE, UIContents.AI_P_DRIVE.convertTo(Converter::titleStyle));
      DoubleUIField i_drive = new DoubleUIField(pos, SharedAIKeys.I_DRIVE, UIContents.AI_I_DRIVE.convertTo(Converter::titleStyle));
      DoubleUIField turn = new DoubleUIField(pos, SharedAIKeys.TURN_RESIST, UIContents.AI_TURN_RESIST.convertTo(Converter::titleStyle));
      DoubleUIField sd = new DoubleUIField(pos, SharedAIKeys.STRIKE_D, UIContents.AI_STRIKE_D.convertTo(Converter::titleStyle));
      DoubleUIField sh = new DoubleUIField(pos, SharedAIKeys.STRIKE_H, UIContents.AI_STRIKE_H.convertTo(Converter::titleStyle));
      DoubleUIField pMax = new DoubleUIField(pos, SharedAIKeys.ENTER_MAX, UIContents.AI_ENTER_MAX.convertTo(Converter::titleStyle));
      DoubleUIField pMin = new DoubleUIField(pos, SharedAIKeys.ENTER_MIN, UIContents.AI_ENTER_MIN.convertTo(Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{tar, vel, tol, rad, e_rad, twi, yaw});
         Converter.alignLabel(new TitleLabelProvider[]{sd, sh, pMax, pMin});
         Converter.alignLabel(new TitleLabelProvider[]{p_common, p_yaw, p_lv_roll, p_ag_roll, p_pitch, p_drive, i_drive, turn});
      };
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{tar, vel, tol, rad, e_rad, twi, yaw})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            GenericUIFactory.CONTROLLER_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{p_common, p_yaw, p_lv_roll, p_ag_roll, p_pitch, p_drive, i_drive, turn})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(
            GenericUIFactory.CONTROLLER_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{sd, sh, pMax, pMin})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createMonitorScreen(BlockPos pos) {
      DoubleUIField ratio = new DoubleUIField(pos, SharedAIKeys.RATIO, UIContents.AI_DEATH_RATIO.convertTo(Converter::titleStyle));
      BooleanUIField dead = new BooleanUIField(pos, SharedAIKeys.DEAD, UIContents.AI_DEAD.convertTo(Converter::titleStyle));
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos).withPort(new TypedUIPort[]{ratio, dead}).build()
         )
         .build();
   }

   public static GenericSettingScreen createSchematicScreen(BlockPos pos) {
      StringUIField name = new StringUIField(pos, SchematicBlockEntity.NAME, UIContents.AI_SCHEME_NAME.convertTo(Converter::titleStyle));
      StringUIField namespace = new StringUIField(pos, SchematicBlockEntity.NAMESPACE, UIContents.AI_SCHEME_NAMESPACE.convertTo(Converter::titleStyle));
      UnitUIPanel panel = new UnitUIPanel(pos, SchematicBlockEntity.EXPORT_SCHEMATIC, UIContents.AI_EXPORT_SCHEME.convertTo(Converter::titleStyle));
      UnitUIPanel repair = new UnitUIPanel(pos, SchematicBlockEntity.DEPLOY, UIContents.AI_DEPLOY.convertTo(Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{name, namespace, panel, repair});
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{namespace, name})
               .withPort(new UnitUIPanel[]{panel, repair})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createAutoCannonScreen(BlockPos pos) {
      DoubleUIField tol = new DoubleUIField(pos, SharedAIKeys.TOL, UIContents.AI_TOL.convertTo(Converter::titleStyle));
      DoubleUIField fire = new DoubleUIField(pos, SharedAIKeys.FIRE_RATE, UIContents.AI_FIRE_RATE.convertTo(Converter::titleStyle));
      DoubleUIField vel = new DoubleUIField(pos, SharedAIKeys.PROJ_VEL, UIContents.AI_PROJ_VEL.convertTo(Converter::titleStyle));
      DoubleUIField spr = new DoubleUIField(pos, SharedAIKeys.SPREAD, UIContents.AI_SPREAD.convertTo(Converter::titleStyle));
      DoubleUIField dis = new DoubleUIField(pos, SharedAIKeys.DISTANCE, UIContents.AI_DISTANCE.convertTo(Converter::titleStyle));
      BooleanUIField arrow = new BooleanUIField(pos, SharedAIKeys.ARROW, UIContents.AI_DB_ARROW.convertTo(Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(new TitleLabelProvider[]{tol, fire, vel, spr, dis, arrow});
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{tol, fire, vel, spr, dis, arrow})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createDirectDeployerScreen(BlockPos pos) {
      StringUIField name = new StringUIField(pos, SchematicBlockEntity.NAME, UIContents.AI_SCHEME_NAME.convertTo(Converter::titleStyle));
      StringUIField namespace = new StringUIField(pos, SchematicBlockEntity.NAMESPACE, UIContents.AI_SCHEME_NAMESPACE.convertTo(Converter::titleStyle));
      Vector3dUIField offset_pos = new Vector3dUIField(pos, SharedAIKeys.POS, Converter.convert(UIContents.AI_DEPLOY_POS, Converter::titleStyle), 25);
      Vector3dUIField offset_rot = new Vector3dUIField(pos, SharedAIKeys.ROT, Converter.convert(UIContents.AI_DEPLOY_ROT, Converter::titleStyle), 25);
      BooleanUIField tran = new BooleanUIField(pos, SharedAIKeys.LOC, UIContents.AI_LOCAL.convertTo(Converter::titleStyle));
      BooleanUIField inherit = new BooleanUIField(pos, SharedAIKeys.IHR, UIContents.AI_INHERIT.convertTo(Converter::titleStyle));
      UnitUIPanel panel = new UnitUIPanel(pos, SharedAIKeys.ACTION, UIContents.AI_DEPLOY.convertTo(Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(new TitleLabelProvider[]{name, namespace});
         Converter.alignLabel(new TitleLabelProvider[]{offset_pos, offset_rot, tran, inherit, panel});
      };
      return new builder(pos)
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(pos)
               .withPort(new TypedUIPort[]{namespace, name, offset_pos, offset_rot, tran, inherit})
               .withPort(new UnitUIPanel[]{panel})
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }
}
