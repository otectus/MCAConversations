package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.ambition.AmbitionKind;
import dev.otectus.mcaconversations.social.ambition.AmbitionRecord;
import dev.otectus.mcaconversations.social.conflict.ConflictService;
import dev.otectus.mcaconversations.social.conflict.ConflictSeverity;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ConflictAndAmbitionTest {

    @Test
    void differentiatesConflictSeveritiesAndPreventsFabricatedAmbitionCompletion() {
        RelationshipRecord minor = new RelationshipRecord();
        minor.set(RelationshipDimension.RESENTMENT, ConflictSeverity.MINOR_DISAGREEMENT.resentmentDelta());
        PersonalityVector empathetic = PersonalityVector.derive("friendly", 11L, null);
        assertEquals(ConflictService.ApologyOutcome.RECONCILED,
                ConflictService.evaluateApologyPure(empathetic, minor, ConflictSeverity.MINOR_DISAGREEMENT, false));

        RelationshipRecord betrayed = new RelationshipRecord();
        betrayed.set(RelationshipDimension.RESENTMENT, ConflictSeverity.BETRAYAL.resentmentDelta());
        PersonalityVector suspicious = PersonalityVector.derive("crabby", 22L, null);
        assertEquals(ConflictService.ApologyOutcome.REFUSED,
                ConflictService.evaluateApologyPure(suspicious, betrayed, ConflictSeverity.BETRAYAL, false));
        assertNotEquals(ConflictService.ApologyOutcome.REFUSED,
                ConflictService.evaluateApologyPure(empathetic, betrayed, ConflictSeverity.BETRAYAL, true));

        // Corrupt NBT claiming realization without verified proof must downgrade safely to PURSUING
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", AmbitionKind.ESTABLISH_BUSINESS.key());
        tag.putString("stage", AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED.name());
        tag.putLong("started", 1L);
        tag.putLong("updated", 2L);
        AmbitionRecord loaded = AmbitionRecord.load(tag);
        assertEquals(AmbitionRecord.Stage.PURSUING, loaded.stage());

        AmbitionRecord confirmed = new AmbitionRecord(
                AmbitionKind.ESTABLISH_BUSINESS, AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED,
                1L, 10L, Optional.of("mcakingdoms|bakery_registered"));
        assertEquals(AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED,
                AmbitionRecord.load(confirmed.save()).stage());
    }
}
