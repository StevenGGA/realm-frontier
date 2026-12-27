package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;

/** Only villagers created here opt into the town schedule. No teleportation or replacement on load. */
final class Residents {
    static void schedule(Villager v, ServerLevel level) {
        v.getBrain().stopAll(level,v);
        v.getBrain().removeAllBehaviors();
        v.setCanPickUpLoot(false);
    }

    static Villager present(ServerLevel level, Town town, Person p) {
        if (!p.alive() || !(level.getEntity(p.id) instanceof Villager v) || !v.isAlive()
                || !v.getPersistentData().hasUUID(Works.STAMP)
                || !v.getPersistentData().getUUID(Works.STAMP).equals(town.seal)
                || !level.isPositionEntityTicking(v.blockPosition())) return null;
        return v;
    }

    static List<BlockPos> beds(ServerLevel level, Town town) {
        List<BlockPos> result = new ArrayList<>();
        if (Works.campReady(level,town)) result.add(Works.campHead(town));
        town.plots.forEach((tile,plot) -> {
            if (plot.built && plot.zone == Zone.HOME) result.addAll(Works.beds(level,town,tile));
        });
        // Chartered homes have their own construction ledger and are absent from town.plots.
        // Cache only the blueprint coordinates. Missing, moved or unloaded beds grant no capacity.
        for(var site:town.charter.sites.values()){
            if(site.stage<1||site.id.length()!=3||!site.id.startsWith("H0")||site.id.charAt(2)<'1'||site.id.charAt(2)>'8')continue;
            var base=site.base(town);
            var planned=HOME_BEDS.get(site);
            if(planned==null||planned.stage()!=site.stage||!planned.base().equals(base)){
                var heads=new LinkedHashMap<BlockPos,Direction>();
                Borough.draw(site.id,site.stage,base,site.w*17,site.d*17,Borough.style(town)).forEach((pos,state)->{
                    if(state.is(Blocks.WHITE_BED)&&state.getValue(BedBlock.PART)==BedPart.HEAD)
                        heads.put(pos.immutable(),state.getValue(BedBlock.FACING));
                });
                planned=new HomeBeds(site.stage,base,heads);HOME_BEDS.put(site,planned);
            }
            for(var e:planned.heads().entrySet()){
                var head=e.getKey();var facing=e.getValue();var foot=head.relative(facing.getOpposite());
                if(!Works.free(level,head)||!Works.free(level,foot))continue;
                var h=level.getBlockState(head);var f=level.getBlockState(foot);
                if(h.is(Blocks.WHITE_BED)&&f.is(Blocks.WHITE_BED)&&h.getValue(BedBlock.PART)==BedPart.HEAD
                    &&f.getValue(BedBlock.PART)==BedPart.FOOT&&h.getValue(BedBlock.FACING)==facing
                    &&f.getValue(BedBlock.FACING)==facing&&!result.contains(head))result.add(head);
            }
        }
        return result;
    }
    private record HomeBeds(int stage,BlockPos base,Map<BlockPos,Direction> heads){}
    private static final Map<Charter.Site,HomeBeds> HOME_BEDS=new WeakHashMap<>();

    static boolean marry(Town town, Person a, UUID partner, long now) {
        Person b=town.people.get(partner);
        if (!a.alive() || a.age(now)<18 || a.spouse != null || related(town.ancestry(a.id),town.ancestry(partner))) return false;
        if (b != null) {
            if (!b.alive() || b.age(now)<18 || b.spouse != null) return false;
            b.spouse=a.id;
        } else if (!partner.equals(town.owner) || town.people.values().stream().anyMatch(p -> p.alive() && partner.equals(p.spouse)))
            return false;
        a.spouse=partner;
        town.log(now,a.name + "与" + town.personName(partner) + "结为伴侣");
        return true;
    }

    static void departed(Town town, Person p, long now) {
        if (!p.alive()) return;
        p.death=now;
        Person spouse=town.people.get(p.spouse);
        if (spouse!=null && p.id.equals(spouse.spouse)) spouse.spouse=null;
        town.log(now,p.name+"离世，享年"+p.age(now)+"岁");
        if (!p.id.equals(town.governor)) return;
        Person next = town.people.values().stream().filter(q -> q.alive() && q.age(now)>=18)
            .min(Comparator.comparingInt((Person q) -> p.id.equals(q.parentA)||p.id.equals(q.parentB) ? 0 : 1)
                .thenComparingLong(q -> q.born)).orElse(null);
        town.governor=next==null ? null : next.id;
        town.log(now,next==null ? "镇长暂缺，领主摄政" : next.name+"继任镇长");
    }

    private static int trait(ServerLevel l, Person a, int av, int bv) {
        return a==null ? 1+l.random.nextInt(10) : childTrait(av,bv,l.random.nextInt(3)-1);
    }

