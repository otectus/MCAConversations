package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.TopicGate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Filters the answers MCA is about to offer: hides our injected {@code main} menu answer when the
 * configured {@link dev.otectus.mcaconversations.HubEntryMode} says it should not be offered.
 *
 * <p>The answer itself is added by a datapack file, which is the right mechanism for *adding* a
 * button — but MCA decides which answers a player may pick purely from {@code Constraint}s, a
 * fixed vocabulary with no notion of our config. A result whose conditions all score zero is
 * still listed, because {@code getValidAnswers} filters on constraints alone and never consults
 * result scores. So removing the button at runtime genuinely requires an injection; this is the
 * narrowest one available and it touches exactly one answer name in exactly one question.
 *
 * <p>Modes: {@code ADDITIVE} keeps the answer (MCA's Chat is untouched, the hub gets its own
 * button); {@code REPLACE} drops it because MCA's Chat already leads to the hub and two entries
 * would be duplicates; {@code HIDDEN} drops it because the UI entry is switched off.
 *
 * <p><b>Two targets, one jar</b> — see {@link NetworkHandlerMixin} for why both MCA package roots
 * are listed and why {@link Pseudo} is set. The question's own name is read through a
 * {@link Shadow}ed {@code getName()} rather than the old {@code ((Question) (Object) this)} cast,
 * which would have named the MCA type this mixin must stay agnostic about.
 *
 * <p>Server-side: {@code getValidAnswers} takes a {@code ServerPlayer}, so this loads no client
 * class and is registered in the common {@code mixins} list. {@code remap = false} (MCA's own
 * method) and {@code require = 0} — if MCA reshapes the method the button simply stays visible
 * rather than the game failing to start.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.resources.data.dialogue.Question",
        "forge.net.conczin.mca.resources.data.dialogue.Question",
}, remap = false)
public abstract class QuestionMixin {

    /** The question our {@code main.json} merges into, and the answer name it adds. */
    private static final String MAIN_QUESTION = "main";
    private static final String CONVERSATIONS_ANSWER = "conversations";
    /** The hub page, and the Townstead / MobCompat categories on it. */
    private static final String HUB_QUESTION = "conversations";
    private static final String TOWNSTEAD_CATEGORY = "townstead";
    private static final String HEARTSTEAD_CATEGORY = "heartstead";
    private static final String MOBCOMPAT_CATEGORY = "mobcompat";
    private static final String MOBCOMPAT_QUESTION = "conversations.cat.mobcompat";
    private static final String OFFER_REDEMPTION_ANSWER = "offer_redemption";
    /** The hub's attention entry (1.8.3). */
    private static final String ATTENTION_ANSWER = "attention";

    @Shadow
    public abstract String getName();

    /** One WARN for the topic filter, however many questions are scored afterwards. */
    private static boolean mcaconversations$topicFilterWarned;

