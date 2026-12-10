package com.shaahil.resumeapi.ai.chat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChatEventTest {

    @Test
    void suggestionsAreAJsonArrayOfStrings() {
        ChatEvent event = ChatEvent.suggestions(List.of("Where are you based?", "What's your stack?"));

        assertThat(event.type()).isEqualTo("suggestions");
        assertThat(event.data()).isEqualTo("[\"Where are you based?\",\"What's your stack?\"]");
    }

    @Test
    void suggestionsEscapeQuotesAndBackslashes() {
        ChatEvent event = ChatEvent.suggestions(List.of("Say \"hi\" or C:\\path?"));

        assertThat(event.data()).isEqualTo("[\"Say \\\"hi\\\" or C:\\\\path?\"]");
    }
}
