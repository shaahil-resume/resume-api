package com.shaahil.resumeapi.ai;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AiPropertiesTest {

    @Test
    void defaultsApplyWhenNothingIsSet() {
        AiProperties properties = new AiProperties(null, null, null);

        assertThat(properties.retrieval()).isEqualTo(new AiProperties.Retrieval(0.0, 0.0, 10, 5));
        assertThat(properties.chat()).isEqualTo(new AiProperties.Chat(0.2, 500, 10,
                Duration.ofSeconds(15), 2, Duration.ofMillis(300), null));
        assertThat(properties.prompt()).isEqualTo(new AiProperties.Prompt("v6"));
    }

    @Test
    void floorHigherThanThresholdIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Retrieval(0.6, 0.4, 10, 5))
                .withMessageContaining("floor");
    }

    @Test
    void keepTopNHigherThanTopKIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Retrieval(0.1, 0.4, 5, 8))
                .withMessageContaining("keepTopN");
    }

    @Test
    void thresholdAboveOneIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Retrieval(0.0, 1.1, 10, 5))
                .withMessageContaining("ai.retrieval.threshold");
    }

    @Test
    void temperatureAboveOneIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(1.1, 500, 10, null, null, null, null))
                .withMessageContaining("ai.chat.temperature");
    }

    @Test
    void zeroTurnCapIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(0.2, 500, 0, null, null, null, null))
                .withMessageContaining("ai.chat.turnCap");
    }

    @Test
    void nonPositiveTimeoutIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(0.2, 500, 10, Duration.ZERO, null, null, null))
                .withMessageContaining("ai.chat.timeout");
    }

    @Test
    void tooManyRetriesAreRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(0.2, 500, 10, null, 6, null, null))
                .withMessageContaining("ai.chat.maxRetries");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(0.2, 500, 10, null, -1, null, null))
                .withMessageContaining("ai.chat.maxRetries");
    }

    @Test
    void negativeRetryBackoffIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(0.2, 500, 10, null, null, Duration.ofMillis(-1), null))
                .withMessageContaining("ai.chat.retryBackoff");
    }

    @Test
    void reasoningEffortIsUnsetByDefault() {
        assertThat(new AiProperties(null, null, null).chat().reasoningEffort()).isNull();
    }

    @Test
    void reasoningEffortIsNormalised() {
        assertThat(new AiProperties.Chat(0.2, 500, 10, null, null, null, " None ").reasoningEffort())
                .isEqualTo("none");
        assertThat(new AiProperties.Chat(0.2, 500, 10, null, null, null, " ").reasoningEffort()).isNull();
    }

    @Test
    void unknownReasoningEffortIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AiProperties.Chat(0.2, 500, 10, null, null, null, "turbo"))
                .withMessageContaining("ai.chat.reasoningEffort");
    }
}
