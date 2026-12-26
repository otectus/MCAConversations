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
 * {@code defence}, {@code espionage}) and {@code mcaconversations:work} entries into CINEMATIC
 * dialogue using the server-authoritative {@link DynamicAudiencePageS2C} snapshot.
 *
 * <p>Zero static links to Kingdoms; strictly hidden when Kingdoms is absent, disabled, or offers no
 * actions for the current speaker/viewer.
 */
public final class KingdomsCinematicExtension implements CinematicGuiExtensionSpi {

    public static final KingdomsCinematicExtension INSTANCE = new KingdomsCinematicExtension();

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mcaconversations", "kingdoms_audience");
    public static final ResourceLocation ICONS_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "mcaconversations", "textures/gui/cinematic/kingdoms_icons.png");
    public static final int ATLAS_W = 224;
    public static final int ATLAS_H = 32;

    private static final String OPT_PREFIX = "choice_";
    private static final String BACK_PREFIX = "back_";
    private static final String CHECK_PREFIX = "check_";
    private static final String WAR_ROOM_OPT = "open_war_room";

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
        DynamicAudiencePageS2C page = opt.get();
        boolean badges = McaConversationsConfig.showKingdomsBadges();
        List<CinematicCategorySpec> out = new ArrayList<>();
        for (DynamicAudiencePageS2C.CategoryPayload cat : page.categories()) {
            if ("mcaconversations:work".equals(cat.id())) {
                continue;
            }
            boolean isActive = cat.id().equals(page.activeCategoryId());
            if (cat.options().isEmpty() && !isActive) {
                continue;
            }
            ResourceLocation catId = ResourceLocation.tryParse(cat.id());
            if (catId == null) continue;
            int iconU = iconUForCategory(cat.id());
            boolean hasBadge = badges && !cat.badgeText().isBlank();
            out.add(new CinematicCategorySpec(
                    catId,
                    titleKeyForCategory(cat.id(), cat.titleKey()),
                    ICONS_TEXTURE,
                    iconU, 0, 32, 32,
                    ATLAS_W, ATLAS_H,
                    cat.sortOrder() > 0 ? cat.sortOrder() : defaultSortForCategory(cat.id()),
                    !isActive,
                    hasBadge));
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
            String catSlug = slugify(catId.getPath());
            int order = 0;

            List<DynamicAudiencePageS2C.OptionPayload> catOptions = cat.options();
            for (int rowIdx = 0; rowIdx < catOptions.size(); rowIdx++) {
                DynamicAudiencePageS2C.OptionPayload row = catOptions.get(rowIdx);
                Component label = Component.literal(
                        dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                                .resolveAudienceText(row.label()));
                Component subtitle = row.subtitle().isBlank()
                        ? Component.empty()
                        : Component.literal(
                                dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                                        .resolveAudienceText(row.subtitle()));
                Component disabledReason = row.disabledReason().isBlank()
                        ? Component.empty()
                        : Component.literal(
                                dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                                        .resolveAudienceText(row.disabledReason()));
                String badge = badges ? row.badgeText() : "";
                if (badge.isEmpty() && badges && row.requiresConfirmation()) {
                    badge = Component.translatable("gui.mcaconversations.kingdoms.badge.confirm").getString();
                }
                String optPath = OPT_PREFIX + catSlug + "_" + rowIdx + "_" + slugify(row.label());
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", optPath),
                        catId,
                        label,
                        subtitle,
                        disabledReason,
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        row.enabled(),
                        false,
                        row.highlighted() || row.requiresConfirmation(),
                        order++,
                        badge));
            }

            if ("mcakingdoms:defence".equals(cat.id()) && !page.canBack()
                    && ClientDynamicAudienceState.isWarRoomAvailable()) {
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", WAR_ROOM_OPT),
                        catId,
                        Component.translatable("gui.mcaconversations.kingdoms.open_war_room"),
                        Component.translatable("gui.mcaconversations.kingdoms.open_war_room.desc"),
                        Component.empty(),
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        true, false, false,
                        order + 20,
                        ""));
            }

            // Read-only Check action for a recent operation receipt in this active category.
            if (page.checkOperationId() != null && cat.id().equals(page.activeCategoryId())) {
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", CHECK_PREFIX + catSlug),
                        catId,
                        Component.translatable("gui.mcaconversations.kingdoms.check_status"),
                        Component.translatable("gui.mcaconversations.kingdoms.check_status.desc"),
                        Component.empty(),
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        true, false, false,
                        order + 30,
                        ""));
            }

            // Keep Back at the bottom (matching Conversations submenus) so 1..N shortcuts map to primary choices.
            if (page.canBack() && page.backChoiceHandle() != null && cat.id().equals(page.activeCategoryId())) {
                out.add(new CinematicOptionSpec(
                        ResourceLocation.fromNamespaceAndPath("mcaconversations", BACK_PREFIX + catSlug),
                        catId,
                        Component.translatable("gui.mcaconversations.utility.back"),
                        Component.empty(),
                        Component.empty(),
                        ICONS_TEXTURE,
                        iconU, 0, 32, 32,
                        ATLAS_W, ATLAS_H,
                        true, false, false,
                        order + 40,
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
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(context.villagerId());
        if (pageOpt.isEmpty()) {
            return false;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        String path = optionId.getPath();
        if (WAR_ROOM_OPT.equals(path)) {
            Map<String, String> pf = new LinkedHashMap<>();
            String scope = ClientDynamicAudienceState.scopeTextFor(context.villagerId()).orElse("");
            if (!scope.isBlank()) {
                pf.put("settlementName", scope);
            }
            return ClientDynamicAudienceState.openKingdomsSpecialist("war_room", "", pf, context.villagerId());
        }
        if (path.startsWith(CHECK_PREFIX)) {
            UUID op = page.checkOperationId();
            return op != null && ClientDynamicAudienceState.requestCheck(context.villagerId(), op);
        }
        if (path.startsWith(BACK_PREFIX)) {
            UUID handle = page.backChoiceHandle();
            return handle != null && ClientDynamicAudienceState.selectChoice(
                    context.villagerId(), handle,
                    Component.translatable("gui.mcaconversations.utility.back").getString());
        }
        if (path.startsWith(OPT_PREFIX)) {
            DynamicAudiencePageS2C.OptionPayload opt = resolveOptionFromOptionPath(path, page);
            if (opt == null || !opt.enabled()) {
                return false;
            }
            if (!opt.handoffTarget().isBlank()) {
                return ClientDynamicAudienceState.openKingdomsSpecialist(
                        opt.handoffTarget(), opt.handoffTaskId(), opt.handoffPrefill(), context.villagerId());
            }
            return ClientDynamicAudienceState.selectChoice(context.villagerId(), opt.choiceHandle(), opt.label());
        }
        return false;
    }

    public static Optional<DynamicAudiencePageS2C.OptionPayload> resolveOptionEntry(
            String optionEntryId, DynamicAudiencePageS2C page) {
        if (optionEntryId == null || page == null) return Optional.empty();
        String prefix = "spi:" + ID + ":mcaconversations:";
        String path = optionEntryId.startsWith(prefix) ? optionEntryId.substring(prefix.length()) : "";
        if (path.isEmpty()) {
            int lastColon = optionEntryId.lastIndexOf(':');
            path = lastColon >= 0 ? optionEntryId.substring(lastColon + 1) : optionEntryId;
        }
        if (!path.startsWith(OPT_PREFIX)) return Optional.empty();
        return Optional.ofNullable(resolveOptionFromOptionPath(path, page));
    }

    private static DynamicAudiencePageS2C.OptionPayload resolveOptionFromOptionPath(
            String path, DynamicAudiencePageS2C page) {
        String rest = path.substring(OPT_PREFIX.length());
        for (DynamicAudiencePageS2C.CategoryPayload cat : page.categories()) {
            ResourceLocation catId = ResourceLocation.tryParse(cat.id());
            if (catId == null) continue;
            String catSlug = slugify(catId.getPath());
            String catPrefix = catSlug + "_";
            if (!rest.startsWith(catPrefix)) continue;
            String afterCat = rest.substring(catPrefix.length());
            int underscore = afterCat.indexOf('_');
            if (underscore <= 0) continue;
            int idx = -1;
            try {
                idx = Integer.parseInt(afterCat.substring(0, underscore));
            } catch (NumberFormatException ignored) {
            }
            String labelSlug = afterCat.substring(underscore + 1);
            List<DynamicAudiencePageS2C.OptionPayload> opts = cat.options();
            if (idx >= 0 && idx < opts.size() && slugify(opts.get(idx).label()).equals(labelSlug)) {
                return opts.get(idx);
            }
            for (DynamicAudiencePageS2C.OptionPayload candidate : opts) {
                if (slugify(candidate.label()).equals(labelSlug)) {
                    return candidate;
                }
            }
            if (idx >= 0 && idx < opts.size()) {
                return opts.get(idx);
            }
        }
        return null;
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
            case "mcakingdoms:espionage" -> 192;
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
            case "mcakingdoms:espionage" -> 87;
            default -> 88;
        };
    }

    public static String titleKeyForCategory(String categoryId, String fallback) {
        return switch (categoryId) {
            case "mcakingdoms:local_affairs" -> "gui.mcaconversations.cinematic.cat.kingdoms.local_affairs";
            case "mcakingdoms:politics" -> "gui.mcaconversations.cinematic.cat.kingdoms.politics";
            case "mcakingdoms:diplomacy" -> "gui.mcaconversations.cinematic.cat.kingdoms.diplomacy";
            case "mcakingdoms:treasury" -> "gui.mcaconversations.cinematic.cat.kingdoms.treasury";
            case "mcakingdoms:justice" -> "gui.mcaconversations.cinematic.cat.kingdoms.justice";
            case "mcakingdoms:defence" -> "gui.mcaconversations.cinematic.cat.kingdoms.defence";
            case "mcakingdoms:espionage" -> "gui.mcaconversations.cinematic.cat.kingdoms.espionage";
            case "mcaconversations:work", "work" -> "gui.mcaconversations.cinematic.cat.work";
            default -> fallback == null || fallback.isBlank() ? categoryId : fallback;
        };
    }

    private static String slugify(String raw) {
        if (raw == null || raw.isBlank()) return "item";
        StringBuilder sb = new StringBuilder(32);
        boolean prevUnderscore = false;
        for (int i = 0; i < raw.length() && sb.length() < 28; i++) {
            char c = Character.toLowerCase(raw.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
                prevUnderscore = false;
            } else if (!prevUnderscore && sb.length() > 0) {
                sb.append('_');
                prevUnderscore = true;
            }
        }
        int len = sb.length();
        while (len > 0 && sb.charAt(len - 1) == '_') {
            sb.setLength(--len);
        }
        return sb.isEmpty() ? "item" : sb.toString();
    }
}
