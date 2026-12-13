# ============================================================
# BioFence - Full Stack Service Manager
# Windows PowerShell 5.1 Compatible
#
# Services:
# 1. Model API        : 8000
# 2. Liveness Service : 8001
# 3. Spring Backend   : 8080
# 4. React Frontend   : 5173
#
# Press Ctrl+C to stop all services and exit.
# ============================================================

$ErrorActionPreference = "Stop"

# ------------------------------------------------------------
# 1. C# LOG BRIDGE (NO POWERSHELL SCRIPTBLOCKS ON THREADPOOL)
# ------------------------------------------------------------
# Windows PowerShell 5.1 crashes fatally if a ScriptBlock runs on a .NET
# OutputDataReceived/ErrorDataReceived ThreadPool thread (missing Runspace).
# Compiling a pure CLR delegate avoids ThreadPool crashes completely.

if (-not ("BioFenceProcessBridge" -as [type])) {
    Add-Type -TypeDefinition @"
using System;
using System.Collections.Concurrent;
using System.Diagnostics;

public sealed class BioFenceLogEntry
{
    public string Name;
    public string Color;
    public string Text;
}

public static class BioFenceProcessBridge
{
    public static void Attach(
        Process proc,
        string name,
        string outColor,
        ConcurrentQueue<BioFenceLogEntry> queue)
    {
        proc.OutputDataReceived += (sender, e) =>
        {
            if (!string.IsNullOrEmpty(e.Data))
            {
                queue.Enqueue(new BioFenceLogEntry
                {
                    Name = name,
                    Color = outColor,
                    Text = e.Data
                });
            }
        };

        proc.ErrorDataReceived += (sender, e) =>
        {
            if (!string.IsNullOrEmpty(e.Data))
            {
                queue.Enqueue(new BioFenceLogEntry
                {
                    Name = name,
                    Color = "Red",
                    Text = e.Data
                });
            }
        };
    }
}
"@
}

# ------------------------------------------------------------
# 2. PROJECT CONFIGURATION
# ------------------------------------------------------------

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path

$FaceServiceDir = Join-Path $RootDir "face-service"
$BackendDir = Join-Path $RootDir "backend"
$FrontendDir = Join-Path $RootDir "frontend"

$PythonExe = Join-Path $FaceServiceDir ".venv\Scripts\python.exe"

$LogQueue = [System.Collections.Concurrent.ConcurrentQueue[BioFenceLogEntry]]::new()
$Processes = @()
$OwnedPorts = @()

# ------------------------------------------------------------
# 3. HELPER FUNCTIONS
# ------------------------------------------------------------

function Write-Status {
    param(
        [string]$Message,
        [string]$Color = "White"
    )

    Write-Host $Message -ForegroundColor $Color
}

function Flush-LogQueue {
    $item = $null
    while ($LogQueue.TryDequeue([ref]$item)) {
        try {
            Write-Host "[$($item.Name)] $($item.Text)" -ForegroundColor $item.Color
        }
        catch {
            Write-Host "[$($item.Name)] $($item.Text)"
        }
    }
}

function Test-PortInUse {
    param([int]$Port)

    $client = $null

    try {
        $client = New-Object System.Net.Sockets.TcpClient
        $result = $client.BeginConnect("127.0.0.1", $Port, $null, $null)
        $connected = $result.AsyncWaitHandle.WaitOne(300, $false)

        if ($connected -and $client.Connected) {
            $client.EndConnect($result)
            return $true
        }

        return $false
    }
    catch {
        return $false
    }
    finally {
        if ($client) {
            try { $client.Close() } catch {}
        }
    }
}

function Stop-ProcessTreeAndPort {
    param(
        [int]$ProcessId,
        [string]$Name
    )

    if ($ProcessId -le 0) { return }
    try {
        & taskkill.exe /PID $ProcessId /T /F 2>$null | Out-Null
    }
    catch {
        Write-Status "[WARNING] Could not stop $Name (PID $ProcessId)" "Red"
    }
}

function Stop-PortListeners {
    param([int[]]$Ports)

    foreach ($port in $Ports) {
        $pids = New-Object System.Collections.Generic.HashSet[int]

        try {
            $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
            foreach ($c in $conns) {
                if ($c.OwningProcess -gt 0) {
                    [void]$pids.Add([int]$c.OwningProcess)
                }
            }
        }
        catch {}

        # Fallback via netstat for environments where Get-NetTCPConnection misses IPv4/IPv6 listeners
        try {
            $lines = & netstat.exe -ano -p TCP 2>$null
            foreach ($line in $lines) {
                if ($line -match "^\s*TCP\s+\S+:$port\s+\S+\s+LISTENING\s+(\d+)\s*$") {
                    $foundPid = [int]$matches[1]
                    if ($foundPid -gt 0) {
                        [void]$pids.Add($foundPid)
                    }
                }
            }
        }
        catch {}

        foreach ($targetPid in $pids) {
            Write-Status "[STOPPING] Port $port listener (PID $targetPid)" "Yellow"
            Stop-ProcessTreeAndPort -ProcessId $targetPid -Name "Port $port listener"
        }
    }
}

