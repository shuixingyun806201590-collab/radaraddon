/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.NbtIo
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.fml.loading.FMLPaths
 */
package com.verr1.controlcraft.content.items;

import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLPaths;

public class CircuitCompilerItem
extends Item {
    public static final Path CIMULINKS = FMLPaths.GAMEDIR.get().resolve("cimulinks");

    public CircuitCompilerItem(Item.Properties p_41383_) {
        super(p_41383_);
    }

    public InteractionResult m_6225_(UseOnContext context) {
        Level world = context.m_43725_();
        if (!world.f_46443_) {
            ItemStack stack = context.m_43722_();
            Player player = context.m_43723_();
            BlockPos pos = context.m_8083_();
            if (player == null) {
                return InteractionResult.FAIL;
            }
            CompoundTag nbt = stack.m_41784_();
            if (nbt.m_128441_("circuitNbt")) {
                CompoundTag circuitNbt = nbt.m_128469_("circuitNbt");
                CircuitNbt nbtHolder = CircuitNbt.deserialize(circuitNbt);
                BlockEntityGetter.getLevelBlockEntityAt(world, pos, CircuitBlockEntity.class).ifPresentOrElse(cbe -> {
                    try {
                        cbe.loadCircuit(nbtHolder);
                        cbe.setDeviceName(stack.m_41786_().getString());
                    }
                    catch (IllegalArgumentException e) {
                        player.m_213846_((Component)Component.m_237113_((String)("Failed to load circuit: " + e.getMessage())));
                    }
                }, () -> player.m_213846_((Component)Component.m_237113_((String)"Not a circuit block found at the selected position.")));
            }
        }
        return InteractionResult.PASS;
    }

    public static void save(String saveName, ItemStack stack) {
        Path file = CIMULINKS.resolve(saveName + ".nbt").toAbsolutePath();
        CompoundTag data = stack.m_41784_();
        try {
            Files.createDirectories(CIMULINKS, new FileAttribute[0]);
            try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE);){
                NbtIo.m_128947_((CompoundTag)data, (OutputStream)out);
            }
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static void load(String loader, String saveName, ItemStack stack) throws IOException {
        Path file = CIMULINKS.resolve(saveName + ".nbt").toAbsolutePath();
        if (!Files.exists(file, new LinkOption[0])) {
            file = CIMULINKS.resolve(loader).resolve(saveName + ".nbt").toAbsolutePath();
        }
        InputStream in = Files.newInputStream(file, StandardOpenOption.CREATE);
        CompoundTag tag = NbtIo.m_128939_((InputStream)in);
        stack.m_41751_(tag);
    }

    public static CompoundTag loadTag(String saveName) {
        CompoundTag compoundTag;
        block8: {
            Path file = CIMULINKS.resolve(saveName + ".nbt").toAbsolutePath();
            InputStream in = Files.newInputStream(file, StandardOpenOption.CREATE);
            try {
                compoundTag = NbtIo.m_128939_((InputStream)in);
                if (in == null) break block8;
            }
            catch (Throwable throwable) {
                try {
                    if (in != null) {
                        try {
                            in.close();
                        }
                        catch (Throwable throwable2) {
                            throwable.addSuppressed(throwable2);
                        }
                    }
                    throw throwable;
                }
                catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }
            in.close();
        }
        return compoundTag;
    }

    public static void saveTag(CompoundTag uploaded, String saveName, String uploader) {
        Path file = CIMULINKS.resolve(uploader).resolve(saveName + ".nbt").toAbsolutePath();
        try {
            Files.createDirectories(CIMULINKS, new FileAttribute[0]);
            try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE);){
                NbtIo.m_128947_((CompoundTag)uploaded, (OutputStream)out);
            }
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}

