package dev.realm.frontier.city;

import dev.realm.frontier.Panel;
import java.util.Comparator;
import java.util.StringJoiner;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;

/** All choices and prices are server-side. Survey just the selected lot, never all 24 lots on every redraw. */
final class PlantPanel {
    private PlantPanel(){}
    private static String point(BlockPos b){return b.toShortString();}
    private static String phase(Plot p){
        if(p.legacyPlant)return "1.2 旧厂";
        if(p.assembling())return PlantBuilding.phase(p.stage+1)+(p.pending()?"待建":"待续建");
        return p.upgrading?"扩建中":p.built?p.stage+" 级":"待建";
    }
    private static void back(Panel panel,Town t){
        panel.add(Items.ARROW,"工厂总览","切换厂址，查看工单。",s->home(s,t));
        City.back(panel);
    }
    static void open(ServerPlayer p){
        var town=TownBook.get(p.server).towns.values().stream().filter(a->a.stride==17&&City.local(p,a))
            .min(Comparator.comparingDouble(a->p.distanceToSqr(a.centre.getCenter()))).orElse(null);
        if(town==null){
            Panel.open(p,"工业选址",(u,ui)->{
                ui.info(Items.BARREL,"先在附近建立自由镇","找一片开阔平地，身上带一个木桶。在手册「城建」建镇，再回到镇仓 64 格内。需要新式 17×17 地块。");
                City.back(ui);
            });
        }else home(p,town);
    }
    private static void home(ServerPlayer player,Town town){
        Panel.open(player,"工厂 · "+town.name,(p,ui)->{
            if(!City.local(p,town)){City.back(ui);return;}
            ui.info(Items.BOOK,"第一条产线 · 从石到铁",
                "先建"+Plant.QUARRY.title+"、"+Plant.MILL.title+"、"+Plant.WASH.title+"与"+Plant.PACK.title+"。圆石磨成砂砾，洗出铁粒，九粒合一锭。\n"
                +"选厂型后查看地图。点空地勘察，再确认排单。材料放镇仓，营造工可接单，也能自行施工。\n"
                +"常规厂二级合并相邻地块，三级增加打包机和蛙港。镇级二级并掌握铁板工艺后，可在两格上分三期建双脊铁工场。");
            ui.info(Items.CHAIN,"动力与分拣",
                "把动力厂和生产厂的屋顶链轮联网，检查链速与负载。\n"
                +"用物流页给同种原料指定去向，例如把铁粒只发到"+Plant.PACK.title+"。\n"
                +"副手持铁粒登记样品，开启「未选中的货送镇仓」，燧石就不会堵住出料桶。");
            ui.info(Items.MAP,"镇级 "+Works.level(town)+" · "+point(town.centre),
                "道路、住宅、麦田和加工类建筑各一处可升二级。再添一条路、一栋住宅，完成一次扩建可升三级。\n"
                +"自动扩建需要居民、领主在主世界在线、镇仓材料和可施工的地基。\n"+Works.progress(town));
            ui.add(Items.WRITABLE_BOOK,"工业科技 · 示范登记","用背包或镇仓里的实物向居民示范，查看各类工厂的建造条件。",
                q->IndustrialTech.open(q,town));
            for(var e:town.plots.entrySet()){
                var plot=e.getValue();
                if(plot.plant==null)continue;
                int i=e.getKey();
                if(plot.legacyPlant){ui.info(Items.BARRIER,Works.label(town,plot)+" #"+(i+1),PlantBuilding.LEGACY);continue;}
                ui.add(plot.plant.icon(),plot.plant.title+" #"+(i+1)+" · "+phase(plot),
                    "厂址 "+point(town.spot(i))+"\n"+(plot.pending()||plot.assembling()?Works.bill(town,plot):PlantLogistics.status(town,i)),
                    q->detail(q,town,i));
            }
            for(Plant kind:PlantBuilding.types()){
                String tech=IndustrialTech.known(p.serverLevel(),town,kind)?"已掌握":IndustrialTech.requirement(kind);
                ui.add(kind.icon(),"建造 · "+kind.title,kind.help+"\n"+tech+"\n"+PlantBuilding.bill(town,kind,1)
                    +"\n点选地块后显示地基与额外用料。",q->map(q,town,kind));
            }
            ui.add(Items.PAPER,"工单与生产","查看本镇各类建筑，共用镇仓备料。",q->City.orders(q,town));
            City.back(ui);
        });
    }

