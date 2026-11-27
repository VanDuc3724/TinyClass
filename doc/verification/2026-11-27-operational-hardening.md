# Kiểm tra vận hành ngày 27/11/2026

## Kết quả trên môi trường thử nghiệm

- Maven `verify` trên mã cuối đạt đủ 252 kiểm thử với Java 21, PostgreSQL 17 và Spring Boot 4.1.3. Số này gồm kiểm tra xác thực lại một lần, tắt đồng ý ảnh, và tải MP4 với container ISO hợp lệ có track video.
- Frontend qua build, lint và 14 kiểm thử Vitest cho học phí, lịch và trò chơi. Manifest PWA tham chiếu đúng biểu tượng 192 và 512 px. CSP của Caddy cho phép stylesheet cùng nguồn.
- Ảnh Docker backend, Caddy và PostgreSQL có pgBackRest build được. Stack cách ly chạy migration đến V30. Caddy trả HTTPS, chuyển tiếp `/api/v1/health` và phục vụ `/family` cùng manifest PWA.
- Bản `pg_dump` V30 phục hồi vào một project Docker cách ly. SHA-256 của byte tệp LOCAL mẫu khớp sau phục hồi. Đã xuất sổ xóa ra CSV độc lập. pgBackRest tạo full backup và PostgreSQL ghi nhận năm đoạn WAL đã lưu vào kho cục bộ trong thử nghiệm.
- Diễn tập PITR bằng kho WAL cục bộ trên hai container Docker mới, không có kết nối mạng. PostgreSQL phục hồi tới một mốc đặt tên, giữ bản ghi trong full backup và bản ghi trước mốc, đồng thời bỏ qua bản ghi sau mốc.
- Nhà cung cấp Drive giả lập kiểm tra OAuth, lưu thông tin kết nối, tải lên, Range và kết nối lại. Luồng giao diện Drive đã chạy qua Chromium và WebKit. FFmpeg chuyển MOV/HEVC mẫu thành MP4/H.264 và xử lý định dạng ghi âm cần chuyển đổi.
- Trình chạy WebKit trên Windows thiếu bộ giải mã cho mẫu MP4 và WAV. Các ca liên quan kiểm tra nguồn media đã cấp quyền, phản hồi Range hoặc byte tải về và thông báo khi âm thanh trò chơi không phát được. Chromium và cấu hình CI Linux có bước kiểm tra giải mã media.
- SpringDoc sinh OpenAPI trên loopback khi bật profile tài liệu. Công cụ TypeScript đọc được schema sinh từ controller. Hai endpoint OpenAPI JSON và YAML trả `401` khi chạy với profile production.
- Chromium đạt 56 ca E2E. Trên Windows WebKit, 54 ca đạt trong lượt đầy đủ. Hai ca tải lại trang đạt ở lượt chạy riêng sau khi sửa cách mô phỏng lỗi. Chromium mô phỏng HTTP 503. WebKit cho module lỗi ở lần thực thi đầu tiên để kiểm tra tải lại mà không giữ phản hồi lỗi do Playwright chặn. Bộ kiểm thử Windows WebKit bỏ qua thông báo `access control checks` theo mẫu của các yêu cầu API localhost trong lúc điều hướng.

## Phần nghiệm thu còn lại

- Dùng tên miền, Google Login, Google Drive và dịch vụ SMTP thật trong môi trường HTTPS. Kiểm tra ghi âm và nộp tệp bằng iPhone, Android thật.
- Kết nối kho S3 bên ngoài VPS và đo RPO/RTO trên dữ liệu đại diện. Đối chiếu việc tiếp tục truy cập tệp Drive đã tồn tại, khóa mã hóa và sổ xóa trước khi mở lại truy cập sau phục hồi.
- Xác nhận phạm vi xóa định kỳ và việc áp lại sổ xóa trên database phục hồi. Hồ sơ gửi yêu cầu xóa đã có quy trình tiếp nhận và ghi phản hồi của giáo viên.

[Hướng dẫn vận hành](../../deploy/README.md) · [Cách sinh kiểu API](../../frontend/tools/openapi/README.md)
