-- Chỉ chạy thủ công cho database đã có bảng species; không tự thực thi khi khởi động backend.
-- psql -h localhost -U <tài_khoản> -d vn_wildlife_db -v ON_ERROR_STOP=1 -f src/main/resources/db/manual/003_species_upgrade.sql
-- Database mới chỉ cần 001_species_schema.sql và 002_species_seed.sql.
-- File này thay thế 003_species_animal_group.sql, bao gồm cả bổ sung nhóm động vật.
-- Giữ nguyên UUID, model_class_code, các tag cũ và nội dung Wiki.
-- conservation_year được loại bỏ theo thiết kế mới; sao lưu trước nếu còn cần thông tin năm cũ.
BEGIN;

ALTER TABLE public.species
    ADD COLUMN IF NOT EXISTS animal_group VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN'
        CONSTRAINT species_animal_group_check
        CHECK (animal_group IN ('MAMMAL','BIRD','REPTILE','AMPHIBIAN','FISH','INSECT','OTHER','UNKNOWN'));

-- Nếu cột cũ còn tồn tại, giữ nguyên dữ liệu để chuyển YES thành tag VENOM.
-- Nếu cột đã bị xóa, thêm tạm cột rỗng giúp script chạy lại được mà không tạo tag mới.
ALTER TABLE public.species ADD COLUMN IF NOT EXISTS venomous_status VARCHAR(20);
INSERT INTO public.species_hazard_tags (species_id, hazard_tag)
SELECT id, 'VENOM' FROM public.species WHERE venomous_status = 'YES'
ON CONFLICT DO NOTHING;

-- Chỉ bỏ hai cột đã ngừng sử dụng, không xóa bản ghi hoặc tạo lại bảng.
ALTER TABLE public.species DROP COLUMN IF EXISTS venomous_status;
ALTER TABLE public.species DROP COLUMN IF EXISTS conservation_year;
COMMIT;
