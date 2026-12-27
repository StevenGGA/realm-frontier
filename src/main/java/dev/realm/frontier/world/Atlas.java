package dev.realm.frontier.world;

import dev.realm.frontier.Panel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;

/** A north-up schematic. Each cell represents a fixed square of real Overworld X/Z coordinates. */
final class Atlas {
    private Atlas() {}
    private static final Item[] icons={Items.WHEAT,Items.RAW_IRON,Items.COAL,Items.ANVIL,Items.SMITHING_TABLE,Items.IRON_SWORD};
    private static String grade(Town t){ return switch(t.tier){case 1->"手作"; case 2->"机造";default->"精工";};}
    static String label(Town t){return t.name+" · "+grade(t)+" "+TYPES[t.type];}
    static String detail(ServerPlayer p,Town t){
        var a=sim(p);Town seat=state(a,p.getUUID());
        String affiliation=t.owns(p.getUUID())?"本国":t.owner!=null?"玩家领地":
            a.towns.stream().filter(other->other.ruler.equals(t.ruler)).findFirst().map(other->other.name+"国").orElse("独立城");
        return affiliation+(seat==null?"":" · "+a.status(seat,t))+"\n"+bearing(p,t)+"\n坐标 X "+t.x+" Z "+t.z+"。\n工艺 "+t.tier+" 级，最多 "+(t.tier+WarFront.production(a,t))+" 条生产线，另需劳工和原料。";
    }
    private static int tile(int x,int z,int cx,int cz,int w){
        int col=Math.floorDiv(x-cx+w/2,w)+2,row=Math.floorDiv(z-cz+w/2,w)+2;
        return col<0||row<0||col>=5||row>=5 ? -1 : row*5+col;
    }
    static void show(ServerPlayer player,boolean local){
        Panel.open(player,local?"周边 · 北朝上":"列国舆图 · 北朝上",(p,u)->{
            WorldLedger a=sim(p);
            BlockPos center=local?p.blockPosition():p.server.overworld().getSharedSpawnPos();
            int cx=center.getX(),cz=center.getZ(),w=local?64:160;
            int me=tile(p.getBlockX(),p.getBlockZ(),cx,cz,w);
            u.grid(5,25);
            for(int i=0;i<25;i++){
                int cell=i;
                List<Town> entries=a.towns.stream().filter(t->tile(t.x,t.z,cx,cz,w)==cell).toList();
                boolean current=i==me;
                String pos="X "+(cx+(i%5-2)*w)+" Z "+(cz+(i/5-2)*w);
                String loc=current?"你所在的区域。":"";
                if(entries.isEmpty()) {
                    u.info(current?Items.COMPASS:Items.GRAY_STAINED_GLASS_PANE,current?"你在这里":"无登记商镇",
                        loc+"中心 "+pos+"。每格 "+w+" 方块，北在上。此图仅显示商镇，不显示地形。");
                } else if(entries.size()==1) {
                    Town t=entries.getFirst();
                    u.add(current?Items.COMPASS:icons[t.type],label(t),loc+detail(p,t)+"点击导航。",q->navigate(q,t));
                } else {
                    u.add(current?Items.COMPASS:Items.CHEST,entries.size()+" 城 · "+pos,
                        loc+"有多座城镇，点击展开城镇名录。",q->select(q,entries,0,local));
                }
            }
            u.info(Items.SPYGLASS,"图例 · "+w+" 格","指南针表示你所在格。作物、矿物与工具标示产业。箱子表示多城。选中图标查看工艺，点击导航。");
            u.add(Items.MAP,local?"看出生地诸国":"看玩家周边","切换地图中心及比例尺。",s->show(s,!local));
            u.add(Items.PAPER,"城镇名录","全部据点按距离排序，抵达后可购买驿报。",s->atlas(s,0));
            back(u);
            for(Town t:a.towns.stream().sorted(Comparator.comparingInt(e->range(p,e))).limit(6).toList())
                u.add(icons[t.type],label(t),detail(p,t)+"点击导航。",s->navigate(s,t));
        });
    }
    private static void select(ServerPlayer player,List<Town> entries,int page,boolean local){
        Panel.open(player,"区域商镇",(p,u)->{
            u.add(Items.MAP,"返回舆图","",q->show(q,local));
            if(page>0)u.add(Items.ARROW,"上一页","",q->select(q,entries,page-1,local));
            if((page+1)*30<entries.size())u.add(Items.ARROW,"下一页","",q->select(q,entries,page+1,local));
            for(Town t:entries.stream().skip(30L*page).limit(30).toList())
                u.add(icons[t.type],label(t),detail(p,t)+"点击导航。",q->navigate(q,t));
        });
    }
}
