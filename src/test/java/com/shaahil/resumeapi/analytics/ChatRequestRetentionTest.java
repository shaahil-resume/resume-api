package com.shaahil.resumeapi.analytics;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatRequestRetentionTest {

    private final ChatRequestLogRepository repository = mock(ChatRequestLogRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-09T03:30:00Z"), ZoneOffset.UTC);

    @Test
    void deletesRowsOlderThanTheConfiguredNumberOfDays() {
        new ChatRequestRetention(repository, new AnalyticsRetentionProperties(30), clock).purge();

        verify(repository).deleteOlderThan(Instant.parse("2026-11-09T03:30:00Z"));
    }

    @Test
    void defaultsToNinetyDays() {
        assertThat(new AnalyticsRetentionProperties(null).days()).isEqualTo(90);
        new ChatRequestRetention(repository, new AnalyticsRetentionProperties(null), clock).purge();

        verify(repository).deleteOlderThan(Instant.parse("2026-09-10T03:30:00Z"));
    }

    @Test
    void rejectsAPeriodShorterThanOneDay() {
        assertThatThrownBy(() -> new AnalyticsRetentionProperties(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("analytics.retention.days");
    }

    @Test
    void aDatabaseFailureIsSwallowedSoTheScheduleKeepsRunning() {
        when(repository.deleteOlderThan(any())).thenThrow(new IllegalStateException("database down"));

        assertThatCode(() -> new ChatRequestRetention(repository, new AnalyticsRetentionProperties(30), clock).purge())
                .doesNotThrowAnyException();
    }
}
