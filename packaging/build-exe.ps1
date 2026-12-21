# Tạo file cài đặt Windows (SieuThi-<phiên bản>.exe) cho phần mềm Quản lý siêu thị.
#
# Cần có: JDK 25 (có sẵn jpackage) và WiX Toolset 5:
#   dotnet tool install --global wix --version 5.0.2
#   wix extension add -g WixToolset.Util.wixext/5.0.2
#   wix extension add -g WixToolset.UI.wixext/5.0.2
#
# Cách chạy (tại thư mục gốc dự án):  powershell -ExecutionPolicy Bypass -File packaging\build-exe.ps1
# Phần mềm mở trong cửa sổ riêng (chế độ ứng dụng của Edge), có biểu tượng ở khay hệ thống.
# Lần chạy đầu tiên, phần mềm hiện hộp thoại hỏi thông tin CSDL và lưu vào %APPDATA%\SieuThi\sieuthi.properties.
# Nếu có file packaging\sieuthi.properties (đã điền CSDL, không đưa lên Git) thì file đó được đóng gói kèm
# và dùng luôn ở lần chạy đầu, người dùng không phải nhập.

# Ra bản mới: tăng số phiên bản bên dưới, chạy script, rồi tạo bản phát hành trên GitHub với tag v<phiên bản>
# (ví dụ v1.2.0) và đính kèm file .exe. Phần mềm đã cài sẽ tự báo có bản mới.

param([string]$Version = "1.2.0")
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$env:Path += ";$env:USERPROFILE\.dotnet\tools"

Write-Host "1/3 Build file .jar..."
& .\mvnw.cmd -q -B package -DskipTests
if ($LASTEXITCODE -ne 0) { throw "Build .jar thất bại." }

Write-Host "2/3 Chuẩn bị thư mục đóng gói..."
$inputDir = Join-Path $root "target\jpackage-input"
$output = Join-Path $root "target\installer"
Remove-Item -Recurse -Force $inputDir, $output -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $inputDir, $output | Out-Null
Copy-Item (Get-ChildItem target\Project-*.jar | Select-Object -First 1).FullName (Join-Path $inputDir "Project.jar")
$config = Join-Path $PSScriptRoot "sieuthi.properties"
if (Test-Path $config) {
    Write-Host "   Đóng gói kèm packaging\sieuthi.properties (bộ cài này chứa mật khẩu CSDL: không chia sẻ công khai)."
    Copy-Item $config (Join-Path $inputDir "sieuthi.properties")
} else {
    Write-Host "   Không kèm cấu hình CSDL: người dùng nhập ở lần chạy đầu tiên."
}

Write-Host "3/3 Tạo file cài đặt bằng jpackage (mất vài phút)..."
& jpackage `
    --type exe `
    --name SieuThi `
    --app-version $Version `
    --vendor "Vu Huu Tuan" `
    --description "Phan mem Quan ly sieu thi" `
    --input $inputDir `
    --main-jar Project.jar `
    --dest $output `
    --icon (Join-Path $root "src\main\resources\static\favicon.ico") `
    --java-options "-Dapp.desktop=true" `
    --java-options "-Dapp.version=$Version" `
    --java-options "-Dapp.desktop.config=`$APPDIR\sieuthi.properties" `
    --java-options "-Dfile.encoding=UTF-8" `
    --win-per-user-install `
    --win-dir-chooser `
    --win-shortcut `
    --win-shortcut-prompt `
    --win-menu `
    --win-menu-group "Quan ly sieu thi" `
    --win-upgrade-uuid "6f1d3c2a-8b4e-4f7a-9c5d-2e8b1a7f4c3d"
if ($LASTEXITCODE -ne 0) { throw "jpackage thất bại." }

Get-ChildItem $output | ForEach-Object { Write-Host ("Xong: " + $_.FullName + " (" + [math]::Round($_.Length / 1MB) + " MB)") }
