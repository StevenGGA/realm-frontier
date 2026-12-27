package dev.realm.frontier;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

public final class MotorBlock extends HorizontalKineticBlock implements IBE<MotorEntity> {
    public static final BooleanProperty ACTIVE=BooleanProperty.create("powered");
    public MotorBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH).setValue(ACTIVE,false));
    }
    public static int rpm(ItemStack s) {
        if(s==null||!s.is(Frontier.CRYSTAL.get())||s.getCount()!=1)return 0;
        int n=s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getInt("rpm");
        return n>=-32&&n<=32&&n%8==0?n:0;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(ACTIVE);
    }
    @Override public void setPlacedBy(Level l,BlockPos pos,BlockState s,LivingEntity user,ItemStack stack){
        super.setPlacedBy(l,pos,s,user,stack);
        if(user instanceof ServerPlayer p) withBlockEntityDo(l,pos,b->b.claim(p.getUUID()));
    }
    @Override public Class<MotorEntity> getBlockEntityClass(){return MotorEntity.class;}
    @Override public BlockEntityType<? extends MotorEntity> getBlockEntityType(){return Frontier.MOTOR_ENTITY.get();}
    @Override public Direction.Axis getRotationAxis(BlockState s){return s.getValue(HORIZONTAL_FACING).getAxis();}
    @Override public boolean hasShaftTowards(LevelReader l,BlockPos p,BlockState s,Direction f){return getRotationAxis(s)==f.getAxis();}
    @Override public InteractionResult onWrenched(BlockState s,UseOnContext c){return InteractionResult.FAIL;}
    @Override public InteractionResult onSneakWrenched(BlockState s,UseOnContext c){return InteractionResult.FAIL;}
    @Override public PushReaction getPistonPushReaction(BlockState s){return PushReaction.BLOCK;}
    @Override protected ItemInteractionResult useItemOn(ItemStack item,BlockState s,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
        if(item.isEmpty())return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if(!item.is(Frontier.CRYSTAL.get()))return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if(player instanceof ServerPlayer p)withBlockEntityDo(level,pos,b->b.insert(p,hand));
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos pos,Player player,BlockHitResult hit){
        if(player instanceof ServerPlayer p)withBlockEntityDo(l,pos,b->b.extract(p));
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}
