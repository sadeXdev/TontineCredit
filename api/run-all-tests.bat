@echo off
for /f "usebackq eol=# tokens=1,* delims==" %%a in (".env") do set "%%a=%%b"
call mvnw.cmd clean test -Dfullflow=true > tests\all-tests.log 2>&1