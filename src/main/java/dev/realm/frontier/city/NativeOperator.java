package dev.realm.frontier.city;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.core.colony.jobs.AbstractJob;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIBasic;
import dev.realm.industry.WorkerBinding;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;

/** This runs inside the native citizen's WORKING state. Sleep, raids, food and illness stay native. */
public final class NativeOperator extends AbstractJob<NativeOperator.Agent,NativeOperator> {
    NativeStaff.Ticket ticket;
    long lastWork=-1,nextMove;
    String freightStatus="等待上工";
    public NativeOperator(ICitizenData citizen){super(citizen);}
    @Override public Agent generateAI(){return new Agent(this);}
    void bind(NativeStaff.Ticket t){
        ticket=t;
        lastWork=-1;
        getCitizen().markDirty(0);
    }
    @Override public CompoundTag serializeNBT(HolderLookup.Provider provider){
        var data=super.serializeNBT(provider);
        if(ticket!=null)data.put(NativeStaff.KEY,ticket.write());
        return data;
    }
    @Override public void deserializeNBT(HolderLookup.Provider provider,CompoundTag data){
        super.deserializeNBT(provider,data);
        ticket=NativeStaff.Ticket.read(data.getCompound(NativeStaff.KEY));
        lastWork=-1;
    }
    @Override public void onRemoval(){
        // Death and reassignment must not silently convert this factory to unattended operation.
        lastWork=-1;
        getCitizen().setWorking(false);
        super.onRemoval();
    }

    public static final class Agent extends AbstractEntityAIBasic<NativeOperator,NativeOffice.Post> {
        private long nextWalk;
        public Agent(NativeOperator job){super(job);}
        @Override public Class<NativeOffice.Post> getExpectedBuildingClass(){return NativeOffice.Post.class;}
        @Override public void tick(){
            var ticket=job.ticket;
            if(ticket==null&&NativeFreight.work(world,job,worker))return;
            var citizen=job.getCitizen();
            var site=ticket==null?null:NativeStaff.site(world,ticket);
            if(site==null||NativeStaff.operator(world,ticket)!=job||citizen.getEntity().orElse(null)!=worker
                    ||!PlantMachines.ready(world,site,ticket.tile())){
                job.lastWork=-1;
                citizen.setWorking(false);
                citizen.setJobStatus(JobStatus.IDLE);
                worker.getNavigation().stop();
                return;
            }
            var spindle=PlantMachines.drive(site,ticket.tile());
            long now=world.getGameTime();
            if(!WorkerBinding.canReachPress(world,spindle,worker)){
                job.lastWork=-1;
                citizen.setWorking(false);
                citizen.setJobStatus(JobStatus.WORKING);
                if(now>=nextWalk){
                    var floor=PlantMachines.foundry(site,ticket.tile())?PlantMachines.at(site,ticket.tile(),9,2,7):PlantMachines.at(site,ticket.tile(),2,1,0);
                    worker.getNavigation().moveTo(floor.getX()+.5,floor.getY(),floor.getZ()+.5,1);
                    nextWalk=now+40;
                }
                return;
            }
            worker.getNavigation().stop();
            worker.getLookControl().setLookAt(spindle.getX()+.5,spindle.getY()+.5,spindle.getZ()+.5);
            citizen.setWorking(true);
            citizen.setJobStatus(JobStatus.WORKING);
            job.lastWork=now;
            if(now%10==0)worker.swing(InteractionHand.MAIN_HAND);
        }
    }
}
