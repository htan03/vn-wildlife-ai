BEGIN;
INSERT INTO public.species (id, model_class_code, display_name)
VALUES
    ('7341628a-51f3-4a18-8bc2-000000000001', 'Bo_Rua_7_Cham', 'Bọ rùa 7 chấm'),
    ('7341628a-51f3-4a18-8bc2-000000000002', 'Boi_Ca_Thuong', 'Bói cá thường'),
    ('7341628a-51f3-4a18-8bc2-000000000003', 'Buom_Khe', 'Bướm khế'),
    ('7341628a-51f3-4a18-8bc2-000000000004', 'Cheo_Cheo', 'Cheo cheo'),
    ('7341628a-51f3-4a18-8bc2-000000000005', 'Ech_Reu', 'Ếch rêu'),
    ('7341628a-51f3-4a18-8bc2-000000000006', 'Ga_So_Nguc_Vay', 'Gà so ngực vảy'),
    ('7341628a-51f3-4a18-8bc2-000000000007', 'Hac_Co_Trang', 'Hạc cổ trắng'),
    ('7341628a-51f3-4a18-8bc2-000000000008', 'Hong_Hoang', 'Hồng hoàng'),
    ('7341628a-51f3-4a18-8bc2-000000000009', 'Khi_Duoi_Dai', 'Khỉ đuôi dài'),
    ('7341628a-51f3-4a18-8bc2-000000000010', 'Ky_Da_Hoa', 'Kỳ đà hoa'),
    ('7341628a-51f3-4a18-8bc2-000000000011', 'Ran_Cap_Nia', 'Rắn cạp nia nam'),
    ('7341628a-51f3-4a18-8bc2-000000000012', 'Ran_Luc', 'Rắn lục đuôi đỏ'),
    ('7341628a-51f3-4a18-8bc2-000000000013', 'Rua_Nui_Vang', 'Rùa núi vàng'),
    ('7341628a-51f3-4a18-8bc2-000000000014', 'Soc_Bung_Do', 'Sóc bụng đỏ'),
    ('7341628a-51f3-4a18-8bc2-000000000015', 'Te_Te_Java', 'Tê tê Java')
ON CONFLICT DO NOTHING;
COMMIT;
