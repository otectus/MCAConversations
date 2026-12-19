package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraftforge.fml.ModList;

/**
 * The optional-classloading seam for Townstead (Townstead spec 5.1), built to the discipline
 * {@link ReputationBridge} already uses.
 *
 * <h2>The rule this class exists to enforce</h2>
 *
 * <p><b>Nothing in this file, or in anything it can reach without the mod-present check, may name a
 * {@code com.aetherianartificer.townstead} type.</b> Java resolves references lazily, but lazily is
 * not never: a field type, a method signature or a static initialiser mentioning a missing class
 * throws {@code NoClassDefFoundError} the moment something touches it, and on a dedicated server
 * that moment is usually inside an event handler, which takes the server with it.
 *
 * <p>So the real implementation lives entirely under {@code compat.townstead} and is reached through
 * the dotted string below only after {@link ModList} confirms Townstead is present. The class name
 * is stored <em>dotted</em> on purpose: the JVM writes real class references in internal (slash)
 * form, so a dotted literal can never be mistaken for linkage, which is why
 * {@code NoTownsteadStaticLinkTest} needs no exemption for this file.
 *
 * <h2>Logging</h2>
 *
 * <p>Bind once, one INFO on success, one WARN when degraded, and <b>nothing at all when Townstead is
 * simply absent</b>. That is the normal case for most installs and it is not news. Absence is
 * recorded at DEBUG so {@code /conversations compat townstead status} still has something to say.
 */
public final class TownsteadCompat {

    private static final String MOD_ID = "townstead";

    /** The legacy (0.7.x facade) adapter. Dotted on purpose. See the class javadoc. */
    private static final String LEGACY_IMPLEMENTATION =
            "dev.otectus.mcaconversations.compat.townstead.ReflectiveTownsteadBridge";

    /** The public API v1 adapter (Townstead 0.8.0 and later). Dotted on purpose. */
    private static final String V1_IMPLEMENTATION =
            "dev.otectus.mcaconversations.compat.townstead.v1.ApiV1TownsteadBridge";

    /**
     * The class whose presence means this Townstead publishes API v1. Its presence alone picks the v1
     * adapter: a v1 entry point that then fails to bind, or reports an unsupported generation, is a
     * degraded v1 bridge with a precise reason, never a silent fall-back onto the legacy adapter.
     */
    static final String V1_ENTRY = "com.aetherianartificer.townstead.api.v1.TownsteadApiV1";

    /**
     * A class that exists only in Townstead builds with authored Personas (0.8.0 and later). Its
     * presence without {@link #V1_ENTRY} is a modern installation whose API could not be found, which
     * must never be mistaken for the 0.7.x legacy facade.
     */
    static final String MODERN_MARKER = "com.aetherianartificer.townstead.persona.PersonaVoice";

    /**
     * What kind of Townstead is installed, decided from class presence alone (versions are reported,
     * never consulted). Persona safety keys off this, independently of {@code townsteadEnabled}.
     */
    public enum Installation {
        /** Not installed. */
        ABSENT,
        /** The 0.7.x facade: no Personas exist, so ordinary MCA admission applies. */
        LEGACY,
        /** API v1 is present: Personas may exist and must be recognised before any generic claim. */
        MODERN,
        /** Installed, but neither contract could be identified safely: Conversations yields to it. */
        BROKEN
    }

    private static boolean initialised;
    private static volatile Installation installation;

    private TownsteadCompat() {
    }

    /**
     * Binds Townstead if it is present and enabled. Called once from common setup, after Forge has
     * loaded every mod so {@link ModList} is authoritative, and after {@code McaBridge} because the
     * spirit capability needs an MCA village object that only {@code McaCompat} can produce.
     */
    public static synchronized void init() {
        if (initialised) {
            return;
        }
        if (!ModList.get().isLoaded(MOD_ID)) {
            initialised = true;
            installation = Installation.ABSENT;
            McaConversations.LOGGER.debug("Townstead is not installed; its conditions score 0, its "
                    + "template variables use their neutral fallbacks, and no Townstead state is read.");
            return;
        }
        initialised = true;
        installation = classify(TownsteadCompat.class.getClassLoader());
        if (!townsteadEnabled()) {
            // Content stays off (Townstead.active() reads the switch), but the read-only Persona and
            // story recognition still binds: switching optional content off must never let generic
            // dialogue speak for an authored character.
            McaConversations.LOGGER.info("Townstead is installed but the integration is switched off "
                    + "(townstead.enabled=false); its content is unavailable, and Personas and stories "
                    + "are still recognised so they keep Townstead's own interaction.");
        }
        if (installation == Installation.BROKEN) {
            McaConversations.LOGGER.warn("Townstead is installed but its API could not be identified (a "
                    + "Persona-era build without a loadable API v1 entry point). The legacy adapter is NOT "
                    + "used for it; Conversations leaves every Townstead villager on Townstead's own "
                    + "interaction. Please report this with your Townstead version.");
            return;
        }

        try {
            Class<?> implementation = Class.forName(installation == Installation.MODERN
                    ? V1_IMPLEMENTATION : LEGACY_IMPLEMENTATION);
            TownsteadBridge candidate =
                    (TownsteadBridge) implementation.getDeclaredConstructor().newInstance();
            TownsteadBridge.Holder.set(candidate);
            report(candidate);
        } catch (Throwable t) {
            McaConversations.LOGGER.error("Townstead is installed but the integration could not start; "
                    + "Townstead content stays unavailable and the rest of Conversations is "
                    + "unaffected. Please report this with your Townstead version.", t);
        }
    }

