package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe public extension point registry for MCA: Conversations 2.0+ SPIs.
 *
 * <p>External mods register providers during {@code FMLCommonSetupEvent} or server startup without
 * importing any internal engine classes. Duplicate registrations under the same id overwrite only
 * after replacing cleanly, preserving deterministic lookup order per registry.
 */
public final class SocialExtensionRegistry {

    public static final int MAX_ACTIVITY_ID_LENGTH = 128;

    private static final SocialExtensionRegistry INSTANCE = new SocialExtensionRegistry();

    private final Map<ResourceLocation, SocialContextProvider> contextProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, SocialTopicProvider> topicProviders = new ConcurrentHashMap<>();
    private final List<SocialEventListener> eventListeners = new CopyOnWriteArrayList<>();
    private final Map<ResourceLocation, SocialEventListener> eventListenersById = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, MemoryContributor> memoryContributors = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, RelationshipConditionProvider> relationshipConditions = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, InvitationTypeProvider> invitationTypes = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, SocialActivityAdapter> activityAdapters = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, SocialGameAdapter> gameAdapters = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, InformationSourceProvider> informationProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, ValidatedConsequenceHandler> consequenceHandlers = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, CustomDialogueActionProvider> customDialogueActions = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, CommerceSocialProvider> commerceProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, GuildSocialProvider> guildProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, TraditionSocialProvider> traditionProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, WorldChronicleBridge> worldChronicleBridges = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, PackPolicyProvider> packPolicyProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, CorrespondenceDeliveryAdapter> correspondenceAdapters = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, PublicRecordResolverSpi> publicRecordResolvers = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, EconomicReceiptSpi> economicReceiptProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, MarketExplanationSpi> marketExplanationProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, CivicCouncilDebateSpi> civicCouncilDebateProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, WarfareStatusSpi> warfareStatusProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, AudienceStandingSpi> audienceStandingProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, CraftProvenanceSpi> craftProvenanceProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, SkillVerbSpi> skillVerbProviders = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, CinematicGuiExtensionSpi> cinematicGuiExtensions = new ConcurrentHashMap<>();

    private SocialExtensionRegistry() {
    }

    public static SocialExtensionRegistry instance() {
        return INSTANCE;
    }

