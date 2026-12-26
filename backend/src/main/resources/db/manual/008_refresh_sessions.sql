BEGIN;

CREATE TABLE IF NOT EXISTS public.auth_refresh_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    token_version INTEGER NOT NULL,
    secret_hash VARCHAR(44) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_refresh_sessions_user_expiry
    ON public.auth_refresh_sessions (user_id, expires_at);

COMMIT;
