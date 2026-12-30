package mcc.live;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import static mcc.live.CivicWork.*;
import static mcc.live.Province.*;

/** The I-menu is a client for a server-owned colony. Never infer completion from a button press. */
public final class DominionScreen extends Screen {
    static final int W=552,H=338,DARK=0xff101427,TOP=0xff202943,LINE=0xff3d4965,GOLD=0xfff2cc8b,
        INK=0xff17203a,BRASS=0xffaa8558,PAPER=0xfff2ede4,MUTED=0xffa3b3d1,MINT=0xff83e7ce,
        AMBER=0xffffb583,ACTIVE=0xff344160;
    private static final String[] TABS={"总览","科技","奇观","工单"};
    private static final String[] SYMBOLS={"minecraft:bell","minecraft:book","minecraft:beacon","minecraft:chest"};
    private final Screen parent;
    private int x,y,mx,my,ticks,tab,land,site,node,order,noteTicks,confirmTicks,spot,buildWait;
    private float scale;
    private String note="",confirm="",hover="";
    private ItemStack tooltip=ItemStack.EMPTY;
    private CompoundTag state=new CompoundTag();
    private boolean loaded;
    private record Hit(int a,int b,int w,int h,Runnable action){
        boolean contains(double x,double y){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    }
    private final List<Hit> clicks=new ArrayList<>();
    private GuiGraphics g;

