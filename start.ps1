$ErrorActionPreference = 'Stop'

function Wait-UntilReady($Name, [scriptblock]$Check) {
    $deadline = (Get-Date).AddSeconds(120)
    while ((Get-Date) -lt $deadline) {
        if (& $Check) {
            Write-Host "$Name is ready."
            return
        }
        Start-Sleep -Seconds 2
    }
    throw "$Name timed out. Check logs/ and docker compose logs."
}

function Start-Application($Name, $ReadyLog) {
    Write-Host "Starting $Name..."
    $log = Join-Path $PSScriptRoot "logs\$Name.log"
    $jar = Join-Path $PSScriptRoot "$Name\target\$Name-$version.jar"
    $process = Start-Process java.exe -ArgumentList "-jar ""$jar""" -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $log -RedirectStandardError "$PSScriptRoot\logs\$Name-error.log"
    $process.Id | Set-Content "logs\$Name.pid"

    Wait-UntilReady $Name {
        if ($process.HasExited) { throw "$Name exited. Check $log and logs\$Name-error.log." }
        if ($ReadyLog) { return (Select-String -LiteralPath $log -SimpleMatch $ReadyLog -Quiet) }
        try {
            $response = Invoke-WebRequest 'http://localhost:8080/api/events/outcomes' -Method Options -UseBasicParsing -TimeoutSec 3
            return ($response.StatusCode -eq 200)
        } catch { return $false }
    }
}

Push-Location -LiteralPath $PSScriptRoot
try {
    foreach ($tool in 'java.exe','docker.exe') {
        if (!(Get-Command $tool -ErrorAction SilentlyContinue)) { throw "$tool is missing from PATH." }
    }
    $version = ([xml](Get-Content pom.xml -Raw)).project.version
    New-Item -ItemType Directory -Force -Path logs | Out-Null
    foreach ($name in 'betting-event-consumer','betting-settlement-consumer','betting-api') {
        if (!(Test-Path "$name\target\$name-$version.jar" -PathType Leaf)) {
            throw "Missing $name JAR. Run mvn clean install first."
        }
        if (Test-Path "logs\$name.pid") {
            $processId = [int](Get-Content "logs\$name.pid" -Raw)
            if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
                throw "PID $processId for $name is still active. Check logs\$name.pid or run .\stop.ps1 first."
            }
            Remove-Item "logs\$name.pid"
        }
    }

    docker compose up -d --no-recreate
    if ($LASTEXITCODE -ne 0) { throw 'Docker Compose startup failed.' }

    $kafka = @('exec','betting-kafka','/opt/kafka/bin/kafka-topics.sh','--bootstrap-server','localhost:9092')
    Wait-UntilReady 'Kafka' {
        $ErrorActionPreference = 'Continue' # Native stderr during broker startup is expected.
        docker @kafka --list 2>$null | Out-Null
        return ($LASTEXITCODE -eq 0)
    }
    Wait-UntilReady 'RocketMQ' {
        $ErrorActionPreference = 'Continue'
        $cluster = docker exec betting-rocketmq-broker sh mqadmin clusterList -n rocketmq-nameserver:9876 2>$null
        return ($LASTEXITCODE -eq 0 -and ($cluster -match 'betting-broker'))
    }

    # DLT records keep their source partition, including on an existing larger topic.
    $partitions = 3
    foreach ($topic in 'event-outcomes','event-outcomes.DLT') {
        docker @kafka --create --if-not-exists --topic $topic --partitions $partitions --replication-factor 1
        if ($LASTEXITCODE -ne 0) { throw "Failed to create $topic." }
        $description = docker @kafka --describe --topic $topic
        if ($LASTEXITCODE -ne 0 -or ($description -join ' ') -notmatch 'PartitionCount:\s*(\d+)') {
            throw "Cannot verify $topic."
        }
        if ([int]$Matches[1] -lt $partitions) { throw "$topic needs at least $partitions partitions." }
        $partitions = [int]$Matches[1]
    }

    docker exec betting-rocketmq-broker sh mqadmin updateTopic -n rocketmq-nameserver:9876 `
        -b 127.0.0.1:10911 -t bet-settlements -r 4 -w 4
    if ($LASTEXITCODE -ne 0) { throw 'Failed to provision bet-settlements.' }

    Start-Application 'betting-event-consumer' 'Bet database initialized and Kafka listener started'
    Start-Application 'betting-settlement-consumer' 'Started BettingSettlementConsumerApplication in'
    Start-Application 'betting-api'

    Write-Host 'REST API:   POST http://localhost:8080/api/events/outcomes'
    Write-Host 'H2 Console: http://localhost:8082/h2-console'
    Write-Host 'Logs:       ./logs/'
    Write-Host 'Stop:       .\stop.ps1'
} finally {
    Pop-Location
}
