package com.tinyclass.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.io.IOException;
import java.util.UUID;

@Configuration(proxyBeanMethods = false)
class DriveFileDeletion {
    private static final Logger log = LoggerFactory.getLogger(DriveFileDeletion.class);
    private final JdbcTemplate jdbc;
    private final StorageAdapters adapters;

    DriveFileDeletion(JdbcTemplate jdbc, StorageAdapters adapters) {
        this.jdbc = jdbc;
        this.adapters = adapters;
    }

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler driveFileDeletionScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("drive-file-deletion-");
        return scheduler;
    }

    @Scheduled(fixedDelay = 5000, scheduler = "driveFileDeletionScheduler")
    void process() {
        // A lease prevents duplicate claims and releases after a process interruption.
        var claims = jdbc.query("""
                with due as (
                    select j.file_id
                      from file_deletion_journal j
                      join storage_connections s on s.id = j.storage_connection_id
                     where j.provider = 'GOOGLE_DRIVE' and j.remote_deleted_at is null
                       and j.next_attempt_at <= now() and s.status = 'CONNECTED'
                     order by j.next_attempt_at, j.file_id
                     limit 1 for update of j skip locked
                )
                update file_deletion_journal j
                   set attempts = attempts + 1, next_attempt_at = now() + interval '2 minutes'
                  from due where j.file_id = due.file_id
                returning j.file_id, j.storage_connection_id, j.storage_key, j.attempts
                """, (row, index) -> new Claim(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getString(3), row.getLong(4)));
        if (claims.isEmpty()) return;
        var claim = claims.getFirst();
        try {
            adapters.require("GOOGLE_DRIVE").delete(claim.connectionId(), claim.storageKey());
        } catch (IOException | RuntimeException failure) {
            long retrySeconds = Math.min(3600L, 30L << Math.min(7, claim.attempt() - 1));
            jdbc.update("""
                    update file_deletion_journal set next_attempt_at = now() + ? * interval '1 second'
                     where file_id = ? and attempts = ? and remote_deleted_at is null
                    """, retrySeconds, claim.id(), claim.attempt());
            log.warn("Drive deletion for file {} will retry after attempt {}", claim.id(), claim.attempt());
            return;
        }
        jdbc.update("""
                update file_deletion_journal set remote_deleted_at = now()
                 where file_id = ? and attempts = ? and remote_deleted_at is null
                """, claim.id(), claim.attempt());
    }

    private record Claim(UUID id, UUID connectionId, String storageKey, long attempt) {}
}
