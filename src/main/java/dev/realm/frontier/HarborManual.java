package dev.realm.frontier;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlock;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Plans are checked against the bundled NBT at build time. Never open player files in a menu. */
public final class HarborManual {
    private HarborManual() {}

    record Part(String id, int quantity) {
        int missing(int carried) { return Math.max(0, quantity - carried); }
    }
    record Plan(String name, String file, List<Part> parts) {
        int blocks() { return parts.stream().mapToInt(Part::quantity).sum(); }
        int slabs() { return parts.stream().filter(x -> x.id().endsWith("_slab")).mapToInt(Part::quantity).sum(); }
        int barrels() { return parts.stream().filter(x -> x.id().equals("minecraft:barrel")).mapToInt(Part::quantity).sum(); }
    }
    private static Part block(String name, int count) { return new Part("minecraft:" + name, count); }

    static final Plan SHIP = new Plan("北汐号", "beixi_01.nbt", List.of(
        new Part("simulated:physics_assembler", 1), new Part("simulated:red_portable_engine", 2),
        new Part("aeronautics:wooden_propeller", 2), block("barrel", 2), block("lantern", 2),
        block("stripped_spruce_log", 28), block("stripped_acacia_log", 3), block("spruce_fence", 12),
        block("birch_planks", 19), block("birch_stairs", 3), block("warped_planks", 2),
        block("warped_stairs", 8), block("warped_slab", 9), block("light_gray_wool", 28),
        block("white_wool", 7), block("red_wool", 6)));

    static final Plan STORE = new Plan("汐门货栈", "harbor_01.nbt", List.of(
        block("deepslate_tile_stairs", 176), block("stone_bricks", 38), block("light_blue_stained_glass", 32),
        block("spruce_log", 135), block("stripped_spruce_log", 97), block("stripped_warped_stem", 10),
        block("stripped_oak_log", 2), block("oak_planks", 84), block("birch_planks", 48),
        block("spruce_planks", 36), block("spruce_stairs", 47), block("warped_stairs", 24),
        block("spruce_slab", 8), block("dark_oak_slab", 2), block("warped_slab", 1),
        block("spruce_fence", 8), block("red_wool", 18), block("white_wool", 15),
        block("lantern", 12), block("chain", 3), block("ladder", 5), block("barrel", 12),
        block("crafting_table", 1), block("cartography_table", 1)));

    public static void link(Panel ui) {
        ui.add(Items.SPYGLASS, "港务图册", "记录航点、查对接状态，查看商船装卸、船厂用料、箱船班次和旧港蓝图。", HarborManual::open);
    }

