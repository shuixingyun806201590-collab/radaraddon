package com.verr1.controlcraft.registry;

import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.data.ModelGen;
import com.simibubi.create.foundation.data.SharedProperties;
import com.simibubi.create.foundation.data.TagGen;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.links.bus.BusBlock;
import com.verr1.controlcraft.content.links.ccbridge.CCBridgeBlock;
import com.verr1.controlcraft.content.links.comparator.ComparatorBlock;
import com.verr1.controlcraft.content.links.connector.EasyConnectorBlock;
import com.verr1.controlcraft.content.links.ff.FFBlock;
import com.verr1.controlcraft.content.links.fma.LinearAdderBlock;
import com.verr1.controlcraft.content.links.func.FunctionsBlock;
import com.verr1.controlcraft.content.links.input.InputPortBlock;
import com.verr1.controlcraft.content.links.integration.CircuitBlock;
import com.verr1.controlcraft.content.links.integration.LuaBlock;
import com.verr1.controlcraft.content.links.logic.FlexibleGateBlock;
import com.verr1.controlcraft.content.links.logic.LogicGateBlock;
import com.verr1.controlcraft.content.links.mux2.Mux2Block;
import com.verr1.controlcraft.content.links.output.OutputPortBlock;
import com.verr1.controlcraft.content.links.proxy.ProxyLinkBlock;
import com.verr1.controlcraft.content.links.scope.OscilloscopeBlock;
import com.verr1.controlcraft.content.links.sensor.SensorBlock;
import com.verr1.controlcraft.content.links.shifter.ShifterLinkBlock;
import com.verr1.controlcraft.content.links.signal.DirectCurrentBlock;
import com.verr1.controlcraft.content.links.tweakerminal.TweakerminalBlock;
import net.minecraft.world.level.material.MapColor;

public class CimulinkBlocks {
   public static final BlockEntry<LogicGateBlock> LOGIC_GATE = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("logic_gates", LogicGateBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(LogicGateBlock.GateDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Logic Gates")
      .register();
   public static final BlockEntry<FlexibleGateBlock> FLEXIBLE_GATE = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("flexible_gate", FlexibleGateBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(FlexibleGateBlock.GateDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Flexible Logic Gates")
      .register();
   public static final BlockEntry<FFBlock> FF = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("ff", FFBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(FFBlock.FFDataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Flip Flops")
      .register();
   public static final BlockEntry<InputPortBlock> INPUT = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("input_link", InputPortBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Input Port")
      .register();
   public static final BlockEntry<OutputPortBlock> OUTPUT = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("output_link", OutputPortBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Output Port")
      .register();
   public static final BlockEntry<ShifterLinkBlock> SHIFTER = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("shifter", ShifterLinkBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Shift Register")
      .register();
   public static final BlockEntry<LinearAdderBlock> FMA = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("fma", LinearAdderBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Linear Adder")
      .register();
   public static final BlockEntry<Mux2Block> MUX = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("mux", Mux2Block::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("2-1 Multiplexer")
      .register();
   public static final BlockEntry<ComparatorBlock> COMPARATOR = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("comparator", ComparatorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Comparator")
      .register();
   public static final BlockEntry<ProxyLinkBlock> PROXY = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("link_proxy", ProxyLinkBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Plant Interface")
      .register();
   public static final BlockEntry<CircuitBlock> CIRCUIT = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("circuit", CircuitBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Uncompiled Circuit")
      .register();
   public static final BlockEntry<LuaBlock> LUA = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("luacuit", LuaBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Uncompiled Luacuit")
      .register();
   public static final BlockEntry<DirectCurrentBlock> DC = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("dc", DirectCurrentBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Const Source")
      .register();
   public static final BlockEntry<FunctionsBlock> FUNCTIONS = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("functions", FunctionsBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Functions")
      .register();
   public static final BlockEntry<SensorBlock> SENSOR = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("link_sensor", SensorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Inertial Measurement Unit")
      .register();
   public static final BlockEntry<CCBridgeBlock> CC_BRIDGE = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("cc_bridge", CCBridgeBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Computer Controlled Source")
      .register();
   public static final BlockEntry<BusBlock> BUS = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("link_bus", BusBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Plant Bus")
      .register();
   public static final BlockEntry<OscilloscopeBlock> SCOPE = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("scope", OscilloscopeBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Oscilloscope")
      .register();
   public static final BlockEntry<TweakerminalBlock> TWEAKERMINAL = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("tweakerminal", TweakerminalBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Tweakerminal")
      .register();
   public static final BlockEntry<EasyConnectorBlock> CONNECTOR = ((BlockBuilder)((BlockBuilder)ControlCraft.REGISTRATE
            .block("easy_connector", EasyConnectorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Easy Connector")
      .register();

   public static void register() {
   }

   static {
      ControlCraft.REGISTRATE.setCreativeTab(ControlCraftCreativeTabs.CIMULINK);
   }
}
