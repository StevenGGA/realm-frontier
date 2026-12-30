package mcc.live;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Client-only installation plan. The box never scans, places or claims anything. */
final class WorkshopGuide {
    record Spot(String kind,String name,String tip,BlockPos a,BlockPos b){
        Spot from(BlockPos origin){return new Spot(kind,name,tip,a.offset(origin),b.offset(origin));}
        int tint(){
            return switch(kind){
                case "设备" -> 0xffffcb6e;
                case "操作" -> 0xff80e6cf;
                case "检修" -> 0xffcfacff;
                default -> 0xff98cfff;
            };
        }
    }
    private static final Map<WonderPlan,List<Spot>> cache=new HashMap<>();
    private static Spot pin;
    private static UUID player;
    private static String dimension;
    private static long until;
    private static BlockPos parse(String[] f,int start,WonderPlan p){
        int x=Integer.parseInt(f[start]),y=Integer.parseInt(f[start+1]),z=Integer.parseInt(f[start+2]);
        if(x<0||x>=p.width()||y<p.bottom()||y>p.top()||z<0||z>=p.depth())throw new IllegalArgumentException();
        return new BlockPos(x,y,z);
    }
    static List<Spot> read(WonderPlan plan){
        return cache.computeIfAbsent(plan,p->{
            var path=FMLPaths.GAMEDIR.get().resolve("blueprints/mcc_wonders/index/"+p.code()+".rooms.tsv");
            try{
                if(!Files.isRegularFile(path)||Files.size(path)>131072)return List.of();
                List<Spot> targets=new ArrayList<>();
                for(String row:Files.readAllLines(path)){
                    var f=row.split("\t",-1);
                    if(f.length!=9||targets.size()>=256)return List.of();
                    targets.add(new Spot(f[0],f[1],f[2],parse(f,3,p),parse(f,6,p)));
                }
                // Put complete production stations before secondary furniture.
                targets.sort(Comparator.comparingInt(v->switch(v.kind()){
                    case "设备" -> v.name().contains("侧厅")||v.name().contains("测绘台")?1:0;
                    case "预留" -> 2;
                    case "操作" -> 3;
                    default -> 4;
                }));
                return List.copyOf(targets);
            }catch(IOException|IllegalArgumentException e){return List.of();}
        });
    }
    static void point(Spot spot){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return;
        pin=spot;player=mc.player.getUUID();
        dimension=mc.level.dimension().location().toString();
        until=mc.level.getGameTime()+2400;
        mc.player.displayClientMessage(Component.literal("装配定位  "+pin.name()+"   "+pin.a().toShortString()+"   ·   120 秒"),true);
    }
    static boolean active(){return pin!=null;}
    static void clear(){pin=null;}
    @SubscribeEvent public static void leave(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event){clear();}
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(pin==null||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||!mc.player.getUUID().equals(player)||!mc.level.dimension().location().toString().equals(dimension)
                ||mc.level.getGameTime()>=until){clear();return;}
        if(mc.options.hideGui)return;
        var center=Vec3.atCenterOf(pin.a());
        double distance=e.getCamera().getPosition().distanceTo(center);
        if(distance>550)return;
        double width=Math.max(.032,Math.min(.42,distance*.0025));
        try(BladeMesh m=new BladeMesh(e)){
            Vec3[] v=new Vec3[8];
            int color=pin.tint();
            for(int k=0;k<8;k++)v[k]=new Vec3((k&1)==0?pin.a().getX()-.015:pin.b().getX()+1.015,
                (k&2)==0?pin.a().getY()-.015:pin.b().getY()+1.015,
                (k&4)==0?pin.a().getZ()-.015:pin.b().getZ()+1.015);
            for(int k=0;k<8;k++)for(int axis=1;axis<=4;axis*=2)
                if((k&axis)==0)m.glow(v[k],v[k|axis],width,color,.9);
            if(distance>4){
                var top=center.add(0,Math.max(pin.b().getY()-pin.a().getY()+1,Math.min(68,distance*.26)),0);
                m.line(center,top,width*1.2,color,.76);
                m.ring(top,BladeMesh.X,BladeMesh.Z,Math.max(.45,distance*.013),width,color,.95);
            }
        }
    }
}
