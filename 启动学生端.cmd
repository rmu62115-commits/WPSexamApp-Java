@echo off
setlocal
cd /d "%~dp0"
set "JAVA=java.exe"
if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not exist "dist\wps-exam.jar" (
  echo Missing dist\wps-exam.jar. Extract the full ZIP package before running.
  pause
  exit /b 1
)
title WPS Exam - Student
set "APP=dist\wps-exam.jar"
if not exist "dist\teacher.cer" goto run
echo Checking for a classroom update...
"%JAVA%" -Dfile.encoding=UTF-8 -jar "dist\wps-exam.jar" --prepare-student
if "%ERRORLEVEL%"=="42" set "APP=dist\student-new.jar"
:run
"%JAVA%" -Dfile.encoding=UTF-8 -jar "%APP%" --student %*
set "CODE=%ERRORLEVEL%"
if not "%CODE%"=="0" (
  echo Launch failed. Check Java 17 or newer, permissions, and port availability.
  pause
)
exit /b %CODE%
