package com.verr1.controlcraft.foundation.cimulink.standalone;

import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.standalone.projects.CCRP;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

public class CimulinkStandalone {
   static String DataPath = System.getProperty("user.dir") + "\\src\\main\\resources\\data\\vscontrolcraft\\cimulinks\\";

   public static void save(CircuitNbt nbt, Path folder, String saveName) {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("circuitNbt", nbt.serialize());
      tag.m_128365_("sel0", new CompoundTag());
      tag.m_128365_("sel1", new CompoundTag());
      Path file = folder.resolve(saveName + ".nbt").toAbsolutePath();

      try {
         Files.createDirectories(folder);

         try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE)) {
            NbtIo.m_128947_(tag, out);
         }
      } catch (IOException var10) {
         throw new RuntimeException(var10);
      }
   }

   public static void main(String[] args) {
      save(CCRP.cannon8().evaluate().buildContext(), Path.of(DataPath), "cannon8");
   }
}
