package dev.otectus.mcaconversations.compat.werewolves;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Regression test for MC-008: WerewolvesBinding.unwrapResult handles Optional, LazyOptional, and direct attachments. */
class WerewolvesBindingUnwrapTest {

    public static final class FakeLazyOptional {
        private final Object value;

        FakeLazyOptional(Object value) {
            this.value = value;
        }

        public Optional<Object> resolve() {
            return Optional.ofNullable(value);
        }
    }

    public static final class DirectHandler {
    }

    @Test
    void unwrapResultHandlesNullOptionalLazyOptionalAndDirectInstance() {
        DirectHandler direct = new DirectHandler();
        assertNull(WerewolvesBinding.unwrapResult(null));
        assertNull(WerewolvesBinding.unwrapResult(Optional.empty()));
        assertSame(direct, WerewolvesBinding.unwrapResult(Optional.of(direct)));
        assertNull(WerewolvesBinding.unwrapResult(new FakeLazyOptional(null)));
        assertSame(direct, WerewolvesBinding.unwrapResult(new FakeLazyOptional(direct)));
        assertSame(direct, WerewolvesBinding.unwrapResult(direct));
    }
}
