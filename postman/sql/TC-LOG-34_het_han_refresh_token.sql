-- TC-LOG-34: Refresh token quá 7 ngày (REQ-02, NFR-02, mã lỗi E118)
--
-- Chạy khi nào: chỉ khi thử ca TC-LOG-34, sau khi gửi request 9.27 trong Postman.
-- Vì sao cần:   refresh token sống 7 ngày. File này đổi giờ hết hạn về quá khứ
--               để không phải chờ đủ 7 ngày.
--
-- Các bước:
--   1. Postman: gửi 9.27 (đăng nhập user01, lấy refresh token mới).
--   2. Chạy cả file này trong database vn_wildlife_test.
--   3. Postman: gửi 9.30. Kết quả đúng: HTTP 401, thông báo của E118.
--
-- Không gửi 9.28 giữa bước 1 và bước 3. Request đó đổi token, nên 9.30 sẽ báo lỗi
-- vì token đã dùng, không phải vì token hết hạn.
--
-- Sau khi thử: gửi lại 9.27 để có phiên mới. Không cần nạp lại dữ liệu.

-- Chặn chạy nhầm: nếu không phải database kiểm thử thì báo lỗi và dừng.
DO $$
BEGIN
    IF current_database() <> 'vn_wildlife_test' THEN
        RAISE EXCEPTION 'Đang ở database %, hãy chuyển sang vn_wildlife_test', current_database();
    END IF;

    -- Cho mọi phiên của user01 hết hạn từ 1 phút trước.
    UPDATE auth_refresh_sessions
    SET expires_at = now() - interval '1 minute'
    WHERE user_id = (SELECT id FROM users WHERE email = 'user01@vnwildlife.test');
END $$;

-- Xem lại: phải có ít nhất một dòng và cột da_het_han là true.
-- Không có dòng nào nghĩa là chưa gửi 9.27.
SELECT id, expires_at, expires_at < now() AS da_het_han
FROM auth_refresh_sessions
WHERE user_id = (SELECT id FROM users WHERE email = 'user01@vnwildlife.test');
