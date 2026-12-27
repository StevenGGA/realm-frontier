package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.*;

/** Optional stamp: only zoning; the same requests as individual map clicks. */
final class CapitalPlan {
    static String apply(ServerPlayer owner,Town t){
        if(!City.local(owner,t)||!owner.getUUID().equals(t.owner)||t.stride!=17)return "只允许领主在镇仓旁提交";
        if(!t.charter.sites.isEmpty()||!t.plots.isEmpty()||!t.districts.isEmpty())return "示例布局只接受空白镇图";
        var list=plots();
        for(String[] row:list){
            int a=Integer.parseInt(row[1]),b=Integer.parseInt(row[2]);
            String result=Charter.paint(owner,t,cell(a,b),row[0]);
            if(result!=null){
                t.charter.reservations.clear();t.charter.sites.clear();
                return row[0]+" "+a+","+b+" · "+result;
            }
        }
        t.charter.note=list.size()+" 份分区规划已提交，待领主营造";
        return null;
    }
    static List<String[]> plots(){
        var list=new ArrayList<String[]>();
        // Leave the easternmost road open to the wharf, not a second block of housing.
        Collections.addAll(list,new String[][]{
           {"WAY","0","1"},{"HOUSE","-1","0"},{"FOOD","0","-1"},{"SHOP","1","0"},
           {"WAY","1","1"},{"HOUSE","-1","-1"},{"WAY","1","2"},{"PORT","2","2"},
           {"HOUSE","-2","1"},{"HOUSE","-2","-1"},{"HOUSE","0","2"},
           {"WAY","-1","1"},{"WAY","-2","0"},{"WAY","1","-1"},
           {"SHOP","2","0"},{"SHOP","2","-1"},{"HOUSE","-2","2"},
           {"WAY","0","-2"},{"HOUSE","1","-2"},{"HOUSE","-1","-2"},{"HOUSE","-2","-2"},
           {"UNION","-8","0"}
        });
        Collections.addAll(list,CapitalWards.plots());
        return list;
    }
}