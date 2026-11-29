param(
    [string]$MinecraftDirectory = (Join-Path (Split-Path -Parent $PSScriptRoot) '.minecraft'),
    [string]$Profile = 'Create6.0'
)

$ErrorActionPreference = 'Stop'
$profileDir = Join-Path $MinecraftDirectory "versions/$Profile"
$libraries = Join-Path $MinecraftDirectory 'libraries'
$settings = ConvertFrom-StringData (Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot 'gradle.properties'))
$neoVersion = $settings.neo_version
$mcVersion = $settings.minecraft_version
$createVersion = $settings.create_version
$modVersion = $settings.mod_version
$mapping = '1.21.1-20240808.144430'
$neoDir = Join-Path $libraries "net/neoforged/neoforge/$neoVersion"
$createJar = Join-Path $profileDir "mods/create-$mcVersion-$createVersion-local.jar"
$profilePath = Join-Path $profileDir "$Profile.json"
$classpath = @(
    (Join-Path $neoDir "neoforge-$neoVersion-client.jar")
    (Join-Path $neoDir "neoforge-$neoVersion-universal.jar")
    (Join-Path $libraries "net/minecraft/client/$mapping/client-$mapping-srg.jar")
    $createJar
)
foreach ($required in ($classpath + $profilePath)) {
    if (!(Test-Path -LiteralPath $required -PathType Leaf)) {
        throw "Required local game file was not found: $required"
    }
}
$profileInfo = Get-Content -Raw -LiteralPath $profilePath | ConvertFrom-Json
if ($neoVersion -notin $profileInfo.arguments.game) {
    throw "$Profile must use NeoForge $neoVersion."
}

$javaBin = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { Split-Path -Parent (Get-Command javac.exe).Source }
$javac = Join-Path $javaBin 'javac.exe'
$jar = Join-Path $javaBin 'jar.exe'
$build = Join-Path $PSScriptRoot 'build'
$localBuild = Join-Path $build ('local-' + [guid]::NewGuid().ToString('N'))
$classes = (New-Item -ItemType Directory -Path (Join-Path $localBuild 'classes') -Force).FullName
$nested = (New-Item -ItemType Directory -Path (Join-Path $localBuild 'deps') -Force).FullName
$output = (New-Item -ItemType Directory -Path (Join-Path $build 'libs') -Force).FullName

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($createJar)
try {
    foreach ($entry in $zip.Entries) {
        if ($entry.FullName.StartsWith('META-INF/jarjar/') -and $entry.Name.EndsWith('.jar')) {
            $target = Join-Path $nested ([IO.Path]::GetFileName($entry.Name))
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target)
            $classpath += $target
        }
    }
} finally {
    $zip.Dispose()
}

foreach ($library in $profileInfo.libraries) {
    if (!$library.downloads.artifact.path) { continue }
    $candidate = Join-Path $libraries $library.downloads.artifact.path
    if (Test-Path -LiteralPath $candidate -PathType Leaf) { $classpath += $candidate }
}

$classpathText = ($classpath | ForEach-Object { $_.Replace('\', '/') }) -join ';'
$sources = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/main/java') -Recurse -File -Filter '*.java'
$javacArgs = @('--release', '21', '-encoding', 'UTF-8', '-proc:none', '-classpath', ('"' + $classpathText + '"'),
    '-d', ('"' + $classes.Replace('\', '/') + '"'))
$javacArgs += $sources | ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' }
$argFile = Join-Path $localBuild 'javac.args'
[IO.File]::WriteAllLines($argFile, [string[]]$javacArgs, [Text.UTF8Encoding]::new($false))

& $javac "@$argFile"
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed.' }

Copy-Item -Path (Join-Path $PSScriptRoot 'src/main/resources/*') -Destination $classes -Recurse
$metadataFile = Join-Path $classes 'META-INF/neoforge.mods.toml'
$metadata = [IO.File]::ReadAllText($metadataFile)
foreach ($name in @('mod_version', 'neo_version', 'create_version')) {
    $metadata = $metadata.Replace(('$' + '{' + $name + '}'), $settings[$name])
}
[IO.File]::WriteAllText($metadataFile, $metadata, [Text.UTF8Encoding]::new($false))

$jarFile = Join-Path $output "create-factory-crane-$modVersion.jar"
& $jar --create --file $jarFile -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'JAR packaging failed.' }
Get-Item -LiteralPath $jarFile
