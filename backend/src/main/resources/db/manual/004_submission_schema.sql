BEGIN;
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

-- Bảng từ phiên bản entity ban đầu chưa có dấu metadata. Không bịa giá trị hash cho dữ liệu cũ.
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS metadata_sha256 VARCHAR(64);
-- Bổ sung bảo vệ gửi trùng kể cả khi bảng được tạo thủ công trước đó mà chưa có unique constraint.
-- Nếu dữ liệu cũ đã trùng, lệnh này báo lỗi để kiểm tra thủ công, không tự xóa hay gộp bản ghi.
CREATE UNIQUE INDEX IF NOT EXISTS uk_submissions_user_client ON public.submissions(user_id, client_submission_id);
CREATE INDEX IF NOT EXISTS idx_submissions_user_time ON public.submissions(user_id, submitted_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_submissions_pending_time ON public.submissions(status, submitted_at DESC, id DESC);
COMMIT;
