@echo off
@REM Lightweight Maven Wrapper for Windows: downloads the Maven version pinned in
@REM .mvn\wrapper\maven-wrapper.properties into %USERPROFILE%\.m2\wrapper\dists on first use, then runs it.
@REM Regenerate the official wrapper any time with: mvn wrapper:wrapper
setlocal

set "BASEDIR=%~dp0"
for /f "usebackq tokens=1,* delims==" %%A in ("%BASEDIR%.mvn\wrapper\maven-wrapper.properties") do (
  if "%%A"=="distributionUrl" set "DIST_URL=%%B"
)
for %%F in ("%DIST_URL%") do set "DIST_FILE=%%~nxF"
set "DIST_NAME=%DIST_FILE:-bin.zip=%"
if "%MAVEN_USER_HOME%"=="" set "MAVEN_USER_HOME=%USERPROFILE%\.m2"
set "MAVEN_HOME=%MAVEN_USER_HOME%\wrapper\dists\%DIST_NAME%"

if not exist "%MAVEN_HOME%\bin\mvn.cmd" (
  echo Downloading %DIST_URL%
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; [Net.ServicePointManager]::SecurityProtocol='Tls12'; $tmp=Join-Path $env:TEMP ('mvnw-' + [guid]::NewGuid()); New-Item -ItemType Directory -Path $tmp | Out-Null; $zip=Join-Path $tmp 'maven.zip'; Invoke-WebRequest -UseBasicParsing -Uri $env:DIST_URL -OutFile $zip; Expand-Archive -Path $zip -DestinationPath $tmp; New-Item -ItemType Directory -Force -Path $env:MAVEN_HOME | Out-Null; Copy-Item -Recurse -Force -Path ($tmp + '\' + $env:DIST_NAME + '\*') -Destination $env:MAVEN_HOME; Remove-Item -Recurse -Force $tmp"
  if errorlevel 1 exit /b 1
)

"%MAVEN_HOME%\bin\mvn.cmd" %*
