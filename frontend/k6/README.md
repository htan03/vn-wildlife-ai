# Đo tải API của ứng dụng bằng k6

k6 gọi các API mà ứng dụng Flutter dùng, với 20 người dùng đồng thời. k6 không đo giao diện.

Cần có: k6, Java 21 trở lên, PostgreSQL 18 và thư mục `vn-wildlife-ai` (nhánh `feature/backend-core`) nằm cạnh thư mục `vn-wildlife-flutter`.

```powershell
.\chay-k6.ps1
```

Đo xong, trang báo cáo tự mở. Xem lại ở `ket_qua_mot_may/bao_cao.html`.

| Tệp | Nội dung |
|---|---|
| `species_list.js` | Danh sách loài, 30 giây, p95 không quá 1 giây (NFR-01) |
| `species_detail.js` | Chi tiết loài, 30 giây, p95 không quá 1 giây (NFR-01) |
| `upload_2mb.js` | Gửi ảnh 2,17 MB, 100 lượt, p95 không quá 3 giây (NFR-01) |
| `app_flow.js` | Các API khác: đăng nhập, bản đồ, thông báo, đóng góp, nhật ký |
| `du_lieu.sql` | Dữ liệu cho cơ sở dữ liệu tạm |

Đo qua LAN: chạy `.\chay-k6.ps1 -Lan` ở máy chủ, chép thư mục này sang máy khác rồi chạy dòng lệnh hiện trên màn hình.
