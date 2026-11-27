# Vận hành TinyClass

## Môi trường HTTPS

Trỏ tên miền của lớp về VPS Linux có Docker Compose và mở TCP 80/443. UDP 443 phục vụ HTTP/3. Caddy xin chứng chỉ TLS, phục vụ frontend và chuyển `/api` đến backend qua mạng Docker riêng. Backend chỉ tin thông tin forwarding từ địa chỉ cố định của Caddy. PostgreSQL dùng mạng nội bộ và tài khoản ứng dụng riêng.

```sh
umask 077
cp deploy/production.env.example deploy/.env.production
```

Điền tên miền và các mật khẩu độc lập trong `deploy/.env.production`. Dùng `openssl rand -hex 32` để tạo mã khởi tạo giáo viên và mật khẩu ngẫu nhiên. Các khóa `TINYCLASS_MAIL_OUTBOX_KEY` và `TINYCLASS_GOOGLE_DRIVE_TOKEN_KEY` dùng Base64 từ `openssl rand -base64 32` riêng cho từng khóa. Giữ một bản sao an toàn của khóa giải mã bên ngoài VPS.

```sh
docker compose --env-file deploy/.env.production -f compose.production.yaml config --quiet
docker compose --env-file deploy/.env.production -f compose.production.yaml up -d --build --wait
```

Mở `/setup` trên tên miền HTTPS để tạo tài khoản giáo viên đầu tiên. Sau khi tạo xong, bỏ mã khởi tạo khỏi cấu hình và cập nhật container backend. Theo dõi uptime từ ngoài VPS qua `/api/v1/health`, dung lượng volume PostgreSQL, lỗi hàng đợi SMTP và các lần sao lưu thất bại. Docker xoay log theo dung lượng cho cả ba service.

## Google và email

