package mcc.live;

import com.google.gson.*;
import mcc.e.UltimateRules;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.lwjgl.glfw.GLFW.*;

/** Personal progression. The client proposes a selection and only paints confirmed server state. */
public final class CodexScreen extends Screen {
    private static final int GOLD=0xFFF2CC8B, TEAL=0xFF83E7CE, INK=0xFF10242C,
            PAPER=0xFFFFF4DC, DIM=0xFFA6BBBD, RULE=0xFF36505A, WARN=0xFFFFAB85;
    private static final String[] ONBOARD={"出身","命格","确认"}, TABS={"人物","功法","奥义","传承","属性"};
    private static final String[] KIND={"","gf","ult","legacy"}, SLOT={"","book","skill","legacy"};
    private static final String[] REALM={"未学","入门","小成","登堂","大成","圆满"};
    private static final String[] KIT={"",
            "效率 I 铁斧、剪刀、棕色皮衣",
            "时运 I 铁锄、水桶、黄色皮帽",
            "耐久 I 铁镐、铁剑、匠魂旅行者背心",
            "机械动力扳手、望远镜、工程师护目镜",
            "初学者日志（魔法飞弹 I）、流浪法师兜帽",
            "海之眷顾 I 钓鱼竿、橡木船、水下呼吸 I 海盗帽",
            "力量 I 弓、普通箭 ×24、摔落保护 II 皮靴"};
    private static final String[] MOTTO={"","万法归身","海纳百川","星辰眷顾","明察秋毫","一心多用",
            "余音不绝","向死而生","百家争鸣","一体双修","无垢灵体"};
    private static final class Catalog {
        final Map<String,JsonObject> items=new HashMap<>();
        final Map<String,String> names=new HashMap<>();
        int swordCount;
        Catalog() {
            for(var group:read("contract").getAsJsonObject().getAsJsonObject("identifiers").entrySet())
                for(var entry:group.getValue().getAsJsonObject().entrySet())
                    names.put(entry.getKey(),entry.getValue().getAsString());
            for(String file:List.of("starts","books","legacy","ults"))
                for(var item:read(file).getAsJsonArray()){
                    JsonObject record=item.getAsJsonObject();
                    items.put(record.get("id").getAsString(),record);
                }
            swordCount=read("swords").getAsJsonArray().size();
        }
        private JsonElement read(String name) {
            try(var stream=CodexScreen.class.getResourceAsStream("/mccdata/"+name+".json");
                var reader=new InputStreamReader(Objects.requireNonNull(stream),StandardCharsets.UTF_8)){
                return JsonParser.parseReader(reader);
            } catch(Exception e){ throw new IllegalStateException("MCC catalog "+name,e); }
        }
    }
    private static final Catalog INDEX=new Catalog();
    private record Target(int x,int y,int w,int h,Runnable click) {
        boolean contains(double px,double py){return px>=x&&py>=y&&px<x+w&&py<y+h;}
    }
    private record Line(String text,int color,String icon,String value,String detail){}
    private final ArrayList<Target> targets=new ArrayList<>();
    private final ArrayList<Line> body=new ArrayList<>();
    private final int[] selection={0,0,1,1};
    private CompoundTag data=new CompoundTag();
    private enum Volume { CLUE, READY, ISSUED, ARCHIVED }
    private final Volume[] volumes=new Volume[100];
    private int readyCount,issuedCount;
    private int tab,start=1,origin=2,first,capacity=7,scroll,maxScroll,detailX,bodyWidth;
    private int x,y,w,h,mx,my;
    private float scale=1;
    private boolean creating=true,held;
    private final String editMode, editToken;
    private boolean editing(){return !editToken.isEmpty();}
    private boolean locked(int page){
        return page==0&&editMode.equals("origin") || page==1&&editMode.equals("start");
    }
    private CompoundTag sheet=new CompoundTag();
    private String note="",hover="";
    private int refresh,noteTime;
    private long snapshotTick;
    private boolean known,detailed;

    public CodexScreen(CompoundTag data){
        super(Component.literal("魔法、齿轮与殖民地 · 角色志"));
        editMode=data.getString("editMode");
        editToken=data.getString("editToken");
        if(editing()){
            start=number(data.getString("start"),7);
            origin=number(data.getString("origin"),10);
            tab=locked(0)?1:0;
        }
        update(data);
    }
    @Override protected void init(){
        super.init();
        // While FTB covered this screen, claim updates went to Keys.last.
        if(!creating && Keys.last!=null && !Keys.last.getCompound("folios").equals(data.getCompound("folios")))
            update(Keys.last);
    }
    public void update(CompoundTag value){
        data=value==null?new CompoundTag():value.copy();
        // A periodic sync describes the live character, never overwrite the unconfirmed draft.
        if(editing())return;
        updateShelf();
        if(data.contains("sheet")){
            sheet=data.getCompound("sheet");
            rebuildStats();
            snapshotTick=minecraft==null||minecraft.level==null?0:minecraft.level.getGameTime();
            String msg=data.getString("sheetNote");
            if(!msg.isBlank()&&minecraft!=null){note=msg;noteTime=65;}
        }
        boolean newPlayer=data.getString("start").isEmpty()||data.getString("origin").isEmpty();
        if(!newPlayer) {
            start=number(data.getString("start"),7);
            origin=number(data.getString("origin"),10);
        }
        if(creating!=newPlayer){
            creating=newPlayer;
            change(0);
        }
    }
    private static int number(String id,int maximum){
        try{return Math.clamp(Integer.parseInt(id.substring(id.lastIndexOf('_')+1)),1,maximum);}
        catch(NumberFormatException e){return 1;}
    }
    private static String key(String kind,int n){return kind+"_"+(n<10?"0":"")+n;}
    private static String id(String kind,int n){return "mcc:"+key(kind,n);}
    private static String name(String id){return INDEX.names.getOrDefault(id,id.isEmpty()?"空槽":"未知");}
    private static String name(String kind,int n){return name(id(kind,n));}
    private boolean list(){return creating?tab<2:tab>0&&tab<=3;}
    private String kind(){return creating?(tab==0?"start":"origin"):KIND[tab];}
    private int min(){return !creating&&tab==1?0:1;}
    private int max(){return creating?(tab==0?7:10):tab==1?volumes.length-1:12;}
    private int current(){return creating?(tab==0?start:origin):selection[tab];}
    private int slots(int page){return (page==3?origin==8:origin==9)?2:1;}
    private String equipped(int page,int slot){return data.getString(SLOT[page]+slot);}
    private int assigned(int n){
        for(int s=1;s<=slots(tab);s++) if(id(kind(),n).equals(equipped(tab,s)))return s;
        return 0;
    }
    private int level(int n){
        String k=key(kind(),n);
        return tab==1?Math.clamp(data.getInt(k),0,5):data.getBoolean(k)?1:0;
    }
    // Existing characters can have a realm without either of the new folio flags.
    private void updateShelf(){
        CompoundTag folios=data.getCompound("folios");
        readyCount=issuedCount=0;
        for(int n=0;n<volumes.length;n++){
            if(data.getInt(key("gf",n))>0)volumes[n]=Volume.ARCHIVED;
            else if(folios.getInt("serial"+n)>0){volumes[n]=Volume.ISSUED;issuedCount++;}
            else if(folios.getBoolean("earned"+n)){volumes[n]=Volume.READY;readyCount++;}
            else volumes[n]=Volume.CLUE;
        }
    }
    private void nextVolume(Volume wanted){
        int count=max()+1;
        for(int i=1;i<=count;i++){
            int n=(current()+i)%count;
            if(volumes[n]==wanted){
                known=detailed=false;
                select(n);
                return;
            }
        }
    }
    private boolean forbidden(int n){
        if(creating||tab==0)return false;
        var entry=INDEX.items.get(id(kind(),n));
        if(tab==3){
            if(origin==10)return !LegacyRules.soulAllowed(n);
            var rule=entry.getAsJsonObject("compatibility").getAsJsonObject(id("origin",origin));
            return rule!=null&&(rule.get("allowed").isJsonNull()||!rule.get("allowed").getAsBoolean());
        }
        String d=entry.get("driver").getAsString();
        return origin==1&&(d.equals("法")||d.equals("magic"))
                ||origin==10&&(d.equals("武")||d.equals("physical"));
    }
    private void change(int page){
        if(locked(page))return;
        tab=page;known=false;detailed=false;preferred=1;
        if(!creating&&list()){
            String worn=equipped(tab,1);
            if(!worn.isEmpty()){
                for(int i=min();i<=max();i++)if(id(kind(),i).equals(worn))selection[tab]=i;
            }else if(level(current())==0){
                for(int i=min();i<=max();i++)if(level(i)>0){selection[tab]=i;break;}
            }
        }
        scroll=maxScroll=0;
        first=min();
        targets.clear();
    }
    private void select(int n){
        if(!list())return;
        n=Math.clamp(n,min(),max());
        if(known&&level(n)==0){
            int dir=n>current()?1:-1;
            while(n>=min()&&n<=max()&&level(n)==0)n+=dir;
            if(n<min()||n>max())return;
        }
        if(creating){if(tab==0)start=n;else origin=n;}
        else selection[tab]=n;
        scroll=maxScroll=0;
        targets.clear();
    }
    private void page(int dir){
        if(!list())return;
        if(tab==1&&known){
            int n=current(),remaining=capacity;
            for(int i=n+dir;i>=min()&&i<=max()&&remaining>0;i+=dir)
                if(level(i)>0){n=i;remaining--;}
            select(n);
            return;
        }
        first=Math.clamp(first+dir*capacity,min(),Math.max(min(),max()-capacity+1));
        select(current()+dir*capacity);
    }
    private void nextHint(){
        if(creating||!list())return;
        int count=max()-min()+1;
        for(int i=1;i<count;i++){
            int n=min()+(current()-min()+i)%count;
            if(!forbidden(n)&&(level(n)>0||!known&&route(n)!=null)){select(n);return;}
        }
    }
    private String binding(String name){
        for(var key:minecraft.options.keyMappings)
            if(key.getName().equals("key.mcc."+name))return key.getTranslatedKeyMessage().getString();
        return "未绑定";
    }
    private void activate(int slot){
        if(creating&&tab<2){change(locked(1)?2:tab+1);return;}
        if(minecraft==null||minecraft.getConnection()==null)return;
        if(creating){
            String action=editing()?"confirmEdit "+editToken:"choose";
            minecraft.getConnection().sendCommand("mcc "+action+" "+start+" "+origin);
            minecraft.setScreen(null);
        }else if(list()&&level(current())>0&&!forbidden(current())&&slot<=slots(tab)&&assigned(current())==0){
            minecraft.getConnection().sendCommand("mcc "+(tab==2?"ult":SLOT[tab])+" "+current()+" "+slot);
        }
    }

    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean shouldCloseOnEsc(){return !creating||editing();}
    @Override public void onClose(){
        if(editing())request("cancelEdit "+editToken);
        super.onClose();
    }
    @Override public boolean keyReleased(int k,int scan,int mods){
        if(k==GLFW_KEY_ENTER||k==GLFW_KEY_KP_ENTER)held=false;
        return super.keyReleased(k,scan,mods);
    }
    @Override public boolean keyPressed(int k,int scan,int mods){
        if(k==GLFW_KEY_ESCAPE||k==GLFW_KEY_BACKSPACE){
            if(editing()&&(k==GLFW_KEY_ESCAPE||tab==0||tab==1&&locked(0)))onClose();
            else if(editing()&&tab==2&&locked(1))change(0);
            else if(!creating&&tab>=5)change(tab==5?4:0);
            else if(!creating)onClose();
            else if(tab>0)change(tab-1);
            else minecraft.setScreen(new PauseScreen(true));
        }else if(!creating&&Keys.menu.matches(k,scan)){
            onClose();
        }else if(k==GLFW_KEY_ENTER||k==GLFW_KEY_KP_ENTER){
            if(!held){held=true;activate(preferred);}
        }else if(k==GLFW_KEY_TAB||k==GLFW_KEY_RIGHT||k==GLFW_KEY_LEFT){
            int dir=k==GLFW_KEY_LEFT||k==GLFW_KEY_TAB&&hasShiftDown()?-1:1;
            int next=tab+dir;
            if(locked(next))next+=dir;
            change(creating?Math.clamp(next,0,2):Math.floorMod((tab==5?4:tab==6?0:tab)+dir,5));
        }else if(k==GLFW_KEY_UP||k==GLFW_KEY_DOWN){
            int dir=k==GLFW_KEY_UP?-1:1;
            if(!creating&&tab==5&&!hasShiftDown())shiftStat(dir);
            else if(!list()||hasShiftDown())scroll=Math.clamp(scroll+dir,0,maxScroll);
            else select(current()+dir);
        }else if(k==GLFW_KEY_PAGE_UP||k==GLFW_KEY_PAGE_DOWN){
            if(!creating&&tab==5)shiftStat(k==GLFW_KEY_PAGE_UP?-8:8);
            else page(k==GLFW_KEY_PAGE_UP?-1:1);
        }else if(k==GLFW_KEY_HOME||k==GLFW_KEY_END){
            if(!creating&&tab==5)selectStat(k==GLFW_KEY_HOME?0:shownStats.size()-1);
            else if(tab==1&&known){
                int dir=k==GLFW_KEY_HOME?1:-1;
                for(int n=dir==1?min():max();n>=min()&&n<=max();n+=dir)
                    if(level(n)>0){select(n);break;}
            }
            else select(k==GLFW_KEY_HOME?min():max());
        }else if(k==GLFW_KEY_F){
            nextHint();
        }else if(k>=GLFW_KEY_0&&k<=GLFW_KEY_9){
            int num=k-GLFW_KEY_0;
            if(creating){if(num==0)num=10;if(num<=max())select(num);}
            else if(num==1||num==2)activate(num);
        }else return super.keyPressed(k,scan,mods);
        return true;
    }
    @Override public boolean mouseClicked(double px,double py,int button){
        if(button!=0)return false;
        for(Target t:targets)if(t.contains(px/scale,py/scale)){t.click.run();return true;}
        return false;
    }
    @Override public boolean mouseScrolled(double px,double py,double dx,double dy){
        if(dy==0)return false;
        int dir=dy<0?1:-1;
        if(!creating&&tab==5&&px/scale<detailX)shiftStat(dir);
        else if(list()&&(px/scale<detailX||maxScroll==0))select(current()+dir);
        else scroll=Math.clamp(scroll+dir,0,maxScroll);
        return true;
    }

