# 01-init.ps1 (LocalStack compatível)
$ErrorActionPreference = "Stop"

# Credenciais fake p/ a SESSÃO
if (-not $env:AWS_ACCESS_KEY_ID)    { $env:AWS_ACCESS_KEY_ID    = "test" }
if (-not $env:AWS_SECRET_ACCESS_KEY){ $env:AWS_SECRET_ACCESS_KEY= "test" }
if (-not $env:AWS_DEFAULT_REGION)   { $env:AWS_DEFAULT_REGION   = "us-east-1" }

$LS         = "http://localhost:4566"
$Region     = "us-east-1"
$Bucket     = "video-frames"
$Prefix     = "zips/"
$QueueMain  = "video-frames.fifo"
$QueueDLQ   = "video-frames-dlq.fifo"
$MaxReceive = 5

Write-Host "==> Checando awslocal..." -ForegroundColor Cyan
if (-not (Get-Command awslocal -ErrorAction SilentlyContinue)) {
  throw "awslocal não encontrado no PATH."
}

# S3
Write-Host "==> Criando bucket S3: $Bucket" -ForegroundColor Cyan
try { awslocal --region $Region s3api create-bucket --bucket $Bucket | Out-Null } catch { }
Write-Host "==> Garantindo prefixo $Prefix" -ForegroundColor Cyan
awslocal --region $Region s3api put-object --bucket $Bucket --key $Prefix | Out-Null

# DLQ
Write-Host "==> Criando DLQ FIFO: $QueueDLQ" -ForegroundColor Cyan
try {
  awslocal --region $Region sqs create-queue `
    --queue-name $QueueDLQ `
    --attributes FifoQueue=true,ContentBasedDeduplication=true | Out-Null
} catch { }

$dlqUrl = "$LS/000000000000/$QueueDLQ"
$dlqArn = (awslocal --region $Region sqs get-queue-attributes `
  --queue-url $dlqUrl --attribute-names QueueArn | ConvertFrom-Json).Attributes.QueueArn

# Principal (mínimo compatível)
Write-Host "==> Criando fila principal FIFO: $QueueMain" -ForegroundColor Cyan
try {
  awslocal --region $Region sqs create-queue `
    --queue-name $QueueMain `
    --attributes FifoQueue=true,ContentBasedDeduplication=true,ReceiveMessageWaitTimeSeconds=20,VisibilityTimeout=60 | Out-Null
} catch { }

# URL que o LocalStack retorna (pode vir com host regional)
$mainUrl = (awslocal --region $Region sqs get-queue-url --queue-name $QueueMain | ConvertFrom-Json).QueueUrl

# Normaliza host p/ uso fora de containers
$mainUrlNormalized = $mainUrl -replace "^http://message\.[^/]+\.localstack:4566","http://localhost:4566"

# RedrivePolicy (JSON com aspas, corretamente escapado no PowerShell)
$redriveJson = @{
  deadLetterTargetArn = $dlqArn
  maxReceiveCount     = "$MaxReceive"
} | ConvertTo-Json -Compress

Write-Host "==> Configurando RedrivePolicy (DLQ) na fila principal" -ForegroundColor Cyan

# Correção: Passar o JSON como uma string literal, com aspas duplas internas.
# Isso garante que a string chegue ao awscli no formato esperado.
awslocal --region $Region sqs set-queue-attributes `
  --queue-url $mainUrl `
  --attributes "RedrivePolicy={\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:000000000000:video-frames-dlq.fifo\",\"maxReceiveCount\":\"5\"}"


# Saída
Write-Host ""
Write-Host "✅ LocalStack pronto!" -ForegroundColor Green
Write-Host "S3 bucket: s3://$Bucket" -ForegroundColor Green
Write-Host "Prefixo:   $Prefix" -ForegroundColor Green
Write-Host "DLQ URL:   $dlqUrl" -ForegroundColor Green
Write-Host "Main URL:  $mainUrl" -ForegroundColor Green
Write-Host "Main URL (normalizada p/ host): $mainUrlNormalized" -ForegroundColor Green
Write-Host ""
Write-Host "Use no application.yml (fora de containers):" -ForegroundColor Yellow
Write-Host "frames.queueUrl: $mainUrlNormalized"
Write-Host "aws.endpoint:    $LS"
Write-Host "aws.region:      $Region"
Write-Host ""
Write-Host "Se sua app estiver em container na mesma rede do compose, troque para:" -ForegroundColor Yellow
Write-Host ("frames.queueUrl: " + ($mainUrlNormalized -replace "localhost","localstack"))
Write-Host "aws.endpoint:    http://localstack:4566"
