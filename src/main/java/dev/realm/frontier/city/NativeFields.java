package dev.realm.frontier.city;

import static dev.realm.frontier.city.NativeFieldsData.*;
import static net.minecraft.commands.Commands.literal;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.Action;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

/** Server-owned survey. Menu and commands both re-resolve the actual owner at the player's feet. */
@EventBusSubscriber(modid=Frontier.ID)
public final class NativeFields {
    private NativeFields(){}
    private record Session(Owner owner,IColony colony,NativeFieldsData data,Book book,int revision) {
        void change(){book.revision++;data.setDirty();}
        Plot plot(){return book.active();}
    }
    private static IColony colony(ServerPlayer p){
        var c=NativeStaff.authorized(p,p.blockPosition());
        if(c==null||c.getServerBuildingManager().getTownHall()==null)return null;
        var rights=c.getPermissions();
        return rights.hasPermission(p,Action.PLACE_BLOCKS)&&rights.hasPermission(p,Action.BREAK_BLOCKS)
            &&rights.hasPermission(p,Action.PLACE_HUTS)?c:null;
    }
    private static Owner identity(ServerPlayer p,IColony c){
        return new Owner(p.getUUID(),c.getID(),c.getServerBuildingManager().getTownHall().getPosition().immutable());
    }
    private static Session current(ServerPlayer p){
        var c=colony(p);
        if(c==null)return null;
        var owner=identity(p,c);
        var data=NativeFieldsData.get(p.server);
        var book=data.books.computeIfAbsent(owner,k->new Book());
        return new Session(owner,c,data,book,book.revision);
    }
    private static void say(ServerPlayer p,String text){p.sendSystemMessage(Component.literal(text));}
    private static final String OWNER="请殖民地领主站在主世界自己的原生领地内，确认市政厅和管理、营造权限。";
    private static boolean same(Session a,Session b){
        return a!=null&&b!=null&&a.colony==b.colony&&a.owner.equals(b.owner)&&a.book==b.book&&a.revision==b.revision;
    }
    private static Consumer<ServerPlayer> guarded(Session shown,BiConsumer<ServerPlayer,Session> action){
        return p->{
            var live=current(p);
            if(!same(shown,live)){say(p,"领地或选区已变，请重新核对。");open(p);return;}
            try{action.accept(p,live);}
            catch(IllegalArgumentException ex){say(p,ex.getMessage());}
        };
    }

    public static void open(ServerPlayer p){Panel.open(p,"原生圈地 · 方块选区",NativeFields::page);}

