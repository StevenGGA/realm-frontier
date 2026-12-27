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

import dev.realm.frontier.Frontier;
import dev.realm.frontier.MotorEntity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import static dev.realm.frontier.city.PlantMachines.*;

/** A campus reuses five full factory orders, not a second production loop. */
final class UnionWorks {
    static final Plant[] kinds={Plant.QUARRY,Plant.MILL,Plant.WASH,Plant.PACK,Plant.POWER};
    static final Item[] feeds={Items.COBBLESTONE,Items.GRAVEL,Items.IRON_NUGGET};
    static String step(ServerPlayer p,Town t,Charter.Site s,Villager v,boolean creative){
        if(s.terraces&&!s.paid){s.status="营造阶梯式生产平台 · "+s.cursor;return SiteBuild.step(p,t,s,v,creative);}
        var w=p.serverLevel();int[] ids=s.chain();var box=Works.depot(w,t);
        for(int j=0;j<ids.length;j++){
            int key=ids[j];var q=t.plots.get(key);
            if(q!=null&&q.plant!=kinds[j])return "联合厂地块已占用";
            if(q!=null&&q.stage==3&&q.built&&!q.pending())continue;
            String issue=Charter.construct(p,t,v,key,Zone.MILL,kinds[j],creative);
            if(issue==null){s.paid=true;s.status="车间 "+(j+1)+"/5 · "+kinds[j].title+" "+t.plots.get(key).stage+"级";}
            return issue;
        }
        if(!s.routed){
            Map<BarrelBlockEntity,PlantLogistics.Policy> routes=new LinkedHashMap<>();
            for(int j=0;j<5;j++){
                var dest=PlantLogistics.barrel(w,t,output(t,ids[j]));
                if(dest==null)return "检查出货口 "+j;
                var rule=new PlantLogistics.Policy();
                if(j<3){
                    rule.target=ids[j+1];rule.only(feeds[j]);if(j<2)rule.lot=32;
                    if(s.terraces)rule.secondary=ids[4];else rule.othersToTown=true;
                }else rule.target=j==3?(s.terraces?ids[4]:PlantLogistics.AUTO):PlantLogistics.HOLD;
                routes.put(dest,rule);
            }
            routes.forEach((b,r)->r.store(b));s.routed=true;
            if(creative)Charter.topUp(box,Map.of(Items.CHAIN,96));
        }
        if(creative&&w.getBlockEntity(drive(t,ids[4])) instanceof MotorEntity motor&&!motor.runningStation()){
            var crystal=new ItemStack(Frontier.CRYSTAL.get());
            CustomData.update(DataComponents.CUSTOM_DATA,crystal,d->d.putInt("rpm",32));
            motor.turbine(t.owner,crystal,8);
        }
        s.status="车间 5/5 · 接通 "+FrogLine.links(w,t)+" 段 · 联廊 "+s.cursor;
        return SiteBuild.step(p,t,s,v,creative);
    }
}
