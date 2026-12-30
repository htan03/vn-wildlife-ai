# Chạy các kịch bản k6 và lập trang báo cáo. chay-k6.ps1 tự gọi tệp này; chỉ chạy tay ở máy B khi đo qua LAN.
param([Parameter(Mandatory)][string]$MayA, [Parameter(Mandatory)][string]$MatKhau, [string]$ThuMuc = 'ket_qua_lan', [switch]$KhongMo)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$OutputEncoding = [Text.Encoding]::UTF8
Set-Location $PSScriptRoot
if (-not (Get-Command k6 -ErrorAction SilentlyContinue)) { throw 'Máy này chưa cài k6.' }
New-Item -ItemType Directory -Force ".\$ThuMuc" | Out-Null
$base = "http://${MayA}:8090"
try { Invoke-WebRequest "$base/api/health" -TimeoutSec 5 -UseBasicParsing | Out-Null }
catch { throw "Không gọi được $base/api/health. Kiểm tra hai máy cùng mạng và tường lửa của máy A." }
$env:BASE = $base; $env:K6_PASSWORD = $MatKhau   # k6 đọc qua biến môi trường nên mật khẩu không vào output
try {
    $cpu = Get-CimInstance Win32_Processor | Select-Object -First 1; $os = Get-CimInstance Win32_OperatingSystem
    $anh = Get-Item .\photo_2MB.jpg
    @(
        "Thời điểm: $(Get-Date -Format 'dd/MM/yyyy HH:mm')", "Gọi vào: $base"
        "CPU: $($cpu.Name.Trim()), $($cpu.NumberOfCores) nhân $($cpu.NumberOfLogicalProcessors) luồng", "RAM: $([math]::Round($os.TotalVisibleMemorySize / 1MB, 1)) GB"
        "Hệ điều hành: $($os.Caption) $($os.Version)", "k6: $(k6 version)"
        "Kết nối: $((Get-NetAdapter | Where-Object { $_.Status -eq 'Up' } | ForEach-Object { "$($_.Name) $($_.LinkSpeed)" }) -join '; ')"
        "Wi-Fi: $((netsh wlan show interfaces | Select-String '^\s*(Band|Radio type|Channel|Signal|Băng tần|Tín hiệu)\s*:' | ForEach-Object { $_.Line.Trim() -replace '\s+', ' ' }) -join '; ')"
        "Ảnh mẫu: $($anh.Length) byte ($([math]::Round($anh.Length / 1MB, 2)) MB), 1300 x 1300, JPEG"
        'Có chạy nháp trước, kết quả nháp không tính vào báo cáo'
    ) | Set-Content ".\$ThuMuc\cau_hinh_may_b.txt" -Encoding UTF8

    $bai = 'species_list', 'species_detail', 'upload_2mb'
    Write-Host 'Chạy nháp, không lấy kết quả...'
    foreach ($b in $bai) { k6 run -q --no-color -e NHAP=1 ".\$b.js" | Out-Null }
    $khongDat = @()
    # Báo cáo HTML có sẵn của k6; cổng -1 nghĩa là chỉ xuất tệp, không mở trang xem trực tiếp
    $env:K6_WEB_DASHBOARD = 'true'; $env:K6_WEB_DASHBOARD_PORT = '-1'; $env:K6_WEB_DASHBOARD_PERIOD = '1s'
    foreach ($b in $bai) {
        Write-Host "`n===== $b ====="
        $env:K6_WEB_DASHBOARD_EXPORT = ".\$ThuMuc\${b}.html"
        k6 run -q --no-color --summary-export ".\$ThuMuc\${b}_summary.json" ".\$b.js" | Tee-Object -Variable ra
        if ($LASTEXITCODE) { $khongDat += $b }
        $ra | Set-Content ".\$ThuMuc\${b}_output.txt" -Encoding UTF8
        # k6 ghi cả JWT của bước đăng nhập vào JSON, che đi trước khi gửi làm minh chứng
        $json = ".\$ThuMuc\${b}_summary.json"
        (Get-Content $json -Raw -Encoding UTF8) -replace 'eyJ[\w-]+\.[\w-]+\.[\w-]+', '(đã che)' | Set-Content $json -Encoding UTF8
        Start-Sleep 3
    }
    Write-Host "`n===== app_flow (các API khác của ứng dụng, đo thêm) ====="
    $env:KET_QUA = "$ThuMuc/app_flow_output.txt"
    $env:K6_WEB_DASHBOARD_EXPORT = ".\$ThuMuc\app_flow.html"
    k6 run -q --no-color .\app_flow.js
    if ($LASTEXITCODE) { $khongDat += 'app_flow' }
    # Lập bảng số liệu cho báo cáo từ ba tệp JSON
    $dong = @('Phép đo | Số lượt | avg (ms) | median (ms) | p95 (ms) | max (ms) | Lỗi | 5xx | Đánh giá')
    foreach ($h in @(
            @('species_list', 'GET /api/species', '', 1000),
            @('species_detail', 'GET /api/species/{id}', '{api:chi_tiet}', 1000),
            @('upload_2mb', 'POST /api/submissions (ảnh 2 MB)', '{api:gui_anh}', 3000))) {
        $m = (Get-Content ".\$ThuMuc\$($h[0])_summary.json" -Raw -Encoding UTF8 | ConvertFrom-Json).metrics
        $t = $m."http_req_duration$($h[2])"; $f = $m."http_req_failed$($h[2])"
        $tong = $f.passes + $f.fails; $so = { param($x) ([math]::Round($x, 1)).ToString('0.0').Replace('.', ',') }
        $dat = if ($t.'p(95)' -le $h[3] -and $f.passes -eq 0) { 'Đạt' } else { 'Chưa đạt' }
        $dong += "$($h[1]) | $tong | $(& $so $t.avg) | $(& $so $t.med) | $(& $so $t.'p(95)') | $(& $so $t.max) | $($f.passes) ($(& $so ($f.passes / $tong * 100))%) | $($m.loi_5xx.count) | $dat"
    }
    $dong | Set-Content ".\$ThuMuc\bang_cho_bao_cao.txt" -Encoding UTF8
    Write-Host ''; $dong | Write-Host
    # Trang tổng hợp, mở bằng trình duyệt
    $ma = { param($x) [Net.WebUtility]::HtmlEncode($x) }
    $hang = foreach ($d in $dong) {
        $the = if ($d -eq $dong[0]) { 'th' } else { 'td' }
        '<tr>' + (($d -split ' \| ' | ForEach-Object { $lop = switch ($_) { 'Đạt' { ' class=dat' } 'Chưa đạt' { ' class=sai' } }; "<$the$lop>$(& $ma $_)</$the>" }) -join '') + '</tr>'
    }
    $app = & $ma (Get-Content ".\$ThuMuc\app_flow_output.txt" -Raw -Encoding UTF8)
    $cauHinh = & $ma (Get-Content ".\$ThuMuc\cau_hinh_may_b.txt" -Raw -Encoding UTF8)
    $loai = if ($MayA -eq '127.0.0.1') { 'Máy chủ và k6 trên cùng một máy, không qua LAN' } else { 'Đo qua LAN' }
    @"
<!doctype html><html lang="vi"><meta charset="utf-8"><title>Kết quả đo k6 - VN Wildlife</title>
<style>body{font:16px Segoe UI,sans-serif;margin:32px auto;max-width:1080px;padding:0 16px;color:#222}
table{border-collapse:collapse;width:100%}th,td{border:1px solid #ccc;padding:8px;text-align:left}th{background:#e8f0ea}
.dat{color:#146c2e;font-weight:600}.sai{color:#b3261e;font-weight:600}pre{background:#f5f5f5;padding:14px;overflow:auto}a{margin-right:18px}</style>
<h1>Kết quả đo k6 - VN Wildlife</h1><p>$loai. 20 người dùng đồng thời. $(Get-Date -Format 'HH:mm dd/MM/yyyy')</p>
<h2>So với yêu cầu NFR-01</h2><table>$($hang -join '')</table>
<h2>Biểu đồ chi tiết</h2><p><a href="species_list.html">Danh sách loài</a><a href="species_detail.html">Chi tiết loài</a><a href="upload_2mb.html">Gửi ảnh 2 MB</a><a href="app_flow.html">Các API khác của ứng dụng</a></p>
<h2>Các API khác của ứng dụng (đo thêm)</h2><pre>$app</pre><h2>Cấu hình máy chạy k6</h2><pre>$cauHinh</pre></html>
"@ | Set-Content ".\$ThuMuc\bao_cao.html" -Encoding UTF8
    if (-not $KhongMo) { Invoke-Item ".\$ThuMuc\bao_cao.html" }
    Write-Host "`nĐã lưu trong $PSScriptRoot\$ThuMuc"
    if ($khongDat) { Write-Host "Có mốc không đạt: $($khongDat -join ', ')" } else { Write-Host 'Tất cả các mốc đều đạt.' }
}
finally { Remove-Item Env:BASE, Env:K6_PASSWORD, Env:KET_QUA, Env:K6_WEB_DASHBOARD, Env:K6_WEB_DASHBOARD_PORT, Env:K6_WEB_DASHBOARD_PERIOD, Env:K6_WEB_DASHBOARD_EXPORT -ErrorAction SilentlyContinue }
