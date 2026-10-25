package com.verr1.controlcraft.content.items;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.links.integration.LuaBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.LuacuitScript;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLPaths;
import org.luaj.vm2.LuaError;

public class LuaCompilerItem extends Item {
   public static final Path LUALINKS = FMLPaths.GAMEDIR.get().resolve("lualinks");

   public LuaCompilerItem(Properties property) {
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
            BlockEntityGetter.getLevelBlockEntityAt(world, pos, LuaBlockEntity.class)
               .ifPresentOrElse(
                  cbe -> {
                     try {
                        cbe.loadCircuit(nbtHolder);
                        cbe.linkPort()
                           .setValuesOnly(
                              nbtHolder.definedInputs().stream().map(in -> new IntegrationPortStatus(in, nbtHolder.getDefault(in), true, false)).toList()
                           );
                        cbe.setDeviceName(stack.m_41786_().getString());
                     } catch (IllegalArgumentException var5x) {
                        player.m_213846_(Component.m_237113_("Failed to load circuit: " + var5x.getMessage()));
                     }
                  },
                  () -> player.m_213846_(Component.m_237113_("Not a circuit block found at the selected position."))
               );
         }
      }

      return InteractionResult.PASS;
   }

   public static void load(String loader, String saveName, ItemStack stack) throws IOException {
      try {
         String code = loadCode(loader, saveName);
         LuacuitScript ls = LuacuitScript.fromCode(code);
         stack.m_41784_().m_128365_("luaNbt", ls.serialize());
      } catch (LuaError | LuaOvertimeException var5) {
         throw new IllegalArgumentException("Failed to compile Lua script: " + var5.getMessage());
      }
   }

   public static Path resolveLuaPath(String loader, String saveName) throws IOException {
      Path directFile = LUALINKS.resolve(saveName + ".lua").toAbsolutePath();
      if (Files.exists(directFile)) {
         return directFile;
      } else {
         Path scopedFile = null;
         if (loader != null && !loader.isBlank()) {
            scopedFile = LUALINKS.resolve(loader).resolve(saveName + ".lua").toAbsolutePath();
            if (Files.exists(scopedFile)) {
               return scopedFile;
            }
         }

         if (scopedFile == null) {
            throw new FileNotFoundException("Lua script not found: " + directFile);
         } else {
            throw new FileNotFoundException("Lua script not found: " + directFile + " or " + scopedFile);
         }
      }
   }

   public static String loadCode(String loader, String saveName) throws IOException {
      return loadLua(resolveLuaPath(loader, saveName).toString());
   }

   public static CompoundTag loadTag(String saveName) {
      Path file = LUALINKS.resolve(saveName + ".lua").toAbsolutePath();

      try {
         String code = loadLua(file.toString());
         return CompoundTagBuilder.create().withString("code", code).build();
      } catch (IOException var3) {
         throw new RuntimeException(var3);
      } catch (LuaError | LuaOvertimeException var4) {
         throw new IllegalArgumentException("Failed to compile Lua script: " + var4.getMessage());
      }
   }

   public static void saveTag(CompoundTag tag, String uploaded, String uploader) {
      Path file = LUALINKS.resolve(uploader).resolve(uploaded + ".lua").toAbsolutePath();
      String code = tag.m_128461_("code");

      try {
         Path parent = file.getParent();
         if (parent != null) {
            Files.createDirectories(parent);
            Path tmp = Files.createTempFile(parent, uploaded + "-", ".lua.tmp");
            Files.writeString(tmp, code);

            try {
               Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException var8) {
               Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
         } else {
            ControlCraft.LOGGER.error("Fail to get parent when try to save uploaded lua");
         }
      } catch (IOException var9) {
         throw new RuntimeException(var9);
      }
   }

   public static String loadLua(String path) throws IOException {
      String content = Files.readString(Path.of(path), StandardCharsets.UTF_8);
      return !content.isEmpty() && content.charAt(0) == '\ufeff' ? content.substring(1) : content;
   }
}
