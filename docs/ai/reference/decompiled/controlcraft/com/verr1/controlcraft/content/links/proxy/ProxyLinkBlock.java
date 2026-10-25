/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.links.proxy;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.proxy.ProxyLinkBlockEntity;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class ProxyLinkBlock
extends CimulinkBlock<ProxyLinkBlockEntity> {
    public static final String ID = "link_proxy";

    public ProxyLinkBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createProxyScreen(p));
    }

    public void m_6861_(BlockState state, Level world, BlockPos pos, Block otherBlock, BlockPos neighborPos, boolean isMoving) {
        if (world.f_46443_) {
            return;
        }
        Direction direction = Direction.m_122378_((int)(neighborPos.m_123341_() - pos.m_123341_()), (int)(neighborPos.m_123342_() - pos.m_123342_()), (int)(neighborPos.m_123343_() - pos.m_123343_()));
        if (direction == null) {
            return;
        }
        if (direction != ((Direction)state.m_61143_((Property)f_52588_)).m_122424_()) {
            return;
        }
        this.withBlockEntityDo((BlockGetter)world, pos, be -> be.updateAttachedPlant(false));
    }

    public Class<ProxyLinkBlockEntity> getBlockEntityClass() {
        return ProxyLinkBlockEntity.class;
    }

    public BlockEntityType<? extends ProxyLinkBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.PROXY_BLOCKENTITY.get();
    }
}

