package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.compat.KingdomBridge;
import dev.otectus.mcaconversations.compat.CivicBridge;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.function.Predicate;

/**
 * The shared age, kingdom, civic-contact, Townstead and family-perspective decision used by every
 * catalog-topic entry path,
 * plus — on the starter overloads only — whether this pair has already discussed the topic to the end
 * ({@link TopicExhaustion}). The {@link TopicEntry} overload leaves that out on purpose: the dynamic
 * hub's slots go through it, and a Continue/Ask entry carries a live thread or episode, which is new
 * content whatever the topic's history.
 */
public final class TopicGate {

    private TopicGate() {
    }

    /** True when this pair is not a catalog starter, or its complete gate currently passes. */
    public static boolean allows(String question, String answer, Entity villager, ServerPlayer player) {
        return allows(ConversationCatalogLoader.active(), question, answer, villager, player);
    }

    public static boolean allows(ConversationCatalog catalog, String question, String answer,
                                 Entity villager, ServerPlayer player) {
        if (catalog == null || question == null || answer == null) return true;
        return catalog.byStarter(question, answer)
                .map(entry -> allows(entry, villager, player) && !TopicExhaustion.hides(entry, villager, player))
                .orElse(true);
    }

    /** Runtime decision for a known catalog row, also used by the dynamic hub. */
    public static boolean allows(TopicEntry entry, Entity villager, ServerPlayer player) {
        if (entry == null) return true;
        if (villager == null || !entry.allowsAge(McaCompat.ageGroup(villager))) return false;
        // A Townstead Persona stays on its native route: no generic topic, by any entry path.
        if (!dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(villager, player)) return false;
        if (entry.townstead() && !dev.otectus.mcaconversations.compat.Townstead.contentEnabled()) return false;
        if (entry.townstead() && !TownsteadTopics.systemsOn(entry.id())) return false;
        if (entry.heartstead() && !allowsHeartsteadSubFeature(entry.id(), entry.subGate().orElse(null))) return false;
        if (entry.vampirism() && !allowsVampirismTopic(entry.id(), entry.subGate().orElse(null), villager, player)) return false;
        if (entry.werewolves() && !allowsWerewolvesTopic(entry.id(), villager, player)) return false;
        if (entry.romanticExpansion() && (!dev.otectus.mcaconversations.compat.RomanticExpansion.active()
                || !dev.otectus.mcaconversations.McaConversationsConfig.romanticExpansionDialogueTopics())) {
            return false;
        }
        if (entry.socialExpansion() && !allowsSocialExpansionTopic(entry.id(), entry.subGate().orElse(null), villager, player)) {
            return false;
        }
        if (entry.kingdomGate().map(gate -> KingdomBridge.allows(gate, player, villager)).orElse(true) == false) {
            return false;
        }
        if (entry.civicContact() && CivicBridge.speakerContext(player, villager).isEmpty()) return false;
        if (entry.realmContact() && !dev.otectus.mcaconversations.compat.RealmDialogue.test(
                new dev.otectus.mcaconversations.compat.RealmDialogue.Query(null, true, null, null), player, villager)) return false;
        if (entry.kingdomAudience()) {
            if (player == null || player.getServer() == null
                    || !dev.otectus.mcaconversations.compat.KingdomAudienceBridge.isAvailable()
                    || !dev.otectus.mcaconversations.compat.KingdomAudienceBridge.capabilities(player.getServer()).allowsRead()) {
                return false;
            }
        }
        if (entry.mobcompatGated()) {
            if (!dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                    .shouldShowMobCompatCategory(villager)) {
                return false;
            }
            if (!entry.mobcompatSpecies().isEmpty()
                    && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                            .matchesSpeciesIds(villager, entry.mobcompatSpecies())) {
                return false;
            }
            if (!entry.mobcompatSubRoles().isEmpty()
                    && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                            .matchesSubRoleIds(villager, entry.mobcompatSubRoles())) {
                return false;
            }
            if (!entry.mobcompatAdapters().isEmpty()
                    && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                            .matchesAdapterIds(villager, entry.mobcompatAdapters())) {
                return false;
            }
            if (!entry.mobcompatSurrenderStates().isEmpty()) {
                if (!dev.otectus.mcaconversations.McaConversationsConfig.mobCompatSurrenderDialogueEnabled()) {
                    return false;
                }
                java.util.UUID playerId = player == null ? null : player.getUUID();
                if (!dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                        .matchesSurrenderState(villager, entry.mobcompatSurrenderStates(), playerId)) {
                    return false;
                }
            }
        }
        // The perspective the topic is written from (1.8.0): a belt beside MCA's kids/parent constraint,
        // read from the same family tree, so no entry path can offer a child's lines to a parent.
        return allowsFamily(entry, () -> Relationships.rolesOf(villager, player),
                requirement -> requirement.test(villager));
    }

