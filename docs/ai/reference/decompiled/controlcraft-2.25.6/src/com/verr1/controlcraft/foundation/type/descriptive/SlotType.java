package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum SlotType implements Descriptive<SlotType> {
   NONE(false),
   P(
      false,
      Component.m_237113_("P"),
      ComponentUtils.literals(
         "Proportional Ratio",
         "A High Value Will:",
         " . +Response",
         " . +Oscillation",
         "Suggestions:",
         " . Always Positive",
         " . For Position: 24",
         " . For Speed: 10"
      )
   ),
   I(
      false,
      Component.m_237113_("I"),
      ComponentUtils.literals(
         "Integral Ratio", "A High Value Will:", " . -Steady-State Error", " . +Oscillation", " . +Dumb For Changes", "Suggestions:", " . 0 For Most Cases"
      )
   ),
   D(
      false,
      Component.m_237113_("D"),
      ComponentUtils.literals(
         "Derivative Ratio",
         "A Moderate Value Will:",
         " . -Response",
         " . -Oscillation",
         " . +Smoothness",
         "Suggestions:",
         " . High Value Causes Oscillation",
         " . For Position: <20",
         " . For Velocity: 0"
      )
   ),
   FORCED_TARGET(false, Component.m_237113_("Target"), ComponentUtils.literals("Target Value For Control", "Absolute")),
   FORCED_TARGET$1(false),
   COMPLIANCE(false),
   TARGET(false, Component.m_237113_("Target"), ComponentUtils.literals("Target Value For Control")),
   TARGET$1(false),
   TARGET$2(false),
   RADIAN(false, Component.m_237113_("Radian"), ComponentUtils.literals("Angle in rad")),
   DEGREE(false, Component.m_237113_("Degree"), ComponentUtils.literals("Angle in °")),
   PLACE_HOLDER$1(false),
   PLACE_HOLDER$2(false),
   PLACE_HOLDER$3(false),
   PLACE_HOLDER$4(false),
   PLACE_HOLDER$5(false),
   HORIZONTAL_TILT(false, Component.m_237113_("Horizontal"), ComponentUtils.literals("in rad", "See Rudder Changes For Direction")),
   VERTICAL_TILT(false, Component.m_237113_("Vertical"), ComponentUtils.literals("in rad", "See Rudder Changes For Direction")),
   HORIZONTAL_TILT$1(false),
   VERTICAL_TILT$1(false),
   SPEED(false),
   PLACE_HOLDER_$1(false),
   PLACE_HOLDER_$2(false),
   PLACE_HOLDER_$3(false),
   PLACE_HOLDER_$4(false),
   PLACE_HOLDER_$5(false),
   TORQUE(false),
   FORCE(false),
   THRUST(false),
   THRUST$1(false),
   RATIO(false, Component.m_237113_("Ratio"), ComponentUtils.literals("Ratio Of Create Speed Modifier")),
   RATIO$1(false),
   IS_ASSEMBLED(true, Component.m_237113_("Is Assembled"), ComponentUtils.literals("If The Bearing Is Assembled")),
   IS_LOCKED(true, Component.m_237113_("Is Locked"), ComponentUtils.literals("If The Device Is Locked By Constraint")),
   IS_LOCKED$1(true),
   OFFSET(false, Component.m_237113_("Offset"), ComponentUtils.literals("Ship Offset For Next Assembly")),
   ANCHOR_OFFSET(false, Component.m_237113_("Offset"), ComponentUtils.literals("Anchor Offset Distance", "Only Works For Non-Static One")),
   IS_RUNNING(true, Component.m_237113_("Is Running"), ComponentUtils.literals("If Spatial Is Active")),
   IS_STATIC(
      true,
      Component.m_237113_("Is Static"),
      ComponentUtils.literals(
         "If Spatial Is Static:",
         " . Be Target For Non-Static Spatial",
         " . No Control Over Ship",
         "If Spatial Is Non-Static:",
         " . Looks For Static Spatial",
         " . Controls Ship If Found"
      )
   ),
   IS_SENSOR(false, Component.m_237113_("Is Sensor"), ComponentUtils.literals("If Camera Is a distance Sensor:", " . Outputs Redstone By Distance")),
   CAST_RAY(true, Component.m_237113_("Cast Ray"), ComponentUtils.literals("Whether Cast A Ray Of View")),
   CLIP_SHIP(true, Component.m_237113_("Ship Outline"), ComponentUtils.literals("Whether Cast A Ray Of View")),
   CLIP_ENTITY(true, Component.m_237113_("Entity Outline"), ComponentUtils.literals("Whether Cast A Ray Of View")),
   STRENGTH(false),
   AIR_RESISTANCE(
      false, Component.m_237113_("Air Resist"), ComponentUtils.literals("Air Resistance", " . applied at com", " . Suggest < 0.5", " . Unstable If Too Big")
   ),
   EXTRA_GRAVITY(false, Component.m_237113_("Extra G"), ComponentUtils.literals("Extra Gravity", " . applied at com", " . -10 to eliminate gravity")),
   ROTATIONAL_RESISTANCE(false, Component.m_237113_("Rot Damp"), ComponentUtils.literals("Rotational Resistance", " . Suggest < 0.1")),
   PROTOCOL(false, Component.m_237113_("protocol"), ComponentUtils.literals("protocol Of Channel", " . Number Only")),
   NAME(
      false,
      Component.m_237113_("Name"),
      ComponentUtils.literals("Name Of Device", " . Unique Under Same Channel", " . Not\"null\" ", " . Not\"\"", " . \"null\" if unregistered")
   ),
   TYPE(false, Component.m_237113_("Type"), ComponentUtils.literals("Peripheral Type")),
   INPUT(false, Component.m_237113_("Input"), ComponentUtils.literals("Port input in circuit")),
   OUTPUT(
      true,
      Component.m_237113_("Output"),
      ComponentUtils.literals("Port output from circuit", "Will convert to redstone signal to bound face", "redstone = (output - min) / (max - min) * 15")
   ),
   VALUE(false),
   MODE_ANGULAR(false),
   MODE_POSITION(false),
   MODE_SPEED(false),
   MODE_CHEAT(false),
   THRUST_RATIO(false),
   TORQUE_RATIO(false),
   TILT(false, Component.m_237113_("Tilt"), ComponentUtils.literals("Second Rotation Angle")),
   LEGACY(true, Component.m_237113_("Legacy"), ComponentUtils.literals("Legacy Aerodynamics"));

   private boolean isBoolean = false;

   private SlotType(boolean isBoolean, Component name, List<Component> descriptions) {
      this.isBoolean = isBoolean;
      LangUtils.registerDefaultName(SlotType.class, this, name);
      LangUtils.registerDefaultDescription(SlotType.class, this, descriptions);
   }

   private SlotType(boolean isBoolean) {
      this.isBoolean = isBoolean;
      LangUtils.registerDefaultName(SlotType.class, this, Component.m_237113_(this.name()));
      LangUtils.registerDefaultDescription(SlotType.class, this, List.of());
   }

   public boolean isBoolean() {
      return this.isBoolean;
   }

   @NotNull
   @Override
   public Component asComponent() {
      return this.series() == 0 ? this.toMain().callComponentLikeSuper() : this.toMain().callComponentLikeSuper();
   }

   public SlotType self() {
      return this;
   }

   @Override
   public Class<SlotType> clazz() {
      return SlotType.class;
   }

   private Component callComponentLikeSuper() {
      return Descriptive.super.asComponent();
   }

   private List<Component> callDescriptiveSuper() {
      return Descriptive.super.specific();
   }

   public SlotType toMain() {
      try {
         String[] main_key = this.name().split("\\$");
         return valueOf(main_key[0]);
      } catch (Exception var2) {
         return this;
      }
   }

   private int series() {
      try {
         String[] main_key = this.name().split("\\$");
         return Integer.parseInt(main_key[1]);
      } catch (Exception var2) {
         return 0;
      }
   }

   @Override
   public List<Component> overall() {
      return Descriptive.super.overall();
   }

   @Override
   public List<Component> specific() {
      return this.toMain().callDescriptiveSuper();
   }

   public static void register() {
      LangUtils.registerDefaultDescription(
         SlotType.class, ComponentUtils.literals("A field can be bound with multiple face input", "In order to apply different Min-Max")
      );
   }
}
