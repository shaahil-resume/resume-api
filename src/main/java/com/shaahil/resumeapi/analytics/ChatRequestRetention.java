package com.shaahil.resumeapi.analytics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Deletes chat request rows older than the retention period. The rows hold no question, answer
 * or visitor address, so this is housekeeping rather than a privacy fix, but the privacy notice
 * promises a limit and this keeps the promise.
 */
@Component
public class ChatRequestRetention {

    private static final Logger log = LoggerFactory.getLogger(ChatRequestRetention.class);

    private final ChatRequestLogRepository repository;
    private final AnalyticsRetentionProperties properties;
    private final Clock clock;

    public ChatRequestRetention(ChatRequestLogRepository repository, AnalyticsRetentionProperties properties,
                                Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** Runs daily at 03:30 server time; the cron can be changed with analytics.retention.cron. */
    @Scheduled(cron = "${analytics.retention.cron:0 30 3 * * *}")
    @Transactional
    public void purge() {
        try {
            Instant cutoff = clock.instant().minus(Duration.ofDays(properties.days()));
            int deleted = repository.deleteOlderThan(cutoff);
            log.info("chat request retention days={} deleted={}", properties.days(), deleted);
        } catch (RuntimeException exception) {
            log.warn("chat request retention failed errorType={}", exception.getClass().getSimpleName());
        }
    }
}
