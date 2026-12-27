-- =====================================================================
-- VN Wildlife: nạp lại dữ liệu kiểm thử (Phụ lục B của SRS, Excel Test cases)
-- CHỈ chạy trên database kiểm thử. Script xóa đóng góp và dữ liệu do lần chạy test trước tạo ra.
-- Chạy SAU schema.sql và 002_species_seed.sql. Chạy lại bao nhiêu lần cũng được.
-- =====================================================================
BEGIN;

CREATE EXTENSION IF NOT EXISTS pgcrypto;   -- để băm mật khẩu BCrypt bằng crypt()

-- 1. Dọn dữ liệu do các ca kiểm thử tạo ra ở lần chạy trước
-- 1a. Toàn bộ đóng góp: hàng chờ về rỗng (TC-SUB-008); các ca TC-SUB tự tạo đóng góp mới khi chạy.
-- Thông báo và nhật ký tham chiếu tới đóng góp nên phải xóa trước.
DELETE FROM public.diary_entries;
DELETE FROM public.notifications;
DELETE FROM public.submission_locations;
DELETE FROM public.submissions;

-- 1b. Tài khoản do ca kiểm thử tạo (đăng ký, “+ Thêm người dùng”): email bắt đầu bằng tc.
DELETE FROM public.users WHERE email LIKE 'tc.%@vnwildlife.test';

-- 1c. Loài do ca kiểm thử tạo (không có mã lớp mô hình), trừ 3 loài kiểm thử cố định ở mục 3.
CREATE TEMP TABLE tmp_test_species ON COMMIT DROP AS
SELECT id FROM public.species
WHERE model_class_code IS NULL
  AND id NOT IN ('00000000-0000-4000-b000-000000000001',
                 '00000000-0000-4000-b000-000000000002',
                 '00000000-0000-4000-b000-000000000003')
  AND (display_name LIKE 'Loài kiểm thử%'      -- TC-SPC-013 và các ca form
    OR display_name LIKE 'PW %'              -- loài do Playwright tạo
    OR display_name ~ '^A{100,}');           -- TC-SPC-026: tên 150 ký tự
DELETE FROM public.species_local_names       WHERE species_id IN (SELECT id FROM tmp_test_species);
DELETE FROM public.species_reference_sources WHERE species_id IN (SELECT id FROM tmp_test_species);
DELETE FROM public.species_hazard_tags       WHERE species_id IN (SELECT id FROM tmp_test_species);
DELETE FROM public.species                   WHERE id IN (SELECT id FROM tmp_test_species);

-- 2. Tài khoản (Phụ lục B.1 và 8 tài khoản pairwise của TC-USR-014)
--    Mật khẩu đặt ở MỘT chỗ duy nhất: cột thứ 3 của bảng dưới.
INSERT INTO public.users (id, email, password_hash, display_name, role, status, created_at, avatar_image_key)
SELECT v.id::uuid, v.email, crypt(v.pw, gen_salt('bf', 10)), v.name, v.role, v.status,
       now() - (v.ord || ' minutes')::interval, NULL
