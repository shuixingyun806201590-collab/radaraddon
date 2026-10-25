package com.verr1.controlcraft.content.gui.factory;

import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.BusStatusUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.CircuitUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.CoeffUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.ConnectionStatusUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.MaskUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.PortStatusUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.SensorUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIView;
import com.verr1.controlcraft.content.gui.layouts.element.general.GroupOptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.LongUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.StringUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.UnitUIPanel;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen;
import com.verr1.controlcraft.content.gui.screens.GenericSettingScreen.builder;
import com.verr1.controlcraft.content.links.ff.FFBlockEntity;
import com.verr1.controlcraft.content.links.fma.LinearAdderBlockEntity;
import com.verr1.controlcraft.content.links.func.FunctionsBlockEntity;
import com.verr1.controlcraft.content.links.input.InputPortBlockEntity;
import com.verr1.controlcraft.content.links.integration.WirelessIntegrationBlockEntity;
import com.verr1.controlcraft.content.links.logic.FlexibleGateBlockEntity;
import com.verr1.controlcraft.content.links.logic.LogicGateBlockEntity;
import com.verr1.controlcraft.content.links.output.OutputPortBlockEntity;
import com.verr1.controlcraft.content.links.shifter.ShifterLinkBlockEntity;
import com.verr1.controlcraft.content.links.signal.DirectCurrentBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.AnalogGroups;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.AnalogTypes;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.FFTypes;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.CimulinkBlocks;
import net.minecraft.core.BlockPos;