    public static void open(ServerPlayer p) {
        Panel.open(p, "港务图册 · 从街道到水面", (player, ui) -> {
            ui.add(Items.WRITABLE_BOOK,"航海图 · 记录水面航点","用小船勘线，依次记录最多 12 个目标。高级船可自动航行。",dev.realm.frontier.fleet.Chart::open);
            ui.add(Items.SPRUCE_BOAT,"船厂 · 船型与驾驶","一级芦影、赤砚、潮生。二级加鹭江和锦帆，三级再加瀚岳和南洋茶轮。点击船型看备料。",dev.realm.frontier.fleet.Fleet::catalogue);
            ui.info(Items.ANVIL,"船厂扩建 · 三级船坞",
                "在工单与生产中选已建河埠货亭。工商业镇可扩建蒸汽船厂，自治城可扩建远洋造船厂。升级只扣本期增量。\n"
                +"岸厂每次落成后自动派营造工搭建或扩宽栈桥，拆料退镇仓。先完工再接船单。原装货台和双桶保留。\n"
                +"鹭江、瀚岳分别要 10、16 格深静水。船首朝北，大船优先选朝东或向西的岸线。");
            ui.info(Items.SPRUCE_SLAB,"居民建坞 · 扩建和修复",
                "工单与生产 → 选岸厂，查看本批领用、返料和受阻坐标。镇仓留足空位。领主在主世界在线，安排营造工上班。\n"
                +"旧货亭可点「交给居民建配套船坞」。手搭栈桥不会自动接管。若希望自行建坞，先暂停，再解除托管。");
            dev.realm.frontier.fleet.PortRegistry.entry(player,ui);
            ui.add(Items.HOPPER,"商船靠港 · 查对接状态",
                "对准船侧对接器基座，查看靠泊偏差、岸端安装位置和双锁状态。\n"
                +"查看甲板箱位置、自动舵返航、双灯货栈接线和安全离港步骤。",HarborManual::berthing);
            ui.info(Items.BARREL, "河埠货亭 · 城建工单",
                "17×17 新镇建好道路、住宅、麦田、加工棚各一，成为工商业镇。在城建地图选河埠货亭，前接完整道路，后靠水。地坪与路齐平或低一格。用料看本镇工单。"
                + "\n从地块中心往岸外 10 格，检查地坪同高或低一格的 3×3 水面，中心两格深，上方两格净空。灰格悬停看原因。");
            ui.info(Items.OAK_CHEST_BOAT, "箱船 · 两城往返",
                "持当地水运许可，领主站货亭装货台，面向水，在完工地块选左桶或右桶登记。角色、桶和泊位均须在同一商站 28 格内。迁站先结清运单、撤销旧班次。"
                + "\n也可在两城各用自己新放的普通木桶登记码头。两端同高、同 X 或同 Z，相距至少 6 格。水道三格宽，中心两格深，注意结冰。");
            ui.add(Items.COMPASS, "列国 · 去办班次",
                "到列国 → 货站与港口，在发站部署没人乘坐的橡木运输船。铁锭放进登记桶，点装货、选另一城码头、开往返班次。经营者在线且沿路区块加载时运行。"
                + "\n物理驳船不接自动班次。点击打开列国。", x -> Frontier.tab(x, 2));
            ui.info(Items.PAPER, "Create · 导入两张图",
                "每张图各用一张空白蓝图，在蓝图桌选文件。列表为空时检查当前实例的 schematics 文件夹。先看投影，避开已有建筑。"
                + "\n手工照建或给蓝图加农炮备料和火药。完工需逐项检查，漏放的设备手工补齐。下方清单只统计图中成品方块。");
            ui.add(Items.CRAFTING_TABLE, "汐门货栈 · 查料",
                "独立蓝图 " + STORE.file() + "，无需解锁货亭。地面占 16×15 格，含桩高 14 格。点击查看各材料缺口。", x -> list(x, STORE));
            ui.add(Items.OAK_BOAT, "北汐号 · 查料",
                "双桨驳船 " + SHIP.file() + "，宽 7、长 14、高 5 格。点击查看船体和五个设备的材料缺口。", x -> list(x, SHIP));
            ui.info(Items.LEVER, "下水 · 装配与试航",
                "先让两台引擎空着。强力胶只框船体、设备和篷顶，别粘上岸桥。移走临时支撑，按住右键拉船中物理组装器的拉杆。"
                + "\n待船浮稳，确认两轴两桨都朝尾部。在开阔水面将燃料拆成单个，分别右击引擎侧面试机。会收下整叠。尚未验证实航，长凳不能操舵。");
            ui.add(Items.ARROW, "返回城建", "回到自由镇。", x -> Frontier.tab(x, 1));
        });
    }

    // Coordinates in an unrotated Create blueprint, relative to its minimum corner.
    record CargoDeck(String title,String drawing,int centreX,int centreZ,int outlet,int y){
        String row(int inward,int above,int aft){
            int x=outlet-inward;
            return "("+(centreX-x)+" / "+(centreX+x)+", "+(y+above)+", "+(centreZ-17+aft)+")";
        }
        String positions(){
            return "船首朝北，蓝图最小角为原点。括号内为左舷 X / 右舷 X、Y、Z。\n"
                +"甲板箱 "+row(2,2,9)+"\n红杆 "+row(1,1,-1)+" · 青杆 "+row(0,1,-1)
                +"\n对接器 "+row(0,0,0)+" · 卸货闸 "+row(1,0,0);
        }
    }
    static final List<CargoDeck> DECKS=List.of(
        new CargoDeck("鹭江号与锦帆商船","lu_jiang",15,59,13,6),
        new CargoDeck("瀚岳号与南洋茶轮","han_yue",23,100,20,14));

