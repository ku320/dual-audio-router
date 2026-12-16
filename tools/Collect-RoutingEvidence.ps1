param(
    [string]$Adb = 'C:\platform-tools\adb.exe',
    [string]$Serial = 'RCO7X8KNJVVSAEOZ',
    [string]$OutputDirectory = (Join-Path $PSScriptRoot '..\evidence')
)
$ErrorActionPreference = 'Stop'
$devices = & $Adb devices -l 2>&1
if ($LASTEXITCODE -ne 0) { throw "ADB failed: $devices" }
if (-not ($devices -match "^$([regex]::Escape($Serial))\s+device\b")) {
    throw 'Expected phone is not authorized/connected. Reconnect and accept USB debugging.'
}
$model = (& $Adb -s $Serial shell getprop ro.product.model).Trim()
if ($model -ne 'RMX3870') { throw "Unexpected model: $model" }
$runDirectory = Join-Path $OutputDirectory (Get-Date -Format 'yyyyMMdd-HHmmss')
New-Item -ItemType Directory -Path $runDirectory -Force | Out-Null
$checks = [ordered]@{
    identity = @('shell','id')
    build = @('shell','getprop','ro.build.fingerprint')
    audio_help = @('shell','cmd','audio','help')
    audio = @('shell','dumpsys','audio')
    policy = @('shell','dumpsys','media.audio_policy')
    flinger = @('shell','dumpsys','media.audio_flinger')
    shell_permissions = @('shell','dumpsys','package','com.android.shell')
    shell_routing_permission = @('shell','pm','check-permission','android.permission.MODIFY_AUDIO_ROUTING','com.android.shell')
    router = @('shell','dumpsys','package','com.example.dualaudiorouter')
    service = @('shell','dumpsys','activity','services','com.example.dualaudiorouter')
    shizuku = @('shell','dumpsys','package','moe.shizuku.privileged.api')
    selinux = @('shell','getenforce')
    root_path_only = @('shell','which','su')
    verified_boot = @('shell','getprop','ro.boot.verifiedbootstate')
    boot_lock = @('shell','getprop','ro.boot.flash.locked')
    logcat = @('logcat','-d','-t','1000','-v','threadtime','DualAudioRouter:I','AudioRecord:W','AudioTrack:W','AndroidRuntime:E','*:S')
}
foreach ($entry in $checks.GetEnumerator()) {
    $arguments = $entry.Value
    $result = & $Adb -s $Serial @arguments 2>&1
    $code = $LASTEXITCODE
    @("Command: adb -s <target> $($arguments -join ' ')", "Exit code: $code", $result) |
        Set-Content -LiteralPath (Join-Path $runDirectory "$($entry.Key).txt") -Encoding utf8
}
Write-Output "Evidence saved to $runDirectory. Review locally before sharing: dumps can contain device identifiers."
