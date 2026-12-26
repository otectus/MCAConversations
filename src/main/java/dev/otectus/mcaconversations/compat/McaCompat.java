package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.locale.LineVoice;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.conversation.AgeGroup;
import dev.otectus.mcaconversations.personality.Personalities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

/**
 * The single point of contact with Minecraft Comes Alive: Reborn (together with the
 * {@code compat.mca} adapter package, which implements MCA functional interfaces).
 *
 * <p><b>No MCA type appears anywhere in this file.</b> Every MCA class and member is reached by name
 * at runtime through {@link McaHandles}, which probes for MCA's package root rather than assuming
 * one. That is not gold-plating: MCA repackaged mid-version-line. It ships a Forgix-merged
 * "Universal" jar, so its Forge classes sit under a loader-named root — {@code forge.net.mca.*}
 * through 7.7.0-beta.2, and {@code forge.net.conczin.mca.*} from 7.7.1-alpha.1, when the base package
 * was renamed. The root cannot be inferred from the version number, only probed.
 *
 * <p>This file used to {@code import forge.net.mca.*}, and on the renamed build that made every
 * method here throw {@code NoClassDefFoundError} while the JVM resolved the types in its own
 * signatures — before any {@code catch} could run. {@code McaBridge} caught it once at registration
 * and disabled the whole mod, which is why chat with villagers went silent.
 *
 * <p>Every method still fails safe: type guards, {@code try/catch (Throwable)}, DEBUG log, documented
 * safe default. MCA API drift must never crash a server.
 */
public final class McaCompat {

    private McaCompat() {
    }

    /** True for an MCA human villager (not the zombie variant). */
    public static boolean isMcaVillager(Entity entity) {
        return McaHandles.isVillager(entity);
    }

    /** The villager's raw MCA name string (for gossip snapshot caching). Safe default: empty. */
    public static Optional<String> getVillagerName(Entity entity) {
        if (isMcaVillager(entity)) {
            try {
                // Vanilla dispatch on a vanilla receiver: MCA overrides getDisplayName to return the
                // villager's given name, and reobfJar rewrites this call site, so it must not be
                // resolved by name the way MCA's own methods are.
                return Optional.ofNullable(entity.getDisplayName()).map(Component::getString);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("MCA getVillagerName failed; defaulting empty", t);
            }
        }
        return Optional.empty();
    }

    /**
     * The villager's localized profession text (e.g. "Farmer", "Guard"). Returned as a Component
     * so translation resolves client-side in the player's locale. Safe default: empty.
     */
    public static Optional<Component> getProfessionText(Entity villager) {
        try {
            return Optional.ofNullable(McaHandles.professionText(villager));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MCA getProfessionText failed; defaulting empty", t);
            return Optional.empty();
        }
    }

    /** The player's relationship hearts with this villager. Safe default: 0. */
    public static int getHearts(ServerPlayer player, Entity villager) {
        return McaHandles.hearts(villager, player);
    }

    /**
     * Moves hearts through MCA's own reward path — the same call its native {@code positive}/
     * {@code negative} dialogue actions make — so the heart particle, the interaction-fatigue bump,
     * the {@code HEARTS_CRITERION} advancement trigger and the mood change all still happen.
     *
     * <p>Returns the <b>measured</b> change ({@code after − before}), not the requested one. MCA
     * doubles a negative delta inside {@code rewardHearts} for a {@code SENSITIVE} villager, so the
     * requested number is not always what the player receives, and the honest figure is the one to
     * log and to show as chat heart feedback.
     *
     * <p>Note that MCA's native actions call {@code modifyMoodValue} once themselves <em>and</em>
     * again inside {@code rewardHearts}; this path moves mood once, which is the intended behaviour
     * for guarded conversation outcomes. Safe default: 0 (nothing moved). <b>Server side only.</b>
     */
    public static int rewardHearts(Entity villager, ServerPlayer player, int delta) {
        if (delta == 0 || player == null || !isMcaVillager(villager)) {
            return 0;
        }
        try {
            int before = getHearts(player, villager);
            McaHandles.rewardHearts(villager, player, delta);
            return getHearts(player, villager) - before;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MCA rewardHearts({}) failed; no hearts moved", delta, t);
            return 0;
        }
    }

    // ------------------------------------------------------------------
    // World state (weather; season/holiday later)
    // ------------------------------------------------------------------

    /** True when it is raining in the entity's level. Safe default: false. */
    public static boolean isRaining(Entity entity) {
        if (entity != null) {
            try {
                return entity.level().isRaining();
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("isRaining failed; defaulting false", t);
            }
        }
        return false;
    }

    /** True when it is thundering (a storm) in the entity's level. Safe default: false. */
    public static boolean isThundering(Entity entity) {
        if (entity != null) {
            try {
                return entity.level().isThundering();
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("isThundering failed; defaulting false", t);
            }
        }
        return false;
    }

