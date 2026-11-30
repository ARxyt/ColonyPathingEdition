package com.arxyt.colonypathingedition.core.ai.minimal;

import com.arxyt.colonypathingedition.api.extras.BedHandlingModuleExtra;
import com.arxyt.colonypathingedition.api.workersetting.BuildingHospitalExtra;
import com.arxyt.colonypathingedition.core.util.DistanceUtils;
import com.ldtteam.blockui.mod.Log;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.entity.ai.IStateAI;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.TickingTransition;
import com.minecolonies.api.entity.citizen.VisibleCitizenStatus;
import com.minecolonies.api.sounds.EventType;
import com.minecolonies.api.util.CompatibilityUtils;
import com.minecolonies.api.util.SoundUtils;
import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.core.Network;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import com.minecolonies.core.colony.buildings.modules.AbstractAssignedCitizenModule;
import com.minecolonies.core.colony.buildings.modules.BedHandlingModule;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingHospital;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingMiner;
import com.minecolonies.core.colony.interactionhandling.StandardInteraction;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.entity.pathfinding.navigation.EntityNavigationUtils;
import com.minecolonies.core.network.messages.client.SleepingParticleMessage;
import com.minecolonies.core.util.citizenutils.CitizenItemUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static com.arxyt.colonypathingedition.core.ai.minimal.NewEntityAISleep.SleepState.*;
import static com.arxyt.colonypathingedition.core.costants.AdditionalContants.STUCK_DELAY;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.START_WORKING;
import static com.minecolonies.api.entity.citizen.AbstractEntityCitizen.DATA_BED_POS;
import static com.minecolonies.api.entity.citizen.AbstractEntityCitizen.DATA_IS_ASLEEP;
import static com.minecolonies.api.util.constant.CitizenConstants.RANGE_TO_BE_HOME;
import static com.minecolonies.api.util.constant.HappinessConstants.SLEPTTONIGHT;
import static com.minecolonies.api.util.constant.TranslationConstants.COM_MINECOLONIES_COREMOD_ENTITY_CITIZEN_SLEEPING;

public class NewEntityAISleep implements IStateAI
{
    /**
     * Chance to play goHomeSound.
     */
    private static final int CHANCE = 33;

    /**
     * Max ticks of putting the citizen to bed.
     */
    private static final int MAX_BED_TICKS = 10;

    /**
     * The citizen.
     */
    private final EntityCitizen citizen;

    /**
     * Bed the citizen is using atm.
     */
    private BlockPos usedBed = null;

    /**
     * Ticks till putting the citizen into bed.
     */
    private int bedTicks = 0;

    /**
     * Should citizen skip sleeping.
     */
    private boolean onDuty = false;

    /**
     * Citizen work place.
     */
    private BlockPos workPos = null;

    public enum SleepState implements IState
    {
        WALKING_HOME,
        FIND_BED,
        SLEEPING;
    }

    /**
     * Initiate the sleep task.
     *
     * @param citizen the citizen which should sleep.
     */
    public NewEntityAISleep(final EntityCitizen citizen)
    {
        this.citizen = citizen;
        // 100 blocks - 30 seconds - straight line
        citizen.getCitizenAI().addTransition(new TickingTransition<>(CitizenAIState.SLEEP, () -> true, this::checkSleep, 20));

        citizen.getCitizenAI().addTransition(new TickingTransition<>(WALKING_HOME, () -> true, this::walkHome, 30));
        citizen.getCitizenAI().addTransition(new TickingTransition<>(FIND_BED, this::findBed, () -> SLEEPING, 30));
        citizen.getCitizenAI().addTransition(new TickingTransition<>(SLEEPING, () -> true, this::sleep, 30));
    }

