package dev.realm.frontier.actions;

import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/** Referenced only by the client HumanoidModel.ArmPose enum extension. */
public final class ActionArm {
    private ActionArm() {}
    public static final EnumProxy<ArmPose> GESTURE =
        new EnumProxy<>(ArmPose.class,false,(IArmPoseTransformer)ActionClient::pose);
}
