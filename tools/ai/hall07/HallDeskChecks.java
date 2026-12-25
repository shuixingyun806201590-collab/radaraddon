package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import javax.imageio.ImageIO;

/** Run against production classes and the Forge 1.20.1 compile classpath, no client or save needed. */
public final class HallDeskChecks {
    static void expect(boolean ok,String reason) {
        if(!ok) throw new AssertionError(reason);
    }
    public static void main(String[] args) throws Exception {
        Path assets=Path.of("src/main/resources/assets/radaraddon");
        var desk=ImageIO.read(assets.resolve("textures/gui/hall/desk.png").toFile());
        expect(desk.getWidth()*9==desk.getHeight()*16 && desk.getColorModel().hasAlpha(),"desk coverage");
        for(int[] size:new int[][]{{320,240},{427,240},{540,960},{854,480},{960,540},{1280,720},{2560,1080}}) {
            var c=HallCanvas.fit(size[0],size[1]);
            expect(c.x()>=0 && c.y()>=0 && c.x(1)<=size[0] && c.y(1)<=size[1],"fit");
            for(var h:HallDeskHotspot.values())
                expect(c.hit(c.x((h.x1+h.x2)/2),c.y((h.y1+h.y2)/2))==h,"center "+h);
            expect(c.hit(c.x(.2),c.y(.49))==HallDeskHotspot.TERMINAL,"bookshelf overlap");
            expect(c.hit(c.x(.64),c.y(.24))==HallDeskHotspot.MILU,"radar overlap");
            expect(c.hit(c.x(.265),c.y(.85))==HallDeskHotspot.FOLDER,"map overlap");
            expect(c.hit(c.x(.32),c.y(.69))==null && c.hit(-1,0)==null,"blank");
        }
        var times=Map.of("intro",5500,"bookshelf",2200,"map",2000,"folder",2000,
                "news",2100,"terminal",2000,"radar",1800);
        for(var spot:HallDeskHotspot.values())
            expect(spot==HallDeskHotspot.MILU || times.containsKey(spot.script),"unmapped "+spot);
        var files=new HashSet<String>();
        for(var script:times.entrySet()) {
            int ms=0,lines=0;
            var json=Files.readString(assets.resolve("hall_cutscenes/"+script.getKey()+".json"));
            var steps=JsonParser.parseString(json).getAsJsonArray();
            expect(steps.size()==4,"storyboard length");
            for(var row:steps) {
                var step=HallCutsceneStep.read(row.getAsJsonObject());
                expect(files.add(step.frame().getPath()),"duplicate frame");
                var image=ImageIO.read(assets.resolve(step.frame().getPath()).toFile());
                expect(image.getWidth()*9==image.getHeight()*16 && image.getColorModel().hasAlpha(),"frame bounds");
                ms+=step.ms();
                if(!step.text().isBlank()) lines++;
            }
            expect(ms==script.getValue() && lines>0,script.getKey()+" timing / caption");
        }
        expect(files.size()==28,"incomplete");
        var bad=JsonParser.parseString("{\"image\":\"map_1\",\"sound\":\"invalid SPACE\",\"ms\":-88}").getAsJsonObject();
        var step=HallCutsceneStep.read(bad);
        expect(step.sound().isEmpty() && step.ms()>0,"resource-pack safety");
        System.out.println("PASS 7 viewport sizes, 7 object centers + overlapping and blank areas, 7 scripts, 28 PNGs, captions, duration, malformed cue");
    }
}
