package com.verr1.controlcraft.registry;

import com.simibubi.create.content.kinetics.base.ShaftInstance;
import com.simibubi.create.content.kinetics.base.ShaftRenderer;
import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.anchor.AnchorBlockEntity;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlockEntity;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
import com.verr1.controlcraft.content.blocks.flap.FlapBearingBlockEntity;
import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity;
import com.verr1.controlcraft.content.blocks.joints.FreeJointBlockEntity;
import com.verr1.controlcraft.content.blocks.joints.PivotJointBlockEntity;
import com.verr1.controlcraft.content.blocks.joints.RevoluteJointBlockEntity;
import com.verr1.controlcraft.content.blocks.kinetic.proxy.KineticProxyBlockEntity;
import com.verr1.controlcraft.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import com.verr1.controlcraft.content.blocks.loader.ChunkLoaderBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.DynamicJointMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.DynamicRevoluteMotorBlock;
import com.verr1.controlcraft.content.blocks.motor.DynamicRevoluteMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.KinematicJointMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.KinematicRevoluteMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.propeller.PropellerBlockEntity;
import com.verr1.controlcraft.content.blocks.propeller.PropellerControllerBlockEntity;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlock;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlock;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlockEntity;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlockEntity;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.content.blocks.transmitter.PeripheralProxyBlockEntity;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.render.CameraRenderer;
import com.verr1.controlcraft.render.CompactFlapRenderer;
import com.verr1.controlcraft.render.ComputerBlockEntityRenderer;
import com.verr1.controlcraft.render.ControlChairRenderer;
import com.verr1.controlcraft.render.DynamicRevoluteMotorRenderer;
import com.verr1.controlcraft.render.DynamicSliderRenderer;
import com.verr1.controlcraft.render.FlapBearingRenderer;
import com.verr1.controlcraft.render.JetRudderRenderer;
import com.verr1.controlcraft.render.KinematicRevoluteMotorRenderer;
import com.verr1.controlcraft.render.KinematicSliderRenderer;
import com.verr1.controlcraft.render.PropellerRenderer;
import com.verr1.controlcraft.render.SpatialAnchorRenderer;
import com.verr1.controlcraft.render.SpinalyzerRenderer;

