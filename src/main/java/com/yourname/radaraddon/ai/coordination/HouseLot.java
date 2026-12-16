package com.yourname.radaraddon.ai.coordination;

import java.util.*;
import java.util.function.BiPredicate;

/** Door, inclusive bounds, optional exact row spans. The same encoding drives hit tests and paint. */
public final class HouseLot {
    private HouseLot(){}
    public static int[] encode(int x,int z,int[] rect,BiPredicate<Integer,Integer> cell){
        int[] head={x,z,rect[0],rect[1],rect[2],rect[3]};
        if(cell==null)return head;
        int[] rows=Arrays.copyOf(head,48);
        int size=6;
        for(int j=rect[1];j<=rect[3];j++){
            for(int i=rect[0];i<=rect[2];i++){
                if(!cell.test(i,j))continue;
                int first=i;
                while(i<rect[2] && cell.test(i+1,j))i++;
                if(size+3>rows.length)rows=Arrays.copyOf(rows,rows.length*2);
                rows[size++]=j;rows[size++]=first;rows[size++]=i;
            }
        }
        return size==6?new int[0]:Arrays.copyOf(rows,size);
    }
    public static boolean contains(int[] lot,int x,int z){
        if(lot.length<6 || x<lot[2] || z<lot[3] || x>lot[4] || z>lot[5])return false;
        if(lot.length==6)return true;
        for(int i=6;i+2<lot.length && lot[i]<=z;i+=3)
            if(lot[i]==z && x>=lot[i+1] && x<=lot[i+2])return true;
        return false;
    }
}
