$ErrorActionPreference = 'Stop'

function Test-CommandFrame([string]$Frame, [bool]$Operational) {
  try { $obj = $Frame | ConvertFrom-Json -ErrorAction Stop } catch { return $false }
  if ($null -eq $obj.N -or $obj.N -is [bool] -or $obj.N -isnot [int] -and $obj.N -isnot [long]) { return $false }
  $allowed = if ($Operational) { @(1,2,3,4,21,22,23,100) } else { @(21,22,23,100) }
  if (-not ($allowed -contains [int]$obj.N)) { return $false }
  switch ([int]$obj.N) {
    1 { return ($obj.D1 -is [int] -and $obj.D1 -ge 0 -and $obj.D1 -le 2 -and $obj.D2 -is [int] -and $obj.D2 -ge 0 -and $obj.D2 -le 127 -and $obj.D3 -is [int] -and $obj.D3 -ge 0 -and $obj.D3 -le 2) }
    2 { return ($obj.D1 -is [int] -and $obj.D1 -ge 1 -and $obj.D1 -le 4 -and $obj.D2 -is [int] -and $obj.D2 -ge 0 -and $obj.D2 -le 127 -and $obj.T -is [int] -and $obj.T -ge 1 -and $obj.T -le 60000) }
    3 { return ($obj.D1 -is [int] -and $obj.D1 -ge 1 -and $obj.D1 -le 4 -and $obj.D2 -is [int] -and $obj.D2 -ge 0 -and $obj.D2 -le 127) }
    4 { return ($obj.D1 -is [int] -and $obj.D1 -ge 0 -and $obj.D1 -le 127 -and $obj.D2 -is [int] -and $obj.D2 -ge 0 -and $obj.D2 -le 127) }
    21 { return ($obj.D1 -is [int] -and $obj.D1 -ge 1 -and $obj.D1 -le 2) }
    22 { return ($obj.D1 -is [int] -and $obj.D1 -ge 0 -and $obj.D1 -le 2) }
    default { return $true }
  }
}

$cases = @(
  @{ Name='operational forward'; Frame='{"N":1,"D1":1,"D2":64,"D3":1}'; Op=$true; Expected=$true },
  @{ Name='operational stop'; Frame='{"N":100}'; Op=$true; Expected=$true },
  @{ Name='diagnostic sensor'; Frame='{"N":21,"D1":1}'; Op=$false; Expected=$true },
  @{ Name='reject N10 substring'; Frame='{"N":10}'; Op=$true; Expected=$false },
  @{ Name='reject N110 substring'; Frame='{"N":110}'; Op=$true; Expected=$false },
  @{ Name='reject string ID'; Frame='{"N":"1"}'; Op=$true; Expected=$false },
  @{ Name='reject malformed JSON'; Frame='{"N":1'; Op=$true; Expected=$false },
  @{ Name='reject unsupported'; Frame='{"N":999}'; Op=$true; Expected=$false }
  @{ Name='accept safety stop in diagnostic'; Frame='{"N":100}'; Op=$false; Expected=$true },
  @{ Name='reject motor missing D3'; Frame='{"N":1,"D1":1,"D2":64}'; Op=$true; Expected=$false },
  @{ Name='reject motor speed above 127'; Frame='{"N":1,"D1":1,"D2":128,"D3":1}'; Op=$true; Expected=$false },
  @{ Name='reject motor direction 3'; Frame='{"N":1,"D1":1,"D2":64,"D3":3}'; Op=$true; Expected=$false },
  @{ Name='reject sensor D1 out of range'; Frame='{"N":21,"D1":3}'; Op=$false; Expected=$false }
)

foreach ($case in $cases) {
  $actual = Test-CommandFrame $case.Frame $case.Op
  if ($actual -ne $case.Expected) { throw "$($case.Name) failed: expected $($case.Expected), got $actual" }
  Write-Output "PASS $($case.Name)"
}

Write-Output 'PASS command validation cases'
