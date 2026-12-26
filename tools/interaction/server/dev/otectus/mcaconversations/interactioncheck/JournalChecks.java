package dev.otectus.mcaconversations.interactioncheck;

import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.journal.DisclosedNpcNote;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import java.util.UUID;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;

/** Dedicated-server fixture for disposable worlds only. Start with write, save and stop, then restart with read. */
@Mod("mca_interaction_checks")
public final class JournalChecks {
    public JournalChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::started);
    }

    private void started(ServerStartedEvent event) {
        String mode = System.getProperty("interaction.journal", "");
        if (!mode.equals("write") && !mode.equals("read")) return;
        var life = SocialLifeSavedData.get(event.getServer());
        var relationships = RelationshipSavedData.get(event.getServer());
        int topics = SocialDialogueCatalog.active().size();
        if (topics != 57) throw new AssertionError("Bundled topics " + topics);
        for (int i = 1; i <= 4096; i++) {
            UUID player = new UUID(901, i);
            UUID actor = new UUID(902, i);
            var note = new DisclosedNpcNote(actor, "QA " + i, "farmer", null, null, null, null, "friend", null, null, 1, 2, false);
            if (mode.equals("write")) {
                life.putNote(player, note, 2);
                life.setJournalRecoveryVersion(player, 2);
                life.recordTopicUnlock(player, actor, "first");
                if (!relationships.claimDialogue(actor, player, "qa", 1, 7)) throw new AssertionError("initial claim " + i);
            } else if (!note.equals(life.note(player, actor).orElseThrow())
                    || life.journalRecoveryVersion(player) != 2 || !life.hasPersistedTopicUnlock(player, actor, "first")
                    || !relationships.recentDialogue(actor, player, 2).contains("qa")
                    || relationships.claimDialogue(actor, player, "qa", 2, 7)) {
                throw new AssertionError("Persistent journal or cooldown mismatch " + i);
            }
        }
        System.out.println("JOURNAL PASS " + mode + " 4096 players, " + topics + " topics");
    }
}