    private static void map(ServerPlayer player,Town t,Plant kind){
        Panel.open(player,"选址 · "+kind.title,(p,ui)->{
            if(!City.local(p,t)){City.back(ui);return;}
            ui.grid(5,WINDOW);
            for(int index=0;index<WINDOW;index++){
                int i=index;
                int anchor=t.claim(i);
                Plot plot=t.plots.get(anchor);
                String at="地块 #"+(i+1)+"　"+point(t.spot(i));
                if(i==CENTRE)ui.info(Items.BARREL,"镇仓",at+"\n地图上北下南，每格为一块 17×17 厂址。选空地后先勘察，不会立即下单。");
                else if(plot!=null&&anchor!=i){
                    ui.add(Items.IRON_BARS,"合并厂房 · "+plot.plant.title,at+"\n主厂 #"+(anchor+1)+" · 点击查看",q->detail(q,t,anchor));
                }else if(plot!=null){
                    ui.add(plot.plant==null?Items.BRICKS:plot.plant.icon(),Works.label(t,plot),
                        at+"\n已占用 · "+phase(plot),q->{
                            if(plot.plant!=null)detail(q,t,i);else City.detail(q,t,i);
                        });
                }else{
                    Zone marked=t.districts.get(i);
                    var origin=t.origin(i);
                    boolean loaded=p.serverLevel().hasChunkAt(origin);
                    String description=at+"\n"+(loaded?"点选勘察厂址。":"地块未加载，靠近后再试。")
                        +(marked==null?"":"\n这里已划为"+marked.title+"候选地。确认排单后将替换候选。");
                    if(loaded&&kind==Plant.QUARRY)
                        description+="\n"+Quarry.chart(p.serverLevel(),origin).split("\n",2)[0]+" 最终以地基为准。";
                    ui.add(!loaded?Items.GRAY_STAINED_GLASS_PANE:marked==null?Items.GRASS_BLOCK:Items.OAK_SIGN,
                        "勘察 · "+kind.title,description,q->preview(q,t,i,kind,0));
                }
            }
            ui.info(kind.icon(),kind.title,kind.help+"\n上北下南。点击空地勘察，点击建筑查看。");
            back(ui,t);
        });
    }
    private static void preview(ServerPlayer player,Town t,int tile,Plant kind,int turn){
        Panel.open(player,"勘察 · "+kind.title,(p,ui)->{
            if(!City.local(p,t)){City.back(ui);return;}
            Works.Quote quote=PlantBuilding.quote(p,t,tile,kind,turn);
            ui.info(kind.icon(),kind.title+" #"+(tile+1),kind.help+"\n"+point(quote.centre())+"\n"+quote.description());
            if(kind==Plant.IRONWORKS){
                ui.info(Items.BRICKS,"二期备料",PlantBuilding.bill(t,kind,2));
                ui.info(Items.IRON_PICKAXE,"三期备料",PlantBuilding.bill(t,kind,3));
            }
            for(int d=0;d<4;d++){
                int direction=d;
                int neighbor=PlantBuilding.wing(tile,d);
                String title=(turn==d?"✓ ":"")+"向"+PlantBuilding.direction(d)+(kind==Plant.IRONWORKS?"并地":"扩建");
                if(!valid(neighbor)){ui.info(Items.BARRIER,title,"界外或镇仓，无法合并。");continue;}
                boolean blocked=t.occupied(neighbor)||t.districts.containsKey(neighbor);
                ui.add(blocked?Items.RED_TERRACOTTA:turn==d?Items.LIME_TERRACOTTA:Items.COMPASS,title,
                    (kind==Plant.IRONWORKS?"开工即需 #":"二级需 #")+(neighbor+1)+" · "+point(t.origin(neighbor))+"\n"
                    +(blocked?"邻地已有规划或建筑，暂不能合并。":kind==Plant.IRONWORKS?"下单即锁定两格，清空地板层到上方 18 格。":"一级只占本格。二级排单时锁定邻地。"),
                    q->preview(q,t,tile,kind,direction));
            }
            if(quote.issue()!=null)ui.info(Items.BARRIER,"暂不能建造",quote.issue()+"\n清理障碍或换地后重试。");
            else ui.add(Items.WRITABLE_BOOK,"确认排单 · "+kind.title,
                "将替换本格原有划区。"+(kind==Plant.IRONWORKS?"两格同时锁定，三期分别备料。":"")+"营造工可自动接单，施工时从镇仓扣料。",City.act(t,false,q->{
                    var renewed=PlantBuilding.quote(q,t,tile,kind,turn);
                    if(renewed.issue()!=null){City.say(q,renewed.issue());return;}
                    if(!renewed.equals(quote)){City.say(q,"地基或用料变化，请刷新报价再下单。");return;}
                    var issue=PlantBuilding.order(q,t,tile,kind,turn);
                    if(issue==null)detail(q,t,tile);else City.say(q,issue);
                }));
            if(kind==Plant.QUARRY)chart(p,ui,quote.centre());
            ui.add(Items.MAP,"另选地块","查看其他地块。",q->map(q,t,kind));
            back(ui,t);
        });
    }
    private static void chart(ServerPlayer p,Panel ui,BlockPos at){
        boolean loaded=p.serverLevel().hasChunkAt(at)&&!p.serverLevel().isOutsideBuildHeight(at);
        ui.info(Items.SPYGLASS,"岩层与群系 · 当地产出",loaded?Quarry.chart(p.serverLevel(),at):"请等厂址区块加载。");
    }
    private static String list(BarrelBlockEntity box){
        var names=new StringJoiner("\n");
        for(int i=0;i<box.getContainerSize();i++){
            var s=box.getItem(i);
            if(!s.isEmpty())names.add(s.getHoverName().getString()+" ×"+s.getCount());
        }
        return names.length()==0?"空桶":names.toString();
    }

