BEGIN;

CREATE TABLE IF NOT EXISTS public.users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'ADMIN')),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'BLOCKED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Tài khoản mới và tài khoản đã có đều dùng NULL để biểu thị chưa có ảnh đại diện.
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS avatar_image_key VARCHAR(80);

-- Phiên bản token: tăng 1 mỗi lần khóa tài khoản để thu hồi token và phiên cũ (REQ-25).
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS public.auth_refresh_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    token_version INTEGER NOT NULL,
    secret_hash VARCHAR(44) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_refresh_sessions_user_expiry
    ON public.auth_refresh_sessions (user_id, expires_at);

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

CREATE TABLE IF NOT EXISTS public.submissions (
    id UUID PRIMARY KEY,
    client_submission_id UUID NOT NULL,
    user_id UUID NOT NULL REFERENCES public.users(id),
    image_key VARCHAR(255) NOT NULL,
    image_sha256 VARCHAR(64) NOT NULL,
    metadata_sha256 VARCHAR(64),
    captured_at TIMESTAMP WITH TIME ZONE NOT NULL,
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    model_version VARCHAR(100) NOT NULL,
    predicted_species_id UUID NOT NULL REFERENCES public.species(id),
    confidence DOUBLE PRECISION NOT NULL CHECK (confidence BETWEEN 0 AND 1),
    confirmed_species_id UUID REFERENCES public.species(id),
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING_REVIEW'
        CHECK (status IN ('PENDING_REVIEW','APPROVED','REJECTED','REVOKED')),
    CONSTRAINT uk_submissions_user_client UNIQUE (user_id, client_submission_id)
);

CREATE TABLE IF NOT EXISTS public.submission_locations (
    submission_id UUID PRIMARY KEY REFERENCES public.submissions(id),
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    accuracy_meters DOUBLE PRECISION CHECK (accuracy_meters >= 0),
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL
);

ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS metadata_sha256 VARCHAR(64);
CREATE UNIQUE INDEX IF NOT EXISTS uk_submissions_user_client ON public.submissions(user_id, client_submission_id);
CREATE INDEX IF NOT EXISTS idx_submissions_user_time ON public.submissions(user_id, submitted_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_submissions_pending_time ON public.submissions(status, submitted_at DESC, id DESC);

-- Thông báo kết quả kiểm duyệt (REQ-20).
-- Bản đầy đủ cho PostgreSQL (thêm index một phần cho số chưa đọc) ở 005_notifications.sql.
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(500);
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS reviewed_by UUID REFERENCES public.users(id);
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP WITH TIME ZONE;
CREATE TABLE IF NOT EXISTS public.notifications (
                                                    id            UUID PRIMARY KEY,
                                                    user_id       UUID NOT NULL REFERENCES public.users(id),
    submission_id UUID NOT NULL REFERENCES public.submissions(id),
    type          VARCHAR(20) NOT NULL CHECK (type IN ('APPROVED', 'REJECTED')),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at       TIMESTAMP WITH TIME ZONE,
                                CONSTRAINT uk_notifications_submission UNIQUE (submission_id)
    );
CREATE INDEX IF NOT EXISTS idx_notifications_user_time ON public.notifications(user_id, created_at DESC, id DESC);

-- Nhật ký sinh thái (REQ-21). Bản có thêm bước bù dữ liệu cũ ở 006_diary_entries.sql.
CREATE TABLE IF NOT EXISTS public.diary_entries (
                                                    id            UUID PRIMARY KEY,
                                                    user_id       UUID NOT NULL REFERENCES public.users(id),
    submission_id UUID NOT NULL REFERENCES public.submissions(id),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                CONSTRAINT uk_diary_entries_submission UNIQUE (submission_id)
    );
CREATE INDEX IF NOT EXISTS idx_diary_entries_user ON public.diary_entries(user_id);
COMMIT;
