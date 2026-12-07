package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Haiku has no server-side fallbacks, so its requests must not ask for them (the API would refuse the call). */
class FallbacksTest {

    @Test
    void haikuGoesWithoutFallbacksOthersKeepThem() {
        assertThat(Fallbacks.headers("claude-haiku-5-5")).isEmpty();
        assertThat(Fallbacks.body("claude-haiku-5-5")).isEmpty();
        assertThat(Fallbacks.headers("claude-opus-5-5")).containsKey("anthropic-beta");
        assertThat(Fallbacks.body("claude-sonnet-5-5")).containsKey("fallbacks");
    }
}
