package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge;
import dev.otectus.mcaconversations.client.townstead.RpgDialogueHudCoordinator;
import dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Focused regression tests for cross-mod audit fixes:
 * MC-004 (Kingdoms political climate), XM-015 (RpgDialogueHudCoordinator resize/nesting baseline),
 * and Heartstead 7.8.5 wear-part sync (PlayerModel rightSleeve/leftSleeve + 7.7.x rightArmwear/leftArmwear).
 */
class AuditCompatibilityRegressionTest {

    @AfterEach
    void cleanup() {
        RpgDialogueHudCoordinator.reset();
    }

    /** Synthetic legacy MCA 7.7.x HumanoidModel exposing rightArmwear/leftArmwear fields. */
    private static final class LegacyArmwearModel extends HumanoidModel<LivingEntity> {
        final ModelPart rightArmwear = new ModelPart(List.of(), Map.of());
        final ModelPart leftArmwear = new ModelPart(List.of(), Map.of());

        LegacyArmwearModel(ModelPart root) {
            super(root);
        }
    }

    @Test
    void kingdomsPoliticalClimateSummaryMatchesRealmsAndWarfareFlags() {
        assertEquals(Optional.empty(), KingdomsSocialBridge.summarizePoliticalClimatePure(false, false, false, true, true));
        assertEquals(Optional.empty(), KingdomsSocialBridge.summarizePoliticalClimatePure(true, true, false, true, true));
        assertEquals(Optional.of("active_politics"), KingdomsSocialBridge.summarizePoliticalClimatePure(true, true, true, false, false));
        assertEquals(Optional.of("active_realms"), KingdomsSocialBridge.summarizePoliticalClimatePure(true, true, true, true, false));
        assertEquals(Optional.of("active_politics_and_warfare"), KingdomsSocialBridge.summarizePoliticalClimatePure(true, true, true, false, true));
        assertEquals(Optional.of("active_realms_and_warfare"), KingdomsSocialBridge.summarizePoliticalClimatePure(true, true, true, true, true));
    }

    @Test
    void rpgDialogueHudCoordinatorPreservesBaselineAcrossResizeAndNestedScreens() {
        Object screenA = new Object();
        Object screenB = new Object();

        // Screen A opens with HUD visible (hideGui=false) -> captures false baseline.
        RpgDialogueHudCoordinator.onOpened(screenA, false);
        // Window resize re-invokes init() on same Screen A while hideGui is already true -> must NOT overwrite baseline.
        RpgDialogueHudCoordinator.onOpened(screenA, true);
        // Nested Screen B opens while Screen A is active -> baseline remains false.
        RpgDialogueHudCoordinator.onOpened(screenB, true);
        // Closing Screen A while Screen B is still open does NOT restore HUD prematurely.
        assertEquals(Optional.empty(), RpgDialogueHudCoordinator.onClosed(screenA, true));
        // Closing final Screen B restores original hideGui=false baseline cleanly.
        assertEquals(Optional.of(false), RpgDialogueHudCoordinator.onClosed(screenB, false));
        // Duplicate close is a no-op.
        assertEquals(Optional.empty(), RpgDialogueHudCoordinator.onClosed(screenB, false));

        // If player already had F1 (hideGui=true) before opening Screen C, closing preserves true.
        Object screenC = new Object();
        RpgDialogueHudCoordinator.onOpened(screenC, true);
        assertEquals(Optional.of(true), RpgDialogueHudCoordinator.onClosed(screenC, false));
    }

    @Test
    void heartsteadWearPartsSyncSupportsPlayerModelSleevesAndLegacyArmwear() {
        // MCA 7.8.5 VillagerPlayerModel extends PlayerModel (rightSleeve/leftSleeve).
        ModelPart playerRoot = LayerDefinition.create(
                PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot();
        PlayerModel<LivingEntity> playerModel = new PlayerModel<>(playerRoot, false);
        playerModel.rightArm.xRot = 1.25F;
        playerModel.leftArm.yRot = -0.75F;
        playerModel.head.zRot = 0.4F;

        HeartsteadClientBridge.syncVillagerMCAWearParts(playerModel);
        assertEquals(1.25F, playerModel.rightSleeve.xRot, 1.0E-5F);
        assertEquals(-0.75F, playerModel.leftSleeve.yRot, 1.0E-5F);
        assertEquals(0.4F, playerModel.hat.zRot, 1.0E-5F);

        // MCA 7.7.x legacy HumanoidModel with rightArmwear/leftArmwear fields.
        ModelPart humanoidRoot = LayerDefinition.create(
                HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot();
        LegacyArmwearModel legacyModel = new LegacyArmwearModel(humanoidRoot);
        legacyModel.rightArm.xRot = -0.9F;
        legacyModel.leftArm.zRot = 0.55F;
        legacyModel.head.xRot = 0.2F;

        HeartsteadClientBridge.syncVillagerMCAWearParts(legacyModel);
        assertEquals(-0.9F, legacyModel.rightArmwear.xRot, 1.0E-5F);
        assertEquals(0.55F, legacyModel.leftArmwear.zRot, 1.0E-5F);
        assertEquals(0.2F, legacyModel.hat.xRot, 1.0E-5F);
    }
}
