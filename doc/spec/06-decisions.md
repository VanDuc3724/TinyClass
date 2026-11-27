# TinyClass — Sổ quyết định và những mục còn cần chốt

Cập nhật ngày 18/11/2026. Các lựa chọn dựa trên xác nhận của người dùng và [các dòng XN-01 đến XN-20](../01-mo-ta-he-thong.md#s01).

## 1. Yêu cầu đã xác nhận

- Tên chính thức TinyClass; một giáo viên cá nhân dạy trẻ mầm non tại nhà.
- Có nhiều lớp; giáo viên đăng bài/video/tài liệu theo chủ đề hoặc khóa học.
- React và Spring Boot ở các thư mục frontend/backend riêng.
- Phụ huynh có tài khoản liên kết hồ sơ bé; đăng nhập/đăng ký email/mật khẩu và Google.
- Upload trực tiếp, chọn máy chủ hoặc Drive cá nhân; giáo viên quyết định quyền tải học liệu.
- Bé rời lớp không còn quyền xem bài/khóa cấp từ lớp đó.
- Cần thiết kế cách tính/thu phí linh hoạt, có theo buổi và trọn khóa thu trước; chính sách cụ thể còn cần chốt.
- Viết tài liệu trước khi làm tính năng; bộ spec và plan được đặt trong `doc/spec/` và `doc/plan/`.
- Ngày 02/11/2026: tạm thời chưa cần quản lý học bù; TC-018 chỉ triển khai điểm danh. Khi xem lại học bù cần ưu tiên nhu cầu lịch cô có dạy, không mặc định theo kế hoạch bù từng bé.
- Ngày 04/11/2026: người dùng chọn tối ưu việc mở tệp sau khi được nêu đánh đổi quyền riêng tư. Response tệp chuyển từ `private, no-store` sang `private, no-cache` kèm ETag SHA-256: trình duyệt có thể giữ bản sao trên máy, nhưng mỗi lần mở vẫn kiểm tra phiên và quyền hiện tại, chỉ nhận 304 khi còn quyền. Đăng xuất gửi `Clear-Site-Data: "cache"` để xóa bản sao trên máy dùng chung (trình duyệt chỉ áp dụng trên HTTPS hoặc localhost). Ảnh hưởng: FileController, AuthController, [spec học liệu](03-content-and-learning.md), [OpenAPI](openapi.yaml) và test LocalStorage/StudentNote/AccountsAndClasses.
- Ngày 04/11/2026: người dùng chọn lưu nội dung tệp trong database thay cho thư mục trên ổ đĩa, bỏ quyết định cũ "không đưa byte vào cột BLOB". V19 thêm `file_chunks` (BYTEA khối 1 MiB, không nén lại vì media đã nén) cạnh metadata; kho vẫn là LOCAL "Máy chủ TinyClass", chỉ đổi nơi giữ byte. Byte và READY commit cùng giao dịch nên upload lỗi không để lại phần dở; Range chỉ đọc các khối cần. Một bản sao lưu PostgreSQL chứa đủ dữ liệu; đổi lại database lớn theo dung lượng tệp (quota 5 GiB) và sao lưu/khôi phục lâu hơn. Tệp cũ trong thư mục upload được nhập lúc khởi động khi khớp kích thước và SHA-256; thư mục chỉ được đọc. Ảnh hưởng: DatabaseStorageAdapter, LegacyUploadImporter, FileService, cấu hình `TINYCLASS_UPLOAD_ROOT`, [spec học liệu](03-content-and-learning.md), [mô tả hệ thống](../01-mo-ta-he-thong.md), [hướng dẫn LOCAL](../08-hoc-lieu-local.md) và test LocalStorage/Migration.
- Ngày 05/11/2026: người dùng chọn hiện điểm danh ngay trên lịch học của gia đình, bỏ trang "Điểm danh của bé". Lịch tuần xếp buổi theo cột ngày; thẻ buổi có trạng thái, lời nhắn của cô và lịch sử điểm danh. Q-08 vẫn giữ: kết quả của lớp bé đã rời hiện ở đúng ngày dù buổi không còn trong lịch; thu hồi liên kết chặn cả hai. API điểm danh gia đình không đổi; đường dẫn cũ chuyển về lịch. Đánh đổi: xem lịch sử dài phải chuyển từng tuần thay vì chọn khoảng 93 ngày. Trang tra cứu điểm danh của cô giữ nguyên. Ảnh hưởng: SchedulePages/ScheduleParts, menu gia đình, [hướng dẫn điểm danh](../11-diem-danh.md), [hướng dẫn lịch](../10-lich-day.md) và e2e attendance/schedule.
- Ngày 05/11/2026: người dùng chọn để cô bấm thẳng vào buổi trên lịch dạy là mở điểm danh, thay cho đi qua trang chi tiết buổi. Thẻ buổi trên lịch tuần và dashboard ghi "Chưa điểm danh" hoặc số bé đã đánh dấu trên danh sách buổi (chỉ tính bé còn trong danh sách); danh sách buổi của cô và `todaySessions` thêm `attendanceTotal`/`attendanceMarked`. Đổi, hủy và lịch sử buổi nằm sau nút **Chi tiết buổi học** trên trang điểm danh; buổi đã hủy vẫn mở trang chi tiết vì không còn gì để điểm danh. Đánh đổi: đổi giờ một buổi tương lai cần thêm một lần bấm.

- Ngày 18/11/2026, phản hồi tệp trở lại `private, no-store` để bảo vệ tệp riêng tư trên máy dùng chung cả khi đóng tab hoặc hết phiên. Backend kiểm tra phiên và quyền trước khi trả 304 cho yêu cầu có ETag. Đăng xuất hủy phiên và xóa cookie phiên. Bỏ header `Clear-Site-Data` để trình duyệt giữ cache của JS, CSS và font.

## 2. Những gì đã có trong repository

Frontend dùng React/TypeScript/Vite và có lockfile. Backend dùng Spring Boot 4.1.2/Java 21/Maven với Security/OIDC/JPA/PostgreSQL/Flyway/Mail/Validation/Web MVC; phạm vi nghiệp vụ đã kiểm tra được ghi bên dưới.

Tại mốc TC-025, V18 thêm index và V19 đưa byte tệp vào PostgreSQL. Tổng quan cô và gia đình kiểm tra quyền nguồn, tổng hợp VND dạng chuỗi, dùng tháng Việt Nam theo paidAt và hiển thị tiến độ đúng bé. Xem [báo cáo TC-025](../verification/2026-11-03-dashboard.md) và [checklist hiện tại](../plan/03-validation-and-release.md).

Tên thư mục thực tế là `Backend/`, package `com.tinyclass`, artifact `backend`, service `tinyclass-backend`; frontend ở `frontend/` có tên package `tinyclass-frontend`. Repository hiện có tại gốc `TinyClass/`; giữ nguyên cấu trúc và lịch sử của người dùng.

## 3. Trạng thái các quyết định

Giữ mã Q tương ứng tài liệu tổng quan để đối chiếu. Một task chỉ cần chốt những quyết định ảnh hưởng trực tiếp tới nó; việc chưa có cấu hình production không ngăn viết tài liệu hoặc làm phần độc lập.

| Mã | Nội dung | Trạng thái | Việc còn lại |
|---|---|---|---|
| Q-01 | Database và schema | PostgreSQL/JPA/Flyway local/test; V1–V19 schema rỗng và nâng V1/V7/V8/V9/V10/V11/V12/V15/V16/V18 có dữ liệu đạt. V17 giữ khoản thu/version/note, không gửi bù sự kiện trước nâng cấp; V18 chỉ thêm index sản phẩm theo bé; V19 thêm `file_chunks`, không chép byte trong migration (việc nhập tệp cũ chạy lúc khởi động) | Trước migration nghiệp vụ mới |
| Q-02 | Session, đăng ký/liên kết | Session/CSRF/setup/PBKDF2, PARENT theo lời mời/email, OIDC issuer/subject, link/unlink và proof reauth 5 phút/một lần đã áp dụng; Google thật chưa nghiệm thu | Khi review chính sách/cấu hình Google thật; hai cách đăng nhập đã chốt |
| Q-03 | Runtime/build | Đã chuẩn hóa namespace, sửa wrapper và verify backend; frontend build/lint đạt. Giữ manifest/lockfile hiện có | Kiểm tra lại khi đổi runtime/phụ thuộc |
| Q-04 | Kho mặc định và quota | LOCAL giữ byte trong PostgreSQL (`file_chunks`, V19), Drive giữ byte trong thư mục ứng dụng của giáo viên và cấp quyền qua OAuth riêng. Quota TinyClass 5 GiB có thể cấu hình, tính tệp ở cả hai kho và bài nộp gia đình. Đổi kho mặc định chỉ áp dụng cho tệp mới. | Chốt dung lượng, lịch sao lưu và nghiệm thu bằng tài khoản Google Drive thử |
| Q-05 | Quy mô và ngân sách | Đã chốt quy mô ba tháng đầu theo [quyết định phát hành](#release-01) | Đo tải và dung lượng. Chọn hạ tầng sau khi có ngân sách tháng |
| Q-06 | Chính sách học phí/nghỉ | TC-020–023: ba cách tính/nghỉ chọn rõ, snapshot/ngày/phiếu; thu từng phần/đủ, tiền/ngày/phương thức chọn rõ, void nhập sai có lý do/audit, không thu vượt/trùng hoặc hủy phiếu còn tiền. Phiếu 0 NO_PAYMENT_DUE; nháp/hủy không có số còn phải thu. Học bù tạm hoãn | Cô đối chiếu khoản thực nhận/quyết toán; hoàn tiền, ví/số buổi trả trước và cổng ngân hàng ngoài phạm vi hiện tại |
| Q-07 | Email và đăng nhập Google | Đã kiểm thử SMTP qua Mailpit và đăng nhập Google qua OIDC thử nghiệm. Cả hai cần chạy với nhà cung cấp thật cho bản đầu. OAuth đăng nhập và kết nối Drive cấp quyền riêng | Nghiệm thu với nhà cung cấp thật theo [checklist](../plan/03-validation-and-release.md) |
| Q-08 | Lưu dữ liệu và quyền lịch sử | Đã chốt thời hạn lưu lịch sử học tập, log vận hành và backup theo [quyết định phát hành](#release-01). Quyền xem lịch sử vẫn theo liên kết giám hộ và quyền nguồn | Xác minh quy trình xóa hoặc khử nhận dạng và khôi phục. Đối chiếu thời hạn chứng từ học phí và quyết toán phần chưa học trước khi dùng dữ liệu thật |
| Q-09 | Phạm vi phát hành | Đã chốt bản đầu gồm LOCAL, Drive cá nhân, Google thật, SMTP thật và các chức năng hiện có, gồm Góc chơi. Tiếp tục hoãn học bù | Hoàn thành TC-011, nghiệm thu các tích hợp và đạt G4 |
| Q-10 | Giao diện | Đã chuyển sang token tím, Nunito tiếng Việt tự phục vụ và CSS Modules theo [Design.md](../../frontend/Design.md); dashboard theo lớp, drawer tablet/mobile, menu tài khoản và thanh gia đình. Xem [bằng chứng](../verification/2026-11-02-design.md) | Dùng lại quy chuẩn khi làm các module tiếp theo |
| Q-15 | Tổng quan/trải nghiệm | TC-025: ngày/tháng Việt Nam; khoản RECORDED theo paidAt, phiếu ISSUED còn tiền/quá hạn, tổng nhiều phiếu dùng chuỗi số nguyên/BigInt. Tổng quan REPEATABLE_READ; điều kiện quyền nguồn trước count/limit, preview 3 mục (phiếu 4), tiến độ chỉ bài bắt buộc đang được thực hiện, null khi chưa có việc để tiếp tục | Khi đổi chỉ số, quyền lịch sử, múi giờ hoặc phạm vi dữ liệu; tải thử vẫn thuộc G4 |
| Q-14 | Thông báo/cập nhật | TC-024: lớp/bé còn quyền mới xem bảng tin; read đúng revision, sửa cần đọc lại. Cập nhật theo nguồn hiện tại trước count/page/open, giữ lịch sử phí/sản phẩm khi còn guardian. Ghi BEFORE_COMMIT cùng transaction, unique dedupe, chỉ lưu ID; chuông cập nhật mỗi 60 giây khi hiển thị, khi focus/đổi trang gộp tối thiểu 15 giây, đọc cập nhật làm mới ngay | Khi mở thêm nguồn, gửi dịch vụ ngoài, WebSocket hoặc đổi chính sách lưu; email nghiệp vụ chưa bật |
| Q-13 | Nhận xét/hành trình | TC-019: ngày ghi nhận, PRIVATE mặc định, SHARED hiện tại cho guardian; file NOTE_ASSET gắn một note, audit chỉ cô, giữ shared history sau rời lớp. Counts là lượt ghi nhận/gửi/duyệt, không tự chấm phát triển | Khi đổi mẫu đánh giá, giới hạn tệp hoặc chính sách lưu |
| Q-12 | Điểm danh/học bù | TC-018 chỉ điểm danh theo buổi, giữ snapshot/lịch sử và ghi chú riêng/chia sẻ; học bù tạm hoãn ngày 02/11/2026. Không mặc định thiết kế bù theo từng bé | Khi người dùng mở lại phạm vi học bù |
| Q-11 | Lịch dạy | Đã áp dụng TC-017: giờ Việt Nam/UTC, khóa rule+tuần gốc, xem trước và xác nhận xung đột hiện tại; giữ ngoại lệ, lịch gia đình theo quyền lớp hiện tại. Giới hạn kỹ thuật/phạm vi tại [hướng dẫn](../10-lich-day.md), [bằng chứng](../verification/2026-11-02-schedule.md) | Khi mở phạm vi mới cần giữ khóa và bảo vệ roster; thay múi giờ/quy mô cần review riêng |

<a id="release-01"></a>
## 4. Quyết định phát hành ngày 18/11/2026

Người dùng xác nhận các lựa chọn sau cho bản phát hành đầu của TinyClass.

- **Q-05. Quy mô ba tháng đầu.** Một giáo viên, 3 lớp, 30 bé và 10 người xem cùng lúc. Dự kiến 6 video/tháng, trung bình 40 MiB/video, tương đương 240 MiB mỗi tháng và 720 MiB trong ba tháng. Dung lượng bài nộp, tệp khác, database và backup tính riêng. Trần ngân sách tháng và nhà cung cấp hạ tầng còn mở.
- **Q-08. Thời hạn lưu.** Giữ hồ sơ và lịch sử học tập của bé, ảnh/video gắn với hồ sơ và lịch sử chơi 12 tháng kể từ ngày bé rời lớp cuối cùng. Giữ log vận hành 90 ngày và backup luân phiên 30 ngày. Xóa hoặc khử nhận dạng dữ liệu hết hạn. Khi khôi phục backup, áp dụng lại các quyết định xóa trước khi mở truy cập. Xử lý riêng yêu cầu hợp lệ về xóa dữ liệu. Chứng từ học phí giữ theo nghĩa vụ áp dụng, sau khi đối chiếu loại chứng từ và mô hình hoạt động. [Luật Bảo vệ dữ liệu cá nhân](https://vanban.chinhphu.vn/?docid=214590&pageid=27160) · [Luật Kế toán](https://vanban.chinhphu.vn/?docid=183198&lang=vi&pageid=27160)
- **Q-09. Phạm vi bản đầu.** Giữ tài khoản email/mật khẩu, các luồng giáo viên và gia đình hiện có và Góc chơi. Giáo viên chọn LOCAL hoặc Google Drive cá nhân. Hoàn thành TC-011 và nghiệm thu Drive, đăng nhập Google và SMTP với tài khoản thử trước khi mời phụ huynh thật. Tiếp tục hoãn học bù theo Q-12. [Phạm vi sản phẩm](01-product.md#release-scope) · [Kiểm tra và phát hành](../plan/03-validation-and-release.md)

## 5. Đề xuất cần xác nhận riêng

- Cardinality nhiều bé/người giám hộ và một bé nhiều lớp là mô hình thiết kế hiện tại cần review khi chốt luồng gia đình.
- Lời mời 48 giờ, mật khẩu 12–128 ký tự, ngưỡng upload, RPO/RTO, quy mô tải thử và chính sách lớp COMPLETED là mặc định đề xuất.
- Mức tiền trong dữ liệu mẫu là ví dụ, không phải bảng giá kinh doanh.
- Cờ chỉ xem không phải chống mọi cách sao chép; thu hồi không thu lại bản đã tải hợp lệ.
- Thu tiền trước không cấp quyền vĩnh viễn; nghỉ giữa khóa và hoàn tiền thực tế là chính sách chưa tự động hóa.

## 6. Cách ghi quyết định mới

**Q-16 — Góc chơi, 08/11/2026:** Người dùng duyệt triển khai CHOICE/MATCH/MEMORY cùng chức năng soạn/chơi thử/giao/xem kết quả. TC-029 dùng snapshot từng lần giao, server giữ lời giải và trạng thái lượt; UUID/hash/version chống lặp/ghi đè. Bộ sưu tập lấy best stars từng lần giao, không bảng xếp hạng. Lượt chơi riêng với yêu cầu hoàn thành bài cũ; guardian hiện tại quyết định quyền lịch sử. Giao qua lớp cần thành viên hiện tại, rời/quay lại không tự cấp lại; giao riêng cho bé độc lập với lớp. Thiết kế và giới hạn cụ thể tại [07-games.md](07-games.md).

Ghi mã Q hoặc mã bổ sung, ngày, lựa chọn, người xác nhận, lý do và các file/task bị ảnh hưởng. Chuyển đúng trạng thái khi có xác nhận thực tế hoặc bằng chứng trong mã. Nếu chọn khác mặc định, sửa cả spec, API/schema và nghiệm thu liên quan trước triển khai phần bị ảnh hưởng; phần độc lập có thể tiếp tục.

