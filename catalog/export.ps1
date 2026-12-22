param([string]$Server='.\SQLEXPRESS')
$ErrorActionPreference='Stop'
$builder=[System.Data.SqlClient.SqlConnectionStringBuilder]::new()
$builder['Data Source']=$Server
$builder['Initial Catalog']='geokras_db'
$builder['Integrated Security']=$true
$conn=[System.Data.SqlClient.SqlConnection]::new($builder.ConnectionString)
try {
    $conn.Open()
    $cmd=$conn.CreateCommand()
    $cmd.CommandText=Get-Content "$PSScriptRoot/export.sql" -Raw -Encoding utf8
    $reader=$cmd.ExecuteReader()
    $result=[Text.StringBuilder]::new()
    while($reader.Read()){[void]$result.Append($reader.GetString(0))}
    while($reader.NextResult()){}
    $folder=New-Item -ItemType Directory -Force "$PSScriptRoot/../build/catalog"
    [IO.File]::WriteAllText((Join-Path $folder.FullName 'published.json'),$result.ToString())
} finally { $conn.Dispose() }
