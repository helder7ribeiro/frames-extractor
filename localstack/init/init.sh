#!/bin/bash

# Sai imediatamente se qualquer comando falhar. Essencial para depuração.
set -eo pipefail

echo "----------- Iniciando configuração dos recursos AWS no LocalStack -----------"

# Habilita o log de comandos para facilitar a depuração
set -x

# --- Configurações ---
REGION="us-east-1"
BUCKET_NAME="video-frames"
MAIN_QUEUE_NAME="jobs-events.fifo"
DLQ_QUEUE_NAME="jobs-events-dlq.fifo"
READY_QUEUE_NAME="jobs-ready.fifo"

# --- S3 ---
echo "Criando bucket S3: ${BUCKET_NAME}"
awslocal s3 mb "s3://${BUCKET_NAME}" --region "${REGION}"

# --- SQS ---
echo "Criando Dead-Letter Queue (DLQ): ${DLQ_QUEUE_NAME}"
awslocal sqs create-queue --queue-name "${DLQ_QUEUE_NAME}" --attributes FifoQueue=true --region "${REGION}"

echo "Aguardando 2 segundos para a DLQ ficar disponível..."
sleep 2

# Obtém o ARN da DLQ para usar na política da fila principal
DLQ_URL="http://localhost:4566/000000000000/${DLQ_QUEUE_NAME}"
DLQ_ARN=$(awslocal sqs get-queue-attributes \
  --queue-url "${DLQ_URL}" \
  --attribute-names QueueArn \
  --query 'Attributes.QueueArn' \
  --output text \
  --region "${REGION}")

# Verifica se o ARN foi obtido com sucesso
if [ -z "${DLQ_ARN}" ]; then
  echo "ERRO: Não foi possível obter o ARN da DLQ. Abortando."
  exit 1
fi
echo "ARN da DLQ obtido com sucesso: ${DLQ_ARN}"

# Cria a fila principal apenas como FIFO
echo "Criando Fila Principal: ${MAIN_QUEUE_NAME}"
MAIN_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name "${MAIN_QUEUE_NAME}" \
  --attributes "FifoQueue=true" \
  --query 'QueueUrl' \
  --output text \
  --region "${REGION}")

# Este formato é exatamente o que o erro "valid types: <class 'str'>" estava pedindo.
ATTRIBUTES_FILE="/tmp/redrive_attributes.json"
cat > "$ATTRIBUTES_FILE" <<EOF
{
  "RedrivePolicy": "{\"deadLetterTargetArn\": \"${DLQ_ARN}\", \"maxReceiveCount\": \"5\"}"
}
EOF

echo "Aplicando Redrive Policy na fila principal usando arquivo de atributos"
awslocal sqs set-queue-attributes \
  --queue-url "${MAIN_QUEUE_URL}" \
  --attributes "file://${ATTRIBUTES_FILE}" \
  --region "${REGION}"

echo "Criando Fila de Notificação de Conclusão: ${READY_QUEUE_NAME}"
awslocal sqs create-queue \
    --queue-name "${READY_QUEUE_NAME}" \
    --attributes FifoQueue=true \
    --region "${REGION}"

# Desabilita o log de comandos
set +x

echo "----------- ✅ Configuração do LocalStack concluída com sucesso! -----------"

