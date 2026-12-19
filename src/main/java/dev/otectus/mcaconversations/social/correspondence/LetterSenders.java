package dev.otectus.mcaconversations.social.correspondence;

import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * How a stored letter may be shown to, and acted on by, its reader.
 *
 * <p>Whether a sender may write, be delivered, replied to or credited is
 * {@link CorrespondencePolicy#contact}; this class only shapes what is sent. Letters written before
 * 2.0.3, or before a villager was recognised as one of Townstead's own characters, stay on the server
 * untouched: the record, its read state and any attachment are kept,
 * and attachments can still be claimed once. Only what is <em>sent</em> changes:
 * <ul>
 *   <li>The sender label is the reader's masked stored name when Persona membership is a confirmed
 *       "no", and the neutral {@link #NEUTRAL_KEY} otherwise (a Persona, an unreadable registry, a
 *       mask that fails). Membership alone decides it; a story with some player does not hide a name.</li>
 *   <li>Subject, body and settlement are this mod's own translation keys, passed unchanged, or free
 *       text (older records, other producers), which passes through the same mask and is replaced by a
 *       neutral key (or dropped) when the sender is hidden or masking fails. Tokens never leave the
 *       server.</li>
 * </ul>
 */
public final class LetterSenders {

    /** A translation key the journal screen resolves in place of a sender name. */
    public static final String NEUTRAL_KEY = "mcaconversations.townstead.someone";
    public static final String WITHHELD_SUBJECT = "mcaconversations.letter.subject.withheld";
    public static final String WITHHELD_BODY = "mcaconversations.letter.body.withheld";
    /** The prefix of every subject and body key this mod writes: static text, no names. */
    private static final String OWN_KEYS = "mcaconversations.letter.";

    private LetterSenders() {
    }

    /** Everything a letter shows its reader, decided together from one membership read. */
    public record Presentation(boolean senderVisible, String sender, String subject, String body,
                               String settlement) {
    }

    /** {@code letter} as {@code reader} may receive it: see the class javadoc. */
    public static Presentation present(@Nullable MinecraftServer server, @Nullable ServerPlayer reader,
                                       LetterRecord letter) {
        boolean visible = CorrespondencePolicy.nameVisible(server, letter.senderVillagerId());
        String sender = visible ? mask(server, reader, letter.senderName()).filter(name -> !name.isBlank())
                .orElse(NEUTRAL_KEY) : NEUTRAL_KEY;
        return new Presentation(visible, sender, subject(server, reader, letter, visible),
                body(server, reader, letter, visible), settlement(server, reader, letter, visible));
    }

    /** The subject as {@code reader} may receive it. */
    public static String subject(@Nullable MinecraftServer server, @Nullable ServerPlayer reader,
                                 LetterRecord letter, boolean senderVisible) {
        return text(server, reader, letter.subjectKey(), senderVisible, WITHHELD_SUBJECT);
    }

    /** The body as {@code reader} may receive it. */
    public static String body(@Nullable MinecraftServer server, @Nullable ServerPlayer reader,
                              LetterRecord letter, boolean senderVisible) {
        return text(server, reader, letter.bodyKey(), senderVisible, WITHHELD_BODY);
    }

    /** The settlement name as {@code reader} may receive it, or blank. */
    public static String settlement(@Nullable MinecraftServer server, @Nullable ServerPlayer reader,
                                    LetterRecord letter, boolean senderVisible) {
        String raw = letter.settlementName().orElse("");
        if (raw.isBlank() || !senderVisible) {
            return "";
        }
        return mask(server, reader, raw).orElse("");
    }

    /** Pure: a key this mod wrote passes; anything else is masked text, or {@code withheld}. */
    static String text(@Nullable MinecraftServer server, @Nullable ServerPlayer reader, @Nullable String raw,
                       boolean senderVisible, String withheld) {
        if (raw == null || raw.isBlank()) {
            return withheld;
        }
        if (raw.startsWith(OWN_KEYS)) {
            return raw;
        }
        if (!senderVisible) {
            return withheld;
        }
        return mask(server, reader, raw).filter(text -> !text.isBlank()).orElse(withheld);
    }

    private static Optional<String> mask(@Nullable MinecraftServer server, @Nullable ServerPlayer reader,
                                         @Nullable String text) {
        return reader != null ? AudienceNames.forViewer(reader, text) : AudienceNames.forAnyone(server, text);
    }
}
