package com.shaahil.resumeapi.analytics;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How long chat request rows are kept. Older rows are deleted by a daily job.
 *
 * @param days how many days of rows to keep, at least 1; defaults to 90
 */
@ConfigurationProperties(prefix = "analytics.retention")
public record AnalyticsRetentionProperties(Integer days) {

    public AnalyticsRetentionProperties {
        days = days == null ? 90 : days;

        if (days < 1) {
            throw new IllegalArgumentException("analytics.retention.days must be at least 1: " + days);
        }
    }
}
