# TinyClass frontend

React + TypeScript + Vite, React Router 7; CSS variables + CSS Modules theo [Design.md](Design.md). Giao diện tiếng Việt dùng API Spring Boot thật qua proxy `/api`, theme tím và Nunito tự phục vụ. [Bằng chứng UI](../doc/verification/2026-11-02-design.md).

Hướng dẫn chuẩn bị database/backend, tạo tài khoản giáo viên và chạy ứng dụng ở [README dự án](../README.md). Spec/plan nằm trong [doc](../doc/README.md).

```powershell
npm.cmd install
npm.cmd run dev
```

E2E tự build frontend bằng `pretest:e2e`, rồi dùng Vite preview để kiểm tra gói production ở cổng 5174. Proxy API hoạt động ở cả dev và preview. Cách này giảm yêu cầu tải từng module phát triển trong trình duyệt thử nghiệm.

Chạy `npm run build`, `npm run lint` và `npm test` để kiểm tra frontend. `npm run test:e2e` chọn Chromium mặc định, hoặc WebKit khi đặt `TINYCLASS_E2E_BROWSER=webkit`. E2E cần backend đã biên dịch test classpath, PostgreSQL và Mailpit test đang chạy. Chạy Maven verify và E2E lần lượt vì dùng chung database test.

Trên máy tính bảng, mở TinyClass qua HTTPS rồi chọn cài ứng dụng hoặc thêm vào màn hình chính trong trình duyệt. Biểu tượng mở trang gia đình để chọn hồ sơ và vào Góc của bé. Phiên bản cài đặt dùng kết nối mạng để truy cập bài học và dữ liệu gia đình.

Tổng quan giáo viên lọc lớp/học phí/cập nhật; trang chủ gia đình có cập nhật toàn tài khoản, hồ sơ bé có tiến độ/tiếp tục/lịch/phí/phản hồi/bảng tin riêng. Các tổng VND nhiều phiếu được nhận dạng chuỗi và hiển thị bằng BigInt/Intl. Xem [hướng dẫn](../doc/17-tong-quan-va-trai-nghiem.md).

Trang nhận xét/hành trình tải riêng khi mở qua React.lazy/Suspense, giữ khung điều hướng. CSS dùng token/Nunito/CSS Modules hiện có; không thêm thư viện UI.
