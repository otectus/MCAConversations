package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.UiSymbols;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.conversation.EngagementPolicy;
import dev.otectus.mcaconversations.locale.LineVoice;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Renders a villager's dialogue line as a chat message and delivers it — the whisper is the proven
 * chat-safe path already used by {@code McaCompat.sayInDialogue}'s fallback ({@code sendSystemMessage},
 * an unsigned system message, so no 1.19+ chat-signing implications). The MCA {@link Component} is
 * forwarded intact (never flattened to a string) so client-side lang, personality overlay, and template
 * args survive. One thing is decided here rather than left to the client: which {@code /N} variant of a
 * pooled line is spoken, because a reply that reaches several players must not become several different
 * sentences (see {@link dev.otectus.mcaconversations.locale.VariantPools}). Delivery is deferred through
 * {@link ChatModeScheduler} for a humanized latency.
 */
public final class ChatDelivery {

    private ChatDelivery() {
    }

    /** Schedules the villager's (already fully-resolved) line for delivery to {@code player}. */
    public static void villagerSays(Entity villager, ServerPlayer player, Component line) {
        villagerSays(villager, player, line, 0);
    }

    /** As above, with the audience the caller has already classified this utterance for. */
    public static void villagerSays(Entity villager, ServerPlayer player, Component line,
                                    UtteranceAudience audience) {
        villagerSays(villager, player, line, 0, (ChatModeSession.Scope) null, audience);
    }

    /**
     * As {@link #villagerSays(Entity, ServerPlayer, Component)} but adds {@code extraDelayTicks} on top
     * of the humanized reply delay — the stagger offset for ambient multi-responder replies (spec §12.3).
     */
    public static void villagerSays(Entity villager, ServerPlayer player, Component line, int extraDelayTicks) {
        villagerSays(villager, player, line, extraDelayTicks, (ChatModeSession.Scope) null, (UtteranceAudience) null);
    }

    /** As above, with an explicit audience. */
    public static void villagerSays(Entity villager, ServerPlayer player, Component line,
                                    int extraDelayTicks, UtteranceAudience audience) {
        villagerSays(villager, player, line, extraDelayTicks, (ChatModeSession.Scope) null, audience);
    }

    /**
     * Full form: {@code feedback} (nullable) is the redirect scope whose {@link
     * ChatModeSession.Scope#heartsDelta} — written after {@code selectAnswer} returns — is appended as
     * a subtle {@code (+2 ♥)} suffix at <em>delivery</em> time, speaker-visible only.
     */
    static void villagerSays(Entity villager, ServerPlayer player, Component line, int extraDelayTicks,
                             ChatModeSession.Scope feedback) {
        villagerSays(villager, player, line, extraDelayTicks, feedback, null);
    }

    /**
     * Full form. {@code audience} is the frozen classification of this utterance; a null one is
     * derived here from the speaker's own exchange, and derivation that cannot bind the metadata to
     * this speaker falls back to the participant.
     */
    static void villagerSays(Entity villager, ServerPlayer player, Component line, int extraDelayTicks,
                             ChatModeSession.Scope feedback, UtteranceAudience audience) {
        villagerSays(villager, player, line, extraDelayTicks, feedback, audience,
                dev.otectus.mcaconversations.conversation.DeliveryIntent.NONE);
    }

    /**
     * As {@link #villagerSays(Entity, ServerPlayer, Component, int, UtteranceAudience)}, naming what
     * the line is for. {@code intent}'s follow-up runs only if the line is actually delivered.
     */
    public static void villagerSays(Entity villager, ServerPlayer player, Component line, int extraDelayTicks,
                                    UtteranceAudience audience,
                                    dev.otectus.mcaconversations.conversation.DeliveryIntent intent) {
        villagerSays(villager, player, line, extraDelayTicks, null, audience, intent);
    }

