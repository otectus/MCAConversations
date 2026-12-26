package dev.otectus.mcaconversations.template;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.CapitalCourtView;
import dev.otectus.mcaconversations.compat.CapitalRelationView;
import dev.otectus.mcaconversations.compat.CapitalStandingView;
import dev.otectus.mcaconversations.compat.CapitalsBridge;
import dev.otectus.mcaconversations.compat.CapitalsCompat;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.CivicBridge;
import dev.otectus.mcaconversations.context.CapitalContextSource;
import dev.otectus.mcaconversations.gift.ConversationsAttachments;
import dev.otectus.mcaconversations.season.SeasonContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Resolves template variables server-side. When the templates feature is disabled every variable
 * stays unresolved and {@link TemplateEngine} substitutes the per-variable fallback text — a
 * content bug can degrade the line but never break it.
 */
public final class TemplateContextFactory {

    private TemplateContextFactory() {
    }

    public static TemplateContext build(List<TemplateVariable> vars, Entity villager, ServerPlayer player) {
        TemplateContext context = new TemplateContext();
        if (!McaConversationsConfig.COMMON.enableTemplates.get()) {
            return context;
        }
        for (TemplateVariable var : vars) {
            switch (var) {
                // Names reach the player through Townstead's Persona mask: a told-only family name
                // stays untold here exactly as it does on Townstead's own screens (identity otherwise).
                case VILLAGER_NAME -> McaCompat.getVillagerName(villager)
                        .ifPresent(name -> context.with(var, Component.literal(
                                dev.otectus.mcaconversations.compat.Townstead.nameFor(player, name))));
                case SPOUSE_NAME -> McaCompat.getSpouseName(villager)
                        .ifPresent(name -> context.with(var, Component.literal(
                                dev.otectus.mcaconversations.compat.Townstead.nameFor(player, name))));
                case VILLAGE_NAME -> McaCompat.getHomeVillageName(villager)
                        .ifPresent(name -> context.with(var, Component.literal(name)));
                case LAST_GIFT_ITEM -> ConversationsAttachments.giftMemory(player)
                        .lastGiftTo(villager.getUUID())
                        .ifPresent(gift -> {
                            ResourceLocation id = ResourceLocation.tryParse(gift.itemId());
                            // getOptional, not getValue: an item id from a mod that has since been
                            // removed must leave the variable unresolved so the template falls back
                            // to its existing text, never resolve to AIR.
                            if (id == null) {
                                return;
                            }
                            BuiltInRegistries.ITEM.getOptional(id).ifPresent(item ->
                                    context.with(var, Component.translatable(item.getDescriptionId())));
                        });
                case TIME_OF_DAY -> context.with(var,
                        Component.translatable(timeOfDayKey(Math.floorMod(player.serverLevel().getDayTime(), 24000L))));
                case PROFESSION_NAME -> {
                    String profId = McaCompat.getProfessionId(villager).orElse("");
                    if (profId.isEmpty() || "minecraft:none".equals(profId)) {
                        var mobCompat = dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver.profileOf(villager);
                        if (mobCompat.isPresent()) {
                            context.with(var, Component.translatable(mobCompat.get().subRole().roleTitleKey()));
                            break;
                        }
                    }
                    McaCompat.getProfessionText(villager).ifPresent(text -> context.with(var, text));
                }
                case WEATHER -> context.with(var, Component.translatable("mcaconversations.weather."
                        + WorldContext.weatherBucket(McaCompat.isRaining(villager), McaCompat.isThundering(villager))));
                case SEASON -> context.with(var,
                        Component.translatable("mcaconversations.season." + SeasonContext.seasonBucket(villager)));
                case HOLIDAY -> context.with(var,
                        Component.translatable("mcaconversations.holiday." + SeasonContext.holidayBucket(villager)));
                // MCA: Reputation variables (spec 30.7). Each is left unset when the mod is absent or
                // nothing resolves, so TemplateEngine substitutes the variable's neutral fallback and
                // the line still reads as a sentence.
                case REPUTATION_TIER -> {
                    String tier = dev.otectus.mcaconversations.compat.ReputationBridge
                            .tierId(player, villager);
                    if (!tier.isEmpty()) {
                        context.with(var, Component.translatableWithFallback(
                                "mcareputation.tier." + tier, humanize(tier)));
                    }
                }
                case REPUTATION_SCORE -> {
                    if (dev.otectus.mcaconversations.compat.ReputationBridge.isAvailable()) {
                        context.with(var, Component.literal(Integer.toString(
                                dev.otectus.mcaconversations.compat.ReputationBridge.score(player, villager))));
                    }
                }
                case REPUTATION_VILLAGE -> McaCompat.getHomeVillageName(villager)
                        .ifPresent(name -> context.with(var, Component.literal(name)));
                case REPUTATION_RECENT_DEED -> {
                    var queries = dev.otectus.mcaconversations.compat.ReputationBridge.queries();
                    if (queries != null && dev.otectus.mcaconversations.compat.ReputationBridge.isAvailable()) {
                        try {
                            queries.recentKnownDeed(player, villager)
                                    .ifPresent(deed -> context.with(var, deed));
                        } catch (Throwable t) {
                            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                                    "reputation_recent_deed failed; using the fallback", t);
                        }
                    }
                }
                case REPUTATION_TITLE -> {
                    // Titles are shown by the standing screen and the Journal; a dialogue line wanting
                    // one asks for the tier's name, which is the badge a villager would actually use.
                    String tier = dev.otectus.mcaconversations.compat.ReputationBridge
                            .tierId(player, villager);
                    if (!tier.isEmpty()) {
                        context.with(var, Component.translatableWithFallback(
                                "mcareputation.tier." + tier, humanize(tier)));
                    }
                }
                // MCA: Capitals variables. Resolved together because they all need the same court,
                // and every one of them is left unset when Capitals is absent, the villager belongs
                // to no capital, or the office being named is vacant.
                case CAPITAL_NAME, SOVEREIGN_NAME, SOVEREIGN_TITLE, HEIR_NAME, HOUSE_NAME,
                        HOUSE_WORDS, VILLAGER_TITLE, RIVAL_CAPITAL_NAME, ALLY_CAPITAL_NAME ->
                        capitalVariable(context, var, villager, player);
                case CIVIC_ORGANIZATION -> CivicBridge.speakerContext(player, villager)
                        .ifPresent(contact -> context.with(var, Component.translatable(contact.nameKey())));
                case TOWNSTEAD_ROOT, TOWNSTEAD_SPECIES, TOWNSTEAD_ANCESTRY, TOWNSTEAD_LINEAGE, TOWNSTEAD_LIFE_STAGE, TOWNSTEAD_APPARENT_AGE, TOWNSTEAD_AGE_DESCRIPTION, TOWNSTEAD_PERSONALITY, TOWNSTEAD_PROFESSION_TIER, TOWNSTEAD_PROFESSION_XP, TOWNSTEAD_NEED_STATE, TOWNSTEAD_SCHEDULE_ACTIVITY, TOWNSTEAD_SCHEDULE_TEMPLATE, TOWNSTEAD_CALENDAR_DATE, TOWNSTEAD_CALENDAR_MONTH, TOWNSTEAD_CALENDAR_WEEKDAY, TOWNSTEAD_SEASON, TOWNSTEAD_BUILDING, TOWNSTEAD_SPIRIT_READOUT, TOWNSTEAD_SPIRIT_TIER, TOWNSTEAD_PRIMARY_SPIRIT, TOWNSTEAD_SECONDARY_SPIRIT, TOWNSTEAD_HERITAGE_SUMMARY, TOWNSTEAD_WORK_PRODUCT, TOWNSTEAD_VENUE -> townsteadVariable(context, var, villager);
                case MOBCOMPAT_SPECIES_NAME -> dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                        .profileOf(villager)
                        .ifPresent(p -> context.with(var, Component.translatable(p.species().speciesNameKey())));
                case MOBCOMPAT_ROLE_TITLE -> dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                        .profileOf(villager)
                        .ifPresent(p -> context.with(var, Component.translatable(p.subRole().roleTitleKey())));
                case MOBCOMPAT_HOMELAND -> dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                        .profileOf(villager)
                        .ifPresent(p -> context.with(var, Component.translatable(p.species().homelandKey())));
                case MOBCOMPAT_REDEMPTION_ITEM -> dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                        .redemptionItemDisplayName()
                        .ifPresent(item -> context.with(var, item));
                case MOBCOMPAT_FORMER_ROLE -> dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                        .profileOf(villager)
                        .ifPresent(p -> {
                            String adapter = p.formerAdapter().isBlank() ? p.adapter() : p.formerAdapter();
                            String actorType = p.formerActorType().isBlank() ? p.actorType() : p.formerActorType();
                            dev.otectus.mcaconversations.compat.mobcompat.MobCompatClassifier
                                    .classify(adapter, actorType, "", "hostile", "released", true, false, false)
                                    .ifPresentOrElse(
                                            former -> context.with(var, Component.translatable(former.subRole().roleTitleKey())),
                                            () -> context.with(var, Component.translatable(p.subRole().roleTitleKey())));
                        });
                case HEARTSTEAD_MOOD, HEARTSTEAD_MOODLET, HEARTSTEAD_LOWEST_NEED, HEARTSTEAD_ACTIVITY,
                        HEARTSTEAD_FAVORITE_FOOD, HEARTSTEAD_HOBBY, HEARTSTEAD_TOP_SKILL,
                        HEARTSTEAD_FRIEND, HEARTSTEAD_RIVAL, HEARTSTEAD_VENUE, HEARTSTEAD_PET,
                        HEARTSTEAD_VILLAGE_RANK, HEARTSTEAD_QUEST_TITLE, HEARTSTEAD_RPG_CLASS,
                        HEARTSTEAD_RPG_LEVEL -> heartsteadVariable(context, var, villager, player);
                case ROMANTIC_PARTNER_NAME, ROMANTIC_GESTURE_KIND ->
                        romanticVariable(context, var, villager, player);
                case SOCIAL_EXP_CHANNEL, SOCIAL_EXP_DISCOVERED_FAVORITE ->
                        socialExpansionVariable(context, var, villager, player);
                case ECO_RUNIC_DEITY, ECO_RUNIC_RACE, ECO_CRAFT_RECOGNITION, ECO_SKILL_VERBS,
                        ECO_MARKET_CAUSE, ECO_WARFARE_STATUS, ECO_COUNCIL_DEBATE ->
                        ecosystemVariable(context, var, villager, player);
            }
        }
        return context;
    }

    /**
     * One capital variable, resolved through {@link CapitalsBridge}.
     *
     * <p>Wrapped in a catch because this runs while a line is being built: a variable that cannot be
     * resolved must degrade to its fallback text, never take the line with it.
     */
    private static void capitalVariable(TemplateContext context, TemplateVariable var,
                                        Entity villager, ServerPlayer player) {
        if (villager == null || !CapitalsCompat.isActive()
                || !(villager.level() instanceof ServerLevel level)) {
            return;
        }
        try {
            CapitalsBridge bridge = CapitalsBridge.Holder.get();
            Optional<CapitalCourtView> resolved = CapitalContextSource.courtOf(bridge, level, villager);
            if (resolved.isEmpty()) {
                return;
            }
            CapitalCourtView court = resolved.get();
            switch (var) {
                case CAPITAL_NAME -> literal(context, var, court.name());
                case SOVEREIGN_NAME -> court.sovereign()
                        .ifPresent(id -> maskedLiteral(context, var, player, bridge.displayName(level, court, id)));
                case SOVEREIGN_TITLE -> {
                    // By the sovereign's gender, not the speaker's — a queen is a queen to everyone.
                    if (court.sovereign().isPresent() || court.playerSovereign()) {
                        context.with(var, Component.translatable("mcaconversations.capital.title."
                                + (court.sovereignFemale() ? "queen" : "king")));
                    }
                }
                case HEIR_NAME -> court.heir()
                        .ifPresent(id -> maskedLiteral(context, var, player, bridge.displayName(level, court, id)));
                case HOUSE_NAME -> literal(context, var,
                        standing(bridge, level, court, villager).houseName());
                case HOUSE_WORDS -> literal(context, var,
                        standing(bridge, level, court, villager).houseWords());
                case VILLAGER_TITLE -> {
                    String titleId = standing(bridge, level, court, villager).titleId();
                    if (!titleId.isBlank() && !"none".equals(titleId)) {
                        context.with(var, Component.translatableWithFallback(
                                "mcaconversations.capital.title." + titleId, humanize(titleId)));
                    }
                }
                case RIVAL_CAPITAL_NAME -> firstRelation(bridge, level, court,
                        CapitalRelationView::atWar).ifPresent(name -> literal(context, var, name));
                case ALLY_CAPITAL_NAME -> firstRelation(bridge, level, court,
                        CapitalRelationView::allied).ifPresent(name -> literal(context, var, name));
                default -> {
                    // Unreachable: the caller only routes the nine capital variables here.
                }
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "capital template variable {} failed; using the fallback", var.jsonName(), t);
        }
    }

    private static CapitalStandingView standing(CapitalsBridge bridge, ServerLevel level,
                                                CapitalCourtView court, Entity villager) {
        return bridge.standingOf(level, court, villager.getUUID(), villager);
    }

    /** The first capital this one stands in the given relation to, by name. */
    private static Optional<String> firstRelation(CapitalsBridge bridge, ServerLevel level,
                                                  CapitalCourtView court,
                                                  Predicate<CapitalRelationView> matches) {
        return bridge.relationsOf(level, court).stream()
                .filter(matches)
                .map(CapitalRelationView::otherName)
                .filter(name -> !name.isBlank())
                .findFirst();
    }

    /** Sets a literal value, or leaves the variable unset so its fallback text is used. */
    /**
     * One Townstead variable (Townstead spec §11.1). Townstead's own translation keys are used where
     * it ships them — spirit names and tiers, profession levels, seasons, building types — and this
     * mod's neutral wording where it does not; Townstead's month and weekday names are per-calendar
     * server data it does not expose, so those render as numbers in this mod's own words. Numbers
     * appear only in the variables whose whole point is a number. Left unset on any failure, so the
     * variable's fallback is used.
     */
    private static void townsteadVariable(TemplateContext context, TemplateVariable var, Entity villager) {
        if (villager == null || !dev.otectus.mcaconversations.compat.Townstead.contentEnabled()) {
            return;
        }
        try {
            var s = dev.otectus.mcaconversations.compat.Townstead.snapshot(villager);
            var v = s.villager();
            switch (var) {
                case TOWNSTEAD_ROOT -> literal(context, var, s.origin().displayName());
                case TOWNSTEAD_SPECIES -> literal(context, var, humanize(s.origin().effectiveSpecies()));
                case TOWNSTEAD_ANCESTRY -> literal(context, var, humanize(s.origin().ancestry()));
                case TOWNSTEAD_LINEAGE -> literal(context, var, humanize(s.origin().lineage()));
                case TOWNSTEAD_LIFE_STAGE -> {
                    String stage = v.life().lifeStage();
                    if (!stage.isBlank()) {
                        String label = s.origin().lifeStages().stream()
                                .filter(ls -> ls.id().equalsIgnoreCase(stage))
                                .map(dev.otectus.mcaconversations.compat.TownsteadLifeStageView::label)
                                .filter(l -> l != null && !l.isBlank())
                                .findFirst().orElse("");
                        context.with(var, label.isEmpty() ? Component.literal(humanize(stage))
                                : Component.translatableWithFallback(label, humanize(stage)));
                    }
                }
                case TOWNSTEAD_APPARENT_AGE -> {
                    if (v.life().apparentAgeYears() > 0) {
                        literal(context, var, Integer.toString(v.life().apparentAgeYears()));
                    }
                }
                case TOWNSTEAD_AGE_DESCRIPTION -> {
                    if (!v.isEmpty()) {
                        context.with(var, Component.translatable(
                                "mcaconversations.townstead.age." + v.life().ageDescription()));
                    }
                }
                case TOWNSTEAD_PERSONALITY -> {
                    var p = v.personality();
                    if (p.displayName() != null) {
                        context.with(var, p.displayName());
                    } else if (!p.baseId().isBlank()) {
                        literal(context, var, humanize(p.baseId()));
                    }
                }
                case TOWNSTEAD_PROFESSION_TIER -> {
                    // Townstead's own rank name for the tier, whatever the track's length: an authored
                    // name, the shared Novice-to-Master keys through five, then "Master II" and on.
                    // A trade with no progression track has no rank to name.
                    var career = s.career();
                    int level = career.known() ? career.tier() : v.profession().level();
                    boolean ranked = career.known() ? career.progressive() && level >= 1
                            : v.profession().employed() && level >= 1;
                    if (ranked) {
                        String named = career.known() ? career.levelName() : "";
                        if (!named.isBlank()) {
                            context.with(var, named.matches("[a-z0-9_.:-]+") && named.contains(".")
                                    ? Component.translatableWithFallback(named, humanize(named)) : Component.literal(named));
                        } else if (level <= 5) {
                            context.with(var, Component.translatableWithFallback(
                                    "townstead.profession.level." + level, professionTierFallback(level)));
                        } else {
                            context.with(var, Component.translatableWithFallback(
                                            "townstead.profession.level.5", "Master").copy()
                                    .append(" " + roman(level - 4)));
                        }
                    }
                }
                case TOWNSTEAD_PROFESSION_XP -> {
                    if (v.profession().employed()) {
                        literal(context, var, Integer.toString(v.profession().xp()));
                    }
                }
                case TOWNSTEAD_NEED_STATE -> {
                    if (!v.isEmpty()) {
                        String need = v.needs().primaryNeed();
                        if (need != null && !need.isBlank() && !"unknown".equals(need)) {
                            context.with(var, Component.translatableWithFallback(
                                    "mcaconversations.townstead.need." + need, humanize(need)));
                        }
                    }
                }
                case TOWNSTEAD_SCHEDULE_ACTIVITY -> {
                    String activity = v.schedule().currentActivity();
                    if (!v.isEmpty() && java.util.Set.of("work", "meet", "rest", "idle").contains(activity)) {
                        context.with(var, Component.translatable("mcaconversations.townstead.activity." + activity));
                    }
                }
                case TOWNSTEAD_SCHEDULE_TEMPLATE -> literal(context, var, humanize(v.schedule().currentTemplateId()));
                case TOWNSTEAD_CALENDAR_DATE -> {
                    var c = s.calendar();
                    if (!c.isEmpty()) {
                        context.with(var, Component.translatable("mcaconversations.townstead.date",
                                c.day(), c.month(), c.year()));
                    }
                }
                case TOWNSTEAD_CALENDAR_MONTH -> {
                    if (!s.calendar().isEmpty()) {
                        context.with(var, Component.translatable("mcaconversations.townstead.month",
                                s.calendar().month()));
                    }
                }
                case TOWNSTEAD_CALENDAR_WEEKDAY -> {
                    if (!s.calendar().isEmpty()) {
                        context.with(var, Component.translatable("mcaconversations.townstead.weekday",
                                s.calendar().dayOfWeek() + 1));
                    }
                }
                case TOWNSTEAD_SEASON -> {
                    String season = s.calendar().season();
                    if (season != null && !season.isBlank()) {
                        context.with(var, Component.translatableWithFallback(
                                "townstead.calendar.season." + season, humanize(season)));
                    }
                }
                case TOWNSTEAD_BUILDING -> {
                    var b = s.building();
                    if (b.present() && !b.type().isBlank()) {
                        context.with(var, Component.translatableWithFallback(
                                "buildingType." + b.type(), humanize(b.family())));
                    }
                }
                case TOWNSTEAD_SPIRIT_READOUT -> s.spirit().readoutOpt().ifPresent(r -> context.with(var, r));
                case TOWNSTEAD_SPIRIT_TIER -> {
                    var sp = s.spirit();
                    if (!sp.isEmpty() && sp.tier() > 0 && !sp.primaryId().isBlank()) {
                        context.with(var, Component.translatableWithFallback(
                                "townstead.spirit.tier." + sp.primaryId().substring(sp.primaryId().lastIndexOf(':') + 1)
                                        + "." + sp.tier(),
                                humanize(sp.primaryId())));
                    }
                }
                case TOWNSTEAD_PRIMARY_SPIRIT -> spiritName(context, var, s.spirit().primaryId());
                case TOWNSTEAD_SECONDARY_SPIRIT -> spiritName(context, var, s.spirit().secondaryId());
                case TOWNSTEAD_WORK_PRODUCT -> {
                    // The item's own name when the output is an item, else Townstead's product name.
                    // Never a quantity: the API reports no completed count.
                    s.work().currentOrder().ifPresent(order -> {
                        net.minecraft.resources.ResourceLocation id =
                                net.minecraft.resources.ResourceLocation.tryParse(order.output());
                        net.minecraft.world.item.Item item = id == null ? null
                                : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
                        if (item != null && item != net.minecraft.world.item.Items.AIR) {
                            context.with(var, item.getDescription());
                        } else if (!order.productName().isBlank()) {
                            literal(context, var, order.productName());
                        }
                    });
                }
                case TOWNSTEAD_VENUE -> {
                    var hangout = s.hangout();
                    if (hangout.visiting() && !hangout.venuePath().isBlank()) {
                        literal(context, var, humanize(hangout.venuePath()));
                    }
                }
                case TOWNSTEAD_HERITAGE_SUMMARY -> {
                    if (!v.isEmpty()) {
                        // Only a dominant heritage is named, never a fraction (spec §11.1).
                        context.with(var, v.dominantHeritage()
                                .<Component>map(id -> Component.literal(humanize(id)))
                                .orElse(Component.translatable("mcaconversations.townstead.heritage.mixed")));
                    }
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "Townstead template variable {} failed; using its fallback", var, t);
        }
    }

    private static void heartsteadVariable(TemplateContext context, TemplateVariable var,
                                           Entity villager, ServerPlayer player) {
        if (villager == null || !dev.otectus.mcaconversations.compat.Heartstead.active()) {
            return;
        }
        try {
            var s = dev.otectus.mcaconversations.compat.Heartstead.snapshot(villager, player);
            if (!s.known()) {
                return;
            }
            switch (var) {
                case HEARTSTEAD_MOOD -> {
                    if (!s.needs().emotion().isBlank() && !"neutral".equals(s.needs().emotion())) {
                        String mood = s.needs().emotion();
                        context.with(var, Component.translatableWithFallback(
                                "mcaconversations.heartstead.mood." + mood, humanize(mood)));
                    }
                }
                case HEARTSTEAD_MOODLET -> {
                    if (!s.needs().moodlets().isEmpty()) {
                        literal(context, var, s.needs().moodlets().get(0).text());
                    }
                }
                case HEARTSTEAD_LOWEST_NEED -> {
                    if (!"none".equals(s.needs().lowestNeed())) {
                        String need = s.needs().lowestNeed();
                        context.with(var, Component.translatableWithFallback(
                                "mcaconversations.heartstead.need." + need, humanize(need)));
                    }
                }
                case HEARTSTEAD_ACTIVITY -> {
                    String act = s.schedule().activeActivity().isBlank()
                            ? humanize(s.schedule().activeActivityKey())
                            : s.schedule().activeActivity();
                    literal(context, var, act);
                }
                case HEARTSTEAD_FAVORITE_FOOD -> literal(context, var, humanize(s.identity().favTaste1()));
                case HEARTSTEAD_HOBBY -> literal(context, var, humanize(s.identity().favTaste2()));
                case HEARTSTEAD_TOP_SKILL -> literal(context, var, humanize(s.identity().topSkillId()));
                case HEARTSTEAD_FRIEND -> maskedLiteral(context, var, player, s.social().bestFriendName());
                case HEARTSTEAD_RIVAL -> maskedLiteral(context, var, player, s.social().rivalName());
                case HEARTSTEAD_VENUE -> {
                    String venue = !s.business().chefVenueName().isBlank()
                            ? s.business().chefVenueName() : s.business().nearestVenueName();
                    literal(context, var, venue);
                }
                case HEARTSTEAD_PET -> literal(context, var, s.petZoo().petName());
                case HEARTSTEAD_VILLAGE_RANK -> {
                    String rank = !s.settlement().nationTierTitle().isBlank()
                            ? s.settlement().nationTierTitle() : humanize(s.settlement().nationTierId());
                    literal(context, var, rank);
                }
                case HEARTSTEAD_QUEST_TITLE -> literal(context, var, s.quest().title());
                case HEARTSTEAD_RPG_CLASS -> {
                    String rpgClass = s.rpg().rpgClass();
                    if (rpgClass != null && !rpgClass.isBlank()) {
                        context.with(var, Component.translatableWithFallback(
                                "mcaconversations.heartstead.class." + rpgClass, humanize(rpgClass)));
                    }
                }
                case HEARTSTEAD_RPG_LEVEL -> {
                    if (s.rpg().isCombatant() && s.rpg().level() > 0) {
                        literal(context, var, Integer.toString(s.rpg().level()));
                    }
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "Heartstead template variable {} failed; using its fallback", var, t);
        }
    }

    private static void romanticVariable(TemplateContext context, TemplateVariable var,
                                         Entity villager, ServerPlayer player) {
        if (player == null || !dev.otectus.mcaconversations.compat.RomanticExpansion.active()) {
            return;
        }
        try {
            if (var == TemplateVariable.ROMANTIC_PARTNER_NAME
                    && dev.otectus.mcaconversations.social.romantic.RomanticExpansionReconciler
                    .hasConfirmedPartnerForDisplay(player, villager)) {
                dev.otectus.mcaconversations.compat.RomanticExpansion.snapshot(player)
                        .partnerName().ifPresent(name -> maskedLiteral(context, var, player, name));
            } else if (var == TemplateVariable.ROMANTIC_GESTURE_KIND && player.getServer() != null) {
                dev.otectus.mcaconversations.social.romantic.RomanticExpansionBridgeSavedData.get(player.getServer())
                        .peekPlayer(player.getUUID())
                        .map(ps -> ps.lastGestureKind)
                        .filter(s -> s != null && !s.isBlank())
                        .ifPresent(kind -> context.with(var, Component.translatableWithFallback(
                                "mcaconversations.romantic.gesture." + kind, humanize(kind))));
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "Romantic Expansion template variable {} failed; using its fallback", var, t);
        }
    }

    private static void socialExpansionVariable(TemplateContext context, TemplateVariable var,
                                                Entity villager, ServerPlayer player) {
        if (villager == null || player == null || !dev.otectus.mcaconversations.compat.SocialExpansion.active()) {
            return;
        }
        try {
            var s = dev.otectus.mcaconversations.compat.SocialExpansion.snapshot(player, villager);
            if (!s.hasContact() || s.deceased()) {
                return;
            }
            if (var == TemplateVariable.SOCIAL_EXP_CHANNEL) {
                String ch = s.lastCompletedChannel().isBlank() ? s.channelName() : s.lastCompletedChannel();
                if (!ch.isBlank()) {
                    context.with(var, Component.translatableWithFallback(
                            "mcaconversations.social_exp.channel." + ch, humanize(ch)));
                }
            } else if (var == TemplateVariable.SOCIAL_EXP_DISCOVERED_FAVORITE
                    && !s.discoveredFavoriteCategory().isBlank()) {
                context.with(var, Component.translatableWithFallback(
                        "mcaconversations.social_exp.gift_category."
                                + s.discoveredFavoriteCategory().toLowerCase(java.util.Locale.ROOT),
                        humanize(s.discoveredFavoriteCategory())));
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "Social Expansion template variable {} failed; using its fallback", var, t);
        }
    }

    /** Townstead's own numeral for ranks past five ("Master II"). */
    static String roman(int value) {
        int[] values = {10, 9, 5, 4, 1};
        String[] numerals = {"X", "IX", "V", "IV", "I"};
        StringBuilder out = new StringBuilder();
        int rest = Math.max(1, Math.min(39, value));
        for (int i = 0; i < values.length; i++) {
            while (rest >= values[i]) {
                out.append(numerals[i]);
                rest -= values[i];
            }
        }
        return out.toString();
    }

    private static String professionTierFallback(int level) {
        return switch (level) {
            case 1 -> "Novice";
            case 2 -> "Apprentice";
            case 3 -> "Journeyman";
            case 4 -> "Expert";
            default -> "Master";
        };
    }

    private static void spiritName(TemplateContext context, TemplateVariable var, String id) {
        if (id != null && !id.isBlank()) {
            context.with(var, Component.translatableWithFallback(spiritKey(id), humanize(id)));
        }
    }

    /** Townstead names a spirit by its bare path: {@code townstead.spirit.industrious}. */
    public static String spiritKey(String id) {
        return "townstead.spirit." + id.substring(id.lastIndexOf(':') + 1);
    }

    /** {@code mypack:reserved_scholar} → {@code reserved scholar}; a last resort for raw ids. */
    public static String humanize(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        String path = id.substring(id.lastIndexOf(':') + 1);
        path = path.substring(path.lastIndexOf('/') + 1);
        return path.replace('_', ' ').replace('.', ' ').trim();
    }

    private static void literal(TemplateContext context, TemplateVariable var, String value) {
        if (value != null && !value.isBlank()) {
            context.with(var, Component.literal(value));
        }
    }

    private static void maskedLiteral(TemplateContext context, TemplateVariable var,
                                      ServerPlayer viewer, String value) {
        if (value != null && !value.isBlank()) {
            dev.otectus.mcaconversations.compat.policy.AudienceNames.forViewer(viewer, value)
                    .filter(s -> !s.isBlank())
                    .ifPresent(masked -> context.with(var, Component.literal(masked)));
        }
    }

    private static void ecosystemVariable(TemplateContext context, TemplateVariable var,
                                          Entity villager, ServerPlayer player) {
        if (player == null || villager == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        try {
            switch (var) {
                case ECO_RUNIC_DEITY -> dev.otectus.mcaconversations.compat.ecosystem.RunicEcosystemBridge
                        .playerDeityTag(player)
                        .filter(s -> !s.isBlank())
                        .ifPresent(d -> context.with(var, Component.translatableWithFallback(
                                "runic_gods.deity." + d.substring(d.lastIndexOf(':') + 1), humanize(d))));
                case ECO_RUNIC_RACE -> dev.otectus.mcaconversations.compat.ecosystem.RunicEcosystemBridge
                        .playerRaceTag(player)
                        .filter(s -> !s.isBlank())
                        .ifPresent(r -> context.with(var, Component.translatableWithFallback(
                                "runic_races.race." + r.substring(r.lastIndexOf(':') + 1), humanize(r))));
                case ECO_CRAFT_RECOGNITION -> {
                    var richOpt = dev.otectus.mcaconversations.compat.ecosystem.ImmersiveCraftingBridge
                            .inspectRichProvenance(level, player.getMainHandItem());
                    if (richOpt.isPresent()) {
                        var prov = richOpt.get();
                        var voices = dev.otectus.mcaconversations.social.economy.ThreeVoiceAttributionResolver
                                .resolveFromProvenance(prov);
                        if (!voices.isEmpty()) {
                            var primary = voices.get(0);
                            String maker = primary.actorName().orElse("");
                            if (!maker.isBlank()) {
                                String masked = dev.otectus.mcaconversations.compat.policy.AudienceNames
                                        .forViewer(player, maker).orElse(maker);
                                literal(context, var, humanize(prov.qualityTier()) + " (" + masked + ")");
                            } else {
                                literal(context, var, humanize(prov.qualityTier()));
                            }
                        } else {
                            literal(context, var, humanize(prov.qualityTier()));
                        }
                    }
                }
                case ECO_SKILL_VERBS -> {
                    var verbs = dev.otectus.mcaconversations.social.progression.SkillVerbRegistry
                            .collectUnlockedVerbs(player);
                    if (!verbs.isEmpty()) {
                        String first = verbs.iterator().next();
                        context.with(var, Component.translatableWithFallback(
                                "mcaconversations.skill_verb." + first, humanize(first)));
                    }
                }
                case ECO_MARKET_CAUSE -> dev.otectus.mcaconversations.social.economy.MarketExplanationService
                        .explainCommodity(level,
                                dev.otectus.mcaconversations.context.EcosystemContextSource.commodityForVillager(villager),
                                Optional.empty())
                        .filter(exp -> exp.causeTranslationKey() != null && !exp.causeTranslationKey().isBlank())
                        .ifPresent(exp -> context.with(var, Component.translatableWithFallback(
                                exp.causeTranslationKey(), humanize(exp.causeTranslationKey()))));
                case ECO_WARFARE_STATUS -> dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge
                        .currentWarfareStatus(level, Optional.empty())
                        .filter(w -> w.activeHostilities() && w.alertLevelKey() != null && !w.alertLevelKey().isBlank())
                        .ifPresent(w -> context.with(var, Component.translatableWithFallback(
                                w.alertLevelKey(), humanize(w.alertLevelKey()))));
                case ECO_COUNCIL_DEBATE -> {
                    var debates = dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge
                            .activeCouncilDebates(level, Optional.empty());
                    if (!debates.isEmpty() && debates.get(0).motionKey() != null && !debates.get(0).motionKey().isBlank()) {
                        String key = debates.get(0).motionKey();
                        context.with(var, Component.translatableWithFallback(key, humanize(key)));
                    }
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "ecosystem template variable {} failed; using fallback", var.jsonName(), t);
        }
    }

    /** Day-tick bucket → lang key ({@code assets/mcaconversations/lang}). 0 = dawn, 6000 = noon, 13000 = nightfall. */
    static String timeOfDayKey(long dayTicks) {
        String bucket;
        if (dayTicks < 3000L) {
            bucket = "morning";
        } else if (dayTicks < 9000L) {
            bucket = "day";
        } else if (dayTicks < 13000L) {
            bucket = "evening";
        } else if (dayTicks < 23000L) {
            bucket = "night";
        } else {
            bucket = "morning";
        }
        return "mcaconversations.time_of_day." + bucket;
    }
}
