BEGIN;

-- (1) Bảng nhật ký sinh thái (REQ-21)
CREATE TABLE IF NOT EXISTS public.diary_entries (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id),
    submission_id UUID NOT NULL REFERENCES public.submissions(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_diary_entries_submission UNIQUE (submission_id)
);

-- (2) Index giúp lấy nhanh nhật ký của một người
CREATE INDEX IF NOT EXISTS idx_diary_entries_user ON public.diary_entries(user_id);

-- (3) Bù mục nhật ký cho các đóng góp đã duyệt trước khi có chức năng này
INSERT INTO public.diary_entries (id, user_id, submission_id, created_at)
SELECT gen_random_uuid(), s.user_id, s.id, COALESCE(s.reviewed_at, CURRENT_TIMESTAMP)
FROM public.submissions s
WHERE s.status = 'APPROVED' AND s.confirmed_species_id IS NOT NULL
    ON CONFLICT (submission_id) DO NOTHING;

SELECT * FROM diary_entries;
COMMIT;