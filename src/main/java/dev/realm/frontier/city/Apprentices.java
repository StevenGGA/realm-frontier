package dev.realm.frontier.city;

import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import dev.realm.frontier.magic.ForceArt;
import dev.realm.frontier.magic.Lineage;
import dev.realm.frontier.magic.Lineage.Pattern;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import static dev.realm.frontier.city.TownBook.*;

/** Registry keyed by villager UUID. Children, apprentices and their parents all keep their original identities. */
public final class Apprentices extends SavedData {
    private static final String KEY="realm_lineage";
    private final Map<UUID,Study> students=new LinkedHashMap<>();
    private static final int GRADUATE=12;
    static final class Study {
        final UUID pupil,town,source;
        final Pattern pattern;
        int reps, victories;
        long next;
        boolean defend=true;
        Study(UUID pupil,UUID town,UUID source,Pattern pattern){
            this.pupil=pupil;this.town=town;this.source=source;this.pattern=pattern;
        }
        int grade(){return reps>=GRADUATE?3:reps>=6?2:1;}
        String rank(){return grade()==3?"出师":grade()==2?"入门":"初习";}
        String label(){return pattern.title()+" · "+rank()+" "+reps+"/"+GRADUATE;}
    }
    public static void register(){NeoForge.EVENT_BUS.addListener(Apprentices::tick);}
    private static Apprentices get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Apprentices::new,Apprentices::read),KEY);
    }
    static Apprentices read(CompoundTag root,HolderLookup.Provider lookup){
        if(root.getInt("version")!=1)throw new IllegalStateException("Unknown apprenticeship version");
        var book=new Apprentices();
        for(var elem:root.getList("pupils",Tag.TAG_COMPOUND)){
            CompoundTag t=(CompoundTag)elem;
            if(!t.hasUUID("pupil")||!t.hasUUID("town")||!t.hasUUID("source")||!Lineage.valid(t.getString("code")))continue;
            Study r=new Study(t.getUUID("pupil"),t.getUUID("town"),t.getUUID("source"),new Pattern(t.getString("code"),t.getString("title")));
            r.reps=Math.clamp(t.getInt("reps"),0,GRADUATE);r.victories=Math.max(0,t.getInt("wards"));
            r.defend=!t.getBoolean("rest");r.next=t.getLong("next");
            book.students.put(r.pupil,r);
        }
        return book;
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider lookup){
        root.putInt("version",1);ListTag list=new ListTag();
        for(Study r:students.values()){
            CompoundTag t=new CompoundTag();
            t.putUUID("pupil",r.pupil);t.putUUID("source",r.source);t.putUUID("town",r.town);
            t.putString("code",r.pattern.code());t.putString("title",r.pattern.title());
            t.putInt("reps",r.reps);t.putInt("wards",r.victories);t.putBoolean("rest",!r.defend);t.putLong("next",r.next);
            list.add(t);
        }
        root.put("pupils",list);return root;
    }
    static String stage(ServerPlayer p,Town t,Person who){
        Study s=get(p.server).students.get(who.id);
        return s!=null&&s.town.equals(t.seal)?s.label():"尚未拜师";
    }
    private static Villager nearby(ServerPlayer p,Town town,Person who) {
        if(!p.getUUID().equals(town.owner)||!City.local(p,town)||town.people.get(who.id)!=who)return null;
        Villager v=Residents.present(p.serverLevel(),town,who);
        return v!=null&&p.distanceToSqr(v)<=36&&p.hasLineOfSight(v)?v:null;
    }
    private static void notice(ServerPlayer p,String text){p.displayClientMessage(Component.literal(text),true);}
    public static int schoolPower(ServerPlayer p){
        int value=0;
        var towns=TownBook.get(p.server).towns;
        for(Study s:get(p.server).students.values()){
            Town t=towns.get(s.town);
            if(t==null||!t.owner.equals(p.getUUID()))continue;
            Person who=t.people.get(s.pupil);
            if(who!=null&&who.alive()&&!who.sick&&s.defend)value+=s.grade();
        }
        return Math.min(12,value);
    }
    public static void roster(ServerPlayer p){
        Panel.open(p,"师门 · 亲传与再传",(x,ui)->{
            ui.add(Lineage.JADE.get(),"师门助力 "+schoolPower(x)+" / 12","手持手册与本镇成年居民交谈，传下收录的术式。\n身边演武，平时练习，来敌护镇。每位护镇弟子能助力战役。",Lineage::open);
            int n=0;
            for(Town t:TownBook.get(x.server).towns.values())if(t.owner.equals(x.getUUID())){
                for(Person r:t.people.values()){
                    if(!r.alive())continue;
                    if(n++>=40)return;
                    var current=get(x.server).students.get(r.id);
                    String details=t.name+" · 镇仓 "+t.centre.toShortString()+(current==null?"":"\n授业 "+t.personName(current.source)+" · 护镇 "+current.victories+" 次");
                    if(nearby(x,t,r)!=null)ui.add(Items.BOOK,r.name+" · "+stage(x,t,r),details,q->open(q,t,r));
                    else ui.info(Items.PAPER,r.name+" · "+stage(x,t,r),details+"\n需在对方六格内并可见才能授课。");
                }
            }
            if(n==0)ui.info(Items.BARREL,"开门收徒","木桶建镇，白床和三个面包迎来首位开拓者。独行也能从术库领卷、出国历练。");
        });
    }
    static void open(ServerPlayer p,Town t,Person who){
        if(nearby(p,t,who)==null){notice(p,"请回到弟子身边");return;}
        Panel.open(p,"传功 · "+who.name,(x,ui)->{
            if(nearby(x,t,who)==null){ui.info(Items.BELL,"已经走远","回到六格内面对面授业。");return;}
            long now=x.serverLevel().getGameTime();
            var book=get(x.server); Study s=book.students.get(who.id);
            var selected=Lineage.selected(x);
            ui.info(Items.BOOK,stage(x,t,who),"悟性 "+who.insight+" · 体魄 "+who.health+(s==null?"":"\n师承 "+t.personName(s.source)+" · 护镇 "+s.victories+" 次")
                +"\n每日在附近自动练习，演武和护镇也能进步。学满十二点出师。");
            if(!available(who,now)){ui.info(Items.WHITE_BED,"尚不能受教","成年、健康、有口粮时再来。");return;}
            if(selected==null)ui.add(Items.FEATHER,"先选一式","在悟道中用杖试演、收录并选用自己的术式。",u->Frontier.tab(u,3));
            else if(s==null||!s.pattern.code().equals(selected.code())){
                ui.add(Lineage.JADE.get(),(s==null?"亲授 · ":"改修 · ")+selected.title(),
                    "传授当前选中的一式，弟子保留当时的完整术谱。"+(s==null?"":"\n改修将清除这门旧功的熟练度。"),
                    u->{
                        if(s==null)teach(u,t,who,null,selected,s);
                        else Panel.open(u,"确认改修",(a,confirm)->{
                            confirm.add(Items.BOOK,"确认改修 · "+selected.title(),"旧术 "+s.pattern.title()+" 的修习进度将清零。",b->{teach(b,t,who,null,selected,s);open(b,t,who);});
                            confirm.add(Items.PAPER,"保留原功","不改变当前师承。",b->open(b,t,who));
                        });
                    });
            }
            if(s==null) {
                for(Person master:t.people.values()){
                    Study m=book.students.get(master.id);
                    if(m!=null&&m.grade()==3&&within(t,x,master))
                        ui.add(Lineage.INK.get(),"请"+master.name+"授艺 · "+m.pattern.title(),"同镇三人见面，花一份星墨请出师弟子传给新人。",u->teach(u,t,who,master,m.pattern,null));
                }
            }else{
                ui.add(Items.BLAZE_POWDER,"演武 · "+s.pattern.title(),"对方将依术谱在身前运气。每三秒可演一次。",u->show(u,t,who,s));
                ui.add(Items.SHIELD,s.defend?"护镇中 · 点击休养":"休养中 · 恢复护镇","守护本镇村民和领主，击退来犯的敌怪。休养时不提供战役助力。",
                    u->{if(nearby(u,t,who)!=null&&book.students.get(who.id)==s){s.defend=!s.defend;book.setDirty();}});
            }
            ui.add(Items.WRITABLE_BOOK,"查阅师门","查看已学会的术式与弟子师承。",Apprentices::roster);
        });
    }
    private static boolean within(Town t,ServerPlayer x,Person master){return nearby(x,t,master)!=null&&available(master,x.serverLevel().getGameTime());}
    private static boolean available(Person r,long now){return r.alive()&&!r.sick&&r.missed==0&&r.age(now)>=18;}
    static void teach(ServerPlayer p,Town t,Person r,Person master,Pattern requested,Study expected){
        var book=get(p.server);
        Villager pupil=nearby(p,t,r);
        if(pupil==null||!within(t,p,r)||book.students.get(r.id)!=expected||!Lineage.valid(requested.code()))return;
        UUID source=p.getUUID();
        if(master==null){
            if(!requested.equals(Lineage.selected(p))){notice(p,"选用的术式已经改变");return;}
        }else{
            Study older=book.students.get(master.id);
            if(expected!=null||older==null||older.grade()!=3||!older.pattern.equals(requested)||!within(t,p,master))return;
            var ink=p.getInventory().items.stream().filter(a->a.is(Lineage.INK.get())).findFirst().orElse(null);
            if(ink==null){notice(p,"请带一份星墨润笔");return;}
            ink.shrink(1);p.getInventory().setChanged();source=master.id;
        }
        var s=new Study(r.id,t.seal,source,requested);
        s.reps=1;
        book.students.put(r.id,s);book.setDirty();
        var level=p.serverLevel();
        t.log(level.getGameTime(),r.name+"拜"+t.personName(source)+"为师，习「"+s.pattern.title()+"」");
        TownBook.get(p.server).setDirty();
        ForceArt.arc(level,p.getEyePosition(),pupil.getEyePosition());
        p.sendSystemMessage(Component.literal("§6"+r.name+"§r　我记住了「"+s.pattern.title()+"」。再指点我几次，我也能教人。"));
    }
    static void show(ServerPlayer p,Town t,Person who,Study lesson){
        Villager v=nearby(p,t,who);
        if(v==null||!available(who,p.serverLevel().getGameTime())||get(p.server).students.get(who.id)!=lesson)return;
        long now=p.serverLevel().getGameTime();
        if(lesson.next>now){notice(p,"正在调息，稍后再试");return;}
        p.closeContainer();
        Vec3 start=v.getEyePosition(),f=p.getEyePosition().subtract(start).normalize();
        Vec3 dir=Lineage.impulse(lesson.pattern.code(),f,Vec3.ZERO,lesson.grade(),(int)now);
        ForceArt.arc(p.serverLevel(),start,start.add(f.scale(.8)).add(dir.scale(2.8)));
        lesson.next=now+60;
        progress(p.server,t,who,lesson,2);
        p.sendSystemMessage(Component.literal("§a"+who.name+"§r　"+lesson.label()));
    }
    private static void progress(MinecraftServer server,Town town,Person who,Study s,int amount){
        int before=s.grade();
        s.reps=Math.min(GRADUATE,s.reps+amount);
        get(server).setDirty();
        if(before!=s.grade()){
            String line=who.name+"的「"+s.pattern.title()+"」已经"+s.rank()+(s.grade()==3?"，可代师传功。":"。");
            town.log(server.overworld().getGameTime(),line);
            TownBook.get(server).setDirty();
            ServerPlayer owner=server.getPlayerList().getPlayer(town.owner);
            if(owner!=null)owner.sendSystemMessage(Component.literal("§6"+town.name+" · "+line));
        }
    }
    private static void tick(ServerTickEvent.Post event){
        MinecraftServer server=event.getServer();
        if(!server.tickRateManager().runsNormally()||server.getTickCount()%10!=0)return;
        ServerLevel level=server.overworld();
        var book=get(server);
        if(book.students.isEmpty())return;
        var towns=TownBook.get(server).towns;
        long now=level.getGameTime();
        // Remove only identities which vanished from the authoritative ledger, never unloaded entities.
        for(Iterator<Study> it=book.students.values().iterator();it.hasNext();){
            Study s=it.next();Town town=towns.get(s.town);Person r=town==null?null:town.people.get(s.pupil);
            if(r==null||!r.alive()){it.remove();book.setDirty();continue;}
            if(!available(r,now))continue;
            Villager v=Residents.present(level,town,r);
            if(v==null||v.isSleeping()||v.isPassenger()||v.distanceToSqr(town.centre.getCenter())>4096)continue;
            if(s.reps<GRADUATE && (server.getTickCount()/10+Math.floorMod(r.id.hashCode(),24))%24==0){
                progress(server,town,r,s,r.insight>=8?2:1);
                ForceArt.burst(level,v.position().add(0,.85,0),new Vec3(0,1,0),true);
            }
            if(!s.defend||s.next>now||((server.getTickCount()/10+r.id.hashCode())&1)!=0)continue;
            // React only to an active attack on this household. No PvP, terrain damage or target selection by the client.
            Mob target=null;double range=81;
            for(Mob m:level.getEntitiesOfClass(Mob.class,v.getBoundingBox().inflate(9),m->m instanceof Enemy&&m.isAlive())){
                LivingEntity prey=m.getTarget();
                if(prey==null||!prey.isAlive()||(!town.owner.equals(prey.getUUID())&&!town.people.containsKey(prey.getUUID())))continue;
                double d=v.distanceToSqr(m);
                if(d>range||!v.hasLineOfSight(m)||m.isAlliedTo(v))continue;
                range=d;target=m;
            }
            if(target!=null)ward(level,town,r,s,v,target);
        }
    }
    static boolean ward(ServerLevel level,Town town,Person who,Study s,Villager v,Mob m) {
        Vec3 start=v.getEyePosition(),end=m.getBoundingBox().getCenter();
        Vec3 impulse=Lineage.impulse(s.pattern.code(),end.subtract(start),m.getDeltaMovement(),s.grade(),(int)level.getGameTime());
        s.next=level.getGameTime()+Math.max(40,82-who.health*2-6*s.grade());
        get(level.getServer()).setDirty();
        if(!m.hurt(level.damageSources().mobAttack(v),1+s.grade()))return false;
        double scale=1-Math.clamp(m.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),0,1);
        m.push(impulse.x*scale,Math.clamp(impulse.y*scale,-.2,.35),impulse.z*scale);
        ForceArt.arc(level,start,end);
        s.victories++;
        if(s.victories==1){
            town.log(level.getGameTime(),who.name+"首次用「"+s.pattern.title()+"」护镇。");
            TownBook.get(level.getServer()).setDirty();
            var teacher=level.getServer().getPlayerList().getPlayer(town.owner);
            if(teacher!=null)teacher.sendSystemMessage(Component.literal("§6"+who.name+"用你传下的「"+s.pattern.title()+"」击中了"+m.getName().getString()+"。"));
        }
        progress(level.getServer(),town,who,s,2);
        return true;
    }
}
