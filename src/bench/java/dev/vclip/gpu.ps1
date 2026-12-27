# Run alongside FrameTrial. Record time, PID, highest individual GPU engine and working set.
while ($true) {
    if(Test-Path phase-stop.flag){exit}
    $set = Get-Counter '\GPU Engine(*)\Utilization Percentage' -ErrorAction SilentlyContinue
    $time = [DateTimeOffset]::Now.ToUnixTimeMilliseconds()
    Get-Process java,ffmpeg -ErrorAction SilentlyContinue | ForEach-Object {
        $idNumber = $_.Id
        $value = ($set.CounterSamples | Where-Object { $_.InstanceName -like "pid_${idNumber}_*" } | Measure-Object CookedValue -Maximum).Maximum
        if ($null -eq $value) { $value = -1 }
        "$time $idNumber $([Math]::Round([double]$value,2)) $([int]($_.WorkingSet64/1MB))"
    }
}