    /**
     * Checks for sleep
     *
     * @return whether they should onDuty or back to workPlace first
     */
    private IState checkSleep()
    {
        final IBuilding homeBuilding = citizen.getCitizenData().getHomeBuilding();
        if (homeBuilding != null){
            citizen.getCitizenData().getCitizenHappinessHandler().resetModifier(SLEPTTONIGHT);
        }
        if (citizen.getCitizenData().getWorkBuilding() instanceof BuildingHospital hospital){
            if(((BuildingHospitalExtra)hospital).getOnDutyCitizen(citizen.getCivilianID()) == citizen.getCivilianID()){
                workPos = hospital.getPosition();
                onDuty = true;
            }
            else{
                onDuty = false;
            }
        }
        else if (citizen.getCitizenData().getWorkBuilding() instanceof BuildingMiner miner){
            if (homeBuilding != null && DistanceUtils.distHeavyY(citizen.blockPosition(), homeBuilding.getPosition()) >= 40 && !EntityNavigationUtils.walkToBuilding(citizen, miner)){
                return CitizenAIState.SLEEP;
            }
        }
        usedBed = null;
        bedTicks = 0;
        return WALKING_HOME;
    }

    /**
     * Walking to the home/bed position
     *
     * @return next state.
     */
    private IState walkHome()
    {
        if(onDuty){
            if(!EntityNavigationUtils.walkToPos(citizen, workPos, 4, true)){
                return WALKING_HOME;
            }
            citizen.getCitizenData().setVisibleStatus(VisibleCitizenStatus.SLEEP);
            citizen.getCitizenData().getCitizenHappinessHandler().resetModifier(SLEPTTONIGHT);
            citizen.setPose(Pose.SNIFFING);
            return SLEEPING;
        }
        final IBuilding homeBuilding = citizen.getCitizenData().getHomeBuilding();
        if (homeBuilding == null)
        {
            @Nullable final BlockPos homePosition = citizen.getCitizenData().getHomePosition();
            if (homePosition != null && homePosition.distSqr(BlockPos.containing(Math.floor(citizen.getX()), citizen.getY(), Math.floor(citizen.getZ()))) <= RANGE_TO_BE_HOME)
            {
                return FIND_BED;
            }
        }
        else if (homeBuilding.isInBuilding(citizen.blockPosition()))
        {
            return FIND_BED;
        }

        citizen.getCitizenData().setVisibleStatus(VisibleCitizenStatus.SLEEP);
        goHome();
        return WALKING_HOME;
    }

    /**
     * Tries to find a fitting bed, or timeouts
     *
     * @return true if continue to sleep
     */
    private boolean findBed()
    {
        if (!citizen.getCitizenSleepHandler().isAsleep() && bedTicks < MAX_BED_TICKS)
        {
            findBedAndTryToSleep();
            return false;
        }
        actionTryToSleep();
        return true;
    }

    private void findBedAndTryToSleep()
    {
        final IColony colony = citizen.getCitizenColonyHandler().getColonyOrRegister();
        if (colony != null && citizen.getCitizenData().getHomeBuilding() instanceof AbstractBuilding hut)
        {
            final BlockPos homePos = citizen.getCitizenData().getHomePosition();
            if (usedBed == null || usedBed == homePos)
            {
                final BedHandlingModule bedModule = hut.getModule(BuildingModules.BED);
                final List<BlockPos> bedList = bedModule != null ? bedModule.getRegisteredBlocks() : null;
                if (bedList != null) {
                    final int index = hut.getFirstModuleOccurance(AbstractAssignedCitizenModule.class).getAssignedCitizen().indexOf(citizen.getCitizenData());

                    if (index >= 0 && index < bedList.size()) {
                        final BlockPos pos = bedList.get(index);
                        if (WorldUtil.isEntityBlockLoaded(citizen.level(), pos)) {
                            final BlockState state = citizen.level().getBlockState(pos);
                            if (!(state.getBlock() instanceof BedBlock)) {
                                Log.getLogger().warn("There is an unreasonable bed pos in the bed list! Please report this to the author of Pathfinding Edition for Minecolonies to get further assistance!");
                                bedModule.removeBed(pos);
                                return;
                            }

                            if (state.getValue(BedBlock.PART).equals(BedPart.HEAD)) {
                                usedBed = pos;
                                return;
                            } else if (state.getValue(BedBlock.PART).equals(BedPart.FOOT)) {
                                final BlockPos newPos = pos.relative(state.getValue(BedBlock.FACING));
                                usedBed = newPos;
                                bedModule.removeBed(pos);
                                ((BedHandlingModuleExtra)bedModule).addBedPos(newPos);
                                return;
                            }
                        }
                    }
                }
                usedBed = homePos;
            }

            if (EntityNavigationUtils.walkToPosInBuilding(citizen, usedBed, citizen.getCitizenData().getHomeBuilding(), 12))
            {
                final BlockState state = citizen.level().getBlockState(usedBed);
                if (state.isBed(citizen.level(), usedBed, citizen) && state.getValue(BedBlock.OCCUPIED))
                {
                    if (!this.citizen.level().getEntitiesOfClass(LivingEntity.class, new AABB(usedBed), LivingEntity::isSleeping).isEmpty())
                    {
                        usedBed = homePos;
                    }
                }
                actionTryToSleep();
            }
            bedTicks++;
        }
    }

