@echo off
REM Start Redis + RocketMQ (nameserver/broker) as detached local processes.
REM Local dev helper only; adjust paths if your middleware lives elsewhere.

set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"
set "ROCKETMQ_HOME=F:\middleware\rocketmq-all-5.3.1-bin-release\rocketmq-all-5.3.1-bin-release"

start "redis" /min "F:\middleware\Redis-x64-5.0.14.1\redis-server.exe" --port 6379

start "namesrv" /min cmd /c "cd /d %ROCKETMQ_HOME%\bin && call mqnamesrv.cmd"

timeout /t 3 /nobreak >nul

start "broker" /min cmd /c "cd /d %ROCKETMQ_HOME%\bin && call mqbroker.cmd -n 127.0.0.1:9876"

echo middleware starting (redis:6379, namesrv:9876, broker:10911)