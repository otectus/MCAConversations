package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TownsteadCompatClassifyTest {

    /** Resolves nothing Townstead's; throws a linkage error for the names in {@code broken}. */
    private static ClassLoader loader(Set<String> broken) {
        return new ClassLoader(TownsteadCompatClassifyTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (broken.contains(name)) {
                    throw new NoClassDefFoundError(name.replace('.', '/'));
                }
                if (name.startsWith("com.aetherianartificer.")) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };
    }

    @Test
    void noEntryPointAndNoPersonaMarkerIsTheLegacyFacade() {
        assertEquals(TownsteadCompat.Installation.LEGACY, TownsteadCompat.classify(loader(Set.of())));
    }

    @Test
    void anEntryPointThatFailsToLinkIsBrokenNotLegacy() {
        assertEquals(TownsteadCompat.Installation.BROKEN,
                TownsteadCompat.classify(loader(Set.of(TownsteadCompat.V1_ENTRY))));
    }

    @Test
    void aMissingEntryPointBesideAPersonaMarkerIsBroken() {
        assertEquals(TownsteadCompat.Installation.BROKEN,
                TownsteadCompat.classify(loader(Set.of(TownsteadCompat.MODERN_MARKER))));
    }
}