    /** Sub-feature gate for Heartstead topic packs based on topic id prefix. */
    public static boolean allowsHeartsteadSubFeature(String topicId) {
        return allowsHeartsteadSubFeature(topicId, null);
    }

    /** Sub-feature gate for Heartstead topic packs based on explicit {@code sub_gate} or topic id prefix. */
    public static boolean allowsHeartsteadSubFeature(String topicId, @javax.annotation.Nullable String subGate) {
        if (!dev.otectus.mcaconversations.compat.Heartstead.active()) {
            return false;
        }
        if (subGate != null && !subGate.isBlank()) {
            return switch (subGate) {
                case "heartstead:needs" -> dev.otectus.mcaconversations.McaConversationsConfig.heartsteadNeedsSync();
                case "heartstead:daily_life", "heartstead:schedule" ->
                        dev.otectus.mcaconversations.McaConversationsConfig.heartsteadScheduleAwareness();
                case "heartstead:relationships" ->
                        dev.otectus.mcaconversations.McaConversationsConfig.heartsteadRelationshipSync();
                case "heartstead:restaurants", "heartstead:businesses" ->
                        dev.otectus.mcaconversations.McaConversationsConfig.heartsteadBusinessesEnabled();
                case "heartstead:pets", "heartstead:pets_zoo" ->
                        dev.otectus.mcaconversations.McaConversationsConfig.heartsteadPetsZooEnabled();
                case "heartstead:settlement", "heartstead:settlements" ->
                        dev.otectus.mcaconversations.McaConversationsConfig.heartsteadSettlementsEnabled();
                case "heartstead:favors", "heartstead:quests" ->
                        dev.otectus.mcaconversations.McaConversationsConfig.heartsteadQuestsEnabled();
                case "heartstead:rpg" -> dev.otectus.mcaconversations.McaConversationsConfig.heartsteadRpgEnabled();
                default -> true;
            };
        }
        if (topicId == null) {
            return true;
        }
        if (topicId.startsWith("heartstead_needs")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadNeedsSync();
        }
        if (topicId.startsWith("heartstead_daily_life")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadScheduleAwareness();
        }
        if (topicId.startsWith("heartstead_relationships")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadRelationshipSync();
        }
        if (topicId.startsWith("heartstead_restaurants")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadBusinessesEnabled();
        }
        if (topicId.startsWith("heartstead_pets")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadPetsZooEnabled();
        }
        if (topicId.startsWith("heartstead_settlement")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadSettlementsEnabled();
        }
        if (topicId.startsWith("heartstead_favors")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadQuestsEnabled();
        }
        if (topicId.startsWith("heartstead_rpg")) {
            return dev.otectus.mcaconversations.McaConversationsConfig.heartsteadRpgEnabled();
        }
        return true;
    }

