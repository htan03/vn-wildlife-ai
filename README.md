# VN Wildlife

Ứng dụng nhật ký sinh thái và Wiki động vật Việt Nam,
giúp người dùng tìm hiểu các loài động vật và ghi lại
những lần quan sát trong tự nhiên.

## Chức năng

- **Wiki động vật:** tra cứu tên, đặc điểm, môi trường sống,
  tình trạng bảo tồn và các lưu ý an toàn; hỗ trợ đọc ngoại tuyến.
- **Nhận diện qua ảnh:** sử dụng AI để gợi ý loài động vật
  cùng điểm tin cậy.
- **Đóng góp hình ảnh:** gửi ảnh và thông tin quan sát
  để quản trị viên kiểm duyệt.
- **Nhật ký sinh thái:** lưu lại các ghi nhận đã được xác nhận.
- **Quản lý tài khoản:** đăng ký, đăng nhập và cập nhật hồ sơ cá nhân.

Kết quả nhận diện AI mang tính gợi ý, không thay thế
việc xác định loài của chuyên gia.

## Công nghệ

| Thành phần | Công nghệ | Vai trò |
|---|---|---|
| Ứng dụng di động | Flutter, Dart | Xây dựng giao diện và xử lý tương tác trên Android |
| Quản lý trạng thái | Provider | Quản lý phiên đăng nhập và hồ sơ người dùng |
| Lưu trữ ngoại tuyến | Hive | Lưu nội dung Wiki trên thiết bị |
| Backend | Java 21, Spring Boot | Xử lý nghiệp vụ và cung cấp REST API |
| Xác thực, phân quyền | Spring Security, JWT, Session | JWT cho ứng dụng; session cho trang quản trị |
| Trang quản trị | Spring MVC, Thymeleaf, HTML, CSS, JavaScript | Quản lý người dùng, danh mục loài và đóng góp |
| Cơ sở dữ liệu | PostgreSQL, Spring Data JPA | Lưu trữ và truy vấn dữ liệu |
| Mô hình nhận diện | YOLOv8n — Object Detection | Phát hiện động vật thuộc 15 lớp trong ảnh |
| Chạy mô hình trên thiết bị | ONNX, flutter_onnxruntime | Thực hiện suy luận trực tiếp trên điện thoại |
| Dữ liệu và huấn luyện | Roboflow, Kaggle | Gán nhãn bounding box và huấn luyện mô hình |
| Kiểm thử | JUnit, Mockito, JaCoCo, Playwright, Newman | Kiểm thử backend, giao diện, API và đo độ phủ |
| Tích hợp liên tục | GitHub Actions | Tự động chạy kiểm thử và xuất báo cáo |

## Cấu trúc

- `frontend/`: ứng dụng Flutter.
- `backend/`: API và trang quản trị.
- `ai_pipeline/`: thu thập và chuẩn bị dữ liệu ảnh.
