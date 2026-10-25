/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.NbtIo
 *  net.minecraft.nbt.Tag
 */
package com.verr1.controlcraft.foundation.cimulink.standalone;

import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.standalone.projects.CCRP;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

public class CimulinkStandalone {
    static String DataPath = System.getProperty("user.dir") + "\\src\\main\\resources\\data\\vscontrolcraft\\cimulinks\\";

    public static void save(CircuitNbt nbt, Path folder, String saveName) {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("circuitNbt", (Tag)nbt.serialize());
        tag.m_128365_("sel0", (Tag)new CompoundTag());
        tag.m_128365_("sel1", (Tag)new CompoundTag());
        Path file = folder.resolve(saveName + ".nbt").toAbsolutePath();
        try {
            Files.createDirectories(folder, new FileAttribute[0]);
            try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE);){
                NbtIo.m_128947_((CompoundTag)tag, (OutputStream)out);
            }
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static void main(String[] args) {
        CimulinkStandalone.save(CCRP.cannon8().evaluate().buildContext(), Path.of(DataPath, new String[0]), "cannon8");
    }
}