    private static boolean allowsSocialExpansionTopic(
            String topicId,
            @javax.annotation.Nullable String subGate,
            net.minecraft.world.entity.Entity villager,
            @javax.annotation.Nullable ServerPlayer player) {
        if (player == null || !dev.otectus.mcaconversations.compat.SocialExpansion.active()) {
            return false;
        }
        var snap = dev.otectus.mcaconversations.compat.SocialExpansion.snapshot(player, villager);
        if (!snap.hasContact() || snap.deceased()) {
            return false;
        }
        boolean repairGate = "social_expansion:repair".equals(subGate)
                || (subGate == null && topicId != null && topicId.startsWith("social_expansion_repair"));
        if (repairGate) {
            return dev.otectus.mcaconversations.McaConversationsConfig.socialExpansionConflictIntegration()
                    && (snap.tension() > 0 || dev.otectus.mcaconversations.social.socialexpansion
                    .SocialExpansionEventIngest.evaluateCondition("reconciled_checkin_ready", villager, player));
        }
        return dev.otectus.mcaconversations.McaConversationsConfig.socialExpansionDialogueContinuity()
                && (dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest
                        .evaluateCondition("has_completed_exchange", villager, player)
                || !snap.discoveredFavoriteCategory().isBlank()
                || snap.hasReunionMoment());
    }

    private static boolean allowsVampirismTopic(
            String topicId,
            @javax.annotation.Nullable String subGate,
            net.minecraft.world.entity.Entity villager,
            @javax.annotation.Nullable net.minecraft.world.entity.player.Player player) {
        if (!dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.topicsEnabled()) {
            return false;
        }
        var snap = dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.snapshot(villager, player);
        if (!snap.loaded()) {
            return false;
        }
        if ("vampirism:vampire".equals(subGate)) {
            return snap.speakerIsVampire();
        }
        if ("vampirism:hunter".equals(subGate)) {
            return snap.speakerIsHunter();
        }
        if ("vampirism:non_vampire".equals(subGate)) {
            return !snap.speakerIsVampire();
        }
        if ("vampirism_night_routine".equals(topicId)) {
            return snap.speakerIsVampire();
        }
        if ("vampirism_hunter_watch".equals(topicId)) {
            return snap.speakerIsHunter();
        }
        if ("vampirism_village_shadow".equals(topicId)) {
            return !snap.speakerIsVampire();
        }
        return true;
    }

    private static boolean allowsWerewolvesTopic(
            String topicId,
            net.minecraft.world.entity.Entity villager,
            @javax.annotation.Nullable net.minecraft.world.entity.player.Player player) {
        if (!dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.topicsEnabled()) {
            return false;
        }
        var snap = dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.snapshot(villager, player);
        return snap.loaded() && snap.speakerIsWerewolf() && snap.speakerHumanLike() && snap.speakerCanTalk();
    }

    /**
     * Pure: the topic's {@code player_role} and {@code family} requirements against the pair. The
     * roles are read only when the topic states a role, so an ungated topic costs no family-tree read.
     */
    static boolean allowsFamily(TopicEntry entry, java.util.function.Supplier<RelationshipRoles> roles,
                                Predicate<FamilyRequirement> familyEvaluator) {
        if (entry.playerRole().isPresent() && !entry.playerRole().get().holds(roles.get())) {
            return false;
        }
        return entry.family().map(familyEvaluator::test).orElse(true);
    }

    /** Whether a packet/question pair names a catalog starter and therefore needs owned validation. */
    public static boolean isCatalogStarter(String question, String answer) {
        return question != null && answer != null
                && ConversationCatalogLoader.active().byStarter(question, answer).isPresent();
    }

