-- Chỉ tạo bảng rỗng trong H2 kiểm thử để Hibernate validate entity User hiện có.
-- Xác thực trong test vẫn dùng UserRepository giả lập, không seed tài khoản thật.
CREATE TABLE IF NOT EXISTS public.users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
