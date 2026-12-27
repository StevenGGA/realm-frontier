package dev.realm.frontier;

import java.util.UUID;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class MotorEntity extends GeneratingKineticBlockEntity {
    private UUID owner;
    private int ratio=1;
    private boolean station;
    private boolean foundry,disengaged;
    public void permitFoundry(UUID lord,boolean allow){
        if(owner!=null&&!owner.equals(lord))return;
        if(foundry&&disengaged==!allow)return;
        claim(lord);foundry=true;disengaged=!allow;changed();
    }
    public boolean turbine(UUID lord, ItemStack crystal, int gear){
        if(owner!=null&&!owner.equals(lord)||!stored.isEmpty()||hasSource()||MotorBlock.rpm(crystal)<=0)return false;
        claim(lord);ratio=gear==8?8:gear==4?4:1;winch=false;station=true;
        stored=crystal.split(1);changed();return true;
    }
    public boolean runningStation(){return station&&!stored.isEmpty();}
    public float rating(){return station?(ratio==8?128:ratio==4?64:16):winch?24:8;}
    private boolean winch;
    // The internal step-up gears are part of a commissioned industrial site, never of the crystal.
    public boolean commission(UUID lord, ItemStack crystal, int gear){
        return commission(lord,crystal,gear,false);
    }
    public boolean commission(UUID lord, ItemStack crystal, int gear,boolean roof){
        if(owner!=null&&!owner.equals(lord)||!stored.isEmpty()||hasSource()||MotorBlock.rpm(crystal)==0)return false;
        claim(lord);ratio=gear==8?8:gear==4?4:1;winch=roof&&gear==4;
        stored=crystal.split(1);changed();return true;
    }
    public void gear(UUID lord,int value){
        if(owner!=null&&!owner.equals(lord)||ratio==value||stored.isEmpty())return;
        if(value!=1&&value!=4&&value!=8)return;
        ratio=value;changed();
    }
    private ItemStack stored=ItemStack.EMPTY;
    public MotorEntity(BlockPos pos,BlockState state){super(Frontier.MOTOR_ENTITY.get(),pos,state);}
    @Override public void addBehaviours(List<BlockEntityBehaviour> b) {super.addBehaviours(b);}
    void claim(UUID who){if(owner==null){owner=who;setChanged();}}
    boolean permitted(ServerPlayer p){return (owner==null||owner.equals(p.getUUID()))&&Frontier.allowedOnShip(p,worldPosition);}
    private boolean access(ServerPlayer p) {
        if(permitted(p)){claim(p.getUUID());return true;}
        p.displayClientMessage(Component.literal("只有放置者在获得领地许可后可以操作。"),true);return false;
    }
    @Override public float getGeneratedSpeed(){
        return disengaged?0:convertToDirection(MotorBlock.rpm(stored)*ratio,getBlockState().getValue(MotorBlock.HORIZONTAL_FACING));
    }
    // A roof winch drives up to 24 chain wheels (one per town lot). Ordinary motors keep their 8 SU/RPM.
    @Override public float calculateAddedStressCapacity(){return lastCapacityProvided=MotorBlock.rpm(stored)!=0?rating():0;}
    @Override public float calculateStressApplied(){return lastStressApplied=0;}
    private void changed(){
        setChanged();
        level.setBlock(worldPosition,getBlockState().setValue(MotorBlock.ACTIVE,!stored.isEmpty()),Block.UPDATE_CLIENTS);
        updateGeneratedRotation();
    }
    void insert(ServerPlayer p,InteractionHand hand){
        if(!access(p))return;
        ItemStack s=p.getItemInHand(hand);
        int speed=MotorBlock.rpm(s);
        if(!stored.isEmpty())p.displayClientMessage(Component.literal("先空手右击取出原晶体。"),true);
        else if(speed==0)p.displayClientMessage(Component.literal("空白晶体。请在领主手册的工坊页刻录。"),true);
        else if(foundry&&speed<0)p.displayClientMessage(Component.literal("铁工场需要正转晶核。"),true);
        else if(hasSource())p.displayClientMessage(Component.literal("已接其他动力源，请先断开。"),true);
        else{
            if(foundry){station=true;ratio=4;winch=false;}
            stored=s.split(1);
            changed();
            if(!isRemoved())p.displayClientMessage(Component.literal("谐振启动  "+(speed*ratio)+" RPM · 最大 "+(int)Math.abs(speed*ratio*rating())+" SU"),true);
        }
    }
    void extract(ServerPlayer p){
        if(!access(p))return;
        if(stored.isEmpty()){p.displayClientMessage(Component.literal("放入已刻录晶体。沿铜环轴线接传动杆。"),true);return;}
        ItemStack out=stored;stored=ItemStack.EMPTY;ratio=1;winch=false;station=false;changed();
        if(!p.getInventory().add(out))p.drop(out,false);
        p.displayClientMessage(Component.literal("已取回晶体，动力座停止供能。"),true);
    }
    @Override public void destroy(){
        if(level!=null&&!level.isClientSide&&!stored.isEmpty()){
            ItemStack out=stored;stored=ItemStack.EMPTY;
            Block.popResource(level,worldPosition,out);
        }
        super.destroy();
    }
    @Override protected void write(CompoundTag tag,HolderLookup.Provider regs,boolean client){
        super.write(tag,regs,client);
        if(owner!=null)tag.putUUID("Owner",owner);
        tag.put("Memory",stored.saveOptional(regs));
        if(ratio!=1)tag.putInt("IndustrialGear",ratio);
        if(winch)tag.putBoolean("RoofWinch",true);
        if(station)tag.putBoolean("TownTurbine",true);
        if(foundry)tag.putBoolean("Foundry",true);
        if(disengaged)tag.putBoolean("Disengaged",true);
    }
    @Override protected void read(CompoundTag tag,HolderLookup.Provider regs,boolean client){
        super.read(tag,regs,client);
        owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;
        stored=ItemStack.parseOptional(regs,tag.getCompound("Memory"));
        int g=tag.getInt("IndustrialGear");ratio=(g==4||g==8)?g:1;
        winch=ratio==4&&!stored.isEmpty()&&tag.getBoolean("RoofWinch");
        foundry=tag.getBoolean("Foundry");disengaged=foundry&&tag.getBoolean("Disengaged");
        station=!stored.isEmpty()&&tag.getBoolean("TownTurbine");
    }
}
