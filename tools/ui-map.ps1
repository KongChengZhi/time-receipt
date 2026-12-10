# T7 helper: dump device UI hierarchy and print a compact node list (text/desc + bounds + state).
# Usage: powershell -File tools\ui-map.ps1 [-Serial f6741974]
# NOTE (ASCII-only comments on purpose): PowerShell 5.1 reads BOM-less UTF-8 .ps1 as GBK;
#   non-ASCII comments corrupt parsing on zh-CN Windows. Keep this file ASCII.
# WARNING: `uiautomator dump` temporarily unbinds accessibility services (~1.1s) and the
#   service session resets on rebind. Prefer screencap + image reading for tap coordinates.
#   If you must dump: wait 2s, re-check DEBUG_DUMP serviceConnected=true (DEBUG_DUMP now
#   requires a signature permission: use `run-as com.timereceipt.app am broadcast --user 0
#   -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_DUMP`),
#   then redo the
#   home -> managed-app switch before any timing assertion.
param([string]$Serial = 'f6741974')
$ErrorActionPreference = 'Continue'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
adb -s $Serial shell "uiautomator dump /data/local/tmp/ui.xml" | Out-Null
$raw = adb -s $Serial shell "cat /data/local/tmp/ui.xml"
$xml = [xml]$raw
$xml.hierarchy.SelectNodes('//node') | ForEach-Object {
    $t = $_.text
    $d = $_.'content-desc'
    if ($t -or $d) {
        'text=[{0}] desc=[{1}] bounds={2} enabled={3} checkable={4} checked={5} clickable={6} class={7}' -f $t, $d, $_.bounds, $_.enabled, $_.checkable, $_.checked, $_.clickable, $_.class
    }
}