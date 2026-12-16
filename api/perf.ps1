$phone = "+23566305001"
$pass  = "Sade66305001."
$base  = "http://localhost:8080/api/v1"
$body  = @{ phoneNumber = $phone; password = $pass } | ConvertTo-Json
$t = (Invoke-RestMethod -Method Post -Uri "$base/auth/login" -ContentType "application/json" -Body $body).accessToken
$times = 1..100 | ForEach-Object {
  (Measure-Command { Invoke-RestMethod -Uri "$base/members/me/score" -Headers @{ Authorization = "Bearer $t" } | Out-Null }).TotalMilliseconds
}
$s = $times | Sort-Object
"requests=100 avg={0:N1}ms median={1:N1}ms p95={2:N1}ms max={3:N1}ms" -f ($times | Measure-Object -Average).Average, $s[49], $s[94], $s[99]