    /**
     * One adapter per runtime, chosen by the contract the installed jar actually carries: API v1 when
     * its entry point is present, the legacy facade adapter otherwise. Version strings are reported,
     * never consulted.
     */
    static String selectImplementation() {
        return classify(TownsteadCompat.class.getClassLoader()) == Installation.MODERN
                ? V1_IMPLEMENTATION : LEGACY_IMPLEMENTATION;
    }

    /** {@code initialize = false}: nothing of Townstead's runs to answer this. */
    static boolean v1Present(ClassLoader loader) {
        return classify(loader) == Installation.MODERN;
    }

    /**
     * Absent, legacy, modern or broken, from class presence only ({@code initialize = false}). Only a
     * {@link ClassNotFoundException} for the entry point counts as "no API v1", and only together with
     * the absence of the Persona marker does that mean legacy; any other failure loading the entry
     * point (a linkage error, a broken class) is {@link Installation#BROKEN}, never a licence to fall
     * back onto the legacy adapter.
     */
    static Installation classify(ClassLoader loader) {
        try {
            Class.forName(V1_ENTRY, false, loader);
            return Installation.MODERN;
        } catch (ClassNotFoundException absent) {
            try {
                Class.forName(MODERN_MARKER, false, loader);
                return Installation.BROKEN;
            } catch (ClassNotFoundException noMarker) {
                return Installation.LEGACY;
            } catch (Throwable t) {
                return Installation.BROKEN;
            }
        } catch (Throwable t) {
            return Installation.BROKEN;
        }
    }

    /**
     * What is installed. Before {@link #init()} has run (unit tests, very early startup) this is
     * {@link Installation#ABSENT} unless a test bridge was set.
     */
    public static Installation installation() {
        Installation known = installation;
        if (known != null) {
            return known;
        }
        return TownsteadBridge.Holder.get().status() == TownsteadStatus.ABSENT
                ? Installation.ABSENT
                : "api-v1".equals(TownsteadBridge.Holder.get().adapter()) ? Installation.MODERN : Installation.LEGACY;
    }

    /** One line, chosen by outcome. Never more: this runs once, and nobody wants a wall of it. */
    private static void report(TownsteadBridge bridge) {
        String version = bridge.detectedVersion();
        String generation = "api-v1".equals(bridge.adapter())
                ? "API v" + bridge.apiVersion() + " revision " + bridge.apiRevision()
                : "legacy facade, MCA root " + bridge.variant().orElse("unknown");
        switch (bridge.status()) {
            case FULL -> McaConversations.LOGGER.info(
                    "Townstead {} detected ({}); {} capabilities bound. Needs, schedules, calendar, roots, "
                            + "professions, skills, buildings, village spirit and context tags are now "
                            + "conversation state.",
                    version, generation, bridge.capabilities().size());
            case PARTIAL -> McaConversations.LOGGER.warn(
                    "Townstead {} detected ({}) but only {} of {} capabilities bound. Content needing the "
                            + "rest stays unavailable. Run '/conversations compat townstead status' to see "
                            + "which, and report it with your Townstead version. Unresolved: {}",
                    version, generation, bridge.capabilities().size(),
                    bridge.declaredCapabilities().size(), bridge.unresolvedMembers());
            case INCOMPATIBLE -> McaConversations.LOGGER.warn(
                    "Townstead {} is installed ({}) but its API could not be bound, so the integration is "
                            + "off{}. Run '/conversations compat townstead status' for details.",
                    version, generation, bridge.degradedReason().map(reason -> ": " + reason).orElse(""));
            default -> McaConversations.LOGGER.debug(
                    "Townstead bridge reported {} after binding.", bridge.status());
        }
    }

    /** Config is not loaded during unit tests or very early startup; treat that as enabled. */
    private static boolean townsteadEnabled() {
        try {
            return McaConversationsConfig.COMMON.townsteadEnabled.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Test seam: force a bridge. Production calls {@link #init()} exactly once from mod setup. */
    public static synchronized void setBridgeForTest(TownsteadBridge replacement) {
        TownsteadBridge.Holder.set(replacement);
        initialised = true;
        installation = null;
    }

    /** Test seam: force an installation kind (for example a broken modern install with no bridge). */
    public static synchronized void setInstallationForTest(Installation forced) {
        installation = forced;
    }

    /** Test seam: restore the absent-mod default. */
    public static synchronized void resetForTest() {
        TownsteadBridge.Holder.set(null);
        initialised = false;
        installation = null;
    }
}
