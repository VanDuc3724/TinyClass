# Sinh kiểu API

Khởi động PostgreSQL local và chạy backend ở cổng 8080 với hai profile tùy chọn.

```sh
cd Backend
./mvnw -Papi-docs spring-boot:run '-Dspring-boot.run.profiles=local,api-docs'
```

Trong PowerShell, dùng `.\mvnw.cmd` thay cho `./mvnw`. `GET http://127.0.0.1:8080/v3/api-docs` trả OpenAPI JSON. Profile tài liệu chỉ mở trên loopback và bị chặn khi profile `production` hoạt động.

Từ thư mục gốc, chạy lệnh sau trong một terminal khác.

```sh
npm ci --prefix frontend/tools/openapi
npm --prefix frontend run api:types
```

Kết quả nằm tại `frontend/src/generated/api-schema.d.ts`. Công cụ sinh kiểu giữ phiên bản TypeScript riêng tương thích với OpenAPI TypeScript. Phiên bản TypeScript của ứng dụng vẫn do `frontend/package.json` quản lý.

[Hợp đồng OpenAPI](../../../doc/spec/openapi.yaml) mô tả các mã lỗi, điều kiện phân quyền, tải tệp và quy tắc nghiệp vụ đã công bố. Dùng schema sinh từ controller để tra kiểu của các DTO `record` khi phát triển. Khi chuyển một endpoint trả `Map` sang DTO, cập nhật hợp đồng và sinh lại kiểu cùng với thay đổi đó. Có thể chạy cùng các lệnh trong một CI job có PostgreSQL kiểm thử và backend bind loopback.
