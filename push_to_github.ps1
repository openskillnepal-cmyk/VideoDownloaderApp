param (
    [string]$RepoUrl
)

Write-Host "Checking for Git..." -ForegroundColor Cyan
if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    Write-Host "[ERROR] Git is not installed or not in your PATH." -ForegroundColor Red
    Write-Host "Please download and install Git from https://git-scm.com/"
    exit 1
}

if (-not $RepoUrl) {
    $RepoUrl = Read-Host "Enter your GitHub repository URL (e.g., https://github.com/username/VideoDownloaderApp.git)"
}

if ([string]::IsNullOrWhiteSpace($RepoUrl)) {
    Write-Host "[ERROR] No repository URL provided." -ForegroundColor Red
    exit 1
}

Write-Host "Initializing Git repo on branch main..." -ForegroundColor Green
git init -b main

Write-Host "Adding files..." -ForegroundColor Green
git add .

Write-Host "Committing files..." -ForegroundColor Green
git commit -m "Initial commit: Android Video Downloader App with Compose & Sniffer"

Write-Host "Adding remote origin..." -ForegroundColor Green
git remote remove origin 2>$null
git remote add origin $RepoUrl

Write-Host "Pushing to GitHub..." -ForegroundColor Green
git push -u origin main

Write-Host "Successfully pushed to $RepoUrl!" -ForegroundColor Cyan
