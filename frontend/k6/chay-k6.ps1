# Đo tải các API mà ứng dụng Flutter gọi bằng k6, xong tự mở trang báo cáo.
#   .\chay-k6.ps1        máy chủ và k6 cùng chạy trên máy này
#   .\chay-k6.ps1 -Lan   máy này chỉ làm máy chủ, k6 chạy trên máy khác bằng do-tai.ps1
# Dùng PostgreSQL tạm (cổng 5544) và máy chủ tạm (cổng 8090), đo xong tự xóa.
# Không dùng database vn_wildlife_db, không đọc tệp .env.
param([string]$Backend = "$PSScriptRoot\..\..\..\vn-wildlife-ai\backend", [switch]$Lan, [switch]$KhongMo)
$ErrorActionPreference = 'Stop'
$MotMay = -not $Lan
if (-not (Get-Command k6 -ErrorAction SilentlyContinue) -and $MotMay) { throw 'Máy này chưa cài k6.' }
# Backend mới nằm ở nhánh feature/backend-core; bản trong nhánh Flutter đã cũ
if (-not (Test-Path "$Backend\mvnw.cmd")) { throw "Không thấy backend ở $Backend. Thêm -Backend <đường dẫn thư mục backend>." }
$Backend = (Resolve-Path $Backend).Path
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$pg = 'C:\Program Files\PostgreSQL\18\bin'
# Để thư mục tạm ngay tại đây vì có terminal không có biến TEMP, Windows sẽ trả về C:\Windows\Temp
$tam = Join-Path $PSScriptRoot ('ket_qua_tam_' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$thuMuc = if ($MotMay) { 'ket_qua_mot_may' } else { 'ket_qua_lan' }
$ketQua = "$PSScriptRoot\$thuMuc"
foreach ($cong in 5544, 8090) {
    if (Get-NetTCPConnection -LocalPort $cong -State Listen -ErrorAction SilentlyContinue) { throw "Cổng $cong đang bận. Tắt chương trình dùng cổng này rồi chạy lại." }
}
New-Item -ItemType Directory -Force "$tam\anh", "$tam\tmp", $ketQua | Out-Null
$matKhau = 'K6a' + [guid]::NewGuid().ToString('N').Substring(0, 12)   # mật khẩu ngẫu nhiên, chỉ dùng cho lần đo này
$anh = [guid]::NewGuid().ToString() + '.jpg'
$sql = "$Backend\src\main\resources\db\manual"
$ip = (Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | Select-Object -First 1).IPv4Address.IPAddress
$nguoiDung = [Environment]::GetFolderPath('UserProfile')
$bien = @{
    TEMP = "$tam\tmp"; TMP = "$tam\tmp"; USERPROFILE = $nguoiDung
    JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$nguoiDung"   # tránh lỗi loopback của Java trên Windows
    PGCLIENTENCODING = 'UTF8'; PGOPTIONS = '-c client_min_messages=warning'
    DB_URL = 'jdbc:postgresql://127.0.0.1:5544/k6_app'; DB_USERNAME = 'postgres'; DB_PASSWORD = 'khong-dung'; JWT_SECRET = ''
    SERVER_PORT = '8090'; SERVER_ADDRESS = $(if ($MotMay) { '127.0.0.1' } else { '0.0.0.0' }); HIBERNATE_LOG_LEVEL = 'WARN'
    IMAGE_STORAGE_PROVIDER = 'local'; SUBMISSION_IMAGE_DIRECTORY = "$tam\anh"; SPECIES_COVER_DIRECTORY = "$tam\anh"; USER_AVATAR_DIRECTORY = "$tam\anh"
}
$cu = @{}; $bien.Keys | ForEach-Object { $cu[$_] = [Environment]::GetEnvironmentVariable($_) }
$bien.GetEnumerator() | ForEach-Object { Set-Item "Env:$($_.Key)" $_.Value }
$mayChu = $null; $coDb = $false
function Invoke-Sql { & "$pg\psql.exe" -q -X -v ON_ERROR_STOP=1 -h 127.0.0.1 -p 5544 -U postgres -d k6_app @args | Out-Null; if ($LASTEXITCODE) { throw 'Nạp dữ liệu bị lỗi.' } }
try {
    Write-Host '1/4 Tạo cơ sở dữ liệu tạm...'
    & "$pg\initdb.exe" -D "$tam\db" -U postgres -A trust -E UTF8 --no-locale | Out-Null
    if ($LASTEXITCODE) { throw 'Không tạo được cơ sở dữ liệu tạm.' }
    # Không dùng -Wait: PowerShell sẽ chờ luôn PostgreSQL đang chạy nền và bị kẹt
    $batDb = Start-Process "$pg\pg_ctl.exe" "-D `"$tam\db`" -o `"-p 5544 -h 127.0.0.1`" -l `"$tam\db.log`" -w start" -WindowStyle Hidden -PassThru
    $coDb = $true
    if (-not $batDb.WaitForExit(60000) -or -not (Test-Path "$tam\db\postmaster.pid")) { throw 'PostgreSQL tạm không bật được.' }
    & "$pg\createdb.exe" -h 127.0.0.1 -p 5544 -U postgres k6_app
    Invoke-Sql -f "$sql\schema.sql"
    Invoke-Sql -f "$sql\002_species_seed.sql"
    Invoke-Sql -v "mat_khau=$matKhau" -v "anh=$anh" -f "$PSScriptRoot\du_lieu.sql"
    Copy-Item "$PSScriptRoot\photo_2MB.jpg" "$tam\anh\$anh"

    Write-Host '2/4 Bật máy chủ tạm...'
    $mayChu = Start-Process "$Backend\mvnw.cmd" '-q spring-boot:run' -WorkingDirectory $Backend -WindowStyle Hidden -PassThru -RedirectStandardOutput "$tam\may-chu.log" -RedirectStandardError "$tam\may-chu-loi.log"
    $san = $false
    foreach ($i in 1..90) { try { if ((Invoke-WebRequest 'http://127.0.0.1:8090/api/health' -TimeoutSec 2 -UseBasicParsing).StatusCode -eq 200) { $san = $true; break } } catch { Start-Sleep 1 } }
    if (-not $san) { Get-Content "$tam\may-chu.log" -Tail 20; throw 'Máy chủ tạm không bật được.' }

    # Ghi cấu hình máy A để đưa vào báo cáo
    $cpu = Get-CimInstance Win32_Processor | Select-Object -First 1; $os = Get-CimInstance Win32_OperatingSystem
    $cheDo = if ($MotMay) { 'Máy chủ và k6 trên cùng một máy, không qua LAN' } else { 'Qua LAN, máy B gọi vào' }
    $log = Get-Content "$tam\may-chu.log" -Raw
    $commit = git -C $Backend rev-parse HEAD
    $chuaCommit = @(git -C $Backend status --porcelain -- .).Count
    $oDia = (Get-PhysicalDisk | ForEach-Object { $_.FriendlyName + ' ' + $_.MediaType + ' ' + $_.BusType }) -join '; '
    $java = [regex]::Match($log, 'using Java ([\d.]+)').Groups[1].Value
    $spring = ([xml](Get-Content "$Backend\pom.xml" -Raw)).project.parent.version
    $banPg = & "$pg\psql.exe" --version
    $mang = (Get-NetAdapter | Where-Object { $_.Status -eq 'Up' } | ForEach-Object { $_.Name + ' ' + $_.LinkSpeed }) -join '; '
    @(
        "Thời điểm: $(Get-Date -Format 'dd/MM/yyyy HH:mm')", "Cách đo: $cheDo", "Địa chỉ máy A: ${ip}:8090"
        "Commit backend: $commit", "Tệp backend chưa commit: $chuaCommit"
        "CPU: $($cpu.Name.Trim()), $($cpu.NumberOfCores) nhân $($cpu.NumberOfLogicalProcessors) luồng", "RAM: $([math]::Round($os.TotalVisibleMemorySize / 1MB, 1)) GB"
        "Hệ điều hành: $($os.Caption) $($os.Version)", "Ổ đĩa: $oDia"
        "Java: $java", "Spring Boot: $spring"
        "PostgreSQL: $banPg", 'Kho ảnh: local (ổ đĩa của máy A)'
        'Dữ liệu: 20 người dùng, 15 loài, 1.000 đóng góp, 800 mục nhật ký, 900 thông báo'
        "Kết nối: $mang"
    ) | Set-Content "$ketQua\cau_hinh_may_a.txt" -Encoding UTF8

    if ($MotMay) {
        Write-Host '3/4 Đo tải, khoảng 3 phút...'
        & "$PSScriptRoot\do-tai.ps1" -MayA 127.0.0.1 -MatKhau $matKhau -ThuMuc $thuMuc -KhongMo:$KhongMo
    }
    else {
        Write-Host "3/4 Máy chủ đã sẵn sàng. Trên MÁY B, mở PowerShell trong thư mục k6 rồi chạy:`n"
        Write-Host "    powershell -ExecutionPolicy Bypass -File .\do-tai.ps1 -MayA $ip -MatKhau $matKhau`n"
        Read-Host 'Máy B đo xong thì quay lại đây bấm Enter để xóa dữ liệu tạm' | Out-Null
    }
    $loi = @(Select-String "$tam\may-chu.log" -Pattern ' ERROR ').Count
    Add-Content "$ketQua\cau_hinh_may_a.txt" "Số dòng ERROR trong log máy chủ khi đo: $loi" -Encoding UTF8
}
finally {
    Write-Host '4/4 Xóa dữ liệu tạm...'
    if ($mayChu) { cmd /c "taskkill /PID $($mayChu.Id) /T /F >nul 2>&1" }
    if ($coDb) { & "$pg\pg_ctl.exe" -D "$tam\db" -m fast -w stop | Out-Null }
    foreach ($i in 1..10) { Remove-Item -Recurse -Force $tam -ErrorAction SilentlyContinue; if (-not (Test-Path $tam)) { break }; Start-Sleep 1 }
    $cu.GetEnumerator() | ForEach-Object { [Environment]::SetEnvironmentVariable($_.Key, $_.Value) }
}
