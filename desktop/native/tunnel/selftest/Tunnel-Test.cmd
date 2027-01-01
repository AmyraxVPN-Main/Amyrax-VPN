@echo off
rem Tests on this PC whether the tunnel for the whole computer works, and removes everything again.
rem Windows asks once for the permission. The result is written to tunnel-test.txt.
setlocal
title Amyrax VPN
set "TOOL=%~dp0app\resources\amyrax-tunnel.exe"
if not exist "%TOOL%" set "TOOL=%~dp0amyrax-tunnel.exe"
if not exist "%TOOL%" set "TOOL=%~dp0..\..\..\runtime\windows-x64\amyrax-tunnel.exe"
if not exist "%TOOL%" (
  echo amyrax-tunnel.exe is missing. Please unpack the whole folder first.
  pause
  exit /b 1
)
echo Please wait, at most two minutes. The internet stops for this time.
"%TOOL%" selftest "%~dp0."
