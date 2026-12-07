package com.yourname.radaraddon.vs2;
/** Small pivoted solver; arrays owned by the physical-thread batch. */
public final class CraftAeroSolve {
 public static boolean solve(double[] a,double[] b){
  for(int k=0;k<6;k++){
   int pivot=k;for(int i=k+1;i<6;i++)if(Math.abs(a[i*6+k])>Math.abs(a[pivot*6+k]))pivot=i;
   if(!Double.isFinite(a[pivot*6+k])||Math.abs(a[pivot*6+k])<1e-12)return false;
   if(pivot!=k){for(int j=k;j<6;j++){double t=a[k*6+j];a[k*6+j]=a[pivot*6+j];a[pivot*6+j]=t;}double t=b[k];b[k]=b[pivot];b[pivot]=t;}
   for(int i=k+1;i<6;i++){double f=a[i*6+k]/a[k*6+k];for(int j=k;j<6;j++)a[i*6+j]-=f*a[k*6+j];b[i]-=f*b[k];}
  }
  for(int i=5;i>=0;i--){for(int j=i+1;j<6;j++)b[i]-=a[i*6+j]*b[j];b[i]/=a[i*6+i];if(!Double.isFinite(b[i]))return false;}
  return true;
 }
}
