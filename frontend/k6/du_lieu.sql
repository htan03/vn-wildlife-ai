-- Dữ liệu cho phép đo k6, CHỈ chạy trên cơ sở dữ liệu tạm.
-- 20 người dùng, mỗi người 50 đóng góp: 40 đã duyệt, 5 bị từ chối, 5 chờ duyệt.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
BEGIN;
INSERT INTO users (id, email, password_hash, display_name)
SELECT gen_random_uuid(), 'k6.' || i || '@vnwildlife.test', crypt(:'mat_khau', gen_salt('bf', 10)), 'Người dùng k6 ' || i
FROM generate_series(1, 20) i;

-- 12 loài được hiện vị trí công khai, 3 loài còn lại chỉ quản trị viên xem
UPDATE species SET location_visibility = 'PUBLIC', conservation_status = 'LC',
       summary = 'Bài giới thiệu dùng để đo tải.', description_html = '<p>' || repeat('Nội dung bài viết về loài. ', 80) || '</p>'
WHERE id IN (SELECT id FROM species ORDER BY id LIMIT 12);

INSERT INTO submissions (id, client_submission_id, user_id, image_key, image_sha256, captured_at, submitted_at,
                         model_version, predicted_species_id, confidence, confirmed_species_id, status, rejection_reason, reviewed_at)
SELECT gen_random_uuid(), gen_random_uuid(), u.id, :'anh', encode(digest(u.id::text || n, 'sha256'), 'hex'),
       now() - (n || ' days')::interval, now() - (n || ' days')::interval + interval '1 hour',
       'V3', s.id, 0.85,
       CASE WHEN n <= 40 THEN s.id END,
       CASE WHEN n <= 40 THEN 'APPROVED' WHEN n <= 45 THEN 'REJECTED' ELSE 'PENDING_REVIEW' END,
       CASE WHEN n BETWEEN 41 AND 45 THEN 'Ảnh quá mờ, vui lòng chụp lại' END,
       CASE WHEN n <= 45 THEN now() - (n || ' days')::interval + interval '2 hours' END
FROM users u CROSS JOIN generate_series(1, 50) n
JOIN (SELECT id, row_number() OVER (ORDER BY id) AS k FROM species) s ON s.k = n % 15 + 1;

-- Vị trí ngẫu nhiên trong khung Việt Nam
INSERT INTO submission_locations SELECT id, 9 + random() * 13, 103 + random() * 5, 10, captured_at FROM submissions;
INSERT INTO notifications (id, user_id, submission_id, type, created_at)
SELECT gen_random_uuid(), user_id, id, status, reviewed_at FROM submissions WHERE status IN ('APPROVED', 'REJECTED');
INSERT INTO diary_entries (id, user_id, submission_id, created_at)
SELECT gen_random_uuid(), user_id, id, reviewed_at FROM submissions WHERE status = 'APPROVED';
COMMIT;
ANALYZE;
