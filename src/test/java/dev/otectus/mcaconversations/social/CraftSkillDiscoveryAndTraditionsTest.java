package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.ItemProvenanceRecord;
import dev.otectus.mcaconversations.api.v1.model.SkillVerbDiscipline;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.ImmersiveCraftingBridge;
import dev.otectus.mcaconversations.compat.ecosystem.RunicEcosystemBridge;
import dev.otectus.mcaconversations.social.exploration.DiscoveryPublicationService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.progression.MedicineCareVisitService;
import dev.otectus.mcaconversations.social.progression.PerformanceAttributionService;
import dev.otectus.mcaconversations.social.progression.SkillVerbRegistry;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.tradition.TraditionsService;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class CraftSkillDiscoveryAndTraditionsTest {

    @BeforeEach
    @AfterEach
    void cleanup() {
        SocialExtensionRegistry.instance().clearAllForTesting();
        DiscoveryPublicationService.reset();
    }

    @Test
    void inspectsAllSixImmersiveModsAndLorecraftWhileRejectingReproductions() {
        // 1. Smithing + three-voice courier/installer separation
        CompoundTag smithTag = new CompoundTag();
        CompoundTag smithSub = new CompoundTag();
        smithSub.putString("Quality", "masterwork");
        smithSub.putString("SmithName", "Oren");
        smithTag.put("immersive_smithing", smithSub);
        smithTag.putString("CourierName", "Ivo");
        smithTag.putString("InstallerName", "Maren");
        ItemProvenanceRecord smithProv = ImmersiveCraftingBridge.inspectTagRich(smithTag).orElseThrow();
        assertTrue(smithProv.isAuthenticMasterwork());
        assertEquals(Optional.of("Oren"), smithProv.makerName());
        assertEquals(Optional.of("Ivo"), smithProv.courierName());
        assertEquals(Optional.of("Maren"), smithProv.installerName());

        // 2. Tanning, Jewelry, Enchanting, Brewing, Wool + Lorecraft
        for (String subKey : new String[]{"immersive_tanning", "immersive_jewelry", "immersive_enchanting", "immersive_brewing", "immersive_wool"}) {
            CompoundTag root = new CompoundTag();
            CompoundTag sub = new CompoundTag();
            sub.putInt("Workmanship", 90);
            sub.putInt("Q", 90);
            sub.putInt("Weave", 90);
            sub.putString("Attunement", "masterwork");
            sub.putString("Crafter", "Bram");
            sub.putString("Maker", "Bram");
            sub.putString("Enchanter", "Bram");
            sub.putString("brewerName", "Bram");
            sub.putString("Weaver", "Bram");
            root.put(subKey, sub);
            CompoundTag lore = new CompoundTag();
            lore.putString("LoreTitle", "Founding Ledger");
            root.put("rpglore", lore);
            ItemProvenanceRecord rec = ImmersiveCraftingBridge.inspectTagRich(root).orElseThrow();
            assertEquals(subKey, rec.sourceMod().getNamespace());
            assertTrue(rec.isAuthenticMasterwork());
            assertEquals(Optional.of("Founding Ledger"), rec.loreInscription());
        }

        // 3. Reproduction rejection (T08)
        CompoundTag replica = smithTag.copy();
        replica.putBoolean("Reproduction", true);
        ItemProvenanceRecord repProv = ImmersiveCraftingBridge.inspectTagRich(replica).orElseThrow();
        assertTrue(repProv.reproduction());
        assertFalse(repProv.isAuthenticMasterwork());
    }

    @Test
    void skillVerbsMedicineCarePerformanceCulturalCluesDiscoveryAndTraditions() {
        assertFalse(RunicEcosystemBridge.locksSocialAccessToStartingClass());
        assertTrue(SkillVerbRegistry.satisfiesGate(Map.of(SkillVerbDiscipline.MEDICINE, 4), SkillVerbDiscipline.MEDICINE, 3));
        assertFalse(SkillVerbRegistry.satisfiesGate(Map.of(SkillVerbDiscipline.MEDICINE, 1), SkillVerbDiscipline.MEDICINE, 3));

        // Medicine bedside visit
        RelationshipSavedData rels = RelationshipSavedData.createEmptyForTest();
        SocialMemorySavedData memories = SocialMemorySavedData.createEmptyForTest();
        UUID patient = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        UUID bardHelper = UUID.randomUUID();

        var care = MedicineCareVisitService.recordCareVisitPure(
                rels, memories, patient, player, "willow_tisane", 8L);
        assertTrue(care.recorded());
        assertEquals(0.08F, rels.peek(patient, player).orElseThrow().get(RelationshipDimension.GRATITUDE), 0.001F);

        // Performance attribution
        var perf = PerformanceAttributionService.recordAudiencePerformancePure(
                memories, patient, Optional.of(player), "Tamsin", Optional.of("Old Rowan"),
                "cinderbank_reel", true, 9L).orElseThrow();
        assertEquals("mcaconversations.performance.reaction.campfire_warm", perf.audienceReactionKey());

        // Cultural clues persist cleanly in SocialLifeSavedData
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        assertTrue(life.unlockCulturalClue(player, "reedwater_hearth_grace"));
        SocialLifeSavedData reloadedLife = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertTrue(reloadedLife.culturalClues().hasClue(player, "reedwater_hearth_grace"));

        // Discovery publication blocks credit theft
        assertTrue(DiscoveryPublicationService.registerFirsthandDiscovery(
                "sunken_arch_04", player, "Explorer", "discovery.sunken_arch", Optional.of("cinderbank"), 10L).accepted());
        var thiefAttempt = DiscoveryPublicationService.publishWithScholar(
                "sunken_arch_04", bardHelper, patient, 11L);
        assertFalse(thiefAttempt.accepted());
        assertTrue(thiefAttempt.creditProtected());

        var legitPublish = DiscoveryPublicationService.publishWithScholar(
                "sunken_arch_04", player, patient, 11L);
        assertTrue(legitPublish.accepted());
        assertTrue(legitPublish.record().orElseThrow().published());

        // Traditions prototype returns honest standalone observance
        var observances = TraditionsService.upcomingObservances(null, 6L);
        assertFalse(observances.isEmpty());
        assertTrue(observances.get(0).activeToday());
    }
}