- Đăng nhập dùng một Google Web OAuth client với callback `https://TEN-MIEN/api/v1/auth/google/callback`. Giáo viên có thể bật xác minh hai bước trên tài khoản Google dùng để đăng nhập TinyClass.
- Drive dùng OAuth client riêng với callback `https://TEN-MIEN/api/v1/storage-connections/drive/callback`. Bật Drive API, chọn quyền `drive.file` và chuyển ứng dụng external sang **In production** trước khi nghiệm thu. Chế độ Testing có thể cấp refresh token chỉ sống 7 ngày. [Phân loại quyền Drive](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) · [Thời hạn refresh token Google](https://developers.google.com/identity/protocols/oauth2#expiration)
- Với SMTP giao dịch, điền địa chỉ gửi, máy chủ, thông tin đăng nhập và khóa hàng đợi. Bật SPF, DKIM và DMARC theo hướng dẫn nhà cung cấp của tên miền gửi. Kiểm tra thư xác minh, đặt lại mật khẩu và mã mở trang phụ huynh trước khi mời gia đình thật.
- Nghiệm thu bằng tài khoản thử. Kiểm tra đăng nhập Google, gửi và tải tệp Drive riêng tư, đọc Range, chuyển kho mặc định, kết nối lại sau khi thu hồi, nhận thư thực tế, ghi âm và tải video trên iPhone và Android.

## Sao lưu logic mỗi ngày

Chạy lệnh sau hằng ngày bằng lịch của VPS. Chuyển file `.dump` đến kho mã hóa bên ngoài VPS và áp dụng thời hạn lưu 30 ngày. Dung lượng phụ thuộc cả vào byte media đang lưu trong PostgreSQL. Phiên, mã xác thực và thư đang chờ được loại khỏi bản sao logic.

```sh
sh deploy/backup.sh /var/backups/tinyclass
sh deploy/export-file-deletions.sh /var/backups/tinyclass/file-deletions.csv
```

Giữ bản xuất sổ xóa mới nhất bên ngoài VPS, độc lập với bản dump cũ được chọn. Bản dump chứa metadata Drive. Byte của tệp Drive nằm trong tài khoản Drive của giáo viên và cần đối chiếu riêng khi phục hồi.

## Lưu WAL ra ngoài VPS

Tạo `deploy/pgbackrest.conf` từ bản mẫu. Cấp quyền đọc trên file cho nhóm `postgres` trong container và giới hạn quyền đọc trên host. Sử dụng bucket S3 hoặc S3-compatible ở hệ thống khác, khóa kho riêng và prefix riêng cho từng môi trường. Khởi tạo stanza và thực hiện full backup đầu tiên sau khi bật overlay.

```sh
docker compose --env-file deploy/.env.production -f compose.production.yaml -f compose.wal.yaml up -d --build --wait

docker compose --env-file deploy/.env.production -f compose.production.yaml -f compose.wal.yaml \
  exec -T -u postgres postgres pgbackrest --stanza=tinyclass stanza-create
docker compose --env-file deploy/.env.production -f compose.production.yaml -f compose.wal.yaml \
  exec -T -u postgres postgres pgbackrest --stanza=tinyclass check
docker compose --env-file deploy/.env.production -f compose.production.yaml -f compose.wal.yaml \
  exec -T -u postgres postgres pgbackrest --stanza=tinyclass --type=full backup
```

Lập lịch full backup đều đặn và kiểm tra `pgbackrest info`, `pg_stat_archiver` cùng tuổi bản backup cũ nhất. Theo dõi lỗi archive và dung lượng `pg_wal` để phát hiện kho ngoài gián đoạn. PostgreSQL chuyển đoạn WAL sau tối đa khoảng 5 phút khi có ghi dữ liệu. Đo thời gian khôi phục và điểm dữ liệu gần nhất đạt được qua diễn tập. [PostgreSQL PITR](https://www.postgresql.org/docs/17/continuous-archiving.html) · [pgBackRest](https://pgbackrest.org/user-guide.html)

## Diễn tập phục hồi

Đặt `TINYCLASS_RESTORE_DB_PASSWORD` riêng cho môi trường diễn tập. Script chỉ nạp vào database chưa có bảng trong project `tinyclass-restore-drill`. Database diễn tập không xuất cổng và không nối với backend đang phục vụ.

```sh
sh deploy/restore-drill.sh /var/backups/tinyclass/FILE.dump
```

Mỗi lượt diễn tập tiếp theo có thể dùng một project mới bằng biến `TINYCLASS_RESTORE_PROJECT=tinyclass-restore-drill-YYYYMMDD`.

Đối chiếu phiên bản Flyway, tài khoản và hồ sơ mẫu, tổng học phí, lưu và đọc Range cho tệp LOCAL. Trước khi mở truy cập sau phục hồi vật lý, đối chiếu thay đổi mật khẩu, phiên đã kết thúc, mã xác thực, lời mời và liên kết giám hộ bị thu hồi sau mốc backup. Đối chiếu sổ xóa mới nhất và kiểm tra các quyết định xóa đã được áp lại. Ghi RPO/RTO đo được cho từng kiểu phục hồi. [Cách phục hồi pgBackRest](https://pgbackrest.org/user-guide.html)

## Thông báo dữ liệu của bé

Phụ huynh xác nhận phiên bản thông báo khi nhận lời mời, chọn riêng ảnh và video, và ghi nhận sự đồng ý của bé khi đủ 7 tuổi. Hồ sơ hiện có có thể bổ sung lựa chọn trong mục **Quyền riêng tư của bé**. Mục này hỗ trợ bản xuất JSON hồ sơ học tập, rút đồng ý và gửi yêu cầu xóa để giáo viên xem xét. Nội dung tải về gồm thông tin hồ sơ và lịch sử học tập hiển thị cho gia đình.

Đối chiếu quy trình xác minh người đại diện, nguồn ngày sinh, hồ sơ đã thu thập trước khi mời, việc lưu và chuyển dữ liệu qua Drive với điều kiện hoạt động thực tế trước khi tiếp nhận dữ liệu thật. Điều 24 của Luật 91/2025/QH15 quy định về sự đồng ý khi công bố hoặc tiết lộ thông tin đời sống riêng tư, bí mật cá nhân của trẻ từ đủ 7 tuổi. TinyClass yêu cầu xác nhận của bé ở bước nhận lời mời theo chính sách của ứng dụng. [Văn bản Luật 91/2025/QH15](https://datafiles.chinhphu.vn/cpp/files/vbpq/2025/7/91qh.signed.pdf) · [Nghị định 330/2026/NĐ-CP](https://vanban.chinhphu.vn/?classid=1&docid=219266&pageid=27160)