    static void detail(ServerPlayer player,Town t,int tile){
        Panel.open(player,"工厂 · 地块 #"+(tile+1),(p,ui)->{
            Plot plot=t.plots.get(tile);
            if(!City.local(p,t)||plot==null||plot.plant==null){City.back(ui);return;}
            if(plot.legacyPlant){ui.info(Items.BARRIER,Works.label(t,plot),PlantBuilding.LEGACY);back(ui,t);return;}
            Plant kind=plot.plant;
            ui.info(kind.icon(),kind.title+" · "+phase(plot),
                kind.help+"\n厂址 "+point(t.spot(tile))+"\n"+PlantBuilding.footprint(t,tile,plot));
            if(plot.pending()){
                var depot=Works.depot(p.serverLevel(),t);
                String shortage=depot==null?"镇仓未加载":Works.shortage(depot,Works.plan(t,tile,plot.zone));
                ui.info(Items.PAPER,"本期材料与缺口",Works.bill(t,plot)+"\n"+shortage);
                ui.add(Items.IRON_AXE,plot.upgrading?"亲自扩建":"亲建 · 按工单施工",
                    "在中心 12 格内、避开施工范围。镇仓按本期工程支付。",City.act(t,false,q->{
                        if(t.plots.get(tile)!=plot||!plot.pending())return;
                        if(!PlantBuilding.near(t,tile,q)){City.say(q,"请到任一厂房中心 12 格内。");return;}
                        var issue=Residents.operate(q.serverLevel(),t,tile,Job.BUILD,q);
                        City.say(q,issue==null?(plot.assembling()?"本期完工，下一期请备料。":"工厂施工完成。"):issue);
                    }));
            }else if(plot.assembling()){
                var depot=Works.depot(p.serverLevel(),t);
                String shortage=depot==null?"镇仓未加载":Works.shortage(depot,Works.next(t,tile));
                ui.info(Items.PAPER,"下一期材料与缺口",Works.bill(t,plot)+"\n"+shortage+"\n三期竣工后开放生产和运输。");
            }else if(kind==Plant.IRONWORKS)IronWorks.panel(p,ui,t,tile);
            else operation(p,ui,t,tile,plot);
            if(kind==Plant.QUARRY)chart(p,ui,t.spot(tile));
            if(plot.stage<3){
                if(plot.built&&!plot.upgrading){
                    int target=plot.stage+1;
                    int required=plot.assembling()?2:target;
                    String bill=PlantBuilding.bill(t,kind,target)+(plot.assembling()?"":"\n如需平整地基，按现场追加泥土。");
                    String blocked=PlantBuilding.expansionIssue(t,tile,plot);
                    if(blocked!=null)ui.info(Items.BARRIER,"扩建受阻",blocked+"\n"+bill);
                    else if(Works.level(t)<required)ui.info(Items.IRON_BARS,"需镇级 "+required+" 才能扩建",bill);
                    else ui.add(Items.BRICKS,plot.assembling()?"安排"+PlantBuilding.phase(target):"扩建至 "+target+" 级",bill,City.act(t,false,q->{
                        if(t.plots.get(tile)!=plot||plot.pending()||plot.stage+1!=target)return;
                        var error=Works.upgrade(q.serverLevel(),t,tile,q);
                        City.say(q,error==null?t.notice:error);
                    }));
                }
                ui.add(Items.LEVER,"自动扩建 · "+(plot.autoGrow?"开":"关"),
                    "领主可切换。镇级、材料和地基达标时排单，已受理的工程可在地块页撤销。",City.act(t,true,q->{
                        if(t.plots.get(tile)==plot&&plot.stage<3)plot.autoGrow=!plot.autoGrow;
                    }));
            }
            ui.add(Items.OAK_SIGN,"查看地块与撤单","管理施工、缺料、撤单或注销。",q->City.detail(q,t,tile));
            back(ui,t);
        });
    }