    @SubscribeEvent public static void commands(RegisterCommandsEvent event){
        var root=literal("realmfields").executes(ctx->{open(ctx.getSource().getPlayerOrException());return 1;});
        for(String key:List.of("a","b","show","farm","wood","pen"))
            root.then(literal(key).executes(ctx->command(ctx.getSource().getPlayerOrException(),key)));
        event.getDispatcher().register(root);
    }
    private static int command(ServerPlayer p,String key){
        var s=current(p);
        if(s==null){say(p,OWNER);return 0;}
        try{
            switch(key){
                case "a" -> corner(p,s,false);
                case "b" -> corner(p,s,true);
                case "show" -> preview(p,s);
                default -> newPlot(p,s,Use.valueOf(key.toUpperCase(Locale.ROOT)));
            }
            return 1;
        }catch(IllegalArgumentException ex){say(p,ex.getMessage());return 0;}
    }
    private static void newPlot(ServerPlayer p,Session s,Use use){
        var book=s.book;
        if(book.first!=null)throw new IllegalArgumentException("请先落第二角，或在面板撤回第一角。");
        if(s.plot().parts.isEmpty())book.plots.set(book.index,new Plot(use));
        else {
            if(book.plots.size()>=PLOTS)throw new IllegalArgumentException("本领地已满 "+PLOTS+" 块，请先整理旧记录。");
            book.index=book.plots.size();book.plots.add(new Plot(use));
        }
        s.change();effects.remove(p);say(p,"已选"+use.title+" · 站到第一角，点记 A 或输入 /realmfields a"
            +(use==Use.WOOD?"\n"+NativeFieldsBinding.WOOD_NOTICE:""));
    }
    private static void turn(ServerPlayer p,Session s,int amount){
        if(s.book.first!=null)throw new IllegalArgumentException("请先完成或撤回第一角");
        s.book.index=Math.floorMod(s.book.index+amount,s.book.plots.size());
        s.change();effects.remove(p);
    }
    private static void corner(ServerPlayer p,Session s,boolean second){
        if(s.plot().issued())throw new IllegalArgumentException("已提交施工，选区锁定。请新建地块。");
        if(!p.onGround()||p.isPassenger()||p.isSleeping())throw new IllegalArgumentException("请步行站稳后再记角");
        // Farmland is 15/16 high. Its usable crop layer is the block above.
        var at=BlockPos.containing(p.getX(),p.getY()+.125,p.getZ());
        NativeFieldsWork.requireLand(p,s.colony,at);
        if(!second){
            s.book.first=at;
            say(p,"A · "+at.toShortString()+"。走到对角，点记 B 或输入 /realmfields b");
        }else{
            if(s.book.first==null)throw new IllegalArgumentException("请先记第一角 A");
            Rect r=Rect.between(s.book.first,at);
            s.book.check(r);
            NativeFieldsWork.check(p,s.colony,r);
            s.plot().parts.add(r);s.book.first=null;
            say(p,s.plot().use.title+" · 已保存第 "+s.plot().parts.size()+" 段 "+r.label()+"。尚未提交施工或更改小屋。");
        }
        s.change();preview(p,s);
    }
    private static void page(ServerPlayer p,Panel ui){
        Session s=current(p);
        if(s==null){ui.info(Items.BARRIER,"圈地暂不可用",OWNER);return;}
        Book book=s.book;Plot plot=s.plot();
        String head=plot.use.title+" "+(book.index+1)+"/"+book.plots.size()+" · "+plot.size()+" 格";
        String status=NativeFieldsWork.status(p,s.colony,plot);
        ui.info(Items.MAP,head,"已保存 "+plot.parts.size()+" 段 · "+status+
            "\n先选用途，再站在两个对角记 A、B。每次 B 保存一段。追加时从相邻下一格起选。"+
            "\n同高接边，最多 "+PARTS+" 段，总跨度 "+SPAN+"×"+SPAN+"。选区、营造和职业分开核验。");
        ui.add(Items.WHEAT,"新建农场","每段配一张原生田牌，右键放种子。已有记录保留。",guarded(s,(q,t)->newPlot(q,t,Use.FARM)));
        ui.add(Items.OAK_SAPLING,"新建树场","每座原生伐木工小屋限一个工作框，异形地分段匹配。\n"+NativeFieldsBinding.WOOD_NOTICE
            +"\n与原生建筑至少隔一格。确认时检查现有边木，之后不会持续拦截采伐。",guarded(s,(q,t)->newPlot(q,t,Use.WOOD)));
        ui.add(Items.LEAD,"新建牧场","可委托建外栏。查看与原生牧畜小屋的实际范围重合程度。",guarded(s,(q,t)->newPlot(q,t,Use.PEN)));
        if(book.plots.size()>1){
            ui.add(Items.ARROW,"上一块","翻阅保存的圈地。",guarded(s,(q,t)->turn(q,t,-1)));
            ui.add(Items.ARROW,"下一块","翻阅保存的圈地。",guarded(s,(q,t)->turn(q,t,1)));
        }
        if(!plot.issued()){
            ui.add(Items.YELLOW_WOOL,book.first==null?"脚下记 A":"重记 A · "+book.first.toShortString(),
                "也可输入 /realmfields a。保留已存的各段。",guarded(s,(q,t)->corner(q,t,false)));
            if(book.first!=null){
                ui.add(Items.LIME_WOOL,"脚下记 B · 保存本段","A 在 "+book.first.toShortString()+"。也可输入 /realmfields b。",guarded(s,(q,t)->corner(q,t,true)));
                ui.add(Items.LEVER,"撤回第一角","保留已保存的边界。",guarded(s,(q,t)->{t.book.first=null;t.change();effects.remove(q);}));
            }else if(!plot.parts.isEmpty())ui.add(Items.SHEARS,"撤回末段","只移除圈地记录，已设的原生职业范围仍保留。",
                guarded(s,(q,t)->{t.plot().parts.removeLast();t.change();effects.remove(q);}));
        }
        if(book.first!=null||!plot.parts.isEmpty())ui.add(Items.SPYGLASS,"现场查看角标","金色为 A，青色为各段角点，绿色为外沿。仅自己可见，约 12 秒。",guarded(s,NativeFields::preview));
        if(!plot.parts.isEmpty()){
            for(int i=0;i<plot.parts.size();i++){
                int index=i;
                var r=plot.parts.get(i);
                var view=NativeFieldsBinding.inspect(p,s.colony,plot.use,r);
                ui.add(Items.COMPASS,"第 "+(i+1)+" 段 · "+view.status().lines().findFirst().orElse("核对职业"),
                    r.label()+"\n"+view.status()+"\n点击核对原生小屋。",guarded(s,(q,t)->bindings(q,t,index,0)));
            }
            if(!plot.issued()&&book.first==null){
                try{
                    var plan=NativeFieldsWork.drawing(plot);
                    String bill=NativeFieldsWork.bill(plot,plan);
                    ui.add(Items.OAK_FENCE,"查看材料并派工",bill+"\n请离开桩位后确认。",guarded(s,(q,t)->confirm(q,t,"原生建筑工 · 确认",
                        bill+"\n只建外沿，不清地，不启动职业。请在原生建筑工小屋供料。下单后锁定形状。",
                        (actor,live)->{String feedback=NativeFieldsWork.submit(actor,live.colony,live.plot());live.change();say(actor,feedback);})));
                }catch(IllegalArgumentException ex){ui.info(Items.BARRIER,"无法围栏",ex.getMessage());}
            }
            if(plot.issued()&&!NativeBuild.pending(s.colony,plot.order,plot.path))
                ui.add(Items.PAPER,"解除已结束工单记录",status+"\n供撤单后重新整理边界。不会拆除现场。",
                    guarded(s,(q,t)->confirm(q,t,"解除回执","保留选区及现场。不会撤销原生职业范围。再次施工要求所有桩位为空。",
                        (actor,live)->{
                            var a=live.plot();
                            if(live.colony.getWorkManager().getWorkOrder(a.order)!=null)throw new IllegalArgumentException("工单仍在队列，请先核对市政厅");
                            a.order=-1;a.path="";live.change();
                        })));
        }else if(book.plots.size()>1&&book.first==null)
            ui.add(Items.BUCKET,"移除空记录","只可移除空选区。",guarded(s,(q,t)->{
                t.book.plots.remove(t.book.index);t.book.index=Math.max(0,t.book.index-1);t.change();effects.remove(q);
            }));
        ui.add(Items.CLOCK,"刷新工单与职业",status,NativeFields::open);
        ui.add(Items.ARROW,"返回原生内政","查看原生市政厅和领地。",NativeDistrict::open);
    }
    private static void bindings(ServerPlayer p,Session shown,int index,int page){
        Panel.open(p,"核对职业 · 第 "+(index+1)+" 段",(q,ui)->{
            Session s=current(q);
            ui.add(Items.ARROW,"返回圈地","重查所有地段。",NativeFields::open);
            if(!same(shown,s))return;
            var r=s.plot().parts.get(index);
            var view=NativeFieldsBinding.inspect(q,s.colony,s.plot().use,r);
            ui.info(Items.MAP,r.label(),view.status()+"\n原生配置生效不等于已经开工，仍需雇员、工具与原料。");
            int from=page*12;
            if(page>0)ui.add(Items.ARROW,"上一页","更多小屋。",guarded(s,(u,t)->bindings(u,t,index,page-1)));
            if(from+12<view.choices().size())ui.add(Items.ARROW,"下一页","更多小屋。",guarded(s,(u,t)->bindings(u,t,index,page+1)));
            for(int i=from;i<Math.min(from+12,view.choices().size());i++){
                var option=view.choices().get(i);
                ui.add(Items.WRITABLE_BOOK,option.label(),option.detail(),guarded(s,(u,t)->confirm(u,t,"确认原生职业范围",
                    option.label()+"\n"+r.label()+"\n"+option.detail(),(actor,live)->{
                        var msg=NativeFieldsBinding.apply(actor,live.colony,live.plot().use,r,option);
                        live.change();say(actor,msg);
                    })));
            }
        });
    }
    private static void confirm(ServerPlayer p,Session shown,String title,String details,BiConsumer<ServerPlayer,Session> yes){
        Panel.open(p,title,(q,ui)->{
            ui.add(Items.ARROW,"返回，不更改",details,NativeFields::open);
            if(same(shown,current(q)))ui.add(Items.LIME_WOOL,"确认 · "+title,details,guarded(shown,(actor,live)->{
                yes.accept(actor,live);open(actor);
            }));
        });
    }

