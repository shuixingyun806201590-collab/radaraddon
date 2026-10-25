/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.logging.LogUtils
 *  com.simibubi.create.foundation.data.CreateRegistrate
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.server.packs.resources.PreparableReloadListener
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.common.MinecraftForge
 *  net.minecraftforge.event.AddReloadListenerEvent
 *  net.minecraftforge.event.server.ServerStartingEvent
 *  net.minecraftforge.eventbus.api.EventPriority
 *  net.minecraftforge.eventbus.api.IEventBus
 *  net.minecraftforge.eventbus.api.SubscribeEvent
 *  net.minecraftforge.fml.DistExecutor
 *  net.minecraftforge.fml.ModLoadingContext
 *  net.minecraftforge.fml.common.Mod
 *  net.minecraftforge.fml.config.IConfigSpec
 *  net.minecraftforge.fml.config.ModConfig$Type
 *  net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent
 *  net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext
 *  org.joml.Random
 *  org.slf4j.Logger
 */
package com.verr1.controlcraft;

import com.mojang.logging.LogUtils;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import com.verr1.controlcraft.content.compact.shaolib.ShaoLibCompact;
import com.verr1.controlcraft.content.compact.tweak.TweakControllerCompact;
import com.verr1.controlcraft.content.compact.vssw.VSSWCompact;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.LuaScriptLoader;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.ponder.CimulinkPonderIndex;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import com.verr1.controlcraft.registry.CimulinkBlocks;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import com.verr1.controlcraft.registry.ControlCraftCreativeTabs;
import com.verr1.controlcraft.registry.ControlCraftDataGen;
import com.verr1.controlcraft.registry.ControlCraftEntities;
import com.verr1.controlcraft.registry.ControlCraftItems;
import com.verr1.controlcraft.registry.ControlCraftMenuTypes;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.IConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.joml.Random;
import org.slf4j.Logger;

@Mod(value="vscontrolcraft")
public class ControlCraft {
    public static final String MODID = "vscontrolcraft";
    public static final Random RANDOM_GENERATOR = new Random();
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final CreateRegistrate REGISTRATE = CreateRegistrate.create((String)"vscontrolcraft");

    public ControlCraft() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        REGISTRATE.registerEventListeners(modEventBus);
        modEventBus.addListener(this::commonSetup);
        ControlCraftCreativeTabs.register(modEventBus);
        ControlCraftBlocks.register();
        ControlCraftEntities.register();
        ControlCraftBlockEntities.register();
        CimulinkBlocks.register();
        CimulinkBlockEntities.register();
        ControlCraftPackets.registerPackets();
        ControlCraftItems.register();
        ControlCraftMenuTypes.register();
        ControlCraftDataGen.registerEnumDescriptions();
        CimulinkFactory.register();
        TweakControllerCompact.init();
        CreateBigCannonsCompact.init();
        ShaoLibCompact.init();
        VSSWCompact.init();
        modEventBus.addListener(EventPriority.LOWEST, ControlCraftDataGen::gatherData);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> ControlCraftClient::clientInit);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> ControlCraftServer::ServerInit);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> CimulinkPonderIndex::register);
        MinecraftForge.EVENT_BUS.register((Object)this);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, (IConfigSpec)BlockPropertyConfig.SPEC);
    }

    public ControlCraft(FMLJavaModLoadingContext context) {
        IEventBus modEventBus = context.getModEventBus();
        REGISTRATE.registerEventListeners(modEventBus);
        modEventBus.addListener(this::commonSetup);
        ControlCraftCreativeTabs.register(modEventBus);
        ControlCraftBlocks.register();
        ControlCraftEntities.register();
        ControlCraftBlockEntities.register();
        CimulinkBlocks.register();
        CimulinkBlockEntities.register();
        ControlCraftPackets.registerPackets();
        ControlCraftItems.register();
        ControlCraftMenuTypes.register();
        ControlCraftDataGen.registerEnumDescriptions();
        CimulinkFactory.register();
        TweakControllerCompact.init();
        CreateBigCannonsCompact.init();
        ShaoLibCompact.init();
        VSSWCompact.init();
        modEventBus.addListener(EventPriority.LOWEST, ControlCraftDataGen::gatherData);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> ControlCraftClient::clientInit);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> ControlCraftServer::ServerInit);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> CimulinkPonderIndex::register);
        MinecraftForge.EVENT_BUS.register((Object)this);
        context.registerConfig(ModConfig.Type.COMMON, (IConfigSpec)BlockPropertyConfig.SPEC);
    }

    private void config(ModLoadingContext context) {
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("HELLO FROM COMMON SETUP");
        if (BlockPropertyConfig._CC_OVERCLOCKING) {
            LOGGER.info("CC OverClocked");
        }
    }

    @SubscribeEvent
    public void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener((PreparableReloadListener)new LuaScriptLoader());
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("HELLO from server starting");
    }

    public static ResourceLocation asResource(String path) {
        return new ResourceLocation(MODID, path);
    }
}

