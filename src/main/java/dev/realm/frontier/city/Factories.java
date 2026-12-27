package dev.realm.frontier.city;

import dev.realm.frontier.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import static dev.realm.frontier.city.TownBook.*;

public final class Factories {
    private Factories(){}
    public static void register(){NeoForge.EVENT_BUS.addListener(Factories::tick);}
    public static void open(ServerPlayer p){PlantPanel.open(p);}
    static void detail(ServerPlayer p,Town t,int i){PlantPanel.detail(p,t,i);}
    private static void tick(ServerTickEvent.Post e){
        var w=e.getServer().overworld();long now=w.getGameTime();
        if(now%5!=0)return;
        for(var t:TownBook.get(e.getServer()).towns.values()){
            if(!w.hasChunkAt(t.centre)){
                for(var entry:t.plots.entrySet()){
                    var plot=entry.getValue();
                    if(plot.plant==Plant.IRONWORKS&&plot.stage>=2)IronWorks.disengage(w,t,entry.getKey());
                }
                continue;
            }
            if(now%40==0)FrogLine.integrate(w,t);
            boolean plants=false;
            for(var entry:t.plots.entrySet()){
                var plot=entry.getValue();int i=entry.getKey();
                if(plot.plant==null||!plot.built||plot.pending())continue;
                if(plot.plant==Plant.IRONWORKS){
                    if(plot.stage>=2)IronWorks.checkDrive(w,t,i,now);
                    continue;
                }
                plants=true;
                if(plot.stage==3&&PlantMachines.ready(w,t,i))FrogLine.tick(w,t,i);
                PlantMachines.tick(w,t,i,now);
            }
            if(plants&&now%20==0)PlantLogistics.tick(w,t,now);
        }
    }
    private static void charge(ServerPlayer p,Town t,int i){
        var w=p.serverLevel();var plot=t.plots.get(i);
        if(plot==null||plot.plant!=Plant.POWER||!PlantBuilding.working(w,t,i))return;
        var pos=PlantMachines.drive(t,i);
        if(w.mayInteract(p,pos)&&w.getBlockEntity(pos) instanceof MotorEntity motor){
            for(var stack:p.getInventory().items){
                if(stack.is(Frontier.CRYSTAL.get())&&motor.turbine(t.owner,stack,PlantMachines.ratio(plot.stage))){
                    p.getInventory().setChanged();City.say(p,"已装入动力总厂晶核 · "+pos.toShortString());detail(p,t,i);return;
                }
            }
        }
        City.say(p,"请带正转晶核，并检查动力机是否已接入其他动力。");detail(p,t,i);
    }
    static void controls(ServerPlayer p,Panel ui,Town t,int i){
        var plot=t.plots.get(i);var w=p.serverLevel();
        if(plot==null||plot.plant==null||plot.pending())return;
        var input=PlantLogistics.barrel(w,t,PlantMachines.input(t,i));
        if(input==null)return;
        if(plot.plant==Plant.POWER){
            ui.add(Frontier.CRYSTAL.get(),"装入总厂晶核 · ×"+PlantMachines.ratio(plot.stage),
                "取背包首颗正转晶核，空手右键动力机可取回。\n主机 "+PlantMachines.drive(t,i).toShortString()+
                (plot.stage>=3?CentralStores.summary(w,t,i,input):""),
                City.act(t,true,q->charge(q,t,i)));
        }else{
            NativeStaff.controls(p,ui,t,i);
            if(plot.stage==1)ui.info(Items.STICK,"手摇作坊",(plot.plant==Plant.WASH?"蹲下按住手柄水洗 · ":"按住主轴手柄驱动 · ")+PlantMachines.drive(t,i).toShortString());
        }
        if(plot.stage<2)return;
        var d=input.getPersistentData();
        if(plot.plant==Plant.WASH||plot.plant==Plant.PACK){
            boolean wind=plot.plant==Plant.WASH;
            String mode=wind?new String[]{"常规水洗","砂烧玻璃","砂转灵魂沙","碎矿水洗"}[d.getInt(WindShop.MODE)&3]:
                    (d.getBoolean("PressMixOff")?"只轧板":"轧板与合金");
            ui.add(wind?Items.GLASS:Items.ANDESITE,"工序 · "+mode,"点击切换新投料的去向，机内材料继续处理。",City.act(t,true,q->{
                var world=q.serverLevel();
                if(t.plots.get(i)!=plot||plot.pending()||!PlantBuilding.working(world,t,i)||
                   PlantLogistics.barrel(world,t,PlantMachines.input(t,i))!=input||!input.canOpen(q)||!world.mayInteract(q,input.getBlockPos()))return;
                if(wind)d.putInt(WindShop.MODE,(d.getInt(WindShop.MODE)+1)&3);
                else d.putBoolean("PressMixOff",!d.getBoolean("PressMixOff"));
                input.setChanged();detail(q,t,i);
            }));
        }
        if(plot.plant==Plant.PACK){
            boolean hold=d.getBoolean("PressIngotOnly");
            ui.add(Items.IRON_INGOT,hold?"压锭后直接出货":"压锭后自动轧板","点击切换。直接进蓝桶的金属锭仍会轧板。",City.act(t,true,q->{
                var world=q.serverLevel();
                if(t.plots.get(i)!=plot||plot.pending()||!PlantBuilding.working(world,t,i)||
                   PlantLogistics.barrel(world,t,PlantMachines.input(t,i))!=input||!input.canOpen(q)||!world.mayInteract(q,input.getBlockPos()))return;
                input.getPersistentData().putBoolean("PressIngotOnly",!hold);input.setChanged();detail(q,t,i);
            }));
        }
        var chain=FrogLine.chain(w,t,i);
        ui.info(Items.CHAIN,"镇网 · "+FrogLine.links(w,t)+" 段 · "+(chain==null?0:(int)Math.abs(chain.getSpeed()))+" RPM",
            "镇仓放铁链，屋顶留出净空，自动连接附近厂房。\n运转异常请检查动力总厂晶核、断轴和应力。"+
            (plot.stage<3?"\n三级增设蛙港。":"\n蛙港 · "+(FrogLine.linked(w,t,i)?FrogLine.address(t,i):"等待接入")));
    }
}
