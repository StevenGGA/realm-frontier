package dev.realm.frontier.city;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** No game access. Checks the durable half of a dispatch only, never simulates a citizen at work. */
public final class NativeStaffTest {
    private static void check(boolean condition,String reason){
        if(!condition)throw new AssertionError(reason);
    }
    public static void main(String[] args){
        var t=new NativeStaff.Ticket(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),18,
            new BlockPos(-234,111,65),new BlockPos(-254,113,71),6,8);
        var d=t.write();
        check(t.equals(NativeStaff.Ticket.read(d.copy())),"lost dispatch");
        check(!d.contains("Working")&&!d.contains("LastWork"),"attendance must not survive reload");
        check(NativeStaff.Ticket.read(new CompoundTag())==null,"absent contract");
        for(String key:new String[]{"Contract","Town","Owner","Tile","Citizen","Colony","Desk","In"}){
            var incomplete=d.copy();
            incomplete.remove(key);
            check(NativeStaff.Ticket.read(incomplete)==null,"missing "+key);
        }
        for(int id:new int[]{25,100,899}){
            var expanded=d.copy();
            expanded.putInt("Tile",id);
            check(NativeStaff.Ticket.read(expanded)!=null,"lost extended parcel "+id);
        }
        for(int id:new int[]{-1,12,900,1000}){
            var bad=d.copy();
            bad.putInt("Tile",id);
            check(NativeStaff.Ticket.read(bad)==null,"invalid parcel "+id);
        }
        for(String key:new String[]{"Contract","Town","Owner"}){
            var other=d.copy();
            other.putUUID(key,UUID.randomUUID());
            check(!t.equals(NativeStaff.Ticket.read(other)),"reused "+key);
        }
        for(String key:new String[]{"Colony","Citizen"}){
            var other=d.copy();
            other.putInt(key,0);
            check(NativeStaff.Ticket.read(other)==null,"invalid "+key);
        }
        System.out.println("NativeStaffTest passed both identities, parcel bounds and contract persistence.");
    }
}
