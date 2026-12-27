package dev.realm.frontier.city;

import java.nio.file.Files;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** Only survey coordinates and native order receipts live here. Ownership of a worker,
 * a Field, livestock or a stack always comes from the live MineColonies colony. */
final class NativeFieldsData extends SavedData {
    private static final String FILE="realm_frontier_native_fields";
    static final int SPAN=64, PARTS=16, PLOTS=64;
    enum Use {
        FARM("农场"), WOOD("树场"), PEN("牧场");
        final String title;
        Use(String title){this.title=title;}
    }
    record Owner(UUID player,int colony,BlockPos hall) {}
    record Rect(int x,int y,int z,int east,int south) {
        Rect {
            if(east<x||south<z||(long)east-x>=SPAN||(long)south-z>=SPAN||
                x< -30000000||east>30000000||z< -30000000||south>30000000||y< -2048||y>2047)
                throw new IllegalArgumentException("单块选区每边最多 "+SPAN+" 格");
        }
        static Rect between(BlockPos a,BlockPos b) {
            if(a.getY()!=b.getY())throw new IllegalArgumentException("两角脚面须同高，第一角 Y="+a.getY());
            return new Rect(Math.min(a.getX(),b.getX()),a.getY(),Math.min(a.getZ(),b.getZ()),
                Math.max(a.getX(),b.getX()),Math.max(a.getZ(),b.getZ()));
        }
        BlockPos lo(){return new BlockPos(x,y,z);}
        BlockPos hi(){return new BlockPos(east,y,south);}
        int size(){return (east-x+1)*(south-z+1);}
        boolean has(BlockPos p){
            return p.getX()>=x&&p.getX()<=east&&p.getZ()>=z&&p.getZ()<=south;
        }
        boolean overlaps(Rect r){return x<=r.east&&east>=r.x&&z<=r.south&&south>=r.z;}
        boolean meets(Rect r){
            return ((east+1==r.x||r.east+1==x)&&z<=r.south&&south>=r.z)
                ||((south+1==r.z||r.south+1==z)&&x<=r.east&&east>=r.x);
        }
        String label(){return lo().toShortString()+" → "+hi().toShortString()+" · "+size()+" 格";}
    }
    static final class Plot {
        final Use use;
        final List<Rect> parts=new ArrayList<>();
        int order=-1;
        String path="";
        Plot(Use use){this.use=use;}
        boolean issued(){return order>=0;}
        int size(){return parts.stream().mapToInt(Rect::size).sum();}
        void check(Rect next) {
            if(issued())throw new IllegalArgumentException("这块地已有工单记录，请另建选区");
            if(parts.size()>=PARTS)throw new IllegalArgumentException("每个选区最多 "+PARTS+" 段");
            if(!parts.isEmpty()&&(parts.getFirst().y!=next.y||parts.stream().noneMatch(next::meets)))
                throw new IllegalArgumentException("请在同一高度拼接，至少共用一段边，不能只碰角");
            for(var r:parts) {
                if(r.overlaps(next))throw new IllegalArgumentException("矩形不能重叠，请从相邻的下一格起选");
                if(Math.max(r.east,next.east)-Math.min(r.x,next.x)>=SPAN||
                    Math.max(r.south,next.south)-Math.min(r.z,next.z)>=SPAN)
                    throw new IllegalArgumentException("拼接后总跨度每边最多 "+SPAN+" 格");
            }
        }
        Set<BlockPos> cells(){
            Set<BlockPos> all=new LinkedHashSet<>();
            for(var r:parts)for(int z=r.z;z<=r.south;z++)for(int x=r.x;x<=r.east;x++)
                all.add(new BlockPos(x,r.y,z));
            return all;
        }
    }
    static final class Book {
        final List<Plot> plots=new ArrayList<>();
        int index;
        BlockPos first;
        int revision;
        Book(){plots.add(new Plot(Use.FARM));}
        Plot active(){return plots.get(index);}
        void check(Rect r){
            active().check(r);
            for(var other:plots)if(other!=active()&&other.parts.stream().anyMatch(r::overlaps))
                throw new IllegalArgumentException("与本领地另一块已选土地重叠");
        }
    }
    final Map<Owner,Book> books=new LinkedHashMap<>();
    static NativeFieldsData get(MinecraftServer server){
        if(!server.isSameThread())throw new IllegalStateException("Native survey off server thread");
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(()->{
            if(!Files.notExists(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE+".dat")))
                throw new IllegalStateException("Cannot read existing native field ledger");
            return new NativeFieldsData();
        },NativeFieldsData::read),FILE);
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider provider){
        root.putInt("Version",1);
        ListTag list=new ListTag();
        books.forEach((owner,book)->{
            var o=new CompoundTag();
            o.putUUID("Owner",owner.player);o.putInt("Colony",owner.colony);o.putLong("Hall",owner.hall.asLong());
            o.putInt("Index",book.index);
            if(book.first!=null)o.putLong("First",book.first.asLong());
            ListTag plots=new ListTag();
            for(var plot:book.plots){
                var t=new CompoundTag();
                t.putString("Use",plot.use.name());t.putInt("Order",plot.order);t.putString("Path",plot.path);
                long[] pairs=new long[plot.parts.size()*2];
                int i=0;
                for(Rect r:plot.parts){pairs[i++]=r.lo().asLong();pairs[i++]=r.hi().asLong();}
                t.putLongArray("Bounds",pairs);plots.add(t);
            }
            o.put("Plots",plots);list.add(o);
        });
        root.put("Books",list);return root;
    }
    static NativeFieldsData read(CompoundTag root,HolderLookup.Provider provider){
        if(root.getInt("Version")!=1||!root.contains("Books",Tag.TAG_LIST))
            throw new IllegalStateException("Unknown native field ledger");
        var data=new NativeFieldsData();
        for(Tag tag:root.getList("Books",Tag.TAG_COMPOUND)){
            var o=(CompoundTag)tag;
            var owner=new Owner(o.getUUID("Owner"),o.getInt("Colony"),BlockPos.of(o.getLong("Hall")));
            var book=new Book();book.plots.clear();
            var plots=o.getList("Plots",Tag.TAG_COMPOUND);
            if(plots.isEmpty()||plots.size()>PLOTS||data.books.putIfAbsent(owner,book)!=null)
                throw new IllegalStateException("Bad native field book");
            for(Tag entry:plots){
                var t=(CompoundTag)entry;
                var plot=new Plot(Use.valueOf(t.getString("Use")));
                book.index=book.plots.size();book.plots.add(plot);
                long[] pairs=t.getLongArray("Bounds");
                if(!t.contains("Bounds",Tag.TAG_LONG_ARRAY)||pairs.length%2!=0||pairs.length>PARTS*2)
                    throw new IllegalStateException("Bad native field bounds");
                for(int i=0;i<pairs.length;i+=2){
                    var r=Rect.between(BlockPos.of(pairs[i]),BlockPos.of(pairs[i+1]));
                    book.check(r);plot.parts.add(r);
                }
                plot.order=t.getInt("Order");plot.path=t.getString("Path");
                if(plot.order< -1||plot.issued()&&(plot.parts.isEmpty()||plot.path.isBlank()))
                    throw new IllegalStateException("Bad native field receipt");
            }
            book.index=o.getInt("Index");
            if(book.index<0||book.index>=book.plots.size())throw new IllegalStateException("Bad native field index");
            if(o.contains("First",Tag.TAG_LONG))book.first=BlockPos.of(o.getLong("First"));
        }
        return data;
    }
}
