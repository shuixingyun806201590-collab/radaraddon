package com.verr1.taov.experimental_ai.navigation.planner.terrain;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public final class AirTerrainWindow {
   private final ResourceKey<Level> dimension;
   private final int originX;
   private final int originZ;
   private final int cols;
   private final int rows;
   private final int cellSize;
   private final double baseLevelY;
   private final double levelStep;
   private final int levelCount;
   private final double minAgl;
   private final double safeClearance;
   private final int[] surfaceY;
   private final boolean[] flyable;
   private final double[] clearance;

   public AirTerrainWindow(
      ResourceKey<Level> dimension,
      int originX,
      int originZ,
      int cols,
      int rows,
      int cellSize,
      double baseLevelY,
      double levelStep,
      int levelCount,
      double minAgl,
      double safeClearance,
      int[] surfaceY,
      boolean[] flyable,
      double[] clearance
   ) {
      this.dimension = dimension;
      this.originX = originX;
      this.originZ = originZ;
      this.cols = cols;
      this.rows = rows;
      this.cellSize = cellSize;
      this.baseLevelY = baseLevelY;
      this.levelStep = levelStep;
      this.levelCount = levelCount;
      this.minAgl = minAgl;
      this.safeClearance = safeClearance;
      this.surfaceY = (int[])surfaceY.clone();
      this.flyable = (boolean[])flyable.clone();
      this.clearance = (double[])clearance.clone();
   }

   public ResourceKey<Level> dimension() {
      return this.dimension;
   }

   public int originX() {
      return this.originX;
   }

   public int originZ() {
      return this.originZ;
   }

   public int cols() {
      return this.cols;
   }

   public int rows() {
      return this.rows;
   }

   public int cellSize() {
      return this.cellSize;
   }

   public int levelCount() {
      return this.levelCount;
   }

   public double minAgl() {
      return this.minAgl;
   }

   public double safeClearance() {
      return this.safeClearance;
   }

   public double levelY(int levelId) {
      return this.baseLevelY + this.levelStep * (double)this.clampLevel(levelId);
   }

   public int levelForAltitude(double altitude) {
      int level = (int)Math.round((altitude - this.baseLevelY) / this.levelStep);
      return this.clampLevel(level);
   }

   public int clampLevel(int levelId) {
      return Math.max(0, Math.min(this.levelCount - 1, levelId));
   }

   public boolean containsCell(int cellX, int cellZ) {
      return cellX >= 0 && cellX < this.cols && cellZ >= 0 && cellZ < this.rows;
   }

   public boolean containsWorld(double worldX, double worldZ) {
      return this.toCellX(worldX) >= 0 && this.toCellZ(worldZ) >= 0;
   }

   public int toCellX(double worldX) {
      int cellX = (int)Math.round((worldX - (double)this.originX) / (double)this.cellSize);
      return cellX >= 0 && cellX < this.cols ? cellX : -1;
   }

   public int toCellZ(double worldZ) {
      int cellZ = (int)Math.round((worldZ - (double)this.originZ) / (double)this.cellSize);
      return cellZ >= 0 && cellZ < this.rows ? cellZ : -1;
   }

   public double worldX(int cellX) {
      return (double)this.originX + (double)cellX * (double)this.cellSize;
   }

   public double worldZ(int cellZ) {
      return (double)this.originZ + (double)cellZ * (double)this.cellSize;
   }

   public int surfaceY(int cellX, int cellZ) {
      return this.surfaceY[this.cellIndex(cellX, cellZ)];
   }

   public boolean isFlyable(int levelId, int cellX, int cellZ) {
      return !this.containsCell(cellX, cellZ) ? false : this.flyable[this.levelIndex(this.clampLevel(levelId), cellX, cellZ)];
   }

   public boolean isFlyable(int levelId, double worldX, double worldZ) {
      int cellX = this.toCellX(worldX);
      int cellZ = this.toCellZ(worldZ);
      return cellX >= 0 && cellZ >= 0 && this.isFlyable(levelId, cellX, cellZ);
   }

   public double clearanceAt(int levelId, int cellX, int cellZ) {
      return !this.containsCell(cellX, cellZ) ? 0.0 : this.clearance[this.levelIndex(this.clampLevel(levelId), cellX, cellZ)];
   }

   public double clearanceAt(int levelId, double worldX, double worldZ) {
      int cellX = this.toCellX(worldX);
      int cellZ = this.toCellZ(worldZ);
      return cellX >= 0 && cellZ >= 0 ? this.clearanceAt(levelId, cellX, cellZ) : 0.0;
   }

   public AirTerrainLevelSlice slice(int levelId) {
      return new AirTerrainLevelSlice(this, this.clampLevel(levelId));
   }

   private int cellIndex(int cellX, int cellZ) {
      return cellZ * this.cols + cellX;
   }

   private int levelIndex(int levelId, int cellX, int cellZ) {
      return this.clampLevel(levelId) * this.cols * this.rows + this.cellIndex(cellX, cellZ);
   }
}