    static String arrive(ServerLevel level, Town town, Person parent) {
        long now=level.getGameTime();
        BarrelBlockEntity box=Works.depot(level,town);
        int living=town.living();
        if (box==null || living>=LIMIT || beds(level,town).size()<=living) return "需要完好住宅中的空床，可扩建或新建住宅，镇民上限24人";
        UUID partner = parent==null ? null : parent.spouse;
        Person other=town.people.get(partner);
        if (parent==null) {
            if (now<town.nextArrival) return "下一位移民将在第"+(town.nextArrival / DAY+1)+"日以后到来";
        } else {
            if (now<town.nextBirth) return "距离上次添丁还不足两天";
            if (!parent.alive() || parent.age(now)<18 || present(level,town,parent)==null || partner==null
                || (other==null ? !town.owner.equals(partner) || level.getPlayerByUUID(partner)==null
                    : present(level,town,other)==null || other.age(now)<18 || !parent.id.equals(other.spouse))) return "需要本地成年伴侣";
        }
        if (Works.stock(box,Items.BREAD)<3) return "镇仓需要3个普通面包安家";
        Villager v=new Villager(EntityType.VILLAGER,level);
        BlockPos point=entrance(level,town,v);
        if(point==null)return "请在镇仓旁留出相连的平地和两格净空，并让开迎新位置";
        v.moveTo(point.getX()+0.5,point.getY(),point.getZ()+0.5,0,0);
        int age=parent!=null ? 0 : new int[]{24,31,18,56,20,61,43,17}[town.serial%8];
        int number=town.serial+1;
        String name = "林沈陆方顾苏唐秦".substring((number-1)%8,(number-1)%8+1) +
            new String[]{"溪","衡","松","云","岚","舟","宁","青","砚"}[(number-1)%9] + "·"+number;
        Person p=new Person(v.getUUID(),name,now-age*YEAR,
            trait(level,parent,parent==null?0:parent.health,other==null?5:other.health),
            trait(level,parent,parent==null?0:parent.craft,other==null?5:other.craft),
            trait(level,parent,parent==null?0:parent.insight,other==null?5:other.insight));
        if (parent!=null) {
            p.parentA=parent.id; p.parentB=partner;
            p.job=parent.job;
            p.experience.put(p.job,parent.experience.getOrDefault(p.job,0)/4);
        } else p.job=Job.values()[living%4];
        p.nextMeal=now+DAY;
        if (age<18) v.setAge(-24000);
        v.setCustomName(Component.literal(name)); v.setCustomNameVisible(true); v.setPersistenceRequired();
        v.getPersistentData().putUUID(Works.STAMP,town.seal);
        if (!level.addFreshEntity(v)) return "居民迁入被拒，未扣粮";
        if (Works.depot(level,town)!=box || !Works.trade(box,Map.of(Items.BREAD,3),null,0)) {
            v.discard(); return "安家物资已变化";
        }
        town.people.put(p.id,p); town.serial=number;
        ResidentLook.update(v,town,p);
        if (age>=18 && town.governor==null) town.governor=p.id;
        if (parent==null) town.nextArrival=now+2*DAY; else town.nextBirth=now+2*DAY;
        town.log(now,name+(parent==null?"迁入，"+age+"岁":"出生，双亲为"+parent.name+"与"+town.personName(partner)));
        return null;
    }

    // Prefer the original south entrance, then only walkable cells connected to a depot face.
    // A temporary queue of people can extend the search, a wall or water cannot.
    private static BlockPos entrance(ServerLevel level,Town town,Villager newcomer){
        int radius=Math.min(5,town.stride/2);
        var pending=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        seen.add(town.centre);
        for(Direction d:new Direction[]{Direction.SOUTH,Direction.WEST,Direction.NORTH,Direction.EAST}){
            var first=town.centre.relative(d);
            if(safeArrival(level,first)&&seen.add(first))pending.add(first);
        }
        while(!pending.isEmpty()){
            BlockPos p=pending.removeFirst();
            boolean exit=false;
            for(Direction side:Direction.Plane.HORIZONTAL){
                var next=p.relative(side);
                if(next.equals(town.centre)||Math.abs(next.getX()-town.centre.getX())>radius
                    ||Math.abs(next.getZ()-town.centre.getZ())>radius)continue;
                if(!seen.contains(next)&&!safeArrival(level,next))continue;
                exit=true;
                if(seen.add(next))pending.addLast(next);
            }
            if(!exit)continue;
            var box=newcomer.getBoundingBox().move(p.getX()+.5-newcomer.getX(),
                p.getY()-newcomer.getY(),p.getZ()+.5-newcomer.getZ());
            if(level.noCollision(newcomer,box)&&level.getEntities(newcomer,box.inflate(.08,0,.08)).isEmpty())return p;
        }
        return null;
    }
    private static boolean safeArrival(ServerLevel level,BlockPos p){
        if(!level.hasChunksAt(p.offset(-1,0,-1),p.offset(1,0,1))||!level.isPositionEntityTicking(p)
            ||!standing(level,p)||!level.getFluidState(p).isEmpty())return false;
        var floor=level.getBlockState(p.below());
        return !floor.is(Blocks.MAGMA_BLOCK)&&!floor.is(Blocks.CAMPFIRE)&&!floor.is(Blocks.SOUL_CAMPFIRE)
            &&!floor.is(Blocks.CACTUS)&&!floor.is(Blocks.POWDER_SNOW);
    }