    /**
     * Full form. The line's context — its reply, topic, beat and audience — is frozen here, beside the
     * stamping that names it, and carried to delivery (handoff §4.1): read later, the session could
     * already describe another turn.
     */
    static void villagerSays(Entity villager, ServerPlayer player, Component line, int extraDelayTicks,
                             ChatModeSession.Scope feedback, UtteranceAudience audience,
                             dev.otectus.mcaconversations.conversation.DeliveryIntent intent) {
        McaConversationsConfig.Common cfg = McaConversationsConfig.COMMON;
        // The speaker label goes through the same audience mask as every other name, and is never the
        // raw display name when masking cannot be done safely.
        String name = McaCompat.getVillagerName(villager).filter(n -> !n.isBlank())
                .flatMap(n -> dev.otectus.mcaconversations.compat.policy.AudienceNames.forViewer(player, n))
                .orElse("Villager");
        MutableComponent speakerName = nameComponent(name);
        // Choose the pooled variant here, once, rather than letting every recipient's client roll
        // its own — see VariantPools. Also yields the sentence length the delay is scaled from.
        Voiced voiced = voice(line, villager, player);
        // Its utterance identity rides inside the line itself, so every recipient's chat log, the
        // optional chat speech and the dedupe that keeps it to one reading all name the same line.
        Component spoken = dev.otectus.mcaconversations.conversation.UtteranceStamp.stamp(player, voiced.line(),
                dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.NPC_LINE,
                dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.CHAT,
                villager == null ? null : villager.getUUID());
        MutableComponent rendered = applyFormat(cfg.chatModeMessageFormat.get(), speakerName, lineComponent(spoken));

        MinecraftServer server = player.getServer();
        long now = server != null ? server.overworld().getGameTime() : 0L;
        int delay = ChatModeScheduler.computeDelayTicks(cfg.chatModeReplyDelayTicks.get(), voiced.length());
        delay = dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies.scaleReplyDelayTicks(villager, delay);
        delay += Math.max(0, extraDelayTicks);
        UtteranceAudience classified = audience == null ? classify(villager, player) : audience;
        boolean publicReplies = cfg.chatModePublicReplies.get() && classified.bystandersMayHear();
        // Public replies travel as far as an overheard player message (the addressed radius), so a
        // bystander hears whole conversations — not the question without the answer.
        double radius = McaConversationsConfig.chatModeAddressedRadius();

        int lineIndex = feedback == null ? 0 : ++feedback.linesScheduled;
        dev.otectus.mcaconversations.conversation.LineContext context =
                dev.otectus.mcaconversations.conversation.LineContext.capture(villager, player, classified, intent);
        ChatModeScheduler.scheduleOrdered(player.getUUID(), now + delay,
                () -> deliver(villager, player, rendered, spoken, publicReplies, radius, feedback, lineIndex, context),
                intent == null ? null : intent::fireDropped);
    }

