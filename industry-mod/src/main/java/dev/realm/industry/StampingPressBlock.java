package dev.realm.industry;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;

/** A fixed workstation with an actual Create shaft connection along its facing axis. */
public final class StampingPressBlock extends HorizontalKineticBlock implements IBE<StampingPressBlockEntity> {
    public StampingPressBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player player && !player.isFakePlayer()) {
            withBlockEntityDo(level, pos, press -> press.setOwner(player.getUUID()));
        }
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == getRotationAxis(state);
    }

    @Override
    public Class<StampingPressBlockEntity> getBlockEntityClass() {
        return StampingPressBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends StampingPressBlockEntity> getBlockEntityType() {
        return RealmIndustry.PRESS_ENTITY.get();
    }

    @Override public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel server && (context.getPlayer() == null
            || !WorkerBinding.canManage(server, context.getClickedPos(), context.getPlayer()))) return InteractionResult.FAIL;
        return super.onWrenched(state, context);
    }

    @Override public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel server && (context.getPlayer() == null
            || !WorkerBinding.canManage(server, context.getClickedPos(), context.getPlayer()))) return InteractionResult.FAIL;
        return super.onSneakWrenched(state, context);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(level.getBlockEntity(pos) instanceof StampingPressBlockEntity press) || !press.acceptsInput(stack))
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (!player.mayBuild()) {
            return ItemInteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            press.insertIron(player, hand);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (!player.mayBuild()) {
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            withBlockEntityDo(level, pos, press -> press.interact(player));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean isMoving) {
        if (!state.is(replacement.getBlock()) && !level.isClientSide) {
            withBlockEntityDo(level, pos, StampingPressBlockEntity::dropContents);
        }
        super.onRemove(state, level, pos, replacement, isMoving);
    }

    @Override
    public PushReaction getPistonPushReaction(BlockState state) {
        return PushReaction.BLOCK;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