    public void registerContextProvider(SocialContextProvider provider) {
        Objects.requireNonNull(provider, "provider");
        contextProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerTopicProvider(SocialTopicProvider provider) {
        Objects.requireNonNull(provider, "provider");
        topicProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerEventListener(SocialEventListener listener) {
        Objects.requireNonNull(listener, "listener");
        ResourceLocation id = Objects.requireNonNull(listener.id(), "listener.id()");
        SocialEventListener previous = eventListenersById.put(id, listener);
        if (previous != null) {
            eventListeners.remove(previous);
        }
        eventListeners.add(listener);
    }

    public void registerMemoryContributor(MemoryContributor contributor) {
        Objects.requireNonNull(contributor, "contributor");
        memoryContributors.put(Objects.requireNonNull(contributor.id(), "contributor.id()"), contributor);
    }

    public void registerRelationshipCondition(RelationshipConditionProvider provider) {
        Objects.requireNonNull(provider, "provider");
        relationshipConditions.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerInvitationType(InvitationTypeProvider provider) {
        Objects.requireNonNull(provider, "provider");
        invitationTypes.put(Objects.requireNonNull(provider.kindId(), "provider.kindId()"), provider);
    }

    public void registerActivityAdapter(SocialActivityAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter");
        ResourceLocation id = Objects.requireNonNull(adapter.activityId(), "adapter.activityId()");
        if (id.toString().length() > MAX_ACTIVITY_ID_LENGTH)
            throw new IllegalArgumentException("Activity id exceeds HUD limit of " + MAX_ACTIVITY_ID_LENGTH + ": " + id);
        activityAdapters.put(id, adapter);
        if (adapter instanceof SocialGameAdapter gameAdapter) {
            gameAdapters.put(id, gameAdapter);
        } else {
            gameAdapters.remove(id);
        }
    }

    public void registerGameAdapter(SocialGameAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter");
        ResourceLocation id = Objects.requireNonNull(adapter.activityId(), "adapter.activityId()");
        if (id.toString().length() > MAX_ACTIVITY_ID_LENGTH)
            throw new IllegalArgumentException("Activity id exceeds HUD limit of " + MAX_ACTIVITY_ID_LENGTH + ": " + id);
        activityAdapters.put(id, adapter);
        gameAdapters.put(id, adapter);
    }

    public void registerInformationProvider(InformationSourceProvider provider) {
        Objects.requireNonNull(provider, "provider");
        informationProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerConsequenceHandler(ValidatedConsequenceHandler handler) {
        Objects.requireNonNull(handler, "handler");
        consequenceHandlers.put(Objects.requireNonNull(handler.consequenceId(), "handler.consequenceId()"), handler);
    }

    public void registerCustomDialogueAction(CustomDialogueActionProvider provider) {
        Objects.requireNonNull(provider, "provider");
        customDialogueActions.put(Objects.requireNonNull(provider.actionId(), "provider.actionId()"), provider);
    }

    public void registerCommerceProvider(CommerceSocialProvider provider) {
        Objects.requireNonNull(provider, "provider");
        commerceProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerGuildProvider(GuildSocialProvider provider) {
        Objects.requireNonNull(provider, "provider");
        guildProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerTraditionProvider(TraditionSocialProvider provider) {
        Objects.requireNonNull(provider, "provider");
        traditionProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerWorldChronicleBridge(WorldChronicleBridge bridge) {
        Objects.requireNonNull(bridge, "bridge");
        worldChronicleBridges.put(Objects.requireNonNull(bridge.id(), "bridge.id()"), bridge);
    }

    public void registerPackPolicyProvider(PackPolicyProvider provider) {
        Objects.requireNonNull(provider, "provider");
        packPolicyProviders.put(Objects.requireNonNull(provider.packId(), "provider.packId()"), provider);
    }

    public void registerCorrespondenceAdapter(CorrespondenceDeliveryAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter");
        correspondenceAdapters.put(Objects.requireNonNull(adapter.id(), "adapter.id()"), adapter);
    }

    public void registerPublicRecordResolver(PublicRecordResolverSpi resolver) {
        Objects.requireNonNull(resolver, "resolver");
        publicRecordResolvers.put(Objects.requireNonNull(resolver.domainOwner(), "resolver.domainOwner()"), resolver);
    }

    public void registerEconomicReceiptProvider(EconomicReceiptSpi provider) {
        Objects.requireNonNull(provider, "provider");
        economicReceiptProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerMarketExplanationProvider(MarketExplanationSpi provider) {
        Objects.requireNonNull(provider, "provider");
        marketExplanationProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerCivicCouncilDebateProvider(CivicCouncilDebateSpi provider) {
        Objects.requireNonNull(provider, "provider");
        civicCouncilDebateProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerWarfareStatusProvider(WarfareStatusSpi provider) {
        Objects.requireNonNull(provider, "provider");
        warfareStatusProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerAudienceStandingProvider(AudienceStandingSpi provider) {
        Objects.requireNonNull(provider, "provider");
        audienceStandingProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerCraftProvenanceProvider(CraftProvenanceSpi provider) {
        Objects.requireNonNull(provider, "provider");
        craftProvenanceProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerSkillVerbProvider(SkillVerbSpi provider) {
        Objects.requireNonNull(provider, "provider");
        skillVerbProviders.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public void registerCinematicGuiExtension(CinematicGuiExtensionSpi provider) {
        Objects.requireNonNull(provider, "provider");
        cinematicGuiExtensions.put(Objects.requireNonNull(provider.id(), "provider.id()"), provider);
    }

    public Collection<SocialContextProvider> contextProviders() {
        return Collections.unmodifiableCollection(contextProviders.values());
    }

    public Collection<SocialTopicProvider> topicProviders() {
        return Collections.unmodifiableCollection(topicProviders.values());
    }

    public List<SocialEventListener> eventListeners() {
        return Collections.unmodifiableList(eventListeners);
    }

    public Collection<MemoryContributor> memoryContributors() {
        return Collections.unmodifiableCollection(memoryContributors.values());
    }

    public Optional<RelationshipConditionProvider> relationshipCondition(ResourceLocation id) {
        return Optional.ofNullable(relationshipConditions.get(id));
    }

    public Collection<RelationshipConditionProvider> relationshipConditions() {
        return Collections.unmodifiableCollection(relationshipConditions.values());
    }

    public Optional<InvitationTypeProvider> invitationType(ResourceLocation kindId) {
        return Optional.ofNullable(invitationTypes.get(kindId));
    }

    public Optional<SocialActivityAdapter> activityAdapter(ResourceLocation activityId) {
        return Optional.ofNullable(activityAdapters.get(activityId));
    }

    public Collection<SocialGameAdapter> gameAdapters() {
        return Collections.unmodifiableCollection(gameAdapters.values());
    }

    public Collection<SocialActivityAdapter> activityAdapters() {
        return Collections.unmodifiableCollection(activityAdapters.values());
    }

    public Optional<SocialGameAdapter> gameAdapter(ResourceLocation activityId) {
        return Optional.ofNullable(gameAdapters.get(activityId));
    }

    public Collection<InformationSourceProvider> informationProviders() {
        return Collections.unmodifiableCollection(informationProviders.values());
    }

    public Optional<ValidatedConsequenceHandler> consequenceHandler(ResourceLocation consequenceId) {
        return Optional.ofNullable(consequenceHandlers.get(consequenceId));
    }

    public Optional<CustomDialogueActionProvider> customDialogueAction(ResourceLocation actionId) {
        return Optional.ofNullable(customDialogueActions.get(actionId));
    }

    public Collection<CommerceSocialProvider> commerceProviders() {
        return Collections.unmodifiableCollection(commerceProviders.values());
    }

    public Collection<GuildSocialProvider> guildProviders() {
        return Collections.unmodifiableCollection(guildProviders.values());
    }

    public Collection<TraditionSocialProvider> traditionProviders() {
        return Collections.unmodifiableCollection(traditionProviders.values());
    }

    public Collection<WorldChronicleBridge> worldChronicleBridges() {
        return Collections.unmodifiableCollection(worldChronicleBridges.values());
    }

    public Collection<PackPolicyProvider> packPolicyProviders() {
        return Collections.unmodifiableCollection(packPolicyProviders.values());
    }

    public Collection<CorrespondenceDeliveryAdapter> correspondenceAdapters() {
        return Collections.unmodifiableCollection(correspondenceAdapters.values());
    }

    public Optional<PublicRecordResolverSpi> publicRecordResolver(ResourceLocation domainOwner) {
        return domainOwner == null ? Optional.empty() : Optional.ofNullable(publicRecordResolvers.get(domainOwner));
    }

    public Collection<PublicRecordResolverSpi> publicRecordResolvers() {
        return Collections.unmodifiableCollection(publicRecordResolvers.values());
    }

    public Collection<EconomicReceiptSpi> economicReceiptProviders() {
        return Collections.unmodifiableCollection(economicReceiptProviders.values());
    }

    public Collection<MarketExplanationSpi> marketExplanationProviders() {
        return Collections.unmodifiableCollection(marketExplanationProviders.values());
    }

    public Collection<CivicCouncilDebateSpi> civicCouncilDebateProviders() {
        return Collections.unmodifiableCollection(civicCouncilDebateProviders.values());
    }

    public Collection<WarfareStatusSpi> warfareStatusProviders() {
        return Collections.unmodifiableCollection(warfareStatusProviders.values());
    }

    public Collection<AudienceStandingSpi> audienceStandingProviders() {
        return Collections.unmodifiableCollection(audienceStandingProviders.values());
    }

    public Collection<CraftProvenanceSpi> craftProvenanceProviders() {
        return Collections.unmodifiableCollection(craftProvenanceProviders.values());
    }

    public Collection<SkillVerbSpi> skillVerbProviders() {
        return Collections.unmodifiableCollection(skillVerbProviders.values());
    }

    public Collection<CinematicGuiExtensionSpi> cinematicGuiExtensions() {
        return Collections.unmodifiableCollection(cinematicGuiExtensions.values());
    }

    /** Clears all dynamic extensions; intended for isolated unit test cleanup only. */
    public void clearAllForTesting() {
        contextProviders.clear();
        topicProviders.clear();
        eventListeners.clear();
        eventListenersById.clear();
        memoryContributors.clear();
        relationshipConditions.clear();
        invitationTypes.clear();
        activityAdapters.clear();
        gameAdapters.clear();
        informationProviders.clear();
        consequenceHandlers.clear();
        customDialogueActions.clear();
        commerceProviders.clear();
        guildProviders.clear();
        traditionProviders.clear();
        worldChronicleBridges.clear();
        packPolicyProviders.clear();
        correspondenceAdapters.clear();
        publicRecordResolvers.clear();
        economicReceiptProviders.clear();
        marketExplanationProviders.clear();
        civicCouncilDebateProviders.clear();
        warfareStatusProviders.clear();
        audienceStandingProviders.clear();
        craftProvenanceProviders.clear();
        skillVerbProviders.clear();
        cinematicGuiExtensions.clear();
    }
}
