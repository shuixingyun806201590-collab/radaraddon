package com.yourname.radaraddon.client.screen;

/** Five non-overlapping print areas inside the 808 by 652 sheet. Shared masthead and receipt stay put. */
record DispatchLayout(String name,DispatchBox photo,DispatchBox lead,DispatchBox wires,DispatchBox board,DispatchBox gossip) {
    private static DispatchBox box(int x,int y,int w,int h) { return new DispatchBox(x,y,w,h); }
    // Exact 8:5 opening and one unit of ink on each side. Never stretch or crop the screened plates.
    private static DispatchBox photo(int x,int y,int units) { return box(x,y,8*units+2,5*units+2); }
    private static final DispatchLayout[] PAGES={
        new DispatchLayout("经典三栏",photo(48,179,28),box(48,331,226,105),
                box(286,179,229,382),box(527,179,233,382),box(48,446,226,115)),
        new DispatchLayout("头版特写",photo(48,179,44),box(414,179,346,99),
                box(48,411,350,150),box(410,411,350,150),box(414,288,346,113)),
        new DispatchLayout("双栏画报",photo(48,179,43),box(48,406,346,68),
                box(406,179,354,194),box(406,383,354,178),box(48,484,346,77)),
        new DispatchLayout("指挥部来稿",photo(430,267,41),box(48,267,370,94),
                box(48,371,370,190),box(48,179,712,78),box(430,484,330,77)),
        new DispatchLayout("情报档案",photo(48,179,37),box(358,179,402,63),
                box(48,378,382,183),box(358,252,402,114),box(442,378,318,183)),
        new DispatchLayout("战区四格",photo(48,179,40),box(382,391,378,75),
                box(382,179,378,202),box(48,391,322,170),box(382,476,378,85)),
        new DispatchLayout("电传专页",photo(48,414,29),box(106,179,596,68),
                box(106,257,596,147),box(294,414,466,147),box(48,571,469,64)),
        new DispatchLayout("反转画刊",photo(406,179,44),box(48,179,346,90),
                box(406,411,354,150),box(48,279,346,163),box(48,452,346,109)),
        new DispatchLayout("编务备忘",photo(93,179,39),box(93,386,314,67),
                box(93,463,314,98),box(449,179,297,218),box(449,416,297,145)),
        new DispatchLayout("号外专电",photo(251,179,38),box(48,381,712,57),
                box(48,448,350,113),box(410,448,350,113),box(48,571,469,64))
    };
    static DispatchLayout get(int id) { return PAGES[Math.max(0,Math.min(PAGES.length-1,id-1))]; }
}
