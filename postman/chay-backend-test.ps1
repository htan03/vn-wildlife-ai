
# Chạy backend với database kiểm thử. Dừng backend thường trước, vì cả hai dùng cổng 8080.
param([int]$Cong = 8080)
$ErrorActionPreference = 'Stop'
$goc = Split-Path $PSScriptRoot -Parent
$db = 'vn_wildlife_test'
# Lấy mật khẩu PostgreSQL từ biến PGPASSWORD hoặc DB_PASSWORD, nếu chưa đặt thì đọc trong application.properties.
if (-not $env:PGPASSWORD) { $env:PGPASSWORD = $env:DB_PASSWORD }
if (-not $env:PGPASSWORD) {
    $dong = Get-Content "$goc\backend\src\main\resources\application.properties" | Where-Object { $_ -like 'spring.datasource.password=*' }
    $mk = ($dong -split '=', 2)[1].Trim()
    if ($mk.StartsWith('${')) { throw 'Chưa có mật khẩu PostgreSQL. Hãy đặt biến DB_PASSWORD trước.' }
    $env:PGPASSWORD = $mk
}
if (Get-NetTCPConnection -LocalPort $Cong -State Listen -ErrorAction Ignore) { throw "Cổng $Cong đang được dùng. Hãy dừng backend đang chạy trước." }
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/$db"
$env:SPRING_DATASOURCE_PASSWORD = $env:PGPASSWORD
$env:SERVER_PORT = $Cong
# Ảnh thử lưu riêng, không lẫn với ảnh thật.
$env:APP_SUBMISSIONS_IMAGE_DIRECTORY = "$PSScriptRoot\uploads-test\submissions"
$env:APP_SPECIES_COVER_DIRECTORY = "$PSScriptRoot\uploads-test\species-covers"
$env:USER_AVATAR_DIRECTORY = "$PSScriptRoot\uploads-test\user-avatars"
Set-Location "$goc\backend"
.\mvnw.cmd spring-boot:run
