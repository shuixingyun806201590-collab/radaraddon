package com.yourname.radaraddon.deadlystrike.learn;

import java.util.*;

/** Strict bounded JSON reader for local training snapshots (no external runtime dependency). */
final class DsLearnJson {
    private final String text;
    private int at, nodes;
    private DsLearnJson(String text) { this.text = text; }
    static Object parse(String text) {
        if (text == null || text.length() > DsLearnLog.MAX_BYTES) throw new IllegalArgumentException("size");
        DsLearnJson reader = new DsLearnJson(text);
        Object value = reader.value(0); reader.space();
        if (reader.at != text.length()) throw new IllegalArgumentException("trailing data");
        return value;
    }
    private void space() { while (at < text.length() && " \n\r\t".indexOf(text.charAt(at)) >= 0) at++; }
    private boolean take(char c) { space(); if (at < text.length() && text.charAt(at) == c) { at++; return true; } return false; }
    private void need(char c) { if (!take(c)) throw new IllegalArgumentException("expected " + c); }
    private Object value(int depth) {
        if (++nodes > 4096 || depth > 8) throw new IllegalArgumentException("budget");
        space(); if (at >= text.length()) throw new IllegalArgumentException("cut");
        char c = text.charAt(at);
        if (c == '{') {
            at++; Map<String,Object> map = new LinkedHashMap<>();
            if (take('}')) return map;
            do { String key = string(); need(':'); if (map.containsKey(key)) throw new IllegalArgumentException("duplicate key"); map.put(key,value(depth+1)); } while(take(','));
            need('}'); return map;
        }
        if (c == '[') {
            at++; List<Object> list = new ArrayList<>(); if(take(']'))return list;
            do {list.add(value(depth+1));}while(take(',')); need(']'); return list;
        }
        if (c == '"') return string();
        for (String token : List.of("true","false","null")) if(text.startsWith(token,at)) {
            at += token.length(); if(token.equals("null"))return null; return token.equals("true");
        }
        int start=at;
        while(at<text.length() && "0123456789eE+-.".indexOf(text.charAt(at))>=0)at++;
        String num=text.substring(start,at);
        if(!num.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?"))throw new IllegalArgumentException("number");
        if(num.indexOf('.')<0 && num.indexOf('e')<0 && num.indexOf('E')<0)return Long.parseLong(num);
        double n=Double.parseDouble(num);if(!Double.isFinite(n))throw new IllegalArgumentException("nonfinite");return n;
    }
    private String string() {
        need('"'); StringBuilder out=new StringBuilder();
        while(at<text.length()) {
            char c=text.charAt(at++); if(c=='"')return out.toString();
            if(c<32)throw new IllegalArgumentException("control");
            if(c=='\\') {
                if(at>=text.length())throw new IllegalArgumentException("escape"); c=text.charAt(at++);
                switch(c) {
                    case '"','\\','/' -> out.append(c);
                    case 'b' -> out.append('\b'); case 'f' -> out.append('\f'); case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r'); case 't' -> out.append('\t');
                    case 'u' -> {if(at+4>text.length())throw new IllegalArgumentException("unicode");out.append((char)Integer.parseInt(text.substring(at,at+4),16));at+=4;}
                    default -> throw new IllegalArgumentException("escape");
                }
            } else out.append(c);
        }
        throw new IllegalArgumentException("cut string");
    }
}
