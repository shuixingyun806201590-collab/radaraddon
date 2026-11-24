package com.verr1.taov.foundation.ai.pathing.data;

import com.verr1.taov.foundation.ai.pathing.visprm.CellType;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;

public class Grid {
   public static final int[][] directions = new int[][]{{-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}};
   public final int worldX;
   public final int worldZ;
   private final CellType[] grids;
   private final int[] clearance;
   private final int rows;
   private final int cols;

   public Grid(int worldX, int worldZ, int rows, int cols) {
      this.worldX = worldX;
      this.worldZ = worldZ;
      this.rows = rows;
      this.cols = cols;
      this.grids = new CellType[rows * cols];
      this.clearance = new int[rows * cols];
      Arrays.fill(this.grids, CellType.EMPTY);
   }

   public Grid(int rows, int cols) {
      this(0, 0, rows, cols);
   }

   public Grid(BufferedImage image, int worldX, int worldZ) {
      this(worldZ, worldX, image.getHeight(), image.getWidth());
      this.loadImage(image);
   }

   public int indexInternal(int row, int col) {
      return row * this.cols + col;
   }

   public CellType get(int row, int col) {
      return this.grids[this.indexInternal(row, col)];
   }

   public int rows() {
      return this.rows;
   }

   public int cols() {
      return this.cols;
   }

   public void set(int row, int col, CellType type) {
      this.grids[this.indexInternal(row, col)] = type;
   }

   public void assertValid(int row, int col) {
      if (row < 0 || row >= this.rows || col < 0 || col >= this.cols) {
         throw new IndexOutOfBoundsException("Grid index out of bounds: (" + row + ", " + col + ")");
      }
   }

   public void setWorld(int wx, int wz, CellType type) {
      int dx = wx - this.worldX;
      int dz = wz - this.worldZ;
      this.assertValid(dx, dz);
      this.set(dx, dz, type);
   }

   public CellType getWorld(int wx, int wz) {
      int dx = wx - this.worldX;
      int dz = wz - this.worldZ;
      this.assertValid(dx, dz);
      return this.get(dx, dz);
   }

   public int getClearanceWorld(int wx, int wz) {
      int dx = wx - this.worldX;
      int dz = wz - this.worldZ;
      this.assertValid(dx, dz);
      return this.getClearance(dx, dz);
   }

   public int getClearance(int row, int col) {
      return this.clearance[this.indexInternal(row, col)];
   }

   public void loadImage(BufferedImage image) {
      if (image.getWidth() == this.cols && image.getHeight() == this.rows) {
         for (int y = 0; y < this.rows; y++) {
            for (int x = 0; x < this.cols; x++) {
               int rgb = image.getRGB(x, y);
               int a = rgb >> 24 & 0xFF;
               int r = rgb >> 16 & 0xFF;
               int g = rgb >> 8 & 0xFF;
               int b = rgb & 0xFF;
               int gray = (r + g + b) / 3;
               boolean occupied = a > 0 && gray < 128;
               this.set(y, x, occupied ? CellType.WATER : CellType.OBSTACLE);
            }
         }
      } else {
         throw new IllegalArgumentException("Image dimensions do not match grid dimensions.");
      }
   }

   public void outputClearanceAsImage() {
      BufferedImage img = new BufferedImage(this.cols, this.rows, 1);
      int maxClearance = Arrays.stream(this.clearance).max().orElse(1);

      for (int y = 0; y < this.rows; y++) {
         for (int x = 0; x < this.cols; x++) {
            int c = this.getClearance(y, x);
            int gray = (int)((float)c / (float)maxClearance * 255.0F);
            int rgb = gray << 16 | gray << 8 | gray;
            img.setRGB(x, y, rgb);
         }
      }

      try {
         ImageIO.write(img, "png", new File("clearance_output.png"));
      } catch (IOException var8) {
         var8.printStackTrace();
      }
   }

   public void computeClearance() {
      IntArrayFIFOQueue queue = new IntArrayFIFOQueue();

      for (int i = 0; i < this.rows * this.cols; i++) {
         this.clearance[i] = this.grids[i] == CellType.OBSTACLE ? 0 : -1;
         if (this.clearance[i] == 0) {
            queue.enqueue(i);
         }
      }

      while (!queue.isEmpty()) {
         int current = queue.dequeueInt();
         int col = current % this.cols;
         int row = current / this.cols;
         int currentDist = this.clearance[current];

         for (int[] dir : directions) {
            int n_col = col + dir[0];
            int n_row = row + dir[1];
            if (n_col >= 0 && n_col < this.cols && n_row >= 0 && n_row < this.rows) {
               int neighborIndex = this.indexInternal(n_row, n_col);
               if (this.clearance[neighborIndex] == -1) {
                  this.clearance[neighborIndex] = currentDist + 1;
                  queue.enqueue(neighborIndex);
               }
            }
         }
      }
   }
}
