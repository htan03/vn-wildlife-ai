# Đưa database kiểm thử vn_wildlife_test về trạng thái ban đầu. Không đụng tới vn_wildlife_db.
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
$env:PGCLIENTENCODING = 'UTF8'
$env:PGOPTIONS = '-c client_min_messages=warning'   # ẩn các dòng NOTICE "đã tồn tại"
$bin = (Get-ChildItem 'C:\Program Files\PostgreSQL\*\bin' | Select-Object -Last 1).FullName
$coSan = & "$bin\psql.exe" -h localhost -U postgres -d postgres -At -c "select 1 from pg_database where datname='$db'"
if ($LASTEXITCODE -ne 0) { throw 'Không kết nối được PostgreSQL' }
if ($coSan -ne '1') {
    & "$bin\createdb.exe" -h localhost -U postgres -E UTF8 -T template0 $db
    if ($LASTEXITCODE -ne 0) { throw 'Không tạo được database' }
}
foreach ($f in 'schema', '002_species_seed', '005_notifications', '006_diary_entries', '007_token_version', '004_test_data') {
    & "$bin\psql.exe" -h localhost -U postgres -d $db -q -v ON_ERROR_STOP=1 -o NUL -f "$goc\backend\src\main\resources\db\manual\$f.sql"
    if ($LASTEXITCODE -ne 0) { throw "Lỗi khi chạy $f.sql" }
}
Write-Host "Đã nạp xong database $db"
