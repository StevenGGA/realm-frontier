package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import dev.realm.frontier.Panel;
import dev.realm.frontier.world.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** The wharf owns no inventory. The two physical barrels are regular freight candidates. */
final class Landing {
    private Landing(){}
    private static Direction seaward(Plot p){
        return switch(p.quarterTurns){
            case 0 -> Direction.NORTH; case 1 -> Direction.EAST;
            case 2 -> Direction.SOUTH; case 3 -> Direction.WEST;
            default -> throw new IllegalArgumentException("wharf orientation");
        };
    }
    static BlockPos bin(BlockPos centre,Plot p,int side){
        Direction sea=seaward(p);
        return centre.relative(sea,7).relative(sea.getClockWise(),side*2).above();
    }
    static BlockPos berth(ServerLevel w,BlockPos centre,Plot p){
        BlockPos b=centre.relative(seaward(p),10);
        for(BlockPos target:new BlockPos[]{b,b.below()}){
            if(!Port.water(w,target))continue;
            if(!w.getBlockState(target.below()).is(net.minecraft.world.level.block.Blocks.WATER))continue;
            boolean clear=true;
            for(BlockPos c:BlockPos.betweenClosed(target.offset(-1,2,-1),target.offset(1,2,1))){
                if(!w.isEmptyBlock(c)){clear=false;break;}
            }
            if(clear)return target;
        }
        return null;
    }
    static boolean inRange(Town t,int tile,Plot p){
        BlockPos centre=t.origin(tile).above(p.rise);
        return Port.inRange(t.centre,centre.relative(seaward(p),10))
            &&(Port.inRange(t.centre,bin(centre,p,-1))||Port.inRange(t.centre,bin(centre,p,1)));
    }
    static String check(ServerLevel w,Town t,int tile,Plot p,ServerPlayer actor){
        if(t.stride!=17||Works.level(t)<2)return "请恢复工商业镇等级。";
        int street=front(tile,p.quarterTurns);
        Plot road=t.plots.get(street);
        if(road==null || !Works.intact(w,t,street,Zone.ROAD))return "请先修好货亭门前道路并靠近地块。";
        if(!levelAccess(p.rise,road.rise))return "地基须与路基同高或低一格，路基 Y="+t.spot(street).getY();
        BlockPos centre=t.origin(tile).above(p.rise);
        BlockPos stop=berth(w,centre,p);
        if(stop==null)return "岸外 "+centre.relative(seaward(p),10).toShortString()+" 或下一格需 3×3 水面，中心两格深，上方两格净空。";
        if(!Works.free(w,stop)||actor!=null&&!w.mayInteract(actor,stop))return "泊位不在可用地界内。";
        var required=java.util.EnumSet.of(Zone.HOME,Zone.MILL,Zone.FIELD);
        for(var e:t.plots.entrySet()){
            Zone z=e.getValue().zone;
            if(required.contains(z)&&Works.intact(w,t,e.getKey(),z))required.remove(z);
            if(required.isEmpty())return null;
        }
        return "请先修复或加载"+required.iterator().next().title+"。";
    }
    static String preview(ServerLevel w,Town t,int tile,Plot p){
        BlockPos centre=t.origin(tile).above(p.rise);
        BlockPos stop=berth(w,centre,p);
        if(stop==null)return "检查水面、净空与区块加载。";
        return "泊位 "+stop.toShortString()+(inRange(t,tile,p)?"":" · 超出镇仓同址首府的 28 格范围");
    }
    static void commission(ServerLevel w,Town t,int tile){
        Plot plot=t.plots.get(tile);
        for(int side:new int[]{-1,1}){
            var pos=bin(t.spot(tile),plot,side);
            if(w.getBlockEntity(pos) instanceof BarrelBlockEntity b)Port.commission(b,t.owner);
        }
    }
    static void controls(Panel ui,ServerPlayer p,Town t,int tile,Plot plot){
        var centre=t.spot(tile);
        var w=p.serverLevel();
        ui.info(Items.OAK_CHEST_BOAT,preview(w,t,tile,plot),"朝水站在装货台上。领主可选一个货桶登记，原有站点会迁到这里。"
            +"\n需有当地水运许可，角色、桶、泊位均须在商站 28 格内。自动班次使用橡木运输船。");
        if(!t.owner.equals(p.getUUID()))return;
        for(int side:new int[]{-1,1}){
            var bin=bin(centre,plot,side);
            ui.add(Items.BARREL,"登记"+(side<0?"左":"右")+"桶 · "+bin.toShortString(),
                "面朝水面辨左右。先结清旧运单，撤销旧班次。登记后从列国 → 货站与港口部署空船。",q->{
                    if(!City.local(q,t)||!t.owner.equals(q.getUUID())||t.plots.get(tile)!=plot
                        || Works.depot(q.serverLevel(),t)==null || !Works.intact(q.serverLevel(),t,tile,Zone.WHARF))return;
                    var stop=berth(q.serverLevel(),centre,plot);
                    if(stop==null||!Works.free(q.serverLevel(),stop)){
                        q.sendSystemMessage(Component.literal("泊位不可用，检查冰面、水深、保护和净空。"));return;
                    }
                    Port.registerWharf(q,bin,stop);
                });
        }
    }
}
