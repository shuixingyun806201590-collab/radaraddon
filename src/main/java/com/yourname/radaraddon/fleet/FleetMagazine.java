package com.yourname.radaraddon.fleet;

/** Pure production state rules, shared by world/CBC storage and regression tests. */
public final class FleetMagazine {
 private FleetMagazine(){}
 public static int sanitize(int mask,int cells){return mask & ((1<<cells)-1);}
 public static int next(int mask,int selected,int cells){
  for(int n=0;n<cells;n++){int i=Math.floorMod(selected+n,cells);if((mask&(1<<i))!=0)return i;}return -1;
 }
 public static int load(int mask,int selected,int cells){
  for(int n=0;n<cells;n++){int i=Math.floorMod(selected+n,cells);if((mask&(1<<i))==0)return mask|(1<<i);}return mask;
 }
 public static int commit(int mask,int cell,boolean added){
  if(!added)return mask;
  if(cell<0||cell>=16||(mask&(1<<cell))==0)throw new IllegalStateException("No reserved ammunition");
  return mask&~(1<<cell);
 }
 public static float hatch(float elapsed,int opening){
  if(elapsed<0||opening<=0)return 0;
  if(elapsed<opening)return Math.min(1,elapsed/(float)opening);
  if(elapsed<opening+55)return 1;
  return Math.max(0,1-(elapsed-opening-55)/(float)opening);
 }
}
