<#
    Start (or stop) the main Jenkins instance on port 8080.

    The instance MUST run as the Windows service "jenkins" (WinSW, D:\10K\jenkins.exe),
    which starts jenkins.war as LocalSystem with
    JENKINS_HOME=C:\ProgramData\Jenkins\.jenkins and --httpPort=8080.

    Running "java -jar jenkins.war" by hand under a normal user account does NOT work:
    files in JENKINS_HOME are owned by SYSTEM, so Jenkins cannot replace config.xml
    and dies with "BootFailure: Failed to initialize Jenkins / AccessDeniedException".

    Usage (from any shell):
      powershell -ExecutionPolicy Bypass -File .\scripts\start-jenkins-service.ps1
      powershell -ExecutionPolicy Bypass -File .\scripts\start-jenkins-service.ps1 -Stop
#>
[CmdletBinding()]
param(
    [switch]$Stop,
    [switch]$Restart,
    [int]$TimeoutSec = 180
)

$ErrorActionPreference = 'Stop'
$serviceName = 'jenkins'
$url = 'http://localhost:8080/login'
$logPath = Join-Path $PSScriptRoot '..\_tools\jenkins-service.log'

function Write-Log([string]$Message) {
    $line = '[{0}] {1}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    Write-Host $line
    try {
        $dir = Split-Path -Parent $logPath
        if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
        Add-Content -Path $logPath -Value $line -Encoding UTF8
    } catch {
        Write-Host ("[WARN] cannot write log: {0}" -f $_.Exception.Message)
    }
}

function Test-Elevated {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

# Self-elevate: starting/stopping a Windows service requires Administrator.
if (-not (Test-Elevated)) {
    Write-Log 'Not elevated - requesting UAC consent...'
    $argList = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$PSCommandPath`"")
    if ($Stop) { $argList += '-Stop' }
    if ($Restart) { $argList += '-Restart' }
    $argList += @('-TimeoutSec', $TimeoutSec)
    try {
        $proc = Start-Process -FilePath 'powershell.exe' -Verb RunAs -ArgumentList $argList -PassThru -Wait
        exit $proc.ExitCode
    } catch {
        Write-Log ("[ERROR] elevation cancelled or failed: {0}" -f $_.Exception.Message)
        exit 1
    }
}

$svc = Get-Service -Name $serviceName -ErrorAction SilentlyContinue
if ($null -eq $svc) {
    Write-Log ("[ERROR] service '{0}' not found" -f $serviceName)
    exit 1
}

if ($Stop) {
    if ($svc.Status -ne 'Stopped') {
        Write-Log 'Stopping service...'
        Stop-Service -Name $serviceName -Force
        $svc.WaitForStatus('Stopped', [TimeSpan]::FromSeconds(60))
    }
    Write-Log 'RESULT: stopped'
    exit 0
}

if ($Restart) {
    if ($svc.Status -ne 'Stopped') {
        Write-Log 'Stopping service for restart...'
        Stop-Service -Name $serviceName -Force
        $svc.WaitForStatus('Stopped', [TimeSpan]::FromSeconds(60))
    }
    Write-Log 'Starting service after restart...'
    Start-Service -Name $serviceName
    $svc.WaitForStatus('Running', [TimeSpan]::FromSeconds(60))
}

if ($svc.Status -ne 'Running') {
    Write-Log 'Setting StartupType to Manual...'
    Set-Service -Name $serviceName -StartupType Manual
    Write-Log 'Starting service...'
    Start-Service -Name $serviceName
    $svc.WaitForStatus('Running', [TimeSpan]::FromSeconds(60))
}
Write-Log ("Service status: {0} ({1})" -f $svc.Status, (Get-CimInstance Win32_Service -Filter "Name='$serviceName'").StartName)

$deadline = (Get-Date).AddSeconds($TimeoutSec)
do {
    Start-Sleep -Seconds 3
    try {
        $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 8
        if ($response.StatusCode -eq 200) {
            Write-Log ("RESULT: OK - Jenkins is up on http://localhost:8080 (HTTP {0})" -f $response.StatusCode)
            exit 0
        }
    } catch {
        Write-Log 'Waiting for Jenkins to answer...'
    }
} while ((Get-Date) -lt $deadline)

Write-Log ("RESULT: FAILED - no HTTP answer from {0} within {1}s" -f $url, $TimeoutSec)
exit 1
