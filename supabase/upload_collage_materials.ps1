<#
.SYNOPSIS
Bulk-uploads PDFs (<= 10 MB) from D:\collage into Semestra's Supabase + Tigris backend
using an authenticated admin account (email/password).
#>
param(
    [string]$SourceDir = "D:\collage",
    [string]$SupabaseUrl = "https://mhoevzdipytoclepbiss.supabase.co",
    [string]$AnonKey = "sb_publishable_Tuvu5bbCklSLeETv1-4bCw_Rt3ZvF1c",
    [Parameter(Mandatory = $true)][string]$AdminEmail,
    [Parameter(Mandatory = $true)][string]$AdminPassword,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$MaxBytes = 10 * 1024 * 1024

function Resolve-SubjectName([string]$relPath, [string]$fileName) {
    $low = ($relPath + "\" + $fileName).ToLowerInvariant()
    if ($low -match '1bcs301|\\m3\\|probability') { return "1BCS301 Maths (M3)" }
    if ($low -match '1bcs302|\\java\\|object oriented') { return "1BCS302 Java (OOP)" }
    if ($low -match '1bcs303|dd&co|ddco|digital design') { return "1BCS303 DD&CO" }
    if ($low -match '1bcs304|\\os\\|operating system') { return "1BCS304 Operating Systems" }
    if ($low -match '1bcs305|\\dsa\\|data structure') { return "1BCS305 DSA" }
    if ($low -match '1bcsl306') { return "1BCSL306 DSA Lab" }
    if ($low -match '1bcsl307|git lab') { return "1BCSL307A Git Lab" }
    if ($low -match '1bcp308|community project') { return "1BCP308 Community Project" }
    if ($low -match 'sem 1|\\s1\\') { return "Sem 1" }
    if ($low -match 'sem 2|\\s2\\') { return "Sem 2" }
    if ($low -match 'sem 3|\\s3\\') { return "Sem 3" }
    if ($low -match 'coding|vs code|hackathon') { return "Coding" }
    return "General"
}

Write-Host "Signing in as $AdminEmail..."
$authBody = @{ email = $AdminEmail; password = $AdminPassword } | ConvertTo-Json
$authRes = Invoke-RestMethod -Method Post -Uri "$SupabaseUrl/auth/v1/token?grant_type=password" `
    -Headers @{ apikey = $AnonKey; "Content-Type" = "application/json" } -Body $authBody
$token = $authRes.access_token
if (-not $token) { throw "Failed to obtain access_token." }

$headers = @{
    apikey = $AnonKey
    Authorization = "Bearer $token"
    "Content-Type" = "application/json"
}

$files = Get-ChildItem -Path $SourceDir -Recurse -Filter "*.pdf" | Where-Object { $_.Length -gt 0 -and $_.Length -le $MaxBytes }
Write-Host ("Found {0} PDF files <= 10 MB in {1}" -f $files.Count, $SourceDir)

$okCount = 0; $errCount = 0
foreach ($f in $files) {
    $rel = $f.FullName.Substring($SourceDir.Length).TrimStart('\')
    $subject = Resolve-SubjectName $rel $f.Name
    $title = [System.IO.Path]::GetFileNameWithoutExtension($f.Name)

    if ($DryRun) {
        Write-Host "[DRY-RUN] [$subject] $title ($($f.Length) bytes)"
        $okCount++
        continue
    }

    try {
        $createPayload = @{
            file_name = $f.Name
            content_type = "application/pdf"
            file_size = $f.Length
            visibility = "shared"
        } | ConvertTo-Json
        $up = Invoke-RestMethod -Method Post -Uri "$SupabaseUrl/functions/v1/create-upload" -Headers $headers -Body $createPayload

        $bytes = [System.IO.File]::ReadAllBytes($f.FullName)
        Invoke-RestMethod -Method Put -Uri $up.upload_url -Headers @{ "Content-Type" = "application/pdf" } -Body $bytes | Out-Null

        $completePayload = @{
            file_key = $up.file_key
            title = $title
            description = "From $rel"
            subject = $subject
            visibility = "shared"
        } | ConvertTo-Json
        Invoke-RestMethod -Method Post -Uri "$SupabaseUrl/functions/v1/complete-upload" -Headers $headers -Body $completePayload | Out-Null
        Write-Host "[OK] [$subject] $title"
        $okCount++
    } catch {
        Write-Warning "[ERR] $rel : $($_.Exception.Message)"
        $errCount++
    }
}

Write-Host "Done. Uploaded: $okCount, Errors: $errCount"
