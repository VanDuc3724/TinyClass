# TinyClass — Lộ trình triển khai

Nguồn yêu cầu: [spec sản phẩm](../spec/01-product.md), [quyết định](../spec/06-decisions.md). Công việc chi tiết: [backlog](02-backlog.md). Không đặt ngày hoàn thành hoặc ước lượng nhân lực khi chưa có thông tin kế hoạch làm việc.

## 1. Điểm xuất phát đã xác minh

| Nội dung | Trạng thái |
|---|---|
| Spec tổng quan và bộ spec/plan theo module | Đã có tài liệu để review |
| Khởi tạo React và Spring Boot | Đã có trong `frontend/` và `Backend/` |
| Frontend build | Lượt kiểm tra gần nhất thành công với `npm.cmd run build` |
| Backend compile/verify | Wrapper verify thành công, 214 test đạt |
| Runtime/database | Local/test PostgreSQL và Mailpit riêng; V1–V20 từ schema rỗng, nâng V1, V7, V8, V9, V10, V11, V12, V15, V16, V18 và V19 có dữ liệu đạt |
| React/tài khoản/lớp/gia đình | UI/API thật; các module trước cùng ba kiểu trò chơi; 47 E2E đạt |
| Google | TC-009 có UI/API, protocol/E2E với OIDC thử nghiệm; còn nghiệm thu Google thật |
| Học liệu | TC-010/012/013/014/015/016 hoàn thành: LOCAL/xem/xác nhận, nộp/duyệt, âm thanh, mở vòng mới và lịch sử; TC-011 đã qua kiểm thử Drive giả lập, chờ nghiệm thu với Google Drive |
| Lịch/phí và email ngoài | TC-017–025 có lịch, điểm danh, nhận xét, học phí, bảng tin/cập nhật và tổng quan cô/gia đình theo quyền nguồn; học bù tạm hoãn, chưa Drive/SMTP ngoài |