$script:CleanupDone = $false
function Stop-AllBioFenceServices {
    if ($script:CleanupDone) { return }
    $script:CleanupDone = $true

    Flush-LogQueue
    Write-Host ""
    Write-Status "[SYSTEM] Stopping all BioFence frontend, backend, and face services..." "Yellow"

    foreach ($entry in $Processes) {
        try {
            if ($entry.Process) {
                Write-Status "[STOPPING] $($entry.Name) (PID $($entry.Process.Id))" "Yellow"
                Stop-ProcessTreeAndPort -ProcessId $entry.Process.Id -Name $entry.Name
            }
        }
        catch {
            Write-Status "[WARNING] Could not stop $($entry.Name)" "Red"
        }
        finally {
            try { $entry.Process.Dispose() } catch {}
        }
    }

    # Always ensure all BioFence service ports (8000, 8001, 8080, 5173) are released
    $allServicePorts = @(8000, 8001, 8080, 5173) + $OwnedPorts | Select-Object -Unique
    Stop-PortListeners -Ports $allServicePorts

    Write-Status "[SYSTEM] All BioFence services stopped." "Green"
}

function Start-ManagedService {
    param(
        [string]$Name,
        [string]$Color,
        [string]$FilePath,
        [string]$Arguments,
        [string]$WorkingDirectory,
        [hashtable]$ExtraEnv = @{}
    )

    if (-not (Test-Path $WorkingDirectory)) {
        throw "Working directory not found: $WorkingDirectory"
    }

    if ($FilePath -ne "cmd.exe" -and -not (Test-Path $FilePath)) {
        throw "Executable not found: $FilePath"
    }

    Write-Status "[STARTING] $Name" "Yellow"

    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $FilePath
    $psi.Arguments = $Arguments
    $psi.WorkingDirectory = $WorkingDirectory
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $psi.StandardErrorEncoding = [System.Text.Encoding]::UTF8

    foreach ($key in $ExtraEnv.Keys) {
        $psi.EnvironmentVariables[$key] = [string]$ExtraEnv[$key]
    }

    $proc = New-Object System.Diagnostics.Process
    $proc.StartInfo = $psi

    [BioFenceProcessBridge]::Attach($proc, $Name, $Color, $LogQueue)

    try {
        [void]$proc.Start()
        $proc.BeginOutputReadLine()
        $proc.BeginErrorReadLine()

        Write-Status "[STARTED] $Name | PID: $($proc.Id)" "Green"

        return [pscustomobject]@{
            Name = $Name
            Color = $Color
            Process = $proc
            ExitLogged = $false
        }
    }
    catch {
        $proc.Dispose()
        throw "Failed to start $Name : $($_.Exception.Message)"
    }
}

# ------------------------------------------------------------
# 4. MAIN EXECUTION (STAYS ALIVE UNTIL CTRL+C)
# ------------------------------------------------------------

$exitEventSub = Register-EngineEvent -SourceIdentifier PowerShell.Exiting -Action {
    try { Stop-AllBioFenceServices } catch {}
}

