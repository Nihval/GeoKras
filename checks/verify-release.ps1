# PowerShell 7. Check release contents without installing the APK.
param([Parameter(Mandatory)][string]$Apk)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path $Apk).Path)
function Test-GeoAsset([string]$Name, [string]$Source = 'docs') {
    $entry = $zip.GetEntry("assets/$Name")
    if (!$entry -or !$entry.Length) { throw "Missing $Name" }
    $stream = $entry.Open()
    try {
        $actual = (Get-FileHash -InputStream $stream).Hash
        $expected = (Get-FileHash -LiteralPath "$root/$Source/$Name").Hash
        if ($actual -ne $expected) { throw "Asset mismatch $Name" }
    } finally { $stream.Dispose() }
}
try {
    Test-GeoAsset 'graph.bin' 'src/main/assets'
    Test-GeoAsset 'api/v1/categories.json'
    Test-GeoAsset 'api/v1/places.json'
    $data = Get-Content "$root/docs/api/v1/places.json" -Raw | ConvertFrom-Json
    if ($data.places.Count -ne 20 -or ($data.places.id | Sort-Object -Unique).Count -ne 20) {
        throw 'Expected 20 distinct places'
    }
    foreach ($place in $data.places) {
        $id = $place.id
        if ($id -notmatch '^[a-z0-9-]+$' -or $place.category_id -notin $data.categories.id) {
            throw "Invalid place or category $id"
        }
        foreach ($field in 'name','name_en','address','address_en','description','description_en','summary','summary_en','source') {
            if (![string]::IsNullOrWhiteSpace($place.$field)) { continue }
            throw "Missing $field for $id"
        }
        $photo = $place.photos[0]
        if (!$photo.credit -or !$photo.license -or !$photo.source) { throw "Missing attribution $id" }
        Test-GeoAsset "api/v1/places/$id.json"
        Test-GeoAsset "images/$id.jpg"
    }
    $ru = ([xml](Get-Content "$root/src/main/res/values/strings.xml" -Raw)).resources.string.name
    $en = ([xml](Get-Content "$root/src/main/res/values-en/strings.xml" -Raw)).resources.string.name
    if (Compare-Object $ru $en) { throw 'RU/EN resource mismatch' }
    "PASS $($ru.Count) RU/EN keys, $($data.categories.Count) categories, 20 bilingual places, photos, graph"
    (Get-FileHash $Apk).Hash
} finally { $zip.Dispose() }
