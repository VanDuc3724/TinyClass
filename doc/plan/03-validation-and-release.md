# TinyClass — Kiểm tra, nghiệm thu và phát hành

Kế hoạch dùng mã AC trong [bộ nghiệm thu tổng quan](../01-mo-ta-he-thong.md#s13). Kết quả thực tế được ghi theo phiên bản và môi trường kiểm tra.

## 1. Bằng chứng nền tảng hiện tại

| Kiểm tra | Kết quả đã quan sát |
|---|---|
| Frontend build/lint | Hai lệnh build/lint đều thành công sau chuẩn hóa nhãn và proxy |
| Backend | com.tinyclass, Java 21, Spring Boot 4.1.2, artifact backend |
| Maven Wrapper | Đã sửa Target nullable; compile và verify thành công |
| Database/email | Local/test PostgreSQL và Mailpit riêng; V1–V20 schema rỗng, nâng V1, V7, V8, V9, V10, V11, V12, V15, V16, V18 và V19 có dữ liệu; SMTP đã kiểm tra |
| Kiểm thử backend | 214 test đạt khi database phát triển đang chạy (LocalProfileStartupTests cần nó); gồm 13 GameTests với grant/rời lớp cạnh tranh và 12 MigrationTests, giữ các kiểm tra module cũ |
| Kiểm thử UI | 47 E2E Edge đạt, API/database/SMTP/OIDC thử nghiệm, các module cũ và ba trò chơi, ảnh/âm thanh/tệp thật, lỗi upload/lưu/xung đột và quyền gia đình |
| Tài khoản/lớp | Setup giáo viên/session/CSRF, lớp/bé/thành viên/audit đã chạy qua UI/API |
| Gia đình/email | Lời mời/đăng ký/xác minh/reset, nhận đồng thời một lần, nhiều quan hệ và thu hồi có bằng chứng |
| Google | UI/API và protocol đã kiểm tra bằng provider thử nghiệm; còn OAuth client/callback và nghiệm thu Google thật |
| Học liệu | LOCAL, chủ đề/bài/khóa, snapshot/recipient, family đọc/confirm, sản phẩm/phản hồi/mở lại và thu hồi quyền đã có bằng chứng |
| Lịch dạy | Preview/xung đột, sinh/đổi/hủy/lịch sử, giữ ngoại lệ, lịch gia đình và dashboard hôm nay đã kiểm tra |
| Điểm danh | Snapshot/tên, lưu nguyên tử, hoàn thành/mở lại, ghi chú riêng/chia sẻ, lịch sử/thu hồi và dashboard thật đã kiểm tra |
| Nhận xét/hành trình | PRIVATE/SHARED, tệp theo note hiện tại, archive/restore/audit, ngữ cảnh và timeline sản phẩm đã kiểm tra |
| Điều kiện học phí | V12 chính sách/snapshot theo bé; thay/kết thúc/hủy, khoảng ngày/version/retry/đồng thời và gia đình đúng bé đã kiểm tra |
| Phiếu học phí | Preview/nháp/sửa/phát hành/hủy, chống giữ buổi trùng, nguồn thay đổi, hạn thu trước, giảm trừ/0 VND và family invoice đã kiểm tra |
| Ghi nhận thanh toán | Thu từng phần/đủ, retry sau mất phản hồi, void/audit, chặn hủy phiếu còn khoản thu, lịch sử/thu hồi và múi giờ gia đình đã kiểm tra |
| Thông báo/cập nhật | Bảng tin/read revision, source-only BEFORE_COMMIT/rollback, chống trùng, quyền trước page/count/badge/open và form 503/409 đã kiểm tra |
| Tổng quan/trải nghiệm | 12 HTTP test + 3 luồng UI mới: rỗng/tiến độ/tiếp tục, tổng lớn hơn Number.MAX_SAFE_INTEGER, paidAt tháng Việt Nam, filter trước page, đổi lớp/bé và rời/lưu trữ/thu hồi; preview có giới hạn, lỗi 503/404 và mobile 320/375px |
| Drive/dịch vụ ngoài | Theo backlog; học bù tạm hoãn; SMTP nhà cung cấp thật chưa nghiệm thu |

Báo cáo theo từng mốc lưu phiên bản và môi trường kiểm tra. [Hiệu năng/giao diện](../verification/2026-11-04-performance.md) · [Tổng quan](../verification/2026-11-03-dashboard.md) · [Thông báo](../verification/2026-11-03-notifications.md) · [Thanh toán](../verification/2026-11-03-payments.md) · [Phiếu](../verification/2026-11-02-invoices.md) · [Cấu hình học phí](../verification/2026-11-02-tuition-settings.md) · [Nhận xét](../verification/2026-11-02-student-notes.md) · [Điểm danh](../verification/2026-11-02-attendance.md) · [Lịch](../verification/2026-11-02-schedule.md) · [Góc chơi](../verification/2026-11-08-games.md).

## 2. Tầng kiểm tra phù hợp

| Tầng | Dùng cho |
|---|---|
| Unit | Quy tắc trạng thái, tính tỷ lệ, tiền nguyên, điều kiện nghỉ/bù và tính hợp lệ dữ liệu |
| Integration | FK/unique, ownership, session/CSRF, atomic transaction, khóa đồng thời, gửi lặp và migration trên PostgreSQL |
| API contract | DTO/envelope/error/version, phân trang, nội dung ngoài quyền, dạng file/Range và lỗi trạng thái |
| E2E | Luồng giáo viên–gia đình chạy qua UI/API/database, nhiều con/lớp, mobile và file |
| Tích hợp nhà cung cấp | Google login, liên kết tài khoản, Drive upload/read/reconnect và email thực tế |
| Vận hành | Build sạch, startup, deploy/restart, dung lượng/tải thử, backup và restore |

Mock nhà cung cấp dùng để kiểm thử lỗi/trạng thái có thể lặp lại. Nó không thay nghiệm thu với cấu hình thực tế. Không cần viết test chỉ để lặp lại một đổi tên/định dạng; chạy kiểm tra phù hợp với rủi ro của thay đổi, và kiểm tra lại những phần bị tác động khi có sửa lỗi hoặc đổi hành vi.

## 3. Ánh xạ đầy đủ 48 tình huống AC

Mỗi AC xuất hiện một lần trong bảng để kiểm tra độ bao phủ. Thực tế một case có thể cần nhiều task hoặc chạy lại khi quyền/phí/nội dung thay đổi.

| Nhóm | Nội dung | AC cần bao phủ | Task chính |
|---|---|---|---|
| V-01 | Lớp/thành viên, nhiều quan hệ, quyền cấp lại và lịch sử roster | AC-01, AC-02, AC-03, AC-06, AC-15, AC-16, AC-24 | TC-007, TC-008, TC-013, TC-018 |
| V-02 | Lời mời và email | AC-04, AC-05 | TC-008 |
| V-03 | Quyền tài nguyên/file/ghi chú, giờ mở, CSRF, rời lớp và tài khoản khóa | AC-07, AC-12, AC-26, AC-32, AC-36, AC-48 | TC-006, TC-009, TC-013, TC-019, TC-026 |
| V-04 | Kho bài/khóa, publish, gửi lặp, snapshot và cập nhật dùng chung | AC-08, AC-09, AC-10, AC-11, AC-13, AC-14 | TC-012, TC-013 |
| V-05 | Mở/xác nhận/nộp/duyệt/gửi lại và tỷ lệ tiến độ | AC-17, AC-18, AC-19, AC-20, AC-21, AC-22 | TC-014, TC-015, TC-016 |
| V-06 | Sinh/đổi lịch, hủy và kế hoạch học bù | AC-23, AC-25 | TC-017, TC-018 |
| V-07 | Phiếu/thu, gửi lặp/đồng thời, đổi giá, thu trước và nghỉ/bù | AC-27, AC-28, AC-29, AC-38, AC-39, AC-40 | TC-020, TC-021, TC-022, TC-023 |
| V-08 | Sửa đồng thời/version | AC-30 | TC-004 và các module có cập nhật |
| V-09 | Upload, hai kho, quyền tải, lỗi Drive và bền vững khi restart | AC-31, AC-34, AC-35, AC-37, AC-41 | TC-010, TC-011, TC-027 |
| V-10 | Sao lưu/khôi phục | AC-33 | TC-027 |
| V-11 | Google signup/link/token/phương thức và tách quyền Drive | AC-42, AC-43, AC-44, AC-45, AC-46, AC-47 | TC-009, TC-011 |

Các hành vi thông báo/dashboard bổ sung kiểm tra theo spec tương ứng dù chưa có AC riêng trong danh mục gốc: đúng người nhận, dedupe, cập nhật sau giao dịch và không lộ số tổng ngoài quyền.

AC-25 vẫn cần kiểm tra buổi hủy và AC-40 vẫn cần kiểm tra quy tắc nghỉ, lập phí đồng thời và tính bất biến của phiếu đã phát hành. Ghi phần xếp lịch bù và tính phí gắn với học bù của hai AC này là hoãn. Kiểm tra thêm Góc chơi theo TC-029, gồm ba kiểu chơi, giao lớp/bé, kết quả, quyền tệp và quyền chơi khi khôi phục lớp hoặc chuyển thành viên đã hoàn thành về đang học. [Spec Góc chơi](../spec/07-games.md)

## 4. Bộ dữ liệu cần có

Dùng [dữ liệu giả gốc](../01-mo-ta-he-thong.md#s12) và bổ sung trạng thái theo module:

- Một cô; ít nhất ba bé, hai lớp; một bé hai lớp; một phụ huynh nhiều con; một bé hai người giám hộ.
- Ba kiểu tài khoản: local, Google-only, đã liên kết cả hai; user khóa, identity/email trùng và lời mời sai/hết hạn.
- Bài riêng và khóa dùng lại bài, ba cách hoàn thành, bài nháp/chưa mở, lần giao bị thu hồi, nhiều lượt sản phẩm.
- LOCAL và Drive, cờ tải bật/tắt, lỗi kho/quota/reconnect; tệp sai loại/quá lớn/ngoài context.
- Buổi thường, hủy, nghỉ có phép/chưa báo và roster trước/sau rút lớp.
- Ba cách tính phí, thỏa thuận giá khác nhau trong một lớp, phiếu trả từng phần/0 VND, thanh toán lặp/đồng thời/void.
- Trò chơi thuộc cả ba kiểu, lớp lưu trữ rồi khôi phục, thành viên hoàn thành rồi tham gia lại và lần giao bị thu hồi.

Fixture dùng hồ sơ trẻ giả và database/profile riêng. Nghiệm thu nhà cung cấp thật dùng tài khoản Google và hộp thư do người vận hành quản lý cho thử nghiệm.

## 5. Lệnh kiểm tra dự kiến

Trong `frontend/`, đối chiếu scripts hiện có:

```powershell
npm.cmd run build
npm.cmd run lint
```

Khởi động hai database theo [README](../../README.md), sau đó chạy trong `Backend/`:

```powershell
.\mvnw.cmd "-DskipTests" compile
.\mvnw.cmd -B verify
```

Các lệnh đã qua kiểm tra cho phần hiện tại; module mới cần kiểm tra thêm. Suite kiểm tra cả local và test nên cần hai database. `compile` bỏ test không thay cho `verify`.

Sau Maven verify, chạy `npm.cmd run test:e2e` trong `frontend/` với Edge đã cài trên Windows. Npm tự build frontend, Playwright chạy/dừng backend 18080 và Vite preview 5174 trên database test riêng; không chạy cùng lúc với Maven. Script E2E reset dữ liệu test theo [README](../../README.md).

Kiểm tra tính tái lập ở môi trường sạch cần dùng npm lockfile, Maven/migration đã chốt và đầy đủ phụ thuộc. Xác minh local trước; không áp dụng profile test lên dữ liệu production.

## 6. Ghi nhận kết quả theo task

Mẫu ghi ngắn:

```text
Task:
Phiên bản/commit:
Môi trường/profile/database:
Lệnh hoặc các bước thao tác:
AC/quy tắc đã kiểm tra:
Kết quả thực tế và bằng chứng:
Lỗi/giới hạn còn lại:
Trạng thái sau kiểm tra:
```

Chỉ đánh dấu pass khi đã thực hiện và đạt. Case chưa có cấu hình Google/Drive/mail thật ghi “chưa kiểm tra tích hợp thật”, không đổi thành pass do unit test/mock qua.

<a id="first-release"></a>
## 7. Bản phát hành đầu

Bản đầu gồm các tính năng hiện có, kể cả Góc chơi, cùng kho LOCAL, Google Drive cá nhân của giáo viên, đăng nhập Google thật và SMTP thật. Học bù được hoãn. Hoàn tất nghiệm thu dưới đây trước khi mở cho phụ huynh hoặc sử dụng dữ liệu thật. [Phạm vi sản phẩm](../spec/01-product.md) · [Các quyết định](../spec/06-decisions.md)

### Tích hợp và quyền

- [ ] Chạy Google thật qua callback HTTPS và kiểm tra cookie phiên trong môi trường đích. Kiểm tra giáo viên liên kết và đăng nhập lại đúng tài khoản, phụ huynh nhận đúng lời mời, từ chối email sai, xử lý hủy đăng nhập và giữ nguyên tài khoản khi email trùng. Với email Google cần xác minh bổ sung, hoàn thành qua thư thật trước khi cấp quyền bé. Kiểm tra thêm mật khẩu, hủy liên kết và chặn hủy phương thức cuối cùng. Giữ thông tin xác thực tại backend. [Hướng dẫn Google](../07-google-login-local.md)
- [ ] Kết nối Google Drive cá nhân bằng quyền lưu trữ riêng. Thử chọn LOCAL/Drive khi upload, đổi kho mặc định, xem/tải tệp theo quyền, kết nối lại, lỗi quota, thu hồi quyền và callback sai state. Đối chiếu tệp cũ, bản nháp và metadata sau mỗi tình huống. [TC-011](02-backlog.md#tc-011)
- [ ] Nhận thư từ SMTP thật trong hộp thư thử. Mở liên kết HTTPS xác minh/gửi lại, đặt lại mật khẩu và thiết lập mật khẩu cho tài khoản Google-only. Đối chiếu hết hạn, dùng lại token và vô hiệu phiên khi đổi mật khẩu. Kiểm tra địa chỉ gửi, STARTTLS và cách ghi lỗi khi gửi thất bại. [Cấu hình production](../../README.md)
- [ ] Chạy build/lint, verify, E2E và migration từ schema mới lẫn bản nâng cấp. Ghi kết quả từng AC trong phạm vi, kể cả quyền sau rời lớp/thu hồi/khôi phục, đúng khớp tệp và lịch sử, kết quả trò chơi, tiền học phí, gửi lặp và ghi đồng thời.

### Tải, sao lưu và vòng đời dữ liệu

- [ ] Tải thử quy mô ba tháng đầu với 3 lớp, 30 bé, 10 người xem đồng thời và 6 video 40 MiB mỗi tháng. Video gốc ước tính 240 MiB/tháng và 720 MiB trong ba tháng, trước khi tính tệp khác và bản sao lưu. Đo phát/Range qua hai kho, độ trễ p95 của API danh sách trong lúc phát, lỗi và mức sử dụng kết nối DB. Ghi cấu hình, dung lượng, lưu lượng và chi phí quan sát được. Ngân sách còn để ngỏ.
- [ ] Thử restart/redeploy và phục hồi trên môi trường riêng. Khôi phục database chứa tệp LOCAL và phục hồi tệp Drive từ bản sao độc lập. Đối chiếu nội dung, tham chiếu, quyền và khóa cần thiết. Ghi thời gian phục hồi và lượng dữ liệu mất thực tế theo AC-33/41. Kiểm tra bản sao lưu cuốn chiếu 30 ngày.
- [ ] Thử quy trình lưu 12 tháng kể từ khi bé rời lớp cuối cùng và giữ nhật ký vận hành 90 ngày. Dùng dữ liệu thử để kiểm tra bé còn ở lớp khác, hồ sơ và tệp đã đến hạn, tệp dùng chung, quyền sau xử lý và khôi phục từ bản sao lưu cũ. Ghi riêng cách lưu phiếu và khoản thu theo nghĩa vụ lưu chứng từ áp dụng.
- [ ] Bàn giao quy trình triển khai, xử lý sự cố, khôi phục và vòng đời dữ liệu cùng hướng dẫn giáo viên/phụ huynh. Ghi phiên bản, môi trường, kết quả và người phụ trách vận hành.

TC-009 có kết quả với OIDC thử nghiệm và TC-011 đã qua kiểm thử Drive giả lập. TC-026–028 còn nghiệm thu các tích hợp thật theo các điều kiện trên.

