package dev.otectus.mcaconversations.compat.quests;

import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatSpecies;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatSubRole;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for MCA: Conversations 2.0.4 C4 (MCA: Quests interop):
 * speaker-constrained {@link TalkAboutMatcher} matching, legacy unrestricted compatibility,
 * and durable {@link SocialLifeSavedData} topic unlock persistence across restarts.
 */
class QuestsInterop204Test {

    @Test
    void legacyTalkAboutObjectiveMatchesAnySpeakerWhileConstrainedMatchesOnlyMatchingSpeaker() {
        ResourceLocation signal = ResourceLocation.fromNamespaceAndPath("mcaconversations", "fantasy_factions_ways");
        ResourceLocation otherSignal = ResourceLocation.fromNamespaceAndPath("mcaconversations", "millager_watch");
        UUID captainId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();

        MobCompatProfile knightCaptain = new MobCompatProfile(
                MobCompatSpecies.FANTASY_FACTION, MobCompatSubRole.FACTION_KNIGHT_LEADER,
                "mcamobcompat:fantasy_factions", "villagerpatrols:knight_leader",
                "friendly", "active", false, false, false);
        MobCompatProfile millagerDoctor = new MobCompatProfile(
                MobCompatSpecies.MILLAGER, MobCompatSubRole.MILLAGER_DOCTOR,
                "mcamobcompat:millager", "millager:doctor",
                "friendly", "active", false, false, false);

        TalkAboutMatcher.SignalSpeakerContext captainCtx =
                new TalkAboutMatcher.SignalSpeakerContext(captainId, Optional.of(knightCaptain), true);
        TalkAboutMatcher.SignalSpeakerContext nonGiverDoctorCtx =
                new TalkAboutMatcher.SignalSpeakerContext(otherId, Optional.of(millagerDoctor), false);

        // Legacy objective without speaker constraints still matches any speaker on the right topic
        assertFalse(TalkAboutMatcher.hasSpeakerConstraint(
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false));
        assertTrue(TalkAboutMatcher.matchesSignal("fantasy_factions_ways",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false,
                signal, captainId, captainCtx));
        assertTrue(TalkAboutMatcher.matchesSignal("fantasy_factions_ways",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false,
                signal, otherId, nonGiverDoctorCtx));
        assertFalse(TalkAboutMatcher.matchesSignal("fantasy_factions_ways",
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false,
                otherSignal, captainId, captainCtx));

        // Role + species + adapter + quest_giver constrained objective
        assertTrue(TalkAboutMatcher.hasSpeakerConstraint(
                Optional.of(captainId.toString()), Optional.of("faction_knight_leader"),
                Optional.of("fantasy_faction"), Optional.of("mcamobcompat:fantasy_factions"), true));
        assertTrue(TalkAboutMatcher.matchesSignal("fantasy_factions_ways",
                Optional.of(captainId.toString()), Optional.of("faction_knight_leader"),
                Optional.of("fantasy_faction"), Optional.of("mcamobcompat:fantasy_factions"), true,
                signal, captainId, captainCtx));
        assertFalse(TalkAboutMatcher.matchesSignal("fantasy_factions_ways",
                Optional.of(captainId.toString()), Optional.of("faction_knight_leader"),
                Optional.of("fantasy_faction"), Optional.of("mcamobcompat:fantasy_factions"), true,
                signal, otherId, nonGiverDoctorCtx),
                "Wrong speaker UUID/role/species/giver must not advance constrained objective");
        assertFalse(TalkAboutMatcher.matchesSignal("fantasy_factions_ways",
                Optional.of(captainId.toString()), Optional.of("faction_knight_leader"),
                Optional.of("fantasy_faction"), Optional.of("mcamobcompat:fantasy_factions"), true,
                signal, captainId, null),
                "Missing server-side speaker context must fail closed for constrained objective");
    }

    @Test
    void persistedTopicUnlocksSurviveNbtSaveLoadAndScopeByPlayerAndCharacter() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID npc = UUID.randomUUID();

        assertFalse(life.hasPersistedTopicUnlock(playerA, npc, "fantasy_factions_ways"));
        life.recordTopicUnlock(playerA, npc, "fantasy_factions_ways");
        // Idempotent second call
        life.recordTopicUnlock(playerA, npc, "fantasy_factions_ways");

        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertTrue(reloaded.hasPersistedTopicUnlock(playerA, npc, "fantasy_factions_ways"));
        assertFalse(reloaded.hasPersistedTopicUnlock(playerB, npc, "fantasy_factions_ways"),
                "Topic unlock must be player-scoped");
        assertFalse(reloaded.hasPersistedTopicUnlock(playerA, npc, "millager_watch"));
    }
}