    private static final int NIGHT=0xFF101427,SLATE=0xFF202943,EDGE=0xFF3D4965,BRASS=0xFFA98452,
            SKY=0xFF9DD1FF,MAUVE=0xFFCCB3FF,MUTED=0xFF93A2BD;
    private static final String[] NAV={"person","book","art","relic","power"};
    private static final EquipmentSlot[] GEAR={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] GEAR_LABEL={"主手","副手","头部","胸部","腿部","脚部"};
    private static final String[] PLAY={"",
            "持剑蓄势，松开拔刀。斩痕稍后同时爆发。",
            "化身巨人，挥击横扫，潜行践踏。再按终结。",
            "瞄准 12 格内的敌人突袭。攻速越高，连斩越多。",
            "持弓弩蓄力 1.5 秒，贯穿后引爆。距离越远越强。",
            "挥击以机炮标记敌人，潜行挥击用肩炮引爆。",
            "身后列阵，四轮剑雨后巨剑落下。瞄准集火，潜行分散。",
            "化雷穿敌，再按落下雷柱。潮湿的敌人更易受创。",
            "展开冰域，冻结后 1 秒内再按，碎冰威力最高。",
            "唤出三轮鬼潮，消耗积攒的魂强化鬼将终击。",
            "引力场吸入敌人与飞弹。再按提前引爆。",
            "移动后再按放置星点，三点围成三角引来落星。",
            "点亮灯火，伤敌并庇护友军。领地人口增强护盾。"};
    static String fmt(double d){
        return String.format(Locale.ROOT,"%.2f",d).replaceFirst("\\.?0+$","");
    }
    private String stat(String k){return sheet.contains(k)?fmt(sheet.getDouble(k)):"—";}
    private String boost(String k){return sheet.contains(k)?(sheet.getDouble(k)>=0?"+":"")+fmt(sheet.getDouble(k)*100)+"%":"—";}
    private String clip(String s,int width){
        if(font.width(s)<=width)return s;
        return font.plainSubstrByWidth(s,Math.max(0,width-font.width("…")))+"…";
    }
    private void say(GuiGraphics g,String s,int a,int b,int color){g.drawString(font,s,a,b,color,false);}
    private void right(GuiGraphics g,String s,int edge,int top,int color){say(g,s,edge-font.width(s),top,color);}
    private void center(GuiGraphics g,String s,int mid,int top,int color){say(g,s,mid-font.width(s)/2,top,color);}
    private void fit(GuiGraphics g,String s,int a,int b,int span,int color){
        String cut=clip(s,span);
        say(g,cut,a,b,color);
        if(!cut.equals(s)&&over(a,b,span,11))hover=s;
    }
    private boolean over(int a,int b,int wid,int ht){return mx>=a&&my>=b&&mx<a+wid&&my<b+ht;}
    private void hit(int a,int b,int wid,int ht,Runnable action){if(action!=null)targets.add(new Target(a,b,wid,ht,action));}
    private void box(GuiGraphics g,int a,int b,int wid,int ht,int edge,int fill){
        g.fill(a+1,b,a+wid-1,b+ht,edge);g.fill(a,b+1,a+wid,b+ht-1,edge);
        g.fill(a+1,b+1,a+wid-1,b+ht-1,fill);
    }
    private void button(GuiGraphics g,String label,int a,int b,int wid,int ht,boolean prime,Runnable action){
        boolean on=action!=null,hot=on&&over(a,b,wid,ht);
        box(g,a,b,wid,ht,hot?PAPER:prime&&on?GOLD:EDGE,prime&&on?(hot?0xFFFFE1A1:0xFFECC07E):hot?0xFF384561:SLATE);
        if(prime&&on)g.fill(a+2,b+ht-2,a+wid-2,b+ht-1,BRASS);
        center(g,label,a+wid/2,b+(ht-8)/2,!on?MUTED:prime?NIGHT:PAPER);
        hit(a,b,wid,ht,action);
    }
    private void image(GuiGraphics g,String path,int a,int b,int wid,int ht){
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(ResourceLocation.fromNamespaceAndPath("mcc","textures/gui/"+path+".png"),a,b,0f,0f,wid,ht,wid,ht);
        RenderSystem.disableBlend();
    }
    private void sprite(GuiGraphics g,String path,int a,int b,int size){image(g,path,a,b,size,size);}
    private void icon(GuiGraphics g,String type,int n,int a,int b,int size){
        String folder=switch(type){case "ult"->"ultimate";case "gf"->"gongfa";default->"identity";};
        sprite(g,folder+"/"+key(type,n),a,b,size);
    }
    private void diamond(GuiGraphics g,int a,int b,int r,int color){
        for(int i=-r;i<=r;i++)g.fill(a-r+Math.abs(i),b+i,a+r-Math.abs(i)+1,b+i+1,color);
    }
    private void bar(GuiGraphics g,int a,int b,int wid,double val,double cap,int color){
        g.fill(a,b,a+wid,b+5,0xFF070D1D);
        int fill=(int)Math.round((wid-2)*Math.clamp(cap<=0?0:val/cap,0,1));
        g.fill(a+1,b+1,a+1+fill,b+4,color);
        g.fill(a+1,b+1,a+1+fill,b+2,0x50FFFFFF);
    }
    private void pair(GuiGraphics g,int a,int b,int wid,String k,String v,int color){
        if(font.width(k)+font.width(v)+2>wid){
            fit(g,k,a,b,Math.max(0,wid-3-font.width(v)),DIM);
            if(over(a,b,wid,10))hover=k+"  "+v;
        }else say(g,k,a,b,DIM);
        right(g,v,a+wid,b,color);
    }
    private void frame(GuiGraphics g){
        int r=x+w,b=y+h;
        g.fill(x-2,y+4,r+3,b+4,0x66020713);
        box(g,x,y,w,h,BRASS,NIGHT);
        g.fillGradient(x+2,y+2,r-2,b-2,0xFF1B2038,0xFF101528);
        g.fillGradient(x+2,y+2,r-2,y+31,0xFF28314C,0xFF1C243C);
        g.fill(x+3,y+30,r-3,y+31,EDGE);
        g.fill(x+10,b-33,r-10,b-32,EDGE);
        for(int a:new int[]{x+3,r-4})for(int z:new int[]{y+3,b-4}){
            int sx=a==x+3?1:-1,sy=z==y+3?1:-1;
            g.fill(a,z,a+sx*10+1,z+1,BRASS); g.fill(a,z,a+1,z+sy*10+1,BRASS);
            diamond(g,a,z,2,GOLD);
        }
        diamond(g,x+17,y+16,7,BRASS);diamond(g,x+17,y+16,6,NIGHT);diamond(g,x+17,y+16,3,GOLD);
        say(g,editing()?"重选":creating?"启程":"角色志",x+30,y+12,GOLD);
        String[] labels=creating?ONBOARD:TABS;
        int tw=Math.min(80,(w-108)/labels.length),left=x+(w-tw*labels.length+40)/2;
        for(int i=0;i<labels.length;i++){
            int k=i,a=left+tw*i;
            if(locked(k)){center(g,labels[i]+" · 保留",a+tw/2,y+12,MUTED);continue;}
            boolean selected=(tab==5?4:tab==6?0:tab)==i;
            if(selected||over(a,y+3,tw,27))g.fillGradient(a,y+3,a+tw,y+30,0x00FFD090,selected?0x24FFD090:0x1425CCEF);
            if(selected){
                g.fill(a+3,y+29,a+tw-3,y+31,GOLD);
                diamond(g,a+tw/2,y+30,2,GOLD);
            }
            if(creating)center(g,(i+1)+"  "+labels[i],a+tw/2,y+12,selected?GOLD:DIM);
            else{
                sprite(g,"nav/"+NAV[i],a+tw/2-20,y+8,16);
                say(g,labels[i],a+tw/2,y+12,selected?GOLD:PAPER);
            }
            hit(a,y+3,tw,27,()->change(k));
        }
        if(!creating||editing()){
            int cx=r-17,cy=y+16;
            boolean hot=over(cx-9,cy-9,18,18);
            for(int i=-3;i<=3;i++)for(int d:new int[]{-1,1})g.fill(cx+i,cy+i*d,cx+i+2,cy+i*d+1,hot?WARN:DIM);
            hit(cx-9,cy-9,18,18,this::onClose);
        }
    }
    @Override public void tick(){
        if(noteTime>0)noteTime--;
        if(!creating&&minecraft.screen==this&&++refresh>=(tab==4||tab==5?20:40)){
            refresh=0;
            request("sheet");
        }
    }
    private void request(String cmd){
        if(minecraft!=null&&minecraft.getConnection()!=null)minecraft.getConnection().sendCommand("mcc "+cmd);
    }
    @Override public void render(GuiGraphics g,int px,int py,float partialTick){
        targets.clear();hover="";
        scale=Math.min(1f,Math.min(width/400f,height/254f));
        if(width>=1120&&height>=676)scale=Math.min(width/560,height/338);
        int sw=Math.round(width/scale),sh=Math.round(height/scale);
        w=Math.min(548,sw-12);h=Math.min(322,sh-12);x=(sw-w)/2;y=(sh-h)/2;
        mx=(int)(px/scale);my=(int)(py/scale);
        g.pose().pushPose();
        try{
            g.pose().scale(scale,scale,1);
            g.fillGradient(0,0,sw,sh,0x9B080B18,0xCB060918);
            frame(g);
            int top=y+40,area=h-81;
            if(creating)embark(g,top,area);
            else if(tab==0)home(g,top,area);
            else if(!creating&&tab==4)stats(g,top,area);
            else if(!creating&&tab>=5)ledger(g,top,area);
            else browse(g,top,area);
            footer(g);
            if(noteTime>0){
                int tw=Math.min(w-20,font.width(note)+20);
                int ny=y>=23?y-22:y+6;
                box(g,x+(w-tw)/2,ny,tw,19,TEAL,NIGHT);
                center(g,clip(note,tw-10),x+w/2,ny+6,TEAL);
            }
            if(!hover.isEmpty()){
                int tw=Math.min(204,font.width(hover)+12);
                var lines=font.split(Component.literal(hover),tw-12);
                int th=lines.size()*12+8,tx=Math.clamp(mx+9,3,sw-tw-4),ty=my+th+14>sh?my-th-5:my+12;
                g.pose().pushPose();g.pose().translate(0,0,500);
                box(g,tx,ty,tw,th,BRASS,0xFF101527);
                for(int i=0;i<lines.size();i++)g.drawString(font,lines.get(i),tx+6,ty+5+i*12,PAPER,false);
                g.pose().popPose();
            }
        }finally{g.pose().popPose();}
    }

