package com.yourname.radaraddon.client.screen;

/** Five non-overlapping print areas inside the 808 by 652 sheet. Shared masthead and receipt stay put. */
record DispatchLayout(String name,DispatchBox photo,DispatchBox lead,DispatchBox wires,DispatchBox board,DispatchBox gossip) {
    private static DispatchBox box(int x,int y,int w,int h) { return new DispatchBox(x,y,w,h); }
    private static final DispatchLayout[] PAGES={
        new DispatchLayout("经典三栏",box(48,179,230,153),box(48,342,230,99),
                box(290,179,229,382),box(531,179,229,382),box(48,451,230,110)),
        new DispatchLayout("头版特写",box(48,179,394,201),box(454,179,306,93),
                box(48,391,350,170),box(410,391,350,170),box(454,282,306,98)),
        new DispatchLayout("双栏画报",box(48,179,350,217),box(48,406,350,68),
                box(410,179,350,194),box(410,383,350,178),box(48,484,350,77)),
        new DispatchLayout("指挥部来稿",box(320,267,440,206),box(48,267,260,101),
                box(48,378,260,183),box(48,179,712,78),box(320,483,440,78)),
        new DispatchLayout("情报档案",box(48,179,183,230),box(243,179,517,77),
                box(48,419,382,142),box(243,266,517,143),box(442,419,318,142)),
        new DispatchLayout("战区四格",box(48,179,350,186),box(410,375,350,81),
                box(410,179,350,186),box(48,375,350,186),box(410,466,350,95)),
        new DispatchLayout("电传专页",box(48,399,233,162),box(106,179,596,68),
                box(106,257,596,132),box(293,399,467,162),box(48,571,469,64)),
        new DispatchLayout("反转画刊",box(314,179,446,210),box(48,179,254,95),
                box(314,399,446,162),box(48,284,254,163),box(48,457,254,104)),
        new DispatchLayout("编务备忘",box(93,179,320,161),box(93,350,320,76),
                box(93,436,320,125),box(449,179,297,218),box(449,416,297,145)),
        new DispatchLayout("号外专电",box(244,179,320,191),box(48,380,712,58),
                box(48,448,350,113),box(410,448,350,113),box(48,571,469,64))
    };
    static DispatchLayout get(int id) { return PAGES[Math.max(0,Math.min(PAGES.length-1,id-1))]; }
}
