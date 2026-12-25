BEGIN;

-- Phiên bản token của tài khoản (REQ-25). Mỗi lần khóa tài khoản, số này tăng 1.
-- Token và phiên quản trị mang số cũ bị từ chối vĩnh viễn, kể cả sau khi mở khóa.
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 0;

COMMIT;
