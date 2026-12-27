param(
    [Parameter(Mandatory)]
    [ValidateSet('inventory', 'copy', 'verify')]
    [string]$Mode,

    [string]$EnvFile = (Join-Path $PSScriptRoot '../.env'),

    [string]$MavenCommand = (Join-Path $PSScriptRoot '../mvnw.cmd')
)

$ErrorActionPreference = 'Stop'
$allowed = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'SPECIES_COVER_DIRECTORY',
    'USER_AVATAR_DIRECTORY', 'SUBMISSION_IMAGE_DIRECTORY', 'CLOUDINARY_CLOUD_NAME',
    'CLOUDINARY_API_KEY', 'CLOUDINARY_API_SECRET', 'CLOUDINARY_IMAGE_PREFIX')
$previous = @{}
$values = @{}

# Nạp biến cần dùng, không chạy nội dung .env như mã PowerShell.
foreach ($line in Get-Content -LiteralPath $EnvFile) {
    if ($line -match '^\s*(?:export\s+)?([A-Z_]+)\s*=\s*(.*?)\s*$' -and $Matches[1] -in $allowed) {
        $name = $Matches[1]
        $value = $Matches[2]
        if ($value.Length -ge 2 -and $value[0] -in @([char]34,[char]39) -and $value[0] -eq $value[-1]) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $values[$name] = $value
    }
}

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & $MavenCommand -q -DskipTests compile dependency:build-classpath '-Dmdep.outputFile=target/image-migration.classpath'
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    # Chỉ truyền secret cho tiến trình Java thực hiện migration sau khi Maven đã chạy xong.
    foreach ($name in $values.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $values[$name], 'Process')
    }

    $deps = (Get-Content -LiteralPath 'target/image-migration.classpath' -Raw).Trim()
    & $java '-Dfile.encoding=UTF-8' -cp "target/classes;$deps" org.vnwildlife.backend.media.ImageMigration $Mode
    exit $LASTEXITCODE
} finally {
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
    Pop-Location
}
