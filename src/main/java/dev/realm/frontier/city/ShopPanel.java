package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.TownShops.*;
import dev.realm.frontier.Panel;
import java.util.StringJoiner;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Owner commissions share the ordinary map, warehouse and construction orders. */
final class ShopPanel {
    static void link(Panel ui,Town town){
        ui.add(Items.SMITHING_TABLE,"百工坊 · 开店与委托","建成加工坊后装一件专职工位。木器、锻造、膳食、炼丹、军需都可亲制或委托。",p->list(p,town));
    }
    static void skills(Panel ui,Town town,Person r){
        if(r.trades.isEmpty()&&!busy(town,r))return;
        StringJoiner lines=new StringJoiner("\n");
        for(House h:House.values())if(r.trades.containsKey(h))
            lines.add(h.trade+" Lv."+skill(r,h)+" · "+r.trades.get(h)+"/50");
        if(busy(town,r))lines.add("委托中，结单后恢复原岗。");
        ui.info(Items.EXPERIENCE_BOTTLE,"百工技艺 · 每5批提升一级",lines.toString());
    }
    static void shopLink(Panel ui,Town town,int tile,Plot plot,long now){
        if(plot.plant!=null)return;
        var icon=plot.house==null?Items.CRAFTING_TABLE:plot.house.block.get().asItem();
        String title=plot.house==null?"筹办专职工坊":plot.house.title+" · "+plot.stage+"级";
        String note=plot.order!=null?plot.order.status(town,now):plot.pending()?"待竣工":
            plot.house==null?"需领主到场开店，工位从镇仓扣除。":plot.house.goods;
        ui.add(icon,title+" · "+town.spot(tile).toShortString(),note,p->shop(p,town,tile,plot));
    }
    private static void list(ServerPlayer player,Town town){
        Panel.open(player,"百工坊 · 自由镇",(p,ui)->{
            if(!City.local(p,town)){City.back(ui);return;}
            ui.info(Items.MAP,"从一间加工坊开始","在地图选址建加工坊，或把地块划成加工棚交镇长规划。\n各坊仍可锯木和烘焙；扩建到二、三级可添新品，提高委托量。\n镇仓保留普通原料和成品，不接受命名的原料。");
            for(var e:town.plots.entrySet())if(e.getValue().zone==Zone.MILL&&e.getValue().plant==null)
                shopLink(ui,town,e.getKey(),e.getValue(),p.serverLevel().getGameTime());
            ui.add(Items.BRICKS,"查看营造工单","在地块详情申请扩建。",q->City.orders(q,town));
            City.back(ui);
        });
    }
    private static void shop(ServerPlayer player,Town town,int tile,Plot plot){
        Panel.open(player,"百工坊 · "+town.spot(tile).toShortString(),(p,ui)->{
            if(!City.local(p,town)||town.plots.get(tile)!=plot||plot.plant!=null){City.back(ui);return;}
            if(plot.pending())ui.info(Items.BRICKS,"等待建筑竣工","前往地块详情查看材料与工期。");
            else if(plot.house==null){
                ui.info(Items.OAK_SIGN,"一坊一职 · 柜台 "+bench(town,tile,plot).toShortString(),
                    "镇仓放入下列工位之一。领主站到柜台12格内，点选一家开张。\n工坊原有的烘焙和锯木还可以用。");
                for(House h:House.values())ui.add(h.block.get().asItem(),"开设"+h.title+" · "+h.trade,
                    "消耗 "+h.bench+" ×1\n"+h.goods,City.act(town,true,q->City.say(q,install(q,town,tile,plot,h))));
            }else if(plot.order!=null){
                Order order=plot.order;
                ui.info(Items.CLOCK,order.status(town,p.serverLevel().getGameTime()),
                    order.settled()?"镇仓满时保留整张单，腾出空间后自动结清。\n若原料模组缺失，请恢复对应模组。":
                    order.start<0?"请保持镇仓、居民与工坊加载，确认班次与通道。\n到店开工后可离镇，游戏运行时继续生产。":
                    "工坊已预收全部原料，完成后自动入镇仓。");
                if(!order.settled())ui.add(Items.BARRIER,"停工并结算","已完成的批次交付成品，未制部分退还全额原料。",City.act(town,true,q->{
                    if(town.plots.get(tile)!=plot||plot.order!=order||order.settled())return;
                    order.cancelled=true;
                    City.say(q,"停工，下一次结算时退料，满仓会等待。");
                }));
            }else{
                House h=plot.house;
                ui.info(h.block.get().asItem(),h.title+" · "+plot.stage+"级 · "+plot.stage*4+"批上限",
                    "柜台 "+bench(town,tile,plot).toShortString()+"\n亲制需走近柜台，委托在镇内即可下单。点选下方配方核对库存。\n"+
                    (h==House.KITCHEN?"居民每日先吃面包，缺粮时依次取烤薯、南瓜派、蘑菇煲或炖牛肉，吃完返碗。":"扩建后保留工位和旧配方。"));
                for(Recipe r:Recipe.values())if(r.house==h&&r.enabled()){
                    ItemStack result=r.output.get();
                    String title=r.title+" ×"+result.getCount();
                    if(r.stage>plot.stage)ui.info(Items.IRON_BARS,title+" · "+r.stage+"级解锁",r.ingredients);
                    else ui.add(result.getItem(),title,r.ingredients,q->recipe(q,town,tile,plot,r));
                }
                var at=bench(town,tile,plot);
                if(Works.free(p.serverLevel(),at)&&p.serverLevel().getBlockState(at).isAir())
                    ui.add(Items.OAK_SIGN,"柜台空置 · 重新选业","保留现有楼房与等级，原工位已拆，不退材料。",City.act(town,true,q->{
                        var level=q.serverLevel();
                        if(town.plots.get(tile)!=plot||plot.house!=h||plot.pending()||plot.order!=null||
                            !Works.free(level,at)||!level.mayInteract(q,at)||!level.getBlockState(at).isAir())return;
                        plot.house=null;plot.cached=null;
                        town.log(level.getGameTime(),h.title+"撤柜，保留加工坊");
                    }));
                else ui.info(Items.OAK_SIGN,"更换职业","先手动拆除柜台的"+h.bench+"，再回本页重新选业。");
            }
            ui.add(Items.BRICKS,"地块详情","查看备料与扩建条件。",q->City.detail(q,town,tile));
            link(ui,town);
        });
    }

