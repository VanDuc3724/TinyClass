package com.tinyclass.family;

import com.tinyclass.auth.UserAccountRepository;
import com.tinyclass.classes.Student;
import com.tinyclass.classes.StudentRepository;
import com.tinyclass.common.api.ApiException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ChildPrivacyService {
    public static final String NOTICE_VERSION = "2026-11-26.1";
    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate jdbc;
    private final StudentRepository students;
    private final StudentGuardianRepository guardians;
    private final UserAccountRepository users;

    public ChildPrivacyService(JdbcTemplate jdbc, StudentRepository students,
            StudentGuardianRepository guardians, UserAccountRepository users) {
        this.jdbc = jdbc;
        this.students = students;
        this.guardians = guardians;
        this.users = users;
    }

    public record ConsentInput(@Size(max = 32) String noticeVersion, Boolean representativeConsented,
            LocalDate birthDate, Boolean childConfirmed, Boolean photosAllowed, Boolean videosAllowed) {}
    public record Notice(String version, String teacherName, String teacherEmail, Boolean childConsentRequired) {}
    public record Consent(String version, String decision, boolean photosAllowed, boolean videosAllowed, Instant at) {}
    public record DeletionRequest(UUID id, Instant requestedAt, String resolution, String response) {}
    public record Resolution(@NotBlank String resolution, @NotBlank @Size(max = 1000) String response) {}
    public record Status(Notice notice, Consent consent, List<DeletionRequest> deletionRequests) {}
    public record ClassHistory(String name, String status, OffsetDateTime joinedAt, OffsetDateTime endedAt) {}
    public record AttendanceEntry(String title, OffsetDateTime startsAt, String status, String familyNote) {}
    public record LearningProgress(String assignment, String lesson, String status,
            OffsetDateTime firstOpenedAt, OffsetDateTime completedAt) {}
    public record SubmissionEntry(String assignment, String textResponse, String status,
            OffsetDateTime submittedAt, String feedbackText) {}
    public record SharedNote(String title, String body, LocalDate observedOn, OffsetDateTime sharedAt) {}
    public record CompletedGame(String title, OffsetDateTime completedAt, int stars,
            int correctCount, int wrongCount, int hintCount) {}
    public record ConsentHistory(String noticeVersion, String decision, String ageSource,
            boolean childConsentRequired, boolean childConfirmed, boolean photosAllowed, boolean videosAllowed,
            OffsetDateTime createdAt) {}
    public record Export(Instant exportedAt, UUID childId, String fullName, String preferredName, LocalDate birthDate,
            List<ClassHistory> classes, List<AttendanceEntry> attendance, List<LearningProgress> learningProgress,
            List<SubmissionEntry> submissions, List<SharedNote> sharedNotes, List<CompletedGame> completedGames,
            List<ConsentHistory> consentHistory) {}

    Notice notice(Student student) {
        var teacher = users.findById(student.getTeacherId()).orElseThrow(ChildPrivacyService::missing);
        var birthDate = student.getBirthDate();
        return new Notice(NOTICE_VERSION, teacher.getDisplayName(), teacher.getEmail(),
                birthDate == null ? null : sevenOrOlder(birthDate));
    }

    void record(Student student, UUID link, ConsentInput input) {
        if (input == null || !NOTICE_VERSION.equals(input.noticeVersion()) || !Boolean.TRUE.equals(input.representativeConsented())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PRIVACY_CONSENT_REQUIRED",
                    "Đọc thông báo hiện hành và xác nhận sự đồng ý của người đại diện trước khi tiếp tục.");
        }
        var birthDate = student.getBirthDate();
        boolean declared = birthDate == null;
        if (declared) {
            birthDate = input.birthDate();
            var today = LocalDate.now(SCHOOL_ZONE);
            if (birthDate == null || birthDate.isAfter(today) || birthDate.isBefore(today.minusYears(18))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "BIRTH_DATE_REQUIRED", "Xác nhận ngày sinh hợp lệ của bé.");
            }
        }
        boolean needsChildConsent = sevenOrOlder(birthDate);
        if (needsChildConsent && !Boolean.TRUE.equals(input.childConfirmed())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CHILD_CONSENT_REQUIRED", "Cần ghi nhận sự đồng ý của bé từ đủ 7 tuổi.");
        }
        if (declared) student.recordBirthDate(birthDate);
        jdbc.update("""
                INSERT INTO child_privacy_events(guardian_link_id, notice_version, decision, age_source,
                    child_consent_required, child_confirmed, photos_allowed, videos_allowed)
                VALUES (?, ?, 'ACCEPTED', ?, ?, ?, ?, ?)
                """, link, NOTICE_VERSION, declared ? "GUARDIAN_DECLARATION" : "PROFILE",
                needsChildConsent, needsChildConsent, Boolean.TRUE.equals(input.photosAllowed()), Boolean.TRUE.equals(input.videosAllowed()));
    }

    @Transactional(readOnly = true)
    public Status status(UUID parent, UUID child) {
        var link = activeLink(parent, child);
        return new Status(notice(students.findById(child).orElseThrow(ChildPrivacyService::missing)),
                consent(link.getId()), requests(link.getId()));
    }

    @Transactional
    public Status update(UUID parent, UUID child, ConsentInput input) {
        var student = lockStudent(child);
        var link = activeLink(parent, child);
        record(student, link.getId(), input);
        return new Status(notice(student), consent(link.getId()), requests(link.getId()));
    }

    @Transactional
    public void withdraw(UUID parent, UUID child) {
        var student = lockStudent(child);
        var link = activeLink(parent, child);
        jdbc.update("""
                INSERT INTO child_privacy_events(guardian_link_id, notice_version, decision, age_source,
                    child_consent_required, child_confirmed, photos_allowed, videos_allowed)
                VALUES (?, ?, 'WITHDRAWN', 'PROFILE', ?, false, false, false)
                """, link.getId(), NOTICE_VERSION, student.getBirthDate() != null && sevenOrOlder(student.getBirthDate()));
        link.revoke();
    }

    public void restrictSubmissionMedia(UUID parent, UUID child, Set<String> responseTypes) {
        if (!responseTypes.contains("IMAGE") && !responseTypes.contains("VIDEO")) return;
        var allowed = jdbc.query("""
                SELECT e.photos_allowed, e.videos_allowed FROM student_guardians g
                JOIN students s ON s.id = g.student_id
                CROSS JOIN LATERAL (
                    SELECT * FROM child_privacy_events WHERE guardian_link_id = g.id ORDER BY created_at DESC, id DESC LIMIT 1
                ) e
                WHERE g.guardian_user_id = ? AND g.student_id = ? AND g.status = 'ACTIVE'
                  AND e.decision = 'ACCEPTED' AND e.notice_version = ? AND s.birth_date IS NOT NULL
                  AND (e.child_confirmed OR s.birth_date + interval '7 years' > (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date)
                """, (row, index) -> List.of(row.getBoolean(1), row.getBoolean(2)), parent, child, NOTICE_VERSION)
                .stream().findFirst().orElse(List.of(false, false));
        if (!allowed.get(0)) responseTypes.remove("IMAGE");
        if (!allowed.get(1)) responseTypes.remove("VIDEO");
    }

    @Transactional
    public DeletionRequest requestDeletion(UUID parent, UUID child) {
        lockStudent(child);
        var link = activeLink(parent, child);
        jdbc.update("""
                INSERT INTO child_deletion_requests(guardian_link_id) VALUES (?)
                ON CONFLICT (guardian_link_id) WHERE resolved_at IS NULL DO NOTHING
                """, link.getId());
        return requests(link.getId()).stream().filter(request -> request.resolution() == null).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<DeletionRequest> teacherRequests(UUID teacher, UUID child) {
        students.findByIdAndTeacherId(child, teacher).orElseThrow(ChildPrivacyService::missing);
        return jdbc.query("""
                SELECT d.id, d.requested_at, d.resolution, d.response
                FROM child_deletion_requests d JOIN student_guardians g ON g.id = d.guardian_link_id
                WHERE g.student_id = ? ORDER BY d.requested_at DESC, d.id
                """, (row, index) -> new DeletionRequest(row.getObject("id", UUID.class),
                row.getTimestamp("requested_at").toInstant(), row.getString("resolution"), row.getString("response")), child);
    }

    @Transactional
    public boolean resolve(UUID teacher, UUID child, UUID requestId, Resolution input) {
        students.lockOwned(child, teacher).orElseThrow(ChildPrivacyService::missing);
        if (!List.of("COMPLETED", "DECLINED").contains(input.resolution())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESOLUTION", "Chọn kết quả xử lý yêu cầu xóa.");
        }
        return jdbc.update("""
                UPDATE child_deletion_requests d SET resolved_at = clock_timestamp(), resolution = ?, response = ?
                FROM student_guardians g WHERE g.id = d.guardian_link_id AND g.student_id = ? AND d.id = ? AND d.resolved_at IS NULL
                """, input.resolution(), input.response().strip(), child, requestId) == 1;
    }

    @Transactional(readOnly = true)
    public Export export(UUID parent, UUID child) {
        var link = activeLink(parent, child);
        var student = students.findById(child).orElseThrow(ChildPrivacyService::missing);
        return new Export(Instant.now(), child, student.getFullName(), student.getPreferredName(), student.getBirthDate(),
                jdbc.query("""
                        SELECT c.name, e.status, e.joined_at, e.ended_at FROM class_enrollments e
                        JOIN classes c ON c.id = e.class_id WHERE e.student_id = ? ORDER BY e.joined_at, e.id
                        """, DataClassRowMapper.newInstance(ClassHistory.class), child),
                jdbc.query("""
                        SELECT s.title, s.starts_at, a.status, a.family_note FROM attendance_records a
                        JOIN class_sessions s ON s.id = a.session_id
                        WHERE a.student_id = ? AND a.status <> 'UNMARKED' ORDER BY s.starts_at, a.id
                        """, DataClassRowMapper.newInstance(AttendanceEntry.class), child),
                jdbc.query("""
                        SELECT a.title AS assignment, l.title AS lesson, p.status, p.first_opened_at, p.completed_at
                        FROM student_progress p JOIN assignment_items i ON i.id = p.assignment_item_id
                        JOIN assignments a ON a.id = i.assignment_id JOIN lessons l ON l.id = i.lesson_id
                        WHERE p.student_id = ? ORDER BY p.first_opened_at, p.id
                        """, DataClassRowMapper.newInstance(LearningProgress.class), child),
                jdbc.query("""
                        SELECT a.title AS assignment, s.text_response, s.status, s.submitted_at, s.feedback_text
                        FROM submissions s JOIN assignment_items i ON i.id = s.assignment_item_id
                        JOIN assignments a ON a.id = i.assignment_id
                        WHERE s.student_id = ? AND (s.status <> 'DRAFT' OR s.submitted_by = ?)
                        ORDER BY s.created_at, s.id
                        """, DataClassRowMapper.newInstance(SubmissionEntry.class), child, parent),
                jdbc.query("""
                        SELECT title, body, observed_on, shared_at FROM student_notes
                        WHERE student_id = ? AND visibility = 'SHARED' AND archived_at IS NULL ORDER BY observed_on, id
                        """, DataClassRowMapper.newInstance(SharedNote.class), child),
                jdbc.query("""
                        SELECT g.title, a.completed_at, a.stars, a.correct_count, a.wrong_count, a.hint_count
                        FROM game_attempts a JOIN game_assignments g ON g.id = a.game_assignment_id
                        WHERE a.student_id = ? AND a.status = 'COMPLETED' ORDER BY a.completed_at, a.id
                        """, DataClassRowMapper.newInstance(CompletedGame.class), child),
                jdbc.query("""
                        SELECT notice_version, decision, age_source, child_consent_required, child_confirmed,
                            photos_allowed, videos_allowed, created_at
                        FROM child_privacy_events WHERE guardian_link_id = ? ORDER BY created_at, id
                        """, DataClassRowMapper.newInstance(ConsentHistory.class), link.getId()));
    }

    private Consent consent(UUID link) {
        return jdbc.query("""
                SELECT notice_version, decision, photos_allowed, videos_allowed, created_at
                FROM child_privacy_events WHERE guardian_link_id = ? ORDER BY created_at DESC, id DESC LIMIT 1
                """, (row, index) -> new Consent(row.getString("notice_version"), row.getString("decision"),
                row.getBoolean("photos_allowed"), row.getBoolean("videos_allowed"),
                row.getTimestamp("created_at").toInstant()), link).stream().findFirst().orElse(null);
    }

    private List<DeletionRequest> requests(UUID link) {
        return jdbc.query("""
                SELECT id, requested_at, resolution, response FROM child_deletion_requests
                WHERE guardian_link_id = ? ORDER BY requested_at DESC, id
                """, (row, index) -> new DeletionRequest(row.getObject("id", UUID.class),
                row.getTimestamp("requested_at").toInstant(), row.getString("resolution"), row.getString("response")), link);
    }

    private StudentGuardian activeLink(UUID parent, UUID child) {
        users.findById(parent).filter(user -> "PARENT".equals(user.getRole()) && "ACTIVE".equals(user.getStatus()))
                .filter(user -> user.getEmailVerifiedAt() != null)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "EMAIL_VERIFICATION_REQUIRED", "Xác minh email để quản lý dữ liệu của bé."));
        return guardians.findByStudentIdAndGuardianUserId(child, parent)
                .filter(link -> "ACTIVE".equals(link.getStatus())).orElseThrow(ChildPrivacyService::missing);
    }

    private Student lockStudent(UUID child) {
        return jdbc.query("SELECT teacher_id FROM students WHERE id = ?", (row, index) -> row.getObject(1, UUID.class), child)
                .stream().findFirst().flatMap(teacher -> students.lockOwned(child, teacher)).orElseThrow(ChildPrivacyService::missing);
    }

    private static boolean sevenOrOlder(LocalDate birthDate) {
        return !LocalDate.now(SCHOOL_ZONE).isBefore(birthDate.plusYears(7));
    }

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy dữ liệu.");
    }
}