    enum Coupling {
        RETRACTED("本端已收回","出航前，两舷都要收回。靠岸时先打开岸端开关和本舷青杆。"),
        RELEASING("正在脱离","保持红杆通电锁货，等接头完全收回再开船。"),
        SEARCHING("正在寻找对端","检查对端开关和两格空气。黄灯表示接近，红杆保持通电。"),
        PAIRED("已配对，尚未确认双锁","青灯表示找到对端。保持红杆通电，待两端都锁稳后再卸货。"),
        LOCKED("两端已锁稳","核对另一端为双灯货栈，再关闭本舷红杆。空手右击船上卸货闸可查送货进度。");
        final String title,hint;
        Coupling(String title,String hint){this.title=title;this.hint=hint;}
    }
    static Coupling coupling(boolean power,boolean retracted,boolean paired,boolean localLock,boolean remoteLock){
        if(!power)return retracted&&!paired&&!localLock?Coupling.RETRACTED:Coupling.RELEASING;
        if(!paired)return Coupling.SEARCHING;
        return localLock&&remoteLock?Coupling.LOCKED:Coupling.PAIRED;
    }
    private static String compass(Direction d){
        return switch(d){
            case EAST -> "东"; case WEST -> "西"; case NORTH -> "北"; case SOUTH -> "南";
            case UP -> "上"; case DOWN -> "下";
        };
    }
    private static String xyz(Vec3 v){
        return String.format(Locale.ROOT,"%.2f, %.2f, %.2f",v.x,v.y,v.z);
    }
    // Simulated 1.3.3 compares getTipPosition() on both ends, even before the render animation finishes.
    record Sounding(Vec3 tip,Direction out,double angle,boolean afloat,BlockPos shore,Vec3 delta){
        BlockPos suggested(){
            // Nearest fixed grid centre whose inward-facing tip meets the actual, possibly tilted ship tip.
            return BlockPos.containing(tip.add(Vec3.atLowerCornerOf(out.getNormal()).scale(1.5)));
        }
        String details(){
            String text=(afloat?"船":"岸")+"端尖点 XYZ（世界）\n"+xyz(tip)+"\n朝"+compass(out)
                +String.format(Locale.ROOT,"，偏轴 %.1f°。",angle);
            if(!out.getAxis().isHorizontal())return text+"请对准水平接头。";
            if(!afloat)return text+"\n从船侧对准基座，可测距并查看建议岸位。";
            if(shore==null)text+="\n外侧 2–4 格未读到正对的岸端。";
            else text+="\n岸端 "+shore.toShortString()+String.format(Locale.ROOT,"\n尖点距 %.3f 格",delta.length())
                +"\n岸尖点减船尖点 ΔX / Y / Z\n"
                +String.format(Locale.ROOT,"%+.2f / %+.2f / %+.2f",delta.x,delta.y,delta.z)
                +"\n正 X 向东，正 Y 向上，正 Z 向南。";
            return text+"\n岸端参考格 "+suggested().toShortString()+"，朝"+compass(out.getOpposite())+"。"
                +"同高同轴，中间留两格空气。\n默认尖点距须小于 0.50 格，还要对正角度。靠稳后开两端，复查双锁再放货。";
        }
    }
    // Limit the query to three rows directly outside the hull, one cell of cross-track and height error.
    static Sounding measure(Vec3 centre,Vec3 tip,boolean afloat,Function<BlockPos,Direction> facingAt){
        var axis=tip.subtract(centre).normalize();
        var out=Direction.getNearest((float)axis.x,(float)axis.y,(float)axis.z);
        var normal=Vec3.atLowerCornerOf(out.getNormal());
        double angle=Math.toDegrees(Math.acos(Math.clamp(axis.dot(normal),-1.0,1.0)));
        BlockPos nearest=null;
        Vec3 delta=null;
        if(afloat&&out.getAxis().isHorizontal()){
            var base=BlockPos.containing(centre);
            for(int depth=2;depth<=4;depth++)for(int cross=-1;cross<=1;cross++)for(int up=-1;up<=1;up++){
                var at=base.relative(out,depth).relative(out.getClockWise(),cross).above(up);
                if(facingAt.apply(at)!=out.getOpposite())continue;
                // Static shore bases have no sublevel transform. Their native tip is 1.5 blocks out.
                var error=at.getCenter().subtract(normal.scale(1.5)).subtract(tip);
                if(delta==null||error.lengthSqr()<delta.lengthSqr()){nearest=at;delta=error;}
            }
        }
        return new Sounding(tip,out,angle,afloat,nearest,delta);
    }