    private static void operation(ServerPlayer p,Panel ui,Town t,int tile,Plot plot){
        var w=p.serverLevel();
        var input=PlantLogistics.barrel(w,t,PlantMachines.input(t,tile));
        var output=PlantLogistics.barrel(w,t,PlantMachines.output(t,tile));
        if(input==null||output==null||!PlantBuilding.working(w,t,tile)){
            ui.info(Items.BARRIER,"厂房或货桶未就绪","请靠近厂区，检查镇仓、厂房、机器朝向和原有货桶。");
            return;
        }
        boolean off=input.getPersistentData().getBoolean("PlantOff");
        ui.info(Items.CLOCK,(off?"已停机":"动力")+" · "+PlantMachines.rpm(w,t,tile)+" RPM",
            PlantMachines.state(input)+"\n产出 "+PlantMachines.count(input)+"　消耗 "+PlantMachines.taken(input)+"\n点击底部刷新查看最新状态。");
        ui.info(Items.CHEST,"进料桶 · "+point(input.getBlockPos()),list(input));
        ui.info(Items.BARREL,"出料桶 · "+point(output.getBlockPos()),list(output));
        ui.add(Items.HOPPER,"物流 · 线路与分拣",PlantLogistics.status(t,tile)+"\n分流、指定目标、接货桶或转手动。",
            q->PlantLogistics.open(q,t,tile));
        ui.add(Items.REDSTONE_TORCH,off?"开机 · 继续生产":"停机 · 暂停新批次",
            "领主可切换。停机暂停本厂自动发货和收料，已入原生设备的物料可继续处理。",City.act(t,true,q->{
                if(t.plots.get(tile)!=plot||plot.pending()||!PlantBuilding.working(q.serverLevel(),t,tile)
                    ||PlantLogistics.barrel(q.serverLevel(),t,PlantMachines.input(t,tile))!=input||!input.canOpen(q)||!q.serverLevel().mayInteract(q,input.getBlockPos()))return;
                input.getPersistentData().putBoolean("PlantOff",!off);input.setChanged();
            }));
        Factories.controls(p,ui,t,tile);
    }
}
