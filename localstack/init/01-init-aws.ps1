# 01-init-aws-resolve-only.ps1
$ErrorActionPreference = "Stop"
$Profile = $env:AWS_PROFILE
$Region  = if ($env:AWS_DEFAULT_REGION) { $env:AWS_DEFAULT_REGION } else { "us-east-1" }

function AwsArgs { if ($Profile) { @("--profile",$Profile,"--region",$Region) } else { @("--region",$Region) } }

$Bucket    = "video-frames"
$Prefix    = "zips/"
$QueueMain = "video-frames.fifo"      # troque para um nome EXISTENTE
$QueueDLQ  = "video-frames-dlq.fifo"  # troque para um nome EXISTENTE

Write-Host "==> Região: $Region"
if ($Profile) { Write-Host "==> Profile: $Profile" }

$acct = aws sts get-caller-identity @((AwsArgs)) | ConvertFrom-Json
Write-Host "==> AccountId: $($acct.Account)"

Write-Host "==> Verificando bucket S3 existente: $Bucket"
try {
    aws s3api head-bucket --bucket $Bucket @((AwsArgs)) | Out-Null
    Write-Host "   ✓ Bucket existe."
} catch {
    throw "Bucket '$Bucket' não existe ou sem permissão."
}

# NÃO tenta put-object, só informa o prefixo desejado
Write-Host "   ℹ Prefixo desejado: $Prefix (não criando objeto por falta de permissão)"

Write-Host "==> Resolvendo DLQ: $QueueDLQ"
try {
    $dlqUrl = (aws sqs get-queue-url --queue-name $QueueDLQ @((AwsArgs)) | ConvertFrom-Json).QueueUrl
    Write-Host "   ✓ DLQ URL: $dlqUrl"
} catch { Write-Host "   ✗ DLQ não encontrada."; $dlqUrl = "" }

Write-Host "==> Resolvendo fila principal: $QueueMain"
try {
    $mainUrl = (aws sqs get-queue-url --queue-name $QueueMain @((AwsArgs)) | ConvertFrom-Json).QueueUrl
    Write-Host "   ✓ Main URL: $mainUrl"
} catch { Write-Host "   ✗ Fila principal não encontrada."; $mainUrl = "" }

Write-Host "`n✅ Ambiente resolvido (sem criação)"
Write-Host "S3 bucket: s3://$Bucket"
Write-Host "Prefixo:   $Prefix"
Write-Host "DLQ URL:   $dlqUrl"
Write-Host "Main URL:  $mainUrl"
Write-Host "`nUse no application.yml:"
Write-Host "frames.queueUrl: $mainUrl"
Write-Host "aws.region:      $Region"
Write-Host "aws.endpoint:    # vazio na AWS real"
