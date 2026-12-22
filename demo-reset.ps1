# Resets the demo state: deletes results and restores the example workflows and My Blocks.
# Run in the flowblocks folder:   powershell -ExecutionPolicy Bypass -File demo-reset.ps1
# Restart the server afterwards.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (Test-Path out) { Remove-Item out -Recurse -Force }
New-Item -ItemType Directory -Force workflows, blocks | Out-Null
Copy-Item examples\*.json workflows\ -Force
Copy-Item examples\blocks\*.json blocks\ -Force
if (Test-Path demo-plugin\target\flowblocks-demo-plugin.jar) { Copy-Item demo-plugin\workflows\*.json workflows\ -Force }
Write-Host "Demo state reset: out/ deleted, workflows and My Blocks restored. Restart the server."