TC-001–008 và TC-010/012/013/014/015/016/017/018/019/020/021/022/023/024/025 DONE theo phạm vi từng task. TC-023 hoàn tất cùng TC-021/022. Bản phát hành đầu gồm các tính năng hiện có, kể cả Góc chơi, cùng LOCAL, Drive cá nhân, đăng nhập Google thật và SMTP thật. Học bù được hoãn. G4 cần hoàn thành trước khi mở cho phụ huynh hoặc dùng dữ liệu thật. [Báo cáo tổng quan](../verification/2026-11-03-dashboard.md) · [Điều kiện phát hành](03-validation-and-release.md#first-release)

Không cần tạo lại project hoặc cài lại frontend từ đầu để bắt đầu kế hoạch. Giải quyết đường build/cấu hình backend và tiếp tục trên hai module hiện có.

## 2. Các mốc

| Mốc | Task | Kết quả phải có | Điều kiện qua mốc |
|---|---|---|---|
| G0 — nền tảng | TC-001 đến TC-005 | Build backend, naming, database/migration, API chung, khung React/API client | Chạy local có database; build/lint theo công cụ đã chọn; quy ước API và cấu hình rõ |
| G1 — lớp và tài khoản | TC-006 đến TC-009 | Giáo viên quản lý lớp/bé, lời mời gia đình, email/Google, quyền theo bé | Gia đình vào đúng con, sai quyền bị chặn, identity không bị ghép sai |
| G2 — học liệu và học ở nhà | TC-010 đến TC-016 | Hai kho lưu, bài/khóa, giao nội dung, sản phẩm và phản hồi | Trọn luồng qua cả hai kho; xem/tải đúng quyền; tiến độ đúng và rời lớp dừng nội dung |
| G3 — quản lý dạy tại nhà | TC-017 đến TC-025 | Lịch, điểm danh, nhận xét, học phí, thông báo và dashboard; học bù tạm hoãn | Quản lý một lớp thật bằng dữ liệu giả qua frontend/API; không tính trùng buổi/tiền |
| G4 — chạy thử/phát hành | TC-026 đến TC-028 | Tích hợp nhà cung cấp thật, cấu hình triển khai, tải thử, phục hồi và vòng đời dữ liệu | Các AC trong phạm vi kể cả Góc chơi đạt. Có kết quả vận hành và bàn giao trước khi dùng dữ liệu thật |
| G5 — góc chơi | TC-029 | CHOICE/MATCH/MEMORY, kho soạn/chơi thử/giao, kết quả và bộ sưu tập | DONE theo [nghiệm thu](../verification/2026-11-08-games.md). Kiểm tra lại trong G4 |

```mermaid
flowchart LR
    G0[Nền tảng] --> G1[Lớp và tài khoản]
    G1 --> G2[Học liệu và học ở nhà]
    G2 --> G3[Quản lý dạy tại nhà]
    G3 --> G4[Chạy thử và phát hành]
    G5[Góc chơi] --> G4
```

Các task lịch/nhận xét/chính sách phí có thể chuẩn bị khi đủ phụ thuộc dù luồng học liệu chưa xong; thứ tự phát hành vẫn cần nghiệm thu đủ các mốc. Sơ đồ này mô tả kết quả tích hợp, không yêu cầu tạo toàn bộ bảng hoặc mọi màn hình trong một lượt.

## 3. Những việc cần chốt theo thời điểm

- G0: Q-01/Q-03 về database, wrapper/runtime và naming; Q-10 cho hướng CSS/giao diện dùng chung.
- G1: Q-02/Q-07 về session/lời mời, phương thức xác minh và cấu hình Google login/email.
- G2: Q-04 về kho mặc định, quota và Drive; Q-08 cho quyền lịch sử bên cạnh yêu cầu rời lớp dừng bài đã chốt.
- G3: Q-06 về chính sách phí/nghỉ/bù; không mặc định chấp thuận bảng giá ví dụ.
- G4 dùng quy mô và phạm vi đã chốt theo Q-05/Q-08/Q-09. Còn chọn cấu hình vận hành, ghi chi phí và nghiệm thu tải, vòng đời dữ liệu, sao lưu/khôi phục.

Mỗi task ghi rõ quyết định ảnh hưởng trực tiếp. Không cần tất cả thông tin production để sửa build local hoặc viết luồng độc lập, nhưng không nghiệm thu Google/Drive/email thật bằng kết quả mock.

## 4. Cách chia việc và Definition of Done

Một task cần có: mục tiêu, spec, phụ thuộc, đầu ra backend/frontend hoặc cấu hình, và tiêu chí xong. Các task backend thuần có thể DONE sau kiểm tra API; mốc nghiệp vụ chỉ qua khi giao diện liên quan dùng API thật.

Trước khi đánh dấu DONE:

- Hành vi đúng spec/quyết định đã chốt cho task.
- Migration/DTO/API/UI của phạm vi task thống nhất; không chỉ làm nút hoặc dữ liệu cứng.
- Kiểm tra phù hợp đã chạy và lưu kết quả thực tế, lỗi/giới hạn còn lại được nêu rõ.
- Kiểm tra quyền và lỗi của luồng, không chỉ trường hợp thành công.
- Cập nhật tài liệu nếu tên route/bảng/quy tắc đổi; không âm thầm chuyển đề xuất thành xác nhận.

## 5. Rủi ro và cách xử lý trong kế hoạch

| Vấn đề hiện có/cần kiểm tra | Xử lý |
|---|---|
| Lỗi build backend ban đầu | Đã xử lý TC-001; wrapper compile và verify thành công, cần giữ đường build tái lập |
| Namespace/brand | TC-002 đã chuẩn hóa com.tinyclass, tên artifact/service và nhãn frontend; build đạt |
| Cấu trúc Git | Hiện có repository ở gốc TinyClass; giữ lịch sử và tổ chức của người dùng |
| Dung lượng và độ bền của hai kho | TC-027 kiểm tra dung lượng PostgreSQL chứa tệp LOCAL, khôi phục tệp Drive và mở lại tệp sau restart/redeploy |
| Google login/Drive/email cần cấu hình ngoài | Ghi kết quả local/mocked và tích hợp thật riêng; thiết kế hai luồng quyền Google độc lập |
| Chính sách nghỉ/bù/phí chưa duyệt | Triển khai cấu hình theo thỏa thuận, chốt giá trị thật trước nghiệm thu tính tiền |
| Trạng thái đồng thời làm sai tiền/tiến độ | Unique, khóa giao dịch và integration test ở các task liên quan |

## 6. Kết quả đầu tiên nên bàn giao

Sau G1: giáo viên đăng nhập, tạo lớp, thêm bé, gửi lời mời; phụ huynh đăng nhập email/Google và chỉ thấy con mình. Đây là mốc nhỏ có thể xem và thử trước khi làm đầy đủ kho học liệu, lịch và học phí.

