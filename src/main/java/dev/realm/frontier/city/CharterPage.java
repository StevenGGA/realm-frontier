package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import dev.realm.frontier.Panel;
import dev.realm.frontier.city.TownBook.Town;
import dev.realm.frontier.city.Charter.Site;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** View state belongs to the open server menu. Only confirmed orders go into the town ledger. */
final class CharterPage {
    private static final String COAST="镇仓向东 42 格为最后一列陆地，船厂需要平地。向东 43 格起为与陆地齐平的海面，留 18 格深静水。";
    private static final List<String> AREAS=List.of("HOUSE","FOOD","SHOP","LIVING","RURAL","INDUSTRY","ACADEMY","CIVIC","DEFEND","BANK","PORT");
    private static final String[] TYPES={"农林与牧渔","食品与餐饮","手工制造","工业与动力","仓储与运输","港口与船坞","魔法与学宫","民居与公共设施","市政与行政","军备与防御","街道与景观"};
    private static final int PER_PAGE=16;

    private record View(int left,int top,String brush,int start,int step) {
        View move(int dx,int dz){return new View(clamp(left+dx),clamp(top+dz),brush,start,step);}
        View focus(int key){return new View(clamp(x(key)/5-2),clamp(z(key)/5-2),brush,start,step);}
        View tool(String id){return new View(left,top,id,-1,step);}
        View first(int key){return new View(left,top,brush,key,step);}
        boolean batch(){return brush.equals("WAY")||AREAS.contains(brush);}
        String name(){return switch(brush){case ""->"查看";case "ERASE"->"橡皮擦";default->Borough.names.get(brush);};}
        private static int clamp(int n){return Math.max(-15,Math.min(10,n));}
    }

