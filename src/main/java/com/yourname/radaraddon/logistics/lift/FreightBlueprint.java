package com.yourname.radaraddon.logistics.lift;

import com.yourname.radaraddon.deadlystrike.DsBundledAiSchematics;
import com.yourname.radaraddon.wingman.LoyalWingmanContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Immutable geometry shared between the Create body and the far shell. No captured inventories or actors. */
final class FreightBlueprint {
    private static final Set<String> FILES = Set.copyOf(DsBundledAiSchematics.files());
    private static final Map<String, Optional<FreightBlueprint>> CACHE = new ConcurrentHashMap<>();
    final String key;
    final Map<BlockPos, BlockState> cells;
    final Map<BlockPos, CompoundTag> visuals;
    final AABB box;
    final float nose;
    final double wheelbase, track;

    private FreightBlueprint(String key, Map<BlockPos, BlockState> cells, Map<BlockPos, CompoundTag> visuals,
                             AABB box, Direction facing, AABB tires) {
        this.key = key;
        this.cells = Collections.unmodifiableMap(cells);
        this.visuals = Collections.unmodifiableMap(visuals);
        this.box = box;
        nose = facing.toYRot();
        boolean x = facing.getAxis() == Direction.Axis.X;
        wheelbase = tires == null ? (x ? box.getXsize() : box.getZsize()) * .6 :
                Math.max(1, (x ? tires.getXsize() : tires.getZsize()) - 1);
        track = tires == null ? (x ? box.getZsize() : box.getXsize()) * .65 :
                Math.max(1, (x ? tires.getZsize() : tires.getXsize()) - 1);
    }

    static FreightBlueprint forKind(FreightKind kind) {
        // Only server-side mapping matters. Send the resolved key so clients need no matching property.
        String name = System.getProperty("radaraddon.freight.blueprint." + kind.name().toLowerCase(Locale.ROOT),
                kind.blueprint);
        FreightBlueprint resolved = byKey(name);
        return resolved == null ? byKey(kind.blueprint) : resolved;
    }

    static FreightBlueprint byKey(String name) {
        if (name.length() > 96 || name.indexOf(':') <= 0) return null;
        String path = name.replace(':', '-') + ".nbt";
        if (!FILES.contains(path)) return null;
        return CACHE.computeIfAbsent(name, FreightBlueprint::read).orElse(null);
    }

    private static Optional<FreightBlueprint> read(String key) {
        String path = "/data/radaraddon/ai_schematics/" + key.replace(':', '-') + ".nbt";
        try (InputStream in = FreightBlueprint.class.getResourceAsStream(path)) {
            if (in == null) throw new IOException("Missing bundled resource " + path);
            CompoundTag root = NbtIo.readCompressed(in);
            CompoundTag registered = root.getCompound("schematicsKey");
            if (!key.equals(registered.getString("namespace") + ":" + registered.getString("name")))
                throw new IOException("Mismatched schematic key " + key);
            CompoundTag data = root.getCompound("schematicsContent");
            CompoundTag palette = data.getCompound("offset_palette");
            CompoundTag blocks = data.getCompound("block_data");
            CompoundTag tags = data.getCompound("saved_be_tags");
            Map<Integer, BlockState> states = new HashMap<>();
            Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
            Map<BlockPos, CompoundTag> visuals = new HashMap<>();
            AABB bounds = null, tires = null;
            Direction nose = Direction.SOUTH;
            for (String id : blocks.getAllKeys().stream().sorted().toList()) {
                if (!blocks.contains(id, Tag.TAG_COMPOUND)) continue;
                CompoundTag cell = blocks.getCompound(id);
                int index = cell.getInt("paletteId");
                CompoundTag entry = palette.getCompound(Integer.toString(index));
                BlockState state = states.computeIfAbsent(index,
                        i -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry));
                if (state.isAir()) continue;
                String name = entry.getString("Name");
                if (name.equals("radaraddon:ground_ai_core") || name.equals("taov_core:ai_flight")) {
                    Direction facing = Direction.byName(entry.getCompound("Properties").getString("facing"));
                    if (facing != null && facing.getAxis().isHorizontal()) nose = facing;
                }
                BlockPos p = BlockPos.of(cell.getLong("pos"));
                cells.put(p, state);
                AABB voxel = new AABB(p);
                bounds = bounds == null ? voxel : bounds.minmax(voxel);
                if (name.contains("car_tire")) tires = tires == null ? voxel : tires.minmax(voxel);
                if (!cell.contains("extraDataId")) continue;
                int extra = cell.getInt("extraDataId");
                CompoundTag be = tags.getCompound("element_" + extra);
                if (be.isEmpty()) be = tags.getCompound(Integer.toString(extra));
                String type = be.getString("id");
                if (!type.contains("copycat") && !type.startsWith("copyfoxies:") &&
                        !type.equals("radaraddon:heli_rotor") && !type.equals("radaraddon:car_tire")) continue;
                CompoundTag visual = new CompoundTag();
                for (String field : new String[]{"id", "Material", "material_data", "EnableCT", "Integrity", "TuneHeight"})
                    if (be.contains(field)) visual.put(field, be.get(field).copy());
                visuals.put(p, visual);
            }
            if (bounds == null) throw new IOException("Empty transport " + key);
            // Rebase the long aircraft on its centre so the moving light volume follows the fuselage.
            Vec3 center = bounds.getCenter();
            BlockPos offset = BlockPos.containing(center);
            Map<BlockPos, BlockState> local = new LinkedHashMap<>();
            Map<BlockPos, CompoundTag> metadata = new HashMap<>();
            cells.forEach((p, s) -> local.put(p.subtract(offset), s));
            visuals.forEach((p, t) -> metadata.put(p.subtract(offset), t));
            return Optional.of(new FreightBlueprint(key, local, metadata,
                    bounds.move(-offset.getX(), -offset.getY(), -offset.getZ()), nose, tires));
        } catch (IOException | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("Cannot read logistics schematic {}", key, e);
            return Optional.empty();
        }
    }

    LoyalWingmanContraption body(boolean render) {
        LoyalWingmanContraption body = new LoyalWingmanContraption();
        body.anchor = BlockPos.ZERO;
        body.bounds = box;
        cells.forEach((p, state) -> {
            CompoundTag visual = render ? visuals.get(p) : null;
            body.getBlocks().put(p, new StructureBlockInfo(p, state, visual == null ? null : visual.copy()));
        });
        return body;
    }
}
