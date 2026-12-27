package com.yourname.radaraddon.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/** Wrap once per received page. Never truncate a paragraph at a fixed number of rows. */
record DispatchTypeset(List<String> lines,float size,float step) {
    private static boolean word(char c) {
        return c<128 && (Character.isLetterOrDigit(c) || "_-:%".indexOf(c)>=0);
    }

    private static int wrap(String s,int end) {
        if(end>=s.length()) return end;
        int cut=end;
        if("，。！？、）】」》％%]".indexOf(s.charAt(cut))>=0)
            cut=s.offsetByCodePoints(cut,-1);
        // Keep a grid reference, callsign, model or negative coordinate on one line when possible.
        int start=s.lastIndexOf('[',cut-1);
        if(start>0 && s.indexOf(']',start)>=cut) cut=start;
        else if(cut>0 && word(s.charAt(cut-1)) && word(s.charAt(cut))) {
            int at=cut;
            while(at>0 && word(s.charAt(at-1))) at--;
            if(at>0) cut=at;
        }
        return cut>0?cut:end;
    }

    static DispatchTypeset fit(List<String> text,int width,int height,int desired,
                               BiFunction<String,Integer,String> prefix) {
        var rows=new ArrayList<String>();
        for(int size=desired;size>=6;size--) {
            rows.clear();
            int pixels=Math.max(1,(width-1)*9/size);
            for(String paragraph:text) {
                String rest=paragraph.strip();
                while(!rest.isEmpty()) {
                    String chunk=prefix.apply(rest,pixels);
                    if(chunk.isEmpty()) chunk=rest.substring(0,rest.offsetByCodePoints(0,1));
                    chunk=chunk.substring(0,wrap(rest,chunk.length()));
                    rows.add(chunk);
                    rest=rest.substring(chunk.length()).stripLeading();
                }
            }
            int n=Math.max(1,rows.size());
            float step=Math.min(size*1.35f,(float)height/n);
            if(step>=size*1.13f || size==6)
                return new DispatchTypeset(List.copyOf(rows),Math.min(size,step*.88f),step);
        }
        throw new AssertionError();
    }
}
