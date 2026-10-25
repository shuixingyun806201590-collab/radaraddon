package com.verr1.controlcraft.content.gui.factory;

import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.ShipConnectorBlockEntity;
import com.verr1.controlcraft.content.blocks.anchor.AnchorBlockEntity;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlockEntity;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
import com.verr1.controlcraft.content.blocks.flap.FlapBearingBlockEntity;
import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;
import com.verr1.controlcraft.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.AbstractDynamicMotor;
import com.verr1.controlcraft.content.blocks.propeller.PropellerBlockEntity;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import com.verr1.controlcraft.content.gui.layouts.VerticalFlow;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.ISerializableSchedule;
import com.verr1.controlcraft.content.gui.layouts.element.PeripheralKeyUIField;
import com.verr1.controlcraft.content.gui.layouts.element.PeripheralKeyUIView;
import com.verr1.controlcraft.content.gui.layouts.element.general.BasicUIView;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIView;
import com.verr1.controlcraft.content.gui.layouts.element.general.LongUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.StringUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.UnitUIPanel;
import com.verr1.controlcraft.content.gui.layouts.element.general.Vector3dUIField;
import com.verr1.controlcraft.content.gui.layouts.preset.DynamicControllerUIField;
import com.verr1.controlcraft.content.gui.layouts.preset.SpatialScheduleUIField;
import com.verr1.controlcraft.content.gui.layouts.preset.TerminalDeviceUIField;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.CameraClipType;
import com.verr1.controlcraft.foundation.type.descriptive.CameraViewType;
import com.verr1.controlcraft.foundation.type.descriptive.CheatMode;
import com.verr1.controlcraft.foundation.type.descriptive.ControlChairRotationMode;
import com.verr1.controlcraft.foundation.type.descriptive.LockMode;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.TabType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class GenericUIFactory {
   public static Component NOT_FOUND = Component.m_237113_("Not Found").m_130938_(s -> s.m_131140_(ChatFormatting.RED));
   public static Descriptive<TabType> GENERIC_SETTING_TAB = Converter.convert(
      TabType.GENERIC, s -> s, s -> s, s -> s.m_131140_(ChatFormatting.GOLD).m_131136_(true).m_131155_(true)
   );
   public static Descriptive<TabType> REDSTONE_TAB = Converter.convert(
      TabType.REDSTONE, s -> s, s -> s, s -> s.m_131140_(ChatFormatting.GOLD).m_131136_(true).m_131155_(true)
   );
   public static Descriptive<TabType> CONTROLLER_TAB = Converter.convert(
      TabType.CONTROLLER, s -> s, s -> s, s -> s.m_131140_(ChatFormatting.GOLD).m_131136_(true).m_131155_(true)
   );
   public static Descriptive<TabType> REMOTE_TAB = Converter.convert(
      TabType.REMOTE, s -> s, s -> s, s -> s.m_131140_(ChatFormatting.GOLD).m_131136_(true).m_131155_(true)
   );
   public static Descriptive<TabType> ADVANCE_TAB = Converter.convert(
      TabType.ADVANCE, s -> s, s -> s, s -> s.m_131140_(ChatFormatting.GOLD).m_131136_(true).m_131155_(true)
   );

   public static GenericSettingScreen createAnchorScreen(BlockPos boundAnchorPos) {
      DoubleUIField air_resist = new DoubleUIField(
         boundAnchorPos, AnchorBlockEntity.AIR_RESISTANCE, Converter.convert(SlotType.AIR_RESISTANCE, Converter::titleStyle)
      );
      DoubleUIField extra_gravity = new DoubleUIField(
         boundAnchorPos, AnchorBlockEntity.EXTRA_GRAVITY, Converter.convert(SlotType.EXTRA_GRAVITY, Converter::titleStyle)
      );
      DoubleUIField rot_damp = new DoubleUIField(
         boundAnchorPos, AnchorBlockEntity.ROTATIONAL_RESISTANCE, Converter.convert(SlotType.ROTATIONAL_RESISTANCE, Converter::titleStyle)
      );
      BooleanUIField resist_at_pos = new BooleanUIField(
         boundAnchorPos, AnchorBlockEntity.RESISTANCE_AT_POS, Converter.convert(UIContents.ANCHOR_RESISTANCE_AT_POS, Converter::titleStyle)
      );
      BooleanUIField gravity_at_pos = new BooleanUIField(
         boundAnchorPos, AnchorBlockEntity.GRAVITY_AT_POS, Converter.convert(UIContents.ANCHOR_EXTRA_GRAVITY_AT_POS, Converter::titleStyle)
      );
      BooleanUIField square_drag = new BooleanUIField(
         boundAnchorPos, AnchorBlockEntity.SQUARE_DRAG, Converter.convert(UIContents.ANCHOR_SQUARE_DRAG, Converter::titleStyle)
      );
      Converter.alignLabel(air_resist, extra_gravity, rot_damp);
      Converter.alignLabel(resist_at_pos, gravity_at_pos, square_drag);
      return new GenericSettingScreen.builder(boundAnchorPos)
         .withRenderedStack(ControlCraftBlocks.ANCHOR_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundAnchorPos).withPort(air_resist, extra_gravity, rot_damp, resist_at_pos, gravity_at_pos, square_drag).build()
         )
         .build();
   }

   public static GenericSettingScreen createCameraScreen(BlockPos boundAnchorPos) {
      BooleanUIField is_sensor = new BooleanUIField(
         boundAnchorPos, CameraBlockEntity.IS_ACTIVE_SENSOR, Converter.convert(SlotType.IS_SENSOR, Converter::titleStyle)
      );
      StringUIField name = new StringUIField(boundAnchorPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      OptionUIField<CameraClipType> cast_ray = new OptionUIField<>(
         boundAnchorPos, CameraBlockEntity.RAY_TYPE, CameraClipType.class, CameraClipType.RAY, Converter.convert(SlotType.CAST_RAY, Converter::titleStyle)
      );
      OptionUIField<CameraClipType> ship_ray = new OptionUIField<>(
         boundAnchorPos, CameraBlockEntity.SHIP_TYPE, CameraClipType.class, CameraClipType.SHIP, Converter.convert(SlotType.CLIP_SHIP, Converter::titleStyle)
      );
      UnitUIPanel reset = new UnitUIPanel(boundAnchorPos, CameraBlockEntity.RESET, 0.0, Converter.convert(UIContents.CAMERA_LINK_RESET, Converter::titleStyle));
      OptionUIField<CameraClipType> entity_ray = new OptionUIField<>(
         boundAnchorPos,
         CameraBlockEntity.ENTITY_TYPE,
         CameraClipType.class,
         CameraClipType.ENTITY,
         Converter.convert(SlotType.CLIP_ENTITY, Converter::titleStyle)
      );
      OptionUIField<CameraViewType> stab = new OptionUIField<>(
         boundAnchorPos, CameraBlockEntity.TR, CameraViewType.class, Converter.convert(UIContents.CAMERA_STAB, Converter::titleStyle)
      );
      Runnable alignLabels = () -> {
         Converter.alignLabel(name, is_sensor, cast_ray, ship_ray, entity_ray, stab);
         Converter.alignLabel(cast_ray.valueLabel(), ship_ray.valueLabel(), entity_ray.valueLabel(), stab.valueLabel());
      };
      return new GenericSettingScreen.builder(boundAnchorPos)
         .withRenderedStack(ControlCraftBlocks.CAMERA_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundAnchorPos).withPort(name, is_sensor, cast_ray, ship_ray, entity_ray, stab).withPreDoLayout(alignLabels).build()
         )
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundAnchorPos))
         .withTab(REMOTE_TAB, new VerticalFlow.builder(boundAnchorPos).withPort(reset).build())
         .build();
   }

   public static GenericSettingScreen createControlChairScreen(BlockPos boundChairPos) {
      StringUIField name = new StringUIField(boundChairPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      OptionUIField<ControlChairRotationMode> firstPerson = new OptionUIField<>(
         boundChairPos,
         ControlChairBlockEntity.FIRST_PERSON_ROTATION_MODE,
         ControlChairRotationMode.class,
         Converter.convert(UIContents.CONTROL_CHAIR_FIRST_PERSON, Converter::titleStyle)
      );
      OptionUIField<ControlChairRotationMode> thirdPerson = new OptionUIField<>(
         boundChairPos,
         ControlChairBlockEntity.THIRD_PERSON_ROTATION_MODE,
         ControlChairRotationMode.class,
         Converter.convert(UIContents.CONTROL_CHAIR_THIRD_PERSON, Converter::titleStyle)
      );
      Runnable alignLabels = () -> {
         Converter.alignLabel(firstPerson, thirdPerson);
         Converter.alignLabel(firstPerson.valueLabel(), thirdPerson.valueLabel());
      };
      return new GenericSettingScreen.builder(boundChairPos)
         .withRenderedStack(ControlCraftBlocks.CONTROL_CHAIR.asStack())
         .withTab(GENERIC_SETTING_TAB, new VerticalFlow.builder(boundChairPos).withPort(name, firstPerson, thirdPerson).withPreDoLayout(alignLabels).build())
         .build();
   }

   public static GenericSettingScreen createComputerScreen(BlockPos boundComputerPos) {
      StringUIField name = new StringUIField(boundComputerPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(name);
      return new GenericSettingScreen.builder(boundComputerPos)
         .withRenderedStack(ControlCraftBlocks.COMPUTER.asStack())
         .withTab(GENERIC_SETTING_TAB, new VerticalFlow.builder(boundComputerPos).withPort(name).withPreDoLayout(alignLabels).build())
         .build();
   }

   public static GenericSettingScreen createFlapBearingScreen(BlockPos boundPos) {
      DoubleUIView angle_view = new DoubleUIView(boundPos, FlapBearingBlockEntity.ANGLE, Converter.convert(SlotType.DEGREE, Converter::viewStyle));
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField angle = new DoubleUIField(boundPos, FlapBearingBlockEntity.ANGLE, Converter.convert(SlotType.DEGREE, Converter::titleStyle));
      UnitUIPanel assemble = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, 0.0, Converter.convert(UIContents.ASSEMBLY, Converter::titleStyle));
      UnitUIPanel disassemble = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, 0.0, Converter.convert(UIContents.DISASSEMBLY, Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(assemble, disassemble);
         Converter.alignLabel(name, angle, angle_view);
      };
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.WING_CONTROLLER_BLOCK.asStack())
         .withTab(GENERIC_SETTING_TAB, new VerticalFlow.builder(boundPos).withPort(name).withPort(SharedKeys.PLACE_HOLDER, angle_view).withPort(angle).build())
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTab(
            REMOTE_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(SharedKeys.ASSEMBLE, assemble)
               .withPort(SharedKeys.DISASSEMBLE, disassemble)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTickTask(createSyncTasks(boundPos, FlapBearingBlockEntity.ANGLE))
         .build();
   }

   public static GenericSettingScreen createCompactFlapScreen(BlockPos boundPos) {
      DoubleUIView angle_view = new DoubleUIView(boundPos, CompactFlapBlockEntity.ANGLE, Converter.convert(SlotType.DEGREE, Converter::viewStyle));
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField angle = new DoubleUIField(boundPos, CompactFlapBlockEntity.ANGLE, Converter.convert(SlotType.DEGREE, Converter::titleStyle));
      DoubleUIField tilt = new DoubleUIField(boundPos, CompactFlapBlockEntity.TILT, Converter.convert(SlotType.TILT, Converter::titleStyle));
      DoubleUIField offset = new DoubleUIField(boundPos, CompactFlapBlockEntity.OFFSET, Converter.convert(UIContents.FLAP_OFFSET, Converter::titleStyle));
      DoubleUIField lift = new DoubleUIField(boundPos, CompactFlapBlockEntity.LIFT, Converter.convert(UIContents.FLAP_LIFT, Converter::titleStyle));
      DoubleUIField drag = new DoubleUIField(boundPos, CompactFlapBlockEntity.DRAG, Converter.convert(UIContents.FLAP_DRAG, Converter::titleStyle));
      DoubleUIField bias = new DoubleUIField(boundPos, CompactFlapBlockEntity.BIAS, Converter.convert(UIContents.FLAP_BIAS, Converter::titleStyle));
      DoubleUIField width = new DoubleUIField(boundPos, CompactFlapBlockEntity.C_WIDTH, Converter.convert(UIContents.FLAP_WIDTH, Converter::titleStyle));
      BooleanUIField legacy = new BooleanUIField(boundPos, CompactFlapBlockEntity.LEGACY, Converter.convert(SlotType.LEGACY, Converter::titleStyle));
      UnitUIPanel assemble = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, 0.0, Converter.convert(UIContents.ASSEMBLY, Converter::titleStyle));
      UnitUIPanel disassemble = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, 0.0, Converter.convert(UIContents.DISASSEMBLY, Converter::titleStyle));
      UnitUIPanel dumpMaterial = new UnitUIPanel(
         boundPos, CompactFlapBlockEntity.DUMP_MATERIAL, 0.0, Converter.convert(UIContents.FLAP_DUMP, Converter::titleStyle)
      );
      Runnable alignLabels = () -> {
         Converter.alignLabel(name, angle, offset, tilt);
         Converter.alignLabel(lift, drag, bias, width, legacy);
         Converter.alignLabel(assemble, disassemble, dumpMaterial);
      };
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.COMPACT_FLAP_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(name)
               .withPort(SharedKeys.PLACE_HOLDER, angle_view)
               .withPort(angle, offset, tilt)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(ADVANCE_TAB, new VerticalFlow.builder(boundPos).withPort(lift, drag, bias, width, legacy).build())
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTab(REMOTE_TAB, new VerticalFlow.builder(boundPos).withPort(assemble, disassemble, dumpMaterial).build())
         .withTickTask(createSyncTasks(boundPos, CompactFlapBlockEntity.ANGLE))
         .build();
   }

   public static GenericSettingScreen createPropellerScreen(BlockPos boundPos) {
      DoubleUIView speed = new DoubleUIView(boundPos, PropellerBlockEntity.SPEED, Converter.convert(SlotType.SPEED, Converter::viewStyle));
      DoubleUIField torque = new DoubleUIField(boundPos, PropellerBlockEntity.TORQUE, Converter.convert(SlotType.TORQUE, Converter::titleStyle));
      DoubleUIField thrust = new DoubleUIField(boundPos, PropellerBlockEntity.THRUST, Converter.convert(SlotType.THRUST, Converter::titleStyle));
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.PROPELLER_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(PropellerBlockEntity.SPEED, speed)
               .withPort(PropellerBlockEntity.TORQUE, torque)
               .withPort(PropellerBlockEntity.THRUST, thrust)
               .build()
         )
         .withTickTask(createSyncTasks(boundPos, PropellerBlockEntity.SPEED))
         .build();
   }

   public static GenericSettingScreen createPropellerControllerScreen(BlockPos boundPos) {
      DoubleUIView speed_view = new DoubleUIView(boundPos, SharedKeys.VALUE, Converter.convert(SlotType.SPEED, Converter::viewStyle));
      DoubleUIField speed = new DoubleUIField(boundPos, SharedKeys.VALUE, Converter.convert(SlotType.SPEED, Converter::titleStyle));
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(name, speed, speed_view);
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.PROPELLER_CONTROLLER.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(name)
               .withPort(SharedKeys.PLACE_HOLDER, speed_view)
               .withPort(speed)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTickTask(createSyncTasks(boundPos, SharedKeys.VALUE))
         .build();
   }

   public static GenericSettingScreen createJetScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIView thrust_view = new DoubleUIView(boundPos, JetBlockEntity.THRUST, Converter.convert(SlotType.THRUST, Converter::viewStyle));
      DoubleUIView horizontal_view = new DoubleUIView(
         boundPos, JetBlockEntity.HORIZONTAL_ANGLE, Converter.convert(SlotType.HORIZONTAL_TILT, Converter::viewStyle)
      );
      DoubleUIView vertical_view = new DoubleUIView(boundPos, JetBlockEntity.VERTICAL_ANGLE, Converter.convert(SlotType.VERTICAL_TILT, Converter::viewStyle));
      DoubleUIField thrust = new DoubleUIField(boundPos, JetBlockEntity.THRUST, Converter.convert(SlotType.THRUST, Converter::titleStyle));
      DoubleUIField horizontal = new DoubleUIField(
         boundPos, JetBlockEntity.HORIZONTAL_ANGLE, Converter.convert(SlotType.HORIZONTAL_TILT, Converter::titleStyle)
      );
      DoubleUIField vertical = new DoubleUIField(boundPos, JetBlockEntity.VERTICAL_ANGLE, Converter.convert(SlotType.VERTICAL_TILT, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(name, thrust, horizontal, vertical, thrust_view, horizontal_view, vertical_view);
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.JET_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(name)
               .withPort(SharedKeys.PLACE_HOLDER, thrust_view)
               .withPort(SharedKeys.PLACE_HOLDER_1, horizontal_view)
               .withPort(SharedKeys.PLACE_HOLDER_2, vertical_view)
               .withPort(JetBlockEntity.THRUST, thrust)
               .withPort(JetBlockEntity.HORIZONTAL_ANGLE, horizontal)
               .withPort(JetBlockEntity.VERTICAL_ANGLE, vertical)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTickTask(createSyncTasks(boundPos, JetBlockEntity.THRUST, JetBlockEntity.HORIZONTAL_ANGLE, JetBlockEntity.VERTICAL_ANGLE))
         .build();
   }

   public static GenericSettingScreen createDynamicMotorScreen(BlockPos boundPos, ItemStack stack) {
      DoubleUIView current_view = new DoubleUIView(boundPos, SharedKeys.VALUE, Converter.convert(UIContents.CURRENT, Converter::viewStyle));
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      BasicUIView<Boolean> lock_view = new BasicUIView<>(
         boundPos,
         SharedKeys.IS_LOCKED,
         Boolean.class,
         false,
         Converter.convert(UIContents.LOCKED, Converter::viewStyle),
         Converter::lockViewComponent,
         $ -> false
      );
      DoubleUIField target_field = new DoubleUIField(
         boundPos, SharedKeys.TARGET, Converter.convert(UIContents.TARGET, Converter::titleStyle), d -> MathUtils.clampDigit(d, 2), d -> d
      );
      DynamicControllerUIField pid = new DynamicControllerUIField(boundPos, 30);
      OptionUIField<CheatMode> toggle_cheat = new OptionUIField<>(
         boundPos, SharedKeys.CHEAT_MODE, CheatMode.class, Converter.convert(UIContents.CHEAT, Converter::titleStyle)
      );
      OptionUIField<LockMode> toggle_lock_mode = new OptionUIField<>(
         boundPos, SharedKeys.LOCK_MODE, LockMode.class, Converter.convert(UIContents.AUTO_LOCK, Converter::titleStyle)
      );
      Vector3dUIField offset_self = new Vector3dUIField(boundPos, SharedKeys.SELF_OFFSET, Converter.convert(UIContents.SELF_OFFSET, Converter::titleStyle), 22);
      Vector3dUIField offset_comp = new Vector3dUIField(boundPos, SharedKeys.COMP_OFFSET, Converter.convert(UIContents.COMP_OFFSET, Converter::titleStyle), 22);
      BooleanUIField collision = new BooleanUIField(
         boundPos, ShipConnectorBlockEntity.COLLISION, Converter.convert(UIContents.COLLISION, Converter::titleStyle)
      );
      int maxLen = MinecraftUtils.maxLength(
         Converter::titleStyle, UIContents.TARGET_ANGLE, UIContents.TARGET_OMEGA, UIContents.CURRENT_OMEGA, UIContents.CURRENT_ANGLE
      );
      OptionUIField<TargetMode> toggle_mode = new OptionUIField<>(
            boundPos, SharedKeys.TARGET_MODE, TargetMode.class, Converter.convert(UIContents.MODE, Converter::titleStyle)
         )
         .onOptionSwitch((self, newValue) -> {
            if (newValue == TargetMode.VELOCITY) {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_OMEGA.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_OMEGA.title());
               pid.setPIDField(AbstractDynamicMotor.DEFAULT_VELOCITY_MODE_PARAMS);
            } else {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_ANGLE.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_ANGLE.title());
               pid.setPIDField(AbstractDynamicMotor.DEFAULT_POSITION_MODE_PARAMS);
            }

            target_field.title().m_93674_(maxLen);
            current_view.title().m_93674_(maxLen);
            self.parent.redoLayout();
         });
      UnitUIPanel asm = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, 0.0, Converter.convert(UIContents.ASSEMBLY, Converter::titleStyle));
      UnitUIPanel lock = new UnitUIPanel(boundPos, SharedKeys.LOCK, 0.0, Converter.convert(UIContents.LOCK, Converter::titleStyle));
      UnitUIPanel unlock = new UnitUIPanel(boundPos, SharedKeys.UNLOCK, 0.0, Converter.convert(UIContents.UNLOCK, Converter::titleStyle));
      UnitUIPanel disasm = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, 0.0, Converter.convert(UIContents.DISASSEMBLY, Converter::titleStyle));
      DoubleUIField limit = new DoubleUIField(
         boundPos, SharedKeys.SPEED_LIMIT, Converter.convert(UIContents.SPEED_LIMIT, Converter::titleStyle), d -> MathUtils.clampDigit(d, 2), d -> d
      );
      Runnable alignLabels = () -> {
         Converter.alignLabel(name, current_view, lock_view, target_field);
         Converter.alignLabel(toggle_mode, toggle_cheat, toggle_lock_mode);
         Converter.alignLabel(toggle_mode.valueLabel(), toggle_cheat.valueLabel(), toggle_lock_mode.valueLabel());
         Converter.alignLabel(lock, unlock, asm, disasm);
      };
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(stack)
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(name, current_view, lock_view, target_field, toggle_mode, toggle_cheat, toggle_lock_mode)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTab(ADVANCE_TAB, new VerticalFlow.builder(boundPos).withPort(pid, limit, offset_self, offset_comp, collision).build())
         .withTab(
            REMOTE_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(SharedKeys.ASSEMBLE, asm)
               .withPort(SharedKeys.LOCK, lock)
               .withPort(SharedKeys.UNLOCK, unlock)
               .withPort(SharedKeys.DISASSEMBLE, disasm)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTickTask(createSyncTasks(boundPos, SharedKeys.IS_LOCKED, SharedKeys.VALUE))
         .build();
   }

   public static GenericSettingScreen createKinematicMotorScreen(BlockPos boundPos, ItemStack stack) {
      DoubleUIView current_view = new DoubleUIView(boundPos, SharedKeys.VALUE, Converter.convert(UIContents.CURRENT, Converter::viewStyle));
      DoubleUIField target_field = new DoubleUIField(boundPos, SharedKeys.TARGET, Converter.convert(UIContents.TARGET, Converter::titleStyle));
      Vector3dUIField self_offset = new Vector3dUIField(boundPos, SharedKeys.SELF_OFFSET, Converter.convert(UIContents.SELF_OFFSET, Converter::titleStyle), 22);
      Vector3dUIField comp_offset = new Vector3dUIField(boundPos, SharedKeys.COMP_OFFSET, Converter.convert(UIContents.COMP_OFFSET, Converter::titleStyle), 22);
      BooleanUIField collision = new BooleanUIField(
         boundPos, ShipConnectorBlockEntity.COLLISION, Converter.convert(UIContents.COLLISION, Converter::titleStyle)
      );
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField compliance_field = new DoubleUIField(boundPos, SharedKeys.COMPLIANCE, Converter.convert(UIContents.COMPLIANCE, Converter::titleStyle));
      int maxLen = MinecraftUtils.maxLength(
         Converter::titleStyle, UIContents.TARGET_ANGLE, UIContents.TARGET_OMEGA, UIContents.CURRENT_OMEGA, UIContents.CURRENT_ANGLE
      );
      OptionUIField<TargetMode> toggle_mode = new OptionUIField<>(
            boundPos, SharedKeys.TARGET_MODE, TargetMode.class, Converter.convert(UIContents.MODE, Converter::titleStyle)
         )
         .onOptionSwitch((self, newValue) -> {
            if (newValue == TargetMode.VELOCITY) {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_OMEGA.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_OMEGA.title());
            } else {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_ANGLE.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_ANGLE.title());
            }

            target_field.title().m_93674_(maxLen);
            current_view.title().m_93674_(maxLen);
            self.parent.redoLayout();
         });
      UnitUIPanel asm = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, 0.0, Converter.convert(UIContents.ASSEMBLY, Converter::titleStyle));
      UnitUIPanel disasm = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, 0.0, Converter.convert(UIContents.DISASSEMBLY, Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(name, current_view, target_field);
         Converter.alignLabel(compliance_field, toggle_mode);
         Converter.alignLabel(asm, disasm);
      };
      return new GenericSettingScreen.builder(boundPos)
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos).withPort(name, current_view, target_field, toggle_mode).withPreDoLayout(alignLabels).build()
         )
         .withTab(ADVANCE_TAB, new VerticalFlow.builder(boundPos).withPort(self_offset, comp_offset, compliance_field, collision).build())
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTab(
            REMOTE_TAB,
            new VerticalFlow.builder(boundPos).withPort(SharedKeys.ASSEMBLE, asm).withPort(SharedKeys.DISASSEMBLE, disasm).withPreDoLayout(alignLabels).build()
         )
         .withRenderedStack(stack)
         .withTickTask(createSyncTasks(boundPos, SharedKeys.VALUE))
         .build();
   }

   public static GenericSettingScreen createKinematicSliderScreen(BlockPos boundPos, ItemStack stack) {
      DoubleUIView current_view = new DoubleUIView(boundPos, SharedKeys.VALUE, Converter.convert(UIContents.CURRENT, Converter::viewStyle));
      DoubleUIField target_field = new DoubleUIField(boundPos, SharedKeys.TARGET, Converter.convert(UIContents.TARGET, Converter::titleStyle));
      new Vector3dUIField(boundPos, SharedKeys.SELF_OFFSET, Converter.convert(UIContents.SELF_OFFSET, Converter::titleStyle), 22);
      new Vector3dUIField(boundPos, SharedKeys.COMP_OFFSET, Converter.convert(UIContents.COMP_OFFSET, Converter::titleStyle), 22);
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField compliance_field = new DoubleUIField(boundPos, SharedKeys.COMPLIANCE, Converter.convert(UIContents.COMPLIANCE, Converter::titleStyle));
      int maxLen = MinecraftUtils.maxLength(
         Converter::titleStyle, UIContents.TARGET_DISTANCE, UIContents.TARGET_VELOCITY, UIContents.CURRENT_DISTANCE, UIContents.CURRENT_VELOCITY
      );
      OptionUIField<TargetMode> toggle_mode = new OptionUIField<>(
            boundPos, SharedKeys.TARGET_MODE, TargetMode.class, Converter.convert(UIContents.MODE, Converter::titleStyle)
         )
         .onOptionSwitch((self, newValue) -> {
            if (newValue == TargetMode.VELOCITY) {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_VELOCITY.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_VELOCITY.title());
            } else {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_DISTANCE.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_DISTANCE.title());
            }

            target_field.title().m_93674_(maxLen);
            current_view.title().m_93674_(maxLen);
            self.parent.redoLayout();
         });
      UnitUIPanel asm = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, 0.0, Converter.convert(UIContents.ASSEMBLY, Converter::titleStyle));
      UnitUIPanel disasm = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, 0.0, Converter.convert(UIContents.DISASSEMBLY, Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(name, current_view, target_field);
         Converter.alignLabel(compliance_field, toggle_mode);
         Converter.alignLabel(asm, disasm);
      };
      return new GenericSettingScreen.builder(boundPos)
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos).withPort(name, current_view, target_field, toggle_mode).withPreDoLayout(alignLabels).build()
         )
         .withTab(ADVANCE_TAB, new VerticalFlow.builder(boundPos).withPort(compliance_field).build())
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTab(REMOTE_TAB, new VerticalFlow.builder(boundPos).withPort(asm, disasm).withPreDoLayout(alignLabels).build())
         .withRenderedStack(stack)
         .withTickTask(createSyncTasks(boundPos, SharedKeys.VALUE))
         .build();
   }

   public static GenericSettingScreen createDynamicSliderScreen(BlockPos boundPos, ItemStack stack) {
      DoubleUIView current_view = new DoubleUIView(boundPos, SharedKeys.VALUE, Converter.convert(UIContents.CURRENT, Converter::viewStyle));
      BasicUIView<Boolean> lock_view = new BasicUIView<>(
         boundPos,
         SharedKeys.IS_LOCKED,
         Boolean.class,
         false,
         Converter.convert(UIContents.LOCKED, Converter::viewStyle),
         Converter::lockViewComponent,
         $ -> false
      );
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField target_field = new DoubleUIField(
         boundPos, SharedKeys.TARGET, Converter.convert(UIContents.TARGET, Converter::titleStyle), d -> MathUtils.clampDigit(d, 2), d -> d
      );
      DynamicControllerUIField pid = new DynamicControllerUIField(boundPos, 30);
      int maxLen = MinecraftUtils.maxLength(
         Converter::titleStyle, UIContents.TARGET_DISTANCE, UIContents.TARGET_VELOCITY, UIContents.CURRENT_DISTANCE, UIContents.CURRENT_VELOCITY
      );
      OptionUIField<TargetMode> toggle_mode = new OptionUIField<>(
            boundPos, SharedKeys.TARGET_MODE, TargetMode.class, Converter.convert(UIContents.MODE, Converter::titleStyle)
         )
         .onOptionSwitch((self, newValue) -> {
            if (newValue == TargetMode.VELOCITY) {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_VELOCITY.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_VELOCITY.title());
               pid.setPIDField(AbstractDynamicMotor.DEFAULT_VELOCITY_MODE_PARAMS);
            } else {
               ((FormattedLabel)target_field.title()).setText(UIContents.TARGET_DISTANCE.title());
               ((FormattedLabel)current_view.title()).setText(UIContents.CURRENT_DISTANCE.title());
               pid.setPIDField(AbstractDynamicMotor.DEFAULT_POSITION_MODE_PARAMS);
            }

            target_field.title().m_93674_(maxLen);
            current_view.title().m_93674_(maxLen);
            self.parent.redoLayout();
         });
      OptionUIField<CheatMode> toggle_cheat = new OptionUIField<>(
         boundPos,
         SharedKeys.CHEAT_MODE,
         CheatMode.class,
         new CheatMode[]{CheatMode.NONE, CheatMode.NO_REPULSE},
         Converter.convert(UIContents.CHEAT, Converter::titleStyle)
      );
      OptionUIField<LockMode> toggle_lock_mode = new OptionUIField<>(
         boundPos, SharedKeys.LOCK_MODE, LockMode.class, Converter.convert(UIContents.AUTO_LOCK, Converter::titleStyle)
      );
      BooleanUIField collision = new BooleanUIField(
         boundPos, ShipConnectorBlockEntity.COLLISION, Converter.convert(UIContents.COLLISION, Converter::titleStyle)
      );
      UnitUIPanel asm = new UnitUIPanel(boundPos, SharedKeys.ASSEMBLE, 0.0, Converter.convert(UIContents.ASSEMBLY, Converter::titleStyle));
      UnitUIPanel lock = new UnitUIPanel(boundPos, SharedKeys.LOCK, 0.0, Converter.convert(UIContents.LOCK, Converter::titleStyle));
      UnitUIPanel unlock = new UnitUIPanel(boundPos, SharedKeys.UNLOCK, 0.0, Converter.convert(UIContents.UNLOCK, Converter::titleStyle));
      UnitUIPanel disasm = new UnitUIPanel(boundPos, SharedKeys.DISASSEMBLE, 0.0, Converter.convert(UIContents.DISASSEMBLY, Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(name, current_view, lock_view, target_field);
         Converter.alignLabel(toggle_mode, toggle_cheat, toggle_lock_mode);
         Converter.alignLabel(toggle_mode.valueLabel(), toggle_cheat.valueLabel(), toggle_lock_mode.valueLabel());
         Converter.alignLabel(lock, unlock, asm, disasm);
      };
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(stack)
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(name)
               .withPort(SharedKeys.VALUE, current_view)
               .withPort(SharedKeys.IS_LOCKED, lock_view)
               .withPort(SharedKeys.TARGET, target_field)
               .withPort(SharedKeys.TARGET_MODE, toggle_mode)
               .withPort(SharedKeys.CHEAT_MODE, toggle_cheat)
               .withPort(SharedKeys.LOCK_MODE, toggle_lock_mode)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTab(CONTROLLER_TAB, new VerticalFlow.builder(boundPos).withPort(pid, collision).build())
         .withTab(
            REMOTE_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(SharedKeys.ASSEMBLE, asm)
               .withPort(SharedKeys.LOCK, lock)
               .withPort(SharedKeys.UNLOCK, unlock)
               .withPort(SharedKeys.DISASSEMBLE, disasm)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTickTask(createSyncTasks(boundPos, SharedKeys.IS_LOCKED, SharedKeys.VALUE))
         .build();
   }

   public static GenericSettingScreen createPeripheralInterfaceScreen(BlockPos boundPos) {
      BasicUIView<String> type_view = new BasicUIView<>(
         boundPos,
         PeripheralInterfaceBlockEntity.PERIPHERAL_TYPE,
         String.class,
         "Not Attached",
         Converter.convert(UIContents.TYPE, Converter::viewStyle),
         s -> Component.m_237113_(s).m_130938_(Converter::optionStyle),
         $ -> ""
      );
      PeripheralKeyUIView key_view = new PeripheralKeyUIView(boundPos);
      PeripheralKeyUIField key_field = new PeripheralKeyUIField(boundPos);
      BooleanUIField forced = new BooleanUIField(boundPos, PeripheralInterfaceBlockEntity.FORCED, Converter.convert(UIContents.FORCED, Converter::titleStyle));
      UnitUIPanel online = new UnitUIPanel(boundPos, PeripheralInterfaceBlockEntity.ONLINE, 0.0, Converter.convert(UIContents.ONLINE, Converter::titleStyle));
      UnitUIPanel offline = new UnitUIPanel(boundPos, PeripheralInterfaceBlockEntity.OFFLINE, 0.0, Converter.convert(UIContents.OFFLINE, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(online, offline);
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.RECEIVER_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(PeripheralInterfaceBlockEntity.PERIPHERAL_TYPE, type_view)
               .withPort(PeripheralInterfaceBlockEntity.VALID_PERIPHERAL, key_view)
               .withPort(PeripheralInterfaceBlockEntity.PERIPHERAL, key_field)
               .withPort(PeripheralInterfaceBlockEntity.FORCED, forced)
               .build()
         )
         .withTab(
            REMOTE_TAB,
            new VerticalFlow.builder(boundPos)
               .withPort(PeripheralInterfaceBlockEntity.ONLINE, online)
               .withPort(SharedKeys.DISASSEMBLE, offline)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTickTask(createSyncTasks(boundPos, PeripheralInterfaceBlockEntity.PERIPHERAL_TYPE))
         .withTickTask(createSyncTasks(boundPos, PeripheralInterfaceBlockEntity.VALID_PERIPHERAL))
         .build();
   }

   public static GenericSettingScreen createSpatialAnchorScreen(BlockPos pos) {
      DoubleUIField offset_field = new DoubleUIField(pos, SpatialAnchorBlockEntity.OFFSET, UIContents.SPATIAL_OFFSET.convertTo(Converter::titleStyle));
      LongUIField protocol_field = new LongUIField(pos, SpatialAnchorBlockEntity.PROTOCOL, UIContents.PROTOCOL.convertTo(Converter::titleStyle));
      BooleanUIField is_running_field = new BooleanUIField(pos, SpatialAnchorBlockEntity.IS_RUNNING, SlotType.IS_RUNNING.convertTo(Converter::titleStyle));
      BooleanUIField is_static_field = new BooleanUIField(pos, SpatialAnchorBlockEntity.IS_STATIC, SlotType.IS_STATIC.convertTo(Converter::titleStyle));
      Runnable alignLabels = () -> {
         Converter.alignLabel(offset_field, protocol_field);
         Converter.alignLabel(is_running_field, is_static_field);
      };
      return new GenericSettingScreen.builder(pos)
         .withRenderedStack(ControlCraftBlocks.SPATIAL_ANCHOR_BLOCK.asStack())
         .withTab(
            GENERIC_SETTING_TAB,
            new VerticalFlow.builder(pos)
               .withPort(SpatialAnchorBlockEntity.OFFSET, offset_field)
               .withPort(SpatialAnchorBlockEntity.PROTOCOL, protocol_field)
               .withPort(SpatialAnchorBlockEntity.IS_RUNNING, is_running_field)
               .withPort(SpatialAnchorBlockEntity.IS_STATIC, is_static_field)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .withTab(CONTROLLER_TAB, createScheduleTab(pos))
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(pos))
         .build();
   }

   public static GenericSettingScreen createKineticResistorScreen(BlockPos boundPos) {
      DoubleUIField ratio = new DoubleUIField(boundPos, KineticResistorBlockEntity.RATIO, Converter.convert(SlotType.RATIO, Converter::titleStyle));
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(name, ratio);
      return new GenericSettingScreen.builder(boundPos)
         .withRenderedStack(ControlCraftBlocks.KINETIC_RESISTOR_BLOCK.asStack())
         .withTab(GENERIC_SETTING_TAB, new VerticalFlow.builder(boundPos).withPort(name, ratio).withPreDoLayout(alignLabels).build())
         .withTab(REDSTONE_TAB, createTerminalDeviceTab(boundPos))
         .withTickTask(createSyncTasks(boundPos, KineticResistorBlockEntity.RATIO))
         .build();
   }

   public static Runnable createSyncTasks(BlockPos boundPos, NetworkKey... keys) {
      return () -> boundBlockEntity(boundPos, INetworkHandle.class).ifPresent(be -> be.handler().request(keys));
   }

   public static VerticalFlow createTerminalDeviceTab(BlockPos boundPos) {
      return new VerticalFlow.builder(boundPos).withPort(IReceiver.FIELD, new TerminalDeviceUIField(boundPos)).build();
   }

   public static VerticalFlow createControllerTab(BlockPos boundPos) {
      return new VerticalFlow.builder(boundPos).withPort(SharedKeys.CONTROLLER, new DynamicControllerUIField(boundPos, 30)).build();
   }

   public static VerticalFlow.builder createControllerTabUndone(BlockPos boundPos) {
      return new VerticalFlow.builder(boundPos).withPort(SharedKeys.CONTROLLER, new DynamicControllerUIField(boundPos, 30));
   }

   public static VerticalFlow createScheduleTab(BlockPos boundPos) {
      return new VerticalFlow.builder(boundPos).withPort(ISerializableSchedule.SCHEDULE, new SpatialScheduleUIField(boundPos, 25)).build();
   }

   public static <T> Optional<T> boundBlockEntity(BlockPos p, Class<T> clazz) {
      Minecraft mc = Minecraft.m_91087_();
      return BlockEntityGetter.getLevelBlockEntityAt(mc.f_91073_, p, clazz);
   }
}
