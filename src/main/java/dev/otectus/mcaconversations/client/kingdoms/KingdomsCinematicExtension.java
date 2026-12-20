package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.CinematicCategorySpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicOptionSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.network.DynamicAudiencePageS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * Contributes conditional MCA: Kingdoms 0.6.0+ conversational governance tabs
 * ({@code local_affairs}, {@code politics}, {@code diplomacy}, {@code treasury}, {@code justice},
 * {@code defence}) and {@code mcaconversations:work} entries into CINEMATIC dialogue using the
 * server-authoritative {@link DynamicAudiencePageS2C} snapshot.
 *
 * <p>Zero static links to Kingdoms; strictly hidden when Kingdoms is absent, disabled, or offers no
 * actions for the current speaker/viewer.
 */
public final class KingdomsCinematicExtension implements CinematicGuiExtensionSpi {

    public static final KingdomsCinematicExtension INSTANCE = new KingdomsCinematicExtension();

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mcaconversations", "kingdoms_audience");
    public static final ResourceLocation ICONS_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "mcaconversations", "textures/gui/cinematic/kingdoms_icons.png");
    public static final int ATLAS_W = 192;
    public static final int ATLAS_H = 32;

    private static final String OPT_PREFIX = "choice_";
    private static final String BACK_PREFIX = "back_";
    private static final String CHECK_PREFIX = "check_";

    private KingdomsCinematicExtension() {
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public List<CinematicCategorySpec> categories(CinematicExtensionContext context) {
        if (!McaConversationsConfig.showKingdomsCategories() || context == null || context.villagerId() == null) {
            return List.of();
        }
        Optional<DynamicAudiencePageS2C> opt = ClientDynamicAudienceState.pageFor(context.villagerId());
        if (opt.isEmpty()) {
            return List.of();
        }
        List<CinematicCategorySpec> out = new ArrayList<>();
        for (DynamicAudiencePageS2C.CategoryPayload cat : opt.get().categories()) {
            if ("mcaconversations:work".equals(cat.id()) || cat.options().isEmpty()) {
                continue;
            }
            ResourceLocation catId = ResourceLocation.tryParse(cat.id());
            if (catId == null) continue;
            int iconU = iconUForCategory(cat.id());
            out.add(new CinematicCategorySpec(
                    catId,
                    titleKeyForCategory(cat.id(), cat.titleKey()),
                    ICONS_TEXTURE,
                    iconU, 0, 32, 32,
                    ATLAS_W, ATLAS_H,
                    cat.sortOrder() > 0 ? cat.sortOrder() : defaultSortForCategory(cat.id()),
                    true));
        }
        return out;
    }

    @Override
    public List<CinematicOptionSpec> options(CinematicExtensionContext context) {
        if (!McaConversationsConfig.showKingdomsCategories() || context == null || context.villagerId() == null) {
            return List.of();
        }
        Optional<DynamicAudiencePageS2C> opt = ClientDynamicAudienceState.pageFor(context.villagerId());
        if (opt.isEmpty()) {
            return List.of();
        }
        DynamicAudiencePageS2C page = opt.get();
        boolean badges = McaConversationsConfig.showKingdomsBadges();
        List<CinematicOptionSpec> out = new ArrayList<>();

        for (DynamicAudiencePageS2C.CategoryPayload cat : page.categories()) {
            ResourceLocation catId = ResourceLocation.tryParse(cat.id());
            if (catId == null) continue;
            int iconU = iconUForCategory(cat.id());
            int order = 0;

            // If inside a nested page for this category, place Back cleanly at the top.
            if (page.canBack() && page.backChoiceHandle() != null && cat.id().equals(page.activeCategoryId())) {
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", BACK_PREFIX + sanitize(page.backChoiceHandle())),
                        catId,
                        Component.translatable("gui.mcaconversations.utility.back"),
                        Component.empty(),
                        Component.empty(),
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        true, false, false,
                        order++,
                        ""));
            }

            for (DynamicAudiencePageS2C.OptionPayload row : cat.options()) {
                Component label = Component.literal(row.label());
                Component subtitle = row.subtitle().isBlank() ? Component.empty() : Component.literal(row.subtitle());
                Component disabledReason = row.disabledReason().isBlank() ? Component.empty() : Component.literal(row.disabledReason());
                String badge = badges ? row.badgeText() : "";
                if (badge.isEmpty() && badges && row.requiresConfirmation()) {
                    badge = Component.translatable("gui.mcaconversations.kingdoms.badge.confirm").getString();
                }
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", OPT_PREFIX + sanitize(row.choiceHandle())),
                        catId,
                        label,
                        subtitle,
                        disabledReason,
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        row.enabled(),
                        row.highlighted() && !row.requiresConfirmation(),
                        row.requiresConfirmation(),
                        order++,
                        badge));
            }

            // Read-only Check action for a recent operation receipt in this active category.
            if (page.checkOperationId() != null && cat.id().equals(page.activeCategoryId())) {
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", CHECK_PREFIX + sanitize(page.checkOperationId())),
                        catId,
                        Component.translatable("gui.mcaconversations.kingdoms.check_status"),
                        Component.translatable("gui.mcaconversations.kingdoms.check_status.desc"),
                        Component.empty(),
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        true, false, false,
                        order + 50,
                        ""));
            }
        }
        return out;
    }

    @Override
    public boolean invokeOption(ResourceLocation optionId, CinematicExtensionContext context) {
        if (optionId == null || context == null || context.villagerId() == null) {
            return false;
        }
        String path = optionId.getPath();
        if (path.startsWith(CHECK_PREFIX)) {
            UUID op = unsanitizeUuid(path.substring(CHECK_PREFIX.length()));
            return op != null && ClientDynamicAudienceState.requestCheck(context.villagerId(), op);
        }
        if (path.startsWith(BACK_PREFIX)) {
            UUID handle = unsanitizeUuid(path.substring(BACK_PREFIX.length()));
            return handle != null && ClientDynamicAudienceState.selectChoice(context.villagerId(), handle);
        }
        if (path.startsWith(OPT_PREFIX)) {
            UUID handle = unsanitizeUuid(path.substring(OPT_PREFIX.length()));
            if (handle == null) return false;
            // Check if this option explicitly carries a direct specialist handoff.
            Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(context.villagerId());
            if (pageOpt.isPresent()) {
                for (var cat : pageOpt.get().categories()) {
                    for (var opt : cat.options()) {
                        if (handle.equals(opt.choiceHandle())) {
                            if (!opt.enabled()) return false;
                            if (!opt.handoffTarget().isBlank()) {
                                return ClientDynamicAudienceState.openKingdomsSpecialist(
                                        opt.handoffTarget(), opt.handoffTaskId(), opt.handoffPrefill(), context.villagerId());
                            }
                            return ClientDynamicAudienceState.selectChoice(context.villagerId(), handle);
                        }
                    }
                }
            }
            return ClientDynamicAudienceState.selectChoice(context.villagerId(), handle);
        }
        return false;
    }

    public static int iconUForCategory(String categoryId) {
        if (categoryId == null) return 0;
        return switch (categoryId) {
            case "mcakingdoms:local_affairs" -> 0;
            case "mcakingdoms:politics" -> 32;
            case "mcakingdoms:diplomacy" -> 64;
            case "mcakingdoms:treasury" -> 96;
            case "mcakingdoms:justice" -> 128;
            case "mcakingdoms:defence" -> 160;
            default -> 0;
        };
    }

    private static int defaultSortForCategory(String categoryId) {
        return switch (categoryId) {
            case "mcakingdoms:local_affairs" -> 81;
            case "mcakingdoms:politics" -> 82;
            case "mcakingdoms:diplomacy" -> 83;
            case "mcakingdoms:treasury" -> 84;
            case "mcakingdoms:justice" -> 85;
            case "mcakingdoms:defence" -> 86;
            default -> 88;
        };
    }

    private static String titleKeyForCategory(String categoryId, String fallback) {
        return switch (categoryId) {
            case "mcakingdoms:local_affairs" -> "gui.mcaconversations.cinematic.cat.kingdoms.local_affairs";
            case "mcakingdoms:politics" -> "gui.mcaconversations.cinematic.cat.kingdoms.politics";
            case "mcakingdoms:diplomacy" -> "gui.mcaconversations.cinematic.cat.kingdoms.diplomacy";
            case "mcakingdoms:treasury" -> "gui.mcaconversations.cinematic.cat.kingdoms.treasury";
            case "mcakingdoms:justice" -> "gui.mcaconversations.cinematic.cat.kingdoms.justice";
            case "mcakingdoms:defence" -> "gui.mcaconversations.cinematic.cat.kingdoms.defence";
            default -> fallback == null || fallback.isBlank() ? categoryId : fallback;
        };
    }

    private static String sanitize(UUID id) {
        return id.toString().replace('-', '_');
    }

    private static UUID unsanitizeUuid(String raw) {
        if (raw == null || raw.length() != 36) return null;
        try {
            return UUID.fromString(raw.replace('_', '-'));
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }
}
