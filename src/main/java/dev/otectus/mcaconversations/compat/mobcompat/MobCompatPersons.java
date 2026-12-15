package dev.otectus.mcaconversations.compat.mobcompat;

import net.minecraft.world.entity.Entity;

import java.util.Collection;

/**
 * MCA: Mob Compatibility's hidden persons, as far as conversation needs to know them.
 *
 * <p>Mob Compatibility gives a native NPC -- a Guard Villagers guard, a Villager Recruits recruit, a vanilla
 * Pillager, Witch or Illager, a modded Illager -- a real, hidden MCA villager as its person, so every such person
 * is an MCA villager to everything here. A guard's or a recruit's person may greet and talk like anyone in the
 * village; a raider's may not, whatever MCA's class says of it: a Pillager, a Witch or an Illager is hostile.
 * Mob Compatibility marks such a person with the scoreboard tag {@value #HOSTILE_TAG} for as long as its body's
 * role is hostile, and this is the one place that reads it.
 *
 * <p>No Mob Compatibility type is named or loaded: the tag is a string on the entity, so the check is one set
 * lookup and holds whether Mob Compatibility is installed or not. The tag is a contract between the two mods
 * ({@code MCAReputation/docs/FAMILY_COMPATIBILITY.md}, rule 8), pinned on this side by
 * {@code MobCompatPersonsTest}. Server side only: scoreboard tags are not sent to clients.
 */
public final class MobCompatPersons {

    /** Mob Compatibility's scoreboard tag on a hostile character's hidden person. */
    public static final String HOSTILE_TAG = "mcamobcompat_hostile";

    private MobCompatPersons() {
    }

    /**
     * Whether this MCA villager is the hidden person of a hostile character -- a raider's -- and so is never picked
     * to greet a player, raise something, reply in chat, glance at someone typing, join a group exchange, hear a
     * rumour, signal interest or answer an emote.
     */
    public static boolean isHostilePerson(Entity entity) {
        return entity != null && hostile(entity.getTags());
    }

    /**
     * Whether this MCA villager is either hostile OR a visual-only/suspended MobCompat proxy whose
     * native module is not currently participating socially. Preserves {@link #isHostilePerson}
     * intact for callers or tests pinned solely on {@value #HOSTILE_TAG}.
     */
    public static boolean isNonSocialPerson(Entity entity) {
        return isHostilePerson(entity) || MobCompatBridge.isSuspendedOrVisualOnly(entity);
    }

    /**
     * Whether this MCA villager (or hidden MobCompat proxy) may currently participate in direct
     * conversation / Chat Mode parley. Hostile raiders cannot, except while calmly surrendered
     * under MobCompat 0.4.0's surrender mechanic; ambient village systems still consult
     * {@link #isHostilePerson} / {@link #isNonSocialPerson}.
     */
    public static boolean isTalkablePerson(Entity entity) {
        if (entity == null) {
            return false;
        }
        return !isNonSocialPerson(entity) || MobCompatBridge.isCalmlySurrendered(entity);
    }

    /** The pure half of {@link #isHostilePerson}: whether these scoreboard tags mark a hostile character's person. */
    static boolean hostile(Collection<String> tags) {
        return tags != null && tags.contains(HOSTILE_TAG);
    }
}
