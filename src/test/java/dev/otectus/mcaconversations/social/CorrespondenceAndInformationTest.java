package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.information.InformationLedger;
import dev.otectus.mcaconversations.social.information.InformationRecord;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorrespondenceAndInformationTest {

    @Test
    void dailyCorrespondenceCapPreventsInboxSpam() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();

        for (int i = 0; i < SocialBudgets.CORRESPONDENCE_PER_PLAYER_DAY_CAP; i++) {
            Optional<LetterRecord> letter = CorrespondenceManager.composePure(
                    life, UUID.randomUUID(), "Alden", player, LetterKind.FRIENDLY_LETTER,
                    "subj", "body", Map.of(), Optional.of("Oakvale"), Optional.empty(),
                    10L, 100L, 400L, Optional.empty());
            assertTrue(letter.isPresent());
        }
        // Third letter on same day must be suppressed by cap
        Optional<LetterRecord> third = CorrespondenceManager.composePure(
                life, UUID.randomUUID(), "Bram", player, LetterKind.RECONNECT_REQUEST,
                "subj", "body", Map.of(), Optional.of("Oakvale"), Optional.empty(),
                10L, 120L, 400L, Optional.empty());
        assertTrue(third.isEmpty());

        LetterRecord reloaded = LetterRecord.load(life.lettersForPlayer(player).get(0).save());
        assertEquals(life.lettersForPlayer(player).get(0), reloaded);
    }

    @Test
    void privateInformationAndDistantCrimeDoNotLeakAcrossSettlements() throws Exception {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        Constructor<SocialNetworkSavedData> ctor = SocialNetworkSavedData.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        SocialNetworkSavedData network = ctor.newInstance();

        UUID witnessA = UUID.randomUUID();
        UUID friendSameSettlement = UUID.randomUUID();
        UUID friendOtherSettlement = UUID.randomUUID();
        network.recordInteraction(witnessA, friendSameSettlement, "neighbor", 0.5F, 0.4F, 0.2F, 0F, 0F, 10L);
        network.recordInteraction(witnessA, friendOtherSettlement, "traveler", 0.5F, 0.4F, 0.2F, 0F, 0F, 10L);

        UUID privateInfoId = UUID.randomUUID();
        InformationView secretCrime = new InformationView(
                privateInfoId, EpistemicLevel.PERSONALLY_WITNESSED,
                ResourceLocation.tryBuild("mcacrime", "case"),
                Optional.of(witnessA), Set.of(witnessA), Optional.of(101),
                0.95F, 10L, 30L, true,
                ResourceLocation.tryBuild("mcacrime", "theft_suspect"), Map.of());
        assertTrue(InformationLedger.contributePure(life, secretCrime, Set.of(witnessA), 10L));

        UUID localNewsId = UUID.randomUUID();
        InformationView localHarvest = new InformationView(
                localNewsId, EpistemicLevel.RELIABLE_REPORT,
                ResourceLocation.tryBuild("mcaconversations", "local"),
                Optional.of(witnessA), Set.of(witnessA), Optional.of(101),
                0.90F, 10L, 30L, false,
                ResourceLocation.tryBuild("mcaconversations", "good_harvest"), Map.of());
        assertTrue(InformationLedger.contributePure(life, localHarvest, Set.of(witnessA), 10L));

        Map<UUID, Integer> settlements = Map.of(
                witnessA, 101,
                friendSameSettlement, 101,
                friendOtherSettlement, 202);
        List<InformationRecord> spread = InformationLedger.propagateSweepPure(life, network, settlements, 10L);

        assertEquals(1, spread.size());
        assertTrue(life.info(privateInfoId).orElseThrow().holdsVillager(witnessA));
        assertFalse(life.info(privateInfoId).orElseThrow().holdsVillager(friendSameSettlement));
        assertFalse(life.info(privateInfoId).orElseThrow().holdsVillager(friendOtherSettlement));

        // Public local news spreads inside Settlement 101 but never leaks to Settlement 202
        InformationRecord afterHarvest = life.info(localNewsId).orElseThrow();
        assertTrue(afterHarvest.holdsVillager(friendSameSettlement));
        assertFalse(afterHarvest.holdsVillager(friendOtherSettlement));
        assertEquals(EpistemicLevel.SECONDHAND_ACCOUNT, afterHarvest.epistemicLevel());
        assertTrue(afterHarvest.reliability() < 0.90F);

        // Settlement-wide query without explicit holder excludes privateRecord
        List<InformationView> publicList = InformationLedger.queryPure(life, Optional.of(101), Optional.empty(), 10L, 10);
        assertEquals(1, publicList.size());
        assertEquals(localNewsId, publicList.get(0).infoId());

        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertEquals(life.allInformation().size(), reloaded.allInformation().size());
    }
}