public class ControlCraftBlockEntities {
   public static final BlockEntityEntry<ChunkLoaderBlockEntity> CHUNK_LOADER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("chunk_loader", ChunkLoaderBlockEntity::new)
      .validBlock(ControlCraftBlocks.CHUNK_LOADER)
      .register();
   public static final BlockEntityEntry<AnchorBlockEntity> ANCHOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("anchor", AnchorBlockEntity::new)
      .validBlock(ControlCraftBlocks.ANCHOR_BLOCK)
      .register();
   public static final BlockEntityEntry<ControlChairBlockEntity> CONTROL_CHAIR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("control_chair", ControlChairBlockEntity::new)
      .validBlock(ControlCraftBlocks.CONTROL_CHAIR)
      .renderer(() -> ControlChairRenderer::new)
      .register();
   public static final BlockEntityEntry<DynamicRevoluteMotorBlockEntity> SERVO_MOTOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity(DynamicRevoluteMotorBlock.ID, DynamicRevoluteMotorBlockEntity::new)
      .validBlock(ControlCraftBlocks.SERVO_MOTOR_BLOCK)
      .renderer(() -> DynamicRevoluteMotorRenderer::new)
      .register();
   public static final BlockEntityEntry<DynamicJointMotorBlockEntity> JOINT_MOTOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("joint", DynamicJointMotorBlockEntity::new)
      .validBlock(ControlCraftBlocks.JOINT_MOTOR_BLOCK)
      .register();
   public static final BlockEntityEntry<DynamicSliderBlockEntity> SLIDER_CONTROLLER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity(DynamicSliderBlock.ID, DynamicSliderBlockEntity::new)
      .validBlock(ControlCraftBlocks.SLIDER_CONTROLLER_BLOCK)
      .renderer(() -> DynamicSliderRenderer::new)
      .register();
   public static final BlockEntityEntry<RevoluteJointBlockEntity> REVOLUTE_JOINT_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("revolute_joint", RevoluteJointBlockEntity::new)
      .validBlock(ControlCraftBlocks.REVOLUTE_JOINT_BLOCK)
      .register();
   public static final BlockEntityEntry<FreeJointBlockEntity> SPHERE_HINGE_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("sphere_hinge", FreeJointBlockEntity::new)
      .validBlock(ControlCraftBlocks.SPHERE_HINGE_BLOCK)
      .register();
   public static final BlockEntityEntry<PivotJointBlockEntity> PIVOT_JOINT_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("pivot", PivotJointBlockEntity::new)
      .validBlock(ControlCraftBlocks.PIVOT_JOINT_BLOCK)
      .register();
   public static final BlockEntityEntry<TerminalBlockEntity> TERMINAL_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("terminal", TerminalBlockEntity::new)
      .validBlock(ControlCraftBlocks.TERMINAL_BLOCK)
      .register();
   public static final BlockEntityEntry<PeripheralProxyBlockEntity> TRANSMITTER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("transmitter", PeripheralProxyBlockEntity::new)
      .validBlock(ControlCraftBlocks.TRANSMITTER_BLOCK)
      .register();
   public static final BlockEntityEntry<PeripheralInterfaceBlockEntity> RECEIVER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("receiver", PeripheralInterfaceBlockEntity::new)
      .validBlock(ControlCraftBlocks.RECEIVER_BLOCK)
      .register();
   public static final BlockEntityEntry<SpatialAnchorBlockEntity> SPATIAL_ANCHOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("spatial_anchor", SpatialAnchorBlockEntity::new)
      .validBlock(ControlCraftBlocks.SPATIAL_ANCHOR_BLOCK)
      .renderer(() -> SpatialAnchorRenderer::new)
      .register();
   public static final BlockEntityEntry<JetBlockEntity> JET_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("jet", JetBlockEntity::new)
      .validBlock(ControlCraftBlocks.JET_BLOCK)
      .register();
   public static final BlockEntityEntry<JetRudderBlockEntity> JET_RUDDER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("jet_rudder", JetRudderBlockEntity::new)
      .validBlock(ControlCraftBlocks.JET_RUDDER_BLOCK)
      .renderer(() -> JetRudderRenderer::new)
      .register();
   public static final BlockEntityEntry<PropellerControllerBlockEntity> PROPELLER_CONTROLLER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("propeller_controller", PropellerControllerBlockEntity::new)
      .validBlock(ControlCraftBlocks.PROPELLER_CONTROLLER)
      .register();
   public static final BlockEntityEntry<PropellerBlockEntity> PROPELLER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("propeller", PropellerBlockEntity::new)
      .validBlock(ControlCraftBlocks.PROPELLER_BLOCK)
      .renderer(() -> PropellerRenderer::new)
      .register();
   public static final BlockEntityEntry<SpinalyzerBlockEntity> SPINALYZER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("spinalyzer", SpinalyzerBlockEntity::new)
      .validBlock(ControlCraftBlocks.SPINALYZER_BLOCK)
      .renderer(() -> SpinalyzerRenderer::new)
      .register();
   public static final BlockEntityEntry<FlapBearingBlockEntity> WING_CONTROLLER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("wing_controller", FlapBearingBlockEntity::new)
      .validBlock(ControlCraftBlocks.WING_CONTROLLER_BLOCK)
      .renderer(() -> FlapBearingRenderer::new)
      .register();
   public static final BlockEntityEntry<KinematicRevoluteMotorBlockEntity> CONSTRAINT_SERVO_MOTOR_BLOCK = ControlCraft.REGISTRATE
      .blockEntity("constraint_revolute", KinematicRevoluteMotorBlockEntity::new)
      .validBlock(ControlCraftBlocks.CONSTRAINT_SERVO_MOTOR_BLOCK)
      .renderer(() -> KinematicRevoluteMotorRenderer::new)
      .register();
   public static final BlockEntityEntry<KinematicJointMotorBlockEntity> CONSTRAINT_JOINT_MOTOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("constraint_joint", KinematicJointMotorBlockEntity::new)
      .validBlock(ControlCraftBlocks.CONSTRAINT_JOINT_MOTOR_BLOCK)
      .register();
   public static final BlockEntityEntry<KinematicSliderBlockEntity> CONSTRAINT_SLIDER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity(KinematicSliderBlock.ID, KinematicSliderBlockEntity::new)
      .validBlock(ControlCraftBlocks.CONSTRAINT_SLIDER_BLOCK)
      .renderer(() -> KinematicSliderRenderer::new)
      .register();
   public static final BlockEntityEntry<CameraBlockEntity> CAMERA_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("camera", CameraBlockEntity::new)
      .validBlock(ControlCraftBlocks.CAMERA_BLOCK)
      .renderer(() -> CameraRenderer::new)
      .register();
   public static final BlockEntityEntry<KineticProxyBlockEntity> KINETIC_PROXY_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("kinetic_proxy", KineticProxyBlockEntity::new)
      .instance(() -> ShaftInstance::new, false)
      .validBlock(ControlCraftBlocks.KINETIC_PROXY_BLOCK)
      .renderer(() -> ShaftRenderer::new)
      .register();
   public static final BlockEntityEntry<KineticResistorBlockEntity> KINETIC_RESISTOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("kinetic_resistor", KineticResistorBlockEntity::new)
      .instance(() -> ShaftInstance::new, false)
      .validBlock(ControlCraftBlocks.KINETIC_RESISTOR_BLOCK)
      .renderer(() -> ShaftRenderer::new)
      .register();
   public static final BlockEntityEntry<CompactFlapBlockEntity> COMPACT_FLAP_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("compact_flap", CompactFlapBlockEntity::new)
      .validBlock(ControlCraftBlocks.COMPACT_FLAP_BLOCK)
      .renderer(() -> CompactFlapRenderer::new)
      .register();
   public static final BlockEntityEntry<ComputerBlockEntity> COMPUTER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("computer", ComputerBlockEntity::new)
      .validBlock(ControlCraftBlocks.COMPUTER)
      .renderer(() -> ComputerBlockEntityRenderer::new)
      .register();

   public static void register() {
   }
}