    record Inspection(Coupling state,Sounding sounding){}
    /** A read-only snapshot. Never query inventories, load a peer chunk or infer a lock from geometry. */
    private static Inspection inspect(ServerPlayer p){
        var w=p.serverLevel();
        var eye=BlockPos.containing(p.getEyePosition());
        if(!w.hasChunksAt(eye.offset(-5,0,-5),eye.offset(5,0,5))
            ||!(p.pick(4.5,1,false) instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK
            ||!w.hasChunkAt(hit.getBlockPos())
            ||!(w.getBlockState(hit.getBlockPos()).getBlock() instanceof DockingConnectorBlock)
            ||!(w.getBlockEntity(hit.getBlockPos()) instanceof DockingConnectorBlockEntity dock)||dock.isRemoved())return null;
        var body=Sable.HELPER.getContaining(w,dock.getBlockPos());
        var centre=dock.getBlockPos().getCenter();
        var tip=dock.getTipPosition();
        if(body!=null){
            if(!(body instanceof ServerSubLevel ship)||ship.isRemoved())return null;
            var pose=ship.logicalPose();
            centre=pose.transformPosition(centre);
            tip=pose.transformPosition(tip);
        }
        boolean paired=dock.hasOtherConnector();
        boolean confirmed=false;
        if(paired&&dock.isLocked()&&w.hasChunkAt(dock.otherConnectorPosition)
            &&w.getBlockState(dock.otherConnectorPosition).getBlock() instanceof DockingConnectorBlock){
            var peer=dock.getOtherConnector();
            confirmed=peer!=null&&peer!=dock&&!peer.isRemoved()&&peer.powered&&peer.isLocked()
                &&dock.getBlockPos().equals(peer.otherConnectorPosition);
        }
        var sounding=measure(centre,tip,body!=null,at->{
            if((paired&&!at.equals(dock.otherConnectorPosition))||w.isOutsideBuildHeight(at)
                ||!w.getWorldBorder().isWithinBounds(at)||!w.hasChunkAt(at)||Sable.HELPER.getContaining(w,at)!=null)return null;
            var state=w.getBlockState(at);
            if(!(state.getBlock() instanceof DockingConnectorBlock)
                ||!(w.getBlockEntity(at) instanceof DockingConnectorBlockEntity peer)||peer.isRemoved())return null;
            return state.getValue(BlockStateProperties.FACING);
        });
        return new Inspection(coupling(dock.powered,dock.isRetracted(),paired,dock.isLocked(),confirmed),sounding);
    }

    private static void berthing(ServerPlayer player){
        Panel.open(player,"商船靠港 · 双灯货栈",(p,ui)->{
            var snapshot=inspect(p);
            Coupling state=snapshot==null?null:snapshot.state();
            ui.add(Items.SPYGLASS,"复查接头 · "+(state==null?"未瞄准基座":state.title),
                (state==null?"关闭图册，靠近并对准船端或岸端的固定基座，再打开本页。":state.hint)
                +"\n点击重新读取。双锁状态只看本组接头。",HarborManual::berthing);
            ui.add(Items.COMPASS,"靠泊测距 · 点击重测",snapshot==null
                ?"靠近船侧对接器，对准基座再打开本页。可查看尖点坐标、岸端参考位置和靠泊偏差。"
                :snapshot.sounding().details(),HarborManual::berthing);
            ui.add(Items.WRITABLE_BOOK,"一 · 勘线与返航",
                "用小船在主世界记下两港外深水区，出发港记作首点。相邻点至少六格，转弯另留整船空间。\n"
                +"打开讲台和导航台之间的许可杆，持物右击讲台选自动航行。至少两点可倒序返航。\n"
                +"自动舵沿直线走点。进港前空手右击讲台接管，手动靠岸。点击打开航海图。",dev.realm.frontier.fleet.Chart::open);
            ui.info(Items.CHEST,"二 · 选靠岸的一舷装货",
                "面向船首分左右。两舷独立，红杆通电锁货。先往对应甲板箱放几件带名货物试运。\n"
                +"从箱子向船首走十格，在外舷找红、青两杆。船上普通木桶只作储物。");
            ui.info(Items.LEVER,"三 · 停稳后打开青杆",
                "先减速、停车、离舵，等船停止滑行。两端接头相向、同高、正对，中心距三格，中间留两格空气。\n"
                +"打开岸端开关和船上青杆，红杆继续通电。黄灯表示接近，青灯表示配对。用页首复查双锁。");
            ui.info(Items.HOPPER,"四 · 双锁后关闭红杆",
                "卸货闸从本舷保险库送货，经两端接头和开窗溜槽入岸仓。空手右击卸货闸查状态。\n"
                +"岸仓有货而提货桶空，检查提货井拉杆。关闭对应拉杆才允许漏斗补货。");
            ui.info(Items.SPRUCE_BOAT,"五 · 锁货、排空、离港",
                "先打开红杆停止送货。等岸端缓存和溜槽排空，再关闭青杆及岸端开关。\n"
                +"确认两舷接头都收回，再接管船舵。若红杆留在关闭位置，下次锁稳就会继续卸货。");
            for(var d:DECKS)ui.info(Items.MAP,d.title()+" · 图内坐标",d.positions());
            ui.info(Items.LANTERN,"双灯货栈 · 岸端图内坐标",
                "freight_terminal.nbt 默认收货口朝西，适合船首朝北的右舷。按浮稳后的实际口高定位。\n"
                +"接头 (0, 5, 9)，开关 (0, 6, 9)。提货桶 (9, 0, 8 / 10)，提货锁 (8, 1, 7 / 11)。");
            ui.add(Items.OAK_CHEST_BOAT,"经营箱船班次 · 前往列国",
                "商船卸货只把实物送入岸仓，自动舵只执行本次航线。要办往返班次，请到货站与港口登记木桶并部署橡木运输船。",
                q->Frontier.tab(q,2));
            ui.add(Items.ARROW,"返回港务图册","查看船厂与水运登记。",HarborManual::open);
        });
    }

    private static void list(ServerPlayer p, Plan plan) {
        Panel.open(p, plan.name() + " · 背包 / 所需", (player, ui) -> {
            Map<Item,Integer> stock = new HashMap<>();
            for (ItemStack stack : player.getInventory().items) {
                if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, new ItemStack(stack.getItem())))
                    stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
            ui.info(Items.PAPER, plan.name() + " · " + plan.blocks() + " 格",
                plan.file() + "\n共 " + plan.parts().size() + " 种，含单层台阶 " + plan.slabs() + " 块、空木桶 "
                + plan.barrels() + " 个。数字为背包和快捷栏的普通物品数 / 图中所需数。仓库、副手、改名品另计。"
                + "\n滚轮翻页，点刷新重算。清单不扣料，蓝图、火药、燃料等另备。");
            ui.add(Items.ARROW, "返回港务图册", "查看其他图纸和下水步骤。", HarborManual::open);
            if (plan == SHIP) {
                ui.info(Items.LEVER, "双桨 · 设备朝向",
                    "原向船首朝北。物理组装器对准货栈东门向东 12 格处，船底和水面之间空一格。船尾两侧各装一台红色便携式引擎和一只朝南的木制螺旋桨。"
                    + "\n船图另有一个胶盒。另备有耐久的强力胶，核对粘合范围。手搭要自己打胶，试航燃料另带。");
            } else {
                ui.info(Items.LANTERN, "栈桥 · 水线与留空",
                    "原向西门接路，东侧留九格宽泊位。最高水方块在 Y=62 时，栈桥地板放在 Y=63，木桩下探三格。检查水下是否有障碍。"
                    + "\n底层通道通往栈桥，南侧爬梯上制图阁。吊臂只作装饰，货物要自己装卸。");
            }
            for (var part : plan.parts()) row(ui, part, stock);
        });
    }

    private static void row(Panel ui, Part part, Map<Item,Integer> stock) {
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(part.id())).orElse(Items.AIR);
        if (item == Items.AIR) {
            ui.info(Items.BARRIER, "未注册 · 需 " + part.quantity(), part.id() + "\n请核对整合包版本。");
            return;
        }
        int have = stock.getOrDefault(item, 0);
        int missing = part.missing(have);
        String quantity = have + "/" + part.quantity() + " ";
        int index = ui.size();
        ui.info(item, quantity, (missing == 0 ? "此项已备齐。" : "还差 " + missing + " 个。") + "\n" + part.id());
        // Retain the translated component until the local client renders the icon.
        ui.icon(index).set(DataComponents.CUSTOM_NAME, Component.literal(quantity).append(new ItemStack(item).getHoverName()));
    }
}
