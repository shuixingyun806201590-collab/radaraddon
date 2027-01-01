package com.yourname.radaraddon.worldgen.continent;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Material;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;

/** V3 and later. FLUID_SPRINGS follows surface structures, precedes VEGETAL_DECORATION. */
final class ContinentScenery implements ContinentCountryside.Output {
    private final WorldGenRegion region;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private boolean changed;
    private WildlandCover cover;
    private boolean[] claimed;
    private BlockPos riverRoot;
    private double rootReach;
    private boolean v9;
    private WonderLayout layout;
    private WonderVantage lookout;

    private ContinentScenery(WorldGenRegion region) { this.region = region; }

    private static final class Palette {
        static final BlockState[] STATES = states();

        static BlockState[] states() {
            Material[] palette = Material.values();
            BlockState[] result = new BlockState[palette.length];
            for (Material material : palette) {
                try {
                    result[material.ordinal()] = BlockStateParser.parseForBlock(
                            BuiltInRegistries.BLOCK.asLookup(),material.id,false).blockState();
                } catch (CommandSyntaxException failure) {
                    throw new IllegalArgumentException("Invalid scenery material " + material.id, failure);
                }
            }
            return result;
        }
    }

    static boolean place(WorldGenLevel level, BlockPos origin, TerrainWorldSnapshot snapshot) {
        if (!(level instanceof WorldGenRegion region) || !snapshot.isCurrent()) return false;
        int bx = origin.getX() & ~15, bz = origin.getZ() & ~15;
        if (region.getCenter().getMinBlockX() != bx || region.getCenter().getMinBlockZ() != bz) return false;
        var writer = new ContinentScenery(region);
        if (snapshot.guide().v9())
            writer.changed = TrunkTunnel.finish(region,snapshot.guide().trunks(),bx,bz);
        // Capture natural heights before scenery writes, but leave claimed foundations intact.
        TerraceSurface slopes = TerraceSurface.prepare(region, snapshot, bx, bz);
        try {
            writer.survey(snapshot, bx, bz);
            if (slopes != null && snapshot.isCurrent())
                writer.changed |= slopes.cut(snapshot, bx, bz, region.getSeaLevel(), writer.claimed);
            if (writer.cover != null && snapshot.isCurrent()) {
                writer.changed |= writer.cover.finish(writer.claimed);
                if (writer.riverRoot != null)
                    writer.changed |= ContinentForest.riverside(region,writer.riverRoot,snapshot,writer.rootReach);
            }
            return writer.changed;
        } finally {
            if (slopes != null) slopes.release();
            if (writer.cover != null) writer.cover.release();
        }
    }

