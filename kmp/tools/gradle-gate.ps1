param(
    [Parameter(Mandatory = $true)][string]$Task,
    [Parameter(Mandatory = $true)][string]$Slot,
    [int]$TimeoutMinutes = 40,
    [switch]$CompileOnly
)

# ============================================================
# Global Gradle build gate (one build at a time on this machine).
#
# WHY: several Gradle builds reuse the SAME Kotlin daemon. Concurrent
#      builds make the daemon fail, then the fallback strategy fails
#      with 'Could not close incremental caches'. It is a concurrency
#      problem, not a code problem.
#
# USAGE (from X:\kmp):
#   powershell -NoProfile -Command '& .\tools\gradle-gate.ps1 -Task test -Slot tr-wa'
#   powershell -NoProfile -Command '& .\tools\gradle-gate.ps1 -Task compile -Slot tr-wa -CompileOnly'
#
# IMPORTANT 1: this file must stay pure ASCII. PowerShell 5.1 reads
#      BOM-less files with the ANSI code page (GBK on zh-CN Windows),
#      and non-ASCII bytes in comments can swallow the next character
#      and break the parse. See AGENTS.md rule 4.
#
# IMPORTANT 3: slot build dirs MUST be on the same drive root as the
#      project (X:). Kotlin's incremental compiler calls File.relativeTo
#      between generated sources and the project dir; across drive roots
#      it throws 'this and base files have different roots'.
#
# IMPORTANT 2: the Gradle arguments are passed as ONE array and
#      splatted with @args. A multi-line native call in PowerShell
#      would split the arguments into separate commands and Gradle
#      would silently run the default 'help' task instead.
# ============================================================

$ErrorActionPreference = 'Continue'

$lockPath = 'C:\tmp\tr-gradle-gate.lock'
if (-not (Test-Path 'C:\tmp')) {
    New-Item -ItemType Directory -Path 'C:\tmp' -Force | Out-Null
}

$deadline = (Get-Date).AddMinutes($TimeoutMinutes)
$fs = $null
while ($true) {
    try {
        $fs = [System.IO.File]::Open($lockPath, 'OpenOrCreate', 'ReadWrite', 'None')
        break
    } catch {
        if ((Get-Date) -gt $deadline) {
            Write-Output 'GATE_TIMEOUT: waited for the global Gradle lock too long.'
            exit 2
        }
        Start-Sleep -Seconds 10
    }
}

try {
    Set-Location 'X:\kmp'
    $ErrorActionPreference = 'Continue'
    if ($CompileOnly) {
        $taskName = ':composeApp:compileDebugKotlinAndroid'
    } else {
        $taskName = ':composeApp:testDebugUnitTest'
    }
    $gradle = 'D:\gradle-8.14.6\bin\gradle.bat'
    # The slot build dir MUST live on the SAME drive root as the project.
    # Kotlin's incremental compiler calls File.relativeTo between generated
    # sources (inside the build dir) and the project dir, and that throws
    # 'this and base files have different roots' across drive roots.
    # The project root is X:\kmp (subst), so slots go to X:\tmp\<slot>.
    $slotRoot = 'X:\tmp\' + $Slot
    if (-not (Test-Path 'X:\tmp')) {
        New-Item -ItemType Directory -Path 'X:\tmp' -Force | Out-Null
    }
    $gradleArgs = @(
        ('-PaltBuildDir=' + $slotRoot + '/build'),
        ('--project-cache-dir=' + $slotRoot + '/pcache'),
        $taskName,
        '--rerun'
    )
    Write-Output ('GATE_ACQUIRED slot=' + $Slot + ' task=' + $taskName)
    & $gradle @gradleArgs
    $code = $LASTEXITCODE
    Write-Output ('GATE_EXIT code=' + $code)
    exit $code
} finally {
    if ($fs -ne $null) { $fs.Close() | Out-Null }
}
