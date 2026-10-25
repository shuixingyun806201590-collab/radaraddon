package com.verr1.controlcraft.registry;

import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.data.ModelGen;
import com.simibubi.create.foundation.data.SharedProperties;
import com.simibubi.create.foundation.data.TagGen;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.anchor.AnchorBlock;
import com.verr1.controlcraft.content.blocks.camera.CameraBlock;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlock;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlock;
import com.verr1.controlcraft.content.blocks.flap.FlapBearingBlock;
import com.verr1.controlcraft.content.blocks.jet.JetBlock;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlock;
import com.verr1.controlcraft.content.blocks.joints.FreeJointBlock;
import com.verr1.controlcraft.content.blocks.joints.PivotJointBlock;
import com.verr1.controlcraft.content.blocks.joints.RevoluteJointBlock;
import com.verr1.controlcraft.content.blocks.kinetic.proxy.KineticProxyBlock;
import com.verr1.controlcraft.content.blocks.kinetic.resistor.KineticResistorBlock;
import com.verr1.controlcraft.content.blocks.loader.ChunkLoaderBlock;
import com.verr1.controlcraft.content.blocks.motor.DynamicJointMotorBlock;
import com.verr1.controlcraft.content.blocks.motor.DynamicRevoluteMotorBlock;
import com.verr1.controlcraft.content.blocks.motor.KinematicJointMotorBlock;
import com.verr1.controlcraft.content.blocks.motor.KinematicRevoluteMotorBlock;
import com.verr1.controlcraft.content.blocks.propeller.PropellerBlock;
import com.verr1.controlcraft.content.blocks.propeller.PropellerControllerBlock;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlock;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlock;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlock;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlock;
import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlock;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlock;
import com.verr1.controlcraft.content.blocks.transmitter.PeripheralProxyBlock;
import com.verr1.controlcraft.content.items.KinematicDeviceBlockItem;
import com.verr1.controlcraft.content.links.computer.ComputerBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.material.MapColor;