    private static final DustParticleOptions FIRST=new DustParticleOptions(new Vector3f(1f,.7f,.1f),1.8f);
    private static final DustParticleOptions CORNER=new DustParticleOptions(new Vector3f(.05f,.78f,1f),1.5f);
    private static final DustParticleOptions EDGE=new DustParticleOptions(new Vector3f(.3f,1f,.35f),1.1f);
    private record Preview(Owner owner,int until,BlockPos first,List<BlockPos> corners,List<BlockPos> edge){}
    private static final Map<ServerPlayer,Preview> effects=new WeakHashMap<>();
    private static void preview(ServerPlayer p,Session s){
        if(s.book.first==null&&s.plot().parts.isEmpty())throw new IllegalArgumentException("请先选择一个角");
        Set<BlockPos> tips=new LinkedHashSet<>();
        for(var r:s.plot().parts){
            tips.add(r.lo());tips.add(r.hi());
            tips.add(new BlockPos(r.x(),r.y(),r.south()));tips.add(new BlockPos(r.east(),r.y(),r.z()));
        }
        var cells=s.plot().cells();
        var edge=cells.stream().filter(a->NativeFieldsWork.exposed(cells,a)).toList();
        var effect=new Preview(s.owner,p.tickCount+240,s.book.first,List.copyOf(tips),edge);
        effects.put(p,effect);p.closeContainer();paint(p,effect);
    }
    private static void dot(ServerPlayer p,BlockPos at,DustParticleOptions colour,double h){
        if(p.serverLevel().hasChunkAt(at)&&p.distanceToSqr(at.getCenter())<128*128)
            p.serverLevel().sendParticles(p,colour,true,at.getX()+.5,at.getY()+h,at.getZ()+.5,1,0,0,0,0);
    }
    private static void paint(ServerPlayer p,Preview v){
        if(v.first!=null)for(int i=0;i<5;i++)dot(p,v.first,FIRST,.3+.55*i);
        int frame=p.tickCount/10;
        for(int i=0;i<Math.min(24,v.corners.size());i++){
            var a=v.corners.get((i+frame*24)%v.corners.size());
            dot(p,a,CORNER,.35);dot(p,a,CORNER,1.4);
        }
        int count=v.edge.size();
        for(int i=0;i<Math.min(64,count);i++)dot(p,v.edge.get((i*count/Math.min(64,count)+frame)%count),EDGE,.18);
    }
    @SubscribeEvent public static void tick(PlayerTickEvent.Post event){
        if(!(event.getEntity() instanceof ServerPlayer p)||p.tickCount%10!=0)return;
        var effect=effects.get(p);
        if(effect==null)return;
        var c=colony(p);
        if(p.tickCount>=effect.until||c==null||!identity(p,c).equals(effect.owner))effects.remove(p);
        else paint(p,effect);
    }
}
