# Создаёт первую версию секретов в Secret Manager. Запускать один раз на окружение
# после terraform apply. Значения не попадают ни в Terraform state, ни в git.
#   powershell -ExecutionPolicy Bypass -File .\scripts\init-secrets.ps1 -ProjectId lo-key-516005
param(
    [Parameter(Mandatory = $true)][string]$ProjectId
)
# gcloud пишет предупреждения в stderr. В Windows PowerShell 5.1 с режимом Stop
# это превращается в ошибку, поэтому результат проверяем по $LASTEXITCODE.
$ErrorActionPreference = 'Continue'

function New-SecretValue {
    $bytes = New-Object byte[] 48
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    # base64url без паддинга, как secrets.token_urlsafe(48)
    [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

foreach ($id in @('postgres-password', 'lokey-secret-key')) {
    $states = gcloud secrets versions list $id --project $ProjectId --format='value(state)' 2>$null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "${id}: не удалось прочитать секрет в $ProjectId (он создан terraform apply?)"
        exit 1
    }
    if (@($states) -contains 'ENABLED') {
        Write-Host "${id}: версия уже есть, пропускаю"
        continue
    }
    $tmp = New-TemporaryFile
    try {
        [System.IO.File]::WriteAllText($tmp, (New-SecretValue))
        gcloud secrets versions add $id --project $ProjectId --data-file $tmp 2>$null | Out-Null
        if ($LASTEXITCODE -ne 0) {
            Write-Host "${id}: ошибка при создании версии"
            exit 1
        }
        Write-Host "${id}: версия создана"
    } finally {
        Remove-Item $tmp -Force
    }
}
