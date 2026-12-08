package com.shaahil.resumeapi.ai.chat;

import com.shaahil.resumeapi.ai.AiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiChatOptions;

import static org.assertj.core.api.Assertions.assertThat;

class ChatClientAnswerStreamerOptionsTest {

    @Test
    void withoutReasoningEffortTheRequestUsesMaxTokensOnly() {
        AiProperties.Chat chat = new AiProperties.Chat(0.2, 500, null, null, null, null, null);

        OpenAiChatOptions options = ChatClientAnswerStreamer.options(chat).build();

        assertThat(options.getTemperature()).isEqualTo(0.2);
        assertThat(options.getMaxTokens()).isEqualTo(500);
        assertThat(options.getMaxCompletionTokens()).isNull();
        assertThat(options.getReasoningEffort()).isNull();
    }

    @Test
    void withReasoningEffortTheRequestUsesMaxCompletionTokensAndTheEffort() {
        AiProperties.Chat chat = new AiProperties.Chat(0.2, 500, null, null, null, null, "none");

        OpenAiChatOptions options = ChatClientAnswerStreamer.options(chat).build();

        assertThat(options.getTemperature()).isEqualTo(0.2);
        assertThat(options.getMaxTokens()).isNull();
        assertThat(options.getMaxCompletionTokens()).isEqualTo(500);
        assertThat(options.getReasoningEffort()).isEqualTo("none");
    }
}
