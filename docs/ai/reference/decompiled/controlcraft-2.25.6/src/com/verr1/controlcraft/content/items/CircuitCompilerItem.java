package com.verr1.controlcraft.content.items;

import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLPaths;

public class CircuitCompilerItem extends Item {
   public static final Path CIMULINKS = FMLPaths.GAMEDIR.get().resolve("cimulinks");

   public CircuitCompilerItem(Properties p_41383_) {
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
               } catch (IllegalArgumentException var5x) {
                  player.m_213846_(Component.m_237113_("Failed to load circuit: " + var5x.getMessage()));
               }
            }, () -> player.m_213846_(Component.m_237113_("Not a circuit block found at the selected position.")));
         }
      }

      return InteractionResult.PASS;
   }

   public static void save(String saveName, ItemStack stack) {
      Path file = CIMULINKS.resolve(saveName + ".nbt").toAbsolutePath();
      CompoundTag data = stack.m_41784_();

      try {
         Files.createDirectories(CIMULINKS);

         try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE)) {
            NbtIo.m_128947_(data, out);
         }
      } catch (IOException var9) {
         throw new RuntimeException(var9);
      }
   }

   public static void load(String loader, String saveName, ItemStack stack) throws IOException {
      Path file = CIMULINKS.resolve(saveName + ".nbt").toAbsolutePath();
      if (!Files.exists(file)) {
         file = CIMULINKS.resolve(loader).resolve(saveName + ".nbt").toAbsolutePath();
      }

      InputStream in = Files.newInputStream(file, StandardOpenOption.CREATE);
      CompoundTag tag = NbtIo.m_128939_(in);
      stack.m_41751_(tag);
   }

   public static CompoundTag loadTag(String saveName) {
      Path file = CIMULINKS.resolve(saveName + ".nbt").toAbsolutePath();

      try {
         CompoundTag var3;
         try (InputStream in = Files.newInputStream(file, StandardOpenOption.CREATE)) {
            var3 = NbtIo.m_128939_(in);
         }

         return var3;
      } catch (IOException var7) {
         throw new RuntimeException(var7);
      }
   }

   public static void saveTag(CompoundTag uploaded, String saveName, String uploader) {
      Path file = CIMULINKS.resolve(uploader).resolve(saveName + ".nbt").toAbsolutePath();

      try {
         Files.createDirectories(CIMULINKS);

         try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE)) {
            NbtIo.m_128947_(uploaded, out);
         }
      } catch (IOException var9) {
         throw new RuntimeException(var9);
      }
   }
}
