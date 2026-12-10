package com.shaahil.resumeapi.analytics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface ChatRequestLogRepository extends JpaRepository<ChatRequestLog, Long> {

    /** Deletes every row that finished before the cutoff and returns how many were removed. */
    @Modifying
    @Query("delete from ChatRequestLog l where l.occurredAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
