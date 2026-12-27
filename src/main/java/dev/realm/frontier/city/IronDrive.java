package dev.realm.frontier.city;

import static dev.realm.frontier.city.PlantMachines.*;
import static net.minecraft.core.Direction.Axis.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import com.simibubi.create.AllBlocks;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;

/** Local coordinates. Only the socket generates power. The exposed pair of stepped trains
 * divide that shaft into two mechanically independent distribution lines at half speed.
 * Each gearbox also reverses speed across its straight pair. */
final class IronDrive {
    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    private void set(int x,int y,int z,BlockState state){
        var key=new BlockPos(x,y,z);
        if(blocks.putIfAbsent(key,state)!=null)throw new IllegalStateException("drive collision "+key);
    }
    private void g(int x,int y,int z,Direction.Axis blocked){set(x,y,z,gear(blocked));}
    private void pin(int x,int y,int z,Direction.Axis axis,boolean large){
        set(x,y,z,(large?AllBlocks.LARGE_COGWHEEL:AllBlocks.COGWHEEL).getDefaultState().setValue(AXIS,axis));
    }
    private void x(int x0,int x1,int y,int z){for(int x=x0;x<=x1;x++)set(x,y,z,shaft(X));}
    private void y(int x,int a,int b,int z){for(int i=a;i<=b;i++)set(x,i,z,shaft(Y));}
    private void z(int x,int y,int a,int b){for(int i=a;i<=b;i++)set(x,y,i,shaft(Z));}
    static Map<BlockPos,BlockState> layout(){return new IronDrive().draw();}
    private Map<BlockPos,BlockState> draw(){
        set(9,3,6,Frontier.MOTOR.get().defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH));
        pin(9,3,5,Z,false);
        for(int sign:new int[]{-1,1}){
            pin(9+sign,4,5,Z,true);pin(9+2*sign,5,5,Z,false);pin(9+3*sign,6,5,Z,true);
        }
        // West branch. The low take-offs drive a horizontal intake and the inclined belt.
        z(6,6,1,4);g(6,6,0,X);y(6,4,5,0);g(6,3,0,X);
        z(6,3,1,1);g(6,3,2,X);z(6,3,3,3);
        z(6,6,-4,-1);g(6,6,-5,Y);x(4,5,6,-5);g(3,6,-5,Z);
        y(3,4,5,-5);g(3,3,-5,X);z(3,3,-4,3);
        // Transverse gallery. A rising shaft takes power to the bridge.
        x(-5,2,6,-5);g(-6,6,-5,Z);y(-6,7,8,-5);g(-6,9,-5,X);z(-6,9,-4,-4);
        // West gable. One take-off drives the corner belt and the upper pinion drives the mill.
        g(-7,6,-5,Y);z(-7,6,-4,2);g(-7,6,3,X);g(-7,7,3,X);y(-7,8,8,3);
        g(-7,9,3,X);g(-7,9,4,Y);y(-7,10,10,3);pin(-7,11,3,Y,true);
        // East branch, splitting behind the wet deck into blower, ore conveyor and presses.
        z(12,6,-4,4);g(12,6,-5,Y);g(11,6,-5,Y);
        z(11,6,-7,-6);g(11,6,-8,X);y(11,7,7,-8);g(11,8,-8,X);y(11,9,9,-8);g(11,10,-8,X);
        x(13,16,6,-5);g(17,6,-5,Z);g(17,7,-5,X);z(17,7,-4,-4);
        g(18,6,-5,Z);y(18,7,8,-5);g(18,9,-5,X);
        pin(18,9,-4,Z,false);pin(19,9,-4,Z,false);pin(19,8,-4,Z,false);
        // The descending line keeps all three belt sections spinning south.
        x(19,20,6,-5);g(21,6,-5,Z);y(21,5,5,-5);g(21,4,-5,X);z(21,4,-4,-4);
        g(21,4,-3,Y);x(20,20,4,-3);z(21,4,-2,-2);g(21,4,-1,X);z(21,4,0,0);
        g(21,4,1,Y);x(20,20,4,1);z(21,4,2,4);g(21,4,5,X);
        y(21,3,3,5);g(21,2,5,X);g(21,1,5,Z);x(20,20,1,5);
        return Collections.unmodifiableMap(blocks);
    }
}
