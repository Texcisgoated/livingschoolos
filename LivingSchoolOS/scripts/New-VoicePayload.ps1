function New-VoicePayloadArchive {
    param([Parameter(Mandatory=$true)][string]$PayloadDirectory,[Parameter(Mandatory=$true)][string]$ArchivePath)
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $base=[System.IO.Path]::GetFullPath($PayloadDirectory).TrimEnd([char[]]'\/')
    $stream=[System.IO.File]::Open($ArchivePath,[System.IO.FileMode]::CreateNew,[System.IO.FileAccess]::ReadWrite,[System.IO.FileShare]::None)
    $zip=$null
    try {
        $zip=New-Object System.IO.Compression.ZipArchive($stream,[System.IO.Compression.ZipArchiveMode]::Create,$false)
        foreach($file in Get-ChildItem -LiteralPath $base -Recurse -File){
            $name=$file.FullName.Substring($base.Length).TrimStart([char[]]'\/').Replace('\','/')
            if($name.Contains('\') -or $name.StartsWith('/') -or ($name.Split('/') -contains '..')){throw 'Invalid payload entry name'}
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$file.FullName,$name,[System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally {
        if($null -ne $zip){$zip.Dispose()}else{$stream.Dispose()}
    }
}
