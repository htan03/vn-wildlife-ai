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