    private String weapon(){
        var stack=minecraft.player.getMainHandItem();
        return stack.isEmpty()?"空手":stack.getHoverName().getString();
    }
    private long remaining(int slot){
        if(snapshotTick==0||minecraft.level==null)return 0;
        return Math.max(0,(sheet.getLong("wait"+slot)-Math.max(0,minecraft.level.getGameTime()-snapshotTick)+19)/20);
    }
    private void home(GuiGraphics g,int top,int area){
        int left=x+13,side=(w-38)/3,l=left+side+13,r=x+w-14,span=r-l;
        int ph=area-68;
        box(g,left,top,side,area,EDGE,NIGHT);
        image(g,"portrait/valley",left+1,top+1,side-2,ph);
        int mid=left+side/2;
        // Keep the owner's skin, armour and held item. Use the same renderer as the vanilla inventory.
        int base=top+(int)(ph*.91),size=(int)(ph*.406);
        net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(
                g,left+1,top+1,left+side-1,base*2-top-1-Math.round(size*minecraft.player.getBbHeight()),
                size,0,mid+Math.clamp((mx-mid)*.15f,-28f,28f),top+ph*.39f,minecraft.player);
        int yy=top+ph+1;
        g.fill(left+1,yy,left+side-1,yy+1,BRASS);
        center(g,clip(minecraft.player.getGameProfile().getName(),side-10),mid,yy+7,GOLD);
        for(int i=0;i<2;i++){
            int z=yy+20+21*i,n=i==0?origin:start;
            hit(left,z,side,21,()->change(6));
            String type=i==0?"origin":"start";
            if(over(left,z,side,21)){
                g.fill(left+2,z,left+side-2,z+21,SLATE);hover=i==0?"点击查看命格数值":"起始装备 · "+KIT[start];
            }
            icon(g,type,n,left+7,z,20);
            say(g,i==0?"命格":"出身",left+31,z+6,MUTED);
            fit(g,name(type,n),left+55,z+6,side-60,PAPER);
        }
        int col=(span-12)/2;
        var player=minecraft.player;
        pair(g,l,top+2,col,"生命",fmt(player.getHealth())+" / "+fmt(player.getMaxHealth()),0xFFFFA3A0);
        pair(g,r-col,top+2,col,"法力",stat("mana")+" / "+stat("cap"),SKY);
        bar(g,l,top+16,col,player.getHealth(),player.getMaxHealth(),0xFFDF6377);
        bar(g,r-col,top+16,col,sheet.getDouble("mana"),sheet.getDouble("cap"),0xFF619CFA);
        int info=area>=200?34:27;
        say(g,"修为 "+fmt(data.getDouble("rank")),l,top+info,GOLD);
        say(g,"性 "+data.getInt("xing")+"   命 "+data.getInt("ming"),l+span/3,top+info,PAPER);
        right(g,"详细属性  >",r,top+info,over(r-65,top+info-4,65,18)?PAPER:TEAL);
        hit(l,top+info-5,span,19,()->change(4));
        int head=top+info+(area>=200?23:16);
        g.fill(l,head,r,head+1,EDGE);
        say(g,"当前配装",l,head+8,GOLD);
        right(g,"点击下方槽位更换",r,head+8,MUTED);
        int startY=head+23,step=(top+area-startY)/3;
        for(int p=1;p<=3;p++){
            final int page=p;
            int z=startY+(p-1)*step,ht=step-3,num=slots(p);
            int gutter=span>260?42:30;
            say(g,TABS[p],l+1,z+ht/2-4,MUTED);
            for(int s=1;s<=num;s++){
                final int slot=s;
                int cw=(span-gutter+3)/num-3,xx=l+gutter+(cw+3)*(s-1);
                boolean hot=over(xx,z,cw,ht);
                String id=equipped(p,s);
                boolean empty=id.isEmpty();
                g.fillGradient(xx,z,xx+cw,z+ht,hot?0xFF35425C:0xFF252F4B,hot?0xFF2C3853:0xFF202741);
                g.fill(xx,z,xx+2,z+ht,empty?EDGE:p==1?GOLD:p==2?SKY:MAUVE);
                int dim=Math.min(ht-4,32),at=xx+dim+10;
                if(empty)center(g,"+",xx+dim/2+6,z+ht/2-4,MUTED);
                else icon(g,KIND[p],Integer.parseInt(id.substring(id.lastIndexOf('_')+1)),xx+5,z+(ht-dim)/2,dim);
                String detail="";
                if(!empty){
                    if(p==1)detail=REALM[Math.clamp(data.getInt(id.substring(4)),0,5)]+"  ·  "+PracticeInfo.effect(Integer.parseInt(id.substring(7)),data.getInt(id.substring(4))).replace('\n',' ');
                    else if(p==2){
                        int n=number(id,12);var card=sheet.getCompound("art"+n);
                        detail=binding(s==1?"first":"second")+" 键"+(card.isEmpty()?"":"   威力 "+fmt(card.getDouble("power"))+"   "+
                                (remaining(s)>0?"剩余 "+remaining(s):"冷却 "+fmt(card.getDouble("cd")))+" 秒");
                    }else detail=HeritageNumbers.legacy(number(id,12)).replace('\n',' ');
                }
                boolean sub=ht>=31&&!empty;
                fit(g,empty?"选择"+TABS[p]:name(id),at,z+ht/2-(sub?11:4),cw-dim-24,hot?GOLD:empty?MUTED:PAPER);
                if(sub){
                    String brief=num==1?detail:switch(p){
                        case 1->REALM[Math.clamp(data.getInt(id.substring(4)),0,5)];
                        case 2->binding(s==1?"first":"second")+" 键"+(remaining(s)>0?"  "+remaining(s)+"s":"");
                        default->"传承 "+s;
                    };
                    fit(g,brief,at,z+ht/2+3,cw-dim-24,DIM);
                }
                right(g,">",xx+cw-5,z+ht/2-4,hot?GOLD:MUTED);
                if(hot&&!detail.isEmpty()&&(!sub||font.width(detail)>cw-dim-24))hover=name(id)+"  "+detail;
                hit(xx,z,cw,ht,()->{change(page);if(!id.isEmpty())select(Integer.parseInt(id.substring(id.lastIndexOf('_')+1)));preferred=slot;});
            }
        }
    }
    private int preferred=1;
    private String xp(String k,String exp){
        int level=data.getInt(k);return level>=100?"圆满":fmt(data.getDouble(exp))+" / "+mcc.b.Cultivation.cost(level);
    }
    private void gear(GuiGraphics g,int a,int b,int span){
        for(int i=0;i<GEAR.length;i++){
            var stack=minecraft.player.getItemBySlot(GEAR[i]);
            int xx=a+22*i;
            boolean hot=over(xx,b,20,20);
            box(g,xx,b,20,20,hot?GOLD:EDGE,SLATE);
            if(stack.isEmpty())center(g,"-",xx+10,b+6,MUTED);
            else{
                g.renderItem(stack,xx+2,b+2);
                g.renderItemDecorations(font,stack,xx+2,b+2);
            }
            if(hot)hover=GEAR_LABEL[i]+"   "+(stack.isEmpty()?"空槽":stack.getHoverName().getString()+
                    (stack.isDamageableItem()?"   耐久 "+(stack.getMaxDamage()-stack.getDamageValue())+" / "+stack.getMaxDamage():""))+
                    (i==0?"\n"+sheet.getString("weaponDetail"):"");
        }
        fit(g,"主手  "+weapon(),a+138,b+6,span-138,DIM);
    }
    private void stats(GuiGraphics g,int top,int area){
        boolean pending=sheet.contains("closing");
        int l=x+14,r=x+w-14,col=(r-l-10)/2,banner=pending?42:area>200?37:26;
        int side=(r-l)/3;
        for(int i=0;i<3;i++){
            String label=i==0?"修为 "+fmt(data.getDouble("rank")):i==1?"性 "+data.getInt("xing"):"命 "+data.getInt("ming");
            String info=i==0?"奥义基础 "+stat("base"):i==1?xp("xing","xpX"):xp("ming","xpM");
            int a=l+i*side;
            pair(g,a+2,top+3,side-9,label,info,i==0?GOLD:i==1?SKY:TEAL);
            String k=i==1?"xing":"ming";
            int level=data.getInt(k);
            double frac=i==0?data.getDouble("rank")/100:level>=100?1:data.getDouble(i==1?"xpX":"xpM")/mcc.b.Cultivation.cost(level);
            bar(g,a+2,top+16,side-9,frac,1,i==0?GOLD:i==1?SKY:TEAL);
            if(over(a,top,side,banner))hover=i==0?"性与命中，较低的一项占修为的 75%，较高的一项占 25%。":i==1?"远射、施法和制作更易积累性经验。":"近战、采集和建造更易积累命经验。";
        }
        if(pending){
            long ticks=sheet.getLong("closing")-Math.max(0,minecraft.level.getGameTime()-snapshotTick);
            String text="本轮暂计    性 +"+stat("pendingX")+"    命 +"+stat("pendingM")+(sheet.getBoolean("matched")?"    含功法奖励":"");
            pair(g,l+2,top+26,r-l-12,text,ticks<=0?"结算中":(ticks+19)/20+" 秒后结算",TEAL);
            if(over(l,top+22,r-l,18))hover="每 60 秒分别取最高收益，重复同一动作不累加。两槽合计最多多给 1 点基础经验，较低项还可能获得追赶加成。";
        }
        String[][] rows={
            {"战斗","满蓄近战",origin==10?"禁用":stat("attack"),"攻击速度",stat("speed"),"建议修为",stat("gearRank"),"护甲",stat("defense")},
            {"体魄","生命上限",fmt(minecraft.player.getMaxHealth()),"护甲韧性",stat("tough"),"击退抗性",boost("resist"),"移速属性",stat("move")},
            {"施法","通用法强",boost("spell"),"回蓝加成",boost("regen"),"施法属性",boost("cast"),"冷却属性",boost("cdr")},
            {"专精","火焰",boost("fire"),"冰霜",boost("ice"),"雷霆",boost("shock"),"召唤伤害",boost("summon")}
        };
        int block=(area-banner)/2;
        for(int j=0;j<4;j++){
            int a=l+(j%2)*(col+10),b=top+banner+(j/2)*block;
            g.fillGradient(a,b,a+col,b+block-4,SLATE,0x44202841);
            sprite(g,new String[]{"nav/art","effect/guard","nav/book","effect/shock"}[j],a+5,b+2,16);
            say(g,rows[j][0],a+25,b+6,GOLD);
            int dh=(block-24)/2;
            for(int k=0;k<4;k++){
                int xx=a+7+(k%2)*(col/2),yy=b+21+(k/2)*dh;
                pair(g,xx,yy+(dh-9)/2,col/2-14,rows[j][1+2*k],rows[j][2+2*k],PAPER);
            }
            if(over(a,b,col,block-4))hover=switch(j){
                case 0->(origin==10?"天眷不能进行物理普攻。":"满蓄近战是主手参考值，未计命格转化、附魔与目标减伤。")+"\n"+sheet.getString("weaponDetail");
                case 1->"护甲韧性影响对重击的防护。移动速度显示游戏属性原值。";
                case 2->"显示铁魔法属性相对基础值的加成。每招的冷却秒数见奥义页。";
                default->"其他法强加成   神圣 "+boost("holy")+"   鲜血 "+boost("blood")+"   末影 "+boost("ender");
            };
        }
    }
    private boolean modifiedOnly;
    private int statIndex,statStart;
    private String statId="";
    private List<CompoundTag> shownStats=List.of();
    private void selectStat(int index){
        if(shownStats.isEmpty())return;
        statIndex=Math.clamp(index,0,shownStats.size()-1);
        statId=shownStats.get(statIndex).getString("id");scroll=0;
    }
    private void shiftStat(int direction){
        selectStat(statIndex+direction);
    }
    private static final Map<String,String> LABELS=Map.ofEntries(
            Map.entry("generic.attack_damage","攻击伤害"),Map.entry("generic.attack_speed","攻击速度"),
            Map.entry("generic.movement_speed","移动速度"),Map.entry("generic.max_health","生命上限"),
            Map.entry("generic.armor","护甲"),Map.entry("generic.armor_toughness","护甲韧性"),
            Map.entry("generic.knockback_resistance","击退抗性"),Map.entry("max_mana","最大法力"),
            Map.entry("mana_regen","法力回复"),Map.entry("spell_power","通用法强"),
            Map.entry("cooldown_reduction","法术冷却缩减"),Map.entry("cast_time_reduction","施法加速"),
            Map.entry("summon_damage","召唤伤害"));
    private String attrLabel(CompoundTag row){
        String key=row.getString("key"),path=row.getString("id").split(":",2)[1];
        String text=Component.translatable(key).getString();
        return LABELS.getOrDefault(path,text.equals(key)?path:text);
    }
    private int order(CompoundTag row){
        String id=row.getString("id");
        if(id.equals("minecraft:generic.attack_damage"))return 0;
        if(id.equals("minecraft:generic.attack_speed"))return 1;
        if(id.equals("minecraft:generic.max_health"))return 2;
        if(id.endsWith(":max_mana"))return 3;
        if(id.endsWith(":spell_power"))return 4;
        if(!row.getList("mods",10).isEmpty())return 5;
        return id.startsWith("minecraft:")?6:7;
    }
    private void rebuildStats(){
        var values=sheet.getList("attributes",10);
        var sorted=new ArrayList<CompoundTag>();
        for(int i=0;i<values.size();i++){
            var row=values.getCompound(i);
            if(!modifiedOnly||!row.getList("mods",10).isEmpty())sorted.add(row);
        }
        sorted.sort(Comparator.comparingInt(this::order).thenComparing(v->v.getString("id")));
        shownStats=sorted;
        statIndex=0;
        for(int k=0;k<sorted.size();k++)if(sorted.get(k).getString("id").equals(statId)){statIndex=k;break;}
    }
    private static String precise(double v){
        if(v==0)return "0";
        if(Math.abs(v)<0.00001)return String.format(Locale.ROOT,"%.3g",v);
        return String.format(Locale.ROOT,"%.5f",v).replaceFirst("\\.?0+$","");
    }
    private String source(CompoundTag m){
        String slot=m.getString("slot"),id=m.getString("id");
        if(id.startsWith("mcc:gear/"))return "装备与套装";
        if(id.startsWith("mcc:mastery/gf_"))return "精研 · "+name("mcc:"+id.substring(id.indexOf('/')+1));
        if(id.startsWith("mcc:practice/gf_"))return "功法 · "+name("mcc:"+id.substring(id.indexOf('/')+1));
        for(int k=0;k<GEAR.length;k++)if(GEAR[k].name().equals(slot)){
            var stack=minecraft.player.getItemBySlot(GEAR[k]);
            return GEAR_LABEL[k]+" · "+stack.getHoverName().getString();
        }
        return switch(id){
            case "mcc:cultivation"->"性命修为";
            case "minecraft:base_attack_damage","minecraft:base_attack_speed"->"主手 · "+weapon();
            default->id;
        };
    }
    private void numberLines(CompoundTag row){
        var mods=row.getList("mods",10);
        line(row.getString("id"),MUTED);
        line("基础值 "+precise(row.getDouble("base"))+"     当前值 "+precise(row.getDouble("actual")),GOLD);
        if(mods.isEmpty())line("没有额外属性修正。",DIM);
        else{
            line("生效来源   "+mods.size()+" 项",TEAL);
            for(String op:List.of("ADD_VALUE","ADD_MULTIPLIED_BASE","ADD_MULTIPLIED_TOTAL")){
                for(int i=0;i<mods.size();i++){
                    var m=mods.getCompound(i);
                    if(!op.equals(m.getString("op")))continue;
                    double amount=m.getDouble("amount");
                    String value=switch(op){
                        case "ADD_MULTIPLIED_BASE"->"基数 "+(amount>=0?"+":"")+precise(amount*100)+"%";
                        case "ADD_MULTIPLIED_TOTAL"->"总值 ×"+precise(1+amount);
                        default->(amount>=0?"+":"")+precise(amount);
                    };
                    line(source(m)+"    "+value,PAPER);
                }
            }
        }
        if(row.getString("id").equals("minecraft:generic.attack_damage")){
            line("主手与修为    满蓄近战参考",TEAL);
            line("武器基础 "+stat("raw")+"    发挥 "+fmt(sheet.getDouble("factor")*100)+"%",PAPER);
            double r=data.getDouble("rank");
            line("建议修为 "+stat("gearRank")+"    当前修为 "+fmt(r),PAPER);
            line("修为附加 +"+precise(.04*r)+"    再增幅 "+precise(r*.3)+"%",PAPER);
            line(origin==10?"天眷不能进行物理普攻。":"满蓄近战 "+stat("attack")+"，未计命格转化、附魔、药水与目标减伤。",GOLD);
            line(sheet.getString("weaponDetail"),TEAL);
        }else if(row.getString("id").startsWith("irons_spellbooks:")){
            if(origin==1)line("天厌的法力为 0。这里显示转换前的属性。",WARN);
            line("这是铁魔法的属性原值。总倍率 1 表示 100%，具体奥义另有折算。",DIM);
        }
        if(!mods.isEmpty())line("先加固定值，再按基数加成，最后逐项乘算。实际值还会受属性上下限影响。",MUTED);
    }
    private void ledger(GuiGraphics g,int top,int area){
        int left=x+14,r=x+w-14,side=(w-40)*4/10;
        detailX=left+side+12;
        g.fill(detailX-6,top,detailX-5,top+area,EDGE);
        body.clear();bodyWidth=r-detailX-11;
        if(tab==6){
            int size=Math.min(84,area/3);
            image(g,"portrait/valley",left,top,side,area);
            g.fill(left,top,left+side,top+area,0x660C1026);
            int mid=left+side/2;
            icon(g,"origin",origin,mid-size/2,top+area/2-size/2-12,size);
            center(g,name("origin",origin),mid,top+area/2+size/2-4,GOLD);
            center(g,MOTTO[origin],mid,top+area/2+size/2+12,PAPER);
            line("先天命格   ·   "+name("origin",origin),GOLD);
            line(HeritageNumbers.origin(origin),PAPER);
            line("功法 "+slots(1)+"    奥义 "+slots(2)+"    传承 "+slots(3),TEAL);
            line("出身   ·   "+name("start",start),GOLD);
            line(KIT[start],PAPER);
            drawBody(g,detailX,top,r-detailX,area);
            return;
        }
        int count=shownStats.size();
        if(count==0){
            say(g,modifiedOnly?"当前没有额外修正":"正在读取属性…",left,top+8,GOLD);
            return;
        }
        int rows=Math.min(count,(area-20)/20);
        statStart=Math.clamp(statStart,Math.max(0,statIndex-rows+1),Math.min(statIndex,count-rows));
        say(g,modifiedOnly?"有修正的属性":"角色全部属性",left+2,top+2,GOLD);
        right(g,(statIndex+1)+" / "+count,left+side-5,top+2,DIM);
        int height=(area-20)/rows;
        for(int i=0;i<rows;i++){
            int k=i+statStart,z=top+20+i*height;
            var item=shownStats.get(k);
            boolean on=over(left,z,side-7,height-1),sel=k==statIndex;
            g.fill(left,z,left+side-7,z+height-1,sel?0xFF413E50:on?0xFF313D57:i%2==0?SLATE:0xFF1B223A);
            if(sel)g.fill(left,z,left+2,z+height-1,GOLD);
            int yy=z+(height-9)/2;
            String v=precise(item.getDouble("actual"));
            fit(g,attrLabel(item),left+6,yy,side-26-font.width(v),sel?GOLD:PAPER);
            right(g,v,left+side-12,yy,item.getList("mods",10).isEmpty()?DIM:TEAL);
            hit(left,z,side-7,height-1,()->selectStat(k));
        }
        if(count>rows){
            rail(g,left+side-3,top+20,area-20,statStart,count-rows,rows);
            hit(left+side-7,top+20,8,area-20,()->selectStat((my-top-20)*count/(area-20)));
        }
        var chosen=shownStats.get(statIndex);
        line(attrLabel(chosen),GOLD);
        numberLines(chosen);
        if(!sheet.getString("outfit").isBlank()){
            for(String s:sheet.getString("outfit").split("\n"))
                line(s,s.startsWith("已启用")?TEAL:s.startsWith("未达成")?MUTED:s.startsWith("远征装备")?GOLD:DIM);
        }
        drawBody(g,detailX,top,r-detailX,area);
    }


