@echo off
setlocal
title Video Router
rem Read the active Wi-Fi gateway each time. No downloads, admin rights or network changes.
powershell.exe -NoLogo -NoProfile -Command "$ErrorActionPreference='Stop'; try { $wifi=@(Get-NetAdapter -Physical | Where-Object { $_.Status -eq 'Up' -and ($_.NdisPhysicalMedium -in 1,9 -or $_.InterfaceDescription -match 'Wi-Fi|Wireless|802\.11|WLAN' -or $_.Name -match 'Wi-Fi|WLAN') }); $ips=@(foreach($a in $wifi){ Get-NetIPConfiguration -InterfaceIndex $a.ifIndex | ForEach-Object { $_.IPv4DefaultGateway.NextHop } }); $g=@($ips | Where-Object { $_ -match '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } | Select-Object -Unique); if($g.Count -ne 1){throw 'Connect only one Wi-Fi adapter to the phone hotspot, then try again.'}; $url='http://'+[ipaddress]::Parse($g[0]).IPAddressToString+':8080/'; Write-Host ('Opening '+$url); Start-Process $url; exit 0 } catch { Write-Host $_.Exception.Message; exit 1 }"
if errorlevel 1 (
  echo In your browser, enter http:// followed by your Wi-Fi default gateway and :8080/
  echo Run ipconfig to see your gateway.
  pause
)
endlocal
