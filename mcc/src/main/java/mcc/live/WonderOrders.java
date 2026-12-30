package mcc.live;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blocks.ModBlocks;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePackMeta;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.util.ColonyUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import com.mojang.logging.LogUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/** One immutable, unrotated wonder slice per native decoration order.
 * Calls run on the server thread. LOADING means no order was filed. Retry on a later tick. */
final class WonderOrders {
    private WonderOrders() {}
    private static final String PACK = "mcc_wonders";
    private static final Pattern PATH = Pattern.compile("w(?:0[1-9]|1[0-9]|2[01])/y[0-9]{3}_z[0-9]{3}_x[0-9]{3}\\.blueprint");
    static final String LOADING = "蓝图读取中，请稍后重试";
    static final String PRESENT = "本段已在位，请核验";
    static final String SITE = "请靠近本段工地，等全部区块加载后重试";
    private static final Pattern RANK = Pattern.compile("w(?:0[1-9]|1[0-9]|2[01])/s0[1-5]_n[0-9]{3}\\.blueprint");
    private static final String INVALID = "奇观蓝图格式不符，请检查施工包";
    private static final String THREAD = "请在当前世界的服务端主线程操作";
    private static final String ACTIVE = "施工中";
    private static final String MISSING = "本段缺块，可重新派工。首处 ";
    static boolean missing(String result) {
        return result != null && result.startsWith(MISSING);
    }

    private record Load(StructurePackMeta pack, CompletableFuture<Blueprint> drawing) {}
    private static final Map<ServerLevel, Map<String, Load>> CACHE = new WeakHashMap<>();
    private static synchronized Map<String, Load> cache(ServerLevel level) {
        return CACHE.computeIfAbsent(level, k -> new LinkedHashMap<>(16, .75f, true));
    }
    private static boolean current(ServerLevel level) {
        return level != null && level.getServer().isSameThread()
            && level.getServer().getLevel(level.dimension()) == level;
    }
    private static boolean valid(String path) {
        return path != null && (PATH.matcher(path).matches()||RANK.matcher(path).matches());
    }

    static String checkDrawing(ServerLevel level,StageBook.Part spec){
        var file=spec.file();
        if(!current(level))return THREAD;
        try{
            if(!cache(level).containsKey(file)&&!spec.authentic(WonderStages.root()))
                return "图纸在读取后发生变更，请核对文件";
            var message=prepare(level,file);
            if(!message.isEmpty())return message;
            var bp=cache(level).get(file).drawing.getNow(null);
            if(bp.getSizeX()!=spec.width()||bp.getSizeY()!=spec.height()||bp.getSizeZ()!=spec.depth())
                return INVALID;
            return "";
        }catch(Exception ex){
            LogUtils.getLogger().warn("MCC: drawing {} failed",file,ex);
            return INVALID;
        }
    }

    /** Starts only the read. Never submits an order or captures a player in an IO callback. */
    static String prepare(ServerLevel level, String path) {
        if (!current(level)) return THREAD;
        if (!valid(path)) return "奇观分段路径无效";
        var pending = cache(level);
        try {
            var pack = StructurePacks.getStructurePack(PACK);
            if (pack == null || pack.isDisabled()) return "未加载 mcc_wonders 奇观蓝图包";
            var entry = pending.get(path);
            if (entry == null || entry.pack != pack) {
                int limit=RANK.matcher(path).matches()?2:16;
                while (pending.size() >= limit) {
                    int before=pending.size();
                    var it = pending.values().iterator();
                    while (it.hasNext()) {
                        if (it.next().drawing.isDone()) { it.remove(); break; }
                    }
                    if (pending.size()==before) return LOADING;
                }
                entry = new Load(pack, StructurePacks.getBlueprintFuture(PACK, path, level.registryAccess()));
                pending.put(path, entry);
            }
            if (!entry.drawing.isDone()) return LOADING;
            var bp = entry.drawing.getNow(null);
            if (bp == null) {
                pending.remove(path);
                return "找不到奇观分段蓝图 " + path;
            }
            boolean staged=RANK.matcher(path).matches();
            if (bp.getSizeX() < 1 || bp.getSizeX() > (staged?208:32) || bp.getSizeY() < 1 || bp.getSizeY() > (staged?256:32)
                || bp.getSizeZ() < 1 || bp.getSizeZ() > (staged?208:32) || bp.getRotationMirror() != RotationMirror.NONE
                || (long)bp.getSizeX()*bp.getSizeY()*bp.getSizeZ()>2_650_000
                || !new BlockPos(bp.getSizeX()/2, 0, bp.getSizeZ()/2).equals(bp.getPrimaryBlockOffset())
                || bp.getEntities() != null && bp.getEntities().length != 0) return INVALID;
            return "";
        } catch (RuntimeException e) {
            pending.remove(path);
            LogUtils.getLogger().warn("Could not read wonder slice {}", path, e);
            return "奇观分段读取失败，请检查蓝图包";
        }
    }

