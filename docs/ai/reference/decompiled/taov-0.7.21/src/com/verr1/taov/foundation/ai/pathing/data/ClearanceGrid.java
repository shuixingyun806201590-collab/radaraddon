package com.verr1.taov.foundation.ai.pathing.data;

import com.verr1.taov.foundation.ai.pathing.visprm.CellType;
import com.verr1.taov.workers.NavalClearanceCacheWorker;

public class ClearanceGrid {
   public final int worldX;
   public final int worldZ;
   private final int[] clearance;
   private final int rows;
   private final int cols;

   public ClearanceGrid(int worldX, int worldZ, int rows, int cols) {
      this.worldX = worldX;
      this.worldZ = worldZ;
      this.clearance = new int[rows * cols];
      this.rows = rows;
      this.cols = cols;
   }

   public CellType get(int row, int col) {
      if (row >= 0 && row < this.rows && col >= 0 && col < this.cols) {
         return this.getClearance(row, col) > 0 ? CellType.WATER : CellType.OBSTACLE;
      } else {
         return CellType.EMPTY;
      }
   }

   public void assertValid(int row, int col) {
      if (row < 0 || row >= this.rows || col < 0 || col >= this.cols) {
         throw new IndexOutOfBoundsException("Grid index out of bounds: (" + row + ", " + col + ")");
      }
   }

   public int getWorldClearance(int wx, int wz) {
      int dx = wx - this.worldX;
      int dz = wz - this.worldZ;
      this.assertValid(dx, dz);
      return this.getClearance(dx, dz);
   }

   public void setWorldClearance(int wx, int wz, int value) {
      int dx = wx - this.worldX;
      int dz = wz - this.worldZ;
      this.assertValid(dx, dz);
      this.setClearance(dx, dz, value);
   }

   public int getClearance(int row, int col) {
      return this.clearance[NavalClearanceCacheWorker.indexInternal(row, col, this.cols)];
   }

   public void setClearance(int row, int col, int value) {
      this.clearance[NavalClearanceCacheWorker.indexInternal(row, col, this.cols)] = value;
   }

   public int rows() {
      return this.rows;
   }

   public int cols() {
      return this.cols;
   }
}