    static String inventory(Container box,Recipe recipe,int batches){
        StringJoiner lines=new StringJoiner("\n");
        recipe.cost(batches).forEach((item,need)->{
            ItemStack plain=new ItemStack(item);
            int have=0;
            for(int i=0;i<box.getContainerSize();i++){
                ItemStack stack=box.getItem(i);
                if(ItemStack.isSameItemSameComponents(stack,plain))have+=stack.getCount();
            }
            lines.add(plain.getHoverName().getString()+"  "+have+"/"+need+(have<need?" · 缺 "+(need-have):""));
        });
        return lines.toString();
    }
    private static void recipe(ServerPlayer player,Town town,int tile,Plot plot,Recipe recipe){
        Panel.open(player,recipe.house.title+" · "+recipe.title,(p,ui)->{
            if(!City.local(p,town)||town.plots.get(tile)!=plot||plot.house!=recipe.house){City.back(ui);return;}
            var level=p.serverLevel();
            var box=Works.depot(level,town);
            if(plot.order!=null||plot.pending()||box==null){
                shopLink(ui,town,tile,plot,level.getGameTime());
                return;
            }
            ItemStack product=recipe.output.get();
            ui.info(product.getItem(),recipe.title+" ×"+product.getCount()+" / 批",recipe.ingredients+
                "\n镇仓原料显示为 现有/所需。仅扣普通原料，全部成品入镇仓。");
            ui.add(Items.CRAFTING_TABLE,"领主亲制 · 1批","站在柜台12格以内，立即结算。\n"+inventory(box,recipe,1),
                City.act(town,true,q->City.say(q,submit(q,town,tile,plot,recipe,1,null))));
            Person worker=candidate(level,town,plot);
            if(worker==null)ui.info(Items.PLAYER_HEAD,"暂无可用工匠","需在场的健康成年镇民。请先照料缺粮者，解除固定岗位，或等其他委托结束。");
            else{
                int seconds=(cycle(worker,plot.house,plot.stage)+19)/20;
                ui.info(Items.PLAYER_HEAD,worker.name+" · "+plot.house.trade+" Lv."+skill(worker,plot.house),
                    (working(level.getDayTime(),worker.night)?"当班":"等候下一班")+" · 约"+seconds+"秒 / 批\n"+
                    "一次预付，居民到店开工后可离开。服务器运行时继续，满仓待取。\n完成每5批提升一级。伤病或缺粮会停单，退还余料。");
                for(int batches:new int[]{1,4,8,12})if(batches<=plot.stage*4)
                    ui.add(Items.WRITABLE_BOOK,"委托 "+batches+" 批 · "+recipe.title+" ×"+(product.getCount()*batches),
                        inventory(box,recipe,batches),City.act(town,true,q->{
                            City.say(q,submit(q,town,tile,plot,recipe,batches,worker));
                            if(plot.order!=null)shop(q,town,tile,plot);
                        }));
            }
            ui.add(Items.ARROW,"返回"+plot.house.title,"查看其他配方",q->shop(q,town,tile,plot));
        });
    }

    private ShopPanel(){}
}
