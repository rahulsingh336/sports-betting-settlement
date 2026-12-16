$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    $version = ([xml](Get-Content pom.xml -Raw)).project.version
    foreach ($name in 'betting-api','betting-event-consumer','betting-settlement-consumer') {
        $pidFile = "logs\$name.pid"
        if (!(Test-Path $pidFile)) { continue }

        $processId = [int](Get-Content $pidFile -Raw)
        $process = Get-Process -Id $processId -ErrorAction SilentlyContinue
        if ($process) {
            [void]$process.Handle # Keep the same process handle through verification and termination.
            $jar = Join-Path $PSScriptRoot "$name\target\$name-$version.jar"
            $command = (Get-CimInstance Win32_Process -Filter "ProcessId=$processId").CommandLine
            $expected = '^"?[^"]*java(?:\.exe)?"?\s+-jar\s+"?' + [regex]::Escape($jar) + '"?\s*$'
            if ($process.ProcessName -ne 'java' -or !$command -or $command -notmatch $expected) {
                throw "PID $processId does not match $name. Inspect $pidFile before retrying."
            }
            Write-Host "Stopping $name..."
            Stop-Process -InputObject $process
            if (!$process.WaitForExit(10000)) { throw "$name did not exit." }
        }
        Remove-Item $pidFile
    }

    docker compose stop
    if ($LASTEXITCODE -ne 0) { throw 'Docker Compose stop failed.' }
    Write-Host 'Stopped. Database, logs and containers retained.'
} finally {
    Pop-Location
}
