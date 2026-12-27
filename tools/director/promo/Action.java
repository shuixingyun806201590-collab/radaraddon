package field92probe;

import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import java.nio.file.*;
import java.util.*;

/** Source-clock effects in the 3-D world. Never run a second simulation while exporting. */
@Mod.EventBusSubscriber(modid="field92probe")
public final class Action {
    static final ArrayList<Action> rounds=new ArrayList<>();
    static final BufferBuilder mesh=new BufferBuilder(524288);
    static final Random random=new Random();
    static Matrix4f mat;
    static Vec3 camera,side,up;
    final String actor;
    final boolean big,jet;
    final double begin,end;
    final List<Vec3> points=new ArrayList<>();
    final double[] times;
    final int salt;
    final boolean hit;
    Action(JsonObject o){
        actor=o.get("actor").getAsString();
        jet=actor.equals("fighter");big=actor.equals("n1000")||actor.equals("n90m");
        hit=o.get("hit").getAsBoolean();
        salt=o.get("id").getAsString().hashCode();
        JsonArray src=o.getAsJsonArray("path");
        times=new double[src.size()];
        for(var row:src){
            var a=row.getAsJsonArray();times[points.size()]=a.get(0).getAsDouble();
            points.add(new Vec3(a.get(1).getAsDouble(),a.get(2).getAsDouble(),a.get(3).getAsDouble()));
        }
        begin=times[0];end=times[times.length-1];
    }
    static void load(Path root)throws Exception{
        for(JsonElement x:JsonParser.parseString(Files.readString(root.resolve("fx.json"))).getAsJsonArray()){
            if(rounds.size()>=2200)throw new IllegalArgumentException("overflow");
            rounds.add(new Action(x.getAsJsonObject()));
        }
        Board.note("source effects "+rounds.size());
    }
    Vec3 point(double t){
        if(t<=begin)return points.get(0);
        if(t>=end)return points.get(times.length-1);
        int i=1;while(times[i]<t)i++;
        return points.get(i-1).lerp(points.get(i),(t-times[i-1])/Math.max(.00001,times[i]-times[i-1]));
    }
    @SubscribeEvent public static void world(RenderLevelStageEvent e){
        if(!Board.enabled||Board.fail||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        if(e.getCamera()!=Minecraft.getInstance().gameRenderer.getMainCamera())return;
        double tick=Board.sourceTick();
        camera=e.getCamera().getPosition();
        try{
            if(tick<0)return;
            var normal=e.getCamera().getLookVector();
            var look=new Vec3(normal.x(),normal.y(),normal.z());
            side=look.cross(new Vec3(0,1,0)).normalize();up=side.cross(look).normalize();
            mat=e.getPoseStack().last().pose();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
            RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            try{
                mesh.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
                for(var a:rounds)if(tick>=a.begin-.03 && tick<a.end+(a.big?135:48))a.draw(tick);
                BufferUploader.drawWithShader(mesh.end());
            }finally{
                RenderSystem.depthMask(true);RenderSystem.enableCull();RenderSystem.disableBlend();
            }
        }catch(Throwable ex){Board.stop(ex);}
    }
    void draw(double t){
        if(jet){
            for(int i=0;i<=228;i++){
                double q=t-4.9-i*.21;if(q<begin||q>end)continue;
                Vec3 p=point(q).add(Math.sin(q*.31)*.1,0.2+i*.0035+Math.cos(q*.34)*i*.00097,Math.sin(q*.14)*i*.002);
                glow(p,.46+i*.0064,0xb9b6af,.62-i*.00265);
            }
            return;
        }
        double age=t-begin;
        Vec3 p=points.get(0),target=points.get(points.size()-1);
        if(actor.equals("foot") || actor.equals("tread")){
            boolean pad=actor.equals("foot");
            if(age>24 || age<0)return;
            random.setSeed(salt);
            double s=pad?1:.68;
            for(int j=0;j<(pad?10:6);j++){
                double a=random.nextDouble()*Math.PI*2,r=(.3+random.nextDouble())*s;
                double u=(.6+Math.sqrt(age)*.37)*r;
                Vec3 cloud=p.add(Math.cos(a)*u-.035*age,.12+age*(.008+.065*random.nextDouble()),Math.sin(a)*u);
                glow(cloud,r*(.47+.052*age),0xc8aa82,(pad?.59:.44)*(1-age/24));
            }
            return;
        }
        Vec3 dir=target.subtract(p).normalize();
        if(age<(big?4:1.4)){
            double f=Math.min(1,1-age/(big?4:1.4));
            Vec3 burst=p.add(dir.scale(big?.55:.24));
            glow(burst,big?5.7:.95,0xff6008,.80*f);
            glow(burst,big?2.8:.43,0xffbf43,1.8*f);
            glow(burst,big?1.35:.21,0xfffbe1,3*f);
            if(big)for(int j=0;j<8;j++){
                double a=j*2.4;
                Vec3 v=burst.add(side.scale(Math.cos(a)*3)).add(up.scale(Math.sin(a)*3));
                line(burst,v,.37*f,0xffbb40,.8*f);
            }
        }
        if(big && age<44)smoke(p,dir,age,false);
        if(t<=end+.15){
            Vec3 here=point(t);
            Vec3 tail=point(t-(big?.72:.38));
            if(target.distanceToSqr(p)>1 && t-begin<1.8&&actor.equals("infantry")){
                here=target;tail=p;
            }
            line(tail,here,big?.15:.04,0xff9014,.9);
            line(tail,here,big?.055:.016,0xfff4bb,1);
            glow(here,big?.86:.26,0xff7811,.78);
            glow(here,big?.33:.08,0xfff6c4,1);
            if(big)for(int j=1;j<=28;j++)if(t-.19*j>begin)
                glow(point(t-j*.19),.16+.016*j,0xefdbc1,.4-.01*j);
        }
        if(hit && t>=end){
            double dt=t-end;
            if(big){
                if(dt<6){
                    Vec3 c=target.add(0,.45,0);
                    glow(c,8+dt,0xff510c,.95-dt*.15);
                    glow(c,5,0xffae21,1.5-dt*.24);
                    glow(c,2.8,0xfffada,2-dt*.32);
                }
                smoke(target,dir.scale(-1),dt,true);
            }else if(dt<12)glow(target.add(.06*dt,.079*dt,0),.24+.074*dt,0xc8b089,.72-.05*dt);
        }
    }
    void smoke(Vec3 base,Vec3 dir,double t,boolean burst){
        random.setSeed(salt+(burst?41:0));
        double f=1-t/(burst?135:44);
        for(int j=0;j<(burst?85:35);j++){
            double a=random.nextDouble()*Math.PI*2;
            double v=random.nextDouble(),h=random.nextDouble();
            double d=(burst?1.05:.56)*v*(1-Math.exp(-t*.065))*10;
            Vec3 p=base.add(Math.cos(a)*d-.042*t,h*(burst?.9:.42)*Math.min(t,14)+t*.056,Math.sin(a)*d)
                    .add(dir.scale((burst?.7:2.65)*h));
            int color=burst?(h>.46?0x36322e:0x8c7457):0xb8ab97;
            double r=(.4+v*.55)*(burst?3:2)*(.33+Math.min(t,28)*.05);
            glow(p,r,color,Math.min(1,f*(burst?.82:.56)));
            if(burst && t<16 && j<36){
                Vec3 dv=new Vec3(Math.cos(a)*v,h*1.4,Math.sin(a)*v);
                Vec3 w=base.add(dv.scale(t)).add(0,-.042*t*t,0);
                line(w.subtract(dv),w,.053,0xff9829,1-t/16);
            }
        }
    }
    static void vertex(Vec3 p,int c,double alpha){
        mesh.vertex(mat,(float)p.x,(float)p.y,(float)p.z).color(c>>16,(c>>8)&255,c&255,(int)Math.max(0,Math.min(255,alpha*255))).endVertex();
    }
    static void glow(Vec3 pos,double r,int c,double f){
        if(f<=0)return;
        Vec3 p=pos.subtract(camera);
        if(p.lengthSqr()<.27*r*r)return;
        Vec3 a=p.add(side.scale(r));
        for(int i=1;i<=10;i++){
            double phase=i*.628318530718;
            Vec3 b=p.add(side.scale(r*Math.cos(phase))).add(up.scale(r*Math.sin(phase)));
            vertex(p,c,f);vertex(a,c,0);vertex(b,c,0);a=b;
        }
    }
    static void line(Vec3 aa,Vec3 bb,double r,int c,double f){
        Vec3 a=aa.subtract(camera),b=bb.subtract(camera);
        Vec3 d=b.subtract(a).cross(a).normalize().scale(r);
        vertex(a.subtract(d),c,f);vertex(b.subtract(d),c,f);vertex(b.add(d),c,f);
        vertex(a.subtract(d),c,f);vertex(b.add(d),c,f);vertex(a.add(d),c,f);
    }
}
