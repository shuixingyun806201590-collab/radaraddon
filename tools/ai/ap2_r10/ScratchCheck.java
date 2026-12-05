package com.yourname.radaraddon.mixin;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
public class ScratchCheck {
 static final Method CALL;
 static { try {CALL=MixinDensityAddScratch.class.getDeclaredMethod("radaraddon$reuseAdd",double[].class,DensityFunction.ContextProvider.class,CallbackInfo.class);CALL.setAccessible(true);}catch(Exception e){throw new AssertionError(e);} }
 static MixinDensityAddScratch instance(Beardifier rhs) throws Exception {
  var m=new MixinDensityAddScratch(){};
  for(var f:MixinDensityAddScratch.class.getDeclaredFields()) {f.setAccessible(true);if(f.getName().equals("f_208397_"))f.set(m,DensityFunctions.TwoArgumentSimpleFunction.Type.ADD);if(f.getName().equals("f_208399_"))f.set(m,rhs);}return m;
 }
 static boolean run(MixinDensityAddScratch m,double[] out,Object provider) throws Throwable {var c=new CallbackInfo();try {CALL.invoke(m,out,provider,c);}catch(InvocationTargetException e){throw e.getCause();}return c.cancelled;}
 static void eq(double[] a,double[] b){for(int i=0;i<a.length;i++)if(Double.doubleToRawLongBits(a[i])!=Double.doubleToRawLongBits(b[i]))throw new AssertionError("bits "+i);}
 static void check(boolean b){if(!b)throw new AssertionError();}
 static void cases() throws Throwable {
  var right=new Beardifier();var m=instance(right);var provider=new NoiseChunk();
  for(int n:new int[]{1,16,256,4096,16})for(int writes:new int[]{0,n/2,n}){
   double[] initial=new double[n];Arrays.fill(initial,-0.0);double[] expected=initial.clone(),temp=new double[n];
   right.action=x->{for(int i=0;i<writes;i++)x[i]=switch(i%4){case 0->-0.0;case 1->Double.longBitsToDouble(0x7ff8fedcba987654L);case 2->Double.POSITIVE_INFINITY;default->Math.nextDown(1.);};};
   right.fillArray(temp,provider);for(int i=0;i<n;i++)expected[i]+=temp[i];check(run(m,initial,provider));eq(initial,expected);
  }
  double[] initial={1.,2.,3.},snapshot=initial.clone();right.action=x->{x[0]=99;throw new IllegalStateException("expected");};
  try{run(m,initial,provider);throw new AssertionError();}catch(IllegalStateException expected){}eq(initial,snapshot);
  right.action=x->{x[0]=4;};check(run(m,initial,provider));eq(initial,new double[]{5.,2.,3.});
  right.action=x->{try{check(!run(m,new double[3],provider));}catch(Throwable e){throw new AssertionError(e);}x[0]=2;};check(run(m,new double[3],provider));
  check(!run(m,new double[4097],provider));check(!run(m,new double[0],provider));check(!run(m,new double[3],new DensityFunction.ContextProvider(){}));
 }
 public static void main(String[] args)throws Throwable {cases();var pool=Executors.newFixedThreadPool(8);try {var jobs=new ArrayList<Future<?>>();for(int i=0;i<24;i++)jobs.add(pool.submit(()->{try{cases();}catch(Throwable e){throw new AssertionError(e);}}));for(var f:jobs)f.get();}finally{pool.shutdown();}System.out.println("PASS bitwise / partial / exception / nested / bounds / provider / 24 concurrent suites");}
}
interface DensityFunction {interface ContextProvider {} void fillArray(double[] a,ContextProvider p);}
class NoiseChunk implements DensityFunction.ContextProvider {}
class Beardifier implements DensityFunction {java.util.function.Consumer<double[]> action;public void fillArray(double[] a,DensityFunction.ContextProvider p){action.accept(a);}}
class DensityFunctions {interface TwoArgumentSimpleFunction {enum Type {ADD,MIN,MAX,MUL}}}
class CallbackInfo {boolean cancelled;void cancel(){cancelled=true;}}