    static String status(IColony c, String path, BlockPos anchor) {
        if (c == null || !(c.getWorld() instanceof ServerLevel level) || !current(level)) return THREAD;
        if (!valid(path) || anchor == null) return "奇观分段或锚点无效";
        for (var order : c.getWorkManager().getWorkOrders().values()) {
            if (PACK.equals(order.getStructurePack()) && path.equals(order.getStructurePath())
                && anchor.equals(order.getLocation())) return ACTIVE;
        }
        return "";
    }

    static String authorization(ServerPlayer p,IColony c) {
        if (p == null || p.server == null || !p.server.isSameThread()) return THREAD;
        var level = p.serverLevel();
        if (!current(level) || c == null || c.getWorld() != level || p.isFakePlayer() || !p.isAlive()
            || p.isSpectator() || !p.mayBuild() || p.server.getPlayerList().getPlayer(p.getUUID()) != p
            || IColonyManager.getInstance().getColonyByWorld(c.getID(), level) != c)
            return "请由本殖民地领主在领地内派工";
        var rights = c.getPermissions();
        if (!p.getUUID().equals(rights.getOwner()) || !rights.hasPermission(p, Action.ACCESS_HUTS)
            || !rights.hasPermission(p, Action.MANAGE_HUTS) || !rights.hasPermission(p, Action.PLACE_BLOCKS)
            || !rights.hasPermission(p, Action.BREAK_BLOCKS)) return "缺少本殖民地领主或营造权限";
        return "";
    }
    static String enqueue(ServerPlayer p, IColony c, String path, BlockPos anchor, String label) {
        return enqueue(p,c,path,anchor,label,Integer.MIN_VALUE);
    }
    static String enqueue(ServerPlayer p, IColony c, String path, BlockPos anchor, String label,int grade) {
        String permission=authorization(p,c);
        if(!permission.isEmpty())return permission;
        var level=p.serverLevel();
        if (anchor == null || label == null || label.isBlank() || label.length() > 128) return "分段名称或锚点无效";
        String active = status(c, path, anchor);
        if (!active.isEmpty()) return active;
        String ready = prepare(level, path);
        if (!ready.isEmpty()) return ready;
        WorkOrderDecoration order = null;
        try {
            Blueprint bp = cache(level).get(path).drawing.getNow(null);
            String issue = inspect(level, c, path, anchor, bp, true,grade);
            if (!issue.isEmpty()) return issue;
            // WorkManager inserts before onAdded dispatches notifications and construction tape.
            // Give it a private drawing, and never re-file after a late callback failure.
            cache(level).remove(path);
            order = WorkOrderDecoration.create(WorkOrderType.BUILD, PACK, path, label, anchor.immutable(), RotationMirror.NONE, 0);
            order.setColony(c);
            order.setBlueprint(bp, level);
            c.getWorkManager().addWorkOrder(order, false);
        } catch (RuntimeException e) {
            LogUtils.getLogger().error("Could not finish filing wonder slice {} at {}", path, anchor, e);
        }
        return order != null && order.getID() > 0 && c.getWorkManager().getWorkOrder(order.getID()) == order
            ? "" : "原生工单未入队，请核对工地与蓝图";
    }

