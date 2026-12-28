package com.yourname.radaraddon.logistics.lift;

import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import java.nio.file.Path;

public final class FreightVisualCheck {
    public static void main(String[] args) throws Exception {
        Path blueprints = Path.of("src/main/resources/data/radaraddon/ai_schematics");
        for (String key : new String[]{"default-ch53-lift", "default-ch53", "default-ch53-2"}) {
            var root = NbtIo.readCompressed(blueprints.resolve(key + ".nbt").toFile()).getCompound("schematicsContent");
            var data = root.getCompound("block_data");
            var tags = root.getCompound("saved_be_tags");
            int single = 0, multi = 0, rotors = 0;
            for (String id : data.getAllKeys()) {
                var block = data.getCompound(id);
                if (!block.contains("extraDataId")) continue;
                var raw = tags.getCompound("element_" + block.getInt("extraDataId"));
                var visual = FreightVisuals.read(raw);
                if (visual == null) continue;
                if (raw.getString("id").equals("copycats:copycat")) {
                    ++single;
                    for (String k : new String[]{"Item", "Material", "EnableCT"})
                        if (!visual.contains(k) || !visual.get(k).equals(raw.get(k))) throw new AssertionError(k);
                    if (visual.get("Item") == raw.get("Item")) throw new AssertionError("aliased Item");
                } else if (raw.getString("id").equals("copycats:multistate_copycat")) {
                    ++multi;
                    if (!visual.getCompound("material_data").equals(raw.getCompound("material_data")))
                        throw new AssertionError("part data");
                } else if (raw.getString("id").equals("radaraddon:heli_rotor")) {
                    ++rotors;
                    var p = BlockPos.of(block.getLong("pos"));
                    if (key.equals("default-ch53")) {
                        if (!p.equals(new BlockPos(-1,4,0)) && !p.equals(new BlockPos(-20,5,-1)))
                            throw new AssertionError(p);
                    } else if (!p.equals(new BlockPos(0,4,-1)) && !p.equals(new BlockPos(1,5,-20)))
                        throw new AssertionError(p);
                }
                for (String k : new String[]{"x","y","z","KineticPos","ForgeData","ForgeCaps","Items","CmdThrust"})
                    if (visual.contains(k)) throw new AssertionError("leak " + k);
            }
            boolean lift = key.endsWith("lift");
            if (single != (lift ? 303 : 305) || multi != (lift ? 160 : 163) || rotors != 2)
                throw new AssertionError(key + " " + single + " " + multi + " " + rotors);
            System.out.println(key + " single=" + single + " parts=" + multi + " rotors=" + rotors);
        }
        var alias = new CompoundTag();
        alias.putString("id","CopyFoxies:Test");
        alias.put("material",new CompoundTag());
        alias.put("item",new CompoundTag());
        alias.put("Slots",new ListTag());
        var image = FreightVisuals.read(alias);
        if (!image.contains("Material") || !image.contains("Item") || !image.contains("Slots") ||
                !image.getString("id").equals("copyfoxies:test")) throw new AssertionError("aliases");
    }
}