    /**
     * Delivers a standalone options block when a turn opens a silent question/menu without
     * emitting any villager speech line (such as an external datapack sub-hub with {@code "silent": true}).
     */
    static void scheduleOptionsOnly(Entity villager, ServerPlayer player, Component options,
                                    long optionsRevision, int extraDelayTicks) {
        if (player == null || options == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        long now = server != null ? server.overworld().getGameTime() : 0L;
        int delay = Math.max(0, extraDelayTicks);
        double radius = McaConversationsConfig.chatModeAddressedRadius();
        ChatModeScheduler.scheduleOrdered(player.getUUID(), now + delay, () -> {
            if (!EngagementPolicy.evaluate(player, villager, radius * radius).ok()) {
                return;
            }
            boolean stillValid = dev.otectus.mcaconversations.conversation.ConversationSessions
                    .raw(player.getUUID())
                    .flatMap(dev.otectus.mcaconversations.conversation.ConversationSession::currentOffer)
                    .filter(offer -> !offer.consumed() && offer.revision() == optionsRevision)
                    .isPresent();
            if (!stillValid) {
                return;
            }
            Component stamped = dev.otectus.mcaconversations.conversation.UtteranceStamp.stamp(
                    player, options,
                    dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.FEEDBACK,
                    dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.CHAT,
                    villager == null ? null : villager.getUUID());
            player.sendSystemMessage(stamped);
        });
    }

    /**
     * Delivers a scheduled line, or drops it. Returns {@code true} iff the line was actually spoken
     * to the speaker: a drop writes no state at all — no consumed hearts suffix, no consumed options
     * block — so the exchange still owes the player its feedback if the pair comes back together.
     * Bystanders are gated by the same policy one at a time, and a bystander who has walked off only
     * misses the overheard copy; the speaker's own delivery is what the result reports.
     */
    /**
     * Evaluates delivery-time revalidation gates BEFORE any visible line emission or feedback consumption.
     * If any gate fails, {@code intent.fireDropped()} runs immediately and {@code false} is returned
     * so late, expired, replaced, or newly-suppressed queue entries never visibly speak.
     */
    static boolean evaluateDeliveryAdmission(
            boolean engagementOk,
            boolean interactionGenericOk,
            dev.otectus.mcaconversations.conversation.DeliveryIntent intent) {
        if (!engagementOk || !interactionGenericOk) {
            if (intent != null) {
                intent.fireDropped();
            }
            return false;
        }
        if (intent != null && !intent.canDeliverNow()) {
            intent.fireDropped();
            return false;
        }
        return true;
    }

    /**
     * Schedules a line through {@link ChatModeScheduler#scheduleOrdered} using the exact same
     * pre-emission {@link #evaluateDeliveryAdmission} and {@link dev.otectus.mcaconversations.conversation.DeliveryIntent}
     * settlement contract as {@link #deliver}, writing to {@code recipientSink} only when admitted.
     */
    public static void scheduleValidatedDelivery(
            java.util.UUID recipientId,
            long deliverAtTick,
            Component rendered,
            java.util.function.BooleanSupplier environmentOk,
            dev.otectus.mcaconversations.conversation.DeliveryIntent intent,
            java.util.function.Consumer<Component> recipientSink) {
        ChatModeScheduler.scheduleOrdered(recipientId, deliverAtTick, () -> {
            boolean envAllowed = environmentOk == null || environmentOk.getAsBoolean();
            if (!evaluateDeliveryAdmission(envAllowed, true, intent)) {
                return;
            }
            if (recipientSink != null) {
                recipientSink.accept(rendered);
            }
            if (intent != null) {
                intent.fireDelivered();
            }
        }, intent == null ? null : intent::fireDropped);
    }

    private static boolean deliver(Entity villager, ServerPlayer speaker, Component rendered, Component spoken,
                                   boolean publicReplies, double radius, ChatModeSession.Scope feedback,
                                   int lineIndex, dev.otectus.mcaconversations.conversation.LineContext context) {
        dev.otectus.mcaconversations.conversation.DeliveryIntent intent =
                context == null ? null : context.intent();
        EngagementPolicy.Verdict verdict = EngagementPolicy.evaluate(speaker, villager, radius * radius);
        if (!verdict.ok()) {
            // Routine: players walk away mid-sentence. Never a warning.
            McaConversations.LOGGER.debug("chat-mode reply dropped before delivery: {}", verdict);
            evaluateDeliveryAdmission(false, true, intent);
            return false;
        }
        // Re-read at delivery: a villager that became Townstead's (a Persona registered, a story was
        // offered, a form changed) since this line was scheduled is not spoken for. Nothing is
        // delivered, so no receipt, novelty or follow-up is paid either.
        boolean genericOk = dev.otectus.mcaconversations.compat.policy.InteractionPolicy.generic(speaker, villager,
                dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.AMBIENT);
        if (!genericOk) {
            McaConversations.LOGGER.debug("chat-mode reply dropped before delivery: interaction now native");
            evaluateDeliveryAdmission(true, false, intent);
            return false;
        }
        if (!evaluateDeliveryAdmission(true, true, intent)) {
            McaConversations.LOGGER.debug("chat-mode reply dropped before delivery: delivery gate refused");
            return false;
        }
        boolean lastLine = feedback != null && lineIndex == feedback.linesScheduled;
        String suffix = lastLine ? heartsSuffix(feedback.heartsDelta) : "";
        boolean hasOptions = lastLine && feedback.options != null
                && dev.otectus.mcaconversations.conversation.ConversationSessions.raw(speaker.getUUID())
                        .flatMap(dev.otectus.mcaconversations.conversation.ConversationSession::currentOffer)
                        .filter(offer -> !offer.consumed() && offer.revision() == feedback.optionsRevision).isPresent();
        Component forSpeaker = rendered;
        if (!suffix.isEmpty() || hasOptions) {
            MutableComponent personal = rendered.copy();
            // Heart feedback and the options block are one FEEDBACK utterance: identified so a
            // client can tell them from the line above them, and never spoken.
            MutableComponent block = Component.empty();
            if (!suffix.isEmpty()) {
                feedback.heartsDelta = 0; // consume: an exchange shows its feedback exactly once
                int heart = suffix.indexOf('♥');
                block.append(Component.empty().append(suffix.substring(0, heart))
                        .append(UiSymbols.glyph("♥")).append(suffix.substring(heart + 1))
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
            if (hasOptions) {
                // The choices belong to the player being asked, never to bystanders overhearing.
                block.append(Component.literal("\n")).append(feedback.options);
                feedback.options = null; // consume: shown once, under the line that prompted them
            }
            personal.append(dev.otectus.mcaconversations.conversation.UtteranceStamp.stamp(speaker, block,
                    dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.FEEDBACK,
                    dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.CHAT,
                    villager == null ? null : villager.getUUID()));
            forSpeaker = personal;
        }
        speaker.sendSystemMessage(forSpeaker);
        java.util.List<java.util.UUID> overheard = new java.util.ArrayList<>();
        if (feedback != null) {
            // The player has now heard this turn: run whatever was waiting on that (see
            // ChatModeSession#deferUntilDelivered). Once per turn, on the first line that lands.
            feedback.fireDelivered();
        }
        if (publicReplies && villager.level() instanceof ServerLevel level && overhearable(level, rendered)) {
            double r2 = radius * radius;
            for (ServerPlayer other : level.players()) {
                // Same policy the speaker was gated by, so an overhearing player is refused for the
                // same stated reason rather than by a second, differently-worded distance test.
                if (other != speaker && EngagementPolicy.evaluate(other, villager, r2).ok()
                        && dev.otectus.mcaconversations.compat.policy.InteractionPolicy.generic(other, villager,
                                dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.AMBIENT)) {
                    other.sendSystemMessage(rendered); // relationship feedback is personal — speaker only
                    overheard.add(other.getUUID());
                }
            }
        }
        // Recorded after the fact, from who was actually sent the line: an intended audience is not
        // a delivery, and a dropped or out-of-range recipient must never be counted as one.
        McaConversations.LOGGER.debug("chat-mode line delivered to the speaker and {} bystander(s)", overheard.size());
        // The one point at which this line counts as heard: its intent's follow-up, its gesture and
        // any bubble it answers are all decided from here, never from the scheduling above.
        dev.otectus.mcaconversations.conversation.DeliveryReceipts.chatDelivered(villager, speaker, overheard,
                spoken, context, villager == null ? 0L : villager.level().getGameTime());
        return true;
    }

    /**
     * Whether a line rendered for its speaker may also be sent, byte for byte, to bystanders. Names in
     * it were masked for the speaker, who may have been told a Persona family name a bystander was
     * not. Where Personas can exist, the line is overheard only when masking it for anyone changes
     * nothing (it names no told-only family) and that mask is available; otherwise it stays with the
     * speaker. Elsewhere every line is overhearable, as before.
     */
    static boolean overhearable(ServerLevel level, Component rendered) {
        if (!dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern()) {
            return true;
        }
        String text = rendered.getString();
        return dev.otectus.mcaconversations.compat.policy.AudienceNames.forAnyone(level.getServer(), text)
                .filter(text::equals).isPresent();
    }

    /** The audience {@link #classify} gives a line nobody classified; the graphical receipt uses it. */
    public static UtteranceAudience audienceOf(Entity villager, ServerPlayer player) {
        try {
            return classify(villager, player);
        } catch (Throwable t) {
            return UtteranceAudience.participantOnly("unclassifiable");
        }
    }

    /**
     * Derives the audience of a line nobody classified, binding the metadata to this speaker.
     *
     * <p>The session's privacy and last speech act describe <em>its</em> exchange. When the villager
     * speaking is not that exchange's villager — a bystander interjecting, or an ambient line from a
     * second speaker — the metadata is somebody else's and is not used; the line stays with the
     * participant instead.
     */
    static UtteranceAudience classify(Entity villager, ServerPlayer player) {
        dev.otectus.mcaconversations.conversation.ConversationSession conversation =
                dev.otectus.mcaconversations.conversation.ConversationSessions.raw(player.getUUID()).orElse(null);
        boolean bound = conversation != null && villager != null
                && villager.getUUID().equals(conversation.villagerId());
        if (!bound) {
            return UtteranceAudience.participantOnly("no exchange bound to this speaker");
        }
        dev.otectus.mcaconversations.history.PrivacyLevel privacy =
                conversation.plan().flatMap(dev.otectus.mcaconversations.scene.ConversationPlan::episodeId)
                        .flatMap(id -> dev.otectus.mcaconversations.history.History.of(villager)
                                .flatMap(history -> history.episode(id)))
                        .map(dev.otectus.mcaconversations.history.EpisodeRecord::privacy).orElse(null);
        return UtteranceAudience.ofDialogue(privacy, conversation.lastNpcAct().orElse(null), true);
    }

    /** Public-chat configuration never promotes a recorded confidence, disclosure or unknown line. */
    static boolean mayBroadcast(dev.otectus.mcaconversations.history.PrivacyLevel privacy,
                                dev.otectus.mcaconversations.conversation.NpcSpeechAct act) {
        return UtteranceAudience.ofDialogue(privacy, act, true).bystandersMayHear();
    }

    /**
     * Median length of a pooled dialogue line in our own {@code en_us} (58 characters). Stands in for
     * the real length whenever the component cannot be resolved server-side, which on a dedicated
     * server is every translatable line — {@code assets/} is never mounted there, so
     * {@link Component#getString()} hands back the raw lang key instead of a sentence.
     */
    static final int NOMINAL_LINE_LENGTH = 58;

    /** A line with its pooled variant already chosen, and the sentence length the delay scales from. */
    record Voiced(Component line, int length) {
    }

    /**
     * Picks the pooled variant for this line, and measures the sentence that was picked.
     *
     * <p>The choice itself belongs to {@link LineVoice}: it is the same decision the interaction
     * screen needs, it has to remember what this villager last said to this player, and it has to
     * come out the same for the speaker and for every bystander inside the addressed radius. All
     * that is left here is the one thing that is chat's own business — how long to spend pretending
     * to type it.
     */
    private static Voiced voice(Component line, Entity villager, ServerPlayer player) {
        LineVoice.Voiced voiced = LineVoice.pin(line, villager, player);
        int length = voiced.length() > 0 ? voiced.length() : typedLength(voiced.line().getString());
        String rawKey = "";
        if (line != null && line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
            rawKey = tc.getKey();
        } else if (voiced.line().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc2) {
            rawKey = tc2.getKey();
        }
        Component framed = dev.otectus.mcaconversations.compat.mobcompat.MobCompatMannerisms
                .maybeWrap(voiced.line(), villager, player, rawKey, false);
        return new Voiced(framed, length);
    }

    /**
     * Pure: the length to scale the reply delay by, given whatever {@code getString()} produced. A
     * still-unresolved lang key is not a sentence — measuring it would make the delay track key length
     * instead of typing time — so those fall back to {@link #NOMINAL_LINE_LENGTH}.
     */
    static int typedLength(String resolved) {
        if (resolved == null || resolved.isEmpty()
                || resolved.charAt(0) == '#' || resolved.startsWith("dialogue.")) {
            return NOMINAL_LINE_LENGTH;
        }
        return resolved.length();
    }

    /** Subtle relationship feedback: {@code " (+2 ♥)"} / {@code " (−2 ♥)"}; empty for no change. */
    static String heartsSuffix(int delta) {
        if (delta == 0) {
            return "";
        }
        return delta > 0 ? " (+" + delta + " ♥)" : " (−" + (-delta) + " ♥)";
    }

    /** Builds the unstyled villager name component so proximity chat matches MCA's plain white villager names. */
    static MutableComponent nameComponent(String name) {
        return Component.literal(name);
    }

    /** Applies default grey styling to villager-spoken chat text while keeping existing colors and translatable contents intact. */
    static MutableComponent lineComponent(Component line) {
        return line.copy().withStyle(style -> style.getColor() == null ? style.withColor(ChatFormatting.GRAY) : style);
    }

    /**
     * Substitutes {@code %1$s} (villager name) and {@code %2$s} (the line Component) into the configured
     * template while keeping both as real Components — {@code String.format} can't be used because the
     * line must not be flattened.
     */
    static MutableComponent applyFormat(String template, Component name, Component line) {
        MutableComponent out = Component.empty();
        int i = 0;
        int len = template.length();
        StringBuilder literal = new StringBuilder();
        while (i < len) {
            if (template.startsWith("%1$s", i)) {
                flush(out, literal);
                out.append(name);
                i += 4;
            } else if (template.startsWith("%2$s", i)) {
                flush(out, literal);
                out.append(line);
                i += 4;
            } else {
                literal.append(template.charAt(i));
                i++;
            }
        }
        flush(out, literal);
        return out;
    }

    private static void flush(MutableComponent out, StringBuilder literal) {
        if (literal.length() > 0) {
            out.append(Component.literal(literal.toString()));
            literal.setLength(0);
        }
    }
}
