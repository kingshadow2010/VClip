# Pass -Version 2.0.0-dev.1 explicitly to check a development build.
param([ValidatePattern('^\d+\.\d+\.\d+(-dev\.\d+)?
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
foreach ($mc in '1.21','1.21.11','26.1','26.2','26.3','26.4') {
    $file = Get-Item "$PSScriptRoot/../build/$mc/libs/vclip-mc$mc-$Version.jar"
    $zip = [IO.Compression.ZipFile]::OpenRead($file.FullName)
    try {
        foreach ($entry in 'fabric.mod.json','vclip.mixins.json','assets/vclip/icon.png',
                 'dev/vclip/VClip.class','dev/vclip/mixin/PresentMixin.class',
                 'dev/vclip/ReplayEngine.class','dev/vclip/gui/Studio.class',
                 'dev/vclip/encoder/VideoSession.class') {
            if (!$zip.GetEntry($entry).Length) { throw "$mc missing $entry" }
        }
        if ($zip.Entries.FullName -match '\.exe$|/Benchmark.class$') { throw "$mc unexpected payload" }
        $reader = [IO.StreamReader]::new($zip.GetEntry('fabric.mod.json').Open())
        try { $meta = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
        $java = if ($mc.StartsWith('26.')) { '>=25' } else { '>=21' }
        if ($meta.depends.minecraft -ne $mc -or $meta.version -ne $Version -or
            $meta.environment -ne 'client' -or $meta.depends.java -ne $java -or
            $meta.entrypoints.client[0] -ne 'dev.vclip.VClip') { throw "$mc invalid metadata" }
    } finally { $zip.Dispose() }
    "$($file.Name) $((Get-FileHash $file.FullName).Hash)"
}
)][string]$Version = '2.0.0')
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
foreach ($mc in '1.21','1.21.11','26.1','26.2','26.3','26.4') {
    $file = Get-Item "$PSScriptRoot/../build/$mc/libs/vclip-mc$mc-1.0.4.jar"
    $zip = [IO.Compression.ZipFile]::OpenRead($file.FullName)
    try {
        foreach ($entry in 'fabric.mod.json','vclip.mixins.json','assets/vclip/icon.png',
                 'dev/vclip/VClip.class','dev/vclip/mixin/PresentMixin.class',
                 'dev/vclip/ReplayEngine.class','dev/vclip/gui/Studio.class',
                 'dev/vclip/encoder/VideoSession.class') {
            if (!$zip.GetEntry($entry).Length) { throw "$mc missing $entry" }
        }
        if ($zip.Entries.FullName -match '\.exe$|/Benchmark.class$') { throw "$mc unexpected payload" }
        $reader = [IO.StreamReader]::new($zip.GetEntry('fabric.mod.json').Open())
        try { $meta = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
        $java = if ($mc.StartsWith('26.')) { '>=25' } else { '>=21' }
        if ($meta.depends.minecraft -ne $mc -or $meta.version -ne '1.0.4' -or
            $meta.environment -ne 'client' -or $meta.depends.java -ne $java -or
            $meta.entrypoints.client[0] -ne 'dev.vclip.VClip') { throw "$mc invalid metadata" }
    } finally { $zip.Dispose() }
    "$($file.Name) $((Get-FileHash $file.FullName).Hash)"
}