try {

    Write-Host ""
    Write-Status "============================================================" "Cyan"
    Write-Status "          BIOFENCE FULL STACK SERVICE MANAGER" "Cyan"
    Write-Status "============================================================" "Cyan"

    foreach ($directory in @(
        $FaceServiceDir,
        $BackendDir,
        $FrontendDir
    )) {
        if (-not (Test-Path $directory)) {
            throw "Project directory not found: $directory"
        }
    }

    if (-not (Test-Path $PythonExe)) {
        throw "Python virtual environment not found: $PythonExe"
    }

    Write-Status "[OK] Python environment found." "Green"

    if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
        Write-Status "[SETUP] Installing frontend dependencies..." "Yellow"
        Push-Location $FrontendDir
        try {
            & cmd.exe /d /c "npm install"
            if ($LASTEXITCODE -ne 0) {
                throw "npm install failed with exit code $LASTEXITCODE"
            }
        }
        finally {
            Pop-Location
        }
    }

    if (-not (Test-PortInUse 5432)) {
        Write-Status "[WARNING] PostgreSQL is not listening on port 5432." "Yellow"
    }
    else {
        Write-Status "[OK] PostgreSQL detected." "Green"
    }

    $PortChecks = @(
        @{ Name = "Model API"; Port = 8000 },
        @{ Name = "Liveness Service"; Port = 8001 },
        @{ Name = "Spring Backend"; Port = 8080 },
        @{ Name = "React Frontend"; Port = 5173 }
    )

    foreach ($entry in $PortChecks) {
        if (Test-PortInUse $entry.Port) {
            Write-Status "[WARNING] Port $($entry.Port) already in use: $($entry.Name)" "Yellow"
        }
        else {
            Write-Status "[AVAILABLE] Port $($entry.Port): $($entry.Name)" "Green"
            $OwnedPorts += $entry.Port
        }
    }

    Write-Host ""
    Write-Status "------------------------------------------------------------" "Cyan"
    Write-Status " SERVICE URLS" "Cyan"
    Write-Status "------------------------------------------------------------" "Cyan"
    Write-Status "Model API        : http://127.0.0.1:8000" "Green"
    Write-Status "Liveness Service : http://127.0.0.1:8001" "Magenta"
    Write-Status "Spring Backend   : http://localhost:8080" "Blue"
    Write-Status "React Frontend   : http://localhost:5173" "Yellow"
    Write-Host ""

    $Processes += Start-ManagedService `
        -Name "MODEL API" `
        -Color "Green" `
        -FilePath $PythonExe `
        -Arguments "-m src.api" `
        -WorkingDirectory $FaceServiceDir `
        -ExtraEnv @{
            "PYTHONUNBUFFERED" = "1"
            "PYTHONIOENCODING" = "utf-8"
            "KMP_DUPLICATE_LIB_OK" = "TRUE"
        }

    $Processes += Start-ManagedService `
        -Name "LIVENESS" `
        -Color "Magenta" `
        -FilePath $PythonExe `
        -Arguments "-m src.service_api" `
        -WorkingDirectory $FaceServiceDir `
        -ExtraEnv @{
            "PYTHONUNBUFFERED" = "1"
            "PYTHONIOENCODING" = "utf-8"
            "KMP_DUPLICATE_LIB_OK" = "TRUE"
        }

    $Processes += Start-ManagedService `
        -Name "BACKEND" `
        -Color "Cyan" `
        -FilePath "cmd.exe" `
        -Arguments "/d /c mvn spring-boot:run" `
        -WorkingDirectory $BackendDir

    $Processes += Start-ManagedService `
        -Name "FRONTEND" `
        -Color "Yellow" `
        -FilePath "cmd.exe" `
        -Arguments "/d /c npm run dev -- --port 5173" `
        -WorkingDirectory $FrontendDir

    Write-Host ""
    Write-Status "============================================================" "Green"
    Write-Status " ALL SERVICES STARTED - MONITORING LOGS" "Green"
    Write-Status " Press Ctrl+C to stop all services." "Yellow"
    Write-Status "============================================================" "Green"

    $allStoppedWarned = $false

    while ($true) {
        Flush-LogQueue

        $aliveCount = 0
        foreach ($entry in $Processes) {
            if (-not $entry.Process.HasExited) {
                $aliveCount++
            }
            elseif (-not $entry.ExitLogged) {
                $entry.ExitLogged = $true
                $code = $entry.Process.ExitCode
                if ($code -ne 0) {
                    Write-Status "[FAILED] $($entry.Name) exited with code $code." "Red"
                }
                else {
                    Write-Status "[EXITED] $($entry.Name) stopped (code 0)." "Yellow"
                }
            }
        }

        if ($aliveCount -eq 0 -and -not $allStoppedWarned) {
            $allStoppedWarned = $true
            Flush-LogQueue
            Write-Host ""
            Write-Status "[NOTICE] All managed services have stopped. Keeping terminal open until Ctrl+C." "Yellow"
        }

        Start-Sleep -Milliseconds 200
    }
}
catch {
    Flush-LogQueue
    Write-Host ""
    Write-Status "============================================================" "Red"
    Write-Status "[FATAL ERROR] $($_.Exception.Message)" "Red"
    Write-Status "============================================================" "Red"

    if ($_.ScriptStackTrace) {
        Write-Host $_.ScriptStackTrace -ForegroundColor Yellow
    }
}
finally {
    if ($exitEventSub) {
        try { Unregister-Event -SubscriptionId $exitEventSub.SubscriptionId -ErrorAction SilentlyContinue } catch {}
    }
    Stop-AllBioFenceServices
}
