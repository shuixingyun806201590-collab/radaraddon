package com.verr1.controlcraft.content.links.computer;

public record ComputerDisplayMetrics(int pixelWidth, int pixelHeight, float surfaceWidth, float surfaceHeight) {
   public static final ComputerDisplayMetrics DEFAULT = new ComputerDisplayMetrics(256, 256, 1.0F, 1.0F);

   public ComputerDisplayMetrics(int pixelWidth, int pixelHeight, float surfaceWidth, float surfaceHeight) {
      if (pixelWidth <= 0) {
         throw new IllegalArgumentException("pixelWidth must be positive");
      } else if (pixelHeight <= 0) {
         throw new IllegalArgumentException("pixelHeight must be positive");
      } else if (surfaceWidth <= 0.0F) {
         throw new IllegalArgumentException("surfaceWidth must be positive");
      } else if (surfaceHeight <= 0.0F) {
         throw new IllegalArgumentException("surfaceHeight must be positive");
      } else {
         this.pixelWidth = pixelWidth;
         this.pixelHeight = pixelHeight;
         this.surfaceWidth = surfaceWidth;
         this.surfaceHeight = surfaceHeight;
      }
   }

   public static ComputerDisplayMetrics ofPixels(int pixelWidth, int pixelHeight) {
      return new ComputerDisplayMetrics(pixelWidth, pixelHeight, 1.0F, 1.0F);
   }
}