    private void survey(TerrainWorldSnapshot snapshot, int bx, int bz) {
        var guide = snapshot.guide();
        v9 = guide.v9();
        layout = guide.hasWater() ? WonderLayout.forGuide(guide) : null;
        // No fields or stone yards on the roof of a sea arch or a giant tree.
        if (layout != null && !v9 && layout.at(bx+8, bz+8, 10) != null) return;
        boolean modern = guide.version >= ContinentGuide.WILDLANDS;
        boolean uniform = snapshot.table().flagged(bx,bz);
        if (modern && uniform && !ContinentGenerationSurface.protectedColumn(snapshot,bx,bz)) return;
        int cx = ContinentCountryside.center(bx), cz = ContinentCountryside.center(bz);
        var site = ContinentCountryside.site(guide.seed,cx,cz,
                guide.erosion(cx,cz),guide.vegBias(cx,cz),guide.coast(cx,cz),modern);
        boolean district = site.touches(bx,bz);
        boolean waterNearby = guide.cell < 16 || guide.nearWater(bx,bz) || guide.nearWater(bx+15,bz)
                || guide.nearWater(bx,bz+15) || guide.nearWater(bx+15,bz+15);
        if (!district && !waterNearby && (!modern || guide.coast(bx+8,bz+8) < -320)) return;
        var chunk = region.getChunk(bx >> 4, bz >> 4, ChunkStatus.CARVERS, false);
        if (chunk == null || chunk.getStatus().isOrAfter(ChunkStatus.FEATURES) || modern && chunk.isUpgrading()) return;
        for (var reference : chunk.getAllReferences().entrySet()) {
            if (!reference.getValue().isEmpty() &&
                    reference.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES) return;
        }
        if (v9 && layout != null) {
            WonderSite nearby = layout.at(bx+8, bz+8, 480);
            if (nearby != null) {
                WonderVantage v = layout.vantage(nearby);
                if (v != null && v.owns(bx,bz) && v.place(snapshot,chunk,pos,this)) lookout = v;
            }
        }
        var plan = district ? new ContinentCountryside(site,bx,bz,this) : null;
        cover = modern ? new WildlandCover(region,chunk,bx,bz,guide) : null;
        BlockPos.MutableBlockPos p = pos;
        double[] water = new double[6];
        if (plan != null) margin(snapshot, plan, bx, bz, modern, water);
        var map = TerraceSurface.primed(chunk, Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.WORLD_SURFACE);
        if (map == null) return;
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            int x = bx + (i & 15), z = bz + (i >> 4);
            if ((!modern || !uniform) && !ContinentGenerationSurface.protectedColumn(snapshot,x,z)) continue;
            if (v9 && (guide.trunks().reserved(x,z,3) || lookout != null && lookout.covers(x,z))) continue;
            WonderSite s = v9 && layout != null ? layout.at(x,z,480) : null;
            double edge = WonderApproach.edge(s,x,z);
            if (edge < 0) continue;
            boolean shore = (!modern || waterNearby) && guide.water(x,z,water);
            if (shore && water[0] < 0) {
                int bed=(int)Math.floor(water[1]), depth=(int)water[2]-bed;
                if (depth>0 && depth<=10 && water[0]>-16 && bed>chunk.getMinBuildHeight()
                        && chunk.getBlockState(p.set(x,bed,z)).is(Blocks.GRAVEL)
                        && ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,bed-1,z)))
                        && chunk.getBlockState(p.set(x,bed+1,z)).is(Blocks.WATER)
                        && chunk.getBlockState(p).getFluidState().isSource()) {
                    boolean marine = guide.coast(x,z)<140;
                    if (modern) {
                        int surface = bed + depth;
                        if (!cover.temperate(i,surface)) continue;
                        boolean clear = depth <= 3 && surface + 1 < chunk.getMaxBuildHeight()
                                && chunk.getBlockState(p.set(x,surface,z)).is(Blocks.WATER)
                                && chunk.getBlockState(p).getFluidState().isSource()
                                && chunk.getBlockState(p.set(x,surface+1,z)).isAir();
                        ContinentCountryside.shallows(this,guide.seed,x,bed,z,depth,marine,clear,
                                ContinentCountryside.reach(guide.seed,x,surface,z,water));
                    } else ContinentCountryside.margin(this,guide.seed,x,bed,z,depth,marine);
                }
                continue;
            }
            boolean bank=shore && water[0] < (modern ? 32 : 18);
            if (!modern && !bank && !district) continue;
            // WORLD_SURFACE includes fluids and roofs. We never tunnel through these to find soil.
            int y = chunk.getHeight(map, x & 15, z & 15);
            if (v9 && y >= 62 && y+17 < chunk.getMaxBuildHeight()) {
                double d = guide.coast(x,z);
                int coast = CoastArchetype.kind(guide,x,z,d,shore,water);
                if (coast != CoastArchetype.NONE && coast(chunk,guide,x,y,z,coast,d)) continue;
                if (!bank && edge < WonderApproach.EXTENT && apron(chunk,s,x,y,z,edge)) continue;
            }
            if (y < (bank ? 62 : 63) || y + (bank || !district ? 3 : 29) >= chunk.getMaxBuildHeight()) continue;
            BlockState top = chunk.getBlockState(p.set(x,y,z));
            boolean soil = soil(top);
            boolean sand=top.is(Blocks.SAND) || top.is(Blocks.RED_SAND);
            if (!soil && !(bank && (sand || top.is(Blocks.CLAY) || top.is(Blocks.MUD))) && !top.is(Blocks.STONE) && !top.is(Blocks.ANDESITE) && !top.is(Blocks.GRAVEL)
                    && !top.is(Blocks.GRANITE) && !top.is(Blocks.DIORITE)) continue;
            if (top.hasBlockEntity() || !top.getFluidState().isEmpty()
                    || !ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,y-1,z)))) continue;
            if (bank && modern) {
                if (!cover.temperate(i,y)) continue;
                double reach = ContinentCountryside.reach(guide.seed,x,y,z,water);
                if (riverRoot == null && soil && water[0] >= 2 && water[0] <= 8
                        && ContinentForest.riversideSite(guide.seed,x,z)) {
                    riverRoot = new BlockPos(x,y+1,z);
                    rootReach = reach;
                    continue;
                }
                int wl = (int)water[2];
                boolean reed = false, lower = y == wl + 1;
                if ((soil || sand) && water[0]<2 && (y == wl || lower)) {
                    BlockState support = chunk.getBlockState(p.set(x,wl,z));
                    if ((support.is(net.minecraft.tags.BlockTags.DIRT) || support.is(Blocks.SAND) || support.is(Blocks.RED_SAND))
                            && support.getFluidState().isEmpty() && !support.hasBlockEntity()
                            && ContinentNaturalSurface.ground(chunk.getBlockState(p.set(x,wl-1,z)))) {
                        reed = besideWater(chunk, x, wl, z, true);
                    }
                }
                if (!ContinentCountryside.floodplain(this,guide.seed,x,y,z,water[0],soil,sand,
                        reed,reed && lower,reach) && top.is(Blocks.GRASS_BLOCK)) cover.survey(i,y);
                continue;
            }
            if (bank) {
                // Leave this column blocked in the farm survey, including immediately beside the water.
                boolean reed=false;
                if ((soil || sand) && water[0]<2 && y==(int)water[2]) {
                    reed = besideWater(chunk, x, y, z, false);
                }
                ContinentCountryside.shoreline(this,guide.seed,x,y,z,water[0],soil,sand,reed);
                continue;
            }
            if (modern && top.is(Blocks.GRASS_BLOCK)) cover.survey(i,y);
            if (district && edge >= 300) {
                plan.sample(i & 15, i >> 4, y, soil);
                any = true;
            }
        }
        if (any) {
            plan.decorate(modern);
            claimed = plan.used;
        }
        if (v9) accent(snapshot,chunk,map,bx,bz);
    }

    private boolean soilColumn(ChunkAccess c,int x,int y,int z) {
        BlockState top = c.getBlockState(pos.set(x,y,z));
        return !top.hasBlockEntity() && ContinentNaturalSurface.ground(top)
                && ContinentNaturalSurface.ground(c.getBlockState(pos.set(x,y-1,z)));
    }

    private boolean coast(ChunkAccess c, ContinentGuide g, int x, int y, int z, int kind, double d) {
        if (y > 102) return false;
        // Tint the wet continuation of the beach. Stop at the first non-water
        // block, without a downward search through roofs or manufactured solids.
        while (y > 56 && c.getBlockState(pos.set(x,y,z)).is(Blocks.WATER)) --y;
        if (!soilColumn(c,x,y,z)) return false;
        long k = ContinentCountryside.mix(g.seed, x, z);
        double dune = ContinentCountryside.patch(~g.seed, x, z, 13);
        if (kind == CoastArchetype.DELTA) {
            if (y > 66) return false;
            boolean sedge = y >= 62 && y <= 64 && dune > .41 && (k & 7) < 6 && besideWater(c,x,y,z,true);
            put(x,y,z,dune < .30 || sedge ? Material.SAND : dune < .49 ? Material.SILT : Material.MUD);
            if (sedge) {
                int h = 1 + (int)(k >>> 11 & 1) + (dune > .75 ? 1 : 0);
                for (int i=1; i<=h; i++) put(x,y+i,z,Material.SEDGE);
            } else if (y > 62 && dune > .55 && (k & 7) < 4) put(x,y+1,z,Material.FERN);
            else if (y < 62 && dune > .58 && (k & 7) < 5) put(x,y+1,z,Material.WATER_GRASS);
            return true;
        }
        if (kind == CoastArchetype.BAY) {
            if (d > 27 + 16*dune || y > 66) return false;
            put(x,y,z,Material.SAND);
            if (y >= 64 && dune > .68 && (k & 31) < 3) put(x,y+1,z,Material.DEAD);
            return true;
        }
        if (d > 54 || d > 9 && dune > .48) return false;
        put(x,y,z,dune < .25 ? Material.ASH : dune < .47 ? Material.FACE : Material.SLATE);
        // Columnar basalt continues down the exposed cliff face, well below the cap.
        int depth = d < 12 ? Math.min(18,y-57) : 3;
        for (int h=1; h<=depth; h++) {
            BlockState old = c.getBlockState(pos.set(x,y-h,z));
            if (!ContinentNaturalSurface.ground(old) || old.hasBlockEntity()) break;
            put(x,y-h,z,(k & 7) < 2 ? Material.ASH : h % 7 == 2 ? Material.SLATE : Material.DARK);
        }
        return true;
    }

    private boolean apron(ChunkAccess c, WonderSite s, int x,int y,int z, double edge) {
        int family = WonderApproach.family(s,x,z,edge);
        if (family < 0 || !soilColumn(c,x,y,z)) return false;
        Material cap = WonderApproach.stone(family,s,x,y,z,edge);
        put(x,y,z,cap);
        long k = ContinentCountryside.mix(s.key(),x,z);
        if (cap == Material.TRAIL && (k & 15) < 2) put(x,y+1,z,Material.DEAD);
        if ((cap == Material.MOSS || cap == Material.ROOTS) && (k & 7) < 3)
            put(x,y+1,z,Material.FERN);
        if (family == 7 && (k & 31) == 0) put(x,y+1,z,Material.SPARK);
        if (family == 4 && cap == Material.CHALK && edge < 160) {
            double ridge = ContinentCountryside.patch(s.key(), x,z,5);
            int h = (int)(4 * WonderSite.smooth(.66,.93,ridge) * WonderSite.smooth(160,50,edge));
            for (int i=1; i<=h; i++) put(x,y+i,z, i==h && (k&1)==0 ? Material.MOSS : Material.CHALK);
        }
        return true;
    }

    // One independently jittered accent per eligible owner chunk. Survey the
    // whole footprint first. Roofs, crops, flowers and unsupported logs veto it.
    private void accent(TerrainWorldSnapshot snapshot, ChunkAccess c, Heightmap.Types map, int bx, int bz) {
        ContinentGuide g = snapshot.guide();
        long key = ContinentCountryside.mix(g.seed ^ 0xacd6c4L,bx>>4,bz>>4);
        int x = bx + 4 + (int)(key & 7), z = bz + 4 + (int)(key >>> 5 & 7);
        if (lookout != null || g.trunks().reserved(x,z,7)) return;
        WonderSite s = layout == null ? null : layout.at(x,z,480);
        double edge = WonderApproach.edge(s,x,z);
        int family = edge >= 0 && edge < 365 ? s.index()/8 : -1;
        boolean drift = CoastArchetype.kind(g,x,z) == CoastArchetype.BAY;
        if (!drift && (family < 0 || family > 1 && family != 4 && family != 5
                || WonderApproach.sight(layout,s,x,z))) return;
        if ((key >>> 12 & 255) >= (drift ? 67 : family == 0 ? 94 : 68)) return;
        int y = c.getHeight(map,x&15,z&15);
        if (y < 63 || y + 16 >= c.getMaxBuildHeight() || !soilColumn(c,x,y,z)
                || drift && (y > 65 || !c.getBlockState(pos.set(x,y,z)).is(Blocks.SAND))) return;
        boolean fir = !drift && family == 0;
        int dx = (int)(key >>> 25 & 1), dz = 1 - dx;
        int height = fir ? 7 + (int)(key >>> 17 & 3) : 4;
        boolean snag = !drift && family == 1 && (key & 256) == 0;
        for (int a=-2; a<=2; a++) for (int b=-2; b<=2; b++) {
            int ax = x+a, az = z+b;
            if (!fir && (snag ? a != 0 || b != 0 : a*dz+b*dx != 0)) continue;
            if (!ContinentGenerationSurface.protectedColumn(snapshot,ax,az)
                    || claimed != null && claimed[(az-bz)*16+ax-bx]) return;
            int h = c.getHeight(map,ax&15,az&15);
            if (h > y || !fir && (h != y || !soilColumn(c,ax,y,az))) return;
        }
        if (fir || snag) {
            for (int t=1;t<=height;t++) put(x,y+t,z,Material.STUMP);
            if (fir) for (int t=2;t<=height+1;t++) {
                int r = t > height ? 0 : t < height-2 && (t&1)==0 ? 2 : 1;
                for (int a=-r;a<=r;a++) for (int b=-r;b<=r;b++)
                    if ((a != 0 || b != 0 || t > height) && a*a + b*b <= r*r+1)
                        put(x+a,y+t,z+b,Material.NEEDLES);
            }
        } else for (int i=-2; i<=1+(key>>>19&1);i++)
            put(x+i*dx,y+1,z+i*dz,dx==1 ? Material.DRIFT_X : Material.DRIFT_Z);
    }

    private boolean besideWater(ChunkAccess centre, int x, int y, int z, boolean sourceOnly) {
        for (int i = 0; i < 4; i++) {
            int ax = x + (i == 0 ? -1 : i == 1 ? 1 : 0);
            int az = z + (i == 2 ? -1 : i == 3 ? 1 : 0);
            ChunkAccess part = (ax >> 4) == (x >> 4) && (az >> 4) == (z >> 4) ? centre
                    : region.getChunk(ax >> 4, az >> 4, ChunkStatus.CARVERS, false);
            if (part == null) continue;
            BlockState state = part.getBlockState(pos.set(ax, y, az));
            if (state.is(Blocks.WATER) && (!sourceOnly || state.getFluidState().isSource())) return true;
        }
        return false;
    }

    private static boolean soil(BlockState top) {
        return top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.DIRT) || top.is(Blocks.COARSE_DIRT)
                || top.is(Blocks.PODZOL);
    }

    private void margin(TerrainWorldSnapshot snapshot, ContinentCountryside plan, int bx, int bz,
                        boolean modern, double[] water) {
        int pad = plan.padding(modern);
        if (pad == 0) return;
        var guide = snapshot.guide();
        for (int cz = -1; cz <= 1; cz++) for (int cx = -1; cx <= 1; cx++) {
            if (cx == 0 && cz == 0) continue;
            ChunkAccess part = region.getChunk((bx >> 4) + cx, (bz >> 4) + cz, ChunkStatus.CARVERS, false);
            if (part == null) continue;
            part = TerraceSurface.readable(part);
            var type = TerraceSurface.primed(part, Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.OCEAN_FLOOR);
            for (int dz = Math.max(-pad, cz * 16); dz < Math.min(16 + pad, cz * 16 + 16); dz++)
                for (int dx = Math.max(-pad, cx * 16); dx < Math.min(16 + pad, cx * 16 + 16); dx++) {
                    int x = bx + dx, z = bz + dz;
                    if (!ContinentGenerationSurface.protectedColumn(snapshot, x, z)
                            || v9 && (guide.trunks().reserved(x,z,3) || layout != null
                            && WonderApproach.edge(layout.at(x,z,480), x,z) < 300)
                            || guide.water(x, z, water) && water[0] < (modern ? 32 : 18)) continue;
                    int y = TerraceSurface.naturalY(part, type, pos, x, z);
                    if (y < 63 || y + 29 >= part.getMaxBuildHeight()) continue;
                    BlockState top = part.getBlockState(pos.set(x, y, z));
                    if (top.getBlock() instanceof TerraceBlock layer) top = layer.material().defaultBlockState();
                    // Finished parcels may already have replaced the topsoil at the same Y.
                    boolean fertile = soil(top) || top.is(Blocks.FARMLAND)
                            || top.is(Blocks.STONE_BRICK_SLAB) && top.getFluidState().isSource();
                    if (!part.getBlockState(pos.set(x, y + 1, z)).getFluidState().isEmpty()
                            || !ContinentNaturalSurface.ground(part.getBlockState(pos.set(x, y - 1, z)))) continue;
                    plan.sample(dx, dz, y, fertile);
                }
        }
    }

    @Override public void put(int x, int y, int z, Material block) {
        if ((x >> 4) != region.getCenter().x || (z >> 4) != region.getCenter().z) return;
        if (v9 && (block == Material.DAISY || block == Material.BLUET || block == Material.CORNFLOWER
                || block == Material.GOLD || block == Material.POPPY)) {
            block = switch (WildlandField.meadow(region.getSeed(), x,z,false) >>> 4 & 15) {
                case WildlandField.HEATHER -> Material.ALLIUM;
                case WildlandField.DANDELION -> Material.GOLD;
                case WildlandField.BLUE -> Material.CORNFLOWER;
                default -> Material.GRASS;
            };
        }
        changed |= region.setBlock(pos.set(x,y,z), Palette.STATES[block.ordinal()], 2);
    }
}