    /** The world calendar day at this entity. Safe default: 0. */
    public static long getWorldDay(Entity entity) {
        if (entity != null) {
            try {
                return dev.otectus.mcaconversations.util.WorldClock.gameDay(entity.level());
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("getWorldDay failed; defaulting 0", t);
            }
        }
        return 0L;
    }

    // ------------------------------------------------------------------
    // LongTermMemory (dialogue memory) primitives
    // ------------------------------------------------------------------

    /**
     * Writes a LongTermMemory entry expiring {@code durationTicks} from now (MCA stores expiry
     * time; its JSON {@code memory} condition reads time-remaining). <b>Server side only.</b>
     */
    public static void remember(Entity villager, String id, long durationTicks) {
        McaHandles.remember(villager, id, durationTicks);
    }

    /** Writes a permanent (never-expiring) LongTermMemory entry. <b>Server side only.</b> */
    public static void rememberForever(Entity villager, String id) {
        McaHandles.rememberForever(villager, id);
    }

    /** True when an unexpired LongTermMemory entry exists (or a persisted player-scoped unlock matches). */
    public static boolean hasMemory(Entity villager, String id) {
        if (McaHandles.memoryTicks(villager, id).orElse(0L) > 0L) {
            return true;
        }
        return checkPersistedTopicUnlock(villager, id);
    }

