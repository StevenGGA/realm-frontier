package mcc.live;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.npc.Npc;

public final class Mcc {
    static Consumer<ServerPlayer> send = p->{};
    static final ThreadLocal<Boolean> doing=ThreadLocal.withInitial(()->false);
    public static CompoundTag data(ServerPlayer p){
        CompoundTag parent=p.getPersistentData();
        if(!parent.contains("mcc_v1",10))parent.put("mcc_v1",new CompoundTag());
        return parent.getCompound("mcc_v1");
    }
    public static String origin(ServerPlayer p){return data(p).getString("origin");}
    public static boolean ready(ServerPlayer p){return !origin(p).isEmpty()&&!data(p).getString("start").isEmpty();}
    public static double rank(ServerPlayer p){return data(p).getDouble("rank");}
    public static int population(ServerPlayer p){return data(p).getInt("population");}
    public static void tell(ServerPlayer p,String message){p.sendSystemMessage(Component.literal("§6◆ §r"+message));}
    public static void sync(ServerPlayer p){send.accept(p);}
    public static boolean knows(ServerPlayer p,String id){
        var d=data(p);return id!=null&&id.startsWith("mcc:gf_")&&d.getInt(id.substring(4))>0&&(id.equals(d.getString("book1"))||id.equals(d.getString("book2")));
    }
    public static final String[] U={"","天地一线","法天象地","刹那千击","落日贯城","神机降世","万剑归宗","九霄神雷","千里冰封","百鬼渡河","归墟","星海无岸","万家灯火"};
    public static void unlock(ServerPlayer p,String id){
        if(!ready(p)||!id.matches("mcc:ult_(0[1-9]|1[0-2])"))return;
        int n=Integer.parseInt(id.substring(8));
        if(n<=3&&origin(p).equals("mcc:origin_10")||n>=6&&origin(p).equals("mcc:origin_01"))return;
        var d=data(p);String key=id.substring(4);
        if(d.getBoolean(key))return;
        d.putBoolean(key,true);
        int slot=d.getString("skill1").isEmpty()?1:origin(p).equals("mcc:origin_09")&&d.getString("skill2").isEmpty()?2:0;
        if(slot>0)d.putString("skill"+slot,id);
        tell(p,"§e领悟奥义 · "+U[n]+"§f"+(slot>0?"   已装备至第 "+slot+" 槽":"   可在人物页装备"));
        sync(p);
        System.out.println("[MCC] unlock "+p.getScoreboardName()+" "+id+" slot="+slot);
    }
    public static boolean casting(){return doing.get();}
    public static boolean protectedTarget(ServerPlayer p,LivingEntity t){
        return t==null||!t.isAlive()||t==p||t instanceof Player||t instanceof Npc||t instanceof TamableAnimal a&&a.isTame()||t.isAlliedTo(p)||p.isAlliedTo(t)||t.getType().getDescriptionId().startsWith("entity.minecolonies.")||t instanceof OwnableEntity o&&o.getOwner()!=null;
    }
    public static boolean hit(ServerPlayer p,LivingEntity t,float v){
        if(v<=0||!Float.isFinite(v)||protectedTarget(p,t)||casting()||p.level()!=t.level())return false;
        doing.set(true);
        try{return t.hurt(p.damageSources().playerAttack(p),v);}finally{doing.remove();}
    }
}
