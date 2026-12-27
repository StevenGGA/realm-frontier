package dev.realm.frontier.boiler;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.MotorBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class ArcaneHeaterBlock extends BaseEntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final MapCodec<ArcaneHeaterBlock> CODEC = simpleCodec(ArcaneHeaterBlock::new);

    ArcaneHeaterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    @Override protected MapCodec<ArcaneHeaterBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HeaterEntity(pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ArcaneHeating.TYPE.get(), HeaterEntity::tick);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity actor, ItemStack stack) {
        super.setPlacedBy(level, pos, state, actor, stack);
        if (actor instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof HeaterEntity heater)
            heater.placedBy(p);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.literal("紧贴流体储罐底面放置。每座供热 2 级，同一罐底最多 9 座。"));
        lines.add(Component.literal("手持刻录晶体右击任一座，消耗一枚为整组续热。每档 5 分钟，上限 60 分钟。"));
        lines.add(Component.literal("空手查余时。停机照常耗时，挖掉炉座不返还余热。"));
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player actor, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!stack.is(Frontier.CRYSTAL.get())) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (actor instanceof ServerPlayer p) {
            String result = charge(p, pos, p.getItemInHand(hand));
            p.displayClientMessage(Component.literal(result), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player actor, BlockHitResult hit) {
        if (actor instanceof ServerPlayer p) {
            ServerLevel w = p.serverLevel();
            List<HeaterEntity> plates = bank(w, pos);
            String message = plates.isEmpty()
                ? "本座余热 " + clock(ArcaneHeating.seconds(w, pos)) + " · 请在正上方搭好流体储罐"
                : status(plates, w.getGameTime()) + " · 手持刻录晶体右击续热";
            p.displayClientMessage(Component.literal(message), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Follow the tank controller, not adjacent heaters. Two boilers may share a single engine room.
    private static List<HeaterEntity> bank(ServerLevel w, BlockPos pos) {
        if (!(w.getBlockEntity(pos.above()) instanceof FluidTankBlockEntity tank)) return List.of();
        BlockPos root = tank.getController();
        if (root.getY() != pos.getY() + 1 || !w.hasChunkAt(root)
            || !(w.getBlockEntity(root) instanceof FluidTankBlockEntity controller)) return List.of();
        int width = controller.getWidth();
        if (width < 1 || width > 3 || !root.equals(controller.getController())) return List.of();
        List<HeaterEntity> plates = new ArrayList<>(width * width);
        boolean found = false;
        for (int x = 0; x < width; x++) for (int z = 0; z < width; z++) {
            BlockPos cell = root.offset(x, 0, z);
            if (!w.hasChunkAt(cell) || !(w.getBlockEntity(cell) instanceof FluidTankBlockEntity part)
                || !root.equals(part.getController())) return List.of();
            if (w.getBlockEntity(cell.below()) instanceof HeaterEntity heater) {
                plates.add(heater);
                if (heater.getBlockPos().equals(pos)) found = true;
            }
        }
        return found ? plates : List.of();
    }

    private static String charge(ServerPlayer p, BlockPos pos, ItemStack stack) {
        int duration = Firing.duration(MotorBlock.rpm(stack));
        if (duration == 0) return "空白晶体不能供热。请先在领主手册的工坊中刻录。";
        ServerLevel w = p.serverLevel();
        List<HeaterEntity> plates = bank(w, pos);
        if (plates.isEmpty()) return "请把炉座紧贴完整的流体储罐底面，等待罐体连接后再试。";
        long now = w.getGameTime();
        // Anyone with build access can fuel the boiler. Only the placer can break a claimed plate.
        for (HeaterEntity heater : plates) {
            if (!Frontier.allowedOnShip(p, heater.getBlockPos())) return "需获得全组炉座的建造许可。未消耗晶体。";
            if (!Firing.fits(heater.remaining(now), duration)) return "续热后将超过 60 分钟。请稍后再添，晶体已保留。";
        }
        // Only the server mutates the live hand. Validate the whole bank before spending anything.
        stack.shrink(1);
        for (HeaterEntity heater : plates) heater.extend(now, duration);
        for (HeaterEntity heater : plates) HeaterEntity.tick(w, heater.getBlockPos(), heater.getBlockState(), heater);
        return "晶体已燃尽 · 续热 " + duration / 1200 + " 分钟 · " + status(plates, now);
    }

    private static String status(List<HeaterEntity> plates, long now) {
        int low = Firing.CAP, high = 0, heat = 0;
        for (HeaterEntity heater : plates) {
            int ticks = heater.remaining(now);
            low = Math.min(low, ticks);
            high = Math.max(high, ticks);
            if (ticks > 0) heat += Firing.HEAT;
        }
        String range = clock((low + 19) / 20);
        if (high != low) range += " 至 " + clock((high + 19) / 20);
        return plates.size() + " 座 · 热源合计 " + heat + " · 剩余 " + range;
    }

    private static String clock(int seconds) {
        return seconds / 60 + "分" + seconds % 60 + "秒";
    }
}