    private static boolean checkPersistedTopicUnlock(Entity villager, String id) {
        if (villager == null || id == null || villager.getServer() == null) {
            return false;
        }
        String prefix = dev.otectus.mcaconversations.state.MemoryIds.PREFIX + "unlock.";
        if (!id.startsWith(prefix)) {
            return false;
        }
        int lastDot = id.lastIndexOf('.');
        if (lastDot <= prefix.length()) {
            return false;
        }
        String topic = id.substring(prefix.length(), lastDot);
        String uuidRaw = id.substring(lastDot + 1);
        try {
            UUID playerId = UUID.fromString(uuidRaw);
            UUID canonicalId = dev.otectus.mcaconversations.social.journal.SocialJournalService
                    .resolveCanonicalCharacterId(villager);
            var life = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(villager.getServer());
            return life.hasPersistedTopicUnlock(playerId, canonicalId, topic)
                    || life.hasPersistedTopicUnlock(playerId, villager.getUUID(), topic);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** Ticks remaining until the memory expires (0 = missing/expired). Safe default: empty. */
    public static OptionalLong getMemoryRemaining(Entity villager, String id) {
        return McaHandles.memoryTicks(villager, id);
    }

    // ------------------------------------------------------------------
    // Dialogue line delivery
    // ------------------------------------------------------------------

    /**
     * Shows a line from the villager inside the open interact/dialogue screen, exactly like MCA's
     * own {@code say} dialogue action: {@code getTranslatable} handles the spouse-aware player name
     * (always {@code %1$s}), dialogue-type key fallback, and (client-side) random {@code /N}
     * variants; extra args land at {@code %2$s}+.
     *
     * <p>{@code phrase} is the key <em>without</em> the {@code dialogue.} prefix. Fallback when
     * MCA's network path fails: plain system chat message. <b>Server side only.</b>
     */
    public static void sayInDialogue(Entity villager, ServerPlayer player, String phrase, Object... args) {
        Optional<MutableComponent> built = getDialogueLine(villager, player, phrase, args);
        if (built.isEmpty()) {
            return;
        }
        // Name the pooled variant here, on the server, before the packet leaves. MCA would otherwise
        // resolve the pool on the client with a fresh random draw and no memory of the last sentence,
        // which is what makes a pool of three read like a pool of one. See LineVoice.
        // Then give it its utterance identity, after the pin and before it leaves, so the card, the
        // chat log, the speech lookup and the answer offer can all name this one line.
        boolean chat = dev.otectus.mcaconversations.chat.ChatModeSession.activeFor(player);
        Component pinned = LineVoice.pinned(built.get(), villager, player);
        boolean solemn = getMoodName(villager)
                .map(m -> m.contains("sad") || m.contains("depressed") || m.contains("unhappy"))
                .orElse(false);
        Component framed = dev.otectus.mcaconversations.compat.mobcompat.MobCompatMannerisms
                .maybeWrap(pinned, villager, player, "dialogue." + phrase, solemn);
        Optional<Component> line = Optional.of(dev.otectus.mcaconversations.conversation.UtteranceStamp.stamp(
                player, framed,
                dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.NPC_LINE,
                chat ? dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.CHAT
                        : dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.GUI,
                chat && villager != null ? villager.getUUID() : null));
        if (McaHandles.sendDialogueLine(player, line.get())) {
            if (!chat) {
                // A graphical line is delivered the moment MCA's network takes it; a chat-mode one is
                // redirected into ChatDelivery, which reports its own delivery after its typing delay.
                dev.otectus.mcaconversations.conversation.DeliveryReceipts.guiDelivered(villager, player, line.get(),
                        dev.otectus.mcaconversations.conversation.DeliveryIntent.NONE);
            }
            return;
        }
        McaConversations.LOGGER.debug("MCA sayInDialogue({}) failed; falling back to chat", phrase);
        try {
            Component chatLine = line.get();
            if (villager != null && !chat) {
                chatLine = dev.otectus.mcaconversations.conversation.UtteranceStamp.stamp(
                        player, framed,
                        dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.NPC_LINE,
                        dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.CHAT,
                        villager.getUUID());
            }
            Component fallback = villager == null ? chatLine
                    : Component.empty().append(villager.getDisplayName()).append(": ")
                            .append(chatLine.copy().withStyle(style -> style.getColor() == null
                                    ? style.withColor(ChatFormatting.GRAY) : style));
            player.sendSystemMessage(fallback);
        } catch (Throwable t2) {
            McaConversations.LOGGER.debug("Chat fallback failed too; dropping line", t2);
        }
    }

    /**
     * Builds a villager-voiced dialogue line via MCA's {@code getTranslatable} — the same path
     * {@link #sayInDialogue} uses, minus delivery. {@code getTranslatable} resolves the spouse-aware
     * player name ({@code %1$s}), the per-personality/age lang overlay markers, and (client-side) random
     * {@code /N} variants; extra args land at {@code %2$s}+. {@code phrase} is the key <em>without</em>
     * the {@code dialogue.} prefix. Safe default: empty (caller falls back). <b>Server side only.</b>
     */
    public static Optional<MutableComponent> getDialogueLine(Entity villager, ServerPlayer player,
                                                             String phrase, Object... args) {
        try {
            return Optional.ofNullable(McaHandles.translatable(villager, player, "dialogue." + phrase, args));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MCA getDialogueLine({}) failed; defaulting empty", phrase, t);
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------------
    // Relationships / family
    // ------------------------------------------------------------------

    /** The villager's spouse UUID, empty when unmarried. Safe default: empty. */
    public static Optional<UUID> getPartnerUuid(Entity villager) {
        return McaHandles.partnerUuid(villager);
    }

    /** The villager's spouse display name. Safe default: empty. */
    public static Optional<String> getSpouseName(Entity villager) {
        return McaHandles.partnerName(villager);
    }

    /** Resolves a (possibly unloaded) villager's name from MCA's family tree. Safe default: empty. */
    public static Optional<String> familyTreeName(ServerLevel level, UUID villagerUuid) {
        return McaHandles.familyTreeName(level, villagerUuid);
    }

    /**
     * Copies the player's MCA-editor name (stored server-side as the {@code "villagerName"} tag in their
     * {@code PlayerSaveData} entity data) into their MCA family-tree node. MCA's {@code getTranslatable}
     * resolves the player-name slot ({@code %1$s}) from that node, so this makes every villager — ours
     * and MCA's own — address the player by their chosen MCA name rather than the vanilla username.
     * <b>No-op</b> when the player hasn't chosen a name (leaves MCA's username fallback intact).
     * <b>Server side only.</b>
     */
    public static void syncPlayerFamilyName(ServerPlayer player) {
        McaHandles.syncPlayerFamilyName(player);
    }

    /**
     * The villager's MCA personality as its bare lowercase id (e.g. {@code odd}, {@code upbeat}) —
     * the same token MCA uses as the personality prefix on dialogue lang keys. Safe default: empty.
     *
     * <p><b>Version-agnostic on purpose.</b> MCA 7.6 declares {@code Personality} as an enum and 7.7
     * as a registry-backed class, so neither {@code name()} (gone in 7.7) nor {@code getPersonalityId()}
     * (absent in 7.6) can be called from a single binary. {@code toString()} exists in both — inherited
     * from {@code Enum} on 7.6 ({@code "ODD"}) and overridden to the namespaced id on 7.7
     * ({@code "mca:odd"}) — and {@link Personalities#normalize} reduces both to {@code "odd"}. Reading
     * it as an opaque {@link Object} means the binding needs no entry for the type at all.
     */
    public static Optional<String> getPersonality(Entity villager) {
        try {
            return Optional.ofNullable(McaHandles.personalityString(villager))
                    .map(Personalities::normalize)
                    .filter(s -> !s.isEmpty());
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MCA getPersonality failed; defaulting empty", t);
            return Optional.empty();
        }
    }

    /**
     * The villager's current MCA mood name (e.g. {@code sad}, {@code overjoyed}) — the same values
     * the native {@code mood} dialogue condition matches. Safe default: empty.
     */
    public static Optional<String> getMoodName(Entity villager) {
        return Optional.ofNullable(McaHandles.moodName(villager));
    }

    /** True when the villager's MCA age state is ADULT. Safe default: false (fail closed for gating). */
    public static boolean isAdult(Entity villager) {
        return ageGroup(villager) == AgeGroup.ADULT;
    }

    /** True when the villager is married (to anyone — player or villager). Safe default: false. */
    public static boolean isMarried(Entity villager) {
        return McaHandles.isMarried(villager);
    }

    /** True when the villager is married to exactly this player. Safe default: false. */
    public static boolean isMarriedToPlayer(Entity villager, UUID playerUuid) {
        return McaHandles.isMarriedTo(villager, playerUuid);
    }

    /**
     * Authoritative MCA partnership view for a player, separating player spouses/fiances from
     * MCA NPC villagers (avoiding upstream {@code IRelationshipManager.isEngaged} confusion).
     */
    public record PlayerPartnerView(
            Optional<UUID> partnerUuid,
            Optional<String> partnerName,
            String relationshipState,
            boolean partnerIsPlayer,
            boolean marriedToPlayer,
            boolean marriedToVillager,
            boolean engagedWithPlayer,
            boolean engagedWithVillager) {
        public static final PlayerPartnerView SINGLE = new PlayerPartnerView(
                Optional.empty(), Optional.empty(), "single",
                false, false, false, false, false);
    }

    /**
     * Resolves a player's authoritative MCA partnership state without misclassifying an NPC marriage
     * as a player engagement.
     */
    public static PlayerPartnerView playerPartner(ServerPlayer player) {
        if (player == null) {
            return PlayerPartnerView.SINGLE;
        }
        Optional<UUID> partnerUuid = McaHandles.playerPartnerUuid(player);
        Optional<String> partnerName = McaHandles.playerPartnerName(player);
        String state = McaHandles.playerRelationshipState(player).orElse("single");
        boolean partnerIsPlayer = partnerUuid.isPresent()
                && ("married_to_player".equals(state)
                || McaHandles.isFamilyNodePlayer(player.serverLevel(), partnerUuid.get()));
        boolean marriedToPlayer = partnerUuid.isPresent()
                && ("married_to_player".equals(state)
                || ("married".equals(state) && partnerIsPlayer));
        boolean marriedToVillager = partnerUuid.isPresent()
                && ("married_to_villager".equals(state)
                || ("married".equals(state) && !partnerIsPlayer));
        boolean engagedWithPlayer = partnerUuid.isPresent()
                && ("engaged".equals(state) || "promised".equals(state)) && partnerIsPlayer;
        boolean engagedWithVillager = partnerUuid.isPresent()
                && ("engaged".equals(state) || "promised".equals(state)) && !partnerIsPlayer;
        return new PlayerPartnerView(
                partnerUuid, partnerName, state, partnerIsPlayer,
                marriedToPlayer, marriedToVillager, engagedWithPlayer, engagedWithVillager);
    }

    /** Resolves an MCA partnership view by UUID without creating empty player save data. */
    public static PlayerPartnerView playerPartner(ServerLevel level, UUID playerUuid) {
        if (level == null || playerUuid == null) {
            return PlayerPartnerView.SINGLE;
        }
        if (level.getServer() != null) {
            ServerPlayer online = level.getServer().getPlayerList().getPlayer(playerUuid);
            if (online != null) {
                return playerPartner(online);
            }
        }
        Optional<UUID> partnerUuid = McaHandles.playerPartnerUuid(level, playerUuid);
        Optional<String> partnerName = partnerUuid.flatMap(id -> McaHandles.familyTreeName(level, id));
        String state = McaHandles.playerRelationshipState(level, playerUuid).orElse("single");
        boolean partnerIsPlayer = partnerUuid.isPresent()
                && ("married_to_player".equals(state)
                || McaHandles.isFamilyNodePlayer(level, partnerUuid.get()));
        boolean marriedToPlayer = partnerUuid.isPresent()
                && ("married_to_player".equals(state)
                || ("married".equals(state) && partnerIsPlayer));
        boolean marriedToVillager = partnerUuid.isPresent()
                && ("married_to_villager".equals(state)
                || ("married".equals(state) && !partnerIsPlayer));
        boolean engagedWithPlayer = partnerUuid.isPresent()
                && ("engaged".equals(state) || "promised".equals(state)) && partnerIsPlayer;
        boolean engagedWithVillager = partnerUuid.isPresent()
                && ("engaged".equals(state) || "promised".equals(state)) && !partnerIsPlayer;
        return new PlayerPartnerView(
                partnerUuid, partnerName, state, partnerIsPlayer,
                marriedToPlayer, marriedToVillager, engagedWithPlayer, engagedWithVillager);
    }

    public static boolean isFamilyNodePlayer(ServerLevel level, UUID entityUuid) {
        return McaHandles.isFamilyNodePlayer(level, entityUuid);
    }

    /**
     * True when MCA's family tree records a prohibited close/blood family bond between the villager
     * and the player (never force-loads chunks; reads {@code FamilyTree} SavedData).
     */
    public static boolean isProhibitedFamilyRelation(Entity villager, ServerPlayer player) {
        if (villager == null || player == null || !(villager.level() instanceof ServerLevel level)) {
            return false;
        }
        UUID vId = villager.getUUID();
        UUID pId = player.getUUID();
        if (vId.equals(pId)) {
            return true;
        }
        return isRelative(level, vId, pId)
                || isRelative(level, pId, vId)
                || isGrandParent(level, vId, pId)
                || isGrandParent(level, pId, vId)
                || isUncle(level, vId, pId)
                || isUncle(level, pId, vId)
                || McaHandles.parentsOf(level, vId).contains(pId)
                || McaHandles.parentsOf(level, pId).contains(vId)
                || McaHandles.siblingsOf(level, vId).contains(pId)
                || McaHandles.childrenOf(level, vId).contains(pId);
    }

    /** Pure romance eligibility evaluator for deterministic unit testing and server validation. */
    public static boolean isRomanceEligiblePure(
            boolean isAdult,
            boolean villagerMarriedToThisPlayer,
            boolean villagerCommittedToOther,
            boolean playerHasOtherPartner,
            boolean prohibitedFamilyRelation) {
        if (!isAdult || prohibitedFamilyRelation) {
            return false;
        }
        return !villagerCommittedToOther && !playerHasOtherPartner;
    }

    /**
     * The structural romance gate for the Attraction axis and all romantic content: the villager
     * must be an adult, non-relatives, and either married to this player or free of competing
     * marriages/engagements on either side. <b>Fails closed</b> — any MCA read failure means not
     * eligible; a compat break must never open romance toward a child, teen, close relative, or
     * someone else's partner.
     */
    public static boolean isRomanceEligible(Entity villager, ServerPlayer player) {
        if (villager == null || player == null || !isAdult(villager)) {
            return false;
        }
        UUID playerUuid = player.getUUID();
        UUID villagerUuid = villager.getUUID();
        if (villager.level() != player.level() || !McaHandles.permitsRomance(villager, player)) return false;
        return isRomanceEligiblePure(true, isMarriedToPlayer(villager, playerUuid),
                !availablePartner(relationshipState(villager), McaHandles.partnerUuid(villager), playerUuid),
                !availablePartner(McaHandles.playerRelationshipState(player), McaHandles.playerPartnerUuid(player), villagerUuid),
                isProhibitedFamilyRelation(villager, player));
    }

    static boolean availablePartner(Optional<String> state, Optional<UUID> partner, UUID target) {
        return switch (state.orElse("")) {
            case "single", "widow" -> true;
            case "married", "married_to_player", "married_to_villager", "promised", "engaged" ->
                    partner.filter(target::equals).isPresent();
            default -> false;
        };
    }

    /** True when the villager's MCA age state is BABY (used for birth detection). Safe default: false. */
    public static boolean isBaby(Entity villager) {
        return "baby".equals(McaHandles.ageStateName(villager));
    }

    /**
     * The villager's MCA age state as a lowercase name ({@code baby}, {@code toddler},
     * {@code child}, {@code teen}, {@code adult}) — the same vocabulary the native
     * {@code age_group} dialogue condition matches. Safe default: empty.
     *
     * <p>Chat mode uses this to pick an age-appropriate voice: babies babble rather than answer,
     * and toddlers get their own shorter variants of the chat-mode replies (see {@code AgeVoice}).
     */
    public static Optional<String> getAgeGroup(Entity villager) {
        return Optional.ofNullable(McaHandles.ageStateName(villager));
    }

    /**
     * The same read as {@link #getAgeGroup}, typed. An unreadable or unrecognised age state is
     * {@link AgeGroup#UNKNOWN}, which no age allow-list ever admits.
     */
    public static AgeGroup ageGroup(Entity villager) {
        String state = McaHandles.ageStateName(villager);
        // MCA before 7.8 leaves a villager summoned with NBT (a command, a structure, another mod's
        // spawner) on "unassigned" for good. Vanilla's age is still right, and MCA itself reads zero or
        // more as adult; a child's stays unknown, because which childhood stage it is cannot be told.
        Integer vanillaAge = villager instanceof net.minecraft.world.entity.AgeableMob mob ? mob.getAge() : null;
        return resolveAge(state, vanillaAge);
    }

    static AgeGroup resolveAge(String state, Integer vanillaAge) {
        if ("unassigned".equalsIgnoreCase(state) && vanillaAge != null && vanillaAge >= 0) return AgeGroup.ADULT;
        AgeGroup group = AgeGroup.fromMca(state);
        // A tracked ADULT can lag an age edit. Never grant adult access on conflicting evidence.
        return group == AgeGroup.ADULT && vanillaAge != null && vanillaAge < 0 ? AgeGroup.UNKNOWN : group;
    }

    // ------------------------------------------------------------------
    // Villages
    // ------------------------------------------------------------------

    /** The id of the villager's home village. Safe default: empty. */
    public static OptionalInt getHomeVillageId(Entity villager) {
        return McaHandles.homeVillageId(villager);
    }

    /** The villager's home village name. Safe default: empty. */
    public static Optional<String> getHomeVillageName(Entity villager) {
        return McaHandles.homeVillageName(villager);
    }

    /** A village's name by id, for callers with no resident entity to hand. Safe default: empty. */
    public static Optional<String> getVillageName(ServerLevel level, int villageId) {
        return McaHandles.villageName(level, villageId);
    }

    /**
     * MCA's own {@code Village} object for an id, handed back as an opaque {@link Object}.
     *
     * <p>The one MCA read whose <em>type</em> a caller must not see. Townstead's village-spirit
     * aggregator takes an MCA {@code Village}, and the Townstead binding reaches it through a
     * method handle whose parameters are all {@code Object} precisely so that no MCA package name
     * enters that binding. Returning the real type here would put it straight back.
     *
     * <p>Nothing outside a guarded compatibility package should call this. Safe default: empty.
     */
    public static Optional<Object> villageHandle(ServerLevel level, int villageId) {
        return McaHandles.villageHandle(level, villageId);
    }

    /** The nearest MCA village id within {@code radius} of {@code pos}. Safe default: empty. */
    public static OptionalInt findNearestVillageId(ServerLevel level, BlockPos pos, int radius) {
        return McaHandles.nearestVillageId(level, pos, radius);
    }

    /** The currently-loaded resident villager entities of a village. Safe default: empty list. */
    public static List<Entity> loadedVillageResidents(ServerLevel level, int villageId) {
        return McaHandles.loadedResidents(level, villageId);
    }

    /**
     * The full resident UUID set of a village — <b>independent of chunk loading</b>, so unloaded
     * residents still count. This is what arrival/departure diffing reads, so an unloaded villager is
     * never mistaken for one who left. Safe default: empty set.
     */
    public static Set<UUID> villageResidentUuids(ServerLevel level, int villageId) {
        return McaHandles.residentUuids(level, villageId);
    }

    /** UUID→name for the full residency set (also names unloaded residents). Safe default: empty map. */
    public static Map<UUID, String> villageResidentNames(ServerLevel level, int villageId) {
        return McaHandles.residentNames(level, villageId);
    }

    // ------------------------------------------------------------------
    // Chat mode: driving the dialogue engine as a GUI button click would
    // ------------------------------------------------------------------

    /**
     * Drives MCA's dialogue engine exactly as a GUI button click would: runs the full weighted Result
     * selection for {@code answerName} under {@code questionId} and triggers the chosen Result's actions
     * (say/next, hearts, remember, and every {@code conversations_*} custom action). Delivery of the
     * resulting {@code say}/{@code next} GUI packets is redirected to chat by {@code NetworkHandlerMixin}
     * while a {@code ChatModeSession} redirect scope is open. Returns false on any failure. <b>Server side
     * only.</b>
     */
    /**
     * Drives MCA's dialogue engine with explicit tri-state outcome distinguishing pre-dispatch
     * unavailability from post-entry failure so callers never replay side effects (C06).
     */
    public static McaHandles.DispatchResult selectAnswerDetailed(
            Entity villager, ServerPlayer player, String questionId, String answerName) {
        try (dev.otectus.mcaconversations.conversation.DialoguePairScope ignored =
                     dev.otectus.mcaconversations.conversation.DialoguePairScope.open(player,
                             villager == null ? null : villager.getUUID())) {
            return McaHandles.selectAnswerDetailed(villager, player, questionId, answerName);
        }
    }

    public static boolean selectAnswer(Entity villager, ServerPlayer player, String questionId, String answerName) {
        return selectAnswerDetailed(villager, player, questionId, answerName) == McaHandles.DispatchResult.COMPLETED;
    }

    /**
     * Enforces an answer's {@code constraints} the way the GUI does at render time (MCA's
     * {@code selectAnswer} trusts the click and does <em>not</em> re-validate), so chat mode cannot
     * trigger e.g. spouse-only content for a non-spouse. Resolves the question and answer, computes the
     * villager+player's satisfied constraint set, and checks the answer accepts it.
     * <b>Fails closed:</b> an unknown binding or any MCA read failure returns false (ineligible), so a
     * compat break degrades to "answer unavailable", never "constraints bypassed".
     */
    public static boolean checkConstraints(Entity villager, ServerPlayer player, String questionId, String answerName) {
        return McaHandles.checkConstraints(villager, player, questionId, answerName);
    }

    /**
     * The UUID of the player currently in a GUI interaction (open screen) with this villager, so chat
     * mode can defer with a busy line instead of driving the engine concurrently. MCA's
     * {@code getInteractingPlayer()} is already filtered to players with an open screen. Fail-open:
     * empty on any failure. <b>Server side only.</b>
     */
    public static Optional<UUID> isInteractingWith(Entity villager) {
        return McaHandles.interactingPlayer(villager);
    }

    /**
     * Ends MCA's own interaction with this villager — its interacting-player reference and the screen
     * it opened — but only while that interaction still belongs to {@code playerId}.
     *
     * <p>Teardown stage 6 (spec §4.5): a managed discussion ending closes MCA's half of itself rather
     * than leaving MCA convinced a window is still open. Conditional by construction, so one player's
     * ending can never close the window of the player who took the villager over.
     * <b>Server side only.</b> Fail-closed: any failure returns false and changes nothing.
     */
    public static boolean stopInteractingIfOwned(Entity villager, UUID playerId) {
        return McaHandles.stopInteractingIfOwned(villager, playerId);
    }

    // ------------------------------------------------------------------
    // Living-histories context capabilities (spec §7.3)
    //
    // Added as one group because they answer one question the mod could not previously ask: what does
    // this villager's working and family life actually look like right now. Every one returns an
    // Optional or an empty collection on a miss, so ConversationContextSnapshot can record the field
    // as UNKNOWN rather than as a default that later reads like an observation.
    // ------------------------------------------------------------------

    /**
     * The villager's exact profession registry id, {@code "minecraft:farmer"}.
     *
     * <p>The single most valuable of the new reads. Until now the mod inferred a profession from
     * {@code getProfessionText}, which is a localized display string — so it could tell farmers from
     * librarians only by matching translated prose, and never noticed a profession <em>change</em>.
     * Safe default: empty.
     */
    public static Optional<String> getProfessionId(Entity villager) {
        return McaHandles.professionId(villager);
    }

    /** The MCA chore the player assigned, lowercased ({@code none}, {@code harvest}…). Empty on a miss. */
    public static Optional<String> getCurrentChore(Entity villager) {
        return McaHandles.currentChore(villager);
    }

    /** True while MCA's brain reports panic — the strongest suppressor of ordinary initiative. */
    public static boolean isPanicking(Entity villager) {
        return McaHandles.isPanicking(villager);
    }

    /** True while MCA's brain reports grief. */
    public static boolean isGrieving(Entity villager) {
        return McaHandles.isGrieving(villager);
    }

    /** The villager's assigned workplace block. Safe default: empty. */
    public static Optional<BlockPos> getWorkplace(Entity villager) {
        return McaHandles.workplace(villager);
    }

    /** The villager's assigned home block, dimension dropped. Safe default: empty. */
    public static Optional<BlockPos> getHomePos(Entity villager) {
        return McaHandles.homePos(villager);
    }

    /** Registry ids of the villager's MCA traits, lowercased. Safe default: empty set. */
    public static Set<String> getTraitIds(Entity villager) {
        return McaHandles.traitIds(villager);
    }

    /**
     * Which of {@code itemTags} the villager is carrying at least one of.
     *
     * <p>Presence only, never a count: "I have the iron" is an observation a villager can make, and
     * "we are down to nine iron" is an economy claim this mod does not get to invent (spec §12.2).
     */
    public static Set<String> getCarriedTags(Entity villager, java.util.Collection<String> itemTags) {
        return McaHandles.inventoryTags(villager, itemTags);
    }

    /** True when MCA's family tree records this UUID as deceased. Safe default: false. */
    public static boolean isDeceased(ServerLevel level, UUID villagerUuid) {
        return McaHandles.isDeceased(level, villagerUuid);
    }

    /** A villager's partner from the family tree, whether or not they are loaded. */
    public static Optional<UUID> getPartnerFromTree(ServerLevel level, UUID villagerUuid) {
        return McaHandles.partnerOf(level, villagerUuid);
    }

    /** Father then mother, absent relations skipped. Safe default: empty list. */
    public static List<UUID> getParents(ServerLevel level, UUID villagerUuid) {
        return McaHandles.parentsOf(level, villagerUuid);
    }

    public static Set<UUID> getSiblings(ServerLevel level, UUID villagerUuid) {
        return McaHandles.siblingsOf(level, villagerUuid);
    }

    public static Set<UUID> getChildren(ServerLevel level, UUID villagerUuid) {
        return McaHandles.childrenOf(level, villagerUuid);
    }

    /** A family member's profession id, so "my sister the mason" is read rather than guessed. */
    public static Optional<String> getFamilyTreeProfessionId(ServerLevel level, UUID villagerUuid) {
        return McaHandles.familyTreeProfessionId(level, villagerUuid);
    }

    /** The village's current population. Safe default: empty. */
    public static OptionalInt getVillagePopulation(ServerLevel level, int villageId) {
        return McaHandles.villagePopulation(level, villageId);
    }

    /**
     * MCA's building type token at a position ({@code library}, {@code smithy}, {@code house}…).
     *
     * <p>This is how a scene learns it is being told inside a library without any block-by-block
     * simulation of its own (spec §7.3). Safe default: empty.
     */
    public static Optional<String> getBuildingTypeAt(ServerLevel level, int villageId, BlockPos pos) {
        return McaHandles.buildingTypeAt(level, villageId, pos);
    }

    /** Opaque MCA {@code Building} handle at {@code pos}, for guarded compat adapters only. */
    public static Optional<Object> buildingHandleAt(ServerLevel level, int villageId, BlockPos pos) {
        return McaHandles.buildingHandleAt(level, villageId, pos);
    }

    /** Numeric building id of an opaque MCA {@code Building} handle. */
    public static OptionalInt buildingId(Object buildingHandle) {
        return McaHandles.buildingId(buildingHandle);
    }

    /** Every registered building of a village, id to type; empty when the village cannot be read. */
    public static Optional<Map<Integer, String>> villageBuildings(ServerLevel level, int villageId) {
        return McaHandles.villageBuildings(level, villageId);
    }

    /** MCA's relationship state token lowercased ({@code single}, {@code promised}, {@code engaged}, {@code married}…). */
    public static Optional<String> relationshipState(Entity villager) {
        return McaHandles.relationshipState(villager);
    }

    public static boolean isEngaged(Entity villager) {
        return McaHandles.isEngaged(villager);
    }

    public static boolean isEngagedWith(Entity villager, UUID targetUuid) {
        return McaHandles.isEngagedWith(villager, targetUuid);
    }

    public static boolean isPromised(Entity villager) {
        return McaHandles.isPromised(villager);
    }

    public static boolean isPromisedTo(Entity villager, UUID targetUuid) {
        return McaHandles.isPromisedTo(villager, targetUuid);
    }

    public static boolean isRelative(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return McaHandles.isRelative(level, villagerUuid, otherUuid);
    }

    public static boolean isBloodRelative(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return McaHandles.isBloodRelative(level, villagerUuid, otherUuid);
    }

    public static boolean isGrandParent(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return McaHandles.isGrandParent(level, villagerUuid, otherUuid);
    }

    public static boolean isUncle(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return McaHandles.isUncle(level, villagerUuid, otherUuid);
    }

    public static Optional<String> familyTreeGender(ServerLevel level, UUID villagerUuid) {
        return McaHandles.familyTreeGender(level, villagerUuid);
    }

    public static OptionalInt moodValue(Entity villager) {
        return McaHandles.moodValue(villager);
    }

    public static Optional<String> moveState(Entity villager) {
        return McaHandles.moveState(villager);
    }

    public static OptionalInt interactionFatigue(Entity villager, Player player) {
        return McaHandles.interactionFatigue(villager, player);
    }

    public static OptionalLong lastSeenTick(Entity villager, Player player) {
        return McaHandles.lastSeenTick(villager, player);
    }

    /** MCA 7.7+ player-specific nickname; empty on 7.6 or unset. */
    public static Optional<String> nicknameFor(Entity villager, UUID playerUuid) {
        return McaHandles.nicknameFor(villager, playerUuid);
    }

    public static Optional<BlockPos> villageCenter(ServerLevel level, int villageId) {
        return McaHandles.villageCenter(level, villageId);
    }

    public static boolean villageHasBuilding(ServerLevel level, int villageId, String buildingType) {
        return McaHandles.villageHasBuilding(level, villageId, buildingType);
    }

    public static OptionalInt villageMaxPopulation(ServerLevel level, int villageId) {
        return McaHandles.villageMaxPopulation(level, villageId);
    }

    public static OptionalDouble villageTaxes(ServerLevel level, int villageId) {
        return McaHandles.villageTaxes(level, villageId);
    }

    /** Authoritative MCA {@code Village.getReputation(Player)} score for {@code player}, or empty. */
    public static OptionalInt getVillageReputation(ServerLevel level, int villageId, Player player) {
        return McaHandles.villageReputation(level, villageId, player);
    }

    /** Sends a fresh constraint-filtered native MCA dialogue menu (e.g. {@code "main"}) without triggering actions. */
    public static boolean sendDialogueMenu(Entity villager, ServerPlayer player, String questionId) {
        return McaHandles.sendDialogueMenu(villager, player, questionId);
    }
}
