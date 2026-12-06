# OpenCommand compatibility for the Asta Launcher panel

If the panel shows **Server off** while the game server is running, check `logs/latest.log` for an OpenCommand `AbstractMethodError` mentioning `applyRoutes(RoutesConfig)`. The panel uses OpenCommand for both its status check and command execution. AstaPS adopted Javalin 7 in [PR #24](https://github.com/certKinkyBRAT/AstaPS-MainFile/pull/24), and OpenCommand 1.7.0's older route signature prevents the plugin from enabling.

## Build the replacement

The [patch](opencommand-javalin7.patch) updates the two route handlers in [OpenCommand 1.7.0 source](https://github.com/jie65535/gc-opencommand-plugin/tree/896b802bff96248990d37dbcf11ee2fe99efbfa2). OpenCommand is licensed under [AGPL-3.0](https://github.com/jie65535/gc-opencommand-plugin/blob/896b802bff96248990d37dbcf11ee2fe99efbfa2/LICENSE).

Use Java 21 and the AstaPS server JAR from the installation you are repairing. Run these PowerShell commands from a clean OpenCommand checkout at that commit. Set the three paths for your installation.

```powershell
$patch = 'C:\path\to\AstaPS-MainFile\docs\opencommand-javalin7.patch'
$serverJar = 'C:\path\to\AstaPS\grasscutter-7.2.0.jar'
$originalPlugin = 'C:\path\to\AstaPS\plugins\opencommand.jar'
$outputJar = Join-Path $PWD 'opencommand-astaps-javalin7.jar'

git apply --check $patch
if ($LASTEXITCODE -ne 0) { throw 'OpenCommand source does not match the patch' }
git apply $patch
if ($LASTEXITCODE -ne 0) { throw 'Could not apply the OpenCommand patch' }

$sourceDir = 'src/main/java/com/github/jie65535/opencommand'
$packageDir = 'com/github/jie65535/opencommand'
$classes = 'build/astaps-compat'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
javac --release 21 -proc:none -encoding UTF-8 -cp "$originalPlugin;$serverJar" -d $classes `
    "$sourceDir/OpenCommandHandler.java" "$sourceDir/OpenCommandOnlyHttpHandler.java"
if ($LASTEXITCODE -ne 0) { throw 'Could not compile the patched handlers' }

Copy-Item -LiteralPath $originalPlugin -Destination $outputJar -ErrorAction Stop
jar --update --file $outputJar `
    -C $classes "$packageDir/OpenCommandHandler.class" `
    -C $classes "$packageDir/OpenCommandOnlyHttpHandler.class"
if ($LASTEXITCODE -ne 0) { throw 'Could not update the plugin JAR' }
```

Stop the server in Asta Launcher and back up the installed `plugins/opencommand.jar` outside the plugins directory. Replace that JAR with the output, keeping the filename `opencommand.jar` and the existing `plugins/opencommand-plugin/` directory. Start the server and check for `[OpenCommand] Enabled`. The panel should show **Online**, and `list uid` provides a read-only command check.

To roll back, stop the server and restore the backed-up JAR.