    /** Verifies current blocks, not the builder's identity. Callers own the durable project receipt. */
    static String completed(ServerLevel level, String path, BlockPos anchor) {
        if (!current(level)) return THREAD;
        if (anchor == null || !valid(path)) return "奇观分段或锚点无效";
        if (!level.hasChunkAt(anchor)) return SITE;
        var c = IColonyManager.getInstance().getColonyByPosFromWorld(level, anchor);
        if (c == null) return "工地已不在殖民地内";
        String active = status(c, path, anchor);
        if (!active.isEmpty()) return active;
        String ready = prepare(level, path);
        if (!ready.isEmpty()) return ready;
        try {
            String answer=inspect(level, c, path, anchor, cache(level).get(path).drawing.getNow(null), false,Integer.MIN_VALUE);
            if(!SITE.equals(answer))cache(level).remove(path);
            return answer;
        } catch (RuntimeException e) {
            LogUtils.getLogger().warn("Could not check wonder slice {} at {}", path, anchor, e);
            return "奇观分段核验失败，请检查蓝图包";
        }
    }

    // On a surveyed site, allow the native builder to excavate only solid terrain at
    // positive target cells. No direct edits, liquids, tiles or excavating KEEP cells.
    private static final java.util.Set<Block> TERRAIN=java.util.Set.of(
        Blocks.GRASS_BLOCK,Blocks.DIRT,Blocks.COARSE_DIRT,Blocks.PODZOL,Blocks.ROOTED_DIRT,
        Blocks.STONE,Blocks.DEEPSLATE,Blocks.GRANITE,Blocks.DIORITE,Blocks.ANDESITE,Blocks.TUFF,
        Blocks.GRAVEL,Blocks.SAND,Blocks.RED_SAND,Blocks.SANDSTONE,Blocks.RED_SANDSTONE,
        Blocks.NETHERRACK,Blocks.END_STONE,Blocks.MYCELIUM,Blocks.SNOW_BLOCK,Blocks.CLAY,Blocks.MUD);
    private static String inspect(ServerLevel level, IColony c, String path, BlockPos anchor, Blueprint bp, boolean filing,int grade) {
        var lo = anchor.subtract(bp.getPrimaryBlockOffset());
        var hi = lo.offset(bp.getSizeX()-1, bp.getSizeY()-1, bp.getSizeZ()-1);
        if (level.isOutsideBuildHeight(lo) || level.isOutsideBuildHeight(hi)) return "本段超出世界高度";
        // MineColonies may put tape one block beyond the site and inspect its neighbours.
        int rim = filing ? 1 : 0;
        var a = lo.offset(-rim, 0, -rim);
        var b = hi.offset(rim, 0, rim);
        if (!level.getWorldBorder().isWithinBounds(a) || !level.getWorldBorder().isWithinBounds(b))
            return "本段或施工围栏超出世界边界";
        for (int x=(a.getX()-rim)>>4; x<=((b.getX()+rim)>>4); x++) {
            for (int z=(a.getZ()-rim)>>4; z<=((b.getZ()+rim)>>4); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) return SITE;
                if (x >= (a.getX()>>4) && x <= (b.getX()>>4) && z >= (a.getZ()>>4) && z <= (b.getZ()>>4)
                    && ColonyUtils.getOwningColony(chunk) != c.getID())
                    return "分段或施工围栏超出本殖民地，区块 " + x + ", " + z;
            }
        }
        if (filing) {
            String conflict = overlap(c, path, lo, hi, bp);
            if (!conflict.isEmpty()) return conflict;
        }
        var cells = bp.getStructure();
        var states = bp.getPalette();
        var tiles = bp.getTileEntities();
        var pos = new BlockPos.MutableBlockPos();
        boolean any = false;
        BlockPos firstGap = null;
        for (int y=0; y<bp.getSizeY(); y++) for (int z=0; z<bp.getSizeZ(); z++) for (int x=0; x<bp.getSizeX(); x++) {
            if (tiles != null && tiles[y][z][x] != null) return INVALID;
            var want = states[cells[y][z][x]];
            if (want.is(ModBlocks.blockSubstitution.get())) continue;
            if (want.isAir() || want.hasBlockEntity() || !want.getFluidState().isEmpty()
                || want.getBlock() instanceof FallingBlock || want.getBlock() instanceof BedBlock
                || want.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || !BuiltInRegistries.BLOCK.getKey(want.getBlock()).getNamespace().equals("minecraft"))
                return "蓝图含不支持的方块 " + BuiltInRegistries.BLOCK.getKey(want.getBlock());
            any = true;
            pos.setWithOffset(lo, x, y, z);
            var actual = level.getBlockState(pos);
            if (actual.hasBlockEntity()) return "请先移走方块实体 " + pos.toShortString();
            if (matches(actual, want)) continue;
            if (filing&&!actual.isAir() && !(pos.getY()<=grade && TERRAIN.contains(actual.getBlock())
                &&actual.getFluidState().isEmpty()) && !(grade!=Integer.MIN_VALUE&&
                (actual.is(Blocks.SHORT_GRASS)||actual.is(Blocks.SNOW)||actual.is(Blocks.FERN))))
                return "工地有方块，请先清理 " + pos.toShortString();
            if (firstGap == null) firstGap = pos.immutable();
        }
        if (!any) return INVALID;
        if (filing) return firstGap == null ? PRESENT : "";
        return firstGap == null ? "" : MISSING + firstGap.toShortString();
    }

    private static String overlap(IColony colony, String path, BlockPos lo, BlockPos hi, Blueprint bp) {
        // Bounds are inclusive, including one-block-thick schematics. Face-touching slices are independent.
        var area = AABB.encapsulatingFullBlocks(lo, hi);
        for (var order : colony.getWorkManager().getWorkOrders().values()) {
            if (PACK.equals(order.getStructurePack()) && path.equals(order.getStructurePath())) return "本段已有工单";
            var box = order.getBoundingBox();
            if (box == null || box == Constants.EMPTY_AABB) return "其他工单边界读取中，请稍后重试";
            var corners = ColonyUtils.calculateCorners(box);
            if (area.intersects(AABB.encapsulatingFullBlocks(corners.getA(), corners.getB()))
                || area.intersects(new AABB(order.getLocation()))) return "工地与现有工单重叠";
        }
        var cells = bp.getStructure();
        var palette = bp.getPalette();
        for (var building : colony.getServerBuildingManager().getBuildings().values()) {
            var corners = building.getCorners();
            var reserved = AABB.encapsulatingFullBlocks(corners.getA(), corners.getB()).minmax(new AABB(building.getPosition()));
            if (!area.intersects(reserved)) continue;
            // Sparse slices deliberately leave voids for registered workplaces. A placeholder
            // preserves an existing hut. Every actual target inside its reservation is forbidden.
            var clip = area.intersect(reserved);
            for (int y=(int)clip.minY; y<clip.maxY; y++) for (int z=(int)clip.minZ; z<clip.maxZ; z++)
                for (int x=(int)clip.minX; x<clip.maxX; x++)
                    if (!palette[cells[y-lo.getY()][z-lo.getZ()][x-lo.getX()]].is(ModBlocks.blockSubstitution.get()))
                        return "工地与殖民地建筑重叠 " + building.getPosition().toShortString();
        }
        return "";
    }

    private static boolean matches(BlockState actual, BlockState want) {
        if (actual == want) return true;
        if (!actual.is(want.getBlock())) return false;
        // Connections are recomputed as neighbours are added, including across slice boundaries.
        if (want.is(Blocks.GRASS_BLOCK)) return true;
        if (want.getBlock() instanceof StairBlock)
            return actual.setValue(StairBlock.SHAPE, want.getValue(StairBlock.SHAPE)) == want;
        if (want.getBlock() instanceof FenceBlock || want.getBlock() instanceof IronBarsBlock || want.getBlock() instanceof WallBlock)
            return actual.getFluidState().isEmpty();
        return false;
    }
}
