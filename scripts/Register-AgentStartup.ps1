param(
    [switch]$Remove
)
$ErrorActionPreference = 'Stop'
$taskName = 'MobilePCFileManager Agent'
if ($Remove) {
    Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
    Write-Host 'Agent logon task removed.'
    exit 0
}

$startScript = (Resolve-Path (Join-Path $PSScriptRoot 'Start-Agent.ps1')).Path
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$powerShell = (Get-Command powershell.exe -ErrorAction Stop).Source
$userId = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
$arguments = "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$startScript`""
$action = New-ScheduledTaskAction -Execute $powerShell -Argument $arguments -WorkingDirectory $repoRoot
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $userId
$principal = New-ScheduledTaskPrincipal -UserId $userId -LogonType Interactive -RunLevel Limited
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew
Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Force | Out-Null
Write-Host 'Agent will start in the current Windows user session at sign-in.'
Write-Host 'The PC must sign in to Windows before the Agent can serve file requests.'
