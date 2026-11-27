package com.tinyclass.storage;

import com.tinyclass.common.api.ApiException;
import com.tinyclass.common.audit.AuditEvent;
import com.tinyclass.common.audit.AuditEventRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class FileDeletionService {
    private static final String REFERENCES = """
            with candidate as (select cast(? as uuid) as id),
                 game_documents as (
                    select content as document from learning_games where teacher_id = ?
                    union all
                    select snapshot from game_assignments where teacher_id = ?
                    union all
                    select snapshot from game_attempts where is_preview and created_by = ?
                 )
            select exists (
                select 1 from candidate f where
                    exists (select 1 from classes where cover_file_id = f.id)
                    or exists (select 1 from students where avatar_file_id = f.id)
                    or exists (select 1 from courses where cover_file_id = f.id)
                    or exists (select 1 from lesson_blocks where file_id = f.id)
                    or exists (select 1 from student_note_attachments where file_id = f.id)
                    or exists (select 1 from submission_attachments where file_id = f.id)
                    or exists (select 1 from submissions where feedback_audio_file_id = f.id)
                    or exists (select 1 from game_documents where
                        jsonb_path_exists(document, 'lax $.** ?
                          (@.imageFileId == $file || @.audioFileId == $file || @.instructionAudioFileId == $file)',
                          jsonb_build_object('file', f.id::text)))
            )
            """;

    private final StoredFileRepository files;
    private final StorageConnectionRepository connections;
    private final DatabaseStorageAdapter local;
    private final AuditEventRepository audit;
    private final JdbcTemplate jdbc;

    public FileDeletionService(StoredFileRepository files, StorageConnectionRepository connections,
            DatabaseStorageAdapter local, AuditEventRepository audit, JdbcTemplate jdbc) {
        this.files = files;
        this.connections = connections;
        this.local = local;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Transactional
    public void delete(UUID actor, UUID id, long version, String trace) {
        var file = files.lockOwned(id, actor).orElseThrow(FileDeletionService::missing);
        var connection = connections.findByIdAndTeacherId(file.getStorageConnectionId(), actor)
                .orElseThrow(FileDeletionService::missing);
        if ("DELETED".equals(file.getStatus())) return;
        if (!Objects.equals(file.getVersion(), version)) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Tệp đã thay đổi. Vui lòng tải lại trước khi xóa.");
        }
        if ("UPLOADING".equals(file.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "FILE_UPLOADING", "Chờ tải tệp xong trước khi xóa.");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject(REFERENCES, Boolean.class, id, actor, actor, actor))) {
            throw new ApiException(HttpStatus.CONFLICT, "FILE_IN_USE", "Tệp đang được dùng trong hồ sơ, học liệu hoặc trò chơi.");
        }
        if ("LOCAL".equals(connection.getProvider())) local.deleteChunks(id);
        file.delete();
        jdbc.update("""
                insert into file_deletion_journal(file_id, storage_connection_id, storage_key, provider)
                values (?, ?, ?, ?) on conflict (file_id) do nothing
                """, id, connection.getId(), file.getStorageKey(), connection.getProvider());
        audit.save(new AuditEvent(actor, "FILE_DELETED", "FILE", id, Map.of("purpose", file.getPurpose()), null, trace));
    }

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy tệp.");
    }
}
