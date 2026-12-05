package dev.otectus.mcaconversations.attention;

import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.conversation.AgeGroup;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.ConversationDanger;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.conversation.TopicExhaustion;
import dev.otectus.mcaconversations.conversation.TopicGate;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.TopicRecencyRecord;
import dev.otectus.mcaconversations.scene.BusyState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;

import java.util.Optional;

/**
 * The shared, read-only proof that a signal has a concrete conversation behind it right now (handoff
 * §5.4). It composes the gates the real entry points enforce — {@link TopicGate} is one of them, not
 * the whole of it — and changes nothing: no action runs, no thread advances, no history pair is
 * created, no random line is consumed, no hub is remembered and no initiative budget is spent.
 *
 * <p>The same probe decides whether a bubble is drawn and whether the GUI's attention entry is
 * listed, and opening the entry still goes through MCA's own selection, which re-checks everything:
 * a cached signal is never authorisation to bypass a gate.
 */
public final class ConversationAvailabilityProbe {

    private ConversationAvailabilityProbe() {
    }

    /** Why a pair or a route is unavailable. Diagnostics only; a player is never shown these. */
    public enum Reason {
        AVAILABLE,
        NOT_A_VILLAGER, GONE, ELSEWHERE, TOO_FAR, BABY, BUSY, TRADING, DANGER, PERSONA,
        NO_ROUTE, GATED, CONSTRAINED, EXHAUSTED, DISCUSSED_TODAY
    }

    /** A verdict: available with its entry, or the first reason it is not. */
    public record Verdict(Reason reason, Optional<TopicEntry> entry) {
        public boolean available() {
            return reason == Reason.AVAILABLE;
        }

        static Verdict no(Reason reason) {
            return new Verdict(reason, Optional.empty());
        }
    }

    /**
     * Whether this villager may be offered to this player at all: present, beside them, not a baby, not
     * busy with something that outranks talk, not in a danger lockout and not a Townstead Persona.
     */
    public static Reason pair(Entity villager, ServerPlayer player, double interestDistance) {
        if (villager == null || !McaCompat.isMcaVillager(villager)) {
            return Reason.NOT_A_VILLAGER;
        }
        if (!(villager instanceof LivingEntity living) || !living.isAlive() || villager.isRemoved()) {
            return Reason.GONE;
        }
        if (player == null || player.isSpectator() || player.level() != villager.level()) {
            return Reason.ELSEWHERE;
        }
        if (player.distanceToSqr(villager) > interestDistance * interestDistance) {
            return Reason.TOO_FAR;
        }
        if (McaCompat.ageGroup(villager) == AgeGroup.BABY) {
            return Reason.BABY;
        }
        if (BusyState.of(villager, player.getUUID()).isHard()) {
            return Reason.BUSY;
        }
        if (villager instanceof AbstractVillager merchant && merchant.isTrading()) {
            return Reason.TRADING;
        }
        long overworld = villager.getServer() == null ? 0L : villager.getServer().overworld().getGameTime();
        if (ConversationDanger.lockedOut(villager.getUUID(), overworld)) {
            return Reason.DANGER;
        }
        try {
            if (!dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(villager, player)) {
                return Reason.PERSONA;
            }
        } catch (Throwable ignored) {
            // Unreadable Persona state: the selection guard still refuses a Persona entry.
        }
        return Reason.AVAILABLE;
    }

    /**
     * Whether {@code topic} can be opened by this player with this villager today, through its real
     * catalog entry.
     *
     * @param continuation true for a thread's own resume, which keeps the exhaustion exception the hub
     *                     already grants continuations
     */
    public static Verdict route(Entity villager, ServerPlayer player, String topic, long today, boolean continuation) {
        Optional<TopicEntry> found = ConversationCatalogLoader.active().topic(topic);
        if (found.isEmpty()) {
            return Verdict.no(Reason.NO_ROUTE);
        }
        TopicEntry entry = found.get();
        if (!TopicGate.allows(entry, villager, player)) {
            return Verdict.no(Reason.GATED);
        }
        if (!McaCompat.checkConstraints(villager, player, entry.entryQuestion(), entry.entryAnswer())) {
            return Verdict.no(Reason.CONSTRAINED);
        }
        if (!continuation && TopicExhaustion.hides(entry, villager, player)) {
            return Verdict.no(Reason.EXHAUSTED);
        }
        boolean discussedToday = History.pair(villager, player)
                .map(pair -> pair.recency().daysSince(TopicRecencyRecord.Level.TOPIC, entry.id(), today) == 0L)
                .orElse(false);
        if (discussedToday) {
            return Verdict.no(Reason.DISCUSSED_TODAY);
        }
        return new Verdict(Reason.AVAILABLE, Optional.of(entry));
    }
}