    private void damage(int n,CompoundTag c){
        double u=c.getDouble("power");
        if(n==1&&!sheet.getBoolean("sword"))line("仅预览，主手需持剑。",WARN);
        if(n==4&&!sheet.getBoolean("bow"))line("仅预览，需主手持弓或弩。",WARN);
        else if(n==4&&!c.getBoolean("magic")&&!sheet.getBoolean("hasArrow"))line("仅预览，实箭需要 1 支普通箭。",WARN);
        line("单体伤害预估   ·   未计目标减伤",GOLD);
        switch(n){
            case 1->{
                double crit=1.5+.1*c.getInt("crit");
                line("快拔 "+fmt(UltimateRules.line(u,0))+"    过蓄 "+fmt(UltimateRules.line(u,2)),PAPER);
                line("完美拔刀 "+fmt(UltimateRules.line(u,.9,origin==4,crit))+"    暴击倍率 ×"+fmt(crit),TEAL);
                line("持剑蓄力 0.8～"+(origin==4?"1.25":"1.1")+" 秒松手。最多前进 12 格，选中 8 名敌人。",PAPER);
                line("松键后闪避 0.2 秒，松键后 0.35 秒结算。",PAPER);
            }
            case 2->{
                line("横扫 "+fmt(2.4*u)+"    践踏 "+fmt(1.8*u)+"    终击 "+fmt(5.6*u),PAPER);
                line("6 次横扫加终击   "+fmt(UltimateRules.giant(u,6,0,true)),TEAL);
                line("持续 8 秒，减伤 35%。横扫 9 格、践踏 6 格，共用 6 次出手，间隔 1.1 秒。终击半径 6 格。",PAPER);
            }
            case 3->{
                double speed=sheet.getDouble("speed");
                int hits=(int)Math.round((UltimateRules.flurry(1,speed)-3.2)/.8);
                line("每斩 "+fmt(.8*u)+"    收尾 "+fmt(3.2*u),PAPER);
                line("攻速 "+fmt(speed)+"    "+hits+" 斩加收尾   "+fmt(UltimateRules.flurry(u,speed)),TEAL);
                line("基础 6 斩。攻速达到 1.8、2、2.2、2.4 时各多 1 斩。2.4 秒内分 4 批结算，期间减伤 60%。",PAPER);
            }
            case 4->{
                line("快射 "+fmt(2*u)+"    满蓄 "+fmt(4*u)+"    延爆 "+fmt(2*u),PAPER);
                line("满蓄近射 "+fmt(UltimateRules.arrow(u,1.5,0,0))+"    40 格全中 "+fmt(UltimateRules.arrow(u,1.5,40,40)),TEAL);
                line("1.5 秒满蓄，0.5 秒后延爆。穿透与延爆各自按距离每 10 格增伤 10%，最多 +40%。射程 96 格，最多 8 个目标。",PAPER);
                line(c.getBoolean("magic")?"本次按法箭估算。":"实箭消耗 1 支普通箭。固定按弓 6、弩 9 折算加成，已计入威力。",SKY);
            }
            case 5->{
                line("机炮 "+fmt(.8*u)+"    肩炮 "+fmt(4*u)+"～"+fmt(6.4*u),PAPER);
                line("两轮各 4 发机炮加满标记肩炮   "+fmt(19.2*u),TEAL);
                line("8 秒内减伤 25%。动力 100，机炮消耗 5，肩炮 30，间隔 0.4 秒。射程 48 格，爆炸半径 4 格。",PAPER);
                line("机炮每命中同一目标一次，肩炮对其增伤 "+fmt(.6*u)+"，最多 4 层。",PAPER);
            }
            case 6->{
                int kinds=c.getInt("kinds");
                double per=UltimateRules.swordHits(u,kinds,1,0,false);
                line("每轮集火 "+fmt(per)+"    分散 "+fmt(per*.65),PAPER);
                line("巨剑 "+fmt(3.5*per)+"    剑谱 "+kinds+" / 28",PAPER);
                line("四轮集火加巨剑   "+fmt(UltimateRules.swords(u,kinds)),TEAL);
                line("分散四轮加巨剑   "+fmt(UltimateRules.swordHits(u,kinds,0,4,true)),SKY);
                line("剑谱每种独立增伤 1%，已计入上方数字。36 格内每轮每敌至多命中一次，分散最多 5 目标。巨剑半径 5 格。",PAPER);
                if(kinds<3)line("需先登记至少 3 种剑。",WARN);
            }
            case 7->{
                line("穿梭 "+fmt(1.5*u)+"    雷柱 "+fmt(5*u),PAPER);
                line("两击加雷柱 "+fmt(UltimateRules.thunder(u,2,false,true))+"    潮湿 "+fmt(UltimateRules.thunder(u,2,true,true)),TEAL);
                line("5 秒内穿梭 3 次，同一敌人至多吃 2 次穿梭伤害。雷柱半径 5 格。水中或潮湿加伤只结算一次。",PAPER);
            }
            case 8->{
                line("起手 "+fmt(1.5*u)+"    碎冰 "+fmt(3*u)+"～"+fmt(4.5*u),PAPER);
                line("早碎 "+fmt(UltimateRules.ice(u,.9,false,false))+"    预冻早碎 "+fmt(UltimateRules.ice(u,.9,true,false)),TEAL);
                line("0.8 秒后锁定 10 格内至多 16 个目标。锁定后 1 秒内再按可早碎，施放后 1.3 秒起结算，1.8 秒截止。原本冻结或在水中额外 +"+fmt(u)+"，两者不叠加。",PAPER);
            }
            case 9->{
                int count=Math.clamp(sheet.getInt("souls"),0,3);
                line("每轮 "+fmt(1.5*u)+"    鬼将 "+fmt((2.5+.8*count)*u),PAPER);
                line("当前 "+count+" 魂全中 "+fmt(UltimateRules.spirits(u,count))+"    满魂 "+fmt(UltimateRules.spirits(u,3)),TEAL);
                line("3 轮冲锋，5 秒时鬼将收尾。消耗至多 3 魂，每魂为鬼将增加 "+fmt(.8*u)+" 伤害。前方长 24 格，宽 10 格。",PAPER);
            }
            case 10->{
                double mana=sheet.getDouble("manaExtra");
                line("每秒 "+fmt(u)+"    终爆基础 "+fmt(4*u),PAPER);
                line("持续 3 秒全中 "+fmt(UltimateRules.abyss(u,3,0,mana))+"    满层 "+fmt(UltimateRules.abyss(u,3,12,mana)),TEAL);
                line("当前额外法力上限 "+fmt(mana)+"。每满 100 点或每吸收 4 枚飞弹加 1 层，合计最多 3 层。每层终爆增伤 "+fmt(.5*u)+"。",PAPER);
                line("投放距离 28 格，吸引半径 10 格，终爆半径 7 格。提前引爆会失去剩余持续伤害。",PAPER);
            }
            case 11->{
                line("每轮落星 "+fmt(.75*u)+"    共 4 轮",PAPER);
                line("未闭合合计 "+fmt(UltimateRules.stars(u,false))+"    闭合 "+fmt(UltimateRules.stars(u,true)),TEAL);
                line("领域半径 12 格，每 2 秒落星。8 秒内放出相距至少 4 格的 3 个不共线星点，闭合轰击最晚到 9.5 秒。",PAPER);
                line("闭合轰击 3 次，每次 "+fmt(2*u)+"。否则收尾一次 "+fmt(3*u)+"。",PAPER);
            }
            case 12->{
                int pop=Math.max(0,data.getInt("population"));
                double scale=1+c.getDouble("support");
                line("起手 "+fmt(UltimateRules.lanternDamage(u))+"    范围 14 格，至多保护 16 人",PAPER);
                line("人口 "+pop+"    初始护盾 "+fmt(100*scale*UltimateRules.shield(pop))+"%    减伤 15%",TEAL);
                line("每 2 秒回复 "+fmt(5*scale)+"%，共 4 次。转为守望后，每次剩余治疗换成 "+fmt(4*scale)+"% 护盾。按受益者生命上限计算，天眷按等效生命。",PAPER);
                line("基础护盾 20%，人口达到 5、12、24、40 时各提升 2 个百分点。",PAPER);
            }
        }
        line("消耗与判定",GOLD);
        line(c.getString("detail"),PAPER);
        line("计算依据",GOLD);
        line("基础威力 "+stat("base")+"    加成 "+fmt(Math.min(1,c.getDouble("gains"))*100)+"%    结算基数 "+precise(u),PAPER);
        line("原冷却 "+c.getInt("baseCD")+" 秒    折减 "+fmt(100*Math.min(.25,c.getDouble("cuts")))+"%    公共间隔 3 秒",PAPER);
        line("按未取整的基数估算。未计额外触发、目标防御、无敌帧或走出范围。",DIM);
    }


