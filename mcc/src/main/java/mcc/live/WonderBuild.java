package mcc.live;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;

/** One authorised queue per colony. Native work orders, never world edits or chunk tickets. */
final class WonderBuild {
    private record Part(String file,int x,int y,int z,int count){
        BlockPos anchor(WonderPlan plan,BlockPos entrance){
            return entrance.offset(x-plan.width()/2,y,z+1-plan.depth());
        }
    }
    private record Book(List<Part> parts,int blocks,String revision){}
    private static final Map<WonderPlan,Book> books=new HashMap<>();
    private static Book book(WonderPlan plan){
        return books.computeIfAbsent(plan,p->{
            var file=FMLPaths.GAMEDIR.get().resolve("blueprints/mcc_wonders/index/"+p.code()+".tsv");
            try{
                if(Files.size(file)>512000)throw new IllegalArgumentException("Oversized index");
                List<Part> list=new ArrayList<>();
                int sum=0;
                Set<String> keys=new HashSet<>();
                var data=Files.readAllBytes(file);
                for(String row:new String(data,java.nio.charset.StandardCharsets.UTF_8).lines().toList()){
                    var f=row.split("\t",-1);
                    if(f.length!=5||!f[0].matches(p.code().toLowerCase(Locale.ROOT)+"/y[0-9]{3}_z[0-9]{3}_x[0-9]{3}\\.blueprint")||
                        !keys.add(f[0]))throw new IllegalArgumentException(row);
                    var part=new Part(f[0],Integer.parseInt(f[1]),Integer.parseInt(f[2]),Integer.parseInt(f[3]),Integer.parseInt(f[4]));
                    if(part.x<0||part.x>=p.width()||part.z<0||part.z>=p.depth()||part.y<p.bottom()||part.y>p.top()||
                       part.count<1||part.count>32768||list.size()>4096)throw new IllegalArgumentException(row);
                    sum+=part.count;
                    list.add(part);
                }
                if(list.isEmpty())throw new IllegalArgumentException("Empty index");
                var digest=file.resolveSibling(p.code()+".sha256");
                String rev=Files.isRegularFile(digest)?Files.readString(digest).strip():HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                if(!rev.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid drawing digest");
                return new Book(List.copyOf(list),sum,rev);
            }catch(Exception problem){
                LogUtils.getLogger().warn("MCC: cannot load {} ({})",file,problem.toString());
                return new Book(List.of(),0,"");
            }
        });
    }
    static void describe(CompoundTag out){describe(null,out);}
    static void describe(IColony colony,CompoundTag out){
        int id=Dominion.country(out);
        if(id<0||id>=CivicWork.nationCount())return;
        for(int i=0;i<3;i++){
            var plan=WonderPlan.of(id,i);
            if(WonderStages.applies(plan,out.getCompound("build"+i))){
                WonderStages.describe(colony,out,plan,i);
                continue;
            }
            var b=book(plan);
            var view=out.getCompound("build"+i);
            view.putInt("total",b.parts.size());
            view.putInt("blocks",b.blocks);
            int n=view.getInt("done");
            if(n>=0&&n<b.parts.size()){
                Part part=b.parts.get(n);
                view.putInt("load",part.count);
                if(out.contains("survey"+i))view.putString("at",part.anchor(plan,BlockPos.of(out.getLong("survey"+i))).toShortString());
            }
            out.put("project"+i,view);
        }
    }
    static boolean locked(CompoundTag t,int i){
        var d=t.getCompound("build"+i);
        return t.getInt("auto")==i+1||d.getBoolean("issued")||d.getInt("done")>0||d.getBoolean("staged");
    }
    static String control(ServerPlayer p,IColony c,CompoundTag t,int i,boolean start){
        if(i<0||i>2)return "未知奇观";
        if(!start){
            if(t.getInt("auto")!=i+1)return "未连续派工";
            return halt(t,i,"已暂停后续派工 · 已发工单仍在市政厅");
        }
        if(!t.contains("survey"+i))return "请先标记南入口";
        String reason=CivicWork.gate(t,i);
        if(!reason.isEmpty())return reason;
        if(t.getInt("auto")!=0)return "已有工程连续派工";
        for(int k=0;k<3;k++)if(i!=k&&t.getCompound("build"+k).getBoolean("issued"))
            return "请先完成或核对另一座奇观的工单";
        t.putInt("auto",i+1);
        t.putUUID("foreman",p.getUUID());
        return run(c,p.serverLevel(),t);
    }
    static String note(CompoundTag t,int i,String msg){
        var d=t.getCompound("build"+i);d.putString("info",msg);t.put("build"+i,d);
        return msg;
    }
    static String halt(CompoundTag t,int i,String msg){
        t.remove("auto");t.remove("foreman");
        return note(t,i,msg);
    }
    static String run(IColony c,ServerLevel l,CompoundTag t){
        int i=t.getInt("auto")-1;
        if(i<0||i>2)return "";
        try{
            var player=l.getServer().getPlayerList().getPlayer(c.getPermissions().getOwner());
            if(!t.hasUUID("foreman")||!t.getUUID("foreman").equals(c.getPermissions().getOwner()))
                return halt(t,i,"领主变更 · 请重新核对工程");
            if(player==null||!player.isAlive()||player.level()!=l||IColonyManager.getInstance().getColonyByPosFromWorld(l,player.blockPosition())!=c)
                return note(t,i,"等待领主返回本领地");
            String reason=CivicWork.gate(t,i);
            if(!reason.isEmpty())return halt(t,i,reason);
            var plan=WonderPlan.of(Dominion.country(t),i);
            if(WonderStages.applies(plan,t.getCompound("build"+i)))
                return WonderStages.run(c,player,t,plan,i);
            var b=book(plan);
            if(b.parts.isEmpty())return halt(t,i,"未找到蓝图索引 · 请核对双端建筑包并重启");
            var d=t.getCompound("build"+i);
            int n=d.getInt("done");
            if(!t.contains("survey"+i)||n<0||n>=b.parts.size())return halt(t,i,n==b.parts.size()?"工程已落成":"请核对工程记录");
            if(d.contains("revision")&&!b.revision.equals(d.getString("revision")))return halt(t,i,"图纸版本变更 · 已保护旧进度");
            t.put("build"+i,d);
            var part=b.parts.get(n);
            var at=part.anchor(plan,BlockPos.of(t.getLong("survey"+i)));
            if(!WonderOrders.status(c,part.file,at).isEmpty())return note(t,i,"市政厅已有本片工单 · 等待施工和供料");
            String state=WonderOrders.prepare(l,part.file);
            if(WonderOrders.LOADING.equals(state))return note(t,i,"读取第 "+(n+1)+" 片蓝图…");
            if(!state.isEmpty())return halt(t,i,state);
            if(d.getBoolean("issued")){
                String check=WonderOrders.completed(l,part.file,at);
                if(check.isEmpty()){
                    d.remove("issued");d.putInt("done",n+1);
                    if(n+1==b.parts.size())return halt(t,i,plan.title()+" · 全部工段通过验收");
                    return note(t,i,"第 "+(n+1)+" 片验收通过 · 准备下一片");
                }
                if(!WonderOrders.missing(check))return halt(t,i,check);
                // A cancelled or incomplete build is never reissued automatically.
                d.remove("issued");
                return halt(t,i,"工单结束但未完工 · "+check+" · 核对后续建");
            }
            String result=WonderOrders.enqueue(player,c,part.file,at,plan.code()+" "+plan.title()+" "+(n+1)+"/"+b.parts.size());
            if(WonderOrders.LOADING.equals(result))return note(t,i,result);
            if(WonderOrders.PRESENT.equals(result)){
                // A player may already have filled this entire part by hand. Inspect tested every target.
                d.putInt("done",n+1);d.putString("revision",b.revision);
                if(n+1==b.parts.size())return halt(t,i,plan.title()+" · 全部工段通过验收");
                return note(t,i,"第 "+(n+1)+" 片已在位 · 核验通过，未重复派工");
            }
            if(!result.isEmpty())return halt(t,i,result);
            d.putBoolean("issued",true);d.putString("revision",b.revision);
            return note(t,i,"已派第 "+(n+1)+" 片 · 请向建筑工供料");
        }catch(RuntimeException ex){
            LogUtils.getLogger().error("MCC: wonder paused for {}",Town.key(c),ex);
            return halt(t,i,"施工异常 · 已暂停，请核对市政厅");
        }
    }
}
