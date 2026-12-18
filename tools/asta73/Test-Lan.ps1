$ErrorActionPreference='Stop'
$stage=$PSScriptRoot
foreach($f in Get-ChildItem $stage -Filter '*.ps1'){
    $errors=$null
    $null=[System.Management.Automation.Language.Parser]::ParseFile($f.FullName,[ref]$null,[ref]$errors)
    if ($errors) { throw "Parse failed $errors" }
}
"PASS task scripts parse in $($PSVersionTable.PSVersion)"
. "$stage/AstaPS-Lan.ps1"
$case=Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString("N"))
if (!(Test-Path $case)) { New-Item -ItemType Directory -Path $case|Out-Null }
$file=Join-Path $case 'config.json'
$base='{"extra":"192.168.1.72","server":{"http":{"accessAddress":"192.168.1.72"},"game":{"accessAddress": "192.168.1.72","bindAddress":"0.0.0.0"}}}'
function Write-RecoveryLog($Message){$script:log=$Message}
function Assert-Check($ok,[string]$label){if(!$ok){throw "Failed $label"}; "PASS $label"}
function Get-NetTCPConnection {if($script:up){[pscustomobject]@{OwningProcess=32000}}}
function Get-NetUDPEndpoint {if($script:up){[pscustomobject]@{OwningProcess=32000}}}
function Get-ScheduledTask {[pscustomobject]@{State=$(if($script:up){'Running'}else{'Ready'})}}
function Get-CimInstance {[pscustomobject]@{Name='java.exe';CommandLine='java -jar grasscutter-7.3.0.jar'}}
function Get-Service {[pscustomobject]@{Status='Running'}}
function Invoke-AstaRecoveryConsole($ServerDirectory,$Command){
 if($Command -eq 'stop'){$script:stops++;$script:up=$false;return}
 if($Command -ne 'player list'){throw 'unexpected command'}
 [pscustomobject]@{retcode=200;data=$script:status}
}
function Wait-Process {}
function Get-Process {if($script:up){throw 'still running'}}
$script:stops=0
$script:up=$true
[IO.File]::WriteAllText($file,$base)
foreach($answer in @('There are 1 player(s) online:', 'Unavailable', 'There are 10 player(s) online:')){
 $script:status=$answer
 Sync-AstaLanAddress $case '192.168.1.73' 'fixture'
 Assert-Check ($script:stops -eq 0 -and [IO.File]::ReadAllText($file) -ceq $base) "defer $answer"
}
$script:status="There are 0 player(s) online:"
Sync-AstaLanAddress $case '192.168.1.73' 'fixture'
$after=[IO.File]::ReadAllText($file)
Assert-Check ($script:stops -eq 1 -and $after -ceq $base.Replace('192.168.1.72','192.168.1.73').Replace('"extra":"192.168.1.73"','"extra":"192.168.1.72"')) 'idle restart and only both intended fields'
Assert-Check ([IO.File]::ReadAllText("$file.before-auto-lan") -ceq $base) 'backup matches'
$time=(Get-Item $file).LastWriteTimeUtc
Sync-AstaLanAddress $case '192.168.1.73' 'fixture'
Assert-Check ((Get-Item $file).LastWriteTimeUtc -eq $time) 'no rewrite'
Sync-AstaLanAddress $case '192.168.1.74' 'fixture'
Assert-Check ([IO.File]::ReadAllText($file) -ceq $after.Replace('192.168.1.73','192.168.1.74')) 'offline sync and second change'
foreach ($invalid in @($base.Replace('192.168.1.72','localhost'),$base.Replace('extra','accessAddress'),'{invalid')){
 [IO.File]::WriteAllText($file,$invalid)
 $caught=$false
 try{Set-AstaLanAddress $case '192.168.1.73'}catch{$caught=$true}
 Assert-Check ($caught -and [IO.File]::ReadAllText($file) -ceq $invalid) 'invalid or custom unchanged'
}
[IO.File]::WriteAllText($file,$base)
$script:up=$true
function Get-CimInstance {[pscustomobject]@{Name='java.exe';CommandLine='java -jar other.jar'}}
Sync-AstaLanAddress $case '192.168.1.73' 'fixture'
Assert-Check ($script:stops -eq 1 -and [IO.File]::ReadAllText($file) -ceq $base) 'unrelated service untouched'
$partial=$base.Replace('"accessAddress":"192.168.1.72"','"accessAddress":"192.168.1.73"')
[IO.File]::WriteAllText($file,$partial)
Set-AstaLanAddress $case '192.168.1.73'
Assert-Check ([IO.File]::ReadAllText($file) -ceq $after) 'only game address stale at startup'

Remove-Item -LiteralPath $file, "$file.before-auto-lan"
Remove-Item -LiteralPath $case
