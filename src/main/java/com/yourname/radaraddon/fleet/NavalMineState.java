package com.yourname.radaraddon.fleet;

/** Persist the terminal flag, revalidate transient water/arming state after loading. */
public final class NavalMineState {
 private int wetTicks;
 private boolean spent;
 public boolean sample(boolean contact,boolean wet,boolean settled){
  wetTicks=wet&&settled?Math.min(200,wetTicks+1):0;
  return !spent&&NavalMineRules.ready(contact,wet,settled,wetTicks);
 }
 public boolean claimDetonation(){if(spent)return false;spent=true;return true;}
 public boolean spent(){return spent;}
 public int wetTicks(){return wetTicks;}
 public void invalidate(){wetTicks=0;}
 public void restore(boolean terminal){spent=terminal;wetTicks=0;}
}
