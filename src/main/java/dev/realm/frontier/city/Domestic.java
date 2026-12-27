package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.HarborManual;
import dev.realm.frontier.Panel;
import dev.realm.frontier.city.Charter.Site;
import dev.realm.frontier.city.TownBook.Plot;
import dev.realm.frontier.city.TownBook.Town;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** A view over one local settlement. No quest currency, extra ticks, progress flags or grants. */
public final class Domestic {
    private enum Step {
        WOOD(Items.OAK_LOG,"开荒与备料"), STORE(Items.BARREL,"立下镇仓"),
        PEOPLE(Items.WHITE_BED,"迎接开拓者"), FARM(Items.WHEAT,"麦田与烘焙"),
        TOWN(Items.OAK_DOOR,"二级 · 工商业镇"), IRON(Items.IRON_INGOT,"铁板与双脊铁工场"),
        CITY(Items.BRICKS,"三级 · 自治城"), UNION(Items.CHAIN,"联合厂与物流"),
        PORT(Items.OAK_BOAT,"岸厂与船坞"), CAPITAL(Items.BELL,"六级 · 大都会"),
        PALACE(Items.GOLD_BLOCK,"营造王宫");
        final Item icon;
        final String label;
        Step(Item icon,String label){this.icon=icon;this.label=label;}
    }

    private final ServerPlayer p;
    private final Town t;
    private final BarrelBlockEntity box;
    private final int logs,boards,barrels,rank,people;
    private final Site union,palace;
    private final int iron,port;
    private final boolean local;

