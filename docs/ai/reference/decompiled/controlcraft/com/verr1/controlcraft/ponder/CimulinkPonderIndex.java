/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.PonderRegistrationHelper
 *  com.tterrag.registrate.util.entry.ItemProviderEntry
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.ponder;

import com.simibubi.create.foundation.ponder.PonderRegistrationHelper;
import com.tterrag.registrate.util.entry.ItemProviderEntry;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.scenes.CCBridgeScene;
import com.verr1.controlcraft.ponder.scenes.CircuitScene;
import com.verr1.controlcraft.ponder.scenes.CombinationalScene;
import com.verr1.controlcraft.ponder.scenes.FFScene;
import com.verr1.controlcraft.ponder.scenes.GatesScene;
import com.verr1.controlcraft.ponder.scenes.IMUScene;
import com.verr1.controlcraft.ponder.scenes.IOScene;
import com.verr1.controlcraft.ponder.scenes.ProxyScene;
import com.verr1.controlcraft.ponder.scenes.ShifterScene;
import com.verr1.controlcraft.registry.CimulinkBlocks;
import com.verr1.controlcraft.registry.ControlCraftItems;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class CimulinkPonderIndex {
    private static final PonderRegistrationHelper PONDER_HELPER = new PonderRegistrationHelper("vscontrolcraft");

    @OnlyIn(value=Dist.CLIENT)
    public static void register() {
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.LOGIC_GATE}).addStoryBoard("cimulink/base", GatesScene::scene);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{ControlCraftItems.CIRCUIT_COMPILER}).addStoryBoard("cimulink/base", BasicScene::scene_0).addStoryBoard("cimulink/base", BasicScene::scene_1).addStoryBoard("cimulink/base", BasicScene::scene_2).addStoryBoard("cimulink/base", BasicScene::scene_3);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.INPUT, CimulinkBlocks.OUTPUT}).addStoryBoard("cimulink/base", IOScene::scene);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.FF}).addStoryBoard("cimulink/base", FFScene::scene).addStoryBoard("cimulink/base", FFScene::scene_1);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.SHIFTER}).addStoryBoard("cimulink/base", ShifterScene::scene).addStoryBoard("cimulink/base", ShifterScene::scene_1);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.FMA}).addStoryBoard("cimulink/base", CombinationalScene::fma);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.MUX}).addStoryBoard("cimulink/base", CombinationalScene::mux);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.COMPARATOR}).addStoryBoard("cimulink/base", CombinationalScene::cmp);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.PROXY}).addStoryBoard("cimulink/base", ProxyScene::scene);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.SENSOR}).addStoryBoard("cimulink/base", IMUScene::scene);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.CIRCUIT}).addStoryBoard("cimulink/base", CircuitScene::scene).addStoryBoard("cimulink/base", CircuitScene::scene_1);
        PONDER_HELPER.forComponents(new ItemProviderEntry[]{CimulinkBlocks.CC_BRIDGE}).addStoryBoard("cimulink/base", CCBridgeScene::scene);
    }
}