public class ControlCraftBlocks {
   public static final int EXPLOSIVE_RESISTANCE = 64;
   public static final BlockEntry<ChunkLoaderBlock> CHUNK_LOADER = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("chunk_loader", ChunkLoaderBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AnchorBlock> ANCHOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("anchor", AnchorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .item()
         .properties(p -> p.m_41497_(Rarity.EPIC))
         .transform(ModelGen.customItemModel()))
      .lang("Gravitational Anchor")
      .register();
   public static final BlockEntry<ControlChairBlock> CONTROL_CHAIR = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("control_chair", ControlChairBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283818_))
            .blockstate(BlockStateGen.horizontalBlockProvider(true))
            .transform(TagGen.axeOrPickaxe()))
         .item()
         .properties(p -> p.m_41497_(Rarity.EPIC))
         .transform(ModelGen.customItemModel()))
      .lang("Control Chair")
      .register();
   public static final BlockEntry<DynamicRevoluteMotorBlock> SERVO_MOTOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block(DynamicRevoluteMotorBlock.ID, DynamicRevoluteMotorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .properties(p -> p.m_41497_(Rarity.RARE))
         .transform(ModelGen.customItemModel()))
      .lang("Dynamic Servo Motor")
      .register();
   public static final BlockEntry<DynamicJointMotorBlock> JOINT_MOTOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("joint", DynamicJointMotorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalAxisBlockProvider())
         .item()
         .properties(p -> p.m_41497_(Rarity.RARE))
         .transform(ModelGen.customItemModel()))
      .lang("Dynamic Joint Motor")
      .register();
   public static final BlockEntry<DynamicSliderBlock> SLIDER_CONTROLLER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block(DynamicSliderBlock.ID, DynamicSliderBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .properties(p -> p.m_41497_(Rarity.RARE))
         .transform(ModelGen.customItemModel()))
      .lang("Dynamic Physical Piston")
      .register();
   public static final BlockEntry<RevoluteJointBlock> REVOLUTE_JOINT_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("revolute_joint", RevoluteJointBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(RevoluteJointBlock.RevoluteJointDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Revolute Hinge")
      .register();
   public static final BlockEntry<FreeJointBlock> SPHERE_HINGE_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("sphere_hinge", FreeJointBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FreeJointBlock.DirectionalAdjustableHingeDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Spherical Hinge")
      .register();
   public static final BlockEntry<PivotJointBlock> PIVOT_JOINT_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("pivot", PivotJointBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FreeJointBlock.DirectionalAdjustableHingeDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Pivot Hinge")
      .register();
   public static final BlockEntry<TerminalBlock> TERMINAL_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("terminal", TerminalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Wireless Redstone Terminal")
      .register();
   public static final BlockEntry<PeripheralProxyBlock> TRANSMITTER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("transmitter", PeripheralProxyBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Peripheral Proxy")
      .register();
   public static final BlockEntry<PeripheralInterfaceBlock> RECEIVER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("receiver", PeripheralInterfaceBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Peripheral Interface")
      .register();
   public static final BlockEntry<SpatialAnchorBlock> SPATIAL_ANCHOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("spatial_anchor", SpatialAnchorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(SpatialAnchorBlock.SpatialAnchorDataGenerator.generate())
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .item()
         .properties(p -> p.m_41497_(Rarity.EPIC))
         .transform(ModelGen.customItemModel()))
      .lang("Spatial Anchor")
      .register();
   public static final BlockEntry<JetBlock> JET_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("jet", JetBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Jet Engine")
      .register();
   public static final BlockEntry<JetRudderBlock> JET_RUDDER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("jet_rudder", JetRudderBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Jet Rudder")
      .register();
   public static final BlockEntry<PropellerControllerBlock> PROPELLER_CONTROLLER = ((BlockBuilder)((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
               .block("propeller_controller", PropellerControllerBlock::new)
               .initialProperties(SharedProperties::stone)
               .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
               .properties(p -> p.m_155956_(64.0F))
               .transform(TagGen.pickaxeOnly()))
            .transform(TagGen.axeOrPickaxe()))
         .lang("Propeller Controller")
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<PropellerBlock> PROPELLER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("propeller", PropellerBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<SpinalyzerBlock> SPINALYZER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("spinalyzer", SpinalyzerBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<FlapBearingBlock> WING_CONTROLLER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("wing_controller", FlapBearingBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Flap Bearing")
      .register();
   public static final BlockEntry<KinematicRevoluteMotorBlock> CONSTRAINT_SERVO_MOTOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("constraint_revolute", KinematicRevoluteMotorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item(KinematicDeviceBlockItem::new)
         .properties(p -> p.m_41497_(Rarity.create("legendary", style -> style.m_131157_(ChatFormatting.RED).m_131136_(true))))
         .transform(ModelGen.customItemModel()))
      .lang("Kinematic Servo Motor")
      .register();
   public static final BlockEntry<KinematicJointMotorBlock> CONSTRAINT_JOINT_MOTOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("constraint_joint", KinematicJointMotorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalAxisBlockProvider())
         .item(KinematicDeviceBlockItem::new)
         .properties(p -> p.m_41497_(Rarity.create("legendary", style -> style.m_131157_(ChatFormatting.RED).m_131136_(true))))
         .transform(ModelGen.customItemModel()))
      .lang("Kinematic Joint Motor")
      .register();
   public static final BlockEntry<KinematicSliderBlock> CONSTRAINT_SLIDER_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block(KinematicSliderBlock.ID, KinematicSliderBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item(KinematicDeviceBlockItem::new)
         .properties(p -> p.m_41497_(Rarity.create("legendary", style -> style.m_131157_(ChatFormatting.RED).m_131136_(true))))
         .transform(ModelGen.customItemModel()))
      .lang("Kinematic Physical Piston")
      .register();
   public static final BlockEntry<CameraBlock> CAMERA_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("camera", CameraBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .properties(p -> p.m_41497_(Rarity.RARE))
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<KineticProxyBlock> KINETIC_PROXY_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("kinetic_proxy", KineticProxyBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<KineticResistorBlock> KINETIC_RESISTOR_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("kinetic_resistor", KineticResistorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<CompactFlapBlock> COMPACT_FLAP_BLOCK = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("compact_flap", CompactFlapBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(CompactFlapBlock.CompactFlapDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<ComputerBlock> COMPUTER = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("computer", ComputerBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_155956_(64.0F))
            .transform(TagGen.pickaxeOnly()))
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();

   public static void register() {
   }

   static {
      ControlCraft.REGISTRATE.setCreativeTab(ControlCraftCreativeTabs.MAIN);
   }
}