    private static boolean approach(Villager v, BlockPos target, double range) {
        if (v.distanceToSqr(target.getCenter()) <= range*range) { v.getNavigation().stop(); return true; }
        v.getNavigation().moveTo(target.getX()+.5,target.getY(),target.getZ()+.5,0.65);
        return false;
    }

    static String label(Plot plot) {
        String kind=plot.plant!=null?plot.plant.title:plot.house==null?plot.zone.title:plot.house.title;
        if (plot.zone!=Zone.HOME && plot.zone!=Zone.MILL) return kind;
        return kind+(plot.upgrading ? " · "+plot.stage+"→"+(plot.stage+1)+"级" : plot.built ? " · "+plot.stage+"级" : "");
    }

    private static int fieldRadius(Town town) { return town.stride==5 ? 1 : 2; }
    private static boolean ripe(ServerLevel level,Town town,BlockPos centre) {
        return Works.ripe(level,centre,fieldRadius(town));
    }

    // Work reservations belong only to the current server session. Reload resolves from the
    // actual order, the worker's current shift and the warehouse rather than a saved lock.
    private record Assignment(UUID worker,Job job,Plot plot,int stage,boolean upgrade,long since) {
        boolean matches(Town t,int tile) {
            Person p=t.people.get(worker);
            return p!=null && p.alive() && p.job==job && t.plots.get(tile)==plot && plot.order==null
                && plot.stage==stage && plot.upgrading==upgrade && (job==Job.BUILD ? plot.pending() : plot.built);
        }
    }
    private static final class Dispatch {
        final Map<Integer,Assignment> assigned=new HashMap<>();
        final Map<BlockPos,Long> doors=new HashMap<>();
        final Set<Integer> used=new HashSet<>();
    }
    private static final Map<Town,Dispatch> ACTIVE=new WeakHashMap<>();
    static Person worker(Town town,int tile) {
        Dispatch d=ACTIVE.get(town);
        Assignment a=d==null?null:d.assigned.get(tile);
        return a!=null && a.matches(town,tile) ? town.people.get(a.worker) : null;
    }