    private static final String[] TRADE={"","伐木","耕作","锻造","机械","施法","航行","弓术"};
    private static final String[] INNATE={"","绝灵之躯，化法为力","以丰沛法力灌注术式","交战积蓄星辉，缺蓝时回补","精准放箭，举盾反击",
            "小术轮转，接连施放","缔结本命，余音再战","借命六秒，击杀还阳","可同时装备两种传承","双功法，双奥义","以法力为命，耗尽即死"};

    private void heading(GuiGraphics g,String s,int left,int top,int width,int tint){
        float zoom=Math.min(1.5f,(float)width/Math.max(1,font.width(s)));
        g.pose().pushPose();
        g.pose().translate(left,top,0);
        g.pose().scale(zoom,zoom,1);
        g.drawString(font,s,0,0,tint,true);
        g.pose().popPose();
    }
    // The emblem and the valley belong to the same player pack as the character sheet.
    private void emblem(GuiGraphics g,int a,int top,int span,int ht){
        boolean kit=tab==0;
        int size=Math.min(ht-12,span/3),px=a+9,py=top+(ht-size)/2,tx=px+size+17;
        int available=a+span-tx-6;
        box(g,a,top,span,ht,EDGE,NIGHT);
        image(g,"portrait/valley",a+1,top+1,(ht-2)*180/154,ht-2);
        int end=a+1+(ht-2)*180/154;
        g.fill(a+1,top+1,end,top+ht-1,0x440B142A);
        for(int i=0;i<32;i++){
            int alpha=(i+1)*255/32;
            g.fill(end-32+i,top+1,end-31+i,top+ht-1,(alpha<<24)|0x101427);
        }
        icon(g,kind(),current(),px,py,size);
        int mid=top+ht/2;
        heading(g,name(kind(),current()),tx,mid-18,available,PAPER);
        String text=kit?INDEX.items.get(id("start",start)).getAsJsonArray("items").get(0).getAsJsonObject().get("customName").getAsString():MOTTO[origin];
        fit(g,(kit?"信物  ":"")+text,tx,mid+7,available,GOLD);
        g.fill(a+1,top+ht-1,a+span-1,top+ht,BRASS);
    }

