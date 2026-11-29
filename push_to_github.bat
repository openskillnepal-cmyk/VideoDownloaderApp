@echo off
setlocal

echo ========================================================
echo   Push VideoDownloaderApp to GitHub
echo ========================================================
echo.

git --version >nul 2>&1
if %ERRORLEVEL% neq 0 (
    echo [ERROR] Git is not installed or not in your PATH.
    echo Please install Git for Windows from https://git-scm.com/
    pause
    exit /b 1
)

set /p REPO_URL="Enter your GitHub repository URL (e.g. https://github.com/username/VideoDownloaderApp.git): "

if "%REPO_URL%"=="" (
    echo [ERROR] No repository URL provided.
    pause
    exit /b 1
)

echo.
echo Initializing Git repository...
git init -b main

echo Staging all files...
git add .

echo Committing files...
git commit -m "Initial commit: Android Video Downloader App with Compose & Sniffer"

echo Setting up remote...
git remote remove origin >nul 2>&1
git remote add origin %REPO_URL%

echo Pushing to GitHub (main branch)...
git push -u origin main

echo.
echo ========================================================
echo   Successfully pushed to %REPO_URL%!
echo ========================================================
pause
