BEGIN;

-- (1) Ba cột lưu quyết định kiểm duyệt trên đóng góp.
-- Thông báo cần "lý do từ chối"; các cột còn lại dùng cho REQ-18 (ai quyết định, lúc nào).
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(500);
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS reviewed_by UUID REFERENCES public.users(id);
ALTER TABLE public.submissions ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP WITH TIME ZONE;

-- (2) Bảng thông báo
CREATE TABLE IF NOT EXISTS public.notifications (
    id            UUID PRIMARY KEY,
    user_id       UUID NOT NULL REFERENCES public.users(id),
    submission_id UUID NOT NULL REFERENCES public.submissions(id),
    type          VARCHAR(20) NOT NULL CHECK (type IN ('APPROVED', 'REJECTED')),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at       TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uk_notifications_submission UNIQUE (submission_id)
    );

-- (3) Index giúp truy vấn nhanh
CREATE INDEX IF NOT EXISTS idx_notifications_user_time
    ON public.notifications(user_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread
    ON public.notifications(user_id) WHERE read_at IS NULL;

-- (4) kiểm tra đủ 6 cột
SELECT column_name FROM information_schema.columns WHERE table_name = 'notifications';

COMMIT;

