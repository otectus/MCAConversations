package dev.otectus.mcaconversations.compat.vampirism;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Regression test for MC-008: VampirismBinding.unwrapResult handles Optional, LazyOptional, and direct attachments. */
class VampirismBindingUnwrapTest {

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
        assertNull(VampirismBinding.unwrapResult(null));
        assertNull(VampirismBinding.unwrapResult(Optional.empty()));
        assertSame(direct, VampirismBinding.unwrapResult(Optional.of(direct)));
        assertNull(VampirismBinding.unwrapResult(new FakeLazyOptional(null)));
        assertSame(direct, VampirismBinding.unwrapResult(new FakeLazyOptional(direct)));
        assertSame(direct, VampirismBinding.unwrapResult(direct));
    }
}
