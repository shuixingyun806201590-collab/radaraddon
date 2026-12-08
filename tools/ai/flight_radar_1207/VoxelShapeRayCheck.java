import com.yourname.radaraddon.vs2.VoxelShapeRay;
public class VoxelShapeRayCheck {
 static int checks;
 static void expect(double want,double got){checks++;if(want==Double.POSITIVE_INFINITY?got!=want:Math.abs(want-got)>1e-12)throw new AssertionError(want+" != "+got);}
 static double hit(double[] s,double[] h,double y){return VoxelShapeRay.first(-1,y,.5,2,y,.5,s,h);}
 public static void main(String[] args){
  double[] cube={0,0,0,1,1,1},none={},slab={0,0,0,1,.5,1},tunnel={0,.25,.25,1,.75,.75};
  expect(1d/3,hit(cube,none,.5));expect(Double.POSITIVE_INFINITY,hit(none,none,.5));
  expect(Double.POSITIVE_INFINITY,hit(slab,none,.75));expect(1d/3,hit(slab,none,.25));
  expect(Double.POSITIVE_INFINITY,hit(cube,tunnel,.5));expect(1d/3,hit(cube,tunnel,.1));
  expect(Double.POSITIVE_INFINITY,hit(cube,cube,.5));
  expect(.5,hit(cube,new double[]{0,0,0,.5,1,1},.5));
  expect(1d/3,VoxelShapeRay.first(2,.5,.5,-1,.5,.5,cube,none));
  expect(0,VoxelShapeRay.first(.5,.5,.5,.5,.5,.5,cube,none));
  expect(Double.POSITIVE_INFINITY,VoxelShapeRay.first(.5,.5,.5,.5,.5,.5,cube,tunnel));
  // Unordered overlapping negative boxes must be removed as a union.
  expect(.6,hit(cube,new double[]{.3,0,0,.8,1,1, 0,0,0,.5,1,1},.5));
  for(int i=1;i<1000;i++){
   double a=i/1000d;
   expect((1+a)/3,hit(cube,new double[]{0,0,0,a,1,1},.5));
   expect((1+a)/3,hit(new double[]{a,0,0,1,1,1},none,.5));
  }
  try{VoxelShapeRay.first(Double.NaN,0,0,1,1,1,cube,none);throw new AssertionError("NaN accepted");}catch(IllegalArgumentException ok){checks++;}
  try{VoxelShapeRay.first(-1e308,0,0,1e308,1,1,cube,none);throw new AssertionError("overflow accepted");}catch(IllegalArgumentException ok){checks++;}
  System.out.println("PASS shape-ray checks="+checks);
 }
}
