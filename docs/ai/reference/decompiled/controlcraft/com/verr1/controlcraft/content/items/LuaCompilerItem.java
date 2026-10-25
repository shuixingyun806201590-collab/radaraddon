/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.fml.loading.FMLPaths
 *  org.luaj.vm2.LuaError
 */
package com.verr1.controlcraft.content.items;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.links.integration.LuaBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.LuacuitLinkPort;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLPaths;
import org.luaj.vm2.LuaError;

public class LuaCompilerItem
extends Item {
    public static final Path LUALINKS = FMLPaths.GAMEDIR.get().resolve("lualinks");

    public LuaCompilerItem(Item.Properties property) {
        super(property.m_41487_(1));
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
            if (nbt.m_128441_("luaNbt")) {
                CompoundTag circuitNbt = nbt.m_128469_("luaNbt");
                LuacuitScript nbtHolder = LuacuitScript.deserialize(circuitNbt);
                BlockEntityGetter.getLevelBlockEntityAt(world, pos, LuaBlockEntity.class).ifPresentOrElse(cbe -> {
                    try {
                        cbe.loadCircuit(nbtHolder);
                        ((LuacuitLinkPort)cbe.linkPort()).setValuesOnly(nbtHolder.definedInputs().stream().map(in -> new IntegrationPortStatus((String)in, nbtHolder.getDefault((String)in), true, false)).toList());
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

    public static void load(String loader, String saveName, ItemStack stack) throws IOException {
        try {
            String code = LuaCompilerItem.loadCode(loader, saveName);
            LuacuitScript ls = LuacuitScript.fromCode(code);
            stack.m_41784_().m_128365_("luaNbt", (Tag)ls.serialize());
        }
        catch (LuaOvertimeException | LuaError e) {
            throw new IllegalArgumentException("Failed to compile Lua script: " + e.getMessage());
        }
    }

    public static Path resolveLuaPath(String loader, String saveName) throws IOException {
        Path directFile = LUALINKS.resolve(saveName + ".lua").toAbsolutePath();
        if (Files.exists(directFile, new LinkOption[0])) {
            return directFile;
        }
        Path scopedFile = null;
        if (loader != null && !loader.isBlank() && Files.exists(scopedFile = LUALINKS.resolve(loader).resolve(saveName + ".lua").toAbsolutePath(), new LinkOption[0])) {
            return scopedFile;
        }
        if (scopedFile == null) {
            throw new FileNotFoundException("Lua script not found: " + String.valueOf(directFile));
        }
        throw new FileNotFoundException("Lua script not found: " + String.valueOf(directFile) + " or " + String.valueOf(scopedFile));
    }

    public static String loadCode(String loader, String saveName) throws IOException {
        return LuaCompilerItem.loadLua(LuaCompilerItem.resolveLuaPath(loader, saveName).toString());
    }

    public static CompoundTag loadTag(String saveName) {
        Path file = LUALINKS.resolve(saveName + ".lua").toAbsolutePath();
        try {
            String code = LuaCompilerItem.loadLua(file.toString());
            return CompoundTagBuilder.create().withString("code", code).build();
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
        catch (LuaOvertimeException | LuaError e) {
            throw new IllegalArgumentException("Failed to compile Lua script: " + e.getMessage());
        }
    }

    public static void saveTag(CompoundTag tag, String uploaded, String uploader) {
        Path file = LUALINKS.resolve(uploader).resolve(uploaded + ".lua").toAbsolutePath();
        String code = tag.m_128461_("code");
        try {
            Path parent = file.getParent();
            if (parent == null) {
                ControlCraft.LOGGER.error("Fail to get parent when try to save uploaded lua");
                return;
            }
            Files.createDirectories(parent, new FileAttribute[0]);
            Path tmp = Files.createTempFile(parent, uploaded + "-", ".lua.tmp", new FileAttribute[0]);
            Files.writeString(tmp, (CharSequence)code, new OpenOption[0]);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static String loadLua(String path) throws IOException {
        String content = Files.readString(Path.of(path, new String[0]), StandardCharsets.UTF_8);
        if (!content.isEmpty() && content.charAt(0) == '\ufeff') {
            return content.substring(1);
        }
        return content;
    }
}

