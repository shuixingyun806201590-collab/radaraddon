package com.verr1.taov.unstable.util;

import java.util.List;

public class BinarySearch {
   public static int maxIndexLessThan(List<Double> arr, double v) {
      if (arr != null && !arr.isEmpty() && !(arr.get(0) >= v)) {
         if (arr.get(arr.size() - 1) < v) {
            return arr.size() - 1;
         } else {
            int left = 0;
            int right = arr.size() - 1;
            int result = -1;

            while (left <= right) {
               int mid = left + (right - left) / 2;
               if (arr.get(mid) < v) {
                  result = mid;
                  left = mid + 1;
               } else {
                  right = mid - 1;
               }
            }

            return result;
         }
      } else {
         return -1;
      }
   }
}
