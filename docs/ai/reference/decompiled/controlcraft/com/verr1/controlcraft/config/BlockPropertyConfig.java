/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraftforge.common.ForgeConfigSpec
 *  net.minecraftforge.common.ForgeConfigSpec$BooleanValue
 *  net.minecraftforge.common.ForgeConfigSpec$Builder
 *  net.minecraftforge.common.ForgeConfigSpec$IntValue
 *  net.minecraftforge.eventbus.api.SubscribeEvent
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber
 *  net.minecraftforge.fml.common.Mod$EventBusSubscriber$Bus
 *  net.minecraftforge.fml.event.config.ModConfigEvent
 */
package com.verr1.controlcraft.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

@Mod.EventBusSubscriber(modid="vscontrolcraft", bus=Mod.EventBusSubscriber.Bus.MOD)
public class BlockPropertyConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.BooleanValue CC_OVERCLOCKING = BUILDER.comment(new String[]{"------------------------------------", "  Warning: Experimental", "------------------------------------", "  By Default, ComputerCraft Is Running at Game Thread. ", "  When Enable This Settings, ComputerCraft Will Run at Another Thread Which Is Synced By VS Physics Thread. ", "  This Feature Is Currently **Experimental**, It Might Cause Unknown Concurrent Issues"}).define("Enable Physics Thread Synced ComputerCraft", false);
    private static final ForgeConfigSpec.BooleanValue TWEAKED_CONTROLLER_256 = BUILDER.comment(new String[]{"------------------------------------", "  Warning: Experimental", "------------------------------------", "  By Default, Tweaked Controller Transmit 15 Levels of Redstone Signal. ", "  When Enable This Settings, Tweaked Controller Will Transmit It's Decimal Part in Control Craft ", "  Copied Redstone Network, And Redstone Terminal Will Be Able To Read 256 Levels of The Axis Input", "  However, Lectern Tweaked Controller Will Not Be Able To Read Axis From CC Peripheral", "  Fix This By Calling setFullPrecision(true) Of The Lectern Peripheral Method"}).define("Enable Double Precision Tweaked Controller", false);
    private static final ForgeConfigSpec.BooleanValue PHYSICS_THREAD_CIMULINK = BUILDER.comment(new String[]{"  Propagate Cimulink Bus Update To Physics Thread, May Reduce Latency When Using Cimulink In Physics Related Logic", "  Some Time-Related Logic May Be Affected, Such As Delays (Which Are Based On Game Tick)", "  This Is Stable, After Heavily Tested"}).define("Physics Thread Cimulink", true);
    private static final ForgeConfigSpec.IntValue MAX_DISTANCE_SPATIAL_CAN_LINK = BUILDER.comment("  Defines How Long Can Running-Dynamic Spatial Can Find A Running-Static One As It's Target").defineInRange("Max Distance Spatial Can Link", 256, 1, 1024);
    private static final ForgeConfigSpec.IntValue CHUNK_LOADER_RADIUS = BUILDER.comment("  Defines The Square Radius Of Chunk Loader Loading Spec").defineInRange("Chunk Loader Radius", 2, 1, 64);
    private static final ForgeConfigSpec.BooleanValue NO_NEGATIVE_PID_INPUT = BUILDER.comment(new String[]{"  Negative Input Usually Cause Positive Feedback And Make Things Goes Crazy", "  When Enabled, The PID Controller Will Reverse Negative Input"}).define("No Negative PID Input", true);
    private static final ForgeConfigSpec.IntValue PHYSICS_MAX_SLIDE_DISTANCE = BUILDER.comment(new String[]{"  Defines How Far The Slide Constraint Can Slide", "  A Farther Distance Is Unstable In Some Cases"}).defineInRange("Physics Piston Max Slide Distance", 32, 0, 1024);
    private static final ForgeConfigSpec.IntValue PROPELLER_MAX_THRUST = BUILDER.comment("  Defines The Maximum Force A Single Propeller Can Apply").defineInRange("Propeller Max Force", 300000, 0, Integer.MAX_VALUE);
    private static final ForgeConfigSpec.IntValue PROPELLER_MAX_TORQUE = BUILDER.comment("  Defines The Maximum Torque A Single Propeller Can Apply").defineInRange("Propeller Max Torque", 3000000, 0, Integer.MAX_VALUE);
    private static final ForgeConfigSpec.IntValue JET_MAX_THRUST = BUILDER.comment("  Defines The Maximum Force A Single Jet Engine Can Apply").defineInRange("Jet Max Force", 300000, 0, Integer.MAX_VALUE);
    private static final ForgeConfigSpec.BooleanValue CAN_JET_THRUST_BACK = BUILDER.comment("  Can Jet Engine Thrust Backwards (Thrust < 0), Very Useful For Prototype Design").define("Can Jet Thrust Back", true);
    private static final ForgeConfigSpec.BooleanValue ALWAYS_ADD_CAMERA_CHUNK = BUILDER.comment("  Always Add Client Chunk Packet From Server, This May Avoid Client Chunk Hollowing Issue").define("Always Add Client Chunk", false);
    private static final ForgeConfigSpec.BooleanValue ALWAYS_RENDER_WIRE = BUILDER.comment("  Always Render Cimulink Wire, Turn Off If You Think It's Ugly").define("Always Render Cimulink Wire", true);
    private static final ForgeConfigSpec.BooleanValue ALWAYS_REQUEST_PORT_INFO = BUILDER.comment("  Always Request Cimulink Port Information, May Cause Network Burden, But Important for Debugging").define("Always Request Cimulink Port Information", true);
    private static final ForgeConfigSpec.BooleanValue CAMERA_SENSOR_ENABLED = BUILDER.comment("  Enable distance sensor functionality for Camera Block").define("Camera Sensor Enabled", true);
    private static final ForgeConfigSpec.IntValue CAMERA_SENSOR_TICK_RATE = BUILDER.comment("  Tick interval (in game ticks) for updating camera distance sensor").defineInRange("Camera Sensor Tick Rate", 5, 1, 20);
    private static final ForgeConfigSpec.BooleanValue CAMERA_BROADCAST_ANGLE = BUILDER.comment("  Broadcast camera angle changes to all players (may cause network load)").define("Camera Broadcast Angle", true);
    private static final ForgeConfigSpec.BooleanValue CAMERA_CLIENT_EFFECTS = BUILDER.comment("  Show ray and outline effects on client when camera is linked (performance heavy)").define("Camera Client Effects", false);
    public static final ForgeConfigSpec SPEC = BUILDER.build();
    public static boolean _CC_OVERCLOCKING;
    public static boolean _TWEAKED_CONTROLLER_256;
    public static boolean _NO_NEGATIVE_PID_INPUT;
    public static int _CHUNK_LOADER_RADIUS;
    public static int _MAX_DISTANCE_SPATIAL_CAN_LINK;
    public static int _PHYSICS_MAX_SLIDE_DISTANCE;
    public static int _PROPELLER_MAX_THRUST;
    public static int _PROPELLER_MAX_TORQUE;
    public static int _JET_MAX_THRUST;
    public static boolean _ALWAYS_ADD_CAMERA_CHUNK;
    public static boolean _CAN_JET_THRUST_BACK;
    public static boolean _ALWAYS_RENDER_WIRE;
    public static boolean _PHYSICS_THREAD_CIMULINK;
    public static boolean _ALWAYS_REQUEST_PORT_INFO;
    public static boolean _CAMERA_TRACK_CHUNKS;
    public static boolean _CAMERA_SENSOR_ENABLED;
    public static int _CAMERA_SENSOR_TICK_RATE;
    public static boolean _CAMERA_BROADCAST_ANGLE;
    public static boolean _CAMERA_CLIENT_EFFECTS;

    @SubscribeEvent
    static void onLoad(ModConfigEvent event) {
        _CC_OVERCLOCKING = (Boolean)CC_OVERCLOCKING.get();
        _TWEAKED_CONTROLLER_256 = (Boolean)TWEAKED_CONTROLLER_256.get();
        _NO_NEGATIVE_PID_INPUT = (Boolean)NO_NEGATIVE_PID_INPUT.get();
        _CHUNK_LOADER_RADIUS = (Integer)CHUNK_LOADER_RADIUS.get();
        _PHYSICS_MAX_SLIDE_DISTANCE = (Integer)PHYSICS_MAX_SLIDE_DISTANCE.get();
        _MAX_DISTANCE_SPATIAL_CAN_LINK = (Integer)MAX_DISTANCE_SPATIAL_CAN_LINK.get();
        _PROPELLER_MAX_THRUST = (Integer)PROPELLER_MAX_THRUST.get();
        _PROPELLER_MAX_TORQUE = (Integer)PROPELLER_MAX_TORQUE.get();
        _JET_MAX_THRUST = (Integer)JET_MAX_THRUST.get();
        _CAN_JET_THRUST_BACK = (Boolean)CAN_JET_THRUST_BACK.get();
        _ALWAYS_ADD_CAMERA_CHUNK = (Boolean)ALWAYS_ADD_CAMERA_CHUNK.get();
        _ALWAYS_RENDER_WIRE = (Boolean)ALWAYS_RENDER_WIRE.get();
        _PHYSICS_THREAD_CIMULINK = (Boolean)PHYSICS_THREAD_CIMULINK.get();
        _ALWAYS_REQUEST_PORT_INFO = (Boolean)ALWAYS_REQUEST_PORT_INFO.get();
        _CAMERA_SENSOR_ENABLED = (Boolean)CAMERA_SENSOR_ENABLED.get();
        _CAMERA_SENSOR_TICK_RATE = (Integer)CAMERA_SENSOR_TICK_RATE.get();
        _CAMERA_BROADCAST_ANGLE = (Boolean)CAMERA_BROADCAST_ANGLE.get();
        _CAMERA_CLIENT_EFFECTS = (Boolean)CAMERA_CLIENT_EFFECTS.get();
    }

    static {
        _CAMERA_TRACK_CHUNKS = true;
    }
}

