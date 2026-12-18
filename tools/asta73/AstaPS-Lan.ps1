# Shared by startup and the two-minute remote recovery task (Windows PowerShell 5.1).
function Get-AstaLanEdit([string]$ServerDirectory, [string]$Address) {
    if ($Address -notmatch '^192\.168\.1\.(\d{1,3})$' -or [int]$Matches[1] -notin (2..254)) {
        throw 'Unexpected AstaPS LAN address.'
    }
    $path = Join-Path $ServerDirectory 'config.json'
    $original = [IO.File]::ReadAllText($path)
    try { $server = ($original | ConvertFrom-Json -ErrorAction Stop).server }
    catch { throw 'Could not parse AstaPS config. No changes made.' }
    $old = @($server.http.accessAddress, $server.game.accessAddress)
    if ($old[0] -eq $Address -and $old[1] -eq $Address) { return }
    # Only maintain this router's LAN addresses. Respect custom hostnames and explicit overrides.
    foreach ($value in $old) {
        if ($value -notmatch '^192\.168\.1\.\d{1,3}$') { throw 'Non-LAN accessAddress left unchanged.' }
    }
    $pattern = [regex]'("accessAddress"\s*:\s*")192\.168\.1\.\d{1,3}(")'
    if ($pattern.Matches($original).Count -ne 2) { throw 'Ambiguous AstaPS accessAddress fields.' }
    $updated = $pattern.Replace($original, { param($m) $m.Groups[1].Value + $Address + $m.Groups[2].Value })
    $check = ($updated | ConvertFrom-Json).server
    if ($check.http.accessAddress -ne $Address -or $check.game.accessAddress -ne $Address) {
        throw 'AstaPS address validation failed.'
    }
    [pscustomobject]@{Path=$path; Original=$original; Updated=$updated}
}

function Set-AstaLanAddress([string]$ServerDirectory, [string]$Address) {
    $edit = Get-AstaLanEdit $ServerDirectory $Address
    if (!$edit) { return }
    $temporary = $edit.Path + '.' + [guid]::NewGuid().ToString('N') + '.tmp'
    try {
        [IO.File]::WriteAllText($temporary, $edit.Updated, [Text.UTF8Encoding]::new($false))
        if ([IO.File]::ReadAllText($edit.Path) -cne $edit.Original) { throw 'AstaPS config changed during sync.' }
        [IO.File]::Replace($temporary, $edit.Path, ($edit.Path + '.before-auto-lan'))
        Write-RecoveryLog "Updated HTTP and game accessAddress to $Address."
    } finally {
        if (Test-Path -LiteralPath $temporary) { Remove-Item -LiteralPath $temporary }
    }
}

function Invoke-AstaRecoveryConsole([string]$ServerDirectory, [string]$Command) {
    try { $settings = Get-Content -LiteralPath (Join-Path $ServerDirectory 'plugins/opencommand-plugin/config.json') -Raw | ConvertFrom-Json -ErrorAction Stop }
    catch { throw 'Could not read the AstaPS console settings.' }
    if (!$settings.consoleToken) { throw 'AstaPS console unavailable.' }
    $body = @{action='command';token=$settings.consoleToken;data=$Command} | ConvertTo-Json -Compress
    Invoke-RestMethod -Uri 'http://127.0.0.1:8088/opencommand/api' -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 5 -MaximumRedirection 0
}

function Sync-AstaLanAddress([string]$ServerDirectory, [string]$Address, [string]$TaskName) {
    if (!(Get-AstaLanEdit $ServerDirectory $Address)) { return }
    $http = @(Get-NetTCPConnection -State Listen -LocalPort 8088 -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    $game = @(Get-NetUDPEndpoint -LocalPort 22101 -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    $task = Get-ScheduledTask -TaskName $TaskName
    if (!$http.Count -and !$game.Count -and $task.State -ne 'Running') {
        Set-AstaLanAddress $ServerDirectory $Address
        return
    }
    # A running server holds the old addresses until its next startup. Never stop a session
    # with players, an unrecognized listener, a starting server, or an unavailable console.
    if ($http.Count -ne 1 -or $game.Count -ne 1 -or $http[0] -ne $game[0] -or $task.State -ne 'Running') { return }
    $java = Get-CimInstance Win32_Process -Filter "ProcessId=$($http[0])"
    if ($java.Name -ne 'java.exe' -or $java.CommandLine -notmatch '(?i)-jar\s+"?grasscutter-7\.3\.0\.jar"?(?:\s|$)') { return }
    if ((Get-Service -Name MongoDB).Status -ne 'Running') { return }
    $players = Invoke-AstaRecoveryConsole $ServerDirectory 'player list'
    if ($players.retcode -ne 200 -or $players.data -notmatch '^There are 0 player\(s\) online:') { return }
    Write-RecoveryLog "LAN changed to $Address. Restarting idle AstaPS to refresh advertised addresses."
    $null = Invoke-AstaRecoveryConsole $ServerDirectory 'stop'
    Wait-Process -Id $http[0] -Timeout 40 -ErrorAction SilentlyContinue
    if (Get-Process -Id $http[0] -ErrorAction SilentlyContinue) { throw 'AstaPS has not stopped. Deferring LAN update.' }
    Set-AstaLanAddress $ServerDirectory $Address
    # The existing recovery block starts the server when the task has exited.
    for ($i=0; $i -lt 10; $i++) {
        if ((Get-ScheduledTask -TaskName $TaskName).State -ne 'Running') { break }
        Start-Sleep -Milliseconds 500
    }
}