    private void embark(GuiGraphics g,int top,int area){
        int a=x+13,side=(w-40)*4/10,r=x+w-13;
        detailX=a+side+14;
        int l=detailX,span=r-l;
        if(tab==2){passage(g,a,top,side,l,span,area);return;}
        boolean kit=tab==0;
        capacity=kit?7:10;
        say(g,kit?"选择你的出身":"选择先天命格",a+1,top+2,GOLD);
        right(g,String.format(Locale.ROOT,"%02d / %02d",current(),capacity),a+side,top+2,MUTED);
        int cols=kit?1:2,rows=capacity/cols,step=(side+4)/cols;
        for(int n=1;n<=capacity;n++){
            int k=n,col=(n-1)%cols,row=(n-1)/cols;
            int xx=a+col*step,yy=top+17+row*(area-14)/rows;
            int wid=step-4,ht=top+17+(row+1)*(area-14)/rows-yy-3;
            boolean sel=n==current(),hot=over(xx,yy,wid,ht);
            g.fillGradient(xx,yy,xx+wid,yy+ht,sel?0xFF4B4351:hot?0xFF384561:0xFF29324E,sel?0xFF332D41:0xFF1D233A);
            if(sel){
                g.renderOutline(xx,yy,wid,ht,BRASS);
                g.fill(xx,yy,xx+2,yy+ht,GOLD);
                diamond(g,xx+1,yy+ht/2,2,GOLD);
            }
            int sz=Math.min(ht-4,kit?28:Math.min(32,wid-48)),yyMid=yy+ht/2;
            icon(g,kind(),n,xx+(kit?5:3),yyMid-sz/2,sz);
            int tx=xx+sz+(kit?9:5);
            fit(g,name(kind(),n),tx,yyMid-4,wid-(tx-xx)-3,sel?GOLD:PAPER);
            if(kit)right(g,TRADE[n],xx+wid-8,yyMid-4,sel?TEAL:MUTED);
            if(hot&&!sel)g.renderOutline(xx,yy,wid,ht,SKY);
            hit(xx,yy,wid,ht,()->select(k));
        }
        int bh=Math.min(94,area*37/100);
        emblem(g,l,top,span,bh);
        int base=top+bh+7;
        body.clear();bodyWidth=span-12;
        if(!kit){
            line(INNATE[origin],TEAL);
            if(start==5&&origin==1)line("你可以携带日志，但天厌无法施放飞弹。",WARN);
            line(HeritageNumbers.origin(origin),PAPER);
            line("功法 "+slots(1)+"    奥义 "+slots(2)+"    传承 "+slots(3),GOLD);
            drawBody(g,l,base,span,area+top-base);
            return;
        }
        var items=INDEX.items.get(id("start",start)).getAsJsonArray("items");
        if(area>=208&&span>=240){
            fit(g,items.get(0).getAsJsonObject().get("lore").getAsString(),l+1,base+1,span-4,DIM);
            base+=18;
        }
        pair(g,l+1,base+1,span-4,editing()?"初始装备预览":"随身行囊",editing()?"重选不补发":"144 格   /   7 个升级槽",GOLD);
        base+=14;
        String[] labels=StartGuide.gear(start,origin).split("\n");
        int row=Math.clamp((top+area-base-30)/3,17,23);
        for(int i=0;i<items.size();i++){
            var item=items.get(i).getAsJsonObject();
            var stack=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(item.get("item").getAsString())).getDefaultInstance();
            g.fill(l,base,r,base+row-1,0xA028324E);
            g.renderItem(stack,l+4,base+(row-16)/2);
            fit(g,i<labels.length?labels[i]:stack.getHoverName().getString(),l+26,base+(row-8)/2,span-31,PAPER);
            base+=row;
        }
        line(StartGuide.tip(start,origin),TEAL);
        drawBody(g,l,base+2,span,top+area-base-2);
    }

    private void passage(GuiGraphics g,int a,int top,int side,int l,int span,int area){
        int mid=a+side/2,ph=area-26;
        box(g,a,top,side,area,BRASS,NIGHT);
        image(g,"portrait/valley",a+1,top+1,side-2,ph);
        int size=Math.round(ph*.37f),base=top+Math.round(ph*.905f);
        net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(
                g,a+1,top+1,a+side-1,base*2-top-1-Math.round(size*minecraft.player.getBbHeight()),
                size,0,mid+Math.clamp((mx-mid)*.15f,-24f,24f),top+ph*.4f,minecraft.player);
        center(g,clip(minecraft.player.getGameProfile().getName(),side-10),mid,top+ph+9,GOLD);
        heading(g,editing()?"确认重选":"准备启程",l,top+2,span,PAPER);
        int ht=Math.min(55,(area-67)/2),baseY=top+24;
        for(int i=0;i<2;i++){
            int n=i==0?start:origin,ty=baseY+i*ht,k=i,sz=ht-13;
            String type=i==0?"start":"origin";
            boolean hot=!locked(k)&&over(l,ty,span,ht-4);
            box(g,l,ty,span,ht-4,hot?GOLD:EDGE,hot?0xFF34425F:SLATE);
            icon(g,type,n,l+5,ty+4,sz);
            int tx=l+sz+11;
            say(g,ONBOARD[i]+"   "+name(type,n),tx,ty+ht/2-12,GOLD);
            right(g,locked(k)?"保留":"重选  >",l+span-7,ty+ht/2-12,TEAL);
            fit(g,i==0&&n==6&&span<235?"附魔钓竿、橡木船、海盗帽":i==0?KIT[n]:INNATE[n],tx,ty+ht/2+2,span-sz-16,PAPER);
            hit(l,ty,span,ht-4,()->change(k));
        }
        body.clear();bodyWidth=span-10;
        if(origin==1)line(start==5?"天厌无法使用日志中的飞弹。可重选出身。":"天厌无法施法，只能使用武道和通用奥义。",WARN);
        if(origin==10)line("天眷以法力为命，无法修习武道。",WARN);
        if(editing()){
            line("保留物品、修为与已学内容。行囊和起装只发一次。",TEAL);
            if(!locked(1))line("不兼容的功法、奥义和传承会自动卸下。",PAPER);
        }else{
            line("打开行囊，取出装备",TEAL);
            line(StartGuide.tip(start,origin),PAPER);
            line("按 "+binding("menu")+" 查看功法和奥义。所有出身都能建城。",DIM);
        }
        int y0=baseY+ht*2+2;
        drawBody(g,l,y0,span,top+area-y0);
    }

    private void browse(GuiGraphics g,int top,int area){
        int left=x+13,side=(w-40)*4/10,edge=x+w-13;
        detailX=left+side+14;
        if(tab==2)grid(g,left,top,side,area);
        else catalog(g,left,top,side,area);
        g.fill(detailX-7,top,detailX-6,top+area,EDGE);
        detail(g,detailX+4,top,edge-detailX-4,area);
    }
    private void grid(GuiGraphics g,int left,int top,int side,int area){
        int cw=(side+3)/3,rh=(area+3)/4;
        capacity=12;
        for(int i=0;i<12;i++){
            int n=i+1,a=left+(i%3)*cw,b=top+(i/3)*rh,slot=assigned(n);
            boolean sel=current()==n,hot=over(a,b,cw-3,rh-3),locked=level(n)==0||forbidden(n);
            g.fillGradient(a,b,a+cw-3,b+rh-3,sel?0xFF575166:hot?0xFF35425F:0xFF282F4B,sel?0xFF30324A:0xFF1C223A);
            if(sel){
                g.renderOutline(a,b,cw-3,rh-3,GOLD);
                diamond(g,a+1,b+1,1,GOLD);diamond(g,a+cw-5,b+rh-5,1,GOLD);
            }
            int size=Math.min(38,rh-18),mid=a+(cw-3)/2;
            icon(g,"ult",n,mid-size/2,b+2,size);
            if(locked)g.fill(a+2,b+1,a+cw-5,b+rh-16,0x8820273D);
            if(slot>0||locked)sprite(g,"nav/"+(locked?"lock":"check"),a+cw-17,b+2,12);
            center(g,name("ult",n),mid,b+rh-15,sel?GOLD:slot>0?TEAL:locked?MUTED:PAPER);
            hit(a,b,cw-3,rh-3,()->select(n));
        }
    }
    private void pending(GuiGraphics g,int a,int b,int wid,Volume state,int count){
        boolean ready=state==Volume.READY,hot=count>0&&over(a,b,wid,17);
        int accent=ready?GOLD:SKY;
        g.fill(a,b,a+wid,b+17,hot?0xFF384561:SLATE);
        if(count>0)g.fill(a,b+15,a+wid,b+17,accent);
        center(g,(ready?"待领取  ":"待研读  ")+count,a+wid/2,b+4,count>0?accent:MUTED);
        if(hot)hover=ready?"转到下一本可在 FTB 领取的功法书":"转到下一本已领取、未研读的功法书";
        if(count>0)hit(a,b,wid,17,()->nextVolume(state));
    }
    private void catalog(GuiGraphics g,int a,int top,int side,int area){
        boolean shelf=!creating&&tab==1;
        var order=new ArrayList<Integer>();int total=0;
        for(int n=min();n<=max();n++){
            boolean learned=shelf?volumes[n]==Volume.ARCHIVED:!creating&&level(n)>0;
            if(learned)total++;
            if(!known||learned)order.add(n);
        }
        if(known&&order.isEmpty()){known=false;catalog(g,a,top,side,area);return;}
        int pos=order.indexOf(current());
        if(pos<0){select(order.getFirst());pos=0;}
        int gap=0;
        if(!creating){
            boolean allow=total>0;
            String title=shelf?"藏经阁  "+total+"/"+volumes.length:"传承  "+total+" / "+(max()-min()+1);
            say(g,title,a+1,top+5,GOLD);
            if(shelf&&over(a,top,side-56,18))hover="个人藏经阁 · 已收录 "+total+" 门功法";
            button(g,known?"看全部":tab==3?"只看已得":"只看已学",a+side-56,top,56,18,known,allow?()->{known=!known;first=0;targets.clear();}:null);
            gap=22;
            if(shelf){
                int half=(side-4)/2;
                pending(g,a,top+gap,half,Volume.READY,readyCount);
                pending(g,a+half+4,top+gap,side-half-4,Volume.ISSUED,issuedCount);
                gap+=21;
            }
        }
        int ht=area-gap;
        capacity=Math.min(order.size(),Math.max(1,ht/22));
        if(creating&&order.size()<=ht/18)capacity=order.size();
        int row=Math.min(31,ht/capacity);
        first=Math.clamp(first,Math.max(0,pos-capacity+1),Math.min(pos,order.size()-capacity));
        int span=side-(capacity<order.size()?6:0);
        for(int i=0;i<capacity;i++){
            int n=order.get(first+i),z=top+gap+i*row;
            boolean sel=n==current(),hot=over(a,z,span,row-1),worn=!creating&&assigned(n)>0;
            if(sel||hot)g.fill(a,z,a+span,z+row-1,sel?0xFF39394B:0xFF2A354F);
            else if(i%2==0)g.fill(a,z,a+span,z+row-1,0x442B3859);
            if(sel)g.fill(a,z,a+2,z+row-1,GOLD);
            int size=Math.min(24,row-3);
            icon(g,kind(),n,a+4,z+(row-size)/2,size);
            int tx=a+size+9,ty=z+(row-9)/2;
            String status;
            int color=worn||!creating&&level(n)>0?TEAL:MUTED;
            if(shelf){
                switch(volumes[n]){
                    case READY -> {status="待领取";color=GOLD;}
                    case ISSUED -> {status="待研读";color=SKY;}
                    case ARCHIVED -> status=worn?"装备 "+assigned(n):REALM[level(n)];
                    default -> status=forbidden(n)?"受限":"线索";
                }
            }else status=creating?"":worn?"装备 "+assigned(n):forbidden(n)?"受限":level(n)>0?"已得":route(n)==null?"图鉴":"可寻";
            fit(g,name(kind(),n),tx,ty,a+span-10-font.width(status)-tx,sel?GOLD:PAPER);
            if(creating&&sel)sprite(g,"nav/check",a+span-20,ty-3,14);
            else right(g,status,a+span-5,ty,color);
            hit(a,z,span,row-1,()->select(n));
        }
        if(capacity<order.size()){
            rail(g,a+side-4,top+gap,ht,first,order.size()-capacity,capacity);
            int rows=capacity,trackY=top+gap;
            hit(a+side-6,top+gap,7,ht,()->{
                int i=Math.clamp((my-trackY)*order.size()/ht,0,order.size()-1);
                select(order.get(i));first=Math.clamp(i-rows/2,0,order.size()-rows);
            });
        }
    }
    private void rail(GuiGraphics g,int a,int b,int ht,int index,int last,int visible){
        int size=Math.max(9,ht*visible/(visible+last)),ty=b+(ht-size)*index/last;
        g.fill(a,b,a+1,b+ht,EDGE);g.fill(a-1,ty,a+2,ty+size,BRASS);
    }
    private void line(String value,int color){
        if(value.contains("\n")){
            for(String part:value.split("\n"))line(part,color);
            return;
        }
        while(!value.isEmpty()){
            String s=font.plainSubstrByWidth(value,bodyWidth);
            if(s.isEmpty())break;
            body.add(new Line(s,color,"","",""));
            value=value.substring(s.length());
        }
    }
    private void shelfActions(GuiGraphics g,int n,int a,int b,int span){
        Volume state=volumes[n];
        int r=a+span,accent=switch(state){
            case CLUE -> MUTED;
            case READY -> GOLD;
            case ISSUED -> SKY;
            case ARCHIVED -> TEAL;
        };
        g.fill(a,b,r,b+21,SLATE);
        g.fill(a,b,a+2,b+21,accent);
        if(state==Volume.ARCHIVED){
            String status=forbidden(n)?"命格受限":assigned(n)>0?"装备在槽 "+assigned(n):"手动装备后练功";
            fit(g,"已收录 · "+status,a+7,b+6,span-58,accent);
            button(g,"重读",r-44,b+1,43,19,false,()->{
                if(minecraft!=null)minecraft.setScreen(new FolioScreen(this,n,true));
            });
        }else if(state==Volume.CLUE){
            fit(g,forbidden(n)?"命格受限 · 仅供查阅":"完成个人试炼后，在 FTB 领书",a+7,b+6,span-12,accent);
        }else{
            boolean ready=state==Volume.READY;
            int reissue=r-(ready?107:43);
            fit(g,ready?"试炼已成 · 待领取":"待研读 · 手持功法书右击研读",a+7,b+6,reissue-a-10,accent);
            button(g,"补领",reissue,b+1,42,19,false,()->request("reissue "+n));
            if(over(reissue,b+1,42,19))hover=ready?"FTB 显示已领取却没拿到书？点此申请个人补领。":"遗失时请留一格背包。补领成功后，旧册失效。";
            if(ready)button(g,"FTB 领书",r-61,b+1,60,19,true,()->{
                if(minecraft!=null)FolioClient.quest(n);
            });
        }
    }
    private void detail(GuiGraphics g,int a,int top,int span,int area){
        body.clear();bodyWidth=span-10;
        int n=list()?current():0,sz=area<200?36:52;
        String title,desc;
        boolean art=!creating&&tab==2;
        CompoundTag card=sheet.getCompound("art"+n);
        {
            String uid=id(kind(),n);
            title=name(uid);
            g.fillGradient(a,top,a+sz,top+sz,0xAA344363,0x22242E4B);
            icon(g,kind(),n,a+2,top+2,sz-4);
            {
                var entry=INDEX.items.get(uid);
                desc=switch(tab){
                    case 1->entry.get("grade").getAsString()+"品  ·  "+entry.get("driver").getAsString()+"  ·  "+REALM[level(n)];
                    case 2->(card.isEmpty()?"奥义":card.getBoolean("magic")?"术法":"武道")+"  ·  "+(assigned(n)>0?binding(assigned(n)==2?"second":"first")+" 键施放":level(n)>0?"已领悟":"未领悟");
                    default->level(n)>0?"后天传承  ·  已取得":"后天传承  ·  待寻";
                };
                if(tab==1&&detailed)ranks(n);
                else if(art&&detailed&&!card.isEmpty())damage(n,card);
                else {
                    if(art)artLines(n,card);
                    guide(entry,n);
                }
            }
        }
        int tx=a+sz+9,ty=top+sz/2;
        fit(g,title,tx,ty-11,span-sz-10,GOLD);
        fit(g,desc,tx,ty+4,span-sz-10,DIM);
        if(!creating&&tab!=1&&assigned(n)>0&&span>220){
            long cd=art?remaining(assigned(n)):0;
            if(cd>0)right(g,"剩余 "+cd+" 秒",a+span-3,ty-11,WARN);
            else{
                sprite(g,"nav/check",a+span-53,ty-14,14);
                right(g,"已装备",a+span-3,ty-11,TEAL);
            }
        }
        int base=top+sz+6;
        if(tab==1){
            shelfActions(g,n,a,base,span);
            base+=26;
        }else if(art&&!card.isEmpty()){
            int middle=a+span/2;
            g.fill(a,base,a+span,base+21,SLATE);
            for(int i=0;i<2;i++){
                int x0=i==0?a:middle,x1=i==0?middle:a+span;
                sprite(g,i==0?"nav/power":"nav/time",x0+3,base+3,15);
                pair(g,x0+21,base+7,x1-x0-28,i==0?"威力":"冷却",i==0?fmt(card.getDouble("power")):fmt(card.getDouble("cd"))+" 秒",i==0?GOLD:SKY);
            }
            if(over(a,base,span,21))hover="威力是各段伤害的计算基数，冷却为整招总时长。实际结算以出招时为准。";
            base+=26;
            if(assigned(n)==0){
                String worn=equipped(2,preferred);
                if(!worn.isEmpty()){
                    var other=sheet.getCompound("art"+number(worn,12));
                    if(!other.isEmpty()){
                        say(g,"当前  "+name(worn),a+3,base+1,MUTED);
                        right(g,"威力 "+fmt(other.getDouble("power"))+"    冷却 "+fmt(other.getDouble("cd"))+" 秒",a+span-4,base+1,DIM);
                        base+=17;
                    }
                }
            }
        }else{g.fill(a,base,a+span,base+1,EDGE);base+=8;}
        drawBody(g,a,base,span,area+top-base);
    }
    private void drawBody(GuiGraphics g,int a,int base,int span,int height){
        int spacing=Math.clamp(height/Math.max(1,body.size()),14,18);
        int count=Math.max(1,height/spacing);
        maxScroll=Math.max(0,body.size()-count);
        scroll=Math.clamp(scroll,0,maxScroll);
        for(int i=0;i<count&&i+scroll<body.size();i++){
            var row=body.get(i+scroll);
            int yy=base+i*spacing+(spacing-9)/2;
            if(row.icon.isEmpty())say(g,row.text,a+1,yy,row.color);
            else{
                boolean on=over(a,yy-2,span,spacing);
                if(on)g.fill(a,yy-2,a+span-6,yy+spacing-2,SLATE);
                sprite(g,row.icon,a+1,yy-2,13);
                say(g,row.text,a+18,yy,PAPER);
                String value=clip(row.value,span-font.width(row.text)-35);
                right(g,value,a+span-10,yy,TEAL);
                if(on)hover=row.text+"  "+row.value+"。"+row.detail;
            }
        }
        if(maxScroll>0){
            rail(g,a+span-3,base,height,scroll,maxScroll,count);
            int start=base;
            hit(a+span-9,base,10,height,()->scroll=Math.clamp((my-start)*(maxScroll+1)/height,0,maxScroll));
        }
    }
    private void ranks(int n){
        line(sheet.getString("train"+n),TEAL);
        line("精研总加成   ·   仅直接装备时生效",GOLD);
        for(int i=1;i<=5;i++)
            line(Mastery.totals(n,i)+(level(n)==i?"   当前":""),level(n)==i?TEAL:PAPER);
        line("被动与奥义变化",GOLD);
        String lastEffect="",lastLink="";
        for(int i=1;i<=5;i++){
            String effect=PracticeInfo.effect(n,i);
            String link=CodexLinks.book(n,i,data.getInt("gf_63"));
            if(!effect.equals(lastEffect))line(REALM[i]+"   "+effect,PAPER);
            if(!link.isBlank()&&!link.equals(lastLink))line(REALM[i]+"   "+link,SKY);
            lastEffect=effect;lastLink=link;
        }
        line("境界收益按当前境界取值，未列出的招式效果沿用上一境。",DIM);
    }
    private void artLines(int n,CompoundTag card){
        line(PLAY[n],PAPER);
        if(n==1&&!sheet.getBoolean("sword"))line("主手需要持剑。",WARN);
        if(n==4&&!sheet.getBoolean("bow"))line("主手需要弓弩。实箭消耗一支普通箭。",WARN);
        if((n==4||n==5)&&origin!=1&&origin!=10)line("面板按当前潜行状态预览，实际施放时潜行可切换为术法驱动。",SKY);
        if(n==6&&data.getInt("swords")<3)line("施放需要登记至少 3 种剑。",WARN);
        if(card.isEmpty())return;
        var rows=card.getList("rows",10);
        if(rows.isEmpty())line("当前配装没有额外加成",MUTED);
        else{
            line("配装加成",GOLD);
            for(int i=0;i<rows.size();i++){
                var t=rows.getCompound(i);
                body.add(new Line(t.getString("label"),TEAL,t.getString("icon"),t.getString("value"),t.getString("detail")));
            }
        }
    }

    // These are routes present in the live event handlers. Other catalog entries
    // remain browsable. A new server-side unlock is always visible even without a hint.
    private String route(int n){
        if(tab==1)return switch(n){
            case 0 -> data.getBoolean("dSword")?"已亲手铸剑。用剑命中野外生物。":"亲手合成一把剑，再用剑命中野外生物。";
            case 1 -> "装备试剑篇，连续三次以剑命中，每次间隔不超过 2 秒。";
            case 9 -> "试剑篇小成后，持剑一击击倒满血敌怪。";
            case 15 -> "连续两次向前跳上高处，间隔不超过 4 秒。";
            case 16 -> "走桩步小成后，再连续跳上高处。";
            case 17 -> "亲手砍下原木，再用斧头击中敌怪。";
            case 19 -> "采集木石或挖土，并近战命中野外生物，先后不限。";
            case 20 -> "锻体诀小成后，空手击杀敌怪。";
            case 26 -> "锻体诀小成后，持盾成功格挡敌怪。";
            case 30 -> "学会锻体诀后，在半血以下击杀最大生命至少 40 点的敌怪，再恢复到半血。";
            case 41 -> origin==10?"亲手合成弓和箭，再用弓发射灵箭命中敌怪。":"亲手合成弓和箭，再拉弓射中野外生物。";
            case 42 -> origin==10?"学会引弓篇后，在至少 30 格外用灵箭命中敌怪。":"学会引弓篇后，在至少 30 格外用弓命中野外生物。";
            case 46 -> "拾取花、红或棕蘑菇，以及甘蔗、海带等草药。";
            case 50 -> "亲手驯服一只动物。";
            case 53 -> "亲手合成工具和红石元件，如木镐和红石火把。";
            case 54 -> "学会巧手篇后，再制作活塞或发射器。";
            case 58 -> "用铁魔法或新生魔艺的法术书施法。";
            case 67 -> "学会养气诀后，探索下界要塞并带上烈焰棒。";
            case 86 -> "施放铁魔法的召唤法术，成功召出随从。";
            default -> studyRoute(n);
        };
        if(tab==2)return switch(n){
            case 1 -> "挡住近战后，2 秒内持剑反击同一敌人，累计 3 次。或一次剑扫命中 3 敌，主目标也算。";
            case 2 -> "下界近战击杀疣猪兽、凋灵骷髅、烈焰人。携金块到玄武岩三角洲或下界要塞，潜行持岩浆膏右击方块。各消耗一个。";
            case 3 -> "5 秒内近战命中敌怪 6 次，可换目标。同一刻只记一次，受伤后重计。";
            case 4 -> "在至少 30 格外用箭命中标靶正中一次，或在该距离用箭击杀 3 名敌怪。";
            case 5 -> "动力合成器接通动力。主手亲自把精密构件放入配方对应的空格，合成土豆加农炮，再用炮击中敌怪。";
            case 6 -> "持三种不同的剑分别右击普通书架，再用铁魔法施放「召唤利剑」。";
            case 7 -> "雷暴时持充能核心右击避雷针，制成雷霆之杖。或亲手在下界要塞放置避雷针，持烈焰棒右击此针，消耗 1 根棒和 4 份红石粉。";
            case 8 -> "在寒冷群系的冰、浮冰或蓝冰上，用雪球命中 3 名不同敌人。或用铁魔法冰霜术完全冻结寒冷群系中 3 名不同敌人。两条路线分开计数。";
            case 9 -> "亲手在下界灵魂沙峡谷放置燃烧的灵魂营火，在营火 16 格内击杀 3 名亡灵。换营火会重计。";
            case 10 -> "在末地用末影珍珠传送至少 24 格，落地后存活 5 秒，再在末地打开末影箱。";
            case 11 -> "探索末地城后，在末地的紫珀块或紫珀柱上亲手放置 3 根末地烛，三边各长 4–12 格，站到三角形中心。";
            case 12 -> "正式住宅首次有居民入住后，夜间在有权限的领地内亲手放置火把。";
            default -> null;
        };
        if(tab==3)return switch(n){
            case 1,2,3,4,5 -> "亲手击杀"+INDEX.items.get(id("legacy",n)).get("source").getAsString()+"。";
            case 6 -> "在暮色森林落地后，不乘坐载具，走到离起点至少 32 格的位置。";
            case 7 -> "进入末地城的建筑内部。";
            case 8 -> "亲放匠魂冶炼炉控制器和工匠砧。在 12 格内见证成炉、两种熔液合金化（如青铜）及浇铸金属成品。重返时右击控制器和铸件台。用工匠站制作 5 种工具，再新增双持、招架或复返等强化。右击动力冲压机，30 秒内在 8 格内见证传送带送入铁、铜或金锭并压成板。";
            case 9 -> "连续承受敌怪伤害，间隔不超过 10 秒，总量超过最大生命值。生命低于 30% 时击杀强敌。亲手击杀一位交战过且从未击杀过你的首领。另需参与并赢下村庄袭击，或在本领地击杀入侵者并守住领地。";
            case 10 -> "在本领地受袭时击杀入侵者，守至袭击结束。人口达到 50，建成医院、大学、兵营和仓库，在领地内保持至少 5 种在岗职业不变达 30 秒。";
            case 11 -> "走过 15 种群系，进入 5 种建筑遗迹，去过下界。连续在海洋群系乘船航行，离出发点至少 512 格。回领地停留后，在同维度距领地中心至少 256 格处亲放燃烧的营火，水平 3 格、高差 1 格内备好床和箱子或木桶，留在营火 8 格内。";
            case 12 -> "亲制酿造台，亲酿 10 种有效药水，做过喷溅与滞留药水。带上烈焰粉和龙息，双手各持一瓶可调和的药水（如力量和迅捷），潜行右击空炼药锅。副手药水会并入主手。";
            default -> null;
        };
        return null;
    }
    // Additional trials wired through Practice and DStudy. The journal may not
    // have synced on first open, so it is used for progress only.
    private String studyRoute(int n){
        return switch(n){
            case 2 -> "以剑或匕首连击，2 秒内换成另一种武器再命中。";
            case 3 -> "以剑或匕首连续命中至少 3 次，第 3 次或之后改打另一目标。间隔不超过 2 秒。";
            case 4 -> "连击第 5 次或之后改打另一敌怪，令疾风无间经圆满。连击达 6 次时命中强敌。";
            case 5 -> "在高度超过 100 的积雪寒地或雪块上步行，两次落脚点相距至少 32 格。";
            case 6 -> "保持疾跑，在水中或水面连续前进至少 12 格。";
            case 7 -> "高度超过 150，在地面持续疾跑。";
            case 8 -> "在林地府邸或灾厄村民庄园内右击普通书架，再疾跑持剑或匕首命中敌怪。";
            case 10 -> "有效格挡敌怪后，1 秒内用剑反击同一目标。";
            case 11 -> "有效格挡敌怪后，0.75 秒内用剑反击同一目标。";
            case 12 -> "近战击杀两种野外生物，并用匕首或短刀从背后命中。";
            case 13 -> "用五种不同的原版木制或石制剑、工具分别近战击杀强敌。";
            case 14 -> "完成五种简陋武器试炼后，持原版木制或石制剑、工具近战击杀首领。";
            case 18 -> "用斧头打中格挡的敌人，或对护甲至少 10 的目标造成至少 4 点斧击伤害。";
            case 21 -> "空手连续命中敌怪，2 秒内明显转向再出拳。";
            case 22 -> "空手连续 3 拳，每拳间隔不超过 2 秒，最后命中穿甲敌怪或强敌。";
            case 23 -> "右击匠魂的工匠砧，再持重器命中敌怪。";
            case 24 -> "亲手制作重器，再持重器命中身高至少 2.3 格的敌怪或强敌。";
            case 25 -> "用重器近战击杀下界合金巨兽。";
            case 27 -> "举盾后 0.5 秒内格挡敌怪，或站稳格挡两次后在 2 秒内反击同一目标。";
            case 28 -> "站稳格挡强敌或至少 8 点伤害，或落地时承受一次相当于最大生命 35% 的攻击并存活。";
            case 29 -> "站稳，接连承受同类敌伤 3 次，间隔不超过 8 秒。3 秒内反击最后的攻击者。";
            case 31 -> "受到敌怪攻击后生命降至 20% 或以下，8 秒内恢复到至少半血。";
            case 32 -> "连续两次从生命不超过 20% 恢复到至少半血，每次在遇袭后 8 秒内完成，别中断战斗。";
            case 33 -> "空手潜行右击标靶，再双脚着地，停止疾跑，举盾格挡敌怪。";
            case 34 -> "双脚着地，停止疾跑，成功格挡敌怪 3 次。";
            case 35 -> "亲手制作锤类武器，再到工匠站制作其他工具，或改造已有工具。";
            case 36 -> "右击工匠砧，再在工匠站制作两种不同的剑、斧、匕首或重器。";
            case 37 -> "性和命都取得经验后，空手潜行右击工作台，保持潜行静立 3 秒。";
            case 38 -> "主手分别握住 5 种剑，每把停留一秒以上，再用其中两种击中敌怪。";
            case 39 -> "用同一门类的 3 种剑分别命中敌怪。暮色为一类，灾变和铁魔法为一类，其他剑为一类。";
            case 40 -> "握过下界合金剑、灾变剑或铁魔法剑后，在 4 秒内换类击敌。三类剑都要作为换入的剑。";
            case 43 -> "至少 25 格外，用满弦箭命中正在移动的敌怪。";
            case 44 -> "至少 45 格外，用满弦箭命中敌怪。";
            case 45 -> "至少 64 格外，用满弦箭击杀强敌。";
            case 47 -> "亲自在耕地播种，再酿出两种带有效果的药水。";
            case 48 -> "亲酿药水，累计获得两种不同的负面效果，例如剧毒与虚弱。";
            case 49 -> "收获自己最后播种的成熟作物，酿出三种有效药水后吃炖菜。也可在学会百草经与济世经后，收获作物再酿药。";
            case 51 -> "驯服两种动物。亲自攻击敌怪，6 秒内让驯兽命中同一目标。";
            case 52 -> "领地至少 10 人并已建成兵营。击中正在攻击同伴或居民的敌人。";
            case 55 -> "右击动力冲压机，30 秒内在 8 格内见证带料传送带完成加工，再用弩或土豆加农炮命中敌怪。";
            case 56 -> "潜行右击自己最后放置且装有普通箭的发射器，1 分钟内在其 12 格内以弩或土豆加农炮命中强敌。兼修百机诀与鹰眼诀时命中普通敌怪也可。";
            case 57 -> "按百机诀的条件见证冲压加工。发射器和上方朝下的漏斗都装普通箭。潜行右击自己放置的发射器，1 分钟内在其 12 格内以弩或土豆加农炮命中敌怪。";
            case 59 -> "用铁魔法法术书连续施放 3 种不同的小术，每次间隔不超过 8 秒。";
            case 60 -> "用铁魔法法术书连续施放 4 种不同的小术，每次间隔不超过 8 秒。";
            case 61 -> "连续施放 3 种以上不同小术，覆盖至少 3 个学派，间隔不超过 8 秒。";
            case 62 -> "以铁魔法小术完成对首领的最后一击。";
            case 63 -> "主手持海洋之心，右击装有魔源的魔源罐。";
            case 64 -> "法力至少 80% 时，用铁魔法法术书施放耗费至少 40 点法力的法术。";
            case 65 -> "物品栏带着远古知识碎片，承受敌怪的魔法攻击。";
            case 66 -> "领地建成大学后，夜间持望远镜右击露天制图台。";
            case 68 -> "携带烈焰粉和岩浆膏或岩浆块，用铁魔法火焰术命中正在燃烧的敌怪。";
            case 69 -> "击杀暮色九头蛇，或连续施放火焰术至少 3 次，间隔不超过 4 秒，并命中燃烧中的强敌。";
            case 70 -> "击杀灾变首领焰魔 Ignis。";
            case 71 -> "学会养气诀后探索雪屋，停留至少 2 秒，再用铁魔法冰霜术冻结敌怪。";
            case 72 -> "带上雪球与冰或浮冰，4 秒内连续用冰霜术冻结敌怪。";
            case 73 -> "击杀暮色冰雪女王，并用斧或重器近战击中已受冻结的敌怪。";
            case 74 -> "以斧或重器击中过冻结的敌怪后，在高度超过 130 的寒地施冰霜术冻结强敌。";
            case 75 -> "雷暴时右击一根露天且正通电的避雷针。或学会养气诀后，在雷暴中被闪电击中。";
            case 76 -> "铁魔法雷电术命中淋雨、浸水或护甲至少 6 的敌怪。";
            case 77 -> "雷暴中在露天停留至少 2 秒蓄雷，趁雷暴持续用雷电术命中露天敌怪。";
            case 78 -> "在 4 秒内以火、冰、雷中两种不同元素的铁魔法先后命中同一敌怪。";
            case 79 -> "潜行丢出羽毛，保持潜行，5 秒内用视线把羽毛引到距起点至少 2 格的标靶顶面。";
            case 80 -> "用末影珍珠成功传送至少 2 格。";
            case 81 -> "附近 5 格内有敌人时传送至少 2 格，或一次传送至少 24 格。";
            case 82 -> "取得虚空行者传承后，在敌人 5 格以内发动传送，位移至少 2 格。";
            case 83 -> "装备移形换影经，在末地传送 2 至 48 格留下残影，5 秒内潜行持回响碎片右击方块，与残影换位。";
            case 84 -> "学会驭物后，副手持紫水晶碎片，主手持剑潜行右击至少 2 格外的标靶，保持握剑等飞剑返回。";
            case 85 -> "装备御剑真解，副手持紫水晶碎片，用亲制的匠魂剑引导飞剑，令飞剑返回时命中敌怪。";
            case 87 -> "只带一只铁魔法召唤物，与它协力击杀强敌。最后 6 秒内双方都要命中同一强敌。";
            case 88 -> "和同一只同伴同行至少 30 秒，距出发点至少 64 格，让它留在身边。";
            case 89 -> "与同行的绑定伙伴合力击杀首领，双方在 6 秒内都要出手。";
            case 90 -> "已获森林的祝福或兼修驭兽经与唤灵诀后，用铁魔法召出两种不同的随从。";
            case 91 -> "副手拿已署名的书，主手持骨头潜行右击灵魂沙。消耗一只 4 格内未命名的自召骷髅、恼鬼或僵尸。";
            case 92 -> "同时带两种同伴。亲自攻击敌怪，6 秒内让同伴命中同一目标，两种同伴各完成一次。";
            case 93 -> "万灵真经圆满，或兼修统御术和万灵真经。也可加冕后为本领地居民用药救治。";
            case 94 -> "用铁魔法神圣学派治疗受伤同伴或自己，也可在领地建成医院。";
            case 95 -> "主手持蜂蜜瓶、奶桶或金胡萝卜，潜行右击 4 格内受伤或患病的村民、领地居民，消耗一份。";
            case 96 -> "以蜂蜜瓶、奶桶或金胡萝卜潜行救治，解除中毒、虚弱、缓慢、饥饿、挖掘疲劳、凋零之中的两种，并在建成医院后再施治。";
            case 97 -> "潜行用药救治至少 5 个不同对象，第 5 位或之后的一位生命低于 25%。";
            case 98 -> "生命低于半血时，用铁魔法法术书施放耗费法力的鲜血法术。";
            case 99 -> "用铁魔法鲜血法术击杀强敌。";
            default -> null;
        };
    }
    private void mechGuide(){
        if(level(5)==0){
            String step=!data.getBoolean("artCannonBuilt")?"动力合成土豆加农炮"
                    :!data.getBoolean("artCannonHit")?"发射炮弹命中敌怪"
                    :!data.getBoolean("artCorePlan")?"核对图纸任务":"装配神机核心";
            line("当前步骤    "+step,GOLD);
        }
        line("完成 FTB 第四章「细齿轮的去处」。试射后可用 /mcc arts 核对图纸，装配时也会核对。",PAPER);
        line("主手持钻石，潜行右击转动的动力合成器。",TEAL);
        line("装配消耗    黄铜锭 16、精密构件 4、铁板 16、红石块 2、钻石 1。材料放在物品栏或快捷栏。",WARN);
    }
    private String progress(String book){
        int realm=Math.clamp(data.getInt(book.substring(book.indexOf(':')+1)),0,5);
        return name(book)+"（"+REALM[realm]+"）";
    }
    private void prerequisites(JsonObject pre,int n){
        int required=pre.get("required").getAsInt();
        if(required==0||volumes[n]!=Volume.CLUE)return;
        if(data.getCompound("dStudies").getCompound("waiting").getBoolean(key("gf",n)))
            line("试炼已记下，补齐前置后去 FTB 领书。",TEAL);
        StringJoiner previous=new StringJoiner("、");
        for(var opt:pre.getAsJsonArray("options")){
            var o=opt.getAsJsonObject();
            previous.add(progress(o.get("id").getAsString())+(o.get("minRealm").isJsonNull()?"":" 需"+o.get("minRealm").getAsString()));
        }
        line("前置需 "+required+" 门    "+previous,GOLD);
        StringJoiner cross=new StringJoiner("、");
        for(var item:pre.getAsJsonArray("crossInsightAll"))cross.add(progress(item.getAsString()));
        if(cross.length()>0)line("或同时学会    "+cross,GOLD);
        if(n==93)line("加冕后救治本领地居民可免前置。",TEAL);
    }
    // Realms needed by later books, including trials recorded before acquisition.
    private void studyGuide(int n,String hint){
        if(origin==10&&n>=41&&n<=45)line("天眷    用弓发射灵箭，每发消耗 12 点法力。灵箭试炼无需满弦。",DIM);
        if(n>=59&&n<=62)line("小术    魔法飞弹、冰锥、火焰箭、爆裂炽焰箭、冰霜尖刺、雷鸣长枪、猩红斩击。",DIM);
        if(n>=23&&n<=25||n==73||n==74)line("重器    如重锤、匠魂大锤、矿脉锤、劈刀或板斧。",DIM);
        String trial=switch(n){
            case 1 -> "登堂    用剑或匕首连续命中 3 次，每击间隔不超过 2 秒。";
            case 3 -> "圆满    连击到第 5 次或之后，换目标命中另一敌怪。";
            case 5 -> "大成    再走这段雪路，抵达时保持疾跑。";
            case 6 -> "圆满    装备本功法，高度超过 130 时疾跑跃起撞墙。";
            case 8,9 -> "大成    格挡后 2 秒内用剑反击同一目标。";
            case 13 -> "圆满    集齐五种战绩，再用简陋武器击杀首领。";
            case 17 -> "小成    用斧命中敌怪。";
            case 20 -> "登堂    空手连击，2 秒内明显转向再出拳。";
            case 23 -> "大成    亲制重器，再持重器命中身高至少 2.3 格的敌怪或强敌。";
            case 24 -> "圆满    用重器近战击杀 3 种不同强敌。";
            case 26 -> "登堂    站稳格挡敌怪 3 次。大成需站稳格挡强敌或至少 8 点伤害。";
            case 33 -> "小成    站稳格挡敌怪 2 次。";
            case 42 -> "登堂    至少 25 格外，连续两次满弦命中敌怪。";
            case 44 -> "圆满    至少 55 格外，满弦命中强敌。";
            case 47 -> "登堂    收获自己最后播种的成熟作物，再酿药，累计 3 种有效药水。";
            case 51 -> "大成    与驯兽合力击杀强敌，最后 6 秒内双方都要出手。";
            case 59 -> "大成    连续施放 4 种不同小术，相隔不超过 8 秒。";
            case 63 -> "大成    法力至少 80% 时，用铁魔法法术书施放耗费至少 40 点法力的法术。";
            case 67 -> "登堂    4 秒内连续用火焰术命中，第二击命中燃烧的敌怪。";
            case 71 -> "登堂    带上雪球和冰或浮冰，4 秒内连续用冰霜术冻结敌怪。";
            case 75 -> "登堂    用雷电术命中淋雨、浸水或护甲至少 6 的敌怪。";
            case 79 -> "大成    装备本功法，引羽毛落到至少 6 格外的标靶顶面。";
            case 92 -> "圆满    带至少两只同伴，击中强敌后 6 秒内让同伴命中同一强敌。";
            default -> null;
        };
        if(trial!=null&&level(n)>0&&level(n)<5)line(trial,TEAL);
        if((hint!=null&&hint.contains("强敌"))||(trial!=null&&level(n)>0&&trial.contains("强敌")))
            line("强敌    首领、最大生命至少 40 或护甲至少 12 的敌怪。",DIM);
    }
    private void bookClue(JsonObject entry,int n,String hint){
        line(entry.get("page").getAsString()+" · 试炼线索",TEAL);
        line(hint==null?entry.get("clue").getAsString():hint,PAPER);
        prerequisites(entry.getAsJsonObject("prerequisite"),n);
    }
    private void guide(JsonObject entry,int n){
        if(forbidden(n))line(tab==3?"当前命格暂不可装此传承。":origin==1?"天厌无法修习法术。":"天眷无法修习武道。",WARN);
        String hint=route(n);
        if(hint==null&&level(n)==0)line("仅供查阅 · 获取途径尚待核验",WARN);
        if(tab==1){
            int stage=level(n);
            Volume state=volumes[n];
            if(state==Volume.CLUE)bookClue(entry,n,hint);
            else if(state==Volume.READY)line("在 FTB 领取自己的功法书，手持右击，研读后永久收录。",PAPER);
            else if(state==Volume.ISSUED)line("读完后选择「研读并收录」，再回藏经阁装备。",PAPER);
            line("被动效果  ·  "+(stage>0?REALM[stage]:"入门预览"),GOLD);
            line(PracticeInfo.effect(n,stage),PAPER);
            line("精研   ·   "+Mastery.describe(n,Math.max(1,stage)),TEAL);
            line(sheet.getString("train"+n),SKY);
            String combo=CodexLinks.book(n,stage,data.getInt("gf_63"));
            if(!combo.isEmpty()){line("奥义联动",SKY);line(combo,PAPER);}
            line("可达境界  ·  "+PracticeInfo.stages(n),GOLD);
            if(state!=Volume.CLUE)bookClue(entry,n,hint);
            studyGuide(n,hint);

            if(level(n)==1){
                String second=switch(n){
                    case 0 -> "连续两次以剑命中，间隔不超过 2 秒";
                    case 15 -> "连续跳上高处";
                    case 19 -> "承受敌怪伤害并存活";
                    case 41 -> "在至少 30 格外拉弓命中";
                    case 53 -> "用合适的工具采掘";
                    case 58 -> "使用法术书消耗法力施术";
                    default -> null;
                };
                if(second!=null)line("小成    装备本功法，"+second+"。",TEAL);
            }
        }else if(tab==2){
            line("领悟线索",TEAL);
            line(hint==null?entry.get("unlock").getAsString():hint,PAPER);
            if(n==1){
                if(level(n)==0)line("已反击 "+data.getInt("artCounters")+" / 3 次",GOLD);
                line("持剑按住奥义键 0.8–"+(origin==4?"1.25":"1.1")+" 秒松开，完美拔刀。",GOLD);
            }
            if(n==5)mechGuide();
            if(n==2&&level(n)==0)line("已狩猎 "+Integer.bitCount(data.getInt("artHunts")&7)+" / 3 种",GOLD);
            if(n==4&&level(n)==0)line("已远射击杀 "+data.getInt("artSnipes")+" / 3 名",GOLD);
            if(n==6&&level(n)==0)line("剑谱登记 "+data.getInt("swords")+" / 3 种",GOLD);
            if(n==10&&level(n)==0&&data.getBoolean("artPearlSurvived"))line("已安全落地。在末地打开末影箱。",GOLD);
            if(n==11&&level(n)==0&&data.getBoolean("artVisitedCity"))line("已探索末地城。",GOLD);
            if(assigned(n)==0&&level(n)>0)line("脱战 10 秒后可换招，保留冷却。",TEAL);
            line("发挥条件    "+entry.get("fullHit").getAsString(),PAPER);
        }else{
            line("传承效果",GOLD);line(HeritageNumbers.legacy(n),PAPER);
            String combo=CodexLinks.legacy(n);
            if(!combo.isEmpty()){line("奥义联动",SKY);line(combo,PAPER);}
            line("传承来源",TEAL);
            line(hint==null?entry.get("source").getAsString():hint,GOLD);

        }
        if(tab==2&&assigned(n)>0)line("途中换装从下一招生效。",DIM);

    }
    private void footer(GuiGraphics g){
        int a=x+13,b=y+h-26,r=x+w-13;
        if(creating){
            if(editing()&&(tab==0||tab==1&&locked(0)))button(g,"取消",a,b,55,19,false,this::onClose);
            else if(tab>0)button(g,"上一步",a,b,55,19,false,()->change(tab==2&&locked(1)?0:tab-1));
            else button(g,"菜单",a,b,55,19,false,()->minecraft.setScreen(new PauseScreen(true)));
            center(g,editing()?"免费重选 · Esc 取消":tab==2?"行囊仅发一次":tab==0?"出身仅决定开局装备":"测试期可免费重选",x+w/2-10,b+6,DIM);
            button(g,tab==0&&!locked(1)?"下一步 · 命格":tab<2?"核对选择":editing()?"确认重选":"确认启程",r-88,b,88,19,true,()->activate(1));
            return;
        }
        if(tab==0||tab==4){
            if(tab==0){
                int spare=r-a-189;
                fit(g,"主手  "+weapon(),a,b+6,spare/2,PAPER);
                fit(g,"剑谱 "+data.getInt("swords")+" / "+INDEX.swordCount,a+spare/2,b+6,spare/2,DIM);
                button(g,"领地志 · "+data.getInt("population")+" 人",r-184,b,90,19,false,
                    ()->minecraft.setScreen(new DominionScreen(this)));
            }else gear(g,a,b,r-a-98);
            button(g,tab==0?"命格详情  >":"所有属性  >",r-87,b,87,19,true,()->change(tab==0?6:5));
        }else if(tab>=5){
            if(tab==5){
                button(g,modifiedOnly?"显示全部":"只看有加成",a,b,72,19,modifiedOnly,()->{modifiedOnly=!modifiedOnly;statId="";statStart=scroll=0;rebuildStats();});
                if(w>=445)say(g,"左栏选属性，右栏看来源和运算方式",a+84,b+6,DIM);
            }else say(g,"命格固定。出身只决定开局装备。",a,b+6,DIM);
            button(g,tab==5?"返回属性":"返回人物",r-76,b,76,19,false,()->change(tab==5?4:0));
        }else{
            if(tab==1||tab==2)button(g,tab==1?(detailed?"看线索":"五境数值"):(detailed?"看搭配":"分段数值"),a,b,54,19,detailed,()->{detailed=!detailed;scroll=0;});
            else button(g,"可寻  F",a,b,51,19,false,this::nextHint);
            int n=current(),slots=slots(tab),bw=slots==2?65:85;
            String worn=name(equipped(tab,1))+(slots==2?" / "+name(equipped(tab,2)):"");
            if(tab==1&&level(n)==0){
                fit(g,"当前  "+worn,a+61,b+6,r-a-154,TEAL);
                button(g,forbidden(n)?"命格受限":"研读后装备",r-78,b,78,19,false,null);
                return;
            }
            fit(g,"当前  "+worn,a+61,b+6,r-a-72-slots*(bw+4)-(maxScroll>0&&w>=490&&slots==1?65:0),TEAL);
            if(maxScroll>0&&w>=490&&slots==1)right(g,"滚轮看详情",r-bw-15,b+6,MUTED);
            for(int i=1;i<=slots;i++){
                final int slot=i;
                boolean here=assigned(n)==slot;
                String verb=here?"已装备":forbidden(n)?"命格受限":level(n)==0?(tab==3?"未取得":"未领悟"):assigned(n)>0?"已装他槽":"装入";
                boolean enable=verb.equals("装入");
                if(enable)verb=slots==1?(tab==1?"装备功法  1":"装备"+TABS[tab]):"装入槽 "+i;
                else if(here&&slots>1)verb="已装槽 "+i;
                button(g,verb,r-bw-(slots-i)*(bw+4),b,bw,19,i==preferred,enable?()->activate(slot):null);
            }
        }
    }
}
