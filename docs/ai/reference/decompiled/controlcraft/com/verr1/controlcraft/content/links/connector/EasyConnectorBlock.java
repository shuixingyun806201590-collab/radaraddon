/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.links.connector;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.connector.EasyConnectorBlockEntity;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class EasyConnectorBlock
extends CimulinkBlock<EasyConnectorBlockEntity> {
    public static final String ID = "easy_connector";

    public EasyConnectorBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createEasyConnector(p));
    }

    public Class<EasyConnectorBlockEntity> getBlockEntityClass() {
        return EasyConnectorBlockEntity.class;
    }

    public BlockEntityType<? extends EasyConnectorBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.CONNECTOR_BLOCKENTITY.get();
    }
}

