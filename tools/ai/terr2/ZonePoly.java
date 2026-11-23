import com.yourname.radaraddon.campaign.CampaignSingleZone;
public class ZonePoly { public static void main(String[] a){ var s=CampaignSingleZone.shape(Long.parseLong(a[0])); double[] x=s.xs(), z=s.zs(); StringBuilder b=new StringBuilder(); for(int i=0;i<x.length;i++) b.append(String.format("%.1f,%.1f;",x[i],z[i])); System.out.println(b); } }
