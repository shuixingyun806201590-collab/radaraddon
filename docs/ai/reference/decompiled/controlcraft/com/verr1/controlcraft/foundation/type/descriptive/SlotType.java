/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public enum SlotType implements Descriptive<SlotType>
{
    NONE(false),
    P(false, (Component)Component.m_237113_((String)"P"), ComponentUtils.literals("Proportional Ratio", "A High Value Will:", " . +Response", " . +Oscillation", "Suggestions:", " . Always Positive", " . For Position: 24", " . For Speed: 10")),
    I(false, (Component)Component.m_237113_((String)"I"), ComponentUtils.literals("Integral Ratio", "A High Value Will:", " . -Steady-State Error", " . +Oscillation", " . +Dumb For Changes", "Suggestions:", " . 0 For Most Cases")),
    D(false, (Component)Component.m_237113_((String)"D"), ComponentUtils.literals("Derivative Ratio", "A Moderate Value Will:", " . -Response", " . -Oscillation", " . +Smoothness", "Suggestions:", " . High Value Causes Oscillation", " . For Position: <20", " . For Velocity: 0")),
    FORCED_TARGET(false, (Component)Component.m_237113_((String)"Target"), ComponentUtils.literals("Target Value For Control", "Absolute")),
    FORCED_TARGET$1(false),
    COMPLIANCE(false),
    TARGET(false, (Component)Component.m_237113_((String)"Target"), ComponentUtils.literals("Target Value For Control")),
    TARGET$1(false),
    TARGET$2(false),
    RADIAN(false, (Component)Component.m_237113_((String)"Radian"), ComponentUtils.literals("Angle in rad")),
    DEGREE(false, (Component)Component.m_237113_((String)"Degree"), ComponentUtils.literals("Angle in \u00b0")),
    PLACE_HOLDER$1(false),
    PLACE_HOLDER$2(false),
    PLACE_HOLDER$3(false),
    PLACE_HOLDER$4(false),
    PLACE_HOLDER$5(false),
    HORIZONTAL_TILT(false, (Component)Component.m_237113_((String)"Horizontal"), ComponentUtils.literals("in rad", "See Rudder Changes For Direction")),
    VERTICAL_TILT(false, (Component)Component.m_237113_((String)"Vertical"), ComponentUtils.literals("in rad", "See Rudder Changes For Direction")),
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
    RATIO(false, (Component)Component.m_237113_((String)"Ratio"), ComponentUtils.literals("Ratio Of Create Speed Modifier")),
    RATIO$1(false),
    IS_ASSEMBLED(true, (Component)Component.m_237113_((String)"Is Assembled"), ComponentUtils.literals("If The Bearing Is Assembled")),
    IS_LOCKED(true, (Component)Component.m_237113_((String)"Is Locked"), ComponentUtils.literals("If The Device Is Locked By Constraint")),
    IS_LOCKED$1(true),
    OFFSET(false, (Component)Component.m_237113_((String)"Offset"), ComponentUtils.literals("Ship Offset For Next Assembly")),
    ANCHOR_OFFSET(false, (Component)Component.m_237113_((String)"Offset"), ComponentUtils.literals("Anchor Offset Distance", "Only Works For Non-Static One")),
    IS_RUNNING(true, (Component)Component.m_237113_((String)"Is Running"), ComponentUtils.literals("If Spatial Is Active")),
    IS_STATIC(true, (Component)Component.m_237113_((String)"Is Static"), ComponentUtils.literals("If Spatial Is Static:", " . Be Target For Non-Static Spatial", " . No Control Over Ship", "If Spatial Is Non-Static:", " . Looks For Static Spatial", " . Controls Ship If Found")),
    IS_SENSOR(false, (Component)Component.m_237113_((String)"Is Sensor"), ComponentUtils.literals("If Camera Is a distance Sensor:", " . Outputs Redstone By Distance")),
    CAST_RAY(true, (Component)Component.m_237113_((String)"Cast Ray"), ComponentUtils.literals("Whether Cast A Ray Of View")),
    CLIP_SHIP(true, (Component)Component.m_237113_((String)"Ship Outline"), ComponentUtils.literals("Whether Cast A Ray Of View")),
    CLIP_ENTITY(true, (Component)Component.m_237113_((String)"Entity Outline"), ComponentUtils.literals("Whether Cast A Ray Of View")),
    STRENGTH(false),
    AIR_RESISTANCE(false, (Component)Component.m_237113_((String)"Air Resist"), ComponentUtils.literals("Air Resistance", " . applied at com", " . Suggest < 0.5", " . Unstable If Too Big")),
    EXTRA_GRAVITY(false, (Component)Component.m_237113_((String)"Extra G"), ComponentUtils.literals("Extra Gravity", " . applied at com", " . -10 to eliminate gravity")),
    ROTATIONAL_RESISTANCE(false, (Component)Component.m_237113_((String)"Rot Damp"), ComponentUtils.literals("Rotational Resistance", " . Suggest < 0.1")),
    PROTOCOL(false, (Component)Component.m_237113_((String)"protocol"), ComponentUtils.literals("protocol Of Channel", " . Number Only")),
    NAME(false, (Component)Component.m_237113_((String)"Name"), ComponentUtils.literals("Name Of Device", " . Unique Under Same Channel", " . Not\"null\" ", " . Not\"\"", " . \"null\" if unregistered")),
    TYPE(false, (Component)Component.m_237113_((String)"Type"), ComponentUtils.literals("Peripheral Type")),
    INPUT(false, (Component)Component.m_237113_((String)"Input"), ComponentUtils.literals("Port input in circuit")),
    OUTPUT(true, (Component)Component.m_237113_((String)"Output"), ComponentUtils.literals("Port output from circuit", "Will convert to redstone signal to bound face", "redstone = (output - min) / (max - min) * 15")),
    VALUE(false),
    MODE_ANGULAR(false),
    MODE_POSITION(false),
    MODE_SPEED(false),
    MODE_CHEAT(false),
    THRUST_RATIO(false),
    TORQUE_RATIO(false),
    TILT(false, (Component)Component.m_237113_((String)"Tilt"), ComponentUtils.literals("Second Rotation Angle")),
    LEGACY(true, (Component)Component.m_237113_((String)"Legacy"), ComponentUtils.literals("Legacy Aerodynamics"));

    private boolean isBoolean = false;

    private SlotType(boolean isBoolean, Component name, List<Component> descriptions) {
        this.isBoolean = isBoolean;
        LangUtils.registerDefaultName(SlotType.class, this, name);
        LangUtils.registerDefaultDescription(SlotType.class, this, descriptions);
    }

    private SlotType(boolean isBoolean) {
        this.isBoolean = isBoolean;
        LangUtils.registerDefaultName(SlotType.class, this, (Component)Component.m_237113_((String)this.name()));
        LangUtils.registerDefaultDescription(SlotType.class, this, List.of());
    }

    public boolean isBoolean() {
        return this.isBoolean;
    }

    @Override
    @NotNull
    public Component asComponent() {
        if (this.series() == 0) {
            return this.toMain().callComponentLikeSuper();
        }
        return this.toMain().callComponentLikeSuper();
    }

    @Override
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
            return SlotType.valueOf(main_key[0]);
        }
        catch (Exception e) {
            return this;
        }
    }

    private int series() {
        try {
            String[] main_key = this.name().split("\\$");
            return Integer.parseInt(main_key[1]);
        }
        catch (Exception e) {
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
        LangUtils.registerDefaultDescription(SlotType.class, ComponentUtils.literals("A field can be bound with multiple face input", "In order to apply different Min-Max"));
    }
}

