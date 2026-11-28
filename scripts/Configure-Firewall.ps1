param(
    [switch]$Remove
)
$ErrorActionPreference = 'Stop'
$lanRule = 'MobilePCFileManager LAN'
$tailRulePrefix = 'MobilePCFileManager Tailscale'
if ($Remove) {
    Get-NetFirewallRule -DisplayName $lanRule -ErrorAction SilentlyContinue | Remove-NetFirewallRule
    Get-NetFirewallRule -DisplayName "$tailRulePrefix*" -ErrorAction SilentlyContinue | Remove-NetFirewallRule
    Write-Host 'MobilePCFileManager firewall rules removed.'
    exit 0
}

Get-NetFirewallRule -DisplayName $lanRule -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $lanRule -Direction Inbound -Action Allow -Protocol TCP -LocalPort 5187 -RemoteAddress LocalSubnet -Profile Private | Out-Null

$tailAdapters = Get-NetAdapter | Where-Object { $_.Name -like '*Tailscale*' -or $_.InterfaceDescription -like '*Tailscale*' }
if (-not $tailAdapters) {
    Write-Warning 'No Tailscale network adapter was found. The Wi-Fi rule is ready; rerun this script after Tailscale is installed.'
} else {
    foreach ($adapter in $tailAdapters) {
        $rule = "$tailRulePrefix - $($adapter.Name)"
        Get-NetFirewallRule -DisplayName $rule -ErrorAction SilentlyContinue | Remove-NetFirewallRule
        New-NetFirewallRule -DisplayName $rule -Direction Inbound -Action Allow -Protocol TCP -LocalPort 5187 -RemoteAddress '100.64.0.0/10' -InterfaceAlias $adapter.Name -Profile Any | Out-Null
    }
}
Write-Host 'Firewall rules added for private Wi-Fi and the Tailscale address range.'
