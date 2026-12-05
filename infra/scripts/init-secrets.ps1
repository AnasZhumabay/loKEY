# Создаёт первую версию секретов в Secret Manager. Запускать один раз на окружение
# после terraform apply. Значения не попадают ни в Terraform state, ни в git.
#   ./scripts/init-secrets.ps1 -ProjectId lokey-prod
param(
    [Parameter(Mandatory = $true)][string]$ProjectId
)
$ErrorActionPreference = 'Stop'

function New-SecretValue {
    $bytes = New-Object byte[] 48
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    # base64url без паддинга, как secrets.token_urlsafe(48)
    [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

foreach ($id in @('postgres-password', 'lokey-secret-key')) {
    $existing = gcloud secrets versions list $id --project $ProjectId --filter='state=ENABLED' --format='value(name)' 2>$null
    if ($existing) {
        Write-Host "${id}: версия уже есть, пропускаю"
        continue
    }
    $tmp = New-TemporaryFile
    try {
        [System.IO.File]::WriteAllText($tmp, (New-SecretValue))
        gcloud secrets versions add $id --project $ProjectId --data-file $tmp | Out-Null
        Write-Host "${id}: версия создана"
    } finally {
        Remove-Item $tmp -Force
    }
}
