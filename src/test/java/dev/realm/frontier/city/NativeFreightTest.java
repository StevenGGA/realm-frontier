package dev.realm.frontier.city;

import static dev.realm.frontier.city.NativeFreightCargo.*;
import static dev.realm.frontier.city.NativeFreightCargo.Task.*;
import java.util.ArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.ItemStackHandler;

public final class NativeFreightTest {
    private static void check(boolean b){if(!b)throw new AssertionError("Freight invariant");}
    public static void main(String[] args){
        WharfTest.bootstrap();
        var spill=new ArrayList<ItemStack>();
        var desk=new ItemStackHandler(2);
        var person=new ItemStackHandler(1);
        var in=new ItemStackHandler(1);
        var stone=Items.COBBLESTONE;
        var gravel=Items.GRAVEL;
        desk.setStackInSlot(0,new ItemStack(stone,12));
        check(carry(desk,person,stone,20,spill::add)==8&&count(person,stone)==8&&count(desk,stone)==4);
        in.setStackInSlot(0,new ItemStack(stone,63));
        check(carry(person,in,stone,8,spill::add)==1&&count(person,stone)==7&&count(in,stone)==64);
        check(carry(person,in,stone,8,spill::add)==0&&count(person,stone)==7);
        var rejects=new ItemStackHandler(1){
            @Override public ItemStack insertItem(int slot,ItemStack s,boolean sim){
                return sim?super.insertItem(slot,s,true):s;
            }
        };
        check(carry(person,rejects,stone,7,spill::add)==0&&count(person,stone)==7&&spill.isEmpty());
        rejects.setStackInSlot(0,new ItemStack(gravel,4));
        check(carry(rejects,rejects,gravel,4,spill::add)==0);
        check(carry(rejects,desk,gravel,4,spill::add)==4&&count(desk,gravel)==4);
        var labelled=new ItemStack(stone,3);
        labelled.set(DataComponents.CUSTOM_NAME,Component.literal("Keep"));
        rejects.setStackInSlot(0,labelled);
        check(carry(rejects,desk,stone,4,spill::add)==0&&!compatible(rejects,stone)&&spill.isEmpty());
        check(next(0,0,0,0,false,0,false,true,true,true)==REQUEST);
        check(next(0,0,8,0,false,0,false,true,true,true)==LOAD);
        check(next(8,0,0,0,false,0,false,true,true,true)==FEED);
        check(next(0,0,0,0,true,3,false,true,true,true)==TURN);
        check(next(0,0,0,0,false,3,false,true,true,true)==COLLECT);
        check(next(0,3,0,0,false,0,false,false,false,false)==DROP);
        check(next(0,0,0,3,false,0,false,true,true,true)==PICKUP);
        for(int n=0;n<=BATCH;n++){
            check(next(0,0,0,n,false,0,true,true,true,true)==WAIT);
            check(next(0,0,0,n,false,0,false,true,false,true)==WAIT);
            check(next(0,0,0,n,false,0,false,false,true,true)==WAIT);
            check(next(0,0,0,n,false,0,false,true,true,false)==WAIT);
        }
        System.out.println("NativeFreight PASS real handler transfer, rollback, capacity, task order and duplicate gates");
    }
}