    private CharterPage(){}
    static void link(Panel ui,Town t){
        ui.add(Items.FILLED_MAP,"领地规划 · 30×30","上北下南，每格 17×17。画路、划区、点选设施或导入王都蓝图。\n"+summary(t),
            p->map(p,t,new View(-2,-2,"",-1,5)));
    }
    private static String summary(Town t){
        var a=t.charter;
        return (a.running?(a.creative?"创造供料":"镇仓供料"):"未启用或已暂停")+" · 建筑满级 "+a.complete()+"/"+a.sites.size()+"\n"+a.note;
    }
    private static void page(ServerPlayer p,Town t,String title,BiConsumer<ServerPlayer,Panel> render){
        Panel.open(p,title,(u,ui)->{
            if(t.stride!=17||!City.local(u,t)){
                ui.info(Items.BARRIER,"无法查看领地","请回到所辖镇仓 64 格内。");
                City.back(ui);return;
            }
            render.accept(u,ui);
        });
    }
    private static String pos(int key){return "("+x(key)/5+", "+z(key)/5+")";}
    private static boolean free(Town t,int k){return valid(k)&&t.charter.at(k)==null&&!t.occupied(k)&&!t.districts.containsKey(k);}
    private static int count(Town t,String brush){
        return (int)t.charter.sites.values().stream().filter(s->s.brush.equals(brush)).count();
    }
    private static String size(String id){return Borough.span(id,true)+"×"+Borough.span(id,false)+" 格";}
    private static String spec(String id){
        return size(id)+" · 领地 "+Borough.unlock(id)+" 级起建\n由所选西北角向东、向南占地。";
    }
    private static String status(Site s){
        return (s.paused?"已暂停 · ":"")+(s.stage>=s.goal()&&!s.harbor()?"已完工":s.status);
    }
    private static String progress(Site s){
        return status(s)+"\n起点 "+pos(s.key)+" · "+s.w+"×"+s.d+" 格\n已完成 "+s.stage+"/"+s.goal()+" 期"
            +(s.paid?" · 已备料":"")+(s.cursor>0?"\n本期已推进 "+s.cursor+" 步":"");
    }
    private static Item symbol(String id){
        return switch(id){
            case "HOUSE","LIVING"->Items.OAK_DOOR;case "FOOD","RURAL"->Items.WHEAT;case "SHOP"->Items.CRAFTING_TABLE;
            case "WAY"->Items.STONE_BRICKS;case "BANK"->Items.WATER_BUCKET;case "PORT"->Items.OAK_BOAT;
            case "INDUSTRY","UNION"->Items.BLAST_FURNACE;case "DEFEND"->Items.SHIELD;
            case "CIVIC"->Items.BELL;case "ACADEMY"->Items.ENCHANTING_TABLE;
            default->switch(id.charAt(0)){
                case 'A'->Items.WHEAT;case 'B'->Items.BREAD;case 'C'->Items.CRAFTING_TABLE;case 'D'->Items.BLAST_FURNACE;
                case 'E'->Items.CHEST;case 'F'->Items.OAK_BOAT;case 'G'->Items.ENCHANTING_TABLE;case 'H'->Items.OAK_DOOR;
                case 'I'->Items.BELL;case 'J'->Items.SHIELD;default->Items.LANTERN;
            };
        };
    }
    private static void map(ServerPlayer p,Town t,View v){map(p,t,v,"");}
    private static void map(ServerPlayer p,Town t,View v,String notice){
        String caption=v.name()+" · "+pos(cell(v.left,v.top))+" 至 "+pos(cell(v.left+4,v.top+4));
        if(v.start>=0)caption=v.name()+" · 从 "+pos(v.start)+" 选终点";
        page(p,t,"领地规划 · "+(notice.isBlank()?caption:notice),(u,ui)->{
            ui.grid(5,25);
            boolean owner=t.owner.equals(u.getUUID());
            for(int j=0;j<5;j++)for(int i=0;i<5;i++)tile(ui,t,v,cell(v.left+i,v.top+j));
            if(!v.brush.isEmpty())ui.add(Items.SPYGLASS,"结束绘制",v.name()+" · 返回查看模式，未确认的选区不保留。",q->map(q,t,v.tool("")));
            if(v.start>=0)ui.add(Items.ARROW,"重选起点","起点 "+pos(v.start)+"，可以平移地图后再选终点。",q->map(q,t,v.first(-1)));
            if(owner) {
                ui.add(Items.COMPASS,"领主营造",summary(t)+"\n切换供料或暂停、恢复。",q->manage(q,t,v));
                ui.add(Items.MAP,"导入王都蓝图","仅在空白领地提交规划，不自动施工。\n"+COAST,q->capital(q,t,v));
                ui.add(Items.STONE_BRICKS,"直线画路","选择同一行或同一列的两端。原有建筑和镇仓会保留。",q->map(q,t,v.tool("WAY")));
                ui.add(Items.GRASS_BLOCK,"批量划区","先选用途，再点矩形两个对角。可跨页选取。",q->areas(q,t,v));
                ui.add(Items.BOOK,"设施图鉴","按类别选一座设施，再点西北角。",q->catalog(q,t,v));
            }
            ui.add(Items.WRITABLE_BOOK,"工单与缺料",summary(t)+"\n查看缺料、进度与地块位置。",q->orders(q,t,v,0,0));
            pan(ui,t,v,"北",0,-1);pan(ui,t,v,"南",0,1);pan(ui,t,v,"西",-1,0);pan(ui,t,v,"东",1,0);
            ui.add(Items.BARREL,"回到镇仓","图上原点 (0, 0)，向东为正 X，向南为正 Z。",q->map(q,t,v.focus(CENTRE)));
            ui.add(Items.FEATHER,"步长 · "+v.step+" 格","切换整页平移和单格微调。",q->map(q,t,new View(v.left,v.top,v.brush,v.start,6-v.step)));
            if(owner)ui.add(Items.SHEARS,"橡皮擦","选中地块后确认撤销整座未开工设施。",q->map(q,t,v.tool("ERASE")));
            City.back(ui);
        });
    }
    private static void pan(Panel ui,Town t,View v,String direction,int dx,int dz){
        View next=v.move(dx*v.step,dz*v.step);
        String label="向"+direction+"平移";
        if(next.equals(v))ui.info(Items.GRAY_DYE,label,"已到领地边界。");
        else ui.add(Items.ARROW,label,"移动到 "+pos(cell(next.left,next.top))+" 起的 5×5 视窗。保留选区起点。",p->map(p,t,next));
    }
    private static void tile(Panel ui,Town t,View v,int k){
        Site s=t.charter.at(k);
        int anchor=t.claim(k);
        var lot=t.plots.get(anchor);
        var zone=t.districts.get(k);
        String label=k==CENTRE?"镇仓":s!=null?s.name():lot!=null?Works.label(t,lot):zone!=null?"内城预留 · "+zone.title:"空地";
        Item icon=k==v.start?Items.GOLD_BLOCK:k==CENTRE?Items.BARREL:
            s!=null?(s.paused?Items.REDSTONE_TORCH:symbol(s.id)):lot!=null||zone!=null?Items.IRON_BARS:Items.LIME_STAINED_GLASS_PANE;
        String action=v.brush.isEmpty()?"查看选址与工单":v.brush.equals("ERASE")?"撤销未开工规划":
            v.name()+" · "+(!v.batch()?"选择西北角":v.start<0?"点选起点":"从 "+pos(v.start)+" 选到此处");
        ui.add(icon,pos(k)+" · "+label,action+"\n地块中心 "+t.origin(k).toShortString()+
            (s!=null?"\n"+progress(s):lot!=null?"\n"+(lot.pending()?"施工中":"已建成"):""),q->{
            if(v.brush.isEmpty()){
                if(s!=null)detail(q,t,v,s);
                else if(lot!=null)City.detail(q,t,anchor);
                else if(k==CENTRE)manage(q,t,v);
                else if(t.owner.equals(q.getUUID()))catalog(q,t,v);
                else orders(q,t,v,0,0);
            }else if(v.brush.equals("ERASE")){
                if(s==null)map(q,t,v,"请点选未开工的规划");else erase(q,t,v,s);
            }else if(v.batch()&&v.start<0)map(q,t,v.first(k));
            else if(v.brush.equals("WAY")&&x(v.start)!=x(k)&&z(v.start)!=z(k))map(q,t,v,"道路须同一行或同一列，请重选终点");
            else confirm(q,t,v,k);
        });
    }
    private static void back(Panel ui,Town t,View v){ui.add(Items.MAP,"返回地图","返回原视窗。",q->map(q,t,v));}
    private static void areas(ServerPlayer p,Town t,View v){
        page(p,t,"批量划区 · 选择用途",(u,ui)->{
            for(String brush:AREAS){
                String id=Charter.nextUse(t,brush,count(t,brush));
                ui.add(symbol(brush),Borough.names.get(brush),"下一座 · "+Borough.names.get(id)+"\n"+spec(id)
                    +"\n矩形内从西北向东逐行填充，放不下的边角留空。",q->map(q,t,v.tool(brush)));
            }
            back(ui,t,v);
        });
    }
    private static void catalog(ServerPlayer p,Town t,View v){
        page(p,t,"设施图鉴 · 选择类别",(u,ui)->{
            for(int i=0;i<TYPES.length;i++){
                String group=String.valueOf((char)('A'+i));
                ui.add(symbol(group),group+" · "+TYPES[i],"在地图上单独为设施选址。",q->category(q,t,v,group));
            }
            pick(ui,t,v,"UNION");back(ui,t,v);
        });
    }
    private static void category(ServerPlayer p,Town t,View v,String group){
        page(p,t,"设施图鉴 · "+TYPES[group.charAt(0)-'A'],(u,ui)->{
            for(String id:Borough.names.keySet())if(id.length()==3&&id.startsWith(group)&&Character.isDigit(id.charAt(1)))pick(ui,t,v,id);
            ui.add(Items.BOOK,"返回图鉴","选择其他类别。",q->catalog(q,t,v));back(ui,t,v);
        });
    }
    private static void pick(Panel ui,Town t,View v,String id){
        ui.add(symbol(id),(id.equals("UNION")?"":id+" · ")+Borough.names.get(id),spec(id),q->map(q,t,v.tool(id)));
    }
    private static void confirm(ServerPlayer p,Town t,View v,int end){
        int start=v.batch()?v.start:end;
        int west=Math.min(x(start),x(end))/5,east=Math.max(x(start),x(end))/5;
        int north=Math.min(z(start),z(end))/5,south=Math.max(z(start),z(end))/5;
        String id=Charter.nextUse(t,v.brush,count(t,v.brush));
        String range=v.batch()?pos(start)+" 至 "+pos(end)+"\n选区 "+(east-west+1)+"×"+(south-north+1)+" 格\n下一座 · "+Borough.names.get(id):"西北角 "+pos(end);
        page(p,t,"确认规划 · "+v.name(),(u,ui)->{
            ui.info(symbol(id),v.name(),range+"\n"+spec(id));
            ui.add(Items.LIME_DYE,"确认规划",v.batch()?"逐行填入可用空地，跳过镇仓、占地和不足的余地。":"提交一份选址工单。",
                City.act(t,true,q->{
                    int placed=0,area=0,n=count(t,v.brush);
                    String issue=null;
                    for(int j=north;j<=south;j++)for(int i=west;i<=east;i++){
                        int key=cell(i,j);
                        String next=Charter.nextUse(t,v.brush,n);
                        int w=Borough.span(next,true),d=Borough.span(next,false);
                        if(v.batch()&&(i+w-1>east||j+d-1>south||!free(t,key)))continue;
                        String why=Charter.paint(q,t,key,v.brush);
                        if(why==null){n++;placed++;area+=w*d;}
                        else if(issue==null)issue=why;
                    }
                    String msg=placed>0?"新增 "+placed+" 单 · 占地 "+area+" 格":issue!=null?issue:"空地不足，下一座需要 "+size(id);
                    City.say(q,msg);
                    map(q,t,v.batch()?v.first(-1):v.tool(""),msg);
                }));
            back(ui,t,v);
        });
    }
    private static void capital(ServerPlayer p,Town t,View v){
        page(p,t,"王都蓝图 · 核对东岸",(u,ui)->{
            ui.info(Items.OAK_BOAT,"先核对东岸",COAST);
            ui.add(Items.FILLED_MAP,"确认导入蓝图","提交全城选址和分区，保留真实地形。已有规划时拒绝导入。营造需另行启用。",
                City.act(t,true,q->{
                    String msg=!t.charter.sites.isEmpty()||!t.plots.isEmpty()||!t.districts.isEmpty()?
                        "领地已有规划，未导入":CapitalPlan.apply(q,t);
                    if(msg==null)msg="已导入王都蓝图";
                    City.say(q,msg);map(q,t,v.tool("").focus(CENTRE),msg);
                }));
            back(ui,t,v);
        });
    }
    private static void manage(ServerPlayer p,Town t,View v){
        page(p,t,"领主营造 · "+Works.levelName(t),(u,ui)->{
            var a=t.charter;
            ui.info(Items.BARREL,t.name+" · "+t.living()+" 人",summary(t)+"\n启用后由分区规划接管建造与迁入。领主需在线，镇仓和工地需加载。");
            if(t.owner.equals(u.getUUID())){
                if(a.running)ui.add(Items.REDSTONE_TORCH,"暂停营造","暂停分区调度，保留已提交工单与进度。",
                    City.act(t,true,q->{
                        a.running=false;a.attending.clear();
                        t.log(q.serverLevel().getGameTime(),"领主暂停分区营造");
                        map(q,t,v,"已暂停营造");
                    }));
                else if(!a.creative||u.isCreative()){
                    boolean creative=a.creative;
                    ui.add(Items.CLOCK,"恢复营造","按上次的"+(creative?"创造":"生存")+"供料方式启动。",City.act(t,true,q->enable(q,t,v,creative)));
                }
                ui.add(Items.CHEST,"生存镇仓供料","启动营造，消耗镇仓实物。开荒时站在镇仓 5 格内，先存入 1 张白床和 3 个面包。",City.act(t,true,q->enable(q,t,v,false)));
                if(u.isCreative())ui.add(Items.COMMAND_BLOCK,"创造自动供料","启动营造，自动向镇仓补充工程物资。开荒时站在镇仓 5 格内，给材料留出空位。",City.act(t,true,q->enable(q,t,v,true)));
            }else ui.info(Items.TRIPWIRE_HOOK,"仅领主可调度","受托人可以查阅地图和工单。");
            if(t.owner.equals(u.getUUID()))for(int stage=1;stage<=3;stage++){
                int cap=stage;String label=switch(cap){case 1->"一级 · 手摇作坊";case 2->"二级 · 集中动力";default->"三级 · 自动物流";};
                ui.add(cap==a.limit?Items.EMERALD:Items.BRICK,(cap==a.limit?"当前上限 · ":"上限 · ")+label,"只限制后续建设，不拆除已有建筑。双脊铁工场在二级开放完整装机。",City.act(t,true,q->{a.limit=cap;TownBook.get(q.server).setDirty();manage(q,t,v);}));
            }
            ui.add(Items.WRITABLE_BOOK,"工单与缺料",summary(t),q->orders(q,t,v,0,0));
            back(ui,t,v);
        });
    }
    private static void enable(ServerPlayer p,Town t,View v,boolean creative){
        String msg=Charter.open(p,t,creative);
        if(msg==null)msg=creative?"已启用创造自动供料":"已启用生存镇仓供料";
        City.say(p,msg);map(p,t,v,msg);
    }
    private static boolean lacks(Site s){
        return s.status.contains("缺")||s.status.contains("备料")||s.status.contains("不足")||s.status.contains("空位")
            ||s.status.contains("仓容")||s.status.contains("仓位")||s.status.contains("留位");
    }
    private static void orders(ServerPlayer p,Town t,View v,int mode,int index){
        page(p,t,"领地规划 · 工单与缺料",(u,ui)->{
            var rows=t.charter.sites.values().stream().filter(s->switch(mode){
                case 1->lacks(s);case 2->s.paused;case 3->s.stage<s.goal()||s.harbor()&&!HarborSteward.complete(t,s.key);default->true;
            }).toList();
            int last=Math.max(0,(rows.size()-1)/PER_PAGE),page=Math.min(index,last);
            String[] labels={"全部工单","缺料与仓位","已暂停","未完工"};
            ui.info(Items.BOOK,labels[mode]+" · "+rows.size()+" 单 · "+(page+1)+"/"+(last+1),summary(t)+"\n缺料以施工队最近一次上报为准。补料后等待复查。");
            for(int i=0;i<labels.length;i++){
                int filter=i;
                if(i!=mode)ui.add(Items.PAPER,labels[i],"切换工单筛选。",q->orders(q,t,v,filter,0));
            }
            if(page>0)ui.add(Items.ARROW,"上一页","查看前一组工单。",q->orders(q,t,v,mode,page-1));
            if(page<last)ui.add(Items.ARROW,"下一页","查看后一组工单。",q->orders(q,t,v,mode,page+1));
            back(ui,t,v);
            for(int i=page*PER_PAGE;i<Math.min(rows.size(),(page+1)*PER_PAGE);i++){
                Site s=rows.get(i);
                ui.add(lacks(s)?Items.RED_DYE:symbol(s.id),s.name()+" · "+pos(s.key),progress(s),q->detail(q,t,v,s));
            }
        });
    }
    private static void detail(ServerPlayer p,Town t,View v,Site s){
        page(p,t,"领地工单 · "+s.name(),(u,ui)->{
            if(t.charter.at(s.key)!=s){back(ui,t,v);return;}
            ui.info(symbol(s.id),s.name()+" · "+s.id,progress(s)+"\n西北角 "+s.base(t).toShortString()+"\n领地 "+Borough.unlock(s.id)+" 级起建。");
            var lot=t.plots.get(s.key);
            if(s.harbor()&&lot!=null)ui.info(Items.OAK_BOAT,"船坞与造船",HarborSteward.status(t,s.key));
            if(s.union())for(int key:s.chain()){
                var shop=t.plots.get(key);
                if(shop!=null)ui.add(Items.BLAST_FURNACE,Works.label(t,shop),pos(key)+"\n"+Works.bill(t,shop),q->City.detail(q,t,key));
            }
            if(lot!=null){
                var box=Works.depot(u.serverLevel(),t);
                String need=box!=null&&lot.pending()?"\n"+Works.shortage(box,Works.next(t,s.key)):"";
                ui.add(Items.CHEST,"地块用料与生产",Works.bill(t,lot)+need,q->City.detail(q,t,s.key));
            }
            if(t.owner.equals(u.getUUID())){
                boolean pause=!s.paused;
                ui.add(Items.CLOCK,pause?"暂停工单":"恢复工单","只改变这份工单的调度，保留已建部分。",City.act(t,true,q->{
                    if(t.charter.at(s.key)==s)s.paused=pause;
                }));
                if(erasable(t,s))ui.add(Items.SHEARS,"撤销选址","释放整处未开工的预留地。",q->erase(q,t,v,s));
            }
            ui.add(Items.COMPASS,"定位工地","返回地图，聚焦西北角。",q->map(q,t,v.tool("").focus(s.key)));
            ui.add(Items.WRITABLE_BOOK,"工单与缺料",summary(t),q->orders(q,t,v,0,0));
            back(ui,t,v);
        });
    }
    // The first work order on a union site can be inside the parcel rather than at its NW corner.
    private static boolean erasable(Town t,Site s){
        if(t.charter.at(s.key)!=s||s.locked())return false;
        for(int i=0;i<s.w;i++)for(int j=0;j<s.d;j++)if(t.occupied(s.inner(i,j)))return false;
        return true;
    }
    private static void erase(ServerPlayer p,Town t,View v,Site s){
        page(p,t,"橡皮擦 · "+s.name(),(u,ui)->{
            if(!erasable(t,s))
                ui.info(Items.BARRIER,"无法撤销","规划已变更、备料或开工。");
            else ui.add(Items.SHEARS,"确认撤销选址",s.name()+" · "+pos(s.key)+"\n释放整座设施的 "+s.w+"×"+s.d+" 格。",City.act(t,true,q->{
                String issue=erasable(t,s)?Charter.paint(q,t,s.key,"ERASE"):"规划已变更";
                map(q,t,v,issue==null?"已撤销 "+s.name():issue);
            }));
            back(ui,t,v);
        });
    }
}
