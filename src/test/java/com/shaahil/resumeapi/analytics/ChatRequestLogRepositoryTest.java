package com.shaahil.resumeapi.analytics;

import com.shaahil.resumeapi.PostgresTestContainerConfig;
import com.shaahil.resumeapi.ai.ChatCompleted;
import com.shaahil.resumeapi.ai.ChatOutcome;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ChatRequestLogRepositoryTest extends PostgresTestContainerConfig {

    @Autowired
    private ChatRequestLogRepository repository;

    private static ChatRequestLog row(String occurredAt) {
        return ChatRequestLog.from(new ChatCompleted(Instant.parse(occurredAt), ChatOutcome.ANSWERED,
                0.4, 5, 900, 0, "v6", 2400, 80, "gpt-6-luna"), null);
    }

    @Test
    void deleteOlderThanRemovesOnlyRowsBeforeTheCutoff() {
        repository.save(row("2026-08-01T00:00:00Z"));
        repository.save(row("2026-09-01T00:00:00Z"));
        repository.saveAndFlush(row("2026-12-01T00:00:00Z"));

        int deleted = repository.deleteOlderThan(Instant.parse("2026-10-01T00:00:00Z"));

        assertThat(deleted).isEqualTo(2);
        assertThat(repository.findAll()).extracting(ChatRequestLog::getOccurredAt)
                .containsExactly(Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void theModelNameIsStoredWithTheRow() {
        ChatRequestLog saved = repository.saveAndFlush(row("2026-12-01T00:00:00Z"));

        assertThat(repository.findById(saved.getId()).orElseThrow().getModel()).isEqualTo("gpt-6-luna");
    }
}
