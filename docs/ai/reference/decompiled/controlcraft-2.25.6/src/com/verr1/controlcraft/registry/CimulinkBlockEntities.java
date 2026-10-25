package com.verr1.controlcraft.registry;

import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.links.bus.BusBlockEntity;
import com.verr1.controlcraft.content.links.ccbridge.CCBridgeBlockEntity;
import com.verr1.controlcraft.content.links.comparator.ComparatorBlockEntity;
import com.verr1.controlcraft.content.links.connector.EasyConnectorBlockEntity;
import com.verr1.controlcraft.content.links.ff.FFBlockEntity;
import com.verr1.controlcraft.content.links.fma.LinearAdderBlockEntity;
import com.verr1.controlcraft.content.links.func.FunctionsBlockEntity;
import com.verr1.controlcraft.content.links.input.InputPortBlockEntity;
import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.content.links.integration.LuaBlockEntity;
import com.verr1.controlcraft.content.links.logic.FlexibleGateBlockEntity;
import com.verr1.controlcraft.content.links.logic.LogicGateBlockEntity;
import com.verr1.controlcraft.content.links.mux2.Mux2BlockEntity;
import com.verr1.controlcraft.content.links.output.OutputPortBlockEntity;
import com.verr1.controlcraft.content.links.proxy.ProxyLinkBlockEntity;
import com.verr1.controlcraft.content.links.scope.OscilloscopeBlockEntity;
import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.content.links.shifter.ShifterLinkBlockEntity;
import com.verr1.controlcraft.content.links.signal.DirectCurrentBlockEntity;
import com.verr1.controlcraft.content.links.tweakerminal.TweakerminalBlockEntity;
import com.verr1.controlcraft.render.CimulinkSocketRenderer;
import com.verr1.controlcraft.render.OscilloscopeBlockEntityRenderer;

public class CimulinkBlockEntities {
   public static final BlockEntityEntry<LogicGateBlockEntity> LOGIC_GATE_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("logic_gates", LogicGateBlockEntity::new)
      .validBlock(CimulinkBlocks.LOGIC_GATE)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<FlexibleGateBlockEntity> FLEXIBLE_GATE_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("flexible_gate", FlexibleGateBlockEntity::new)
      .validBlock(CimulinkBlocks.FLEXIBLE_GATE)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<FFBlockEntity> FF_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ff", FFBlockEntity::new)
      .validBlock(CimulinkBlocks.FF)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<InputPortBlockEntity> INPUT_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("input_link", InputPortBlockEntity::new)
      .validBlock(CimulinkBlocks.INPUT)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<OutputPortBlockEntity> OUTPUT_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("output_link", OutputPortBlockEntity::new)
      .validBlock(CimulinkBlocks.OUTPUT)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<ShifterLinkBlockEntity> SHIFTER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("shifter", ShifterLinkBlockEntity::new)
      .validBlock(CimulinkBlocks.SHIFTER)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<LinearAdderBlockEntity> FMA_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("fma", LinearAdderBlockEntity::new)
      .validBlock(CimulinkBlocks.FMA)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<Mux2BlockEntity> MUX_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("mux", Mux2BlockEntity::new)
      .validBlock(CimulinkBlocks.MUX)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<ComparatorBlockEntity> COMPARATOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("comparator", ComparatorBlockEntity::new)
      .validBlock(CimulinkBlocks.COMPARATOR)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<ProxyLinkBlockEntity> PROXY_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("link_proxy", ProxyLinkBlockEntity::new)
      .validBlock(CimulinkBlocks.PROXY)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<CircuitBlockEntity> CIRCUIT_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("circuit", CircuitBlockEntity::new)
      .validBlock(CimulinkBlocks.CIRCUIT)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<LuaBlockEntity> LUA_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("luacuit", LuaBlockEntity::new)
      .validBlock(CimulinkBlocks.LUA)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<DirectCurrentBlockEntity> DC_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("dc", DirectCurrentBlockEntity::new)
      .validBlock(CimulinkBlocks.DC)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<FunctionsBlockEntity> FUNCTIONS_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("functions", FunctionsBlockEntity::new)
      .validBlock(CimulinkBlocks.FUNCTIONS)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<SensorBlockEntity> SENSOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("link_sensor", SensorBlockEntity::new)
      .validBlock(CimulinkBlocks.SENSOR)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<CCBridgeBlockEntity> BRIDGE_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("cc_bridge", CCBridgeBlockEntity::new)
      .validBlock(CimulinkBlocks.CC_BRIDGE)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<BusBlockEntity> BUS_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("link_bus", BusBlockEntity::new)
      .validBlock(CimulinkBlocks.BUS)
      .renderer(() -> CimulinkSocketRenderer::new)
      .register();
   public static final BlockEntityEntry<OscilloscopeBlockEntity> SCOPE_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("scope", OscilloscopeBlockEntity::new)
      .validBlock(CimulinkBlocks.SCOPE)
      .renderer(() -> OscilloscopeBlockEntityRenderer::new)
      .register();
   public static final BlockEntityEntry<TweakerminalBlockEntity> TWEAKERMINAL_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("tweakerminal", TweakerminalBlockEntity::new)
      .validBlock(CimulinkBlocks.TWEAKERMINAL)
      .register();
   public static final BlockEntityEntry<EasyConnectorBlockEntity> CONNECTOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("easy_connector", EasyConnectorBlockEntity::new)
      .validBlock(CimulinkBlocks.CONNECTOR)
      .register();

   public static void register() {
   }
}
