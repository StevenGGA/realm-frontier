package dev.realm.frontier.world;

import java.util.*;

public final class SitePlanTest {
    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }
    public static void main(String[] args){
        Set<String> roads=new HashSet<>(),landmarks=new HashSet<>();
        for(int type=0;type<6;++type){
            landmarks.add(SitePlan.LANDMARKS[type]);
            for(boolean small:new boolean[]{false,true}){
                SitePlan plan=SitePlan.draw(type,small);
                int rx=small?11:15,rz=small?10:15;
                check(plan.cells.equals(SitePlan.draw(type,small).cells),"unstable drawing");
                for(var entry:plan.cells.entrySet()){
                    var c=entry.getKey();var brick=entry.getValue();
                    check(Math.abs(c.x())<=rx&&Math.abs(c.z())<=rz&&c.y()>=0&&c.y()<=17,"outside survey "+c);
                    check(brick.face()>=-1&&brick.face()<=3,"orientation");
                    check(!brick.upper()||brick.id().endsWith("_stairs"),"invalid upper half");
                    check(brick.face()<0||brick.id().endsWith("_stairs")||brick.id().endsWith("_wall_banner"),"invalid rotation");
                }
                for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++)
                    check(plan.cells.containsKey(new SitePlan.Cell(x,0,z)),"hole in floor");
                for(int[] pos:new int[][]{{7,6},{-3,-2},{0,rz}})for(int y=1;y<=2;y++)
                    check(!plan.cells.containsKey(new SitePlan.Cell(pos[0],y,pos[1])),"blocked officer or gate");
                roads.add(plan.deck);
            }
        }
        check(roads.size()==6&&landmarks.size()==6,"missing local identity");
        System.out.println("SitePlanTest OK 12 district layouts, foundations, bounds, entrances and officer positions");
    }
}