    private static boolean standing(ServerLevel level,BlockPos pos) {
        return Works.free(level,pos) && !level.isOutsideBuildHeight(pos.above())
            && Works.clear(level.getBlockState(pos)) && level.getBlockState(pos.above()).isAir()
            && level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP);
    }

    private static void gate(ServerLevel level,Set<BlockPos> choices,BlockPos column,Works.Design order,int search) {
        for (int i=0;i<=2*search;i++) {
            int dy=i%2==0 ? -i/2 : (i+1)/2;
            BlockPos feet=column.above(dy);
            if (!standing(level,feet)) continue;
            if (order!=null) {
                if (order.blocks().containsKey(feet) || order.blocks().containsKey(feet.above())) continue;
                // Keep a gap from the wall: vanilla navigation can finish slightly off centre.
                if (search>0 && nearWall(feet,order)) continue;
            }
            choices.add(feet);
            return;
        }
    }

    private static boolean nearWall(BlockPos feet,Works.Design order) {
        for (Direction side:Direction.Plane.HORIZONTAL) {
            BlockPos next=feet.relative(side);
            if (order.blocks().containsKey(next) || order.blocks().containsKey(next.above())) return true;
        }
        return false;
    }

    /** Test real air and walkable support at the rotated entrance and edges, including raised pads. */
    static Set<BlockPos> approaches(ServerLevel level,Town town,int tile,Plot plot,Works.Design order) {
        var gates=new LinkedHashSet<BlockPos>();
        BlockPos at=town.spot(tile);
        int search=town.stride==17 ? Math.min(5,Math.abs(plot.rise)+2) : 0;
        if (order==null && plot.zone==Zone.MILL && town.stride==17) {
            Direction front=Direction.from2DDataValue(plot.quarterTurns);
            for (int r:new int[]{3,5,6}) gate(level,gates,at.relative(front,r),null,search);
            if (!gates.isEmpty()) return gates;
        }
        // Leave a full standing block outside even a 17-wide factory floor. Check the two
        // sites independently so a path blocked at the original door doesn't strand a crew.
        if(order!=null&&plot.plant!=null){
            for(int r=8;r<=10;r++)for(int dx:new int[]{0,-2,2}){
                for(int offset=0;offset<=(plot.merged()?17:0);offset+=17){
                    BlockPos centre=PlantBuilding.at(town,tile,plot,offset,0,0);
                    for(int sign:new int[]{-1,1}){
                        gate(level,gates,centre.offset(dx,0,r*sign),order,search);
                        gate(level,gates,centre.offset(r*sign,0,dx),order,search);
                    }
                }
                if(gates.size()>=20)break;
            }
            return gates;
        }
        int radius=order==null ? (plot.zone==Zone.FIELD ? fieldRadius(town)+2 : town.stride/2) : town.stride/2+1;
        int from=town.stride==17 && order!=null ? 6 : radius;
        for (int r=from; r<=radius; r++) for (int dx:new int[]{0,-1,1,-2,2}) {
            if (town.stride==5 && Math.abs(dx)>1) continue;
            for (int sign:new int[]{-1,1}) {
                gate(level,gates,at.offset(dx,0,r*sign),order,search);
                gate(level,gates,at.offset(r*sign,0,dx),order,search);
            }
            if (gates.size()>=12) return gates;
        }
        return gates;
    }

    static boolean travel(Villager v,Set<BlockPos> targets) {
        if (targets.isEmpty()) return false;
        var nav=v.getNavigation();
        var path=nav.getPath();
        if (nav.isInProgress() && path!=null && targets.contains(path.getTarget())) return true;
        path=nav.createPath(targets,0);
        if (path==null || path.getEndNode()==null) return false;
        if (!path.canReach()) {
            // A diagonal across 5 × 17 lots can exceed the villager's follow range.
            // Accept an intermediate endpoint only when it clearly advances a long trip.
            BlockPos dest=path.getTarget();
            double distance=v.blockPosition().distSqr(dest);
            if (distance<=24*24 || path.getEndNode().asBlockPos().distSqr(dest)>distance*0.75) return false;
        }
        return nav.moveTo(path,0.65);
    }

    private static void rest(ServerLevel level,Villager v,Person p,BlockPos bed) {
        if (v.isSleeping()) {
            if (bed!=null && v.getSleepingPos().filter(bed::equals).isPresent()) { p.task="已就寝"; return; }
            v.stopSleeping();
        }
        if (bed==null || !Works.free(level,bed)) { p.task="无可用床位"; return; }
        var state=level.getBlockState(bed);
        if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART)!=BedPart.HEAD
                || state.getValue(BedBlock.OCCUPIED)) { p.task="床位被占用或已变化"; return; }
        Direction toFoot=state.getValue(BedBlock.FACING).getOpposite();
        BlockPos foot=bed.relative(toFoot);
        Set<BlockPos> targets=new LinkedHashSet<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side!=toFoot) targets.add(bed.relative(side));
            if (side!=toFoot.getOpposite()) targets.add(foot.relative(side));
        }
        targets.removeIf(pos -> !standing(level,pos));
        if (targets.contains(v.blockPosition())) {
            v.getNavigation().stop();
            v.startSleeping(bed);
            p.task="已就寝";
        } else p.task=travel(v,targets) ? "下班回家" : "卧室通道不畅 · "+bed.toShortString();
    }

    /** Vanilla door interaction normally lives in the removed villager brain. Only open our own
     * planned wooden doors, and close only those opened by this scheduler once the passage clears. */
    private static void openDoor(ServerLevel level,Town town,Villager v,Dispatch jobs,long now) {
        var path=v.getNavigation().getPath();
        if (path==null || path.isDone()) return;
        for (int n=path.getNextNodeIndex(); n<Math.min(path.getNodeCount(),path.getNextNodeIndex()+2); n++) {
            BlockPos at=path.getNodePos(n);
            if (v.distanceToSqr(at.getCenter())>6.25 || !Works.free(level,at) || Works.protectsSpawn(level,at)) continue;
            var state=level.getBlockState(at);
            if (!state.is(Blocks.OAK_DOOR) || state.getValue(DoorBlock.OPEN) || state.getValue(DoorBlock.POWERED)) continue;
            int tile=parcel(at.getX()-town.centre.getX(),at.getZ()-town.centre.getZ(),town.stride);
            Plot plot=town.plots.get(tile);
            if (plot==null || !plot.built || plot.zone!=Zone.HOME && plot.zone!=Zone.MILL) continue;
            var planned=Works.completed(town,tile).blocks().get(at);
            if (planned==null || !planned.is(Blocks.OAK_DOOR)) continue;
            ((DoorBlock)Blocks.OAK_DOOR).setOpen(v,level,state,at,true);
            jobs.doors.put(at,now+60);
        }
    }

    private static void closeDoors(ServerLevel level,Dispatch jobs,long now) {
        jobs.doors.entrySet().removeIf(e -> {
            BlockPos at=e.getKey();
            if (e.getValue()>now) return false;
            if (!Works.free(level,at) || Works.protectsSpawn(level,at)) return true;
            var state=level.getBlockState(at);
            if (!state.is(Blocks.OAK_DOOR) || !state.getValue(DoorBlock.OPEN) || state.getValue(DoorBlock.POWERED)) return true;
            if (!level.getEntities((Entity)null,new AABB(at).expandTowards(0,1,0).inflate(0.75), Entity::isAlive).isEmpty()) return false;
            ((DoorBlock)Blocks.OAK_DOOR).setOpen(null,level,state,at,false);
            return true;
        });
    }
    private static void clearEntrance(Villager v,Town town) {
        if (v.distanceToSqr(town.centre.south().getCenter())<2.25)
            approach(v,town.centre.west().south(),0.8);
    }

    private static int sawLimit(Town town,BarrelBlockEntity box,int capacity) {
        int logs=Works.stock(box,Items.OAK_LOG);
        int needed=0;
        for (var e:town.plots.entrySet()) {
            Plot order=e.getValue();
            if (!order.pending()) continue;
            int cost=Works.plan(town,e.getKey(),order.zone).cost().getOrDefault(Items.OAK_LOG,0);
            if (cost<=logs) needed=Math.max(needed,cost);
        }
        return Math.min(capacity,logs-needed);
    }

    static String operate(ServerLevel level,Town town,int tile,Job job,Entity worker) {
        Plot plot=town.plots.get(tile); BarrelBlockEntity box=Works.depot(level,town);
        if (box==null || plot==null || !Works.free(level,town.spot(tile))) return "工地或镇仓不可用";
        if (plot.legacyPlant)return PlantBuilding.LEGACY;
        if (!worker.isAlive() || worker.level()!=level || !PlantBuilding.near(town,tile,worker))
            return "请靠近目标中心12格内施工";
        if (job==Job.BUILD && plot.pending()) {
            boolean upgrade=plot.upgrading;
            String problem=Works.build(level,town,tile,worker);
            if (problem!=null) return problem;
            town.log(level.getGameTime(),worker.getName().getString()+(upgrade?"完成扩建 · ":"建成")+label(plot)+" · "+town.spot(tile).toShortString());
            return null;
        }
        if (!plot.built || !Works.intact(level,town,tile,plot.zone)) return "建筑未完工或受损";
        if (plot.zone==Zone.MILL && plot.plant==null && (job==Job.SAW || job==Job.BAKE)) {
            if (plot.order!=null) return "正在执行百工坊委托，请先结单";
            if (level.getGameTime()<plot.nextUse) return "加工棚正在处理上一批";
            int capacity=Math.clamp(plot.stage,1,3);
            if (job==Job.SAW && worker instanceof Villager) {
                capacity=sawLimit(town,box,capacity);
                if (capacity<=0) return "原木不足，需先留足营造用料";
            }
            for (int batch=capacity;batch>0;batch--) {
                boolean done=job==Job.SAW
                    ? Works.trade(box,Map.of(Items.OAK_LOG,batch),Items.OAK_PLANKS,4*batch)
                    : Works.trade(box,Map.of(Items.WHEAT,3*batch),Items.BREAD,batch);
                if (done) {
                    plot.nextUse=level.getGameTime()+60;
                    return null;
                }
            }
            return job==Job.SAW?"缺原木或镇仓已满":"缺3份小麦或镇仓已满";
        }
        if (job==Job.FARM && plot.zone==Zone.FIELD) {
            if (!(worker instanceof ServerPlayer) && !EventHooks.canEntityGrief(level,worker)) return "居民无权收割";
            int radius=fieldRadius(town);
            var cropPlan=Works.completed(town,tile).blocks();
            for (int x=-radius; x<=radius; x++) for (int z=-radius; z<=radius; z++) {
                BlockPos wheat=town.spot(tile).offset(x,1,z);
                if (!cropPlan.containsKey(wheat) || !cropPlan.get(wheat).is(Blocks.WHEAT)) continue;
                if (!Works.free(level,wheat)) continue;
                var old=level.getBlockState(wheat);
                if (!old.is(Blocks.WHEAT) || old.getValue(CropBlock.AGE)!=7) continue;
                if (worker instanceof ServerPlayer player && !level.mayInteract(player,wheat)) return "不可在此收割";
                if (!(worker instanceof ServerPlayer) && Works.protectsSpawn(level,wheat)) return "出生地保护内不可派工";
                if (!level.setBlockAndUpdate(wheat,Blocks.WHEAT.defaultBlockState())) return "作物未变动";
                if (Works.trade(box,Map.of(),Items.WHEAT,1)) return null;
                level.setBlockAndUpdate(wheat,old);
                return "镇仓已满";
            }
            return "等待小麦成熟，空地请手动补种";
        }
        return "没有相应岗位";
    }

    private static boolean compatible(Job job,Plot plot) {
        return switch (job) {
            case BUILD -> plot.pending();
            case FARM -> plot.built && plot.zone==Zone.FIELD;
            case SAW,BAKE -> plot.built && plot.zone==Zone.MILL && plot.plant==null && plot.order==null;
            case REST -> false;
        };
    }

    private static void duty(ServerLevel level,Town town,Person p,Villager v,long now,Dispatch jobs) {
        if (p.job==Job.REST) { p.task="休养"; clearEntrance(v,town); return; }
        if (p.nextWork>now) return;
        if (p.job==Job.BUILD && (Shipyard.work(level,town,p,v,now)||Dock.work(level,town,p,v,now)))return;
        String reason="无相应建筑或订单";
        BarrelBlockEntity box=Works.depot(level,town);
        if (box==null) return;
        List<Integer> orders=new ArrayList<>(town.plots.keySet());
        orders.sort(Comparator.comparingInt(tile -> {
            Assignment a=jobs.assigned.get(tile);
            if (a!=null && a.worker.equals(p.id)) return -2;
            Plot plot=town.plots.get(tile);
            if (p.job==Job.BUILD && plot.upgrading) return 1;
            if (p.job!=Job.BUILD && plot.upgrading) return 2;
            return 0;
        }));
        for (int tile:orders) {
            Plot plot=town.plots.get(tile);
            if (!compatible(p.job,plot)) continue;
            if (jobs.used.contains(tile)) { reason="同事正在作业"; continue; }
            Assignment task=jobs.assigned.get(tile);
            if (task!=null && !task.worker.equals(p.id)) { reason="同事已接手"+label(plot); continue; }
            BlockPos at=town.spot(tile);
            if (task!=null) {
                if (now-task.since>500) {
                    v.getNavigation().stop();
                    jobs.assigned.remove(tile);
                    reason="通道受阻，稍后重试 "+at.toShortString();
                    continue;
                }
                if (v.getNavigation().isInProgress()) {
                    openDoor(level,town,v,jobs,now);
                    return;
                }
                jobs.assigned.remove(tile);
            }
            Works.Design design=null;
            if (p.job==Job.BUILD) {
                design=Works.plan(town,tile,plot.zone);
                if (!Works.canAfford(box,design)) { reason=label(plot)+" · "+Works.shortage(box,design); continue; }
                String issue=Works.survey(level,town,tile,plot.zone,null);
                if (issue!=null) { reason=issue; continue; }
            } else {
                if (p.job==Job.FARM && !ripe(level,town,at)) { reason="等待小麦成熟"; continue; }
                if (plot.zone==Zone.MILL && now<plot.nextUse) { reason="加工坊正忙"; continue; }
                if (!Works.intact(level,town,tile,plot.zone)) { reason="场地需要修缮或未加载"; continue; }
            }
            Set<BlockPos> gates=approaches(level,town,tile,plot,design);
            if (gates.isEmpty()) { reason="请让工地一侧留有两格净空 "+at.toShortString(); continue; }
            if (!gates.contains(v.blockPosition())) {
                if (!travel(v,gates)) { reason="无法到达 "+at.toShortString()+"，请留出通道"; continue; }
                jobs.assigned.put(tile,task!=null ? task : new Assignment(p.id,p.job,plot,plot.stage,plot.upgrading,now));
                p.task="前往"+label(plot)+" · "+at.toShortString();
                openDoor(level,town,v,jobs,now);
                return;
            }
            v.getNavigation().stop();
            jobs.used.add(tile);
            String result=operate(level,town,tile,p.job,v);
            if (result==null) {
                v.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                p.experience.merge(p.job,p.insight>=8?2:1,Integer::sum);
                p.nextWork=now+Math.max(80,280-p.craft*10-p.level()*10);
                p.task="已完成"+p.job.title+" · "+label(plot);
                return;
            }
            reason=result;
            if (p.job!=Job.FARM && p.job!=Job.BUILD) break;
        }
        clearEntrance(v,town);
        p.task=reason; p.nextWork=now+100;
    }

    private static boolean expand(ServerLevel level,Town town,BarrelBlockEntity box,Zone zone) {
        if (town.stride!=17 || (zone!=Zone.HOME && zone!=Zone.MILL)) return false;
        int rank=Math.min(3,Works.level(town));
        for (var e:town.plots.entrySet()) {
            Plot plot=e.getValue();
            if (plot.zone!=zone || plot.plant!=null || plot.pending() || plot.stage>=rank || !Works.intact(level,town,e.getKey(),zone)) continue;
            // Quote the additional wing only. Works.upgrade also checks any extra foundation dirt.
            if (Works.canAfford(box,Works.next(town,e.getKey())) && Works.upgrade(level,town,e.getKey(),null)==null) return true;
        }
        return false;
    }

    private static void planTown(ServerLevel level,Town town,BarrelBlockEntity box,long now,int beds) {
        Set<Zone> pending=EnumSet.noneOf(Zone.class);
        boolean industryPending=false;
        int fields=0,mills=0,houses=0;
        for (var e:town.plots.entrySet()) {
            Plot plot=e.getValue();
            if (plot.plant!=null){industryPending|=plot.pending();continue;} // A factory cannot saw timber or bake food.
            if (plot.pending()) pending.add(plot.zone);
            if (!plot.built || !Works.intact(level,town,e.getKey(),plot.zone)) continue;
            switch (plot.zone) {
                case FIELD -> fields++;
                case MILL -> mills++;
                case HOME -> houses++;
                default -> {}
            }
        }
        int living=town.living(),bread=Works.stock(box,Items.BREAD);
        Zone need=demand(living,beds,pending.contains(Zone.HOME)?1:0,
            fields+(pending.contains(Zone.FIELD)?1:0),mills+(mills==0 && pending.contains(Zone.MILL)?1:0),bread);
        // Keep the first dormitory, food supply and workshop moving even if a different
        // order is waiting for supplies. Never spend their budget on an optional wing.
        if (houses>0 || pending.contains(Zone.HOME)) {
            if (fields==0 && !pending.contains(Zone.FIELD)) need=Zone.FIELD;
            else if (mills==0 && !pending.contains(Zone.MILL)) need=Zone.MILL;
        }
        if (need==Zone.HOME && houses>0 && (fields==0 || mills==0)) return;
        if (need!=null && pending.contains(need)) return;
        // A waterfront district is explicit consent to one berth. Never displace an
        // essential project, use unzoned land or leave an unfunded automatic order.
        if(wharfRequested(town.stride,Works.level(town),town.districts,town::occupied,
            need==null && !industryPending && pending.isEmpty() && fields>0 && houses>0 && mills>0,town.count(Zone.WHARF)>0)) {
            ServerPlayer owner=level.getServer().getPlayerList().getPlayer(town.owner);
            if(owner!=null&&owner.serverLevel()==level){
                int berth=Works.choose(level,town,Zone.WHARF,owner);
                if(berth>=0){
                    Plot wharf=Works.reserve(level,town,berth,Zone.WHARF,owner);
                    if(wharf!=null){
                        Works.Design plan=Works.next(town,berth);
                        if(Works.canAfford(box,plan)){
                            town.log(now,"临水派工 · "+Works.label(town,wharf)+" "+town.spot(berth).toShortString());
                            return;
                        }
                        town.plots.remove(berth);
                        town.notice="备料后可建货亭 · "+Works.shortage(box,plan);
                    }
                }else town.notice="货亭待选址 · 请在地图复核已建道路、水深与地基。";
            }
        }
        if (fields>0 && mills>0) {
            if (need==Zone.HOME && expand(level,town,box,Zone.HOME)) return;
            if (need==null && !industryPending && pending.isEmpty() && (living>=3 || bread<3*living || Works.stock(box,Items.WHEAT)>=6))
                expand(level,town,box,Zone.MILL);
        }
        if (need==null) return;
        int tile=Works.choose(level,town,need,level.getServer().getPlayerList().getPlayer(town.owner));
        Plot order=tile<0 ? null : Works.reserve(level,town,tile,need,level.getServer().getPlayerList().getPlayer(town.owner));
        if (order==null) town.notice="请为"+need.title+"整理空地或调整候选区";
        else town.log(now,"安排"+label(order)+" · "+town.spot(tile).toShortString());
    }

    private static void govern(ServerLevel level,Town town,BarrelBlockEntity box,long now,int beds) {
        PlantBuilding.expand(level,town,box);
        Person governor=town.people.get(town.governor);
        if (town.autonomy && governor!=null && !governor.sick && governor.missed==0 && present(level,town,governor)!=null) {
            planTown(level,town,box,now,beds);
            assign(level,town,box,now);
        }
        if (town.migration && now>=town.nextArrival && beds-town.living()>=2) {
            String problem=arrive(level,town,null); if (problem!=null) town.notice=problem;
        }
        if (town.families) {
            List<Person> adults=town.people.values().stream().filter(p -> p.alive() && p.age(now)>=18 && !p.sick && present(level,town,p)!=null).toList();
            for (Person a : adults) {
                if (a.spouse==null) {
                    for (Person b:adults) if (marry(town,a,b.id,now)) return;
                } else if (town.people.containsKey(a.spouse) && now>=town.nextBirth && beds>town.living()
                    && Works.stock(box,Items.BREAD)>=3*(town.living()+1) && arrive(level,town,a)==null) return;
            }
        }
    }

    /** Dispatch available residents to real bottlenecks. A locked role always takes precedence. */
    private static void assign(ServerLevel level,Town town,BarrelBlockEntity box,long now) {
        boolean ready=false, ripe=false, mill=false, saw=false;
        int buildCount=0;
        int logs=Works.stock(box,Items.OAK_LOG), boards=Works.stock(box,Items.OAK_PLANKS);
        for (var e:town.plots.entrySet()) {
            Plot plot=e.getValue(); BlockPos at=town.spot(e.getKey());
            if (plot.pending()) {
                Works.Design plan=Works.plan(town,e.getKey(),plot.zone);
                if (Works.canAfford(box,plan) && Works.survey(level,town,e.getKey(),plot.zone,null)==null) {
                    ready=true; buildCount++;
                }
                if (boards<plan.cost().getOrDefault(Items.OAK_PLANKS,0) && logs>plan.cost().getOrDefault(Items.OAK_LOG,0)) saw=true;
            }
            if (plot.built && plot.zone==Zone.FIELD && ripe(level,town,at) && Works.intact(level,town,e.getKey(),plot.zone)) ripe=true;
            else if (plot.zone==Zone.MILL && plot.plant==null && plot.order==null && Works.intact(level,town,e.getKey(),plot.zone)) mill=true;
        }
        if(Shipyard.ready(level,town)){ready=true;buildCount++;}
        if(Dock.ready(level,town)){ready=true;buildCount++;}
        List<Job> jobs=priorities(ready,ripe,mill,saw && sawLimit(town,box,1)>0,
            Works.stock(box,Items.WHEAT),Works.stock(box,Items.BREAD),town.living());
        for (int n=1;n<buildCount;n++) jobs.add(Job.BUILD);
        List<Person> staff=town.people.values().stream().filter(r -> r.alive() && r.age(now)>=18 && !r.sick && r.missed==0
            && !TownShops.busy(town,r) && working(level.getDayTime(),r.night) && present(level,town,r)!=null).toList();
        for (Person r:staff) if (r.pinned) jobs.remove(r.job);
        // Let a worker already on the way keep a needed assignment across the planning boundary.
        Set<UUID> retained=new HashSet<>();
        for (var entry:ACTIVE.get(town).assigned.entrySet()) {
            Person r=town.people.get(entry.getValue().worker);
            if (r!=null && !r.pinned && staff.contains(r) && entry.getValue().matches(town,entry.getKey())
                && jobs.remove(r.job)) retained.add(r.id);
        }
        for (Person r:staff) if (!r.pinned) {
            if (retained.contains(r.id)) continue;
            Job next=jobs.isEmpty()?Job.REST:jobs.removeFirst();
            if (r.job!=next) {
                r.job=next;
                r.task="镇长派岗 · "+next.title;
                present(level,town,r).getNavigation().stop();
            }
        }
        if (ready && staff.stream().noneMatch(r -> r.job==Job.BUILD))
            town.notice="材料已齐，当前班次无人营造。请安排健康、有粮的成年镇民或亲建。";
    }

    static void tick(ServerLevel level,Town town,long now) {
        if (!level.isPositionEntityTicking(town.centre)) return;
        BarrelBlockEntity box=Works.depot(level,town);
        if (box==null) return;
        Shipyard.tick(level,town,now);
        Dispatch jobs=ACTIVE.computeIfAbsent(town,ignored->new Dispatch());
        jobs.used.clear();
        closeDoors(level,jobs,now);
        List<BlockPos> beds=beds(level,town);
        if (!town.charter.running&&now%200==0) govern(level,town,box,now,beds.size());
        jobs.assigned.entrySet().removeIf(entry -> {
            Assignment a=entry.getValue();
            Person p=town.people.get(a.worker);
            Villager v=p==null?null:present(level,town,p);
            if (v!=null && a.matches(town,entry.getKey()) && !TownShops.busy(town,p) && !p.sick && p.missed==0 && working(level.getDayTime(),p.night)) return false;
            if (v!=null) v.getNavigation().stop();
            return true;
        });
        int resident=0;
        for (Person p:town.people.values()) {
            if (!p.alive()) continue;
            BlockPos bed=resident<beds.size() ? beds.get(resident) : null;
            resident++;
            Villager v=present(level,town,p);
            if (v==null) { p.task="本人离开加载区"; continue; }
            ResidentLook.update(v,town,p);
            int age=p.age(now);
            if (age>=70+p.health*2) { v.kill(); continue; }
            if (age<18 && v.getAge()>-1200) v.setAge(-24000);
            if (age>=18 && v.isBaby()) {
                v.setAge(0); schedule(v,level); town.log(now,p.name+"成年");
                if (town.governor==null) { town.governor=p.id; town.log(now,p.name+"成年后接掌镇务"); }
            }
            if (now>=p.nextMeal) {
                p.nextMeal=now+DAY;
                if (TownShops.meal(box)) { p.missed=0; v.heal(1); }
                else p.missed++;
                if (level.random.nextInt(100)<(age>=60?8:2)+(10-p.health)) p.sick=true;
                if (p.sick || p.missed>1) v.hurt(level.damageSources().starve(),2);
            }
            if (!v.isAlive()) continue;
            if (!working(level.getDayTime(),p.night)) {
                rest(level,v,p,bed);
                openDoor(level,town,v,jobs,now);
                continue;
            }
            if (v.isSleeping()) v.stopSleeping();
            if (age<18) { p.task="未成年，在家学习"; clearEntrance(v,town); continue; }
            if (p.sick || p.missed>0) { p.task=p.sick?"患病，请在居民页医治":"缺粮，镇仓补充面包后请在居民页照料"; continue; }
            if(town.charter.claimed(p.id,now)){openDoor(level,town,v,jobs,now);continue;}
            if(TownShops.work(level,town,p,v,now)){openDoor(level,town,v,jobs,now);continue;}
            if(PlantLogistics.work(level,town,p,v,now)){openDoor(level,town,v,jobs,now);continue;}
            duty(level,town,p,v,now,jobs);
        }
    }

    private Residents() {}
}
