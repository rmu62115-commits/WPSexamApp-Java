@echo off
setlocal
cd /d "%~dp0"
set "JAVA=java.exe"
if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not exist "dist\wps-exam.jar" (
  echo Missing dist\wps-exam.jar. Extract the full ZIP package first.
  pause
  exit /b 1
)
title WPS Exam - Teacher
"%JAVA%" -Dfile.encoding=UTF-8 -jar "dist\wps-exam.jar" --room --open-browser %*
set "CODE=%ERRORLEVEL%"
if not "%CODE%"=="0" pause
exit /b %CODE%
