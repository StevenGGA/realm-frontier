package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import com.minecolonies.api.colony.IColonyManager;
import com.simibubi.create.AllBlocks;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** Small, fully materialized structures. A plot is reserved on the map before any payment. */
final class Works {
    static final String STAMP = "RealmFrontierTown";
    record Design(Map<BlockPos,BlockState> blocks, Map<Item,Integer> cost, Item refund) {}

    static Design design(Zone zone, BlockPos at) {
        Map<BlockPos,BlockState> out = new LinkedHashMap<>();
        Map<Item,Integer> cost = new LinkedHashMap<>();
        switch (zone) {
            case WHARF -> throw new IllegalArgumentException("Wharf requires a full parcel");
            case ROAD -> {
                for (int n = -2; n <= 2; n++) {
                    out.put(at.offset(n,0,0), Blocks.COBBLESTONE_SLAB.defaultBlockState());
                    out.put(at.offset(0,0,n), Blocks.COBBLESTONE_SLAB.defaultBlockState());
                }
                cost.put(Items.COBBLESTONE_SLAB,9);
            }
            case FIELD -> {
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0) continue;
                    out.put(at.offset(x,0,z), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
                    out.put(at.offset(x,1,z), Blocks.WHEAT.defaultBlockState());
                }
                out.put(at, Blocks.WATER.defaultBlockState());
                cost.put(Items.DIRT,8); cost.put(Items.WHEAT_SEEDS,8); cost.put(Items.WATER_BUCKET,1);
            }
            case MILL, HOME -> {
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                    boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
                    boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
                    if (corner) {
                        for (int y = 0; y < 3; y++) out.put(at.offset(x,y,z), Blocks.OAK_LOG.defaultBlockState());
                    } else if (zone == Zone.HOME && edge && !(x == 0 && z == 2)) {
                        out.put(at.offset(x,0,z), Blocks.OAK_PLANKS.defaultBlockState());
                        if (x != 0 && z != 0) out.put(at.offset(x,1,z), Blocks.OAK_PLANKS.defaultBlockState());
                    }
                    out.put(at.offset(x,3,z), Blocks.OAK_PLANKS.defaultBlockState());
                }
                cost.put(Items.OAK_LOG,12);
                cost.put(Items.OAK_PLANKS,(int)out.values().stream().filter(s -> s.is(Blocks.OAK_PLANKS)).count());
                if (zone == Zone.HOME) {
                    BlockState bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
                    for (int x : new int[]{-1,1}) {
                        out.put(at.offset(x,0,0),bed.setValue(BedBlock.PART,BedPart.FOOT));
                        out.put(at.offset(x,0,-1),bed.setValue(BedBlock.PART,BedPart.HEAD));
                    }
                    cost.put(Items.WHITE_BED,2);
                } else {
                    out.put(at,Blocks.CRAFTING_TABLE.defaultBlockState());
                    cost.put(Items.CRAFTING_TABLE,1);
                }
                out.put(at.offset(0,0,-1),Blocks.TORCH.defaultBlockState());
                cost.put(Items.TORCH,1);
            }
        }
        return new Design(out,cost,zone == Zone.FIELD ? Items.BUCKET : null);
    }

    static String bill(Zone zone) {
        return switch (zone) {
            case WHARF -> "仅适用 17×17 地块";
            case ROAD -> "9 圆石台阶，十字接邻格";
            case FIELD -> "8 泥土、8 小麦种子、1 水桶，返空桶";
            case HOME -> "12 橡木原木、44 橡木木板、2 白床、1 火把，入口朝南";
            case MILL -> "12 橡木原木、25 橡木木板、1 工作台、1 火把";
        };
    }

    static boolean free(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && !level.isOutsideBuildHeight(pos)
            && level.getWorldBorder().isWithinBounds(pos)
            && IColonyManager.getInstance().getColonyByPosFromWorld(level,pos) == null;
    }

    static BarrelBlockEntity depot(ServerLevel level, Town town) {
        if (!free(level,town.centre) || !(level.getBlockEntity(town.centre) instanceof BarrelBlockEntity box)) return null;
        var data = box.getPersistentData();
        return data.hasUUID(STAMP) && town.seal.equals(data.getUUID(STAMP)) ? box : null;
    }

    static String survey(ServerLevel level, BlockPos at, int radius, int height, ServerPlayer player) {
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            BlockPos pos = at.offset(x,0,z);
            if (!free(level,pos) || level.isOutsideBuildHeight(pos.above(height-1)) || level.isOutsideBuildHeight(pos.below()))
                return "不在已加载的自由地界内";
            BlockState base = level.getBlockState(pos.below());
            if (!(base.is(BlockTags.DIRT) || base.is(BlockTags.BASE_STONE_OVERWORLD) ||
                  base.is(Blocks.COBBLESTONE) || base.is(Blocks.SAND) || base.is(Blocks.GRAVEL))
                    || !base.isFaceSturdy(level,pos.below(),Direction.UP)) return "请用泥土或石头找平地基 " + pos.below().toShortString();
            for (int h=0; h<height; h++) {
                BlockPos check = pos.above(h);
                if (player != null && !level.mayInteract(player,check)) return "地块受保护";
                if (!clear(level.getBlockState(check)) || level.getBlockEntity(check) != null)
                    return "需手动清理 " + check.toShortString();
            }
        }
        return null;
    }

    private record Growth(int base,int population,int lots,int industry){
        int level(){
            if(base<3)return base;
            for(int level=6;level>=4;level--){
                int step=level-4;
                if(population>=8+step*6&&lots>=10+step*5&&industry>=2+step)return level;
            }
            return 3;
        }
    }
    private static Growth growth(Town town){
        int[] n=new int[Zone.values().length];
        boolean improved=false;
        int lots=0,industry=0;
        for(Plot p:town.plots.values()) if(p.built&&!p.legacyPlant&&!p.assembling()) {
            n[p.zone.ordinal()]++;
            lots+=p.plant!=null&&p.stage>=2?2:1;
            if(p.stage>=2&&(p.zone==Zone.MILL||p.zone==Zone.WHARF))industry++;
            if(p.stage>=2) improved=true;
        }
        int base=town.stride!=17?1:rank(n[Zone.ROAD.ordinal()],n[Zone.HOME.ordinal()],n[Zone.FIELD.ordinal()],n[Zone.MILL.ordinal()],improved);
        return new Growth(base,town.living(),lots,industry);
    }
    static int level(Town town){return growth(town).level();}
    static String levelName(Town town){
        int level=level(town);
        return switch(level){case 4->"工业城";case 5->"商贸都城";case 6->"大都会";default->Architecture.LEVELS[level];};
    }
    static String progress(Town t){
        Growth g=growth(t);
        return "现有 "+g.population+" 人 · 完工 "+g.lots+" 格 · 二级以上产业 "+g.industry+" 座。"
            +"\n自治城后按人口、完工格数、产业数晋升。四级工业城 8/10/2，五级商贸都城 14/15/3，六级大都会 20/20/4。"
            +"\n二级以上加工坊、工厂和船厂计入产业。双格厂计两格、一座产业。建筑最高三级。";
    }
    static boolean grows(Town t,Plot p){
        return t.stride==17 && !p.legacyPlant && (p.zone==Zone.HOME || p.zone==Zone.MILL || p.zone==Zone.WHARF);
    }
    static String bill(Town t,Zone zone){
        if(t.stride!=17)return bill(zone);
        return zone==Zone.WHARF?Wharf.bill(Architecture.Region.values()[t.region]):Architecture.bill(zone,1);
    }
    static String bill(Town t,Plot p){
        if(p.legacyPlant)return PlantBuilding.LEGACY;
        if(t.stride!=17)return bill(p.zone);
        int s=p.stage+(p.pending()||p.assembling()?1:0);
        return (p.plant==null?bill(t,p.zone,s):PlantBuilding.bill(t,p.plant,s))
            +(p.pad.isEmpty()?"":"，垫基另需 "+p.pad.size()+" 泥土");
    }
    static String bill(Town t,Zone zone,int stage){
        return zone==Zone.WHARF?Wharf.bill(Architecture.Region.values()[t.region],stage):Architecture.bill(zone,stage);
    }
    static String label(Town t,Plot p){
        if(p.legacyPlant)return "1.2 旧厂 · "+p.plant.title+"（保留）";
        if(p.plant==Plant.IRONWORKS)return p.plant.title+" · "+(p.assembling()?PlantBuilding.phase(p.stage+1):"已竣工")
            +" · 向"+PlantBuilding.direction(p.quarterTurns)+"并地";
        if(p.plant!=null)return p.plant.title+" · "+Math.max(1,p.stage)+"级 · 向"+PlantBuilding.direction(p.quarterTurns)+"扩建";
        if(p.zone==Zone.WHARF)return Wharf.title(Math.max(1,p.stage)+(p.upgrading?1:0))+" · "+Architecture.FACES[p.quarterTurns]+"街"+Architecture.FACES[(p.quarterTurns+2)%4]+"岸";
        if(!grows(t,p))return p.zone.title;
        return (p.zone==Zone.HOME?Architecture.TYPES[p.type]:p.house==null?"加工坊":p.house.title)+" · "+Math.max(1,p.stage)+"级 · 朝"+Architecture.FACES[p.quarterTurns];
    }
    static Plot draft(Town t,int tile,Zone zone){
        Plot p=new Plot(zone);
        if(t.stride==17){
            p.quarterTurns=facing(tile,i->t.plots.get(i)!=null&&t.plots.get(i).zone==Zone.ROAD);
            if(zone==Zone.HOME){
                int[] usages=new int[3];
                for(Plot existing:t.plots.values())if(existing.zone==Zone.HOME)usages[existing.type]++;
                for(int i=1;i<3;i++)if(usages[i]<usages[p.type])p.type=i;
            }
        }
        return p;
    }
    private static Design shape(Town t,int tile,Plot p,int stage){
        BlockPos at=t.origin(tile).above(p.rise);
        if(t.stride!=17)return design(p.zone,at);
        if(p.plant!=null)return PlantBuilding.design(t,tile,p,stage);
        Design plan=Architecture.plan(p.zone,t.region,p.type,stage,p.quarterTurns,at);
        return p.house==null?plan:TownShops.decorate(t,tile,p,plan);
    }
    static Design completed(Town t,int tile){
        Plot p=t.plots.get(tile);
        if(p.legacyPlant)return new Design(Map.of(),Map.of(),null);
        if(p.cached==null)p.cached=shape(t,tile,p,p.stage);
        return p.cached;
    }
    private static Design extension(Town t,int tile,Plot p){
        Design end=shape(t,tile,p,p.stage+1);
        if(!p.built)return end;
        var delta=new LinkedHashMap<>(end.blocks);
        for(var part:completed(t,tile).blocks.entrySet())
            if(delta.remove(part.getKey())!=part.getValue())throw new IllegalStateException("Expansion modified existing blocks");
        return new Design(delta,end.cost,end.refund);
    }
    private static Design withPad(Design d,Plot p){
        if(p.pad.isEmpty())return d;
        Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
        for(BlockPos b:p.pad)blocks.put(b,Blocks.DIRT.defaultBlockState());
        blocks.putAll(d.blocks);
        Map<Item,Integer> costs=new LinkedHashMap<>(d.cost);
        costs.merge(Items.DIRT,p.pad.size(),Integer::sum);
        return new Design(blocks,costs,d.refund);
    }
    static Design next(Town t,int tile){
        Plot p=t.plots.get(tile);
        return withPad(extension(t,tile,p),p);
    }
    static Design plan(Town t,int tile,Zone zone){
        Plot p=t.plots.get(tile);
        if(p==null)return shape(t,tile,draft(t,tile,zone),1);
        return p.pending()?next(t,tile):completed(t,tile);
    }
    static List<BlockPos> beds(ServerLevel world,Town t,int tile){
        Plot p=t.plots.get(tile);
        if(p==null||p.zone!=Zone.HOME||!p.built||!intact(world,t,tile,p.zone))return List.of();
        List<BlockPos> beds=new ArrayList<>();
        completed(t,tile).blocks.forEach((pos,s)->{
            if(s.is(Blocks.WHITE_BED)&&s.getValue(BedBlock.PART)==BedPart.HEAD)beds.add(pos);
        });
        return beds;
    }
    static boolean clear(BlockState b) {
        return b.isAir()||b.is(Blocks.SHORT_GRASS)||b.is(Blocks.FERN)||b.is(Blocks.SNOW)&&b.getValue(SnowLayerBlock.LAYERS)==1;
    }
    private static boolean solid(ServerLevel w,BlockPos pos){
        BlockState s=w.getBlockState(pos);
        return (s.is(BlockTags.DIRT)||s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(Blocks.COBBLESTONE)
            ||s.is(Blocks.SAND)||s.is(Blocks.RED_SAND)||s.is(Blocks.GRAVEL)||s.is(Blocks.SANDSTONE))
            &&s.isFaceSturdy(w,pos,Direction.UP);
    }
    // Only fill underneath new floor cells. Never carve through a hill, existing building or tree.
    private static String grade(ServerLevel w,Town t,int tile,Plot p){
        BlockPos origin=t.origin(tile);
        if(p.plant!=null){
            String problem=PlantBuilding.expansionIssue(t,tile,p);
            if(problem!=null)return problem;
            if(!PlantBuilding.loaded(w,t,tile,p,p.stage+1))return "请靠近厂址并加载整个施工区域。";
        }
        if(!w.hasChunksAt(origin.offset(-8,0,-8),origin.offset(8,0,8)))return "须靠近地块并加载周边";
        Design raw=extension(t,tile,p);
        if(p.plant!=null&&UnionFlow.tiered(t,tile)){
            p.pad.clear();
            return UnionFlow.foundation(w,t,tile,p);
        }
        if(p.plant==Plant.IRONWORKS&&slots(raw.cost)>27)return "本期工单超出镇仓 27 格，无法安排施工。";
        int base=origin.getY()+p.rise;
        Map<BlockPos,Integer> floor=new LinkedHashMap<>();
        int top=p.built?base:Integer.MIN_VALUE;
        for(BlockPos a:raw.blocks.keySet())if(a.getY()==base){
            int y=base+(p.built?0:6);
            while(y>=origin.getY()-9&&clear(w.getBlockState(a.atY(y))))y--;
            if(y<origin.getY()-9||!solid(w,a.atY(y)))return "请清理或整平 "+a.atY(y).toShortString();
            floor.put(a,y+1);
            top=Math.max(top,y+1);
        }
        // Reserve a common floor for the later wing and tower when the slope allows it.
        // Do not clear or charge for future cells, and never raise the town to a rooftop.
        // The original landing is pegged to the waterline. Never lift it to suit future side wings.
        if(!p.built && p.plant==null && p.zone!=Zone.WHARF && grows(t,p) && !floor.isEmpty()){
            int low=Collections.min(floor.values()), projected=top;
            for(BlockPos a:shape(t,tile,p,3).blocks.keySet()){
                if(a.getY()!=base || floor.containsKey(a))continue;
                for(int h=low+1;h>=top;h--){
                    var b=a.atY(h);
                    if(solid(w,b) && clear(w.getBlockState(b.above()))){
                        projected=Math.max(projected,h+1);break;
                    }
                }
            }
            if(projected<=origin.getY()+6)top=projected;
        }
        if(p.built && top!=base) {
            for (var cell:floor.entrySet()) if(cell.getValue()>base)
                return "扩建地面高于原屋，请清理至 Y="+(base-1)+" · "+cell.getKey().atY(cell.getValue()-1).toShortString();
        }
        if(p.plant!=null&&(p.stage==2||p.plant==Plant.IRONWORKS&&p.built)&&floor.isEmpty()){
            p.pad.clear();
            return null;
        }
        if(floor.isEmpty()||top-origin.getY()>6||top-origin.getY()<-6)
            return "地基高度不合适，请平整新建区域";
        p.rise=top-origin.getY();
        p.pad.clear();
        for(var f:floor.entrySet()){
            if(top-f.getValue()>2)return "地势落差超过两格，请平整 "+f.getKey().atY(f.getValue()).toShortString();
            for(int y=f.getValue();y<top;y++)p.pad.add(f.getKey().atY(y));
        }
        if(p.plant==Plant.IRONWORKS&&slots(withPad(raw,p).cost)>27)
            return "本期材料和垫基泥土超出镇仓 27 格，请先垫平两块地再勘察。";
        return null;
    }
    static int slots(Map<Item,Integer> costs){
        int total=0;
        for(var e:costs.entrySet()){
            int size=Math.min(64,new ItemStack(e.getKey()).getMaxStackSize());
            total+=Math.ceilDiv(e.getValue(),size);
        }
        return total;
    }
    private static String validate(ServerLevel w,Town t,int tile,Plot p,ServerPlayer actor){
        if(p.plant!=null){
            String issue=PlantBuilding.expansionIssue(t,tile,p);
            if(issue!=null)return issue;
            if(!PlantBuilding.loaded(w,t,tile,p,p.stage+1))return "请加载整个厂区。";
            if(!UnionFlow.tiered(t,tile))for(int site:PlantBuilding.surveyLots(tile,p)){
                BlockPos anchor=t.origin(site).above(p.rise);
                for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
                    var column=anchor.offset(dx,0,dz);
                    if(!free(w,column)||actor!=null&&!w.mayInteract(actor,column))return "厂址进入受保护的地界。";
                    for(int y=0;y<=PlantBuilding.height(p);y++){
                        var pos=column.above(y);
                        if(w.isOutsideBuildHeight(pos)||!clear(w.getBlockState(pos))||w.getBlockEntity(pos)!=null)
                            return "请清理厂区 "+pos.toShortString();
                    }
                }
            }
        }
        if(p.zone==Zone.WHARF){
            String reason=Landing.check(w,t,tile,p,actor);
            if(reason!=null)return reason;
        }
        Design d=withPad(extension(t,tile,p),p);
        Set<BlockPos> columns=new HashSet<>();
        int y=t.origin(tile).getY()+p.rise;
        for(BlockPos pos:d.blocks.keySet()){
            if(!w.hasChunkAt(pos)||w.isOutsideBuildHeight(pos))return "超出建造范围或地块未加载";
            if(!clear(w.getBlockState(pos))||w.getBlockEntity(pos)!=null)return "请清理 "+pos.toShortString();
            if(actor!=null&&!w.mayInteract(actor,pos))return "地块受保护";
            BlockPos col=pos.atY(y);
            if(!columns.add(col))continue;
            if(!free(w,col))return "不在自由地界内";
            if(d.blocks.containsKey(col)&&!UnionFlow.tiered(t,tile)){
                BlockPos under=col.below();
                while(p.pad.contains(under))under=under.below();
                if(!solid(w,under))return "请修整地基 "+under.toShortString();
                // Interior headroom and doorways, including air cells absent from the blueprint.
                // The new parcel's entire volume was checked above. Do not require idle air
                // over an existing rotating shaft or a live crushing-wheel controller.
                int room=p.plant!=null?0:grows(t,p)?3:2;
                for(int j=1;j<=room;j++){
                    BlockPos check=col.above(j);
                    if(!clear(w.getBlockState(check)) && !(p.built&&completed(t,tile).blocks.containsKey(check)))
                        return "请腾出净空 "+check.toShortString();
                }
            }
        }
        return null;
    }
    /** Quote and reservation use identical orientation and terrain rules. Later orders retain their front. */
    static String prepare(ServerLevel w,Town t,int tile,Plot p,ServerPlayer actor){
        if(p.zone!=Zone.WHARF){
            String why=grade(w,t,tile,p);
            return why!=null?why:validate(w,t,tile,p,actor);
        }
        if(level(t)<2)return "工商业镇解锁货亭，先建成道路、住宅、麦田和加工坊各一。";
        String issue="先在相邻地块修好道路，对面一侧留出水面。";
        Plot fallback=null;
        for(int turn=0;turn<4;turn++){
            Plot road=t.plots.get(front(tile,turn));
            if(road==null||road.zone!=Zone.ROAD||!road.built)continue;
            p.quarterTurns=turn;p.rise=0;p.pad.clear();
            issue=grade(w,t,tile,p);
            if(issue==null)issue=validate(w,t,tile,p,actor);
            if(issue==null){
                if(Landing.inRange(t,tile,p))return null;
                if(fallback==null){
                    fallback=new Plot(Zone.WHARF);fallback.quarterTurns=turn;
                    fallback.rise=p.rise;fallback.pad.addAll(p.pad);
                }
            }
        }
        if(fallback==null)return issue;
        p.quarterTurns=fallback.quarterTurns;p.rise=fallback.rise;
        p.pad.clear();p.pad.addAll(fallback.pad);
        return null;
    }
    static Plot reserve(ServerLevel w,Town t,int tile,Zone zone,ServerPlayer actor){
        if(t.occupied(tile)||t.charter.at(tile)!=null||zone==Zone.WHARF&&t.stride!=17)return null;
        Plot p=draft(t,tile,zone);
        if(t.stride==17&&prepare(w,t,tile,p,actor)!=null)return null;
        t.plots.put(tile,p);
        return p;
    }
    static String upgrade(ServerLevel w,Town t,int tile,ServerPlayer owner){
        Plot p=t.plots.get(tile);
        if(p!=null&&p.legacyPlant)return PlantBuilding.LEGACY;
        if(p==null||!grows(t,p)||p.pending()||p.stage>=3)return "没有可扩建的建筑";
        if(p.ship!=null)return "请先完成或取消造船订单，再扩建船厂。";
        if(p.order!=null)return "请先结清工坊委托，再扩建。";
        if(Dock.pending(p))return "请先完成本期船坞，或暂停并解除托管";
        if(p.stage>=Math.min(3,level(t))&&!(p.plant==Plant.IRONWORKS&&level(t)>=2))return "城镇等级不足";
        if(!intact(w,t,tile,p.zone))return "原建筑受损或未加载";
        String problem=grade(w,t,tile,p);
        if(problem==null)problem=validate(w,t,tile,p,owner);
        if(problem==null&&owner==null){
            var box=depot(w,t);
            if(box==null||!canAfford(box,next(t,tile)))problem="扩建材料不足";
        }
        if(problem!=null){p.pad.clear();return problem;}
        p.upgrading=true;
        t.log(w.getGameTime(),"安排扩建 · "+label(t,p)+(p.assembling()?"":" → "+(p.stage+1)+"级"));
        return null;
    }
    record Quote(String issue,BlockPos centre,String description) {}
    static Quote quote(ServerLevel w,Town t,int tile,Zone z,ServerPlayer actor){
        if(t.occupied(tile)||t.charter.at(tile)!=null)return new Quote("地块已被占用",t.origin(tile),"");
        if(t.stride!=17)return new Quote(survey(w,t,tile,z,actor),t.spot(tile),bill(z));
        Plot p=draft(t,tile,z);
        String why=prepare(w,t,tile,p,actor);
        BlockPos at=t.origin(tile).above(p.rise);
        String landing=why==null&&z==Zone.WHARF?"\n"+Landing.preview(w,t,tile,p):"";
        return new Quote(why,at,label(t,p)+" · 地基 Y="+at.getY()+landing+"\n"+bill(t,p));
    }
    static String survey(ServerLevel w,Town t,int tile,Zone z,ServerPlayer actor){
        if(!valid(tile))return "中心留给镇仓";
        if(t.occupied(tile)&&t.claim(tile)!=tile)return "该地块已并入工厂。";
        if(z==Zone.WHARF&&t.stride!=17)return "货亭仅适用 17×17 地块";
        if(t.stride!=17)return survey(w,t.spot(tile),2,z==Zone.HOME||z==Zone.MILL?4:2,actor);
        Plot p=t.plots.get(tile);
        if(p==null)return quote(w,t,tile,z,actor).issue();
        if(p.legacyPlant)return PlantBuilding.LEGACY;
        if(p.built) {
            if(!intact(w,t,tile,z))return "现有建筑受损或未加载";
            if(!p.upgrading)return null;
            if(p.ship!=null)return "请先完成或取消造船订单。";
            if(level(t)<=p.stage&&!(p.plant==Plant.IRONWORKS&&level(t)>=2))return "城镇等级不足";
        }
        return validate(w,t,tile,p,actor);
    }
    static int choose(ServerLevel level, Town town, Zone zone, ServerPlayer owner) {
        if(zone==Zone.WHARF){
            if(town.stride!=17)return -1;
            // Auto-siting prioritizes frontage within reach of a co-located trading post.
            Set<Integer> preferred=new HashSet<>();
            int other=select(zone,town.districts,tile->{
                if(town.occupied(tile)||town.charter.at(tile)!=null)return false;
                Plot p=draft(town,tile,zone);
                if(prepare(level,town,tile,p,owner)!=null)return false;
                if(Landing.inRange(town,tile,p))preferred.add(tile);
                return true;
            },i->false);
            return preferred.isEmpty()?other:select(preferred::contains,i->false);
        }
        return select(zone,town.districts,tile -> !town.occupied(tile) && town.charter.at(tile)==null && survey(level,town,tile,zone,owner) == null,
            tile -> town.plots.containsKey(tile) && town.plots.get(tile).zone == Zone.ROAD);
    }

    static BlockPos campHead(Town t) { return t.centre.east().north(); }

    static boolean campReady(ServerLevel level,Town t) {
        if (!t.camp || !level.hasChunkAt(campHead(t)) || !level.hasChunkAt(t.centre.east())) return false;
        var head=level.getBlockState(campHead(t)); var foot=level.getBlockState(t.centre.east());
        return head.is(Blocks.WHITE_BED) && foot.is(Blocks.WHITE_BED)
            && head.getValue(BedBlock.PART)==BedPart.HEAD && foot.getValue(BedBlock.PART)==BedPart.FOOT
            && head.getValue(BedBlock.FACING)==Direction.NORTH && foot.getValue(BedBlock.FACING)==Direction.NORTH;
    }

    static String shelter(ServerPlayer player, Town t) {
        ServerLevel level=player.serverLevel();
        BarrelBlockEntity depot=depot(level,t);
        if (depot==null || campReady(level,t)) return "营地或镇仓已变化";
        if (player.distanceToSqr(t.centre.getCenter())>25) return "请走近镇仓5格内";
        for (BlockPos pos:List.of(t.centre.east(),campHead(t))) {
            String reason=survey(level,pos,0,2,player);
            if (reason!=null) return reason;
        }
        BlockState bed=Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        String issue=place(level,player,depot,new Design(Map.of(
            t.centre.east(),bed.setValue(BedBlock.PART,BedPart.FOOT),
            campHead(t),bed.setValue(BedBlock.PART,BedPart.HEAD)),Map.of(Items.WHITE_BED,1),null));
        if (issue!=null) return issue;
        t.camp=true;
        return "营床搭好。可在居民名册邀请第一位开拓者。";
    }

    static boolean intact(ServerLevel level, Town town, int tile, Zone zone) {
        BlockPos at = town.spot(tile);
        if (!level.hasChunksAt(at.offset(-2,0,-2),at.offset(2,3,2))) return false;
        Plot p=town.plots.get(tile);
        if(p!=null&&(p.legacyPlant||p.plant!=null&&!PlantBuilding.loaded(level,town,tile,p,p.stage)))return false;
        if(p==null||!p.built||p.zone!=zone || !level.hasChunksAt(at.offset(-town.stride/2,0,-town.stride/2),at.offset(town.stride/2,0,town.stride/2)))return false;
        for (var part : completed(town,tile).blocks.entrySet()) {
            BlockState target = part.getValue();
            BlockState state = level.getBlockState(part.getKey());
            if (target.is(Blocks.WHEAT)) {
                if (!state.isAir() && !state.is(Blocks.WHEAT)) return false;
                continue;
            }
            if (p.plant!=null){
                if(!aligned(p.plant,target,state))return false;
                continue;
            }
            if(!state.is(target.getBlock()))return false;
            if (target.hasProperty(BlockStateProperties.WATERLOGGED) && target.getValue(BlockStateProperties.WATERLOGGED)
                    && !state.getValue(BlockStateProperties.WATERLOGGED)) return false;
            if (target.is(Blocks.WHITE_BED) && (state.getValue(BedBlock.PART) != target.getValue(BedBlock.PART)
                || state.getValue(BedBlock.FACING) != target.getValue(BedBlock.FACING))) return false;
        }
        return true;
    }

    private static boolean timber(ItemStack s,Item wanted){
        if(wanted!=Items.OAK_LOG&&wanted!=Items.OAK_PLANKS)return false;
        return s.is(wanted==Items.OAK_LOG?net.minecraft.tags.ItemTags.LOGS:net.minecraft.tags.ItemTags.PLANKS)
            && ItemStack.isSameItemSameComponents(s,new ItemStack(s.getItem()));
    }
    static int stock(Container box, Item item) {
        int total=0;
        ItemStack standard = new ItemStack(item);
        for (int i=0; i<box.getContainerSize(); i++)
            if (ItemStack.isSameItemSameComponents(box.getItem(i),standard)||timber(box.getItem(i),item)) total += box.getItem(i).getCount();
        return total;
    }

    /** Simulate both sides, including returned buckets, before touching the actual container. */
    private static ItemStack[] exchange(Container box, Map<Item,Integer> costs, Item product, int count, boolean exact) {
        int size = box instanceof Inventory inventory ? inventory.items.size() : box.getContainerSize();
        ItemStack[] after = new ItemStack[size];
        for (int i=0; i<size; i++) after[i]=box.getItem(i).copy();
        for (var entry : costs.entrySet()) {
            int left=entry.getValue(); ItemStack standard=new ItemStack(entry.getKey());
            for (ItemStack stack : after) {
                if (!ItemStack.isSameItemSameComponents(stack,standard)&&(exact||!timber(stack,entry.getKey()))) continue;
                int take = Math.min(stack.getCount(),left); stack.shrink(take); left -= take;
                if (left == 0) break;
            }
            if (left != 0) return null;
        }
        if (product != null && !insert(box,after,new ItemStack(product,count))) return null;
        return after;
    }

    private static boolean insert(Container box,ItemStack[] after,ItemStack output) {
        for (int pass=0; pass<=1 && !output.isEmpty(); pass++) for (int i=0; i<after.length && !output.isEmpty(); i++) {
            if (after[i].isEmpty() != (pass == 1) || !box.canPlaceItem(i,output)) continue;
            if (!after[i].isEmpty() && !ItemStack.isSameItemSameComponents(after[i],output)) continue;
            int amount = Math.min(output.getCount(), box.getMaxStackSize(output) - after[i].getCount());
            if (amount<=0) continue;
            if (after[i].isEmpty()) after[i] = output.copyWithCount(amount); else after[i].grow(amount);
            output.shrink(amount);
        }
        return output.isEmpty();
    }

    // Refunds and component-bearing products must fit together before touching the barrel.
    static boolean tradeBundle(Container box,Map<Item,Integer> costs,List<ItemStack> products) {
        ItemStack[] after=exchange(box,costs,null,0,true);
        if(after==null)return false;
        for(ItemStack product:products)if(product.isEmpty()||!insert(box,after,product.copy()))return false;
        return commit(box,after);
    }

    static boolean trade(Container box, Map<Item,Integer> costs, Item product, int count) {
        return trade(box,costs,product,count,false);
    }
    private static boolean trade(Container box, Map<Item,Integer> costs, Item product, int count,boolean exact){
        ItemStack[] after = exchange(box,costs,product,count,exact);
        if (after == null) return false;
        return commit(box,after);
    }
    private static boolean commit(Container box,ItemStack[] after) {
        for (int i=0; i<after.length; i++) if (!ItemStack.matches(box.getItem(i),after[i])) box.setItem(i,after[i]);
        box.setChanged();
        return true;
    }

    static boolean canAfford(Container box,Design plan) {
        return exchange(box,plan.cost,plan.refund,refundCount(plan),false)!=null;
    }
    static boolean canAffordExact(Container box,Design plan) {
        return exchange(box,plan.cost,plan.refund,refundCount(plan),true)!=null;
    }
    private static int refundCount(Design plan){
        return plan.refund==Items.BUCKET?Math.max(1,plan.cost.getOrDefault(Items.WATER_BUCKET,0)
            +plan.cost.getOrDefault(Items.LAVA_BUCKET,0)):1;
    }
    static String shortageExact(Container box,Design plan) {
        List<String> missing=new ArrayList<>();
        plan.cost.forEach((item,n)->{
            int left=n;
            var stack=new ItemStack(item);
            for(int i=0;i<box.getContainerSize();i++)
                if(ItemStack.isSameItemSameComponents(box.getItem(i),stack))left-=box.getItem(i).getCount();
            if(left>0)missing.add(left+" "+item.getDescription().getString());
        });
        return missing.isEmpty()?"材料齐备":"缺"+String.join("、",missing);
    }

    private static final Map<Item,String> SUPPLIES=Map.of(
        Items.COBBLESTONE_SLAB,"圆石台阶", Items.DIRT,"泥土", Items.WHEAT_SEEDS,"小麦种子", Items.WATER_BUCKET,"水桶",
        Items.OAK_LOG,"原木", Items.OAK_PLANKS,"木板", Items.WHITE_BED,"白床", Items.CRAFTING_TABLE,"工作台", Items.TORCH,"火把");
    static String shortage(Container box,Design plan) {
        List<String> missing=new ArrayList<>();
        plan.cost.forEach((item,n) -> {
            int lack=n-stock(box,item);
            if (lack>0) missing.add(lack+" "+SUPPLIES.getOrDefault(item,item==Items.COBBLESTONE?"圆石":item==Items.GLASS?"玻璃":item==Items.FURNACE?"熔炉":Wharf.name(item)));
        });
        if (!missing.isEmpty()) return "缺"+String.join("、",missing);
        return canAfford(box,plan) ? "材料齐备" : "请为返还的空桶留位";
    }

    static boolean protectsSpawn(ServerLevel level,BlockPos pos) {
        int radius=level.getServer().getSpawnProtectionRadius();
        if (radius<=0 || !level.getServer().isDedicatedServer()) return false;
        BlockPos spawn=level.getSharedSpawnPos();
        return Math.max(Math.abs(pos.getX()-spawn.getX()),Math.abs(pos.getZ()-spawn.getZ())) <= radius;
    }

    static boolean ripe(ServerLevel level,BlockPos at,int r) {
        if (!level.hasChunksAt(at.offset(-r,0,-r),at.offset(r,1,r))) return false;
        for (int x=-r;x<=r;x++) for (int z=-r;z<=r;z++) {
            var state=level.getBlockState(at.offset(x,1,z));
            if (state.is(Blocks.WHEAT) && state.getValue(CropBlock.AGE)==7) return true;
        }
        return false;
    }

    static String build(ServerLevel level, Town town, int tile, Entity worker) {
        return build(level,town,tile,worker,false);
    }
    static String build(ServerLevel level, Town town, int tile, Entity worker,boolean endowed) {
        Plot plot = town.plots.get(tile);
        BarrelBlockEntity box = depot(level,town);
        if (box == null || plot == null || !plot.pending()) return "镇仓或工单已变化";
        ServerPlayer permit = worker instanceof ServerPlayer player ? player : level.getServer().getPlayerList().getPlayer(town.owner);
        String problem = survey(level,town,tile,plot.zone,permit);
        if (problem != null) return problem;
        if (!(worker instanceof ServerPlayer) && !EventHooks.canEntityGrief(level,worker)) return "此处禁止居民施工";
        if(permit==null)return "请等领主上线后施工";
        if(permit.serverLevel()!=level || !permit.mayBuild() || !town.manages(permit.getUUID()))return "领主不在主世界或无权限";
        Design drawing=plan(town,tile,plot.zone);
        Container materials=box;
        if(endowed){
            if(!town.charter.running||!town.charter.creative||!permit.isCreative()||!permit.getUUID().equals(town.owner)
                ||!town.charter.claimed(worker.getUUID(),level.getGameTime()))return "请用领主身份启用创造供料";
            // Keep the full bill of a delayed creative order out of the shared
            // depot. The construction transaction still checks every cell.
            materials=new net.minecraft.world.SimpleContainer(54);
            if(!Charter.topUp(materials,drawing.cost))return "单批材料超过工程容量";
        }
        String result=place(level,worker,materials,drawing,false,plot.plant);
        if(result==null){
            plot.built=true;plot.upgrading=false;plot.stage++;plot.cached=null;plot.pad.clear();
            plot.lastInspection=Long.MIN_VALUE;
            if(plot.plant==Plant.IRONWORKS&&plot.stage==2&&
                level.getBlockEntity(PlantMachines.drive(town,tile)) instanceof dev.realm.frontier.MotorEntity motor)
                motor.permitFoundry(town.owner,false);
            if(plot.zone==Zone.WHARF&&plot.stage==1){
                town.districts.remove(tile);
                Landing.commission(level,town,tile);
            }
            if(plot.zone==Zone.WHARF)Dock.follow(level,town,tile,plot);
        }
        return result;
    }

    /** Use NeoForge snapshots so placement listeners can veto the whole batch before debit. */
    static String place(ServerLevel level, Entity actor, Container store, Design plan) {
        return place(level,actor,store,plan,false,null);
    }
    static String placeExact(ServerLevel level,Entity actor,Container store,Design plan){
        return place(level,actor,store,plan,true,null);
    }

    // Create checks wheel.canSurvive as a *placement* predicate. Once the second wheel
    // has formed the pair, the generated middle controller makes that very check fail.
    // Accept only the two matching, planned wheels; keep rejecting other adjacent wheels.
    static boolean formedPair(ServerLevel w,Design plan,BlockPos pos,BlockState expected){
        if(!AllBlocks.CRUSHING_WHEEL.has(expected)||!PlantBuilding.aligned(expected,w.getBlockState(pos)))return false;
        Direction.Axis axis=expected.getValue(BlockStateProperties.AXIS);
        boolean paired=false;
        for(Direction side:Direction.values()){
            BlockState next=w.getBlockState(pos.relative(side));
            if(AllBlocks.CRUSHING_WHEEL.has(next)&&(next.getValue(BlockStateProperties.AXIS)!=axis||side.getAxis()!=axis))
                return false;
            if(side.getAxis()==axis||!AllBlocks.CRUSHING_WHEEL_CONTROLLER.has(next))continue;
            BlockPos across=pos.relative(side,2);
            BlockState partner=plan.blocks.get(across);
            if(partner==null||!AllBlocks.CRUSHING_WHEEL.has(partner)||partner.getValue(BlockStateProperties.AXIS)!=axis
                ||!PlantBuilding.aligned(partner,w.getBlockState(across)))return false;
            paired=true;
        }
        return paired;
    }

    private static boolean aligned(Plant plant,BlockState expected,BlockState actual){
        if(plant==null)return expected==actual;
        return plant==Plant.IRONWORKS?IronWorks.aligned(expected,actual):PlantBuilding.aligned(expected,actual);
    }
    private static String place(ServerLevel level,Entity actor,Container store,Design plan,boolean exact,Plant plant){

        if (level.captureBlockSnapshots || !level.capturedBlockSnapshots.isEmpty()) return "有其他施工，请稍后再试";
        int refunds=refundCount(plan);
        if (exchange(store,plan.cost,plan.refund,refunds,exact) == null) return "材料不足或空桶无处存放，请核对材料清单";
        for (var e : plan.blocks.entrySet()) {
            BlockPos pos=e.getKey();
            if (!free(level,pos) || !clear(level.getBlockState(pos)) || level.getBlockEntity(pos)!=null) return "工地被占用";
            var occupants=level.getEntities((Entity)null,new AABB(pos),Entity::isAlive);
            if(!occupants.isEmpty()){
                if(actor instanceof net.minecraft.world.entity.npc.Villager resident&&resident.getPersistentData().hasUUID(STAMP))
                    for(Entity blocked:occupants)SiteBuild.makeRoom(level,resident,blocked,pos,plan.blocks.keySet());
                return "施工格有人、动物或掉落物，请移开 · "+pos.toShortString()+" · "+occupants.getFirst().getType().getDescriptionId();
            }
            if (!(actor instanceof ServerPlayer) && protectsSpawn(level,pos)) return "出生地保护内不可派工";
        }
        List<BlockSnapshot> undo = new ArrayList<>();
        boolean paid = false;
        try {
            level.captureBlockSnapshots = true;
            try {
                for (var part : plan.blocks.entrySet())
                    if (!level.setBlock(part.getKey(),part.getValue(),Block.UPDATE_ALL)) return "施工受阻";
            } finally {
                level.captureBlockSnapshots = false;
                undo.addAll(level.capturedBlockSnapshots);
                level.capturedBlockSnapshots.clear();
            }
            for (BlockSnapshot snap : undo)
                if (EventHooks.onBlockPlace(actor,snap,Direction.UP)) return "施工被领地规则拒绝";
            for (var part : plan.blocks.entrySet()) {
                BlockState current=level.getBlockState(part.getKey());
                if (!aligned(plant,part.getValue(),current)) return "地形已变化，请重试";
                // All supports now exist, but undo is still possible and no materials have been debited.
                // Create initializes belt segments after the complete run is placed and notified.
                if (plant==Plant.IRONWORKS&&AllBlocks.BELT.has(current)&&AllBlocks.BELT.has(part.getValue()))continue;
                if (plant!=null&&!current.canSurvive(level,part.getKey())&&!formedPair(level,plan,part.getKey(),part.getValue()))
                    return "工厂支撑不足 · "+part.getKey().toShortString();
            }
            if (store instanceof BarrelBlockEntity barrel && level.getBlockEntity(barrel.getBlockPos()) != barrel)
                return "镇仓已变化";
            if (!trade(store, plan.cost,plan.refund,refunds,exact)) return "材料已变化";
            paid=true;
        } finally {
            if (!paid) {
                level.restoringBlockSnapshots=true;
                try { for (BlockSnapshot snap : undo.reversed()) snap.restore(Block.UPDATE_CLIENTS); }
                finally { level.restoringBlockSnapshots=false; }
            }
        }
        for (BlockSnapshot snap : undo) {
            BlockPos pos = snap.getPos(); BlockState state = level.getBlockState(pos);
            state.onPlace(level,pos,snap.getState(),false);
            level.markAndNotifyBlock(pos,level.getChunkAt(pos),snap.getState(),state,snap.getFlags(),512);
        }
        return null;
    }

    private Works() {}
}
