@echo off
REM Start RocketMQ broker with F:-drive store config (avoids C: disk watermark blocking sends).
set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"
set "ROCKETMQ_HOME=F:\middleware\rocketmq-all-5.3.1-bin-release\rocketmq-all-5.3.1-bin-release"
call "%ROCKETMQ_HOME%\bin\mqbroker.cmd" -n 127.0.0.1:9876 -c F:\middleware\rocketmq-conf\broker.conf