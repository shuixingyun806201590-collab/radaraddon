package haihou.frame.continuity;
import java.io.*;
import java.nio.file.*;
import java.util.*;
/** Sample-specific windows for 1798088139508. Requests are not successful presents. */
public class Replay {
 public static void main(String[] args) throws Exception{
  var p=new RealFramePolicy();
  var in=Files.newBufferedReader(Path.of(args[0]));
  var k=Arrays.asList(in.readLine().split(","));
  long now=1;
  int id=0;
  int[] totals=new int[6],starts=new int[6],generated=new int[6],requests=new int[6],busy=new int[6];
  double[] seconds=new double[6];
  int previous=0;
  for (String line;(line=in.readLine())!=null;){
   String[] row=line.split(",");
   double dt=Double.parseDouble(row[k.indexOf("whole_ms")]),t=Double.parseDouble(row[k.indexOf("t_ms")])*.001;
   now+=(long)(dt*1e6);
   if(Integer.parseInt(row[k.indexOf("context_flags")])!=0){p.clear();previous=0;continue;}
   int dec=p.sample(++id,now,120);
   int j=t<240?1:t<265?2:t<295?3:t<330?4:5;
   for(int i=0;i<=j;i+=j){
    totals[i]++;seconds[i]+=dt*.001;
    if(dec!=0)busy[i]++;
    if(dec!=0&&previous==0)starts[i]++;
    if(dec==2)requests[i]++;
    generated[i]+=Integer.parseInt(row[k.indexOf("generated_completed")]);
   }
   previous=dec;
  }
  for(int i=0;i<=5;i++)System.out.printf("%d seconds %.1f fps %.1f framecount %d starts %d capture %d requests %d generatedMeasuredOriginal %d%n",i,seconds[i],totals[i]/seconds[i],totals[i],starts[i],busy[i],requests[i],generated[i]);
 }
}
