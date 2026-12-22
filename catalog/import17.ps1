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
    $cmd.CommandText=Get-Content "$PSScriptRoot/import17.sql" -Raw -Encoding utf8
    $p=$cmd.Parameters.Add('@payload',[System.Data.SqlDbType]::NVarChar,-1)
    $p.Value=Get-Content "$PSScriptRoot/places17.json" -Raw -Encoding utf8
    [void]$cmd.ExecuteNonQuery()
} finally { $conn.Dispose() }
