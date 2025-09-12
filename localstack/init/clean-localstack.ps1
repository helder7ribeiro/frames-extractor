param(
  [ValidateSet('EMPTY','DELETE')] [string]$S3Mode = 'DELETE',   # EMPTY = apenas esvaziar | DELETE = apagar buckets
  [ValidateSet('PURGE','DELETE')] [string]$SqsMode = 'DELETE',  # PURGE = limpar msgs     | DELETE = apagar filas
  [string]$Region = 'us-east-1'
)

$ErrorActionPreference = 'Stop'
$env:AWS_ACCESS_KEY_ID    = 'test'
$env:AWS_SECRET_ACCESS_KEY= 'test'
$env:AWS_DEFAULT_REGION   = $Region

if (-not (Get-Command awslocal -ErrorAction SilentlyContinue)) {
  Write-Error '"awslocal" não encontrado. Instale com: pip install localstack awscli-local'
  exit 1
}

# ---------- S3 ----------
Write-Host "`n=========================="
Write-Host "======  S3 BUCKETS  ======"
Write-Host "=========================="

$buckets = @()
try {
  $b = awslocal s3api list-buckets --output json | ConvertFrom-Json
  if ($b -and $b.Buckets) { $buckets = $b.Buckets | ForEach-Object { $_.Name } }
} catch { Write-Warning $_; }

if (-not $buckets -or $buckets.Count -eq 0) {
  Write-Host "- Nenhum bucket encontrado."
} else {
  Write-Host "- Buckets encontrados:"
  $buckets | ForEach-Object { Write-Host "  s3://$($_)" }

  $processed = 0
  foreach ($bucket in $buckets) {
    $processed++
    if ($S3Mode -eq 'EMPTY') {
      Write-Host "- Esvaziando s3://$bucket ..."
      awslocal s3 rm "s3://$bucket" --recursive | Out-Null
    } else {
      Write-Host "- Removendo s3://$bucket (forçado)..."
      if (-not (awslocal s3 rb "s3://$bucket" --force 2>$null)) {
        Write-Warning "rb falhou; tentando esvaziar e remover novamente..."
        awslocal s3 rm "s3://$bucket" --recursive | Out-Null
        awslocal s3 rb "s3://$bucket" --force       | Out-Null
      }
    }
  }
  Write-Host "- Buckets processados: $processed"
}

# ---------- SQS ----------
Write-Host "`n=========================="
Write-Host "========= SQS ============"
Write-Host "=========================="

$queues = @()
try {
  $q = awslocal sqs list-queues --output json | ConvertFrom-Json
  if ($q -and $q.QueueUrls) { $queues = $q.QueueUrls }
} catch { Write-Warning $_; }

if (-not $queues -or $queues.Count -eq 0) {
  Write-Host "- Nenhuma fila encontrada."
} else {
  Write-Host "- Filas encontradas:"
  $queues | ForEach-Object { Write-Host "  $($_)" }

  $processed = 0
  foreach ($url in $queues) {
    $processed++
    if ($SqsMode -eq 'DELETE') {
      Write-Host "- Deletando fila: $url"
      awslocal sqs delete-queue --queue-url "$url" | Out-Null
    } else {
      Write-Host "- Purging fila: $url"
      awslocal sqs purge-queue --queue-url "$url" | Out-Null
      # OBS: no SQS real há cooldown de ~60s entre purges
    }
  }
  Write-Host "- Filas processadas: $processed"
}

Write-Host "`n[OK] Finalizado."
