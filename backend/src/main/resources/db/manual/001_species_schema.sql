-- Chạy thủ công bằng psql trong đúng database sau khi sao lưu theo quy trình của bạn:
-- psql -h localhost -U <tài_khoản> -d vn_wildlife_db -v ON_ERROR_STOP=1 -f src/main/resources/db/manual/001_species_schema.sql
-- Không tự chạy khi ứng dụng khởi động. Không thay đổi bảng users hoặc dữ liệu cũ.
-- Database mới: chạy file này, sau đó có thể chạy 002_species_seed.sql để thêm danh mục ban đầu.
-- Database đã có bảng species phiên bản cũ: chạy 003_species_upgrade.sql để cập nhật cấu trúc.
BEGIN;

CREATE TABLE IF NOT EXISTS public.species (
    id UUID PRIMARY KEY,
    model_class_code VARCHAR(100) UNIQUE,
    display_name VARCHAR(150) NOT NULL,
    animal_group VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN'
        CONSTRAINT species_animal_group_check
        CHECK (animal_group IN ('MAMMAL','BIRD','REPTILE','AMPHIBIAN','FISH','INSECT','OTHER','UNKNOWN')),
    scientific_name VARCHAR(255),
    summary VARCHAR(500),
    description_html TEXT,
    identification_features TEXT,
    habitat TEXT,
    distribution_text TEXT,
    conservation_status VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN'
        CHECK (conservation_status IN ('UNKNOWN','NE','DD','LC','NT','VU','EN','CR','EW','EX')),
    conservation_source VARCHAR(1000),
    danger_status VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN' CHECK (danger_status IN ('YES','NO','UNKNOWN')),
    danger_description TEXT,
    safety_advice TEXT,
    cover_image_key VARCHAR(80),
    location_visibility VARCHAR(20) NOT NULL DEFAULT 'ADMIN_ONLY' CHECK (location_visibility IN ('PUBLIC','ADMIN_ONLY')),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Danh sách lưu thành các bản ghi con, giữ thứ tự tên và nguồn; không nối chuỗi bằng dấu phẩy.
CREATE TABLE IF NOT EXISTS public.species_local_names (
    species_id UUID NOT NULL REFERENCES public.species(id),
    position INTEGER NOT NULL,
    local_name VARCHAR(150) NOT NULL,
    PRIMARY KEY (species_id, position)
);

CREATE TABLE IF NOT EXISTS public.species_reference_sources (
    species_id UUID NOT NULL REFERENCES public.species(id),
    position INTEGER NOT NULL,
    source_url VARCHAR(2048) NOT NULL,
    PRIMARY KEY (species_id, position)
);

CREATE TABLE IF NOT EXISTS public.species_hazard_tags (
    species_id UUID NOT NULL REFERENCES public.species(id),
    hazard_tag VARCHAR(30) NOT NULL CHECK (hazard_tag IN ('BITE','SCRATCH','VENOM','DEFENSIVE_ATTACK')),
    PRIMARY KEY (species_id, hazard_tag)
);

CREATE INDEX IF NOT EXISTS idx_species_active_name ON public.species(active, display_name, id);
COMMIT;