FROM (VALUES
          ('00000000-0000-4000-a000-000000000001', 'admin@vnwildlife.test',               'Admin@123',    'Quản trị viên',    'ADMIN', 'ACTIVE',  15),
          ('00000000-0000-4000-a000-000000000002', 'admin2@vnwildlife.test',              'Admin2@123',   'Quản trị viên 2',  'ADMIN', 'ACTIVE',  14),
          ('00000000-0000-4000-a000-000000000003', 'user01@vnwildlife.test',              'User01@123',   'Người dùng 01',    'USER',  'ACTIVE',  13),
          ('00000000-0000-4000-a000-000000000004', 'user02@vnwildlife.test',              'User02@123',   'Người dùng 02',    'USER',  'ACTIVE',  12),
          ('00000000-0000-4000-a000-000000000005', 'blocked01@vnwildlife.test',           'Blocked@123',  'Bị khóa 01',       'USER',  'BLOCKED', 11),
          ('00000000-0000-4000-a000-000000000006', 'blocked02@vnwildlife.test',           'Blocked@123',  'Bị khóa 02',       'USER',  'BLOCKED', 10),
          ('00000000-0000-4000-a000-000000000007', 'blocked03@vnwildlife.test',           'Blocked@123',  'Bị khóa 03',       'USER',  'BLOCKED',  9),
          ('00000000-0000-4000-a000-000000000011', 'pw.user.active.an@vnwildlife.test',   'Pairwise@123', 'An',               'USER',  'ACTIVE',   8),
          ('00000000-0000-4000-a000-000000000012', 'pw.user.active.binh@vnwildlife.test', 'Pairwise@123', 'Bình',             'USER',  'ACTIVE',   7),
          ('00000000-0000-4000-a000-000000000013', 'pw.user.blocked.an@vnwildlife.test',  'Pairwise@123', 'An',               'USER',  'BLOCKED',  6),
          ('00000000-0000-4000-a000-000000000014', 'pw.user.blocked.binh@vnwildlife.test','Pairwise@123', 'Bình',             'USER',  'BLOCKED',  5),
          ('00000000-0000-4000-a000-000000000015', 'pw.admin.active.an@vnwildlife.test',  'Pairwise@123', 'An',               'ADMIN', 'ACTIVE',   4),
          ('00000000-0000-4000-a000-000000000016', 'pw.admin.active.binh@vnwildlife.test','Pairwise@123', 'Bình',             'ADMIN', 'ACTIVE',   3),
          ('00000000-0000-4000-a000-000000000017', 'pw.admin.blocked.an@vnwildlife.test', 'Pairwise@123', 'An',               'ADMIN', 'BLOCKED',  2),
          ('00000000-0000-4000-a000-000000000018', 'pw.admin.blocked.binh@vnwildlife.test','Pairwise@123','Bình',             'ADMIN', 'BLOCKED',  1)
     ) AS v(id, email, pw, name, role, status, ord)
    ON CONFLICT (email) DO UPDATE
                               SET password_hash    = EXCLUDED.password_hash,
                               display_name     = EXCLUDED.display_name,
                               role             = EXCLUDED.role,
                               status           = EXCLUDED.status,
                               avatar_image_key = NULL;          -- user02 “chưa có ảnh đại diện” (TC-USR-018)

-- 3. Loài
-- 3a. 15 loài nhận diện (đã có từ 002_species_seed.sql): đưa về Đang hoạt động.
UPDATE public.species SET active = TRUE, updated_at = now()
WHERE model_class_code IS NOT NULL;

-- 3b. Mức bảo tồn và quyền công bố vị trí theo Phụ lục B.3.
UPDATE public.species SET conservation_status = 'CR', location_visibility = 'ADMIN_ONLY'
WHERE model_class_code = 'Te_Te_Java';
UPDATE public.species SET conservation_status = 'LC', location_visibility = 'PUBLIC'
WHERE model_class_code = 'Soc_Bung_Do';

-- 3c. Ba loài kiểm thử cố định (TC-SPC-002, 004, 005, 006, 011, 018), không có mã lớp mô hình.
INSERT INTO public.species (id, model_class_code, display_name, animal_group, active)
VALUES
    ('00000000-0000-4000-b000-000000000001', NULL, 'Loài kiểm thử Lục %', 'REPTILE', TRUE),  -- Loài A
    ('00000000-0000-4000-b000-000000000002', NULL, 'Loài kiểm thử Lục _', 'BIRD',    TRUE),  -- Loài B
    ('00000000-0000-4000-b000-000000000003', NULL, 'Loài kiểm thử Khác',  'REPTILE', TRUE)   -- Loài C
    ON CONFLICT (id) DO UPDATE
                            SET display_name = EXCLUDED.display_name,
                            animal_group = EXCLUDED.animal_group,
                            active       = TRUE,
                            updated_at   = now();

-- Tên địa phương “Trút” của Loài A (TC-SPC-002); vị trí đầu tiên là 0.
DELETE FROM public.species_local_names
WHERE species_id IN ('00000000-0000-4000-b000-000000000001',
                     '00000000-0000-4000-b000-000000000002',
                     '00000000-0000-4000-b000-000000000003');
INSERT INTO public.species_local_names (species_id, position, local_name)
VALUES ('00000000-0000-4000-b000-000000000001', 0, 'Trút');

COMMIT;

-- 4. Kiểm tra nhanh sau khi nạp
SELECT email, role, status, display_name FROM public.users ORDER BY created_at DESC;
SELECT count(*) AS so_loai_nhan_dien FROM public.species WHERE model_class_code IS NOT NULL AND active;
SELECT display_name, animal_group, active FROM public.species WHERE model_class_code IS NULL ORDER BY display_name;
SELECT count(*) AS so_dong_gop FROM public.submissions;