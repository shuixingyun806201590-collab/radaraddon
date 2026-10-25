/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum UIContents implements Descriptive<UIContents>
{
    CURRENT((Component)Component.m_237113_((String)"Current"), ComponentUtils.literals("Current Angle, Velocity, Position Etc.")),
    TARGET_ANGLE((Component)Component.m_237113_((String)"Angle"), ComponentUtils.literals("Target Angle")),
    TARGET_OMEGA((Component)Component.m_237113_((String)"Omega"), ComponentUtils.literals("Target Velocity")),
    TARGET_DISTANCE((Component)Component.m_237113_((String)"Distance"), ComponentUtils.literals("Target Distance")),
    TARGET_VELOCITY((Component)Component.m_237113_((String)"Velocity"), ComponentUtils.literals("Target Velocity")),
    CURRENT_ANGLE((Component)Component.m_237113_((String)"Angle"), ComponentUtils.literals("Current Angle")),
    CURRENT_OMEGA((Component)Component.m_237113_((String)"Omega"), ComponentUtils.literals("Current Velocity")),
    CURRENT_DISTANCE((Component)Component.m_237113_((String)"Distance"), ComponentUtils.literals("Current Distance")),
    CURRENT_VELOCITY((Component)Component.m_237113_((String)"Velocity"), ComponentUtils.literals("Current Velocity")),
    LOCKED((Component)Component.m_237113_((String)"Locked"), ComponentUtils.literals("Whether The Device Is Locked By Constraint")),
    TARGET((Component)Component.m_237113_((String)"Target"), ComponentUtils.literals("Target Angle, Velocity, Position Etc.")),
    SELF_OFFSET((Component)Component.m_237113_((String)"Offset"), ComponentUtils.literals("Rotation Axis Offset For Next Assembly / Connection")),
    COMP_OFFSET((Component)Component.m_237113_((String)"Offset"), ComponentUtils.literals("Companion Offset For Next Assembly / Connection")),
    COLLISION((Component)Component.m_237113_((String)"Collision"), ComponentUtils.literals("Collision With Companion")),
    SPEED_LIMIT((Component)Component.m_237113_((String)"Limit"), ComponentUtils.literals("Maximum Rotational Speed")),
    MODE((Component)Component.m_237113_((String)"Mode"), ComponentUtils.literals("Velocity / Position")),
    CHEAT((Component)Component.m_237113_((String)"Cheat"), ComponentUtils.literals("Convenience")),
    AUTO_LOCK((Component)Component.m_237113_((String)"Auto Lock"), ComponentUtils.literals("Locked When:", " .Target Speed = 0", " .Target Angle Reached")),
    PID_CONTROLLER((Component)Component.m_237113_((String)"PID Controller"), ComponentUtils.literals("Integrated Proportional Integral Derivative Controller")),
    QPID_CONTROLLER((Component)Component.m_237113_((String)"Rotation"), ComponentUtils.literals("PID For Rotation")),
    PPID_CONTROLLER((Component)Component.m_237113_((String)"Position"), ComponentUtils.literals("PID For Position")),
    COMPLIANCE((Component)Component.m_237113_((String)"Compliance"), ComponentUtils.literals("actual value = 10 ^ (ui value)")),
    MIN((Component)Component.m_237113_((String)"Min"), ComponentUtils.literals("Minimum Value Of Signal 0")),
    MAX((Component)Component.m_237113_((String)"Max"), ComponentUtils.literals("Maximum Value Of Signal 15")),
    TYPE((Component)Component.m_237113_((String)"Type"), ComponentUtils.literals("Type Of The Peripheral")),
    PROTOCOL((Component)Component.m_237113_((String)"protocol"), ComponentUtils.literals("Unique Channel")),
    NAME((Component)Component.m_237113_((String)"Name"), ComponentUtils.literals("Unique Name Under A Same protocol")),
    SPATIAL_OFFSET((Component)Component.m_237113_((String)"Spatial Offset"), ComponentUtils.literals("Offset Distance In Space")),
    ANCHOR_RESISTANCE_AT_POS((Component)Component.m_237113_((String)"Resist At Pos"), ComponentUtils.literals("Resistance Apply To Block Instead Of COM")),
    ANCHOR_EXTRA_GRAVITY_AT_POS((Component)Component.m_237113_((String)"Gravity At Pos"), ComponentUtils.literals("Extra Gravity Apply To Block Instead Of COM")),
    ANCHOR_SQUARE_DRAG((Component)Component.m_237113_((String)"Square Drag"), ComponentUtils.literals("Apply Square Drag Instead Of Linear")),
    CAMERA_LINK_ACCEPT((Component)Component.m_237113_((String)"Camera Link"), ComponentUtils.literals("Link To Camera")),
    CAMERA_LINK_DUMP((Component)Component.m_237113_((String)"Camera Dump"), ComponentUtils.literals("Dump Camera Link")),
    CAMERA_LINK_RESET((Component)Component.m_237113_((String)"Camera Reset"), ComponentUtils.literals("Dump All Camera Link")),
    CAMERA_LINK_VALIDATE((Component)Component.m_237113_((String)"Camera Validate"), ComponentUtils.literals("Dump Unloaded Or Removed Camera Link")),
    CAMERA_VIEW_RESET((Component)Component.m_237113_((String)"Camera View Reset"), ComponentUtils.literals("Reset Camera Ray")),
    CAMERA_STAB((Component)Component.m_237113_((String)"Stabilizer"), ComponentUtils.literals("")),
    CAMERA_3((Component)Component.m_237113_((String)"F5 Stab"), ComponentUtils.literals("")),
    ASSEMBLY((Component)Component.m_237113_((String)"Assembly"), ComponentUtils.literals("Assemble Contraption or Ship")),
    DISASSEMBLY((Component)Component.m_237113_((String)"Dis Assembly"), ComponentUtils.literals("Disassemble Contraption or Ship")),
    LOCK((Component)Component.m_237113_((String)"Lock"), ComponentUtils.literals("Lock The Device")),
    UNLOCK((Component)Component.m_237113_((String)"Unlock"), ComponentUtils.literals("Unlock The Device")),
    FORCED((Component)Component.m_237113_((String)"Forced"), ComponentUtils.literals("Force Online Mode", "Divert others if key is used", "Will try force online every 0.5s")),
    ONLINE((Component)Component.m_237113_((String)"Online"), ComponentUtils.literals("Online Hold Key")),
    OFFLINE((Component)Component.m_237113_((String)"Offline"), ComponentUtils.literals("Offline Hold Key")),
    FLAP_OFFSET((Component)Component.m_237113_((String)"Offset"), ComponentUtils.literals("Angle Offset")),
    FLAP_LIFT((Component)Component.m_237113_((String)"Lift"), ComponentUtils.literals("Lift Ratio")),
    FLAP_DRAG((Component)Component.m_237113_((String)"Drag"), ComponentUtils.literals("Drag Ratio")),
    FLAP_BIAS((Component)Component.m_237113_((String)"Bias"), ComponentUtils.literals("Attack Angle Bias")),
    FLAP_WIDTH((Component)Component.m_237113_((String)"Width"), ComponentUtils.literals("Flap Width")),
    FLAP_DUMP((Component)Component.m_237113_((String)"Dump Material"), ComponentUtils.literals("Clear current camouflage material")),
    GATE_TYPES((Component)Component.m_237113_((String)"Type"), ComponentUtils.literals("Logic Gate Types")),
    FF_TYPES((Component)Component.m_237113_((String)"Type"), ComponentUtils.literals("Flip Flop Types")),
    FUNCTIONS_TYPES((Component)Component.m_237113_((String)"Type"), ComponentUtils.literals("Functions Types")),
    FUNCTIONS_GROUP((Component)Component.m_237113_((String)"Group"), ComponentUtils.literals("Functions Group")),
    LINK_INPUT((Component)Component.m_237113_((String)"Input"), ComponentUtils.literals("Input Port Value")),
    LINK_OUTPUT((Component)Component.m_237113_((String)"Output"), ComponentUtils.literals("Output Port Value")),
    SHIFTER_DELAY((Component)Component.m_237113_((String)"Delay"), ComponentUtils.literals("Shifter Delay")),
    SHIFTER_PARALLEL((Component)Component.m_237113_((String)"Parallel"), ComponentUtils.literals("Shifter Inputs Size")),
    ASYNC_COMPONENT((Component)Component.m_237113_((String)"Async"), ComponentUtils.literals("Has Explicit Clk Port")),
    FMA_COEFFICIENT((Component)Component.m_237113_((String)"Coefficients"), ComponentUtils.literals("Linear Adder Coefficients")),
    FMA_INC((Component)Component.m_237113_((String)"Add Input"), ComponentUtils.literals("Linear Adder Coefficients")),
    FMA_DEC((Component)Component.m_237113_((String)"Del Input"), ComponentUtils.literals("Linear Adder Coefficients")),
    STATUS((Component)Component.m_237113_((String)"Available Ports"), ComponentUtils.literals("Ports of this plant")),
    AVAILABLE_PORTS((Component)Component.m_237113_((String)"Available Ports"), ComponentUtils.literals("Name With Ports of this ship")),
    AVAILABLE_IN_PORTS((Component)Component.m_237113_((String)"Available In"), ComponentUtils.literals("Input Ports of this ship")),
    AVAILABLE_OUT_PORTS((Component)Component.m_237113_((String)"Available Out"), ComponentUtils.literals("Output Ports of this ship")),
    ADD_PORT_TO_BUS((Component)Component.m_237113_((String)"Add"), ComponentUtils.literals("Add This Port To Bus")),
    EXPOSED_PORTS((Component)Component.m_237113_((String)"Exposed Ports"), ComponentUtils.literals("The ports that can be connected")),
    RET_PORT_FROM_BUS((Component)Component.m_237113_((String)"Remove"), ComponentUtils.literals("Remove This Port From Bus")),
    SENSOR_SETTINGS((Component)Component.m_237113_((String)"Sensor Settings"), ComponentUtils.literals("Settings for the sensor")),
    SENSOR_TYPE((Component)Component.m_237113_((String)"Type"), ComponentUtils.literals("Which metric to measure")),
    SENSOR_LOCAL((Component)Component.m_237113_((String)"Local"), ComponentUtils.literals("Transform vector to local coordinate")),
    USE_DECIMAL((Component)Component.m_237113_((String)"Decimal"), ComponentUtils.literals("Use decimal Network to transmit wireless signal", "Enabling this will stop circuit from transmit or receive from", "regular create redstone network")),
    MASK_IN((Component)Component.m_237113_((String)"Negate Input"), ComponentUtils.literals("Negate Input Signal")),
    MASK_OUT((Component)Component.m_237113_((String)"Negate Output"), ComponentUtils.literals("Negate Output Signal")),
    PLACE_HOLDER((Component)Component.m_237113_((String)""), ComponentUtils.literals("")),
    AI_FLIGHT((Component)Component.m_237113_((String)"Actual Flight"), ComponentUtils.literals("Use Real Flight")),
    AI_WEAPON((Component)Component.m_237113_((String)"Actual Weapon"), ComponentUtils.literals("Use Real Weapon")),
    AI_DEAD((Component)Component.m_237113_((String)"Dead"), ComponentUtils.literals("Is Discarded")),
    AI_YAW((Component)Component.m_237113_((String)"Yaw"), ComponentUtils.literals("Yaw Omega")),
    AI_VEL((Component)Component.m_237113_((String)"Vel"), ComponentUtils.literals("Cruise Velocity")),
    AI_RAD((Component)Component.m_237113_((String)"Radius"), ComponentUtils.literals("Cruise Radius")),
    AI_E_RAD((Component)Component.m_237113_((String)"Ex-Radius"), ComponentUtils.literals("Cruise Radius")),
    AI_P_DRIVE((Component)Component.m_237113_((String)"PDrive"), ComponentUtils.literals("Proportional Drive Coefficient")),
    AI_I_DRIVE((Component)Component.m_237113_((String)"IDrive"), ComponentUtils.literals("Integral Drive Coefficient")),
    AI_TURN_RESIST((Component)Component.m_237113_((String)"TurnResist"), ComponentUtils.literals("Turn Resistance Coefficient")),
    AI_FIRE_RATE((Component)Component.m_237113_((String)"fire_rate"), ComponentUtils.literals("fire rate")),
    AI_DEATH_RATIO((Component)Component.m_237113_((String)"Ratio"), ComponentUtils.literals("Discard When Achieve Mass Percentage")),
    AI_PROJ_VEL((Component)Component.m_237113_((String)"Vel"), ComponentUtils.literals("Projectile Velocity m/t")),
    AI_DB_ARROW((Component)Component.m_237113_((String)"shoot_arrow"), ComponentUtils.literals("no damage")),
    AI_TOL((Component)Component.m_237113_((String)"Tol"), ComponentUtils.literals("Shoot Angle Tolerance")),
    AI_SPREAD((Component)Component.m_237113_((String)"Spread"), ComponentUtils.literals("Spread")),
    AI_TAR((Component)Component.m_237113_((String)"Target"), ComponentUtils.literals("Track A Spinalyzer With Peripheral Interface Named By This Setting")),
    AI_TWI((Component)Component.m_237113_((String)"Twist"), ComponentUtils.literals("Roll Omega")),
    AI_STRIKE_D((Component)Component.m_237113_((String)"StrikeD"), ComponentUtils.literals("Strike Distance")),
    AI_STRIKE_H((Component)Component.m_237113_((String)"StrikeH"), ComponentUtils.literals("Strike End Height")),
    AI_ENTER_MIN((Component)Component.m_237113_((String)"EnterMin"), ComponentUtils.literals("Enter Min Pitch")),
    AI_ENTER_MAX((Component)Component.m_237113_((String)"EnterMax"), ComponentUtils.literals("Enter Max Pitch")),
    AI_P_COMMON((Component)Component.m_237113_((String)"P"), ComponentUtils.literals("")),
    AI_P_YAW((Component)Component.m_237113_((String)"PYaw"), ComponentUtils.literals("")),
    AI_P_PITCH((Component)Component.m_237113_((String)"PPitch"), ComponentUtils.literals("")),
    AI_P_AG_ROLL((Component)Component.m_237113_((String)"PAGRoll"), ComponentUtils.literals("")),
    AI_P_LV_ROLL((Component)Component.m_237113_((String)"PLVRoll"), ComponentUtils.literals("")),
    AI_DEPLOY_ROT((Component)Component.m_237113_((String)"Rot"), ComponentUtils.literals("")),
    AI_DEPLOY_POS((Component)Component.m_237113_((String)"Pos"), ComponentUtils.literals("")),
    AI_LOCAL((Component)Component.m_237113_((String)"Local"), ComponentUtils.literals("")),
    AI_INHERIT((Component)Component.m_237113_((String)"Inherit"), ComponentUtils.literals("Inherit Base Velocity And Angular Velocity")),
    AI_DEPLOY((Component)Component.m_237113_((String)"Deploy"), ComponentUtils.literals("Deploy This AI")),
    AI_DISTANCE((Component)Component.m_237113_((String)"Distance"), ComponentUtils.literals("Projectile Spawn Distance")),
    AI_SCHEME_NAME((Component)Component.m_237113_((String)"Name"), ComponentUtils.literals("Schematic Name")),
    AI_SCHEME_NAMESPACE((Component)Component.m_237113_((String)"Namespace"), ComponentUtils.literals("Schematic Namespace")),
    AI_SCHEME_NAMESPACE2((Component)Component.m_237113_((String)"Space"), ComponentUtils.literals("Schematic Namespace")),
    AI_EXPORT_SCHEME((Component)Component.m_237113_((String)"Export"), ComponentUtils.literals("Export Schematic To ", ".minecraft/ai_schematics")),
    AI_DEPLOY_SCHEME((Component)Component.m_237113_((String)"Deploy"), ComponentUtils.literals("Deploy Schematic Here"));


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

    @Override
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