    /** Pure seam for parser and bypass regression tests without a running Minecraft server. */
    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, () -> false);
    }

    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, civicContactEvaluator, () -> false);
    }

    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator,
                          java.util.function.BooleanSupplier townsteadEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, civicContactEvaluator, townsteadEvaluator,
                entry -> false);
    }

    /** As above, with the pair's "already discussed to the end" answer supplied by the test. */
    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator,
                          java.util.function.BooleanSupplier townsteadEvaluator,
                          Predicate<TopicEntry> exhaustedEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, civicContactEvaluator, townsteadEvaluator,
                exhaustedEvaluator, () -> RelationshipRoles.NONE, requirement -> false);
    }

    /** As above, with the pair's family roles and the speaker's family supplied by the test. */
    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator,
                          java.util.function.BooleanSupplier townsteadEvaluator,
                          Predicate<TopicEntry> exhaustedEvaluator,
                          java.util.function.Supplier<RelationshipRoles> roles,
                          Predicate<FamilyRequirement> familyEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, civicContactEvaluator,
                () -> false, townsteadEvaluator, exhaustedEvaluator, roles, familyEvaluator);
    }

    /** Full pure seam including realm-contact, MobCompat species, and surrender-state gate evaluation. */
    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator,
                          java.util.function.BooleanSupplier realmContactEvaluator,
                          java.util.function.BooleanSupplier townsteadEvaluator,
                          Predicate<TopicEntry> exhaustedEvaluator,
                          java.util.function.Supplier<RelationshipRoles> roles,
                          Predicate<FamilyRequirement> familyEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, civicContactEvaluator,
                realmContactEvaluator, townsteadEvaluator, exhaustedEvaluator, roles, familyEvaluator,
                required -> false, required -> false);
    }

    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator,
                          java.util.function.BooleanSupplier realmContactEvaluator,
                          java.util.function.BooleanSupplier townsteadEvaluator,
                          Predicate<TopicEntry> exhaustedEvaluator,
                          java.util.function.Supplier<RelationshipRoles> roles,
                          Predicate<FamilyRequirement> familyEvaluator,
                          Predicate<java.util.Set<String>> mobcompatSpeciesEvaluator) {
        return allows(catalog, question, answer, age, kingdomEvaluator, civicContactEvaluator,
                realmContactEvaluator, townsteadEvaluator, exhaustedEvaluator, roles, familyEvaluator,
                mobcompatSpeciesEvaluator, required -> false);
    }

    static boolean allows(ConversationCatalog catalog, String question, String answer, AgeGroup age,
                          Predicate<KingdomGateSpec> kingdomEvaluator,
                          java.util.function.BooleanSupplier civicContactEvaluator,
                          java.util.function.BooleanSupplier realmContactEvaluator,
                          java.util.function.BooleanSupplier townsteadEvaluator,
                          Predicate<TopicEntry> exhaustedEvaluator,
                          java.util.function.Supplier<RelationshipRoles> roles,
                          Predicate<FamilyRequirement> familyEvaluator,
                          Predicate<java.util.Set<String>> mobcompatSpeciesEvaluator,
                          Predicate<java.util.Set<String>> mobcompatSurrenderEvaluator) {
        if (catalog == null || question == null || answer == null) return true;
        return catalog.byStarter(question, answer)
                .map(entry -> entry.allowsAge(age)
                        && (!entry.townstead() || townsteadEvaluator.getAsBoolean())
                        && !entry.heartstead()
                        && !entry.vampirism()
                        && !entry.werewolves()
                        && !entry.romanticExpansion()
                        && !entry.socialExpansion()
                        && (entry.mobcompatSpecies().isEmpty()
                                || mobcompatSpeciesEvaluator.test(entry.mobcompatSpecies()))
                        && (entry.mobcompatSurrenderStates().isEmpty()
                                || mobcompatSurrenderEvaluator.test(entry.mobcompatSurrenderStates()))
                        && entry.kingdomGate().map(kingdomEvaluator::test).orElse(true)
                        && (!entry.civicContact() || civicContactEvaluator.getAsBoolean())
                        && (!entry.realmContact() || realmContactEvaluator.getAsBoolean())
                        && !entry.kingdomAudience()
                        && allowsFamily(entry, roles, familyEvaluator)
                        && !TopicExhaustion.hidden(entry, true, exhaustedEvaluator.test(entry)))
                .orElse(true);
    }
}
