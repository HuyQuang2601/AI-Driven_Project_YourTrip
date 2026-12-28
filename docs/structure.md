# Cấu trúc YourTrip

## Spring Boot

Các package nằm dưới `com.yourtrip.backend`. Test đơn vị dùng cùng package với lớp cần kiểm tra. Test tích hợp nhiều chức năng nằm ở package gốc.

| Package | Trách nhiệm |
| --- | --- |
| `account` | Xác thực, tài khoản và thống kê quản trị |
| `destination` | Danh mục, khu vực mặc định, trạng thái mở cửa và độ đông |
| `destination.geoapify` | Đồng bộ địa điểm, truy vấn chi tiết và ảnh Wikimedia |
| `destination.pricing` | Loại chi phí, tra cứu và quản lý giá |
| `destination.community` | Ảnh do quản trị viên chọn, đánh giá và kiểm duyệt |
| `trip` | Chuyến đi, lập lịch trình AI và dự toán |

Giữ cấu hình vùng, dữ liệu giá ban đầu, tài nguyên AI và migration trong `yourtrip-backend/src/main/resources`. Vite đọc trực tiếp `default-region.json` từ thư mục này.

## React

Trong `yourtrip-frontend/src`, `main.tsx` khởi tạo ứng dụng và chọn màn hình theo URL.

- `features/home`, `features/explore` và `features/account` chứa trang chủ, khám phá và đăng nhập.
- `features/places` chứa kiểu dữ liệu, hook danh mục, thẻ địa điểm, hiển thị giá và đánh giá.
- `features/trips` chứa danh sách chuyến đi, form lập kế hoạch và tóm tắt ngân sách.
- `features/admin` chứa layout, bảng và màn hình quản trị.
- `shared/ui` chứa icon và kiểm tra biểu mẫu. `shared/config` chứa cấu hình vùng dùng chung.
- `styles` chứa CSS toàn cục. CSS riêng nằm cạnh màn hình sử dụng.

## Tài liệu và ảnh

- `docs/previews` lưu ảnh kiểm tra giao diện trước đây. `docs/reports` lưu báo cáo CSV.
- Mở `YourTrip-Figma/index.html` để xem ảnh mới theo thiết bị. Giữ nguyên cấu trúc thư mục Desktop và Mobile khi sao chép trang này.
- `YourTrip-Figma/YourTrip.fig` là bộ khung ảnh. `YourTrip-Figma/Import` chứa tiện ích cho Figma Desktop.
