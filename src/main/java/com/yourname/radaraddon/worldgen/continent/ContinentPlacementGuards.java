package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

/** Reject incompatible placement before it writes any house, tree or small surface pit. */
public final class ContinentPlacementGuards {
    private ContinentPlacementGuards() {}

    /** null continues native generation, otherwise the feature has been handled here. */
    public static Boolean placeFeature(Object feature, FeaturePlaceContext<?> context) {
        TerrainWorldSnapshot snapshot = ContinentGenerationSurface.snapshot(context.level());
        if (snapshot == null) return null;
        if (feature instanceof net.minecraft.world.level.levelgen.feature.RandomPatchFeature)
            return WildlandPattern.allowPatch(feature,context,snapshot) ? null : Boolean.FALSE;
        if (!allowFeature(feature, context, snapshot)) return false;
        if (feature instanceof TreeFeature && snapshot.guide().version >= ContinentGuide.FORESTS)
            return ContinentForest.place(context, snapshot);
        return null;
    }

    public static boolean allowFeature(Object feature, FeaturePlaceContext<?> context) {
        TerrainWorldSnapshot snapshot = ContinentGenerationSurface.snapshot(context.level());
        return snapshot == null || allowFeature(feature, context, snapshot);
    }

    private static boolean allowFeature(Object feature, FeaturePlaceContext<?> context, TerrainWorldSnapshot snapshot) {
        BlockPos origin = context.origin();
        if (snapshot.guide().trunks().reserved(origin.getX(),origin.getZ(),feature instanceof TreeFeature ? 9 : 3)) return false;
        if (feature instanceof TreeFeature) {
            // A 2x2 trunk/root cannot straddle the wet bank. A canopy may naturally overhang the river from dry land.
            return dryFootprint(snapshot.guide(), snapshot.table(), origin.getX() - 1, origin.getZ() - 1,
                    origin.getX() + 1, origin.getZ() + 1, 1.0);
        }
        // LakeFeature 1.20.1 writes origin.x/z .. +15 (its origin is lowered by four, not shifted horizontally).
        // Test the complete footprint: a lake starting outside must not reopen an inside column at the boundary.
        int extent = feature instanceof LakeFeature ? 15 : 0;
        return excavationAllowed(snapshot.table(), origin.getX(), origin.getZ(), origin.getX() + extent, origin.getZ() + extent);
    }

    public static StructureStart validateStructure(Structure structure, RegistryAccess registries,
            ChunkGenerator generator, long seed, StructureStart start) {
        if (start == null || !start.isValid() || !(generator instanceof NoiseBasedChunkGenerator noise)) return start;
        // Vanilla passes a ChunkAccess as Structure.generate's LevelHeightAccessor, not a WorldGenLevel. The runtime
        // router is installed only on this world's overworld generator, and carries its immutable snapshot/seed.
        if (!(noise.generatorSettings().value().noiseRouter().finalDensity() instanceof ContinentRegionDensity density)) return start;
        TerrainWorldSnapshot snapshot = density.sampler().snapshot();
        if (!snapshot.isCurrent() || snapshot.guide() == null || snapshot.guide().seed != seed || snapshot.guide().version < 3
                || snapshot.table() == null || !(snapshot.guide().hasWater() || snapshot.guide().v9())
                || structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) return start;
        Registry<Structure> registry = registries.registryOrThrow(Registries.STRUCTURE);
        boolean village = registry.getResourceKey(structure).flatMap(registry::getHolder)
                .map(holder -> holder.is(StructureTags.VILLAGE)).orElse(false);
        var id = registry.getKey(structure);
        if (!village && id != null && aquaticOrCrossing(id.getPath())) return start;
        // Check surface plans before the jigsaw, terrain-matching and path exemptions.
        // Modded settlements can omit the village tag and build a flat foundation themselves.
        WonderLayout wonders = snapshot.guide().hasWater() ? WonderLayout.forGuide(snapshot.guide()) : null;
        boolean checkRiver = village || structure instanceof JigsawStructure
                && structure.terrainAdaptation() != TerrainAdjustment.NONE;
        if (wonders == null && !checkRiver) return start;
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox box = piece.getBoundingBox();
            if (wonders != null && touchesWonder(wonders, box)) return StructureStart.INVALID_START;
            if (!checkRiver) continue;
            if (snapshot.guide().v9() && snapshot.guide().trunks().intersects(box.minX(),box.minZ(),box.maxX(),box.maxZ(),4))
                return StructureStart.INVALID_START;
            if (piece instanceof PoolElementStructurePiece pool
                    && pool.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) continue;
            if (box.getYSpan() <= 3) continue; // paths/bridge decks, not inhabitable building volumes
            if (!dryFootprint(snapshot.guide(), snapshot.table(), box.minX(), box.minZ(), box.maxX(), box.maxZ(), 4.0))
                return StructureStart.INVALID_START;
        }
        return start;
    }

    /** Protect the entire slope and a 64-block skirt, even when just one corner
     * of a long piece reaches it. Twelve blocks cover a 16-block sample square's
     * half diagonal as well as the local terrain adaptation around the plan. */
    static boolean touchesWonder(WonderLayout layout, BoundingBox box) {
        int margin = 64 + 12;
        if (!layout.intersects(box.minX()-margin, box.minZ()-margin, box.maxX()+margin, box.maxZ()+margin))
            return false;
        for (int z = box.minZ();; z = Math.min(box.maxZ(), z + 16)) {
            for (int x = box.minX();; x = Math.min(box.maxX(), x + 16)) {
                WonderSite site = layout.at(x,z,margin);
                if (site != null && WonderApproach.edge(site,x,z) <= margin) return true;
                if (x == box.maxX()) break;
            }
            if (z == box.maxZ()) break;
        }
        return false;
    }

    private static boolean aquaticOrCrossing(String path) {
        return path.contains("bridge") || path.contains("ship") || path.contains("boat") || path.contains("dock")
                || path.contains("pier") || path.contains("ocean") || path.contains("underwater");
    }

    public static boolean excavationAllowed(ZoneDistanceTable table, int minX, int minZ, int maxX, int maxZ) {
        if (table == null) return true;
        for (int z = minZ; z <= maxZ; z++) for (int x = minX; x <= maxX; x++)
            if (table.distance(x, z) <= ContinentRegion.INNER) return false;
        return true;
    }

    /**
     * Every piece's full footprint is covered, not only its centre or the start chunk. Four-block samples get an extra
     * three-block signed-distance clearance (the cell half-diagonal), so even a river grazing a corner is rejected.
     * Uses the immutable guide only: no chunk loads, feature-time heightmap or world writes.
     */
    public static boolean dryFootprint(ContinentGuide guide, ZoneDistanceTable table,
            int minX, int minZ, int maxX, int maxZ, double clearance) {
        if (guide == null || guide.version < 3 || !(guide.hasWater() || guide.v9()) || table == null) return true;
        if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("Inverted placement footprint");
        int step = 4;
        double[] water = new double[6];
        for (int z = minZ;; z = (int) Math.min((long) maxZ, (long) z + step)) {
            for (int x = minX;; x = (int) Math.min((long) maxX, (long) x + step)) {
                if (guide.trunks().reserved(x,z, (int) Math.ceil(clearance)+3)) return false;
                if (table.distance(x, z) <= ContinentRegion.INNER && guide.water(x, z, water)
                        && water[0] < clearance + 3.0) return false;
                if (x == maxX) break;
            }
            if (z == maxZ) break;
        }
        return true;
    }
}