public class CimulinkUIFactory {
   public static GenericSettingScreen createGateScreen(BlockPos boundPos) {
      OptionUIField type = new OptionUIField(
         boundPos, LogicGateBlockEntity.GATE_TYPE, GateTypes.class, Converter.convert(UIContents.GATE_TYPES, Converter::titleStyle)
      );
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, type).build()
         )
         .build();
   }

   public static GenericSettingScreen createInputScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField input = new DoubleUIField(boundPos, InputPortBlockEntity.INPUT, Converter.convert(UIContents.LINK_INPUT, Converter::titleStyle));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, input).build()
         )
         .withTab(GenericUIFactory.REDSTONE_TAB, GenericUIFactory.createTerminalDeviceTab(boundPos))
         .build();
   }

   public static GenericSettingScreen createOutputScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIView input = new DoubleUIView(boundPos, OutputPortBlockEntity.OUTPUT, Converter.convert(UIContents.LINK_OUTPUT, Converter::titleStyle));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, input).build()
         )
         .withTab(GenericUIFactory.REDSTONE_TAB, GenericUIFactory.createTerminalDeviceTab(boundPos))
         .withTickTask(GenericUIFactory.createSyncTasks(boundPos, OutputPortBlockEntity.OUTPUT))
         .build();
   }

   public static GenericSettingScreen createFFScreen(BlockPos boundPos) {
      OptionUIField type = new OptionUIField(boundPos, FFBlockEntity.FF_TYPE, FFTypes.class, Converter.convert(UIContents.FF_TYPES, Converter::titleStyle));
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, type).build()
         )
         .build();
   }

   public static GenericSettingScreen createFunctionsScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      GroupOptionUIField type = new GroupOptionUIField(
         boundPos,
         FunctionsBlockEntity.FUNCTIONS,
         AnalogTypes.class,
         AnalogGroups.class,
         Converter.convert(UIContents.FUNCTIONS_TYPES, Converter::titleStyle),
         Converter.convert(UIContents.FUNCTIONS_GROUP, Converter::titleStyle),
         AnalogTypes.MIN
      );
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, type).build()
         )
         .build();
   }

   public static GenericSettingScreen createShifterScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, title(UIContents.NAME));
      LongUIField delay = new LongUIField(boundPos, ShifterLinkBlockEntity.DELAY, title(UIContents.SHIFTER_DELAY));
      LongUIField parallel = new LongUIField(boundPos, ShifterLinkBlockEntity.PARALLEL, title(UIContents.SHIFTER_PARALLEL));
      BooleanUIField async = new BooleanUIField(boundPos, ShifterLinkBlockEntity.ASYNC, title(UIContents.ASYNC_COMPONENT));
      Runnable alignLabels = () -> Converter.alignLabel(delay, parallel, async);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos)
               .withPort(name, delay, parallel, async)
               .withPreDoLayout(alignLabels)
               .build()
         )
         .build();
   }

   public static GenericSettingScreen createFMAScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, title(UIContents.NAME));
      CoeffUIPort coeffs = new CoeffUIPort(boundPos);
      UnitUIPanel inc = new UnitUIPanel(boundPos, LinearAdderBlockEntity.INC, 0.0, Converter.convert(UIContents.FMA_INC, Converter::titleStyle));
      UnitUIPanel dec = new UnitUIPanel(boundPos, LinearAdderBlockEntity.DEC, 0.0, Converter.convert(UIContents.FMA_DEC, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(inc, dec);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, coeffs).withPreDoLayout(coeffs::alignLabels).build()
         )
         .withTab(
            GenericUIFactory.REMOTE_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(inc, dec).withPreDoLayout(alignLabels).build()
         )
         .build();
   }

   public static GenericSettingScreen createIntegratedScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, title(UIContents.NAME));
      BooleanUIField decimal = new BooleanUIField(boundPos, WirelessIntegrationBlockEntity.DECIMAL, title(UIContents.USE_DECIMAL));
      CircuitUIPort circuit = new CircuitUIPort(boundPos);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.CIRCUIT.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, decimal, circuit).build()
         )
         .build();
   }

   public static GenericSettingScreen createNameOnlyScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, title(UIContents.NAME));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name).build())
         .build();
   }

   public static GenericSettingScreen createProxyScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, title(UIContents.NAME));
      PortStatusUIPort ports = new PortStatusUIPort(boundPos);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, ports).build()
         )
         .build();
   }

   public static GenericSettingScreen createDCScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      DoubleUIField input = new DoubleUIField(boundPos, DirectCurrentBlockEntity.DC, Converter.convert(UIContents.LINK_INPUT, Converter::titleStyle));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, input).build()
         )
         .build();
   }

   public static GenericSettingScreen createSensorScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      SensorUIPort sensor = new SensorUIPort(boundPos);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name).withPort(sensor).build()
         )
         .build();
   }

   public static GenericSettingScreen createBusScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      BusStatusUIPort bus = new BusStatusUIPort(boundPos);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, bus).build()
         )
         .build();
   }

   public static GenericSettingScreen createFlexibleGateScreen(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      OptionUIField type = new OptionUIField(
         boundPos,
         FlexibleGateBlockEntity.AND,
         GateTypes.class,
         new GateTypes[]{GateTypes.AND, GateTypes.OR},
         Converter.convert(UIContents.GATE_TYPES, Converter::titleStyle)
      );
      BooleanUIField outputMask = new BooleanUIField(
         boundPos, FlexibleGateBlockEntity.OUTPUT_MASK, Converter.convert(UIContents.MASK_OUT, Converter::titleStyle)
      );
      MaskUIPort mask = new MaskUIPort(boundPos);
      UnitUIPanel add = new UnitUIPanel(boundPos, FlexibleGateBlockEntity.ADD_PORT, Converter.convert(UIContents.FMA_INC, Converter::titleStyle));
      UnitUIPanel remove = new UnitUIPanel(boundPos, FlexibleGateBlockEntity.REMOVE_PORT, Converter.convert(UIContents.FMA_DEC, Converter::titleStyle));
      Runnable alignLabels = () -> Converter.alignLabel(add, remove);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(
            GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name, type).build()
         )
         .withTab(
            GenericUIFactory.ADVANCE_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(outputMask, mask).build()
         )
         .withTab(
            GenericUIFactory.REMOTE_TAB,
            new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(add, remove).withPreDoLayout(alignLabels).build()
         )
         .build();
   }

   public static GenericSettingScreen createEasyConnector(BlockPos boundPos) {
      ConnectionStatusUIPort p = new ConnectionStatusUIPort(boundPos);
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(p).build())
         .build();
   }

   public static GenericSettingScreen createTweakerminal(BlockPos boundPos) {
      StringUIField name = new StringUIField(boundPos, SharedKeys.COMPONENT_NAME, Converter.convert(UIContents.NAME, Converter::titleStyle));
      return new builder(boundPos)
         .withRenderedStack(CimulinkBlocks.LOGIC_GATE.asStack())
         .withTab(GenericUIFactory.GENERIC_SETTING_TAB, new com.verr1.controlcraft.content.gui.layouts.VerticalFlow.builder(boundPos).withPort(name).build())
         .build();
   }

   public static LabelProvider title(Descriptive d) {
      return Converter.convert(d, Converter::titleStyle);
   }
}
