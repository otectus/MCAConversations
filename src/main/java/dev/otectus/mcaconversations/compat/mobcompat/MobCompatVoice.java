package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.locale.VariantPools;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Remaps generic chat-mode phrase families ({@code chatmode.hail.*}, {@code chatmode.farewell.*},
 * {@code chatmode.attentive}, {@code chatmode.confused}, etc.) to authentic species- and role-voiced
 * keys for {@code MCA: Mob Compatibility} characters.
 *
 * <p>Resolution priority:
 * <ol>
 *   <li>Sub-role override ({@code chatmode.mobcompat.role.<subrole>.<suffix>})</li>
 *   <li>Species pool ({@code chatmode.mobcompat.<species>.<suffix>})</li>
 *   <li>Original {@code basePhrase} fallback</li>
 * </ol>
 */
public final class MobCompatVoice {

    private MobCompatVoice() {
    }

    /** Live entity helper: remaps {@code basePhrase} when MobCompat voice is enabled and a pool exists. */
    public static String phrase(String basePhrase, Entity villager) {
        if (villager == null || basePhrase == null || !McaConversationsConfig.mobCompatVoicesEnabled()) {
            return basePhrase;
        }
        Optional<MobCompatProfile> profile = MobCompatResolver.profileOf(villager);
        if (profile.isEmpty() || !MobCompatResolver.isFamilyVoicesEnabled(profile.get().species())) {
            return basePhrase;
        }
        return remapPhrase(basePhrase, profile.get(), VariantPools::hasKey);
    }

    /** Pure voice lookup seam for tests. */
    public static String remapPhrase(String basePhrase, MobCompatProfile profile, Predicate<String> langKeyExists) {
        if (basePhrase == null || profile == null || langKeyExists == null) {
            return basePhrase;
        }
        if (!basePhrase.startsWith("chatmode.")
                || basePhrase.startsWith("chatmode.mobcompat.")
                || "chatmode.babble".equals(basePhrase)
                || basePhrase.contains(".toddler")) {
            return basePhrase;
        }
        String suffix = basePhrase.substring("chatmode.".length());
        List<String> suffixes = fallbackSuffixChain(suffix);

        String rolePrefix = "chatmode.mobcompat.role." + profile.subRole().id() + ".";
        for (String candidateSuffix : suffixes) {
            String candidate = rolePrefix + candidateSuffix;
            if (langKeyExists.test("dialogue." + candidate)) {
                return candidate;
            }
        }

        String speciesPrefix = "chatmode.mobcompat." + profile.species().id() + ".";
        for (String candidateSuffix : suffixes) {
            String candidate = speciesPrefix + candidateSuffix;
            if (langKeyExists.test("dialogue." + candidate)) {
                return candidate;
            }
        }
        return basePhrase;
    }

    /**
     * Maps finer relationship bands to sibling pools if a species does not author an individual
     * {@code recognized}, {@code respected_stranger}, or {@code confidant} pool, while keeping
     * intimate family/spouse greetings untouched so marriage/parent lines fall back to MCA family voice.
     */
    private static List<String> fallbackSuffixChain(String suffix) {
        List<String> chain = new ArrayList<>(3);
        chain.add(suffix);
        switch (suffix) {
            case "hail.recognized", "hail.respected_stranger" -> chain.add("hail.stranger");
            case "hail.confidant" -> chain.add("hail.friend");
            case "hail" -> chain.add("hail.acquaintance");
            default -> {
            }
        }
        return chain;
    }
}