    private void actionTryToSleep()
    {
        if (usedBed == null || !citizen.getCitizenSleepHandler().trySleep(usedBed))
        {
            citizen.setPose(Pose.SNIFFING);
            citizen.getCitizenData().setAsleep(true);
            citizen.getCitizenData().getColony().getCitizenManager().onCitizenSleep();
            usedBed = null;
        }
        else if (usedBed != null && !citizen.getPose().equals(Pose.SLEEPING)){
            citizen.teleportTo(usedBed.getX() + 0.5D, usedBed.getY() + 1.0D, usedBed.getZ() + 0.5D);
            citizen.setPose(Pose.SLEEPING);
        }
        citizen.getCitizenData().getCitizenHappinessHandler().resetModifier(SLEPTTONIGHT);
        bedTicks = 0;
    }

    /**
     * Make sleeping
     */
    private IState sleep()
    {
        if(citizen.getCitizenData().getWorkBuilding() instanceof BuildingHospital hospital){
            if(onDuty){
                if(!hospital.getPatients().isEmpty()){
                    citizen.getCitizenSleepHandler().onWakeUp();
                    ((BuildingHospitalExtra)hospital).citizenShouldWork();
                    return START_WORKING;
                }
            }
            else{
                if(((BuildingHospitalExtra)hospital).IsThisOnDutyCitizenID(citizen.getCivilianID())){
                    workPos = hospital.getPosition();
                    onDuty = true;
                    return WALKING_HOME;
                }
                else{
                    onDuty = false;
                }
            }
        }
        if (!(citizen.getPose().equals(Pose.SLEEPING) || citizen.getPose().equals(Pose.SNIFFING))) {
            return usedBed == null ? WALKING_HOME : FIND_BED;
        }
        else {
            findBedAndTryToSleep();
            if (usedBed != null) {
                citizen.getCitizenData().setBedPos(usedBed);
            }
            else{
                return FIND_BED;
            }
        }

        Network.getNetwork().sendToTrackingEntity(new SleepingParticleMessage(citizen.getX(), citizen.getY() + 1.0d, citizen.getZ()), citizen);
        citizen.getCitizenAI().setCurrentDelay(STUCK_DELAY);
        return SLEEPING;
    }

    /**
     * While going home play a goHome sound for the specific worker by chance.
     */
    private void goHome()
    {
        final IBuilding home = citizen.getCitizenData().getHomeBuilding();
        if (home != null) {
            EntityNavigationUtils.walkToBuilding(citizen, home);
        } else {
            EntityNavigationUtils.walkToPos(citizen, citizen.getCitizenData().getHomePosition(), 4, true);
        }

        final int chance = citizen.getRandom().nextInt(CHANCE);
        if (chance <= 1 && citizen.getCitizenColonyHandler().getWorkBuilding() != null && citizen.getCitizenJobHandler().getColonyJob() != null) {
            SoundUtils.playSoundAtCitizenWith(CompatibilityUtils.getWorldFromCitizen(citizen), citizen.blockPosition(), EventType.OFF_TO_BED, citizen.getCitizenData());
            //add further workers as soon as available.
        }
    }
}
