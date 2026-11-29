function New-QGQTestBackend([string]$Path, [string[]]$Modules = @('current-module'), [string]$Omit = '') {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    Add-Type -AssemblyName System.IO.Compression
    $archive = [IO.Compression.ZipFile]::Open($Path,[IO.Compression.ZipArchiveMode]::Create)
    try {
        $files = @{
            'META-INF/MANIFEST.MF' = "Manifest-Version: 1.0`r`nMain-Class: org.springframework.boot.loader.launch.JarLauncher`r`n"
            'org/springframework/boot/loader/launch/JarLauncher.class' = 'fixture'
            'BOOT-INF/classes/cn/iocoder/yudao/server/YudaoServerApplication.class' = 'fixture'
            'BOOT-INF/lib/logback-classic-test.jar' = 'fixture'
            'BOOT-INF/lib/spring-boot-test.jar' = 'fixture'
            'BOOT-INF/lib/spring-webmvc-test.jar' = 'fixture'
            'BOOT-INF/lib/spring-jdbc-test.jar' = 'fixture'
            'BOOT-INF/lib/mysql-connector-j-test.jar' = 'fixture'
        }
        for ($i=0; $i -lt $Modules.Count; $i++) { $files[('BOOT-INF/lib/yudao-module-ticket-' + $i + '.jar')] = $Modules[$i] }
        foreach ($name in $files.Keys) {
            if ($name -eq $Omit) { continue }
            $writer = [IO.StreamWriter]::new($archive.CreateEntry($name).Open(),[Text.UTF8Encoding]::new($false))
            try { $writer.Write($files[$name]) } finally { $writer.Dispose() }
        }
    } finally { $archive.Dispose() }
}
