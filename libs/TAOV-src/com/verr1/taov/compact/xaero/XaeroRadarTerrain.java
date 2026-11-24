package com.verr1.taov.compact.xaero;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.verr1.taov.TaovMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;
import xaero.map.MapProcessor;
import xaero.map.WorldMapSession;
import xaero.map.graphics.shader.MapShaders;
import xaero.map.region.LeveledRegion;
import xaero.map.region.MapRegion;
import xaero.map.region.MapTileChunk;
import xaero.map.region.texture.LeafRegionTexture;

@OnlyIn(Dist.CLIENT)
public class XaeroRadarTerrain {
   private static final int TILE_CHUNK_BLOCKS = 64;
   private static final int REGION_CHUNKS = 8;
   private static Boolean loaded = null;
   private static boolean errored = false;

   public static boolean isAvailable() {
      if (loaded == null) {
         loaded = ModList.get().isLoaded("xaeroworldmap");
      }

      return loaded && !errored;
   }

   public static void render(GuiGraphics g, int screenX, int screenY, int screenSize, int worldCenterX, int worldCenterZ, int maxCoord) {
      if (isAvailable()) {
         try {
            renderUnsafe(g, screenX, screenY, screenSize, worldCenterX, worldCenterZ, maxCoord);
         } catch (Throwable var8) {
            errored = true;
            TaovMod.LOGGER.error("Failed to render xaero world map terrain, disabling", var8);
         }
      }
   }

   private static void renderUnsafe(GuiGraphics g, int screenX, int screenY, int screenSize, int worldCenterX, int worldCenterZ, int maxCoord) {
      WorldMapSession session = WorldMapSession.getCurrentSession();
      if (session != null) {
         MapProcessor mapProcessor = session.getMapProcessor();
         if (mapProcessor != null
            && mapProcessor.getWorld() != null
            && !mapProcessor.isRenderingPaused()
            && !mapProcessor.isUIPaused()
            && mapProcessor.getMapWorld() != null
            && mapProcessor.getMapWorld().getCurrentDimension() != null) {
            double pxPerBlock = (double)screenSize / (2.0 * (double)maxCoord);
            int minBlockX = worldCenterX - maxCoord;
            int minBlockZ = worldCenterZ - maxCoord;
            int minTcx = Math.floorDiv(minBlockX, 64);
            int minTcz = Math.floorDiv(minBlockZ, 64);
            int maxTcx = Math.floorDiv(worldCenterX + maxCoord - 1, 64);
            int maxTcz = Math.floorDiv(worldCenterZ + maxCoord - 1, 64);
            LeveledRegion<?> nextToLoad = mapProcessor.getMapSaveLoad().getNextToLoadByViewing();
            boolean mayRequest = nextToLoad == null || nextToLoad.shouldAllowAnotherRegionToLoad();
            MapRegion requestCandidate = null;
            double requestCandidateDist = Double.MAX_VALUE;
            g.m_280588_(screenX, screenY, screenX + screenSize, screenY + screenSize);
            RenderSystem.disableBlend();
            MapShaders.ensureShaders();
            MapShaders.WORLD_MAP.setBrightness(1.0F);
            MapShaders.WORLD_MAP.setWithLight(false);
            RenderSystem.setShader(() -> MapShaders.WORLD_MAP);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            Matrix4f matrix = g.m_280168_().m_85850_().m_252922_();

            for (int rx = Math.floorDiv(minTcx, 8); rx <= Math.floorDiv(maxTcx, 8); rx++) {
               for (int rz = Math.floorDiv(minTcz, 8); rz <= Math.floorDiv(maxTcz, 8); rz++) {
                  int layer = Integer.MAX_VALUE;
                  MapRegion region = mapProcessor.getLeafMapRegion(layer, rx, rz, mapProcessor.regionExists(layer, rx, rz));
                  if (region != null) {
                     boolean missingTexture = false;
                     if (region.isLoaded()) {
                        mapProcessor.getMapWorld().getCurrentDimension().getLayeredMapRegions().bumpLoadedRegion(region);
                     }

                     for (int cx = 0; cx < 8; cx++) {
                        for (int cz = 0; cz < 8; cz++) {
                           int tcx = rx * 8 + cx;
                           int tcz = rz * 8 + cz;
                           if (tcx >= minTcx && tcx <= maxTcx && tcz >= minTcz && tcz <= maxTcz) {
                              MapTileChunk chunk = region.getChunk(cx, cz);
                              if (chunk != null) {
                                 LeafRegionTexture texture = chunk.getLeafTexture();
                                 int glId = texture == null ? 0 : texture.getGlColorTexture();
                                 if (glId <= 0) {
                                    if (chunk.hasHadTerrain()) {
                                       missingTexture = true;
                                    }
                                 } else {
                                    float x0 = (float)((double)screenX + (double)(tcx * 64 - minBlockX) * pxPerBlock);
                                    float y0 = (float)((double)screenY + (double)(tcz * 64 - minBlockZ) * pxPerBlock);
                                    float sz = (float)(64.0 * pxPerBlock);
                                    RenderSystem.setShaderTexture(0, glId);
                                    Tesselator tess = Tesselator.m_85913_();
                                    BufferBuilder buf = tess.m_85915_();
                                    buf.m_166779_(Mode.QUADS, DefaultVertexFormat.f_85817_);
                                    buf.m_252986_(matrix, x0, y0, 0.0F).m_7421_(0.0F, 0.0F).m_5752_();
                                    buf.m_252986_(matrix, x0, y0 + sz, 0.0F).m_7421_(0.0F, 1.0F).m_5752_();
                                    buf.m_252986_(matrix, x0 + sz, y0 + sz, 0.0F).m_7421_(1.0F, 1.0F).m_5752_();
                                    buf.m_252986_(matrix, x0 + sz, y0, 0.0F).m_7421_(1.0F, 0.0F).m_5752_();
                                    tess.m_85914_();
                                 }
                              }
                           }
                        }
                     }

                     byte loadState = region.getLoadState();
                     boolean wantsRequest = loadState == 0 || loadState == 4 && missingTexture;
                     if (mayRequest && wantsRequest) {
                        double dx = (double)(rx * 512 + 256 - worldCenterX);
                        double dz = (double)(rz * 512 + 256 - worldCenterZ);
                        double dist = dx * dx + dz * dz;
                        if (dist < requestCandidateDist) {
                           requestCandidateDist = dist;
                           requestCandidate = region;
                        }
                     }
                  }
               }
            }

            if (mayRequest && requestCandidate != null) {
               MapRegion region = requestCandidate;
               synchronized (requestCandidate) {
                  byte loadState = region.getLoadState();
                  if (region.canRequestReload_unsynced() && !region.reloadHasBeenRequested() && !region.recacheHasBeenRequested()) {
                     if (loadState == 4) {
                        if (!region.isRefreshing() && !region.isBeingWritten()) {
                           region.requestRefresh(mapProcessor);
                        }
                     } else if (loadState == 0) {
                        region.calculateSortingChunkDistance();
                        mapProcessor.getMapSaveLoad().requestLoad(region, "taov_radar");
                        mapProcessor.getMapSaveLoad().setNextToLoadByViewing(region);
                     }
                  }
               }
            }

            RenderSystem.enableBlend();
            g.m_280618_();
         }
      }
   }
}
