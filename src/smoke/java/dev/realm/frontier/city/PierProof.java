package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import dev.realm.frontier.fleet.YardPlans;
import dev.realm.frontier.fleet.FleetPlans;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Screenshot;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Only for FreshWorldSmoke's disposable, non-LAN world. Build a level shore, supply a real
 * depot and advance resident work deadlines. Never write a plot, job, rank or completion flag. */
@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class PierProof {
    private static final int TILE = 14, EAST = 1, DROP = 1;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final TicketType<ChunkPos> FIXTURE =
        TicketType.create("realm_pier_smoke", Comparator.comparingLong(ChunkPos::toLong));
    private final List<ChunkPos> tickets = new ArrayList<>();
    private CompletableFuture<Boolean> pending;
    private BlockPos centre, gate;
    private UUID seal, builder;
    private final UUID[] bins = new UUID[2];
    private long clock;
    private int phase, row = -102, attempts, resumeAt, batches;

    private static void require(boolean ok, String error) {
        if (!ok) throw new AssertionError("PierProof: " + error);
    }
    private static void log(String message) { System.out.println("REALM_PIER " + message); }

    private boolean capturing,oldHud;
    private int frames;
    public boolean step(Minecraft mc, String name, boolean reopen) {
        if(capturing){
            mc.options.hideGui=true;
            mc.player.setYRot(132);mc.player.setXRot(30);
            if(++frames<40)return false;
            Screenshot.grab(mc.gameDirectory,"pier-"+name+".png",mc.getMainRenderTarget(),s->{});
            mc.options.hideGui=oldHud;
            capturing=false;
            return true;
        }
        if (pending != null) {
            if (!pending.isDone()) return false;
            boolean done = pending.join();
            pending = null;
            if(done&&reopen){
                oldHud=mc.options.hideGui;
                capturing=true;
                return false;
            }
            if (done) return true;
        }
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        pending = server.submit(() -> {
            var owner = server.getPlayerList().getPlayer(id);
            require(Boolean.getBoolean("realm.smoke") && Boolean.getBoolean("realm.pier")
                && name.startsWith("Proof-") && server.getWorldData().getLevelName().equals(name)
                && server.isSingleplayer() && !server.isPublished() && server.getPlayerCount() == 1
                && owner != null && server.isSingleplayerOwner(owner.getGameProfile())
                && owner.serverLevel() == server.overworld() && server.isSameThread(), "not an isolated smoke world");
            boolean release = true;
            try {
                release = run(owner, reopen);
                return release;
            } finally {
                if (release) {
                    for (var chunk : tickets) server.overworld().getChunkSource().removeRegionTicket(FIXTURE, chunk, 0, chunk);
                    tickets.clear();
                }
            }
        });
        return false;
    }

    private boolean run(ServerPlayer p, boolean reopen) {
        var w = p.serverLevel();
        var book = TownBook.get(p.server);
        if (tickets.isEmpty()) {
            if (!reopen) {
                require(phase == 0 && book.towns.isEmpty(), "existing town or repeated setup");
                centre = p.blockPosition().atY(Math.max(320, p.getBlockY() + 96));
                gate = centre.east(34);
            } else require(phase == 4 && seal != null, "unexpected reload");
            // Temporary FULL tickets keep the far ends of the 209-block slip available. They do
            // not force entity ticks, modify render settings, or survive a save/restart.
            ChunkPos.rangeClosed(new ChunkPos(centre.offset(-26,0,-108)), new ChunkPos(gate.offset(76,0,123)))
                .forEach(c -> { tickets.add(c); w.getChunkSource().addRegionTicket(FIXTURE, c, 0, c); });
            attempts = 0;
            log("loading " + tickets.size() + " fixture chunks, reopen=" + reopen);
            return false;
        }
        if (!w.hasChunksAt(centre.offset(-26,0,-108), gate.offset(76,0,123))
            || !w.isPositionEntityTicking(centre) || !w.isPositionEntityTicking(gate)) {
            require(++attempts < 700, "fixture not loaded");
            return false;
        }
        if (phase == 0) {
            var drawings = YardPlans.freighters();
            require(drawings.size() == 4 && drawings.stream().map(d -> d.id()).distinct().count() == 4,
                "expected all four freighter plans, got " + drawings.stream().map(d -> d.id()).toList());
            log("PASS four live freighter drawings " + drawings.stream().map(d -> d.id()).toList());
            // The biome sampler can choose a neighbouring 4x4x4 cell, including the one
            // ABOVE a water surface. Surround the disposable pool before filling it.
            var plains=net.minecraft.world.level.biome.Biomes.PLAINS;
            var warm=w.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
                .getHolderOrThrow(plains);
            for(int z=-108;z<124;z+=16){
                var climate=net.minecraft.server.commands.FillBiomeCommand.fill(w,gate.offset(0,-8,z),gate.offset(76,8,Math.min(z+15,123)),warm);
                require(climate.left().isPresent(),"fixture biome "+climate);
            }
            for(var b:BlockPos.betweenClosed(gate.offset(9,-1,-101),gate.offset(69,0,116)))
                require(w.getBiome(b).is(plains),"cold pocket at "+b);
            log("PASS isolated basin water and air sampled as plains");
            w.setDayTime(3000);
            for (var b : BlockPos.betweenClosed(centre.offset(-26,-1,-26), centre.offset(41,-1,26)))
                place(w, b, Blocks.STONE);
            p.teleportTo(centre.getX() + .5, centre.getY(), centre.getZ() - 1.5);
            phase = 1;
        }
        if (phase == 1) {
            // Water is one step below land. Two source layers support piles and a small launch only.
            for (int i = 0; i < 12 && row <= 117; i++, row++) {
                for (int x = 8; x <= 70; x++) for (int y = -3; y <= -1; y++) {
                    boolean wall = x == 8 || x == 70 || row == -102 || row == 117 || y == -3;
                    if (wall) place(w, gate.offset(x, y, row), Blocks.STONE);
                }
            }
            if (row > 117) {
                // Finish all retaining walls before the first water tick.
                for (var pos : BlockPos.betweenClosed(gate.offset(9,-2,-101),gate.offset(69,-1,116)))
                    place(w,pos,Blocks.WATER);
                phase = 2;
            }
            return false;
        }
        if (phase == 2) {
            found(p);
            phase = 3;
            return false;
        }
        var town = book.towns.get(seal);
        require(book.towns.size() == 1 && town != null && town.owner.equals(p.getUUID())
            && town.stride == 17 && town.centre.equals(centre) && town.spot(TILE).equals(gate)
            && town.living() == 1 && builder.equals(town.governor), "lost town or governor");
        var worker = town.people.get(builder);
        var citizen = Residents.present(w, town, worker);
        if (phase == 4 && citizen == null && attempts++ < 200) return false;
        require(citizen != null && worker.job == Job.BUILD, "missing resident builder");
        var plot = town.plots.get(TILE);
        require(plot != null && plot.built && plot.zone == Zone.WHARF && plot.quarterTurns == EAST
            && plot.dock != null && plot.dock.waterDrop == DROP, "lost wharf or waterline");
        if (phase == 4) {
            require(reopen && plot.stage == 2 && plot.dock.stage == 1 && plot.dock.done == resumeAt,
                "lost in-progress extension at " + resumeAt + ", got " + plot.dock.done);
            verifyBins(w, town, plot);
            log("PASS reopen partial extension cursor=" + resumeAt + " and two sealed trade barrels");
            phase = 5;
        }
        return build(p, town, plot, worker, citizen);
    }

    private static void place(ServerLevel w, BlockPos pos, Block block) {
        require(w.isEmptyBlock(pos) && w.setBlock(pos.immutable(), block.defaultBlockState(), FLAGS),
            "fixture occupied at " + pos);
    }

    private static void click(ServerPlayer p, int index) {
        require(p.containerMenu instanceof Panel panel && panel.clickMenuButton(p, index), "rejected menu index " + index);
    }

    private static void choose(ServerPlayer p, String prefix) {
        var menu = (Panel)p.containerMenu;
        for (int i = 0; i < menu.size(); i++) {
            if (menu.icon(i).getHoverName().getString().startsWith(prefix)) { click(p,i); return; }
        }
        throw new AssertionError("PierProof: missing menu entry " + prefix);
    }

    private static void supply(BarrelBlockEntity box, Map<Item,Integer> bill) {
        require(box != null && box.isEmpty(), "unexpected existing stock");
        int slot = 0;
        for (var e : bill.entrySet()) {
            for (int left = e.getValue(); left > 0;) {
                int n = Math.min(left, e.getKey().getDefaultMaxStackSize());
                require(slot < box.getContainerSize(), "material overflow " + bill);
                box.setItem(slot++, new ItemStack(e.getKey(), n));
                left -= n;
            }
        }
        box.setChanged();
    }

    private static void stock(BarrelBlockEntity box, Map<Item,Integer> expected) {
        var actual = new HashMap<Item,Integer>();
        for (int i = 0; i < box.getContainerSize(); i++) {
            var stack = box.getItem(i);
            if (!stack.isEmpty()) actual.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        require(expected.equals(actual), "stock " + actual + " expected " + expected);
    }

    private void found(ServerPlayer p) {
        var w = p.serverLevel();
        require(p.blockPosition().equals(centre.north(2)) && p.getInventory().add(new ItemStack(Items.BARREL)),
            "start at camp with one barrel");
        p.setYRot(0);
        Frontier.tab(p,1);
        choose(p,"消耗1木桶");
        p.closeContainer();
        var town = TownBook.get(p.server).towns.values().iterator().next();
        seal = town.seal;
        var box = Works.depot(w,town);
        require(town.centre.equals(centre) && town.stride == 17 && p.getInventory().countItem(Items.BARREL) == 0,
            "paid town centre");
        supply(box, Map.of(Items.WHITE_BED,1, Items.BREAD,3));
        for (var button : List.of("搭开拓营床", "迎接首位开拓者")) {
            Frontier.tab(p,1);
            choose(p,"居民 ·");
            choose(p,button);
            p.closeContainer();
        }
        builder = town.governor;
        require(builder != null && town.living() == 1 && box.isEmpty(), "one paid settler");
        var worker = Residents.present(w, town, town.people.get(builder));
        require(worker != null, "registered villager");
        // Use actual materials and the resident build operation. Only the test travel to
        // the edge of each lot is abbreviated, never the placement or its payment.
        for (int tile : new int[]{17,16,11,7,13,18}) {
            Zone zone = switch (tile) {
                case 17,13 -> Zone.ROAD;
                case 16,18 -> Zone.HOME;
                case 11 -> Zone.FIELD;
                default -> Zone.MILL;
            };
            require(Works.reserve(w,town,tile,zone,p) != null, "reserve " + zone + " at " + tile);
            payAndBuild(p,town,worker,tile);
        }
        require(Works.level(town) == 2, "expected market town");
        Frontier.tab(p,1);
        choose(p,"地图 ·");
        choose(p,"圈区 → 精确下单");
        choose(p,Zone.WHARF.title);
        click(p,TILE);
        p.closeContainer();
        require(town.plots.containsKey(TILE), "wharf order: " + Works.survey(w,town,TILE,Zone.WHARF,p));
        payAndBuild(p,town,worker,TILE);
        var plot = town.plots.get(TILE);
        require(plot.quarterTurns == EAST && gate.equals(town.spot(TILE))
            && gate.east(10).below(DROP).equals(Landing.berth(w,gate,plot)), "wrong shore alignment");
        for (int i = 0; i < 2; i++) {
            var barrel = (BarrelBlockEntity)w.getBlockEntity(Landing.bin(gate,plot,i*2-1));
            require(barrel != null && barrel.isEmpty(), "missing or nonempty cargo");
            bins[i] = barrel.getPersistentData().getUUID("RealmFreightSeal");
            barrel.setItem(0,new ItemStack(i == 0 ? Items.BRICK : Items.STRING, i+2));
            barrel.setChanged();
        }
        require(!bins[0].equals(bins[1]), "duplicate trade seals");
        verifyBins(w,town,plot);
        require(plot.stage == 1 && Dock.pending(plot) && plot.dock.stage == 0, "missing initial pier order");
        log("PASS founding, 17x17 lots, market town, east wharf and registered villager " + builder);
        clock = w.getGameTime();
    }

    private static void payAndBuild(ServerPlayer p, Town town, Villager worker, int tile) {
        var w = p.serverLevel();
        var plot = town.plots.get(tile);
        int before = plot.stage;
        var approach = town.spot(tile).west(9).above();
        worker.getNavigation().stop();
        worker.teleportTo(approach.getX()+.5,approach.getY(),approach.getZ()+.5);
        var plan = Works.plan(town,tile,plot.zone);
        var box = Works.depot(w,town);
        supply(box,plan.cost());
        String error = Residents.operate(w,town,tile,Job.BUILD,worker);
        require(error == null && plot.built && !plot.upgrading && plot.stage == before + 1
            && Works.intact(w,town,tile,plot.zone), "resident build " + tile + " stage " + (before+1) + " / " + error);
        stock(box,plan.refund() == null ? Map.of() : Map.of(plan.refund(),1));
        if (plan.refund() != null) box.clearContent();
    }

    private void verifyBins(ServerLevel w, Town town, Plot plot) {
        for (int i = 0; i < 2; i++) {
            var b = (BarrelBlockEntity)w.getBlockEntity(Landing.bin(gate,plot,i*2-1));
            require(b != null && b.getLootTable() == null && !b.getPersistentData().hasUUID(Works.STAMP)
                && town.owner.equals(b.getPersistentData().getUUID("RealmFreightOwner"))
                && bins[i].equals(b.getPersistentData().getUUID("RealmFreightSeal")), "lost trade seal " + i);
            stock(b,Map.of(i == 0 ? Items.BRICK : Items.STRING,i+2));
        }
    }

    private void detail(ServerPlayer p, String button) {
        Frontier.tab(p,1);
        choose(p,"地图 ·");
        click(p,TILE);
        choose(p,button);
        p.closeContainer();
    }

    private void tick(ServerLevel w, Town town, Plot plot, Person worker) {
        clock = Math.max(Math.max(clock+1, w.getGameTime()), Math.max(worker.nextWork, plot.dock.next));
        Residents.tick(w,town,clock);
    }

    // Deny a middle cell after the real snapshot batch has begun. No other world, player
    // or position can match the short-lived villager reference.
    private static Villager veto;
    private static BlockPos deny;
    private static boolean refused;
    @SubscribeEvent public static void protect(BlockEvent.EntityPlaceEvent event) {
        if (veto != null && event.getEntity() == veto && event.getPos().equals(deny)) {
            refused = true;
            event.setCanceled(true);
        }
    }

    private boolean obstructed;
    private BlockPos obstruction;
    private int travel;

    private boolean build(ServerPlayer p, Town town, Plot plot, Person worker, Villager resident) {
        var w = p.serverLevel();
        var box = Works.depot(w,town);
        var job = plot.dock;
        require(!job.invalid && Dock.pending(plot), "missing work " + job.note);
        require(!Shipyard.accepts(plot,"lu_ying"),"ship order allowed during pier construction");
        if (phase == 5 && job.paused) {
            require(!Dock.ready(w,town), "paused work dispatched");
            detail(p,"恢复居民建坞");
            require(!job.paused, "resume after reopen");
        }
        var template = DockPlan.of(job.stage,plot.stage,EAST,DROP);
        var batch = template.batch(job.done);
        require(!batch.steps().isEmpty() && batch.take().equals(Dock.needed(plot)), "next bill");
        if (box.isEmpty()) supply(box,batch.take());
        stock(box,batch.take());
        require(Dock.ready(w,town), "residents cannot take paid work: " + job.note);
        if (!obstructed && obstruction == null) {
            obstruction = gate.offset(batch.steps().getFirst().pos());
            require(w.getBlockState(obstruction).is(Blocks.WATER)
                && w.setBlock(obstruction,Blocks.STONE.defaultBlockState(),FLAGS), "inject pile obstruction");
        }
        if (resident.distanceToSqr(gate.above().getCenter()) > 16) {
            int before = job.done;
            tick(w,town,plot,worker);
            require(job.done == before && ++travel < 130, "resident path " + resident.blockPosition()
                + " / " + job.note + " / " + worker.task);
            stock(box,batch.take());
            return false;
        }
        if (!obstructed) {
            require(travel > 0 && job.stage == 0 && job.done == 0, "no path or early construction");
            tick(w,town,plot,worker);
            require(job.done == 0 && w.getBlockState(obstruction).is(Blocks.STONE)
                && job.note.contains(obstruction.toShortString()), "building over obstruction " + job.note);
            stock(box,batch.take());
            require(w.setBlock(obstruction,Blocks.WATER.defaultBlockState(),FLAGS), "remove pile obstruction");
            var before = new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
            for (var step : batch.steps()) {
                var at = gate.offset(step.pos());
                before.put(at,w.getBlockState(at));
            }
            veto = resident;
            deny = gate.offset(batch.steps().get(batch.steps().size()/2).pos());
            refused = false;
            try { tick(w,town,plot,worker); } finally { veto = null; }
            require(refused && job.done == 0 && job.water.isEmpty() && job.lost.isEmpty()
                && !w.captureBlockSnapshots && w.capturedBlockSnapshots.isEmpty(), "veto rollback " + job.note);
            before.forEach((at,state) -> require(w.getBlockState(at) == state, "snapshot leaked at " + at));
            stock(box,batch.take());
            obstructed = true;
            log("PASS villager path, solid obstruction and cancelled place event, full rollback without debit");
        }
        int prior = job.done;
        tick(w,town,plot,worker);
        int after = prior + batch.steps().size();
        boolean done = after == template.steps.size();
        require(done ? job.stage == plot.stage && job.done == 0 && !Dock.pending(plot) : job.done == after,
            "stage " + plot.stage + " at " + prior + " / " + job.note + " / " + worker.task);
        batches++;
        stock(box,batch.give());
        if (!batch.give().isEmpty()) { box.clearContent(); box.setChanged(); }
        for (var step : batch.steps()) {
            var at = gate.offset(step.pos());
            var expected = step.to() != null ? step.to()
                : (step.pos().getY() <= -DROP ? Blocks.WATER : Blocks.AIR).defaultBlockState();
            require(w.getBlockState(at) == expected, "incorrect batch cell " + at + " expected " + expected);
        }
        if (phase == 3 && plot.stage == 2 && !done) {
            detail(p,"暂停居民建坞");
            require(job.paused && !Dock.ready(w,town), "failed to pause for save");
            resumeAt = job.done;
            phase = 4;
            log("SAVE partial stage 2, cursor=" + resumeAt + " and two occupied trade barrels");
            return true;
        }
        if (!done) return false;
        verifyStage(w,town,plot);
        if (plot.stage == 3) {
            require(phase == 5 && Works.level(town) == 3, "stage 3 before resume or without charter");
            log("PASS three water stages, " + batches + " paid resident batches");
            smallLaunch(p,town,plot,worker);
            // Once the paid charter and launch have passed, take a camera view of this fixture only.
            p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            p.teleportTo(gate.getX()+43.5,gate.getY()+28,gate.getZ()+29.5);
            return true;
        }
        int next = plot.stage+1;
        detail(p,"扩建至 " + Wharf.title(next));
        require(plot.upgrading, "shore extension order " + next + " / " + town.notice);
        payAndBuild(p,town,resident,TILE);
        require(plot.stage == next && Dock.pending(plot) && plot.dock.stage == next-1, "missing follow-on");
        verifyBins(w,town,plot);
        travel = 0;
        return false;
    }

    private void smallLaunch(ServerPlayer p,Town t,Plot plot,Person worker){
        var level=p.serverLevel();
        var box=Works.depot(level,t);
        var design=FleetPlans.get("lu_ying");
        var cells=List.copyOf(FleetPlans.blocks(design).entrySet());
        p.teleportTo(gate.getX()+.5,gate.getY()+1,gate.getZ()+.5);
        detail(p,"下单 · "+design.title());
        var order=plot.ship;
        require(order!=null&&order.paused&&order.matches(design),"small order missing at upgraded yard");
        detail(p,"派营造工");
        require(!order.paused&&!order.manual,"failed to assign a shipwright");
        for(int i=0;i<6&&order.pendingSurvey();i++){
            clock=Math.max(clock+20,order.next);
            Shipyard.tick(level,t,clock);
        }
        require(!order.pendingSurvey(),"slip not clear: "+order.note);
        int steps=0;
        while(order.done<cells.size()&&steps++<10){
            int before=order.done;
            var batch=Shipyard.batch(cells,order);
            supply(box,batch.cost());
            clock=Math.max(Math.max(clock+20,order.next),worker.nextWork);
            Residents.tick(level,t,clock);
            require(order.done==before+batch.blocks().size()&&box.isEmpty(),"paid hull work "+before+" / "+order.note+" / "+worker.task);
        }
        require(order.done==cells.size()&&order.paused,"finished hull not waiting for launch");
        var glue=BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:super_glue"));
        require(p.getInventory().add(new ItemStack(glue)),"glue supply");
        detail(p,design.title()+" · 组装下水");
        require(plot.ship==null&&level.isEmptyBlock(order.origin.offset(design.assembler())),"unconfirmed launch");
        require(p.getInventory().items.stream().anyMatch(s->s.is(glue)&&s.getDamageValue()==1),"glue payment");
        verifyBins(level,t,plot);
        PierPlan.blocks(3,EAST,DROP).forEach((b,s)->require(level.getBlockState(gate.offset(b))==s,"launch lifted pier "+b));
        log("PASS tier 3 menu -> resident built lu_ying "+cells.size()+" blocks in "+steps+" batches -> owner native assembly, 1 glue, pier intact");
    }

    private void verifyStage(ServerLevel w, Town town, Plot plot) {
        int stage = plot.stage;
        require(Works.intact(w,town,TILE,Zone.WHARF) && plot.dock.stage == stage && plot.dock.lost.isEmpty()
            && gate.east(10).below(DROP).equals(Landing.berth(w,gate,plot)), "damaged shore or berth");
        verifyBins(w,town,plot);
        var actual = PierPlan.blocks(stage,EAST,DROP);
        actual.forEach((pos,state) -> require(w.getBlockState(gate.offset(pos)) == state,"missing pier part " + pos));
        int beam = stage == 1 ? 10 : stage == 2 ? 15 : 23;
        int bow = stage == 1 ? 30 : stage == 2 ? 59 : 100;
        int stern = stage == 1 ? 30 : stage == 2 ? 65 : 108;
        int height = stage == 3 ? 47 : 30;
        for (int x = 14; x <= 14 + 2*beam; x++) for (int z = -bow; z <= stern; z++) {
            var water = gate.offset(x,-DROP,z);
            var source = w.getBlockState(water);
            require(source.is(Blocks.WATER) && source.getFluidState().isSource(), "obstructed water " + water + " " + source);
            for (int y = 1; y <= height + 2; y++)
                if (!w.isEmptyBlock(water.above(y))) throw new AssertionError("blocked hull " + water.above(y));
        }
        log("PASS stage " + stage + " shore + " + actual.size() + " pier blocks, sealed cargo, empty "
            + (2*beam+1) + "x" + (bow+stern+1) + " berth");
    }
}