    private Domestic(ServerPlayer player){
        p=player;
        logs=Works.stock(p.getInventory(),Items.OAK_LOG);
        boards=Works.stock(p.getInventory(),Items.OAK_PLANKS);
        barrels=p.getInventory().items.stream().filter(s->ItemStack.isSameItemSameComponents(s,new ItemStack(Items.BARREL)))
            .mapToInt(ItemStack::getCount).sum();
        // The guide follows the nearest owned settlement. Delegation never changes whose campaign is shown.
        t=TownBook.get(p.server).towns.values().stream().filter(a->a.owner.equals(p.getUUID()))
            .min(Comparator.comparingDouble(a->p.distanceToSqr(a.centre.getCenter()))).orElse(null);
        local=t!=null&&t.stride==17&&City.local(p,t);
        box=local?Works.depot(p.serverLevel(),t):null;
        rank=t==null?0:Works.level(t);
        people=t==null?0:t.living();
        union=site("UNION");palace=site("H10");
        iron=find(a->a.plant==Plant.IRONWORKS);
        port=find(a->a.zone==Zone.WHARF);
    }
    private Site site(String id){
        return t==null?null:t.charter.sites.values().stream().filter(s->id.equals(s.id))
            .max(Comparator.comparingInt(s->s.stage)).orElse(null);
    }
    private int find(Predicate<Plot> test){
        if(t==null)return -1;
        return t.plots.entrySet().stream().filter(e->!e.getValue().legacyPlant&&test.test(e.getValue()))
            .max(Comparator.comparingInt(e->e.getValue().stage)).map(Map.Entry::getKey).orElse(-1);
    }
    private int built(Zone z){
        if(t==null)return 0;
        return (int)t.plots.values().stream().filter(a->a.zone==z&&a.built&&!a.legacyPlant&&!a.assembling()).count();
    }
    private int plantCount(){
        if(union==null)return 0;
        int ready=0;int[] ids=union.chain();
        for(int i=0;i<ids.length;i++){
            var a=t.plots.get(ids[i]);
            if(a!=null&&a.plant==UnionWorks.kinds[i]&&a.built&&!a.legacyPlant&&a.stage==3&&!a.pending())ready++;
        }
        return ready;
    }
    private boolean unionBuilt(){return union!=null&&union.routed&&union.stage==union.goal()&&plantCount()==5;}
    private boolean portBuilt(){
        if(port<0)return false;
        var a=t.plots.get(port);
        return a.built&&a.stage>=1&&!a.detached&&a.dock!=null&&!Dock.pending(a)&&a.dock.lost.isEmpty();
    }
    private boolean done(Step s){
        return switch(s){
            case WOOD->t!=null||barrels>0||boards+logs*4>=13;
            case STORE->t!=null&&(!local||box!=null);
            case PEOPLE->people>0;
            case FARM->built(Zone.FIELD)>0&&find(a->a.zone==Zone.MILL&&a.plant==null&&a.built)>=0;
            case TOWN->rank>=2;
            // A mature five-shop campus already includes the iron chain. No second foundry is compulsory.
            case IRON->rank>=2&&(iron>=0&&t.plots.get(iron).stage==3&&t.plots.get(iron).built||unionBuilt());
            case CITY->rank>=3;
            case UNION->rank>=3&&unionBuilt();
            case PORT->portBuilt();
            case CAPITAL->rank>=6;
            case PALACE->palace!=null&&palace.stage==palace.goal();
        };
    }
    private String tip(Step s){
        return switch(s){
            case WOOD->"随身原木 "+logs+" · 木板 "+boards+" · 普通木桶 "+barrels+"。\n从零做工作台和木桶共需 13 块木板。砍 4 块普通原木，做成 16 板。已有桶可直接建镇。";
            case STORE->t==null?"把木桶留在主背包。站在主世界殖民地外的平地，面向镇仓位置，仓址在前方两格。":
                "镇仓 "+t.centre.toShortString()+"。\n"+(box!=null?"镇仓封印正常。":local?"原仓不见了，带木桶到城建原址恢复。":"回主世界镇仓 64 格内，确认建造权限。");
            case PEOPLE->"现有 "+people+" 位居民。镇仓放 1 张白床、3 个普通面包，站在 5 格内搭营床。留出相连的平地和两格净空。";
            case FARM->"建成口粮田和普通小作坊各一。成熟麦收进镇仓，3 小麦烘焙 1 面包。"+(box==null?"":"\n仓内小麦 "+stock(Items.WHEAT)+" · 面包 "+stock(Items.BREAD)+"。");
            case TOWN->"建成道路、住宅、麦田和加工建筑各一。\n"+counts();
            case IRON->"二级起，带一张 Create 铁板示范。D07 占相邻两格，施工三期。"+(iron<0?"":"\n双脊铁工场 "+t.plots.get(iron).stage+"/3 期。")+"\n已有完整联合厂也满足铁工建设。";
            case CITY->"建成至少两条道路、两座住宅，保留麦田、加工建筑，再完成一次扩建。\n"+counts();
            case UNION->"三级起，在设施图鉴选通用联合大厂。五座三级车间 "+plantCount()+"/5，完成联廊和线路登记。点开核对投产与收货。";
            case PORT->"二级起，岸厂落成并完成配套船坞。"+(port<0?"选临水平地，陆侧紧邻一条已建道路。":"\n"+HarborSteward.status(t,port));
            case CAPITAL->t==null?"六级需 20 人、20 个有效地块、4 座二级以上产业。":Works.progress(t);
            case PALACE->"六级后，在设施图鉴 H 类选 H10 王宫，预留 4×4 格。"+(palace==null?"":"\n王宫 "+palace.stage+"/3 期 · "+palace.status);
        };
    }
    private String counts(){
        return "道路 "+built(Zone.ROAD)+" · 住宅 "+built(Zone.HOME)+" · 麦田 "+built(Zone.FIELD)+" · 加工 "+built(Zone.MILL);
    }
    private int stock(Item item){return Works.stock(box,item);}
    public static void open(ServerPlayer p){
        Panel.open(p,"快速兼容 · 自由镇主线",(u,ui)->new Domestic(u).overview(ui));
    }
    private void overview(Panel ui){
        ui.add(Items.BELL,"原生内政 · MineColonies","本页仅管理独立自由镇。切换到市政厅与原生建筑工单。",NativeDistrict::open);
        Step next=null;int n=0;
        for(var s:Step.values())if(done(s))n++;else if(next==null)next=s;
        String town=t==null?"尚未立镇":t.name+" · "+Works.levelName(t)+" · "+people+" 人";
        if(t!=null&&box==null)ui.add(Items.COMPASS,"先回镇仓 · "+t.centre.toShortString(),
            (t.stride!=17?"旧镇须使用原城建。新式分区要求 17 格地块。":tip(Step.STORE))+"\n远处只显示登记记录。",q->Frontier.tab(q,1));
        Step focus=next==null?Step.UNION:next;
        ui.add(focus.icon,next==null?"巡查联合厂":"下一步 · "+focus.label,town+"\n"+tip(focus),q->chapter(q,focus));
        ui.info(Items.WRITABLE_BOOK,"领地现况 · "+n+"/"+Step.values().length,
            "按现有物资和建成记录核对，点刷新重查。可自选顺序，王都蓝图、跨国买卖与战争均为可选。建成后的实际产出在各章现场查。");
        for(var s:Step.values())ui.add(s.icon,(done(s)?"✓ ":"◇ ")+(s.ordinal()+1)+" · "+s.label,tip(s),q->chapter(q,s));
        ui.add(Items.ARROW,"返回启程","领主手册。",q->Frontier.tab(q,0));
    }
    private static void chapter(ServerPlayer p,Step step){
        Panel.open(p,"自由镇 · "+step.label,(u,ui)->new Domestic(u).render(ui,step));
    }
    private void render(Panel ui,Step s){
        ui.info(s.icon,(done(s)?"已达标 · ":"待达标 · ")+s.label,tip(s));
        if(s==Step.WOOD||s==Step.STORE)start(ui);
        else if(box==null)ui.info(Items.BARREL,"需要可用镇仓",tip(Step.STORE));
        else {
            switch(s){
                case PEOPLE->people(ui);
                case FARM->{lot(ui,"FOOD",Zone.FIELD);lot(ui,"SHOP",Zone.MILL);food(ui);}
                case TOWN->{lot(ui,"WAY",Zone.ROAD);lot(ui,"HOUSE",Zone.HOME);lot(ui,"FOOD",Zone.FIELD);lot(ui,"SHOP",Zone.MILL);}
                case IRON->iron(ui);
                case CITY->{lot(ui,"WAY",Zone.ROAD);lot(ui,"HOUSE",Zone.HOME);
                    ui.info(Items.BRICKS,"住宅扩建","点已建住宅的工单，查看增量材料并申请扩建。每期新增两张床。");}
                case UNION->industry(ui);
                case PORT->harbor(ui);
                case CAPITAL->{people(ui);lot(ui,"HOUSE",Zone.HOME);lot(ui,"SHOP",Zone.MILL);
                    ui.info(Items.BOOK,"哪些地块计入晋升","住宅用基础住宅，产业用加工棚、工厂、船厂。登记图鉴街坊可以增加床位，未列入内城工单的建筑不计晋升格数。");}
                case PALACE->plan(ui,"H10");
                default->{}
            }
            CharterPage.link(ui,t);
            ui.add(Items.PAPER,"本镇工单与生产","查看镇仓用料、缺口和亲自施工入口。",q->City.orders(q,t));
            if(!t.charter.running||t.charter.creative)ui.add(Items.CHEST,"启用生存镇仓供料",
                "委托居民按分区建造和迁入，关闭旧版自动规划与迁入。无营床且无人时，站在镇仓 5 格内，先备白床。消耗镇仓实物。",
                City.act(t,true,q->{String why=Charter.open(q,t,false);City.say(q,why==null?"已启用实物供料":why);}));
            else ui.info(Items.CHEST,"实物供料 · 已开启","领主在主世界在线，镇仓与工地需加载，营造工需成年、健康、吃饱且在班。\n"+t.charter.note);
        }
        ui.add(Items.BARREL,"前往城建","查看自由镇、内城下单、居民名册与治理。",q->Frontier.tab(q,1));
        ui.add(Items.ARROW,"返回自由镇主线","按现况刷新。",Domestic::open);
    }
    private void start(Panel ui){
        ui.info(Items.CRAFTING_TABLE,"工作台与木桶","4 块木板填满随身合成格，放下工作台。横排 3 块木板做 6 个木台阶。\n木桶配方\n板　阶　板\n板　空　板\n板　阶　板");
        ui.info(Items.GRASS_BLOCK,"先看地形","镇仓四周各留 42 格。地基要结实，上方两格清空。其他镇仓至少相隔 85 格。想发展船厂，先找靠深水的平原。");
        if(t!=null)return;
        var pos=p.blockPosition().relative(p.getDirection(),2);
        String issue=p.serverLevel()!=p.server.overworld()?"回主世界选址":Works.survey(p.serverLevel(),pos,0,2,p);
        if(!p.mayBuild()||p.isFakePlayer()||p.isSpectator())issue="需要生存或创造建造权限";
        if(issue!=null||barrels==0){
            ui.info(Items.COMPASS,"拟设镇仓 · "+pos.toShortString(),(issue==null?"地基初检通过。":issue)+(barrels==0?"\n主背包还缺 1 木桶。":""));
        }else ui.add(Items.BARREL,"消耗 1 木桶 · 在此建镇","原地确认。镇仓 "+pos.toShortString()+"，保留东侧搭营床。",q->{
            if(!q.blockPosition().relative(q.getDirection(),2).equals(pos)){
                City.say(q,"位置或朝向已变，请重新核对仓址。");return;
            }
            City.found(q,pos,null);
        });
    }
    private void people(Panel ui){
        var w=p.serverLevel();
        int beds=Residents.beds(w,t).size();
        ui.info(Items.WHITE_BED,"可用床 "+beds+" · 在城 "+people+"/"+LIMIT,
            "镇仓有白床 "+stock(Items.WHITE_BED)+"、面包 "+stock(Items.BREAD)+"。迁入每人消耗 3 面包，须有空床。另留日常口粮。未加载或损坏的床位不计。");
        if(!Works.campReady(w,t))ui.add(Items.WHITE_BED,"搭开拓营床 · 1 白床","镇仓向东留空，领主站在 5 格内确认。",
            City.act(t,true,q->City.say(q,Works.shelter(q,t))));
        ui.add(Items.BREAD,people==0?"迎接开拓者 · 3 面包":"接纳移民 · 3 面包",
            "分区营造开启后会按空床和存粮招人。手动迁入受间隔限制。",
            City.act(t,true,q->{String why=Residents.arrive(q.serverLevel(),t,null);City.say(q,why==null?t.notice:why);}));
        ui.add(Items.BELL,"城镇治理","安排移民和轮班策略。分区营造开启时接管自动建造与迁入。",q->City.government(q,t));
    }
    private void food(Panel ui){
        var field=find(a->a.zone==Zone.FIELD&&a.built);
        boolean ripe=field>=0&&Works.ripe(p.serverLevel(),t.spot(field),2);
        int farm=0,bake=0;
        for(var a:t.people.values()){
            farm+=a.experience.getOrDefault(Job.FARM,0);bake+=a.experience.getOrDefault(Job.BAKE,0);
        }
        ui.info(Items.BREAD,ripe?"麦子熟了":"从收麦到面包","站在工位中心 12 格内，点田地工单收麦，点加工棚工单烘焙。也可在居民名册安排耕作、制面包。\n"
            +"在册居民耕作经验 "+farm+" · 烘焙经验 "+bake+"。亲自值守不增加居民经验。");
    }
    private void lot(Panel ui,String id,Zone zone){
        int key=find(a->a.zone==zone&&a.plant==null);
        if(key>=0){
            Plot a=t.plots.get(key);
            String detail=Works.bill(t,a);
            if(a.pending())detail+="\n"+Works.shortage(box,Works.next(t,key));
            ui.add(Items.PAPER,zone.title+(a.pending()?" · 查工单":" · "+a.stage+" 级"),
                t.spot(key).toShortString()+"\n"+detail,q->City.detail(q,t,key));
        }else{
            var design=Architecture.plan(zone,t.region,0,1,0,BlockPos.ZERO);
            ui.info(Items.PAPER,zone.title+" · 首期备料",Works.bill(t,zone)+"\n"+Works.shortage(box,design)+"\n实际地基垫料另计。");
        }
        plan(ui,id);
    }
    /** The player picks a parcel by standing on it. Charter.paint revalidates every cell at submission. */
    private void plan(Panel ui,String id){
        int w=Borough.span(id,true),d=Borough.span(id,false);
        int k=parcel(p.getBlockX()-t.centre.getX(),p.getBlockZ()-t.centre.getZ(),17);
        Site s=site(id);String name=Borough.names.get(id);
        if(s!=null)ui.info(Items.FILLED_MAP,name+" · "+s.stage+"/"+s.goal()+" 期",
            "西北角 "+s.base(t).toShortString()+"\n"+(s.paused?"已暂停 · ":"")+s.status);
        String help=w+"×"+d+" 格 · 领地 "+Borough.unlock(id)+" 级起建。站上空地，向东、向南延伸。也可用领地规划自由选址。";
        if(!valid(k)||t.occupied(k)||t.charter.at(k)!=null||t.districts.containsKey(k)){
            ui.info(Items.MAP,"选址 · "+name,help+"\n脚下是镇仓或已占地。");return;
        }
        var corner=t.origin(k).offset(-8,0,-8);
        ui.add(Items.MAP,"脚下划地 · "+name,help+"\n西北角 "+corner.toShortString()+"。确认提交，开启营造后按实物工单施工。",
            City.act(t,true,q->{
                if(parcel(q.getBlockX()-t.centre.getX(),q.getBlockZ()-t.centre.getZ(),17)!=k){
                    City.say(q,"你已离开所选地块，请刷新。");return;
                }
                String issue=Charter.paint(q,t,k,id);
                City.say(q,issue==null?t.charter.note:issue);
            }));
    }
    private void tech(Panel ui){
        var w=p.serverLevel();
        StringJoiner unmet=new StringJoiner("、");
        if(!IndustrialTech.known(w,t,Plant.WASH))unmet.add("砂砾");
        if(!IndustrialTech.known(w,t,Plant.PACK))unmet.add("铁粒");
        if(!IndustrialTech.known(w,t,Plant.IRONWORKS))unmet.add("Create 铁板");
        ui.add(Items.WRITABLE_BOOK,"工业科技 · 示范登记",(unmet.length()==0?"三项已登记":"尚待登记 "+unmet)
            +"。背包或镇仓各备一件，点击登记，原物保留。铁工场只需铁板，联合厂需要三项。",q->IndustrialTech.open(q,t));
        ui.add(Items.AMETHYST_SHARD,"工坊 · 刻录晶核","铜锭与紫水晶碎片做空白晶体。先在悟道收录并选用正转术式，再到工坊刻录。建议 32 RPM。",q->Frontier.tab(q,4));
        ui.add(Items.IRON_PICKAXE,"工厂 · 建造与生产","选择厂型、勘察地基，查看各期工单和原料。",Factories::open);
    }
    private void iron(Panel ui){
        ui.info(Items.IRON_NUGGET,"第一张铁板从哪里来","先用铁锭拆出铁粒，点击示范登记。在工厂建一级金工联合厂，给进料桶放铁锭，按住曲柄冲压。也可用自行搭建的 Create 冲压机。");
        tech(ui);
        if(iron<0)ui.info(Items.STONE_BRICKS,"双脊铁工场 · 首期",PlantBuilding.bill(t,Plant.IRONWORKS,1));
        else {
            var a=t.plots.get(iron);
            String summary;
            if(a.assembling())summary=Works.bill(t,a)+"\n"+Works.shortage(box,Works.next(t,iron));
            else{
                var out=PlantLogistics.barrel(p.serverLevel(),t,PlantMachines.output(t,iron));
                summary=out==null?"请加载出口和工位":"成品桶铁板 "+Works.stock(out,Plant.item("create:iron_sheet"))+" · 主轴 "+PlantMachines.rpm(p.serverLevel(),t,iron)+" RPM";
            }
            ui.add(Items.IRON_INGOT,"双脊铁工场 · "+a.stage+"/3 期",summary+"\n厂址 "+t.spot(iron).toShortString()+"。竣工后装入正转晶核，给进料桶投圆石。",q->Factories.detail(q,t,iron));
        }
        plan(ui,"D07");
    }
    private void industry(Panel ui){
        ui.info(Items.CHAIN,"投产核对","镇仓备铁链接屋顶链轮，动力总厂装入正转晶核。刷石 → 磨砂 → 水洗 → 轧板 → 总厂仓库。\n"
            +"建设达标看五座三级车间、联廊和登记线路。运输和库存另查实物，离开加载范围会暂停。");
        if(union!=null){
            int[] ids=union.chain();
            if(union.terraces)ui.info(Items.SPYGLASS,"在南门看生产线 · 向北",
                "从左上黄台开始，顺着各层地面颜色跟货去仓库。\n黄 · 石源 → 绿 · 磨选 → 青 · 水洗\n红 · 压锭、轧板 → 紫 · 分仓\n各台北侧爬梯通往链轮检修廊。坐标指向主轴。");
            for(int j=0;j<ids.length;j++){
                int key=ids[j];Plant kind=UnionWorks.kinds[j];
                var lot=t.plots.get(key);
                if(lot==null||lot.plant!=kind){
                    ui.info(kind.icon(),kind.title+" · 待建",t.origin(key).toShortString()+"\n"+PlantBuilding.bill(t,kind,1));continue;
                }
                String note=(union.terraces?PlantMachines.at(t,key,0,1,0):t.spot(key)).toShortString()+"\n";
                if(lot.pending())note+=Works.bill(t,lot)+"\n"+Works.shortage(box,Works.next(t,key));
                else if(lot.stage<3)note+="下一期 "+PlantBuilding.bill(t,kind,lot.stage+1);
                else note+=metrics(key,kind);
                ui.add(kind.icon(),kind.title+" · "+lot.stage+"/3 级",note,q->Factories.detail(q,t,key));
            }
        }
        tech(ui);plan(ui,"UNION");
    }
    private String metrics(int key,Plant kind){
        var w=p.serverLevel();
        var in=PlantLogistics.barrel(w,t,PlantMachines.input(t,key));
        var out=PlantLogistics.barrel(w,t,PlantMachines.output(t,key));
        if(in==null||out==null)return "等待区块加载，或检查进出料桶。";
        String note="转速 "+PlantMachines.rpm(w,t,key)+" RPM\n蛙港累计收 "+in.getPersistentData().getInt("FrogReceived")
            +" · 发 "+out.getPersistentData().getInt("FrogSent");
        if(UnionFlow.tiered(t,key)){
            if(kind==Plant.MILL)note+="\n石磨带 "+MillShop.conveyed(in)+" · 双轮出料 "+MillShop.crushed(in);
            if(kind==Plant.WASH)note+="\n累计洗出铁粒 "+in.getPersistentData().getInt("WashedIron");
            if(kind==Plant.PACK)note+="\n铁锭带发 "+PressShop.fed(in)+" · 到 "+PressShop.conveyed(in);
        }
        if(kind==Plant.PACK)note+="\n累计轧板 "+PressShop.sheets(in);
        if(kind==Plant.POWER)note+="\n可访问仓库铁板 "+CentralStores.stock(w,t,key,Plant.item("create:iron_sheet"));
        return note;
    }
    private void harbor(Panel ui){
        ui.info(Items.OAK_BOAT,"码头朝路，船坞朝水","把道路铺到临水地块的陆侧。岸外留连续静水与上方净空。先建岸厂和栈桥，再扩建蒸汽、远洋船厂。船坞完工后可查首船。");
        if(port>=0)ui.add(Items.BARREL,"岸厂工单与船坞",t.spot(port).toShortString()+"\n"+HarborSteward.status(t,port),q->City.detail(q,t,port));
        else ui.info(Items.PAPER,"首期岸厂用料",Works.bill(t,Zone.WHARF));
        plan(ui,"PORT");HarborManual.link(ui);
    }
}