    @Inject(method = "getValidAnswers", at = @At("RETURN"), require = 0)
    private void mcaconversations$filterAnswers(ServerPlayer player, @Coerce Object villager,
                                                CallbackInfoReturnable<List<String>> cir) {
        List<String> answers = cir.getReturnValue();
        if (answers == null) {
            return;
        }
        try {
            if (!McaConversationsConfig.hubEntryMode().showsOwnButton()
                    // Scoped to the main menu: only the answer we inject there is ours to remove. A
                    // same-named answer in any other question (ours or a third-party pack's) is left be.
                    && MAIN_QUESTION.equals(getName())) {
                answers.remove(CONVERSATIONS_ANSWER);
            }
            // "Life here" is Townstead's category: listed only while its content is live.
            if (HUB_QUESTION.equals(getName())
                    && !dev.otectus.mcaconversations.compat.Townstead.contentEnabled()) {
                answers.remove(TOWNSTEAD_CATEGORY);
            }
            // "Village Life (Heartstead)" is listed only while Heartstead is active.
            if (HUB_QUESTION.equals(getName())
                    && !dev.otectus.mcaconversations.compat.Heartstead.active()) {
                answers.remove(HEARTSTEAD_CATEGORY);
            }
            // "Kindred & Outsiders" (mobcompat) is listed only for active MCA: Mob Compatibility characters.
            if (HUB_QUESTION.equals(getName()) && answers.contains(MOBCOMPAT_CATEGORY)) {
                boolean showMobCompat = villager instanceof Entity entity
                        && dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                                .shouldShowMobCompatCategory(entity);
                if (!showMobCompat) {
                    answers.remove(MOBCOMPAT_CATEGORY);
                }
            }
            // "Offer redemption" is listed only while the speaker is calmly surrendered and surrender dialogue is on.
            if (MOBCOMPAT_QUESTION.equals(getName()) && answers.contains(OFFER_REDEMPTION_ANSWER)) {
                boolean allowRedemption = villager instanceof Entity entity
                        && McaConversationsConfig.mobCompatSurrenderDialogueEnabled()
                        && dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                                .isCalmlySurrendered(entity);
                if (!allowRedemption) {
                    answers.remove(OFFER_REDEMPTION_ANSWER);
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Hub-button visibility filter failed; leaving answer visible", t);
        }
        // 1.8.3: "Something on your mind?" is listed only while this player has a new attention signal
        // for this villager; opening it re-validates and drives that signal's real entry. Fails closed.
        if (HUB_QUESTION.equals(getName()) && answers.contains(ATTENTION_ANSWER)) {
            boolean visible = false;
            try {
                visible = villager instanceof Entity entity
                        && dev.otectus.mcaconversations.attention.AttentionService.guiEntryVisible(player, entity);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Attention entry check failed; the entry is hidden", t);
            }
            if (!visible) {
                answers.remove(ATTENTION_ANSWER);
            }
        }
        try {
            // A Townstead Persona keeps its authored interaction: none of this mod's entries are
            // offered for one, so hidden actions cannot come back through the hub.
            if (villager instanceof Entity entity
                    && !dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(entity, player)) {
                if (MAIN_QUESTION.equals(getName())) {
                    answers.remove(CONVERSATIONS_ANSWER);
                } else if (dev.otectus.mcaconversations.conversation.ConversationGuard.isOurQuestion(getName())) {
                    answers.clear();
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Persona filter failed; the selection guard still refuses", t);
        }
        mcaconversations$filterTopicAnswers(player, villager, answers);
    }

    /**
     * Drops catalog starters that {@link TopicGate} refuses for this villager and player: the age
     * allow-list, an optional {@code kingdom_gate} and the {@code civic_contact} requirement. MCA's
     * constraints have no {@code child} token and know nothing of kingdoms, so a gated topic would
     * otherwise still be listed and clickable; result conditions cannot help, because they are scored
     * only after the answer is on the menu.
     *
     * <p>A fault here must not widen an explicitly provider-gated topic, so the recovery path removes
     * every starter carrying a kingdom or civic gate and leaves age-only and unknown answers as MCA
     * built them. If even that recovery cannot read the catalog, the list is left untouched: this
     * injection must never throw into MCA's answer listing. Each outcome is logged once.
     */
    private void mcaconversations$filterTopicAnswers(ServerPlayer player, Object villager, List<String> answers) {
        // The age allow-list is catalog content, and it decides what goes on screen; the list a
        // player is shown must come from one bundle.
        try (dev.otectus.mcaconversations.conversation.ContentOperation ignored =
                     dev.otectus.mcaconversations.conversation.ContentOperation.open()) {
            String question = getName();
            if (!(villager instanceof Entity entity)) {
                return;
            }
            answers.removeIf(answer -> !TopicGate.allows(question, answer, entity, player));
        } catch (Throwable t) {
            // A runtime integration fault must not widen an explicitly restricted topic. Preserve the
            // old soft-fail behavior for age-only and unknown answers, but remove explicit provider gates.
            try {
                String question = getName();
                answers.removeIf(answer -> ConversationCatalogLoader.active().byStarter(question, answer)
                        .map(entry -> entry.kingdomGate().isPresent() || entry.civicContact() || entry.realmContact()
                                || entry.townstead() || entry.heartstead() || entry.romanticExpansion()
                                || entry.socialExpansion() || entry.mobcompatGated() || entry.familyGated()).orElse(false));
                if (!mcaconversations$topicFilterWarned) {
                    mcaconversations$topicFilterWarned = true;
                    McaConversations.LOGGER.warn("Topic gate failed; explicitly provider-gated answers were hidden", t);
                }
            } catch (Throwable recovery) {
                if (!mcaconversations$topicFilterWarned) {
                    mcaconversations$topicFilterWarned = true;
                    recovery.addSuppressed(t);
                    McaConversations.LOGGER.warn("Topic gate and its recovery both failed; answers left as MCA offered them",
                            recovery);
                }
            }
        }
    }
}
