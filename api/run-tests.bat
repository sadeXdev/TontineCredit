@echo off
for /f "usebackq eol=# tokens=1,* delims==" %%a in (".env") do set "%%a=%%b"
call mvnw.cmd test -Dtest=FullFlowTest -Dfullflow=true