    public DominionScreen(Screen parent){
        super(Component.literal("领地志"));
        this.parent=parent;
    }
    protected void init(){reload();}
    private void reload(){
        if(minecraft.getConnection()!=null)minecraft.getConnection().sendCommand("mcc realm view");
    }
    private static String notice(String s){
        if(s.startsWith("地基超出世界底部"))return s.replace("请抬高入口","请另选更高的平地");
        if(s.startsWith("超出世界顶端"))return s.replace("请降低入口","请另选更低的平地");
        return s;
    }
    public void update(CompoundTag tag){
        String reply=notice(tag.getString("message"));
        String old=state.getString("key");
        state=tag;loaded=true;
        if(!old.equals(tag.getString("key"))){
            if(real()>=0&&real()<nationCount())land=real();
            node=site=tab=order=spot=buildWait=0;confirm="";
        }
        if(!reply.isEmpty()){note=reply;noteTicks=85;buildWait=Math.min(buildWait,8);}
    }
    public void tick(){
        if(++ticks%40==0)reload();
        if(noteTicks>0)noteTicks--;
        if(buildWait>0)buildWait--;
        if(confirmTicks>0&&--confirmTicks==0)confirm="";
        if(minecraft.player==null||!minecraft.player.isAlive())minecraft.setScreen(null);
    }
    public boolean isPauseScreen(){return false;}
    public void onClose(){
        if(parent instanceof CodexScreen screen&&Keys.last!=null)screen.update(Keys.last.copy());
        minecraft.setScreen(parent);
    }
    private int real(){return state.getInt("civ")-1;}
    private boolean owned(){return real()==land;}
    private String control(){
        if(!loaded)return "正在读取领地";
        if(!state.contains("key"))return "先在主世界用市政厅建立殖民地";
        if(!state.getBoolean("owner"))return "仅领主可以下令";
        if(!state.getBoolean("inside"))return "回到领地内再操作";
        return "";
    }
    private void request(String command,int n){
        if(!control().isEmpty())return;
        if(minecraft.getConnection()!=null){
            minecraft.getConnection().sendCommand("mcc realm "+command+" "+state.getString("key")+" "+n);
            confirm="";noteTicks=0;
        }
    }
    private void change(int i){
        tab=i;spot=0;confirm="";noteTicks=0;
        if(i==3)selectSite(Math.min(1,site));
    }
    private void selectSite(int i){
        site=i;spot=0;
        var list=charter(land).orders();
        order=station(i).getInt("order");
        if(order<0||order>=list.size()||list.get(order).site()!=i)
            for(int k=0;k<list.size();k++)if(list.get(k).site()==i){order=k;break;}
        confirm="";noteTicks=0;
    }
    private CompoundTag station(int n){return owned()?state.getCompound("s"+n):new CompoundTag();}
    private void text(int a,int b,String s,int color){g.drawString(font,s,a,b,color,false);}
    private void center(int a,int b,String s,int color){text(a-font.width(s)/2,b,s,color);}
    private void fit(int a,int b,int width,String s,int color){
        boolean cut=font.width(s)>width;
        text(a,b,cut?font.plainSubstrByWidth(s,width-10)+"…":s,color);
        if(cut&&over(a,b-2,width,14))hover=s;
    }
    private void rect(int a,int b,int w,int h,int fill,int edge){
        g.fill(a,b,a+w,b+h,edge);g.fill(a+1,b+1,a+w-1,b+h-1,fill);
    }
    private boolean over(int a,int b,int w,int h){return mx>=a&&my>=b&&mx<a+w&&my<b+h;}
    private void hit(int a,int b,int w,int h,Runnable action){clicks.add(new Hit(a,b,w,h,action));}
    private void icon(ItemStack s,int a,int b){
        if(!s.isEmpty()){
            g.renderItem(s,a,b);
            if(over(a,b,16,16))tooltip=s;
        }
    }
    private void button(int a,int b,int w,String caption,boolean primary,Runnable action){
        boolean hot=over(a,b,w,21);
        rect(a,b,w,21,primary?(hot?0xffffdfa2:GOLD):hot?ACTIVE:TOP,primary?BRASS:hot?GOLD:LINE);
        center(a+w/2,b+6,caption,primary?DARK:PAPER);hit(a,b,w,21,action);
    }
    private void action(int b,String title,String cmd,int n,String why,boolean two){
        String problem=control().isEmpty()?why:control();
        if(!problem.isEmpty()){
            fit(161,b+6,369,problem,AMBER);return;
        }
        String choice=cmd+"_"+n;
        boolean again=two&&confirm.equals(choice);
        button(413,b,120,again?"再次点击确认":title,true,()->{
            if(two&&!choice.equals(confirm)){confirm=choice;confirmTicks=90;noteTicks=0;}
            else request(cmd,n);
        });
        if(again)fit(161,b+6,244,cmd.equals("found")?"文明固定，消耗背包材料":"确认后由领主执行",AMBER);
    }
    public boolean mouseClicked(double px,double py,int b){
        if(b!=0||scale<=0)return false;
        for(int i=clicks.size()-1;i>=0;i--){
            Hit hit=clicks.get(i);
            if(!hit.contains((px-x)/scale,(py-y)/scale))continue;
            clicks.clear();
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK,1f));
            hit.action().run();
            return true;
        }
        return false;
    }
    private static String stage(int n){
        return n>=250?"帝都":n>=150?"都会":n>=75?"王城":n>=50?"大城市":n>=25?"城市":n>=10?"城镇":n>=4?"村落":"开拓";
    }
    public void render(GuiGraphics gui,int px,int py,float dt){
        g=gui;clicks.clear();tooltip=ItemStack.EMPTY;hover="";
        // Keep glyphs on whole screen pixels when enlarging the journal.
        scale=Math.min(width/(W+8f),height/(H+8f));
        double pixels=minecraft.getWindow().getGuiScale();
        if(scale>=1f)scale=(float)Math.min(2,Math.floor(scale*pixels)/pixels);
        x=(int)((width-W*scale)/2);y=(int)((height-H*scale)/2);
        mx=(int)((px-x)/scale);my=(int)((py-y)/scale);
        g.fill(0,0,width,height,0x77050710);
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);
        rect(0,0,W,H,DARK,BRASS);g.fill(2,2,W-2,32,TOP);g.fill(2,32,W-2,33,LINE);
        icon(CivicWork.icon("minecraft:golden_helmet"),12,9);text(33,12,"领地志",GOLD);
        for(int j=0;j<4;j++){
            int a=103+j*99,i=j;
            if((tab>=4?2:tab)==j||over(a,2,92,30))g.fill(a,3,a+92,32,ACTIVE);
            if((tab>=4?2:tab)==j)g.fill(a,30,a+92,32,GOLD);
            icon(CivicWork.icon(SYMBOLS[j]),a+21,9);text(a+44,12,TABS[j],j==(tab>=4?2:tab)?GOLD:PAPER);
            hit(a,2,92,30,()->change(i));
        }
        button(518,6,24,"×",false,this::onClose);
        if(tab<2)chooseCountry();else chooseSite();
        var c=charter(land);
        switch(tab){
            case 0 -> overview(c);
            case 1 -> tree(c);
            case 2 -> wonders(c);
            case 3 -> orders(c);
            case 4 -> construct(c);
            case 5 -> workshop(c);
        }
        g.fill(10,300,542,301,LINE);
        button(11,307,86,"‹ 返回角色志",false,this::onClose);
        String line=noteTicks>0?note:!loaded?"正在连接领地…":!state.contains("key")?"七国图鉴   /   尚未建城 · 建立殖民地后可立国":
            state.getString("title")+"   ·   "+stage(state.getInt("peak"))+"   ·   "+state.getInt("population")+" 人   /   "+
            (state.getBoolean("owner")?"领主":"成员")+"   "+(state.getBoolean("inside")?"":"  领地外");
        fit(109,313,348,line,noteTicks>0?GOLD:MUTED);
        button(466,307,74,"刷新",false,this::reload);
        g.pose().popPose();
        if(!tooltip.isEmpty())g.renderTooltip(font,tooltip,px,py);
        else if(!hover.isEmpty())g.renderTooltip(font,Component.literal(hover),px,py);
    }
    private void chooseCountry(){
        text(14,46,"文明图鉴",MUTED);
        for(int k=0;k<nationCount();k++){
            int a=62+k*33,n=k;
            var c=charter(k);
            boolean hot=over(12,a,132,30);
            rect(12,a,132,30,k==land?ACTIVE:hot?TOP:INK,k==land?GOLD:LINE);
            icon(CivicWork.icon(c.emblem()),19,a+7);fit(41,a+10,97,c.name(),k==land?GOLD:PAPER);
            if(real()==k)g.fill(12,a+1,15,a+29,MINT);
            hit(12,a,132,30,()->{land=n;node=site=order=0;confirm="";noteTicks=0;});
        }
    }
    private void chooseSite(){
        fit(13,48,130,charter(land).name(),GOLD);
        for(int k=0;k<3;k++){
            int a=70+k*60,n=k;
            var b=charter(land).sites().get(k);
            rect(12,a,132,54,k==site?ACTIVE:over(12,a,132,54)?TOP:INK,k==site?GOLD:LINE);
            icon(CivicWork.icon(b.icon()),19,a+7);text(41,a+11,b.name(),k==site?GOLD:PAPER);
            String anchor=tab==4?projectLabel(k):!owned()?"预览":k==2?(state.contains("survey2")?"已选址":gate(state,k).isEmpty()?"可选址 · 荣誉地标":"150 人开放规划"):
                state.contains("s"+k)?"已接入 · "+state.getInt("made"+k)+" 批":gate(state,k).isEmpty()?"待接入":"尚未开放";
            fit(20,a+33,116,anchor,(tab==4?owned()&&state.getInt("auto")==k+1:station(k).getBoolean("delivered"))?MINT:MUTED);
            hit(12,a,132,54,()->{if(n==2&&tab==3)tab=2;selectSite(n);});
        }
        boolean layout=!WorkshopGuide.read(WonderPlan.of(land,site)).isEmpty();
        if(layout&&tab!=5)button(12,247,132,"设备与预留区  ›",false,()->change(5));
        button(12,layout&&tab!=5?273:256,132,tab==2?"蓝图与施工  ›":"‹ 返回奇观",tab==2,()->change(tab==2?4:2));
    }
    private void overview(Charter c){
        text(161,47,c.name(),GOLD);
        fit(161,66,370,c.focus(),PAPER);
        text(161,90,"文明特性",MINT);fit(220,90,313,c.passive(),PAPER);
        text(161,109,"国家活动",MINT);fit(220,109,313,c.action()+" · "+c.actionHelp(),PAPER);
        for(int k=0;k<3;k++){
            int n=k,a=131+34*k;
            var s=c.sites().get(k);
            rect(160,a,373,30,over(160,a,373,30)?ACTIVE:INK,LINE);
            icon(CivicWork.icon(s.icon()),166,a+7);text(189,a+10,new String[]{"25 人","75 人","150 人"}[k],MUTED);
            text(232,a+10,s.name(),GOLD);fit(306,a+10,222,s.detail(),PAPER);
            hit(160,a,373,30,()->{tab=2;selectSite(n);});
        }
        var root=c.tech().getFirst();
        if(real()<0){
            fit(161,241,371,"立国 · "+root.title()+"    25 人    背包支付 "+label(root.cost()),GOLD);
            action(268,"确立文明","found",land,state.getInt("population")<25?"25 人立国 · 先浏览科技与奇观":"",true);
        }else{
            fit(161,241,371,owned()?"当前执政   "+(state.getBoolean("imperial")?"帝都联用":state.getInt("population")>=250?"两支进阶完成后可加冕":state.getInt("policy")==0?"初阶":c.tech().get(state.getInt("policy")).title()):"外邦图鉴 · 仅供查阅",MINT);
            button(161,268,97,"科技树  ›",false,()->change(1));
            if(owned()&&control().isEmpty()&&!state.getBoolean("imperial")&&state.getInt("population")>=250
                &&(state.getInt("known")&20)==20)confirmButton(274,115,"帝都加冕","crown",0);
            if(owned())button(414,268,119,"管理工位  ›",true,()->change(3));
        }
    }
    // The material price is shown separately. Paper carriers (edicts, cloth, plans)
    // share a vanilla item sprite, so illustrate these nodes with their actual craft.
    private static final String[][] ARTS={
        {"ink_sac","writable_book","iron_pickaxe","lantern","shield"},
        {"bread","baked_potato","writable_book","golden_carrot","white_candle"},
        {"stone_pickaxe","chest_minecart","iron_pickaxe","blast_furnace","iron_sword"},
        {"water_bucket","melon_slice","splash_potion","sugar_cane","feather"},
        {"dandelion","apple","wheat","honey_block","lead"},
        {"create:chute","create:metal_girder","create:brass_funnel","create:precision_mechanism","create:brass_tunnel"},
        {"loom","feather","leather_boots","amethyst_shard","ender_pearl"}
    };
    private void tree(Charter c){
        int mask=owned()?state.getInt("known"):0, on=owned()?active(state):0;
        text(161,47,"科技 · 两支可兼修",GOLD);text(349,47,"75 人执政  /  250 人加冕后联用",MUTED);
        g.fill(273,110,281,112,BRASS);g.fill(279,84,281,139,BRASS);
        for(int y:new int[]{84,137}){
            g.fill(279,y,287,y+2,BRASS);g.fill(399,y,417,y+2,BRASS);
        }
        for(int j=0;j<5;j++){
            int k=j,a=new int[]{161,287,417,287,417}[j],b=j==0?94:j<=2?68:121;
            int col=(on&1<<j)!=0?MINT:(mask&1<<j)!=0?GOLD:PAPER;
            rect(a,b,112,34,node==j||over(a,b,112,34)?ACTIVE:INK,node==j?GOLD:LINE);
            String art=ARTS[land][j];
            var glyph=CivicWork.icon(art.contains(":")?art:"minecraft:"+art);
            g.renderItem(glyph.isEmpty()?c.tech().get(j).cost():glyph,a+6,b+9);
            if(over(a+6,b+9,16,16))hover=c.tech().get(j).detail();
            fit(a+28,b+6,81,c.tech().get(j).title(),col);
            text(a+28,b+20,(on&1<<j)!=0?"生效":(mask&1<<j)!=0?"可切换":j==0?"立国":j%2==1?"初阶":"进阶",MUTED);
            hit(a,b,112,34,()->{node=k;confirm="";noteTicks=0;});
        }
        var n=c.tech().get(node);
        text(161,170,n.title(),GOLD);fit(161,187,372,n.detail(),PAPER);
        icon(n.cost(),161,201);
        fit(183,205,348,"研究材料    "+label(n.cost()),MUTED);
        fit(161,224,372,"关联工序    "+String.join("、",c.orders().stream().filter(o->o.tech()==node).map(Order::title).toList()),MINT);
        String gate=owned()?study(state,node,state.getBoolean("university")):"仅能研究本国科技";
        fit(161,243,372,node==0?"立国时掌握":node%2==1?"交付第一批产品后开放":"王城 · 建成大学，第二工位交货，交付本支初阶订单",MUTED);
        if((mask&1<<node)!=0&&(on&1<<node)==0)action(268,"启用专精","policy",node,"",false);
        else if((on&1<<node)!=0)text(161,274,"已生效",MINT);
        else action(268,"投入材料研究","study",node,gate,true);
    }
    private void wonders(Charter c){
        var s=c.sites().get(site);var t=station(site);
        var plan=WonderPlan.of(land,site);
        String survey="survey"+site;
        boolean marked=owned()&&state.contains(survey);
        fit(161,46,218,plan.code()+"   "+s.name(),GOLD);
        fit(381,46,150,new String[]{"Ⅰ   生产与就业","Ⅱ   专业活动","Ⅲ   帝国地标"}[site],MINT);
        fit(161,63,371,s.detail(),PAPER);
        rect(160,80,373,79,INK,LINE);
        fit(169,89,353,plan.size()+" 格   ·   "+plan.terrain()+"   ·   地下 "+(-plan.bottom())+" 格",PAPER);
        fit(169,106,353,(site==2?"观景   ":"底稿   ")+plan.reference(),MUTED);
        String info=marked?plan.extent(net.minecraft.core.BlockPos.of(state.getLong(survey))):"站在南入口的实际地面朝北标记，勿垫高。标记不占地。";
        fit(169,123,353,info,marked?MINT:MUTED);
        if(marked){
            var entrance=net.minecraft.core.BlockPos.of(state.getLong(survey));
            fit(169,140,353,"入口   "+entrance.toShortString()+"    ·    "+plan.focalPoint(),GOLD);
        }else fit(169,140,353,"看点   "+plan.focalPoint(),GOLD);
        if(site==2){
            fit(161,171,371,plan.silhouette(),GOLD);
            fit(161,190,371,"150 人开放地标规划 · 左侧进入蓝图与施工",MUTED);
            fit(161,209,371,"无需给地标接木桶、雇工或铺设动力。",PAPER);
            fit(161,230,371,"250 人且两支研究完成后，领主可从总览加冕。",MINT);
            if(owned()&&!gate(state,2).isEmpty())fit(161,249,370,gate(state,2),AMBER);
            else if(owned()&&state.getCompound("previousSites").contains("s2"))
                fit(161,249,370,"旧第三工位已退役 · 原物品留在 "+Dominion.anchor(state.getCompound("previousSites").getCompound("s2")).toShortString(),AMBER);
        }else{
            String old="s"+site;
            var prior=state.getCompound("previousSites");
            String location=t.contains("pos")?"下桶 "+Dominion.anchor(t).toShortString()+"   "+t.getString("status"):
                owned()&&prior.contains(old)?"旧工位 "+Dominion.anchor(prior.getCompound(old)).toShortString()+" · 在工单页重新绑定":
                site==0?"25 人立国 · 接入职业工位":"75 人并掌握一项初阶 · 在工单页接入";
            fit(161,170,371,location,MINT);
            if(site==0){
                fit(161,190,371,"常驻   "+c.passive(),PAPER);
                fit(161,209,371,"首批交货后由较高的有效工位提供，作用于领地内 96 格。",MUTED);
                fit(161,228,371,"从左侧「蓝图与施工」派工。职业小屋与机械另行接入。",MUTED);
                fit(161,247,371,owned()&&state.getInt("source")>0?"生效来源   "+c.sites().get(state.getInt("source")-1).name():"换单后需重新交货，停轴、撤岗或暂停则停发。",GOLD);
            }else{
                boolean credit=owned()&&state.getInt("carriedSeconds")>0;
                fit(161,189,371,c.action()+"   "+c.duration()+" 秒    冷却 "+c.cooldown()+" 秒",GOLD);
                fit(161,207,371,c.actionHelp(),PAPER);
                fit(161,225,371,credit?"旧版已付费，可接续一次剩余时长":"领主背包   "+labels(c.fee()),PAPER);
                int left=state.getInt("remaining"),cool=state.getInt("cool");
                String status=left>0?"活动剩余 "+left+" 秒 · 停工期间仍计时":
                    !credit&&cool>0?"冷却 "+cool+" 秒":!t.getBoolean("delivered")?"当前工序交付一批后开放":t.getBoolean("pause")?"请恢复工位":"领主到工位 8 格内开启";
                fit(161,247,371,owned()?status:"在第二座举行 · 需要交付、当班居民和动力",MINT);
                if(owned()&&control().isEmpty()&&t.getBoolean("delivered")&&!t.getBoolean("pause")&&left<=0&&(credit||cool<=0))
                    confirmButton(413,120,credit?"接续活动":"主持活动","invoke",0);
            }
        }
        if(owned()&&control().isEmpty()&&gate(state,site).isEmpty()){
            if(marked){
                if(WonderBuild.locked(state,site))fit(161,274,100,"入口已锁定",MINT);
                else confirmButton(161,105,"清除标记","unmark",site);
            }
            else button(161,268,105,"标记南入口",false,()->request("survey",site));
        }
        if(site!=2)button(274,268,105,"工序与原料  ›",false,()->change(3));
    }
    // The atlas has no project before a country is founded. Only the server supplies progress.
    private static String routePreview(String code){
        return switch(code){
            case "W01" -> "临水印坊／悬印双檐馆／墨池悬印书院";
            case "W02" -> "试音靶庭／单钟翼殿／九钟齐鸣";
            case "W03" -> "云台石坛／五层天阙／盘龙绕阙／应龙捧石／天裂缀瓷";
            case "W04" -> "施粥救济院／双掌托起的疗愈庭／掌上修道院";
            case "W05" -> "小礼拜堂／双塔唱诗院／玫瑰窗与封圣大殿";
            case "W06" -> "朝圣阶坛／披袍神像／圣狼守灵／六翼捧心／破冠光轮";
            case "W07" -> "矿口石台／颌骨料床／裂颅巨獠";
            case "W08" -> "深渊炉台／八锚检修桥／链吊熔心";
            case "W09" -> "山脊祭坛／三蹄兽座／负山兽躯／冲锋巨神／背负祭殿";
            case "W10" -> "绿洲分水庭／阶池水殿／神眼泪瀑";
            case "W11" -> "地下陵寝／巨柱门殿／双神守门";
            case "W12" -> "引日仪台／双爪猫座／守日神猫／加冕肩托／永恒双日轮";
            case "W13" -> "萤溪苗圃／双梯蜂场／萤火花冠";
            case "W14" -> "检疫牧场／三湾兽苑／九肋缔约圣庭";
            case "W15" -> "圣根丘／神鹿树庭／通天螺旋径／三层森林冠盖／托月世界树";
            case "W16" -> "动力基座／双翼装配廊／通天动力脊柱";
            case "W17" -> "签发库／双轨比较机／五鼓演算塔";
            case "W18" -> "接驳港塔／托架与龙骨／开舱机械巨舰／颚首水翼与刺尾／利维坦点灯";
            case "W19" -> "染织工坊／八针梭台／悬框星纱";
            case "W20" -> "测绘院／双镜阶梯教室／闭合莫比乌斯环";
            case "W21" -> "星轨庭／观塔悬廊／托星下壳与星核／四面微缩世界／封匣巡天";
            default -> "";
        };
    }
    private CompoundTag project(int i){
        return owned()?state.getCompound("project"+i):new CompoundTag();
    }
    private static boolean legacy(CompoundTag d){
        return !d.getBoolean("staged")&&(d.contains("staged")||d.getInt("total")>0);
    }
    private String projectLabel(int i){
        var d=project(i);
        int done=d.getInt("done"),total=d.getInt("total");
        if(total<=0)return !owned()?(i==2?"5":"3")+" 阶路线预览":"未读取蓝图";
        String unit=legacy(d)?"片":"阶";
        String status=done==total?"已落成":state.getInt("auto")==i+1?"派工中":
            d.getBoolean("issued")||d.getInt("part")>0||d.getInt("orderId")>0?"待续建":
            !state.contains("survey"+i)?"待选址":done==0?"待开工":legacy(d)?"待续建":"待升级";
        return done+" / "+total+" "+unit+" · "+status;
    }
    private void route(WonderPlan plan,CompoundTag d,int done){
        int count=site==2?5:3;
        String[] names=d.getString("steps").split("／");
        if(names.length!=count)names=routePreview(plan.code()).split("／");
        int current=Math.min(done,count-1);
        int gap=count==5?18:28, first=129-(count-1)*gap/2;
        g.fill(175,first,177,first+(count-1)*gap,LINE);
        if(done>0)g.fill(175,first,177,first+current*gap,MINT);
        for(int i=0;i<count;i++){
            int cy=first+i*gap;
            int tint=i<done?MINT:i==done?GOLD:MUTED;
            rect(168,cy-8,16,16,i<=done?tint:TOP,i<=done?tint:LINE);
            center(176,cy-4,Integer.toString(i+1),i<=done?DARK:tint);
            String name=i==current&&!d.getString("stageName").isBlank()?d.getString("stageName"):
                i<names.length?names[i]:"第 "+(i+1)+" 阶";
            fit(190,cy-4,102,name,tint);
        }
    }
    private String buildBlock(CompoundTag d,boolean marked){
        if(!owned())return real()<0?"立国后可在本国施工":"外邦图鉴 · 仅供查阅";
        if(!control().isEmpty())return control();
        String reason=gate(state,site);
        if(!reason.isEmpty())return reason;
        if(!d.getBoolean("staged")||d.getInt("total")==0)return "请核对服务器蓝图包";
        if(!marked)return "先在奇观页标记南入口";
        for(int i=0;i<3;i++)if(i!=site&&(state.getInt("auto")==i+1||project(i).getBoolean("issued")||project(i).getInt("orderId")>0))
            return "先核对「"+WonderPlan.of(land,i).title()+"」的工单";
        return "";
    }
    private void construct(Charter c){
        var plan=WonderPlan.of(land,site);
        var d=project(site);
        if(legacy(d)){constructLegacy(c,plan,d);return;}
        int total=d.getInt("total"),done=d.getInt("done"),part=d.getInt("part"),parts=d.getInt("parts");
        int id=d.getInt("orderId");
        boolean marked=owned()&&state.contains("survey"+site);
        boolean auto=owned()&&state.getInt("auto")==site+1;
        boolean finished=total>0&&done==total;
        boolean resume=part>0||d.getBoolean("issued")||id>0;
        String status=auto?(id>0?"已派工":d.getBoolean("issued")?"待核验":"自动衔接中"):
            resume?"待核对续建":done>0?"等待领主升级":"待开工";
        fit(161,46,239,plan.code()+"   "+plan.title()+"   /   阶梯营造",GOLD);
        fit(404,46,129,total>0?"已验收   "+done+" / "+total+" 阶":(site==2?"五阶":"三阶")+"路线预览",MINT);
        String size=plan.size()+" 格";
        if(total>0){
            size+=String.format(Locale.ROOT,"   ·   全图 %,d 块",d.getInt("blocks"));
            if(!finished)size+=String.format(Locale.ROOT,"   ·   本阶新增 %,d 块",d.getInt("load"));
        }else size+="   ·   "+plan.terrain()+"   ·   地下预留 "+(-plan.bottom())+" 格";
        fit(161,64,372,size,PAPER);
        rect(160,80,373,99,INK,LINE);
        route(plan,d,done);
        g.fill(299,88,300,171,LINE);
        if(!marked){
            fit(310,91,214,"南入口朝北   ·   "+plan.terrain(),GOLD);
            fit(310,113,214,"在实际地面标记，勿垫高入口。",PAPER);
            fit(310,135,214,"整平坡地，入口留足五格宽。",PAPER);
            fit(310,157,214,"移走人造障碍和地下管线。",PAPER);
        }else if(finished){
            fit(310,91,214,"全部阶段已验收",MINT);
            fit(310,113,214,plan.focalPoint(),GOLD);
            fit(310,135,214,"南入口地坪",MUTED);
            fit(310,157,214,net.minecraft.core.BlockPos.of(state.getLong("survey"+site)).toShortString(),PAPER);
        }else{
            fit(310,90,214,"第 "+(done+1)+" 阶   ·   "+status,auto?MINT:GOLD);
            fit(310,108,214,parts>0?"已验收区段    "+part+" / "+parts:"等待区段信息",PAPER);
            g.fill(310,123,523,127,LINE);
            if(parts>0&&part>0)g.fill(310,123,310+213*Math.min(part,parts)/parts,127,MINT);
            String order=id>0?"工单 #"+id:d.getBoolean("issued")?"工单待核对":"暂无工单";
            String crew=d.getString("crew");
            fit(310,136,214,order+(crew.isBlank()?"":"   ·   "+crew),id>0?MINT:MUTED);
            String at=d.getString("at");
            fit(310,157,214,at.isBlank()?"等待工地坐标":"工地锚点   "+at,PAPER);
        }
        if(finished){
            fit(161,189,372,plan.extent(net.minecraft.core.BlockPos.of(state.getLong("survey"+site))),MUTED);
            fit(161,207,372,site==2?"荣誉地标供参观，无需绑定生产工位。":"建筑验收后，另行安装小屋和设备，接通动力并绑定工位。",PAPER);
            fit(161,225,372,site==2?plan.silhouette():"到「设备与预留区」查看位置，实际出货请看「工单」。",PAPER);
        }else{
            fit(161,189,372,!marked?"请先认领整个工地。居民只开挖地基所需的天然土石。":
                auto||resume?"领主需留在本领地。暂停后，已派的工单仍在市政厅。":
                done>0?"升级前清理下一处工地，检查工人通路，备好材料。":
                "先认领并整平工地，移走管线和人造障碍。居民只挖必要的天然地基。",PAPER);
            fit(161,207,372,"每城同时只派一张原生奇观工单。建筑工协作施工，向小屋供料。",PAPER);
            fit(161,225,372,"每阶由领主下令一次，区段自动衔接。整阶验收后停工。",MUTED);
        }
        String info=notice(d.getString("info"));
        if(info.isBlank())info=!marked?"领主在奇观页标记南入口后可查看工地锚点。":
            finished?"全部阶段已验收":plan.extent(net.minecraft.core.BlockPos.of(state.getLong("survey"+site)));
        fit(161,245,372,info,finished?MINT:GOLD);
        button(161,268,102,marked?"‹ 查看选址":"‹ 前往选址",false,()->change(2));
        if(finished)return;
        String block=auto?control():buildBlock(d,marked);
        if(!block.isEmpty()){fit(274,274,258,block,AMBER);return;}
        if(buildWait>0){fit(413,274,120,"正在核对派工…",MUTED);return;}
        fit(274,274,133,auto?"已派工单继续施工":done==0&&!resume?"派工后锁定入口":"仅施工本阶",auto?MUTED:AMBER);
        String title=auto?"暂停后续派工":resume?"核对并续建":done==0?"开建第 1 阶":"升级至第 "+(done+1)+" 阶";
        button(413,268,120,title,!auto,()->{
            buildWait=60;
            request(auto?"suspend":"construct",site);
        });
    }
    private void constructLegacy(Charter c,WonderPlan plan,CompoundTag d){
        int total=d.getInt("total"),done=d.getInt("done");
        boolean auto=owned()&&state.getInt("auto")==site+1;
        boolean marked=owned()&&state.contains("survey"+site);
        boolean finished=total>0&&done==total;
        fit(161,46,242,plan.code()+"   "+c.sites().get(site).name()+"   /   营造",GOLD);
        fit(404,46,128,finished?"已经落成":auto?"连续派工中":d.getBoolean("issued")?"已派工 · 后续暂停":done>0?"等待续建":"待开工",MINT);
        fit(161,65,371,plan.size()+" 格    ·    "+plan.terrain()+"    ·    从南向北展开",PAPER);
        rect(160,84,373,73,INK,LINE);
        fit(169,94,353,owned()&&total>0?"已验收 "+done+" / "+total+" 片    ·    共 "+String.format(Locale.ROOT,"%,d",d.getInt("blocks"))+" 个方块":plan.silhouette(),MINT);
        g.fill(169,111,523,115,LINE);
        if(total>0)g.fill(169,111,169+354*done/total,115,GOLD);
        fit(169,123,353,finished?"全片验收通过":marked&&total>0?"第 "+(done+1)+" 片   ·   "+d.getInt("load")+" 块   ·   锚点 "+d.getString("at"):"以南入口脚下那一格为地坪，地基下探 "+(-plan.bottom())+" 格",PAPER);
        fit(169,139,353,marked?plan.extent(net.minecraft.core.BlockPos.of(state.getLong("survey"+site))):"开工前先在奇观页标记南入口",MUTED);
        fit(161,170,372,"领主在本领地时逐片派工。首片派出后锁定入口。",PAPER);
        fit(161,187,372,"先整平地基并认领工地。到建筑工小屋查看实际缺料。",PAPER);
        fit(161,204,372,"暂停只停止后续派单。居民岗位和机器需另行接入。",MUTED);
        String block=!owned()?"仅本国领主可施工":!control().isEmpty()?control():!gate(state,site).isEmpty()?gate(state,site):
            total==0?"未安装蓝图包，请核对服务器文件":!marked?"请返回奇观页标记入口":"";
        fit(161,231,372,!block.isEmpty()?block:d.contains("info")?d.getString("info"):"等待领主确认开工 · 未放置任何方块",!block.isEmpty()?AMBER:GOLD);
        button(161,268,102,"‹ 返回选址",false,()->change(2));
        if(auto&&control().isEmpty())button(413,268,120,"暂停后续派工",false,()->request("suspend",site));
        else if(block.isEmpty()&&!finished){
            if(confirm.equals("construct_"+site))fit(272,274,137,"派工后锁定位置",AMBER);
            confirmButton(413,120,d.getBoolean("issued")||done>0?"核对并续建":"连续派工","construct",site);
        }
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(tab!=5||vertical==0)return super.mouseScrolled(x,y,horizontal,vertical);
        int total=WorkshopGuide.read(WonderPlan.of(land,site)).size();
        if(total==0)return false;
        spot=Math.clamp(spot+(vertical>0?-1:1),0,total-1);
        return true;
    }
    private void workshop(Charter c){
        var plan=WonderPlan.of(land,site);
        var list=WorkshopGuide.read(plan);
        fit(161,46,260,plan.code()+"   "+plan.title()+"  /  装配图",GOLD);
        button(415,40,117,"蓝图与施工  ›",false,()->change(4));
        if(list.isEmpty()){
            fit(161,94,366,"本座没有分配机位。",MUTED);
            return;
        }
        if(spot<0||spot>=list.size())spot=0;
        boolean marked=owned()&&state.contains("survey"+site);
        var base=marked?net.minecraft.core.BlockPos.of(state.getLong("survey"+site)):net.minecraft.core.BlockPos.ZERO;
        var origin=base.offset(-plan.width()/2,0,1-plan.depth());
        var pick=list.get(spot).from(origin);
        int a=161,b=74,w=148,h=128;
        rect(a,b,w,h,INK,LINE);
        double unit=Math.min((w-18.)/plan.width(),(h-21.)/plan.depth());
        int x0=a+(w-(int)(plan.width()*unit))/2,y0=b+(h-(int)(plan.depth()*unit))/2;
        int x1=x0+(int)(plan.width()*unit),y1=y0+(int)(plan.depth()*unit);
        rect(x0,y0,x1-x0+1,y1-y0+1,TOP,LINE);
        center(a+w/2,b+2,"北",MUTED);g.fill(a+w/2-4,y1,a+w/2+5,y1+3,GOLD);
        for(int k=list.size()-1;k>=-1;k--){
            int j=k<0?spot:k;
            var v=list.get(j);
            int px=x0+(int)(v.a().getX()*unit),py=y0+(int)(v.a().getZ()*unit);
            int dx=Math.max(3,(int)((v.b().getX()+1-v.a().getX())*unit));
            int dz=Math.max(3,(int)((v.b().getZ()+1-v.a().getZ())*unit));
            if(k<0){
                g.fill(px-1,py-1,px+dx+1,py+dz+1,0x80ffffff);
                g.fill(px,py,px+dx,py+dz,v.tint());
            }else{
                g.fill(px,py,px+dx,py+dz,0x665e97c3);
                hit(px-1,py-1,dx+2,dz+2,()->spot=j);
            }
        }
        int page=spot/5*5;
        for(int j=0;j<5&&page+j<list.size();j++){
            int row=page+j,py=74+j*26;
            var v=list.get(row);
            rect(317,py,216,24,row==spot?ACTIVE:over(317,py,216,24)?TOP:INK,row==spot?v.tint():LINE);
            fit(323,py+8,203,v.kind()+"  "+v.name(),row==spot?v.tint():PAPER);
            hit(317,py,216,24,()->spot=row);
        }
        String pos=pick.a().toShortString()+(pick.a().equals(pick.b())?"":"  →  "+pick.b().toShortString());
        fit(161,211,372,(marked?"世界坐标   ":"相对南入口地坪   ")+pos,pick.tint());
        fit(161,227,372,pick.tip(),PAPER);
        fit(161,243,372,marked?"滚轮逐项 · 箭头翻页 · 按边框自行装机":"先在奇观页标记南入口，可在世界中定位",MUTED);
        button(161,268,36,"‹",false,()->spot=page>0?page-5:(list.size()-1)/5*5);
        center(229,274,(spot+1)+" / "+list.size(),GOLD);
        button(261,268,36,"›",false,()->spot=page+5<list.size()?page+5:0);
        if(WorkshopGuide.active())button(302,268,98,"取消定位",false,WorkshopGuide::clear);
        if(marked&&minecraft.level!=null&&state.getString("dimension").equals(minecraft.level.dimension().location().toString()))
            button(405,268,128,"定位 120 秒",true,()->{WorkshopGuide.point(pick);minecraft.setScreen(null);});
        else button(405,268,128,"返回奇观",false,()->change(2));
    }
    private void confirmButton(int a,int w,String label,String cmd,int index){
        String key=cmd+"_"+index;
        button(a,268,w,confirm.equals(key)?"再次点击确认":label,true,()->{
            if(confirm.equals(key))request(cmd,index);
            else{confirm=key;confirmTicks=90;noteTicks=0;}
        });
    }
    private void cycle(int dir){
        var list=charter(land).orders();
        for(int count=0;count<list.size();count++){
            order=Math.floorMod(order+dir,list.size());
            if(list.get(order).site()==site)break;
        }
        confirm="";noteTicks=0;
    }
    private void goods(int y,String label,List<ItemStack> list){
        text(161,y+5,label,MUTED);
        int a=195;int step=336/Math.max(1,list.size());
        for(int i=0;i<list.size();i++){
            var s=list.get(i);int count=s.getCount();
            while(i+1<list.size()&&ItemStack.isSameItemSameComponents(s,list.get(i+1)))count+=list.get(++i).getCount();
            icon(s,a,y);
            String qty="×"+count;
            int space=step-25-font.width(qty);
            if(space>=25){
                fit(a+19,y+5,space,s.getHoverName().getString(),PAPER);
                text(a+19+Math.min(space,font.width(s.getHoverName())+4),y+5,qty,GOLD);
            }else text(a+19,y+5,qty,PAPER);
            a+=step;
        }
    }
    private void orders(Charter c){
        var t=station(site);var o=c.orders().get(order);
        button(161,44,30,"‹",false,()->cycle(-1));button(502,44,30,"›",false,()->cycle(1));
        int pos=0,total=0;for(int j=0;j<c.orders().size();j++)if(c.orders().get(j).site()==site){total++;if(j==order)pos=total;}
        center(346,50,o.title()+"     "+pos+" / "+total+"    "+o.seconds()+" 秒",GOLD);
        fit(161,75,371,o.detail(),PAPER);
        fit(161,93,371,"技术  "+c.tech().get(o.tech()).title()+"      岗位  "+jobs(o.jobs()),MINT);
        goods(112,"进料",o.inputs());goods(136,"出货",o.outputs());
        g.fill(161,160,531,161,LINE);
        boolean bound=t.contains("pos");
        if(bound){
            int index=t.getInt("order");
            var running=index>=0&&index<c.orders().size()?c.orders().get(index):o;
            fit(161,171,368,"工位  "+Dominion.anchor(t).toShortString()+"    "+t.getString("employee"),MUTED);
            fit(161,190,370,running.title()+"    "+t.getInt("progress")+" / "+running.seconds()+" 秒   "+t.getString("status"),GOLD);
            g.fill(161,208,531,212,LINE);g.fill(161,208,161+370*t.getInt("progress")/running.seconds(),212,MINT);
            if(control().isEmpty()){
                button(161,225,81,"暂停",false,()->request("stop",site));
                button(251,225,103,confirm.equals("release")?"确认解绑":"解除工位",false,()->{
                    if(confirm.equals("release"))request("release",site);
                    else {confirm="release";confirmTicks=90;}
                });
                fit(366,231,164,"换单或暂停会清空进度",MUTED);
            }
        }else{
            text(161,174,"小屋 <32 格 · 当班居民 <24 格 · 叠放两只木桶",GOLD);
            text(161,194,"侧面接转动的轴，准星对准下桶再打开本页。",PAPER);
            text(161,214,"下桶放原料，上桶留空。工位持续接单，断料停机。",MUTED);
            text(161,234,"鼠标悬停查看物品详情。",MUTED);
        }
        String reason=owned()?gate(state,site):"预览工序 · 仅本国可接入";
        if(reason.isEmpty()&&(active(state)&1<<o.tech())==0)reason="需要生效技术 · "+c.tech().get(o.tech()).title();
        action(268,bound?"执行此工序":"绑定并开工",bound?"order":"bind",order,reason,bound&&order!=t.getInt("order"));
    }
    private static String jobs(String str){
        var out=new ArrayList<String>();
        for(String s:str.split("\\|")){
            var id=net.minecraft.resources.ResourceLocation.tryParse("minecolonies:blockhut"+s);
            var entry=id==null?null:net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            out.add(entry==null?s:entry.getName().getString());
        }
        return String.join(" / ",out);
    }
}
