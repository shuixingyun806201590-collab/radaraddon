package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum UIContents implements Descriptive<UIContents> {
   CURRENT(Component.m_237113_("Current"), ComponentUtils.literals("Current Angle, Velocity, Position Etc.")),
   TARGET_ANGLE(Component.m_237113_("Angle"), ComponentUtils.literals("Target Angle")),
   TARGET_OMEGA(Component.m_237113_("Omega"), ComponentUtils.literals("Target Velocity")),
   TARGET_DISTANCE(Component.m_237113_("Distance"), ComponentUtils.literals("Target Distance")),
   TARGET_VELOCITY(Component.m_237113_("Velocity"), ComponentUtils.literals("Target Velocity")),
   CURRENT_ANGLE(Component.m_237113_("Angle"), ComponentUtils.literals("Current Angle")),
   CURRENT_OMEGA(Component.m_237113_("Omega"), ComponentUtils.literals("Current Velocity")),
   CURRENT_DISTANCE(Component.m_237113_("Distance"), ComponentUtils.literals("Current Distance")),
   CURRENT_VELOCITY(Component.m_237113_("Velocity"), ComponentUtils.literals("Current Velocity")),
   LOCKED(Component.m_237113_("Locked"), ComponentUtils.literals("Whether The Device Is Locked By Constraint")),
   TARGET(Component.m_237113_("Target"), ComponentUtils.literals("Target Angle, Velocity, Position Etc.")),
   SELF_OFFSET(Component.m_237113_("Offset"), ComponentUtils.literals("Rotation Axis Offset For Next Assembly / Connection")),
   COMP_OFFSET(Component.m_237113_("Offset"), ComponentUtils.literals("Companion Offset For Next Assembly / Connection")),
   COLLISION(Component.m_237113_("Collision"), ComponentUtils.literals("Collision With Companion")),
   SPEED_LIMIT(Component.m_237113_("Limit"), ComponentUtils.literals("Maximum Rotational Speed")),
   MODE(Component.m_237113_("Mode"), ComponentUtils.literals("Velocity / Position")),
   CHEAT(Component.m_237113_("Cheat"), ComponentUtils.literals("Convenience")),
   AUTO_LOCK(Component.m_237113_("Auto Lock"), ComponentUtils.literals("Locked When:", " .Target Speed = 0", " .Target Angle Reached")),
   PID_CONTROLLER(Component.m_237113_("PID Controller"), ComponentUtils.literals("Integrated Proportional Integral Derivative Controller")),
   QPID_CONTROLLER(Component.m_237113_("Rotation"), ComponentUtils.literals("PID For Rotation")),
   PPID_CONTROLLER(Component.m_237113_("Position"), ComponentUtils.literals("PID For Position")),
   COMPLIANCE(Component.m_237113_("Compliance"), ComponentUtils.literals("actual value = 10 ^ (ui value)")),
   MIN(Component.m_237113_("Min"), ComponentUtils.literals("Minimum Value Of Signal 0")),
   MAX(Component.m_237113_("Max"), ComponentUtils.literals("Maximum Value Of Signal 15")),
   TYPE(Component.m_237113_("Type"), ComponentUtils.literals("Type Of The Peripheral")),
   PROTOCOL(Component.m_237113_("protocol"), ComponentUtils.literals("Unique Channel")),
   NAME(Component.m_237113_("Name"), ComponentUtils.literals("Unique Name Under A Same protocol")),
   SPATIAL_OFFSET(Component.m_237113_("Spatial Offset"), ComponentUtils.literals("Offset Distance In Space")),
   ANCHOR_RESISTANCE_AT_POS(Component.m_237113_("Resist At Pos"), ComponentUtils.literals("Resistance Apply To Block Instead Of COM")),
   ANCHOR_EXTRA_GRAVITY_AT_POS(Component.m_237113_("Gravity At Pos"), ComponentUtils.literals("Extra Gravity Apply To Block Instead Of COM")),
   ANCHOR_SQUARE_DRAG(Component.m_237113_("Square Drag"), ComponentUtils.literals("Apply Square Drag Instead Of Linear")),
   CAMERA_LINK_ACCEPT(Component.m_237113_("Camera Link"), ComponentUtils.literals("Link To Camera")),
   CAMERA_LINK_DUMP(Component.m_237113_("Camera Dump"), ComponentUtils.literals("Dump Camera Link")),
   CAMERA_LINK_RESET(Component.m_237113_("Camera Reset"), ComponentUtils.literals("Dump All Camera Link")),
   CAMERA_LINK_VALIDATE(Component.m_237113_("Camera Validate"), ComponentUtils.literals("Dump Unloaded Or Removed Camera Link")),
   CAMERA_VIEW_RESET(Component.m_237113_("Camera View Reset"), ComponentUtils.literals("Reset Camera Ray")),
   CAMERA_STAB(Component.m_237113_("Stabilizer"), ComponentUtils.literals("")),
   CAMERA_3(Component.m_237113_("F5 Stab"), ComponentUtils.literals("")),
   CONTROL_CHAIR_FIRST_PERSON(Component.m_237113_("First Person"), ComponentUtils.literals("Rotation Mode Used While Seated In First Person")),
   CONTROL_CHAIR_THIRD_PERSON(Component.m_237113_("Third Person"), ComponentUtils.literals("Rotation Mode Used While Seated In Third Person")),
   ASSEMBLY(Component.m_237113_("Assembly"), ComponentUtils.literals("Assemble Contraption or Ship")),
   DISASSEMBLY(Component.m_237113_("Dis Assembly"), ComponentUtils.literals("Disassemble Contraption or Ship")),
   LOCK(Component.m_237113_("Lock"), ComponentUtils.literals("Lock The Device")),
   UNLOCK(Component.m_237113_("Unlock"), ComponentUtils.literals("Unlock The Device")),
   FORCED(Component.m_237113_("Forced"), ComponentUtils.literals("Force Online Mode", "Divert others if key is used", "Will try force online every 0.5s")),
   ONLINE(Component.m_237113_("Online"), ComponentUtils.literals("Online Hold Key")),
   OFFLINE(Component.m_237113_("Offline"), ComponentUtils.literals("Offline Hold Key")),
   FLAP_OFFSET(Component.m_237113_("Offset"), ComponentUtils.literals("Angle Offset")),
   FLAP_LIFT(Component.m_237113_("Lift"), ComponentUtils.literals("Lift Ratio")),
   FLAP_DRAG(Component.m_237113_("Drag"), ComponentUtils.literals("Drag Ratio")),
   FLAP_BIAS(Component.m_237113_("Bias"), ComponentUtils.literals("Attack Angle Bias")),
   FLAP_WIDTH(Component.m_237113_("Width"), ComponentUtils.literals("Flap Width")),
   FLAP_DUMP(Component.m_237113_("Dump Material"), ComponentUtils.literals("Clear current camouflage material")),
   GATE_TYPES(Component.m_237113_("Type"), ComponentUtils.literals("Logic Gate Types")),
   FF_TYPES(Component.m_237113_("Type"), ComponentUtils.literals("Flip Flop Types")),
   FUNCTIONS_TYPES(Component.m_237113_("Type"), ComponentUtils.literals("Functions Types")),
   FUNCTIONS_GROUP(Component.m_237113_("Group"), ComponentUtils.literals("Functions Group")),
   LINK_INPUT(Component.m_237113_("Input"), ComponentUtils.literals("Input Port Value")),
   LINK_OUTPUT(Component.m_237113_("Output"), ComponentUtils.literals("Output Port Value")),
   SHIFTER_DELAY(Component.m_237113_("Delay"), ComponentUtils.literals("Shifter Delay")),
   SHIFTER_PARALLEL(Component.m_237113_("Parallel"), ComponentUtils.literals("Shifter Inputs Size")),
   ASYNC_COMPONENT(Component.m_237113_("Async"), ComponentUtils.literals("Has Explicit Clk Port")),
   FMA_COEFFICIENT(Component.m_237113_("Coefficients"), ComponentUtils.literals("Linear Adder Coefficients")),
   FMA_INC(Component.m_237113_("Add Input"), ComponentUtils.literals("Linear Adder Coefficients")),
   FMA_DEC(Component.m_237113_("Del Input"), ComponentUtils.literals("Linear Adder Coefficients")),
   STATUS(Component.m_237113_("Available Ports"), ComponentUtils.literals("Ports of this plant")),
   AVAILABLE_PORTS(Component.m_237113_("Available Ports"), ComponentUtils.literals("Name With Ports of this ship")),
   AVAILABLE_IN_PORTS(Component.m_237113_("Available In"), ComponentUtils.literals("Input Ports of this ship")),
   AVAILABLE_OUT_PORTS(Component.m_237113_("Available Out"), ComponentUtils.literals("Output Ports of this ship")),
   ADD_PORT_TO_BUS(Component.m_237113_("Add"), ComponentUtils.literals("Add This Port To Bus")),
   EXPOSED_PORTS(Component.m_237113_("Exposed Ports"), ComponentUtils.literals("The ports that can be connected")),
   RET_PORT_FROM_BUS(Component.m_237113_("Remove"), ComponentUtils.literals("Remove This Port From Bus")),
   SENSOR_SETTINGS(Component.m_237113_("Sensor Settings"), ComponentUtils.literals("Settings for the sensor")),
   SENSOR_TYPE(Component.m_237113_("Type"), ComponentUtils.literals("Which metric to measure")),
   SENSOR_LOCAL(Component.m_237113_("Local"), ComponentUtils.literals("Transform vector to local coordinate")),
   USE_DECIMAL(
      Component.m_237113_("Decimal"),
      ComponentUtils.literals(
         "Use decimal Network to transmit wireless signal", "Enabling this will stop circuit from transmit or receive from", "regular create redstone network"
      )
   ),
   MASK_IN(Component.m_237113_("Negate Input"), ComponentUtils.literals("Negate Input Signal")),
   MASK_OUT(Component.m_237113_("Negate Output"), ComponentUtils.literals("Negate Output Signal")),
   PLACE_HOLDER(Component.m_237113_(""), ComponentUtils.literals("")),
   AI_FLIGHT(Component.m_237113_("Actual Flight"), ComponentUtils.literals("Use Real Flight")),
   AI_WEAPON(Component.m_237113_("Actual Weapon"), ComponentUtils.literals("Use Real Weapon")),
   AI_DEAD(Component.m_237113_("Dead"), ComponentUtils.literals("Is Discarded")),
   AI_YAW(Component.m_237113_("Yaw"), ComponentUtils.literals("Yaw Omega")),
   AI_VEL(Component.m_237113_("Vel"), ComponentUtils.literals("Cruise Velocity")),
   AI_RAD(Component.m_237113_("Radius"), ComponentUtils.literals("Cruise Radius")),
   AI_E_RAD(Component.m_237113_("Ex-Radius"), ComponentUtils.literals("Cruise Radius")),
   AI_P_DRIVE(Component.m_237113_("PDrive"), ComponentUtils.literals("Proportional Drive Coefficient")),
   AI_I_DRIVE(Component.m_237113_("IDrive"), ComponentUtils.literals("Integral Drive Coefficient")),
   AI_TURN_RESIST(Component.m_237113_("TurnResist"), ComponentUtils.literals("Turn Resistance Coefficient")),
   AI_FIRE_RATE(Component.m_237113_("fire_rate"), ComponentUtils.literals("fire rate")),
   AI_DEATH_RATIO(Component.m_237113_("Ratio"), ComponentUtils.literals("Discard When Achieve Mass Percentage")),
   AI_PROJ_VEL(Component.m_237113_("Vel"), ComponentUtils.literals("Projectile Velocity m/t")),
   AI_DB_ARROW(Component.m_237113_("shoot_arrow"), ComponentUtils.literals("no damage")),
   AI_TOL(Component.m_237113_("Tol"), ComponentUtils.literals("Shoot Angle Tolerance")),
   AI_SPREAD(Component.m_237113_("Spread"), ComponentUtils.literals("Spread")),
   AI_TAR(Component.m_237113_("Target"), ComponentUtils.literals("Track A Spinalyzer With Peripheral Interface Named By This Setting")),
   AI_TWI(Component.m_237113_("Twist"), ComponentUtils.literals("Roll Omega")),
   AI_STRIKE_D(Component.m_237113_("StrikeD"), ComponentUtils.literals("Strike Distance")),
   AI_STRIKE_H(Component.m_237113_("StrikeH"), ComponentUtils.literals("Strike End Height")),
   AI_ENTER_MIN(Component.m_237113_("EnterMin"), ComponentUtils.literals("Enter Min Pitch")),
   AI_ENTER_MAX(Component.m_237113_("EnterMax"), ComponentUtils.literals("Enter Max Pitch")),
   AI_P_COMMON(Component.m_237113_("P"), ComponentUtils.literals("")),
   AI_P_YAW(Component.m_237113_("PYaw"), ComponentUtils.literals("")),
   AI_P_PITCH(Component.m_237113_("PPitch"), ComponentUtils.literals("")),
   AI_P_AG_ROLL(Component.m_237113_("PAGRoll"), ComponentUtils.literals("")),
   AI_P_LV_ROLL(Component.m_237113_("PLVRoll"), ComponentUtils.literals("")),
   AI_DEPLOY_ROT(Component.m_237113_("Rot"), ComponentUtils.literals("")),
   AI_DEPLOY_POS(Component.m_237113_("Pos"), ComponentUtils.literals("")),
   AI_LOCAL(Component.m_237113_("Local"), ComponentUtils.literals("")),
   AI_INHERIT(Component.m_237113_("Inherit"), ComponentUtils.literals("Inherit Base Velocity And Angular Velocity")),
   AI_DEPLOY(Component.m_237113_("Deploy"), ComponentUtils.literals("Deploy This AI")),
   AI_DISTANCE(Component.m_237113_("Distance"), ComponentUtils.literals("Projectile Spawn Distance")),
   AI_SCHEME_NAME(Component.m_237113_("Name"), ComponentUtils.literals("Schematic Name")),
   AI_SCHEME_NAMESPACE(Component.m_237113_("Namespace"), ComponentUtils.literals("Schematic Namespace")),
   AI_SCHEME_NAMESPACE2(Component.m_237113_("Space"), ComponentUtils.literals("Schematic Namespace")),
   AI_EXPORT_SCHEME(Component.m_237113_("Export"), ComponentUtils.literals("Export Schematic To ", ".minecraft/ai_schematics")),
   AI_DEPLOY_SCHEME(Component.m_237113_("Deploy"), ComponentUtils.literals("Deploy Schematic Here"));

   @Override
   public FormattedLabel toUILabel() {
      FormattedLabel l = new FormattedLabel(0, 0, this.asComponent());
      l.setText(this.asComponent());
      return l;
   }

   public Component title() {
      return this.asComponent().m_6879_().m_130938_(Converter::titleStyle);
   }

   public Component option() {
      return this.asComponent().m_6879_().m_130938_(Converter::optionStyle);
   }

   private UIContents(Component displayName, List<Component> description) {
      LangUtils.registerDefaultName(UIContents.class, this, displayName);
      LangUtils.registerDefaultDescription(UIContents.class, this, description);
   }

   public UIContents self() {
      return this;
   }

   @Override
   public Class<UIContents> clazz() {
      return UIContents.class;
   }

   public static void register() {
      LangUtils.registerDefaultDescription(UIContents.class, ComponentUtils.literals("UI Contents"));
   }
}
